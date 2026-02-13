package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "interaction_history")
data class InteractionHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val userMessage: String,
    val assistantResponse: String,
    val toolsUsed: String? = null,      // Comma-separated tool names
    val workerUsed: String? = null,     // Future worker name
    val sentiment: String = "neutral",  // "positive", "neutral", "negative"
    val success: Boolean = true,
    val sessionId: String,
    val timestamp: Long = System.currentTimeMillis()
)
