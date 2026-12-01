# dsh-android

在 Android 手机上通过 Termux 运行 DeepSeek Harness（dsh），并提供 Web 控制面板与桌面快捷方式。

需要Magisk root。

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


## 屏幕操作工具

两个脚本用于让 agent 操作手机界面，不依赖无障碍服务：

| 工具 | 作用 |
|---|---|
| `list-nodes.py` | 列出当前屏幕所有带有效 bounds 的控件及中心坐标（安装为 `ui-list`，支持 `--limit`） |
| `find-tap-v2.py` | 按文本查找控件并输出 `TAP x y`（安装为 `ui-find`，支持 `--all` / `--index`） |

用法与注意事项见 `AGENTS.md`。早期探索阶段的诊断与分步脚本已归档在 `archive/` 目录。
