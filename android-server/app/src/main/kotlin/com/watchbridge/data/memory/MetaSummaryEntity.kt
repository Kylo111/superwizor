package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "meta_summary")
data class MetaSummaryEntity(
    @PrimaryKey
    val id: Int = 1,                    // Singleton — one rolling summary
    val content: String,                // LLM-generated summary text
    val periodStart: Long,
    val periodEnd: Long,
    val updatedAt: Long = System.currentTimeMillis()
)
