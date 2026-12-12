package com.dollchestra.aperire.domain.system

/**
 * 诊断日志导出与落盘前的统一隐私脱敏工具。
 */
object DiagnosticLogSanitizer {

    private const val REDACTED = "[REDACTED]"
    private const val VIRTUAL_READER_HOST = "reader.aperire.local"

    private val authHeaderRegex = Regex(
        pattern = """(?i)\b(authorization\s*[:=]\s*)(?:basic|bearer|digest)\s+[^\s,;]+""",
    )
    private val bearerTokenRegex = Regex(
        pattern = """(?i)\b(bearer|basic)\s+[A-Za-z0-9._~+/=-]{8,}""",
    )
    private val sensitiveKeyValueRegex = Regex(
        pattern = """(?i)\b(password|passwd|pwd|secret|token|access_token|refresh_token|id_token|api_key|apikey)""" +
            """(\s*[:=]\s*)("[^"]*"|'[^']*'|[^\s,&;]+)""",
    )
    private val urlUserInfoRegex = Regex(
        pattern = """(https?://)([^/\s@]+)@""",
        option = RegexOption.IGNORE_CASE,
    )
    private val emailRegex = Regex(
        pattern = """\b([A-Za-z0-9._%+-])([A-Za-z0-9._%+-]*)(@[A-Za-z0-9.-]+\.[A-Za-z]{2,})\b""",
    )
    private val externalUrlRegex = Regex(
        pattern = """(https?://)([^/\s:?#]+)(:\d+)?([^\s]*)""",
        option = RegexOption.IGNORE_CASE,
    )

    fun sanitize(input: String): String {
        if (input.isEmpty()) return input
        var text = input
        text = authHeaderRegex.replace(text) { match ->
            "${match.groupValues[1]}$REDACTED"
        }
        text = bearerTokenRegex.replace(text) { match ->
            "${match.groupValues[1]} $REDACTED"
        }
        text = sensitiveKeyValueRegex.replace(text) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}$REDACTED"
        }
        text = urlUserInfoRegex.replace(text) { match ->
            "${match.groupValues[1]}***@"
        }
        text = emailRegex.replace(text) { match ->
            val firstChar = match.groupValues[1]
            val domain = match.groupValues[3]
            "$firstChar***$domain"
        }
        text = externalUrlRegex.replace(text) { match ->
            val scheme = match.groupValues[1]
            val host = match.groupValues[2]
            val port = match.groupValues[3]
            val rest = match.groupValues[4]
            if (host.equals(VIRTUAL_READER_HOST, ignoreCase = true)) {
                match.value
            } else {
                val maskedHost = maskHost(host)
                val sanitizedRest = stripQueryString(rest)
                "$scheme$maskedHost$port$sanitizedRest"
            }
        }
        return text
    }

    private fun maskHost(host: String): String {
        val cleanHost = host.substringAfterLast('@')
        val labels = cleanHost.split('.')
        if (labels.size < 2) return "***"
        val topSuffix = labels.takeLast(2).joinToString(".")
        return if (labels.size == 2) {
            val first = labels[0].firstOrNull()?.toString().orEmpty()
            "$first***.${labels[1]}"
        } else {
            "***.$topSuffix"
        }
    }

    private fun stripQueryString(pathAndQuery: String): String {
        val queryIdx = pathAndQuery.indexOf('?')
        return if (queryIdx >= 0) {
            "${pathAndQuery.substring(0, queryIdx)}?[REDACTED]"
        } else {
            pathAndQuery
        }
    }
}
