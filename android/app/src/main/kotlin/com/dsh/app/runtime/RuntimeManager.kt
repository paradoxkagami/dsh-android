package com.dsh.app.runtime

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

enum class EnginePhase {
    STOPPED,
    INSTALLING,
    STARTING,
    RUNNING,
    ERROR,
}

data class EngineSnapshot(
    val phase: EnginePhase = EnginePhase.STOPPED,
    val statusText: String = "未启动",
    val port: Int = 3080,
    val launchUrl: String? = null,
    val token: String? = null,
    val safeMode: Boolean = false,
    val consecutiveFailures: Int = 0,
    val lastFailure: RunFailure? = null,
    val hasBundledRuntime: Boolean = false,
    val runtimeVersion: String? = null,
    val logs: List<String> = emptyList(),
)

/**
 * Single source of truth for the local DSH Node.js engine inside app-private storage.
 */
class RuntimeManager(private val context: Context) {
    companion object {
        const val DEFAULT_PORT = 3080
        private const val MAX_LOG_LINES = 250
        private val TOKEN_REGEX = Regex("""https?://127\.0\.0\.1:\d+/\?token=([A-Za-z0-9_-]+)""")
    }

    val installer = RuntimeInstaller(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opMutex = Mutex()

    private val _state = MutableStateFlow(
        EngineSnapshot(
            hasBundledRuntime = installer.hasBundledArchive() || installer.nodeBinary().isFile,
            runtimeVersion = installer.installedVersion(),
        )
    )
    val state: StateFlow<EngineSnapshot> = _state.asStateFlow()

    @Volatile
    private var activeProcess: Process? = null
    @Volatile
    private var stoppingRequested = false
    @Volatile
    private var readyAtMs: Long? = null
    private val rawTail = ArrayDeque<String>(120)
    private val redactedLogs = ArrayDeque<String>(MAX_LOG_LINES)

    private fun appendLog(rawLine: String, isSystem: Boolean = false) {
        synchronized(rawTail) {
            if (rawTail.size >= 120) rawTail.removeFirst()
            rawTail.addLast(rawLine)
            val safe = if (isSystem) rawLine else LogRedactor.redact(rawLine)
            Log.i("DshRuntime", safe)
            if (redactedLogs.size >= MAX_LOG_LINES) redactedLogs.removeFirst()
            redactedLogs.addLast(safe)
            _state.value = _state.value.copy(logs = redactedLogs.toList())
        }
    }

    fun start(safeMode: Boolean = false) {
        scope.launch {
            opMutex.withLock {
                if (_state.value.phase == EnginePhase.RUNNING || _state.value.phase == EnginePhase.STARTING) {
                    return@withLock
                }
                stoppingRequested = false
                readyAtMs = null

                // Step 1: Ensure runtime is unpacked
                if (!installer.isInstalledAndCurrent() && installer.hasBundledArchive()) {
                    _state.value = _state.value.copy(
                        phase = EnginePhase.INSTALLING,
                        statusText = "首次启动，正在解压内置运行时…",
                    )
                    val res = installer.installFromAssets { msg ->
                        appendLog("[installer] $msg", isSystem = true)
                        _state.value = _state.value.copy(statusText = msg)
                    }
                    if (res.isFailure) {
                        val err = res.exceptionOrNull()?.message ?: "解压失败"
                        appendLog("[installer] ERROR: $err", isSystem = true)
                        _state.value = _state.value.copy(
                            phase = EnginePhase.ERROR,
                            statusText = err,
                            hasBundledRuntime = false,
                        )
                        return@withLock
                    }
                }

                val nodeBin = installer.nodeBinary()
                if (!nodeBin.isFile) {
                    val msg = "未检测到内置运行时，可先连接远程电脑主机，或构建包含 runtime-arm64.tar.gz 的完整 APK"
                    appendLog("[runtime] $msg", isSystem = true)
                    _state.value = _state.value.copy(
                        phase = EnginePhase.STOPPED,
                        statusText = msg,
                        hasBundledRuntime = false,
                    )
                    return@withLock
                }

                installer.ensureDirectories()
                val manifest = installer.readBundledManifest()
                val entryRel = manifest?.entry ?: "app/node_modules/@deepseek-ai/dsh/lib/bin.js"
                val entryFile = File(installer.engineDir, entryRel)
                if (!entryFile.isFile) {
                    val msg = "缺少 DSH 入口文件: ${entryFile.name}"
                    appendLog("[runtime] ERROR: $msg", isSystem = true)
                    _state.value = _state.value.copy(phase = EnginePhase.ERROR, statusText = msg)
                    return@withLock
                }

                _state.value = _state.value.copy(
                    phase = EnginePhase.STARTING,
                    statusText = if (safeMode) "正在以安全模式启动 DSH…" else "正在启动本机 DSH 引擎…",
                    safeMode = safeMode,
                    launchUrl = null,
                    token = null,
                    runtimeVersion = installer.installedVersion(),
                    hasBundledRuntime = true,
                )

                val args = mutableListOf(
                    nodeBin.absolutePath,
                    "--expose-internals",
                )
                val bootCache = installer.bootCacheFile()
                if (!safeMode && bootCache.isFile) {
                    args += "--import=${bootCache.absolutePath}"
                }
                args += listOf(
                    entryFile.absolutePath,
                    "web",
                    "--no-open",
                    "--host", "127.0.0.1",
                    "--port", DEFAULT_PORT.toString(),
                )
                if (safeMode) {
                    args += listOf("--profile", "rescue")
                }

                val pb = ProcessBuilder(args)
                    .directory(installer.appDir())
                    .redirectErrorStream(true)

                val env = pb.environment()
                env["HOME"] = installer.homeDir.absolutePath
                env["DSH_HOME"] = File(installer.homeDir, ".dsh").absolutePath
                env["TMPDIR"] = installer.tmpDir.absolutePath
                env["LD_LIBRARY_PATH"] = installer.libDir().absolutePath
                env["OPENSSL_CONF"] = "/dev/null"
                env["SSL_CERT_DIR"] = "/system/etc/security/cacerts"
                env["PATH"] = "${File(installer.engineDir, "bin").absolutePath}:/system/bin:/system/xbin"
                env["DSH_BOOT_CACHE"] = if (safeMode) "0" else "1"
                env["DSH_BOOT_CACHE_ROOTS"] = File(installer.appDir(), "node_modules").absolutePath

                appendLog("[runtime] launching: ${nodeBin.name} web :$DEFAULT_PORT (safeMode=$safeMode)", isSystem = true)

                try {
                    val proc = pb.start()
                    activeProcess = proc
                    monitorProcess(proc, safeMode)
                } catch (e: Exception) {
                    val msg = "启动进程失败: ${e.message}"
                    appendLog("[runtime] $msg", isSystem = true)
                    _state.value = _state.value.copy(phase = EnginePhase.ERROR, statusText = msg)
                }
            }
        }
    }

    private fun monitorProcess(proc: Process, safeMode: Boolean) {
        scope.launch {
            try {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val match = TOKEN_REGEX.find(line)
                        if (match != null && _state.value.phase != EnginePhase.RUNNING) {
                            val token = match.groupValues[1]
                            val url = "http://127.0.0.1:$DEFAULT_PORT/?token=$token"
                            readyAtMs = System.currentTimeMillis()
                            _state.value = _state.value.copy(
                                phase = EnginePhase.RUNNING,
                                statusText = if (safeMode) "安全模式运行中 :$DEFAULT_PORT" else "运行中 :$DEFAULT_PORT",
                                launchUrl = url,
                                token = token,
                                consecutiveFailures = 0,
                            )
                        }
                        appendLog(line)
                        line = reader.readLine()
                    }
                }
            } catch (_: Exception) {
                // Stream closed on process exit
            }

            val exitCode = try {
                proc.waitFor()
            } catch (_: Exception) {
                -1
            }

            if (activeProcess === proc) {
                activeProcess = null
            }

            if (stoppingRequested) {
                appendLog("[runtime] stopped cleanly (code=$exitCode)", isSystem = true)
                _state.value = _state.value.copy(
                    phase = EnginePhase.STOPPED,
                    statusText = "已停止",
                    launchUrl = null,
                    token = null,
                )
                return@launch
            }

            val upMs = readyAtMs?.let { System.currentTimeMillis() - it }
            val tailCopy = synchronized(rawTail) { rawTail.toList() }
            val failure = CrashClassifier.classify(
                exitCode = exitCode,
                wasReady = readyAtMs != null,
                upMs = upMs,
                recentLines = tailCopy,
                safeMode = safeMode,
            )
            val nextConsecutive = if (failure.kind.countsTowardSafeMode) {
                _state.value.consecutiveFailures + 1
            } else {
                _state.value.consecutiveFailures
            }
            appendLog("[runtime] exited: ${failure.kind.label} (code=$exitCode) — ${failure.summary}", isSystem = true)
            _state.value = _state.value.copy(
                phase = EnginePhase.ERROR,
                statusText = "${failure.kind.label} (code=$exitCode)",
                launchUrl = null,
                token = null,
                consecutiveFailures = nextConsecutive,
                lastFailure = failure,
            )
        }
    }

    fun stop() {
        scope.launch {
            opMutex.withLock {
                stoppingRequested = true
                val proc = activeProcess
                if (proc != null) {
                    appendLog("[runtime] stopping engine…", isSystem = true)
                    proc.destroy()
                    val exited = try {
                        proc.waitFor(4, TimeUnit.SECONDS)
                    } catch (_: Exception) {
                        false
                    }
                    if (!exited) {
                        proc.destroyForcibly()
                    }
                    activeProcess = null
                }
                _state.value = _state.value.copy(
                    phase = EnginePhase.STOPPED,
                    statusText = "已停止",
                    launchUrl = null,
                    token = null,
                )
            }
        }
    }

    fun restart(safeMode: Boolean = false) {
        scope.launch {
            opMutex.withLock {
                stoppingRequested = true
                activeProcess?.let { proc ->
                    proc.destroy()
                    if (!proc.waitFor(4, TimeUnit.SECONDS)) proc.destroyForcibly()
                }
                activeProcess = null
                _state.value = _state.value.copy(
                    phase = EnginePhase.STOPPED,
                    statusText = "正在重启…",
                    launchUrl = null,
                    token = null,
                )
            }
            start(safeMode = safeMode)
        }
    }

    fun buildDiagnosticsReport(): String {
        val snap = _state.value
        val stat = StatFs(context.filesDir.absolutePath)
        val freeMb = stat.availableBytes / (1024 * 1024)
        return buildString {
            appendLine("=== DSH Android Diagnostics ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(",")}")
            appendLine("Free Storage: ${freeMb} MB")
            appendLine("Runtime Version: ${snap.runtimeVersion ?: "not installed"}")
            appendLine("Phase: ${snap.phase} (safeMode=${snap.safeMode}, consecutiveFailures=${snap.consecutiveFailures})")
            snap.lastFailure?.let {
                appendLine("Last Failure: ${it.kind.label} (code=${it.exitCode}) — ${it.summary}")
            }
            appendLine("--- Recent Redacted Logs (last 80 lines) ---")
            snap.logs.takeLast(80).forEach { appendLine(it) }
        }
    }
}
