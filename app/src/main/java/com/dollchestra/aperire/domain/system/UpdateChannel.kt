package com.dollchestra.aperire.domain.system

enum class UpdateChannel {
    STABLE,
    PREVIEW,
    NIGHTLY;

    companion object {
        val selectableChannels: List<UpdateChannel> = listOf(STABLE, PREVIEW)

        fun fromNameOrDefault(raw: String?): UpdateChannel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STABLE
    }
}
