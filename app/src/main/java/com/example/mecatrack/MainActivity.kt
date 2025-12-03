package com.example.mecatrack

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mecatrack.bluetooth.BtClient
import com.example.mecatrack.bluetooth.PacketParser
import com.example.mecatrack.data.AlertEntity
import com.example.mecatrack.ui.theme.MainViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import android.os.Build
import android.util.Log
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Job
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.filled.Chat
import com.example.mecatrack.chat.ChatScreen
import com.example.mecatrack.chat.ChatViewModel
import androidx.compose.ui.unit.times

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var btClient: BtClient
    private val scope = CoroutineScope(Dispatchers.Main)
    private var readJob: Job? = null

    // SharedPreferences para guardar configuración del vehículo y datos del widget
    private val prefs by lazy {
        getSharedPreferences("mecatrack_prefs", MODE_PRIVATE)
    }

    private val requestBtPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            Log.d("BtClient", "✅ Permisos Bluetooth otorgados")
            attemptConnect()
        } else {
            Log.e("BtClient", "❌ Permisos Bluetooth denegados")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        btClient = BtClient(this, "MecaTrack")

        setContent {
            val isConnected by viewModel.isConnected.collectAsState()
            val lastThree by viewModel.lastThreeFlow.collectAsState(initial = emptyList())
            val allAlerts by viewModel.allAlertsFlow.collectAsState(initial = emptyList())
            val todayCount by viewModel.todayCount.collectAsState(initial = 0)

            // Estados para configuración del vehículo
            val vehicleBrand = remember { mutableStateOf(prefs.getString("brand", "") ?: "") }
            val vehicleModel = remember { mutableStateOf(prefs.getString("model", "") ?: "") }
            val vehiclePlate = remember { mutableStateOf(prefs.getString("plate", "") ?: "") }

            // 🔹 Sincronizar datos para el widget (alertas del día + estado de conexión)
            LaunchedEffect(todayCount, isConnected) {
                prefs.edit().apply {
                    putInt("widget_todayCount", todayCount)
                    putBoolean("widget_isConnected", isConnected)
                    apply()
                }
            }

            MecaTrackApp(
                onConnectClicked = { onConnectPressed() },
                onDisconnectClicked = { onDisconnectPressed() },
                isConnected = isConnected,
                todayCount = todayCount,
                lastThree = lastThree,
                allAlerts = allAlerts,
                vehicleBrand = vehicleBrand.value,
                vehicleModel = vehicleModel.value,
                vehiclePlate = vehiclePlate.value,
                onSaveVehicle = { brand, model, plate ->
                    prefs.edit().apply {
                        putString("brand", brand)
                        putString("model", model)
                        putString("plate", plate)
                        apply()
                    }
                    vehicleBrand.value = brand
                    vehicleModel.value = model
                    vehiclePlate.value = plate
                }
            )
        }
    }

    private fun onConnectPressed() {
        Log.d("BtClient", "Verificando permisos Bluetooth...")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val permisos = arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
            requestBtPermissions.launch(permisos)
        } else {
            val permisos = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            requestBtPermissions.launch(permisos)
        }
    }

    private fun attemptConnect() {
        scope.launch {
            Log.d("BtClient", "Intentando conectar a MecaTrack...")
            val ok = btClient.connect()
            viewModel.setConnectionState(ok)
            if (ok) {
                Log.d("BtClient", "✅ Conectado exitosamente")
                readJob = scope.launch {
                    btClient.readData { message ->
                        Log.d("BtClient", "Datos recibidos: $message")
                        val vibrationValue = PacketParser.parseVibration(message)
                        vibrationValue?.let { viewModel.processIncomingVibration(it) }
                    }
                }
            } else {
                Log.e("BtClient", "❌ Error al conectar. Verifica que el ESP32 esté encendido y cercano.")
                viewModel.setConnectionState(false)
            }
        }
    }

    private fun onDisconnectPressed() {
        readJob?.cancel()
        btClient.close()
        viewModel.setConnectionState(false)
        Log.d("BtClient", "Desconectado")
    }

    override fun onDestroy() {
        super.onDestroy()
        onDisconnectPressed()
    }
}

