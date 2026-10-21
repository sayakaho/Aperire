package com.dollchestra.aperire.domain.model

/**
 * 书架顶部分类过滤胶囊密封类型体系。
 *
 * 多态划分为内置系统过滤视图（全部、包含作者、包含系列）与用户自定义分类。
 */
sealed interface BookshelfCategory {
    /** 稳定、中立、不依赖系统语言环境的唯一持久化键 */
    val key: String

    /**
     * 内置系统分类基类。
     */
    sealed class BuiltIn(
        override val key: String
    ) : BookshelfCategory

    /** 全部书籍 */
    data object All : BuiltIn(key = "all")
    /** 存在作者字段的书籍 */
    data object Author : BuiltIn(key = "author")
    /** 存在系列丛书字段的书籍 */
    data object Series : BuiltIn(key = "series")

    /**
     * 用户自定义动态书架分类。
     *
     * @property name 用户自定义的分类展示名称
     */
    data class Custom(val name: String) : BookshelfCategory {
        override val key: String get() = "$PREFIX$name"

        companion object {
            const val PREFIX = "custom:"
        }
    }

    companion object {
        /** 内置系统分类全集 */
        val BUILT_IN: List<BookshelfCategory> = listOf(All, Author, Series)

        /**
         * 依据持久化键反解析分类实体。
         *
         * @param rawKey 持久化的分类唯一键字符串
         * @return 对应的 [BookshelfCategory] 实例
         */
        fun fromKey(rawKey: String): BookshelfCategory {
            return when (rawKey) {
                All.key -> All
                Author.key -> Author
                Series.key -> Series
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
