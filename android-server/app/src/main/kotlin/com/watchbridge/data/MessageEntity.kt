package com.watchbridge.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val message: String,
    val hasPrefix: Boolean,
    val prefixId: String?,
    val timestamp: Long,
    val deviceId: String,
    val receivedAt: Long = System.currentTimeMillis()
)