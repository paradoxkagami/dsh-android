package com.dsh.app.runtime

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.security.DigestInputStream
import java.security.MessageDigest

data class RuntimeManifest(
    val runtimeVersion: String,
    val abi: String,
    val asset: String,
    val sha256: String,
    val bytes: Long,
    val entry: String,
)

/**
 * Atomically extracts the bundled arm64 runtime (`assets/runtime-arm64.tar.gz`) into
 * app-private storage (`filesDir/runtime/engine`), preserving `filesDir/runtime/home`
 * across upgrades.
 */
class RuntimeInstaller(private val context: Context) {
    val runtimeRoot = File(context.filesDir, "runtime")
    val engineDir = File(runtimeRoot, "engine")
    val homeDir = File(runtimeRoot, "home")
    val tmpDir = File(runtimeRoot, "tmp")
    private val stagingDir = File(runtimeRoot, "staging")
    private val versionFile = File(runtimeRoot, "engine.version")

    fun nodeBinary(): File = File(engineDir, "bin/node")
    fun libDir(): File = File(engineDir, "lib")
    fun appDir(): File = File(engineDir, "app")
    fun bootCacheFile(): File = File(engineDir, "boot-cache.mjs")

    fun readBundledManifest(): RuntimeManifest? {
        return try {
            val text = context.assets.open("runtime-manifest.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(text)
            RuntimeManifest(
                runtimeVersion = obj.getString("runtimeVersion"),
                abi = obj.optString("abi", "arm64-v8a"),
                asset = obj.getString("asset"),
                sha256 = obj.optString("sha256", ""),
                bytes = obj.optLong("bytes", 0L),
                entry = obj.optString("entry", "app/node_modules/@deepseek-ai/dsh/lib/bin.js"),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun hasBundledArchive(): Boolean {
        val manifest = readBundledManifest() ?: return false
        return try {
            context.assets.open(manifest.asset).close()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun installedVersion(): String? =
        if (nodeBinary().isFile && versionFile.isFile) versionFile.readText().trim().ifEmpty { null } else null

    fun isInstalledAndCurrent(): Boolean {
        val manifest = readBundledManifest()
        val installed = installedVersion() ?: return false
        return if (manifest != null) installed == manifest.runtimeVersion else nodeBinary().isFile
    }

    fun ensureDirectories() {
        runtimeRoot.mkdirs()
        homeDir.mkdirs()
        tmpDir.mkdirs()
    }

    fun installFromAssets(onProgress: (String) -> Unit): Result<RuntimeManifest> {
        val manifest = readBundledManifest()
            ?: return Result.failure(IllegalStateException("APK 未内置 runtime-arm64.tar.gz（可使用远程主机，或通过 runtime-pack/build-runtime.sh 打包内嵌运行时）"))

        return try {
            ensureDirectories()
            if (isInstalledAndCurrent()) {
                return Result.success(manifest)
            }
            onProgress("正在准备解压内置运行时 v${manifest.runtimeVersion}…")
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            if (manifest.sha256.isNotBlank()) {
                onProgress("正在校验运行时包完整性…")
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                context.assets.open(manifest.asset).use { raw ->
                    var n = raw.read(buf)
                    while (n != -1) {
                        digest.update(buf, 0, n)
                        n = raw.read(buf)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(manifest.sha256, ignoreCase = true)) {
                    stagingDir.deleteRecursively()
                    return Result.failure(IllegalStateException("运行时包 SHA-256 校验失败"))
                }
            }

            var extractedFiles = 0
            context.assets.open(manifest.asset).use { rawStream ->
                GzipCompressorInputStream(BufferedInputStream(rawStream, 64 * 1024)).use { gzis ->
                    TarArchiveInputStream(gzis).use { tis ->
                        val canonicalRoot = stagingDir.canonicalPath + File.separator
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val name = entry.name.trimStart('/', '.')
                            if (name.isNotEmpty() && !name.contains("..")) {
                                val target = File(stagingDir, name)
                                val canonicalTarget = target.canonicalPath
                                if (canonicalTarget.startsWith(canonicalRoot)) {
                                    when {
                                        entry.isDirectory -> target.mkdirs()
                                        entry.isSymbolicLink -> {
                                            target.parentFile?.mkdirs()
                                            try {
                                                Files.deleteIfExists(target.toPath())
                                                Files.createSymbolicLink(target.toPath(), File(entry.linkName).toPath())
                                            } catch (_: Exception) {
                                                // Fallback handled if symlink creation unsupported
                                            }
                                        }
                                        else -> {
                                            target.parentFile?.mkdirs()
                                            FileOutputStream(target).use { out ->
                                                tis.copyTo(out, 32 * 1024)
                                            }
                                            if ((entry.mode and 0x49) != 0 || name.startsWith("bin/")) {
                                                target.setExecutable(true, false)
                                            }
                                            extractedFiles++
                                            if (extractedFiles % 250 == 0) {
                                                onProgress("已解压 $extractedFiles 个运行时文件…")
                                            }
                                        }
                                    }
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
            }

            onProgress("正在原子切换运行时目录…")
            val oldEngine = File(runtimeRoot, "engine.old")
            oldEngine.deleteRecursively()
            if (engineDir.exists()) {
                engineDir.renameTo(oldEngine)
            }
            if (!stagingDir.renameTo(engineDir)) {
                if (oldEngine.exists()) oldEngine.renameTo(engineDir)
                return Result.failure(IllegalStateException("无法切换 runtime/engine 目录"))
            }
            nodeBinary().setExecutable(true, false)
            // Relax SameSite=Strict -> Lax on local loopback auth cookie so external browser ACTION_VIEW redirects work on first hop
            val connJs = File(engineDir, "app/node_modules/@deepseek-ai/dsh-client-connection/lib/index.js")
            if (connJs.isFile) {
                val txt = connJs.readText()
                if (txt.contains("HttpOnly; SameSite=Strict")) {
                    connJs.writeText(txt.replace("HttpOnly; SameSite=Strict", "HttpOnly; SameSite=Lax"))
                }
            }
            versionFile.writeText(manifest.runtimeVersion)
            oldEngine.deleteRecursively()
            onProgress("内置运行时 v${manifest.runtimeVersion} 就绪（$extractedFiles 个文件）")
            Result.success(manifest)
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            Result.failure(e)
        }
    }
}
