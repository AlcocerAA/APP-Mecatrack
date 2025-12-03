package com.example.mecatrack.ui.theme

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mecatrack.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.*

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: AlertRepository

    // Estado de conexión Bluetooth
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    // Cantidad de vibraciones detectadas hoy
    private val _todayCount = MutableStateFlow(0)
    val todayCount: StateFlow<Int> = _todayCount.asStateFlow()

    // Flujo de todas las alertas
    val allAlertsFlow: Flow<List<AlertEntity>>

    // Flujo de las últimas tres alertas
    val lastThreeFlow: Flow<List<AlertEntity>>

    // Mensajes realistas para simulación
    private val anormalMessages = listOf(
        "Vibración anormal detectada en las cintas",
        "Anomalía en el motor principal",
        "Vibración irregular en la transmisión",
        "Desbalance detectado en el eje",
        "Fricción anormal en rodillos",
        "Vibración anómala en poleas",
        "Holgura detectada en acoplamientos"
    )

    private val criticaMessages = listOf(
        "⚠️ CRÍTICA: Fallo inminente en motor",
        "⚠️ CRÍTICA: Ruptura de correa detectada",
        "⚠️ CRÍTICA: Desalineación severa",
        "⚠️ CRÍTICA: Fallo de rodamiento",
        "⚠️ CRÍTICA: Desequilibrio crítico",
        "⚠️ CRÍTICA: Daño estructural detectado",
        "⚠️ CRÍTICA: Parada emergente recomendada"
    )

    init {
        val dao = AppDatabase.getInstance(application).alertDao()
        repository = AlertRepository(dao)

        allAlertsFlow = repository.getAllFlow()

        // Las tres alertas más recientes
        lastThreeFlow = repository.getAllFlow()
            .map { it.take(3) }

        // Contador del día (solo ANORMAL y CRÍTICA)
        viewModelScope.launch {
            repository.getAllFlow().collect { alerts ->
                val today = Calendar.getInstance()
                val todayCount = alerts.count { alert ->
                    val cal = Calendar.getInstance().apply { timeInMillis = alert.timestamp }
                    cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                            cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) &&
                            (alert.level == "ANORMAL" || alert.level == "CRITICA")
                }
                _todayCount.value = todayCount
            }
        }
    }

    /** Actualiza el estado de conexión */
    fun setConnectionState(connected: Boolean) {
        _isConnected.value = connected
    }

    /**
     * Nueva sensibilidad (equilibrada)
     * 🔸 < 0.20f     = ruido -> ignorar
     * 🔸 0.20-1.20f  = ANORMAL
     * 🔸 >= 1.20f     = CRÍTICA
     */
    fun processIncomingVibration(value: Float) {
        val level: String
        val description: String

        when {
            // Ruido natural del sensor → ignorar
            value < 0.20f -> {
                return
            }

            // Vibración perceptible → alerta ANORMAL
            value < 1.20f -> {
                level = "ANORMAL"
                description = anormalMessages.random()
            }

            // Vibración fuerte → CRÍTICA
            else -> {
                level = "CRITICA"
                description = criticaMessages.random()
            }
        }

        val alert = AlertEntity(
            timestamp = System.currentTimeMillis(),
            value = value,
            level = level,
            description = description
        )

        viewModelScope.launch {
            repository.insert(alert)
        }

        // Incrementa contador
        _todayCount.value = _todayCount.value + 1
    }
}