/* ---------- UI Composables ---------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MecaTrackApp(
    onConnectClicked: () -> Unit,
    onDisconnectClicked: () -> Unit,
    isConnected: Boolean,
    todayCount: Int,
    lastThree: List<AlertEntity>,
    allAlerts: List<AlertEntity>,
    vehicleBrand: String,
    vehicleModel: String,
    vehiclePlate: String,
    onSaveVehicle: (String, String, String) -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }

    // 🔹 ViewModel del chatbot (Gemini)
    val chatViewModel: ChatViewModel = viewModel()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("MecaTrack", color = Color.White) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color(0xFF1A1A3E))
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF1A1A3E)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = {
                        Icon(
                            Icons.Default.Wifi,
                            contentDescription = null,
                            tint = if (selectedTab == 0) Color(0xFF158EFD) else Color.White
                        )
                    },
                    label = {
                        Text(
                            "Conexión",
                            color = if (selectedTab == 0) Color(0xFF158EFD) else Color.White
                        )
                    }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        Icon(
                            Icons.Default.Home,
                            contentDescription = null,
                            tint = if (selectedTab == 1) Color(0xFF158EFD) else Color.White
                        )
                    },
                    label = {
                        Text(
                            "Inicio",
                            color = if (selectedTab == 1) Color(0xFF158EFD) else Color.White
                        )
                    }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = {
                        Icon(
                            Icons.AutoMirrored.Filled.List,
                            contentDescription = null,
                            tint = if (selectedTab == 2) Color(0xFF158EFD) else Color.White
                        )
                    },
                    label = {
                        Text(
                            "Historial",
                            color = if (selectedTab == 2) Color(0xFF158EFD) else Color.White
                        )
                    }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = {
                        Icon(
                            Icons.Default.BarChart,
                            contentDescription = null,
                            tint = if (selectedTab == 3) Color(0xFF158EFD) else Color.White
                        )
                    },
                    label = {
                        Text(
                            "Gráficos",
                            color = if (selectedTab == 3) Color(0xFF158EFD) else Color.White
                        )
                    }
                )

                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = null,
                            tint = if (selectedTab == 4) Color(0xFF158EFD) else Color.White
                        )
                    },
                    label = {
                        Text(
                            "Config",
                            color = if (selectedTab == 4) Color(0xFF158EFD) else Color.White
                        )
                    }
                )

                // 🔹 Nuevo tab: Asistente (Chatbot Gemini)
                NavigationBarItem(
                    selected = selectedTab == 5,
                    onClick = { selectedTab = 5 },
                    icon = {
                        Icon(
                            Icons.Default.Chat,
                            contentDescription = null,
                            tint = if (selectedTab == 5) Color(0xFF158EFD) else Color.White
                        )
                    },
                    label = {
                        Text(
                            "Asistente",
                            color = if (selectedTab == 5) Color(0xFF158EFD) else Color.White
                        )
                    }
                )
            }
        }
    ) { padding ->

        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(Color(0xFF101020))
        ) {
            when (selectedTab) {
                0 -> HomeScreen(onConnectClicked, onDisconnectClicked, isConnected)
                1 -> ConnectionScreen(
                    isConnected,
                    todayCount,
                    lastThree,
                    vehicleBrand,
                    vehicleModel,
                    vehiclePlate
                )
                2 -> HistoryScreen(allAlerts)
                3 -> GraphicsScreen(allAlerts)
                4 -> ConfigScreen(vehicleBrand, vehicleModel, vehiclePlate, onSaveVehicle)
                5 -> ChatScreen(chatViewModel = chatViewModel) // 🔹 Chatbot con Gemini
            }
        }
    }
}

@Composable
fun HomeScreen(
    onConnectClicked: () -> Unit,
    onDisconnectClicked: () -> Unit,
    isConnected: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .background(Color(0xFF101020)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(40.dp))

        Image(
            painter = painterResource(id = R.drawable.mecalogonb),
            contentDescription = null,
            modifier = Modifier.size(300.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))
        Text("Bienvenido", fontSize = 22.sp, color = Color.White)
        Spacer(modifier = Modifier.height(48.dp))

        Button(
            onClick = {
                if (isConnected) {
                    onDisconnectClicked()
                } else {
                    onConnectClicked()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isConnected) Color(0xFFFF4444) else Color(0xFF158EFD)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.bluetooth),
                    contentDescription = "Bluetooth Icon",
                    modifier = Modifier
                        .size(70.dp)
                        .padding(end = 8.dp)
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (isConnected) "Desconectar" else "Conectar",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Dispositivo", color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun ConnectionScreen(
    isConnected: Boolean,
    todayCount: Int,
    lastThree: List<AlertEntity>,
    vehicleBrand: String,
    vehicleModel: String,
    vehiclePlate: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .background(Color(0xFF101020))
            .verticalScroll(rememberScrollState())
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Mostrar marca y modelo si están configurados
                if (vehicleBrand.isNotEmpty() && vehicleModel.isNotEmpty()) {
                    Text(
                        "$vehicleBrand $vehicleModel",
                        fontSize = 18.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    if (vehiclePlate.isNotEmpty()) {
                        Text("Placa: $vehiclePlate", fontSize = 14.sp, color = Color.Gray)
                    }
                } else {
                    Text("Vehículo", fontSize = 18.sp, color = Color.White)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val color = if (isConnected) Color.Green else Color.Red
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(color, shape = RoundedCornerShape(6.dp))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isConnected) "Conectado · MecaTrack" else "No conectado",
                        color = color
                    )
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Alertas detectadas hoy", color = Color.Gray)
                Spacer(modifier = Modifier.height(8.dp))
                Text(todayCount.toString(), fontSize = 42.sp, color = Color(0xFF158EFD))
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
            Icon(Icons.Default.Notifications, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Alertas recientes", color = Color.White, fontSize = 18.sp)
        }

        if (lastThree.isEmpty()) {
            Text("No hay alertas", color = Color.White, modifier = Modifier.padding(8.dp))
        } else {
            lastThree.forEach {
                AlertRowWithColor(it)
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(allAlerts: List<AlertEntity>) {
    var filter by remember { mutableStateOf("TODAS") }
    val filtered = when (filter) {
        "ANORMAL" -> allAlerts.filter { it.level == "ANORMAL" }
        "CRITICA" -> allAlerts.filter { it.level == "CRITICA" }
        else -> allAlerts
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .background(Color(0xFF101020))
    ) {
        Text("Filtros", fontSize = 22.sp, color = Color.White)
        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("TODAS", "ANORMAL", "CRITICA").forEach { level ->
                Button(
                    onClick = { filter = level },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (filter == level) Color(0xFF158EFD) else Color(0xFF1A1A3E)
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(level, color = Color.White, fontSize = 14.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        LazyColumn {
            items(filtered) { AlertRowWithColor(it) }
        }
    }
}

fun getTimeAgo(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    val minutes = diff / (1000 * 60)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 60 -> "Hace $minutes min"
        hours < 24 -> "Hace $hours h"
        else -> "Hace $days días"
    }
}

@Composable
fun AlertRowWithColor(alert: AlertEntity) {
    val alertColor = when (alert.level) {
        "CRITICA" -> Color(0xFFFF4444)
        "ANORMAL" -> Color(0xFFFFA500)
        else -> Color.Gray
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(60.dp)
                        .background(alertColor, shape = RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(alert.level, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Vibración: %.2f".format(alert.value), color = Color.Gray, fontSize = 12.sp)
                    Text(getTimeAgo(alert.timestamp), color = Color.Gray, fontSize = 11.sp)
                }
            }

            // Mostrar descripción realista
            if (alert.description.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    alert.description,
                    color = alertColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun GraphicsScreen(allAlerts: List<AlertEntity>) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .background(Color(0xFF101020))
            .verticalScroll(rememberScrollState())
    ) {
        // Gráfico 1: Tipo de vibración más frecuente
        Text("Tipo de Vibración más Frecuente", fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(12.dp))

        val vibrationCounts = mapOf(
            "Anormal" to allAlerts.count { it.level == "ANORMAL" },
            "Crítica" to allAlerts.count { it.level == "CRITICA" }
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                // Gráfico lineal simple
                LineChartVibration(vibrationCounts)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Resumen Estadístico
        Text("Resumen Estadístico", fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(12.dp))

        val stats = calculateVibrationStats(allAlerts)

        // Grid de estadísticas
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatCard(
                title = "Promedio",
                value = "%.2f".format(stats.average),
                color = Color(0xFF158EFD),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                title = "Máximo",
                value = "%.2f".format(stats.max),
                color = Color(0xFFFF4444),
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatCard(
                title = "Mínimo",
                value = "%.2f".format(stats.min),
                color = Color(0xFF4CAF50),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                title = "Desv. Est.",
                value = "%.2f".format(stats.stdDev),
                color = Color(0xFFFFA500),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Total de alertas
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Total de Alertas", color = Color.Gray, fontSize = 14.sp)
                    Text("${allAlerts.size}", fontSize = 32.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
                Icon(
                    Icons.Default.Notifications,
                    contentDescription = null,
                    tint = Color(0xFF158EFD),
                    modifier = Modifier.size(48.dp)
                )
            }
        }
    }
}

@Composable
fun LineChartVibration(data: Map<String, Int>) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101020)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Eje Y (valores)
            Text("4+", color = Color.Gray, fontSize = 12.sp)
            Text("3", color = Color.Gray, fontSize = 12.sp)
            Text("2", color = Color.Gray, fontSize = 12.sp)
            Text("1", color = Color.Gray, fontSize = 12.sp)
            Text("0", color = Color.Gray, fontSize = 12.sp)
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 30.dp, end = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            val maxValue = (data.values.maxOrNull() ?: 1).coerceAtLeast(1)

            data.forEach { (label, count) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    // Barra
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height((count.toFloat() / maxValue) * 150.dp)
                            .background(
                                color = if (label == "Anormal") Color(0xFFFFA500) else Color(0xFFFF4444),
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    // Etiqueta
                    Text(label, color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun StatCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.height(100.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = Color.Gray, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                value,
                color = color,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

data class VibrationStats(
    val average: Float,
    val max: Float,
    val min: Float,
    val stdDev: Float
)

fun calculateVibrationStats(alerts: List<AlertEntity>): VibrationStats {
    if (alerts.isEmpty()) {
        return VibrationStats(0f, 0f, 0f, 0f)
    }

    val values = alerts.map { it.value }
    val average = values.average().toFloat()
    val max = values.maxOrNull() ?: 0f
    val min = values.minOrNull() ?: 0f

    // Calcular desviación estándar
    val variance = values.map { (it - average) * (it - average) }.average()
    val stdDev = kotlin.math.sqrt(variance).toFloat()

    return VibrationStats(average, max, min, stdDev)
}

@Composable
fun LineChartDays(dayData: List<Pair<String, Int>>) {
    // Función legacy - ya no se usa
}

fun calculateDayAlerts(alerts: List<AlertEntity>): List<Pair<String, Int>> {
    // Función legacy - ya no se usa
    return emptyList()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(
    currentBrand: String,
    currentModel: String,
    currentPlate: String,
    onSave: (String, String, String) -> Unit
) {
    var selectedBrand by remember { mutableStateOf(currentBrand) }
    var selectedModel by remember { mutableStateOf(currentModel) }
    var plate by remember { mutableStateOf(currentPlate) }
    var expandedBrand by remember { mutableStateOf(false) }
    var expandedModel by remember { mutableStateOf(false) }

    // Catálogo de marcas y modelos
    val carBrands = mapOf(
        "Audi" to listOf("A3", "A4", "A6", "Q3", "Q5", "Q7", "TT"),
        "Toyota" to listOf("Corolla", "Camry", "RAV4", "Hilux", "Yaris", "Prius"),
        "Hyundai" to listOf("Elantra", "Tucson", "Santa Fe", "Accent", "Kona", "i10"),
        "BMW" to listOf("Serie 3", "Serie 5", "X3", "X5", "M3", "Z4"),
        "Mercedes-Benz" to listOf("Clase A", "Clase C", "Clase E", "GLA", "GLC", "GLE"),
        "Ford" to listOf("Focus", "Mustang", "Explorer", "F-150", "Escape", "Ranger"),
        "Chevrolet" to listOf("Spark", "Cruze", "Malibu", "Equinox", "Tahoe", "Silverado"),
        "Honda" to listOf("Civic", "Accord", "CR-V", "HR-V", "Fit", "Pilot"),
        "Nissan" to listOf("Sentra", "Altima", "Rogue", "X-Trail", "Kicks", "Frontier"),
        "Mazda" to listOf("Mazda3", "Mazda6", "CX-3", "CX-5", "CX-9", "MX-5")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .background(Color(0xFF101020))
            .verticalScroll(rememberScrollState())
    ) {
        Text("Configuración del Vehículo", fontSize = 22.sp, color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))

        // Selector de Marca
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Marca del vehículo", color = Color.Gray, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(8.dp))

                ExposedDropdownMenuBox(
                    expanded = expandedBrand,
                    onExpandedChange = { expandedBrand = !expandedBrand }
                ) {
                    OutlinedTextField(
                        value = selectedBrand.ifEmpty { "Seleccionar marca" },
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF101020),
                            unfocusedContainerColor = Color(0xFF101020),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = expandedBrand,
                        onDismissRequest = { expandedBrand = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Sin seleccionar") },
                            onClick = {
                                selectedBrand = ""
                                selectedModel = ""
                                expandedBrand = false
                            }
                        )
                        carBrands.keys.forEach { brand ->
                            DropdownMenuItem(
                                text = { Text(brand) },
                                onClick = {
                                    selectedBrand = brand
                                    selectedModel = "" // Resetear modelo al cambiar marca
                                    expandedBrand = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // Selector de Modelo (solo si hay marca seleccionada)
        if (selectedBrand.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Modelo", color = Color.Gray, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    ExposedDropdownMenuBox(
                        expanded = expandedModel,
                        onExpandedChange = { expandedModel = !expandedModel }
                    ) {
                        OutlinedTextField(
                            value = selectedModel.ifEmpty { "Seleccionar modelo" },
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color(0xFF101020),
                                unfocusedContainerColor = Color(0xFF101020),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                        ExposedDropdownMenu(
                            expanded = expandedModel,
                            onDismissRequest = { expandedModel = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Sin seleccionar") },
                                onClick = {
                                    selectedModel = ""
                                    expandedModel = false
                                }
                            )
                            carBrands[selectedBrand]?.forEach { model ->
                                DropdownMenuItem(
                                    text = { Text(model) },
                                    onClick = {
                                        selectedModel = model
                                        expandedModel = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Input de Placa
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Placa del vehículo", color = Color.Gray, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = plate,
                    onValueChange = { plate = it.uppercase() },
                    placeholder = { Text("Ej: ABC-123", color = Color.Gray) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF101020),
                        unfocusedContainerColor = Color(0xFF101020),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
        }

        // Botón Guardar
        Button(
            onClick = {
                onSave(selectedBrand, selectedModel, plate)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF158EFD)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Guardar Configuración", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Vista previa
        if (selectedBrand.isNotEmpty() || plate.isNotEmpty()) {
            Text("Vista previa:", fontSize = 14.sp, color = Color.Gray)
            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A3E)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (selectedBrand.isNotEmpty() && selectedModel.isNotEmpty()) {
                        Text(
                            "$selectedBrand $selectedModel",
                            fontSize = 16.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        if (plate.isNotEmpty()) {
                            Text("Placa: $plate", fontSize = 14.sp, color = Color.Gray)
                        }
                    } else if (plate.isNotEmpty()) {
                        Text("Vehículo", fontSize = 16.sp, color = Color.White)
                        Text("Placa: $plate", fontSize = 14.sp, color = Color.Gray)
                    } else {
                        Text("Vehículo", fontSize = 16.sp, color = Color.White)
                    }
                }
            }
        }
    }
}
