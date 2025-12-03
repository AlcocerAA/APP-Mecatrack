package com.example.mecatrack.bluetooth

object PacketParser {
    /**
     * Parsea valores de vibración simples
     * Espera formato: "0.25" o similar
     * Ignora valores que no sean válidos
     */
    fun parseVibration(packet: String): Float? {
        return try {
            val trimmed = packet.trim()

            // Ignorar paquetes vacíos
            if (trimmed.isEmpty()) return null

            // Intentar convertir a Float directamente
            val value = trimmed.toFloatOrNull()

            // Solo aceptar valores razonables (0 a 2.0)
            // Rechazar valores imposibles como 10, 22, etc
            if (value != null && value >= 0f && value <= 2.0f) {
                return value
            }

            // Si el valor está fuera de rango, ignorarlo (esos son errores de parseo)
            return null

        } catch (e: Exception) {
            null
        }
    }
}