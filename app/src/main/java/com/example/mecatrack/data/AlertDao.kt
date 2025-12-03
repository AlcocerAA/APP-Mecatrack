package com.example.mecatrack.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlertDao {
    @Insert
    suspend fun insert(alert: AlertEntity): Long

    @Query("SELECT * FROM alerts ORDER BY timestamp DESC")
    fun getAllFlow(): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts WHERE level = :level ORDER BY timestamp DESC")
    fun getByLevelFlow(level: String): Flow<List<AlertEntity>>

    @Query("DELETE FROM alerts")
    suspend fun clearAll(): Int

}