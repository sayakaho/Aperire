package com.dollchestra.aperire.domain.model.book

data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 书架顶部分类过滤胶囊密封类型体系。
 */
sealed interface BookshelfCategory {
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

        fun fromKey(rawKey: String): BookshelfCategory {
            return when (rawKey) {
                All.key -> All
                Author.key -> Author
                Series.key -> Series
                else -> {
                    if (rawKey.startsWith(Custom.PREFIX)) {
                        Custom(rawKey.removePrefix(Custom.PREFIX))
                    } else {
                        All
                    }
                }
            }
        }
    }
}
