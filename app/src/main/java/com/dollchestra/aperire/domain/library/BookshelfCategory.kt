package com.dollchestra.aperire.domain.library

data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 书籍与自定义书架分类之间的领域绑定关系。
 */
data class BookCategoryBinding(
    val bookId: Long,
    val categoryId: Long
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
