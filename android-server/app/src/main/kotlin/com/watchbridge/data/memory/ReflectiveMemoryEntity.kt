package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reflective_memory")
data class ReflectiveMemoryEntity(
    @PrimaryKey
    val id: Int = 1,                        // Singleton — always one active version
    val content: String,                    // Full Markdown blob
    val version: Int = 1,
    val compressedAt: Long? = null,
    val tokenCountEstimate: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)
