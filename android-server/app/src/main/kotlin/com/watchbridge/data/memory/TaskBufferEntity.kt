package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "task_buffer")
data class TaskBufferEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sessionId: String,
    val role: String,              // "user", "assistant", "tool_call", "tool_result"
    val content: String,
    val toolName: String? = null,  // Only for tool_call / tool_result roles
    val timestamp: Long = System.currentTimeMillis()
)
