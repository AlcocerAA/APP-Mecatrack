package com.example.mecatrack.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alerts")
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val value: Float,           // valor de vibración recibido
    val level: String,          // "ANORMAL", "CRITICA"
    val description: String = "" // descripción realista del problema
)