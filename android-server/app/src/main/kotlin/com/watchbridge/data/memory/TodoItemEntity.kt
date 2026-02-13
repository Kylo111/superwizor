package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "todo_items")
data class TodoItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val description: String? = null,
    val priority: String = "normal",    // "low", "normal", "high", "urgent"
    val done: Boolean = false,
    val deadline: Long? = null,         // Optional Unix timestamp
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)
