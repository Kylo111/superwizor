package com.watchbridge.data

import kotlinx.coroutines.flow.Flow

class MessageRepository(private val messageDao: MessageDao) {
    val allMessages: Flow<List<MessageEntity>> = messageDao.getAllMessages()

    suspend fun insert(message: MessageEntity): Long {
        return messageDao.insert(message)
    }

    suspend fun getLastMessage(): MessageEntity? {
        return messageDao.getLastMessage()
    }

    suspend fun getMessageCount(): Int {
        return messageDao.getMessageCount()
    }
}