package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.library.Category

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
    fun toDomain(): Category = Category(
        id = id,
        name = name,
        displayOrder = displayOrder,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(category: Category): CategoryEntity = CategoryEntity(
            id = category.id,
            name = category.name,
            displayOrder = category.displayOrder,
            createdAt = category.createdAt
        )
    }
}
