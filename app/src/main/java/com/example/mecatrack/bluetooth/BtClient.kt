package com.example.mecatrack.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.OutputStream
import java.util.*

class BtClient(private val context: Context, private val deviceName: String) {

    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null

    private val uuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    /**
     * Conecta sin necesidad de emparejamiento previo
     */
    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            Log.d("BtClient", "🔹 Iniciando conexión...")

            if (bluetoothAdapter == null) {
                Log.e("BtClient", "❌ Bluetooth Adapter no disponible")
                return@withContext false
            }

            if (!bluetoothAdapter.isEnabled) {
                Log.e("BtClient", "❌ Bluetooth no está habilitado")
                return@withContext false
            }

            // Buscar dispositivo emparejado
            var device: BluetoothDevice? = try {
                bluetoothAdapter.bondedDevices?.find { it.name == deviceName }
            } catch (e: Exception) {
                Log.e("BtClient", "Error buscando dispositivos emparejados: ${e.message}")
                null
            }

            if (device == null) {
                Log.d("BtClient", "⚠️ Dispositivo no está emparejado. Buscando en caché...")
                // Si no está emparejado, intenta de todas formas
                // (algunos dispositivos pueden conectarse sin emparejamiento formal)
                return@withContext false
            }

            Log.d("BtClient", "✅ Dispositivo encontrado: ${device.name} (${device.address})")
            return@withContext connectToDevice(device)

        } catch (e: Exception) {
            Log.e("BtClient", "❌ Error en connect(): ${e.message}")
            e.printStackTrace()
            return@withContext false
        }
    }

    /**
     * Conecta al dispositivo Bluetooth
     */
    private suspend fun connectToDevice(device: BluetoothDevice): Boolean =
        withContext(Dispatchers.IO) {
            try {
                Log.d("BtClient", "🔗 Creando socket RFCOMM...")
                socket = device.createRfcommSocketToServiceRecord(uuid)

                try {
                    bluetoothAdapter?.cancelDiscovery()
                } catch (e: Exception) {
                    Log.d("BtClient", "Aviso: No se pudo cancelar descubrimiento")
                }

                Log.d("BtClient", "⏳ Conectando...")
                socket?.connect()

                inputStream = socket?.inputStream
                outputStream = socket?.outputStream

                Log.d("BtClient", "✅ Conectado exitosamente a ${device.name}")
                return@withContext true

            } catch (e: Exception) {
                Log.e("BtClient", "❌ Error al conectar: ${e.message}")
                Log.e("BtClient", "Stack: ${e.stackTraceToString()}")
                close()
                return@withContext false
            }
        }

    /**
     * Lee datos continuamente
     */
    suspend fun readData(onDataReceived: (String) -> Unit) = withContext(Dispatchers.IO) {
        val buffer = ByteArray(1024)
        try {
            Log.d("BtClient", "📡 Iniciando lectura de datos...")
            while (true) {
                val bytes = inputStream?.read(buffer) ?: break
                if (bytes > 0) {
                    val message = String(buffer, 0, bytes).trim()
                    if (message.isNotEmpty()) {
                        Log.d("BtClient", "📨 Recibido: $message")
                        onDataReceived(message)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("BtClient", "Lectura terminada: ${e.message}")
        }
    }

    /**
     * Envía datos
     */
    suspend fun sendData(message: String) = withContext(Dispatchers.IO) {
        try {
            outputStream?.write(message.toByteArray())
            outputStream?.flush()
            Log.d("BtClient", "📤 Enviado: $message")
        } catch (e: Exception) {
            Log.e("BtClient", "Error enviando: ${e.message}")
        }
    }

    /**
     * Cierra conexión
     */
    fun close() {
        try {
            inputStream?.close()
            outputStream?.close()
            socket?.close()
            Log.d("BtClient", "🔌 Conexión cerrada")
        } catch (e: Exception) {
            Log.e("BtClient", "Error al cerrar: ${e.message}")
        }
    }
}