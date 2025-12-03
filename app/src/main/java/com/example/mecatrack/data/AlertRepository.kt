package com.example.mecatrack.data

import kotlinx.coroutines.flow.Flow

class AlertRepository(private val dao: AlertDao) {
    suspend fun insert(alert: AlertEntity) = dao.insert(alert)
    fun getAllFlow(): Flow<List<AlertEntity>> = dao.getAllFlow()
    fun getByLevelFlow(level: String): Flow<List<AlertEntity>> = dao.getByLevelFlow(level)
    suspend fun clearAll() = dao.clearAll()
}