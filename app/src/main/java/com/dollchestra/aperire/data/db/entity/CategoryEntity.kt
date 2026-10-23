package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.library.Category

/**
 * 书架自定义分类持久化实体。
 *
 * @property createdAt 分类创建物理毫秒时间戳
 */
@Entity(
    tableName = "categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    /** 转换为领域模型 [Category] */
    fun toDomain(): Category = Category(
        id = id,
        name = name,
        displayOrder = displayOrder,
        createdAt = createdAt
    )

    companion object {
        /** 从领域模型转换生成分类实体 */
        fun fromDomain(category: Category): CategoryEntity = CategoryEntity(
            id = category.id,
            name = category.name,
            displayOrder = category.displayOrder,
            createdAt = category.createdAt
        )
    }
}
