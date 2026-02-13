package com.watchbridge.data.memory

import kotlinx.coroutines.flow.Flow

class MemoryRepository(private val memoryDao: MemoryDao) {

    // ──────────────────── UserCard ────────────────────

    suspend fun getAllUserCards(): List<UserCardEntity> = memoryDao.getAllUserCards()

    suspend fun getUserCardsByCategory(category: String): List<UserCardEntity> =
        memoryDao.getUserCardsByCategory(category)

    suspend fun getUserCardByKey(key: String): UserCardEntity? =
        memoryDao.getUserCardByKey(key)

    suspend fun upsertUserCard(entity: UserCardEntity) = memoryDao.upsertUserCard(entity)

    suspend fun upsertUserCards(entities: List<UserCardEntity>) = memoryDao.upsertUserCards(entities)

    suspend fun deleteUserCard(key: String) = memoryDao.deleteUserCard(key)

    // ──────────────────── ReflectiveMemory ────────────────────

    suspend fun getReflectiveMemory(): ReflectiveMemoryEntity? = memoryDao.getReflectiveMemory()

    suspend fun upsertReflectiveMemory(entity: ReflectiveMemoryEntity) =
        memoryDao.upsertReflectiveMemory(entity)

    // ──────────────────── TaskBuffer ────────────────────

    suspend fun getSessionBuffer(sessionId: String): List<TaskBufferEntity> =
        memoryDao.getSessionBuffer(sessionId)

    suspend fun getRecentBuffer(limit: Int = 20): List<TaskBufferEntity> =
        memoryDao.getRecentBuffer(limit)

    suspend fun insertBufferEntry(entity: TaskBufferEntity): Long =
        memoryDao.insertBufferEntry(entity)

    suspend fun clearSession(sessionId: String) = memoryDao.clearSession(sessionId)

    suspend fun trimBuffer(keep: Int = 50) = memoryDao.trimBuffer(keep)

    // ──────────────────── InteractionHistory ────────────────────

    suspend fun getRecentInteractions(limit: Int = 50): List<InteractionHistoryEntity> =
        memoryDao.getRecentInteractions(limit)

    fun observeInteractions(): Flow<List<InteractionHistoryEntity>> =
        memoryDao.observeInteractions()

    suspend fun insertInteraction(entity: InteractionHistoryEntity): Long =
        memoryDao.insertInteraction(entity)

    suspend fun getInteractionCount(): Int = memoryDao.getInteractionCount()

    suspend fun deleteOldInteractions(beforeTimestamp: Long) =
        memoryDao.deleteOldInteractions(beforeTimestamp)

    // ──────────────────── MetaSummary ────────────────────

    suspend fun getMetaSummary(): MetaSummaryEntity? = memoryDao.getMetaSummary()

    suspend fun upsertMetaSummary(entity: MetaSummaryEntity) = memoryDao.upsertMetaSummary(entity)

    // ──────────────────── TodoItems ────────────────────

    suspend fun getActiveTodos(): List<TodoItemEntity> = memoryDao.getActiveTodos()

    suspend fun getAllTodos(): List<TodoItemEntity> = memoryDao.getAllTodos()

    suspend fun insertTodo(entity: TodoItemEntity): Long = memoryDao.insertTodo(entity)

    suspend fun updateTodo(entity: TodoItemEntity) = memoryDao.updateTodo(entity)

    suspend fun completeTodo(id: Long) = memoryDao.completeTodo(id)

    suspend fun deleteTodo(id: Long) = memoryDao.deleteTodo(id)

    // ──────────────────── ShoppingItems ────────────────────

    suspend fun getActiveShoppingItems(): List<ShoppingItemEntity> =
        memoryDao.getActiveShoppingItems()

    suspend fun getAllShoppingItems(): List<ShoppingItemEntity> = memoryDao.getAllShoppingItems()

    suspend fun insertShoppingItem(entity: ShoppingItemEntity): Long =
        memoryDao.insertShoppingItem(entity)

    suspend fun updateShoppingItem(entity: ShoppingItemEntity) =
        memoryDao.updateShoppingItem(entity)

    suspend fun markBought(id: Long) = memoryDao.markBought(id)

    suspend fun clearBoughtItems() = memoryDao.clearBoughtItems()

    suspend fun deleteShoppingItem(id: Long) = memoryDao.deleteShoppingItem(id)
}
