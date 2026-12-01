# dsh-android

在 Android 手机上通过 Termux 运行 DeepSeek Harness（dsh），并提供 Web 控制面板与桌面快捷方式。

目标设备：Sony Xperia 5（H8116），Android 10（SDK 29），内核 4.9.186，Magisk root。

## 它是什么

三部分：

| 组件 | 作用 |
|---|---|
| `panel.py` | 本地控制面板，监听 `127.0.0.1:8090`，负责启停/重启 dsh、查看日志、展示状态、自动拼接带 token 的跳转链接 |
| `service-dsh-panel.sh` | Magisk `service.d` 开机自启脚本，使用 `flock` 防并发竞态，等待 FBE 解密后拉起面板，面板再拉起 dsh |
| `apk/` | 极简 APK（13KB），点桌面图标直接跳转到面板，无界面、不用 WebView |

## 部署

### 1. 面板与自启

```sh
# 面板脚本
cp panel.py ~/bin/dsh-panel.py && chmod 755 ~/bin/dsh-panel.py

# 开机自启（Magisk）
cp service-dsh-panel.sh /data/adb/service.d/dsh-panel.sh
chmod 755 /data/adb/service.d/dsh-panel.sh
```

面板默认端口 8090，启动后会自动拉起 dsh（端口 3080）。

### 2. 手动启动

```sh
sh /data/adb/service.d/dsh-panel.sh
# 或直接在前台跑 dsh
bash ~/start-dsh.sh
```

### 3. 编译 APK

依赖本地 Android 工具链（不入库，见 `.gitignore` 的 `sdk/`）：

- JDK 21（配置 `JAVA_HOME` 或加入 `PATH`）
- build-tools 34（提供 `aapt2` / `d8` / `zipalign` / `apksigner`）
- platform android-10（提供 `android.jar`）

可通过环境变量 `ANDROID_SDK_ROOT`、`ANDROID_BUILD_TOOLS`、`ANDROID_JAR`、`KEYSTORE_PASS` 覆盖默认路径。编译出包：

```sh
bash apk/build.sh
# 产物：apk/build/DSH.apk
```

改图标：替换 `apk/res/mipmap-*/ic_launcher.png`（可用 `python3 apk/make_icons.py <原图路径>` 裁剪生成四档尺寸）。

> `apk/dsh.jks` 是签名密钥，已从版本控制排除。丢失后无法覆盖安装，必须卸载重装。

## 关键 Patch

dsh 官方不支持 Android，运行时 `process.platform === "android"` 会让多处平台判断失效。仓库内保留了修复用的文件，并提供了 `apply-patches.sh` 一键重打补丁：

| 问题 | 症状 | 处理 |
|---|---|---|
| `node-pty` 预编译 ABI 不兼容 | `dlopen failed: cannot locate symbol "_Unwind_Resume"` | Termux 的 `libc++_shared.so` 不含该符号，用官方源码自行编译 `pty.node` 替换 |
| `node-addon-require-builtin` 无 Android 绑定 | `No usable native binding found` | 改用 `--expose-internals` 走 `require('internal/...')`，见 `patched-require-builtin.js` / `patch-bootstrap.py` |
| `flock` 不支持 android-arm64 | 会话创建即崩 `flock is not supported on android-arm64` | `patched-flock.js` 降级为进程内空实现 |
| cmake 无法通过包管理器安装 | Termux 禁止 root 跑 `pkg`/`apt` | 手动下载 deb，用 Python 解 ar 归档后落盘（见 `archive/`） |

启动 dsh 必须带 `--expose-internals`：

```sh
node --expose-internals node_modules/@deepseek-ai/dsh/lib/bin.js web --no-open --port 3080
```

> 上述 patch 改的是 `node_modules`，**`npm install` 或升级 dsh 会被覆盖**，重新执行 `sh apply-patches.sh` 即可恢复。

## 屏幕操作工具

两个脚本用于让 agent 操作手机界面，不依赖无障碍服务：

| 工具 | 作用 |
|---|---|
| `list-nodes.py` | 列出当前屏幕所有带有效 bounds 的控件及中心坐标（安装为 `ui-list`，支持 `--limit`） |
| `find-tap-v2.py` | 按文本查找控件并输出 `TAP x y`（安装为 `ui-find`，支持 `--all` / `--index`） |

用法与注意事项见 `AGENTS.md`。早期探索阶段的诊断与分步脚本已归档在 `archive/` 目录。

## 踩过的坑

- **Magisk `service.d` 会并发触发多次**：在 FBE 加密设备上，多次调用同时等待解锁并在同一时刻执行 `pgrep -f`，会互相匹配到对方的 `pgrep` 进程导致全部误判“已运行”并退出。已通过 `flock` 互斥锁 + `[b]in/dsh-panel.py` 正则规避，并移除 2 分钟等待上限以支持久未解锁场景。
- **`bounds="[0,0][0,0]"` 的控件在屏幕外**，需要先滚动，点了也没有用。
- **`TextView` 配 `clickable="false"` 是正常的**，点击实际由父容器处理。
- **`input text` 不支持中文**，需要 ADBKeyboard 或剪贴板配合。
- **`pkill -f dsh-panel.py` 会匹配到执行该命令的 shell 自身**，导致后续命令不执行，改用 PID 或 `pgrep -f "[d]sh-panel.py"` 精确匹配。
- **开机自启不能用裸 `python3`**，Magisk 早期阶段 PATH 不含 Termux 的 bin，必须写绝对路径并等待目录就绪。
- **token 每次重启都变**，所以面板要动态从日志里解析，不要硬编码。
