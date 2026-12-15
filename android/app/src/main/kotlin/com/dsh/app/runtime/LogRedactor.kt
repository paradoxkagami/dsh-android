package com.dsh.app.runtime

/**
 * Redacts credentials, tokens, API keys, and PEM private keys before logs
 * are shown in the UI or exported in diagnostics.
 */
object LogRedactor {
    private const val MASK = "•••"

    private val ansiRegex = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
    private val pemBlockRegex = Regex(
        """-----BEGIN [A-Z0-9 ]{0,40}PRIVATE KEY-----[\s\S]*?(?:-----END [A-Z0-9 ]{0,40}PRIVATE KEY-----|$)"""
    )
    private val queryTokenRegex = Regex("""(?i)([?&](?:token|access_token|api_key|apikey|key)=)([^&\s'"]+)""")
    private val authHeaderRegex = Regex("""(?i)\b(Bearer|Basic)\s+([A-Za-z0-9._~+/=-]{8,})""")
    private val providerKeyRegex = Regex(
        """\b(?:sk-[A-Za-z0-9_-]{16,}|gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|npm_[A-Za-z0-9]{20,}|AIza[A-Za-z0-9_-]{30,}|AKIA[A-Z0-9]{16})\b"""
    )
    private val kvSecretRegex = Regex(
        """(?i)\b([A-Za-z0-9_.-]*(?:password|passwd|secret|api[_-]?key|apikey|access[_-]?token|refresh[_-]?token|cookie|token)[A-Za-z0-9_.-]*)(\s*[:=]\s*["']?)([^\s"',;}{]{6,})"""
    )

    fun redact(raw: String): String {
        var s = ansiRegex.replace(raw, "")
        s = pemBlockRegex.replace(s, "[PRIVATE KEY REDACTED]")
        s = queryTokenRegex.replace(s) { "${it.groupValues[1]}$MASK" }
        s = authHeaderRegex.replace(s) { "${it.groupValues[1]} $MASK" }
        s = providerKeyRegex.replace(s, MASK)
        s = kvSecretRegex.replace(s) { "${it.groupValues[1]}${it.groupValues[2]}$MASK" }
        return s
    }
}
