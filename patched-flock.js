/**
 * Android 降级实现。
 *
 * 原实现通过 @deepseek-ai/node-addon-system 的平台包加载原生 flock 绑定，
 * 而官方只在 linux / darwin 发布预编译产物，android-arm64 没有对应包，
 * 原代码会直接抛 ERR_FLOCK_UNSUPPORTED_PLATFORM。
 *
 * 这里退化为进程内空实现：单实例单用户场景下不会出现多进程并发写同一
 * session 的情况，因此去掉跨进程互斥不会造成数据损坏。代价是失去对
 * 「两个进程同时打开同一 session」的防护。
 *
 * 若官方后续发布 android 版本的 node-addon-system 预编译包，删除本文件
 * 的降级实现、恢复原版即可。
 */

export async function tryLockExclusive(fd) {
    return;
}
