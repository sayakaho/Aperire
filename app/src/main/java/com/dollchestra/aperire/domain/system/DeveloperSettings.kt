package com.dollchestra.aperire.domain.system

data class DeveloperSettings(
    val verboseLoggingEnabled: Boolean = false,
    val webViewDebuggingEnabled: Boolean = false,
    val readerDebugHudEnabled: Boolean = false,
    val disableWebViewPrewarm: Boolean = false,
    val showBookParseDiagnostics: Boolean = false,
    val expandedChapterPreload: Boolean = false,
) {
    companion object {
        val DEFAULT = DeveloperSettings()
    }
}
