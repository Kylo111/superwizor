package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "shopping_items")
data class ShoppingItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val quantity: String? = null,        // "2 kg", "1 opakowanie", etc.
    val category: String? = null,        // "nabiał", "warzywa", "chemia" etc.
    val bought: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
