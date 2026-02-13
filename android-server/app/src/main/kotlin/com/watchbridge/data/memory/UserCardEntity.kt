package com.watchbridge.data.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_card")
data class UserCardEntity(
    @PrimaryKey
    val key: String,                        // e.g. "contacts.ewelina.phone"
    val category: String,                   // "identity", "contacts", "transport", "interests", "places", "communication_style"
    val value: String,                      // JSON or plain text value
    val confidence: String = "confirmed",   // "confirmed" | "inferred"
    val updatedAt: Long = System.currentTimeMillis()
)
