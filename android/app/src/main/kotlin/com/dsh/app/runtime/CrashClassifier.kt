package com.dsh.app.runtime

enum class FailureKind(val label: String, val countsTowardSafeMode: Boolean) {
    NO_SPACE("存储空间不足", false),
    OOM("内存溢出 (V8 Heap OOM)", true),
    STARTUP_FAILED("启动阶段崩溃", true),
    CRASHED_EARLY("就绪后短时崩溃", true),
    CRASHED_LATE("运行中异常退出", false),
    KILLED("被系统终止 (LMK/省电)", false),
}

data class RunFailure(
    val kind: FailureKind,
    val exitCode: Int,
    val summary: String,
    val safeMode: Boolean,
    val upSeconds: Long?,
    val timestampMs: Long = System.currentTimeMillis(),
)

object CrashClassifier {
    const val EARLY_WINDOW_MS = 120_000L

    private val noSpaceRegex = Regex("""ENOSPC|No space left on device""", RegexOption.IGNORE_CASE)
    private val oomRegex = Regex("""JavaScript heap out of memory|Allocation failed""", RegexOption.IGNORE_CASE)
    private val fatalRegex = Regex(
        """dsh:\s*(startup failed|fatal)|ERR_FLOCK_UNSUPPORTED_PLATFORM|No usable native binding|dlopen failed|SyntaxError:|ReferenceError:|TypeError:|Error:""",
        RegexOption.IGNORE_CASE,
    )

    fun classify(
        exitCode: Int,
        wasReady: Boolean,
        upMs: Long?,
        recentLines: List<String>,
        safeMode: Boolean,
    ): RunFailure {
        val redacted = recentLines.map { LogRedactor.redact(it.trim()) }.filter { it.isNotEmpty() }
        val joined = redacted.joinToString("\n")

        val noSpaceLine = redacted.lastOrNull { noSpaceRegex.containsMatchIn(it) }
        if (noSpaceLine != null) {
            return RunFailure(FailureKind.NO_SPACE, exitCode, noSpaceLine, safeMode, upMs?.div(1000))
        }

        val oomLine = redacted.lastOrNull { oomRegex.containsMatchIn(it) }
        if (oomLine != null) {
            return RunFailure(FailureKind.OOM, exitCode, oomLine, safeMode, upMs?.div(1000))
        }

        val fatalLine = redacted.lastOrNull { fatalRegex.containsMatchIn(it) }
        if (fatalLine != null) {
            val kind = when {
                !wasReady -> FailureKind.STARTUP_FAILED
                upMs != null && upMs < EARLY_WINDOW_MS -> FailureKind.CRASHED_EARLY
                else -> FailureKind.CRASHED_LATE
            }
            return RunFailure(kind, exitCode, fatalLine, safeMode, upMs?.div(1000))
        }

        val fallback = redacted.lastOrNull() ?: "进程退出 (exitCode=$exitCode)"
        val kind = if (!wasReady && exitCode != 0 && exitCode != 137 && exitCode != 143) {
            FailureKind.STARTUP_FAILED
        } else if (joined.isEmpty() || exitCode == 137 || exitCode == 143) {
            FailureKind.KILLED
        } else {
            FailureKind.KILLED
        }
        return RunFailure(kind, exitCode, fallback, safeMode, upMs?.div(1000))
    }
}
