package com.dollchestra.aperire.domain.model

sealed interface BookshelfCategory {
    /** 稳定、中立、不依赖系统语言的持久化唯一键 */
    val key: String

    sealed class BuiltIn(
        override val key: String
    ) : BookshelfCategory

    data object All : BuiltIn(key = "all")
    data object Author : BuiltIn(key = "author")
    data object Series : BuiltIn(key = "series")

    data class Custom(val name: String) : BookshelfCategory {
        override val key: String get() = "$PREFIX$name"

        companion object {
            const val PREFIX = "custom:"
        }
    }

    companion object {
        val BUILT_IN: List<BookshelfCategory> = listOf(All, Author, Series)

        /**
         * 解析持久化键，包含向前兼容逻辑（兼容旧版本存入的 "ALL", "作者", "系列" 等硬编码字符串）
         */
        fun fromKey(rawKey: String): BookshelfCategory {
            return when (rawKey) {
                All.key, "ALL" -> All
                Author.key, "作者", "Author" -> Author
                Series.key, "系列", "Series" -> Series
                else -> {
                    val name = if (rawKey.startsWith(Custom.PREFIX)) {
                        rawKey.removePrefix(Custom.PREFIX)
                    } else {
                        rawKey
                    }
                    Custom(name)
                }
            }
        }
    }
}
