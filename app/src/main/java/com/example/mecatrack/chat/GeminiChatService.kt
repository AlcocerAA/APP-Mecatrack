package com.example.mecatrack.chat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

object GeminiChatService {

    private const val GEMINI_URL =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

    // 🔹 Cliente HTTP con timeouts más grandes
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun sendMessage(messages: List<ChatMessage>): String = withContext(Dispatchers.IO) {
        val apiKey = GeminiConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) {
            throw IllegalStateException("No se configuró GEMINI_API_KEY en GeminiConfig.")
        }

        val bodyJson = buildRequestBody(messages)
        val request = Request.Builder()
            .url(GEMINI_URL)
            .addHeader("x-goog-api-key", apiKey)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    throw IOException("Error ${response.code}: $bodyString")
                }
                parseResponseText(bodyString)
            }
        } catch (e: SocketTimeoutException) {
            // 🔥 Timeout claro para el ViewModel
            throw IOException("La solicitud a Gemini tardó demasiado (timeout). Revisa tu conexión a internet e inténtalo de nuevo.")
        }
    }

    /**
     * Armamos el JSON de la conversación:
     * contents: [ systemInstruction, mensajes de usuario y modelo ]
     */
    private fun buildRequestBody(messages: List<ChatMessage>): String {
        val contentsArray = JSONArray()

        // 🔹 System prompt para que se comporte como asistente de MecaTrack
        val systemContent = JSONObject().apply {
            put("role", "user")
            put(
                "parts", JSONArray().put(
                    JSONObject().put(
                        "text",
                        """
                        Eres un asistente técnico del aplicativo MecaTrack.
                        Explica en lenguaje sencillo conceptos de vibraciones, alertas ANORMAL/CRÍTICA,
                        mantenimiento preventivo y recomendaciones para conductores u operadores.
                        Responde en español, de forma breve y clara.
                        """.trimIndent()
                    )
                )
            )
        }
        contentsArray.put(systemContent)

        // 🔹 Historial de chat
        messages.forEach { msg ->
            val role = if (msg.isUser) "user" else "model"
            val content = JSONObject().apply {
                put("role", role)
                put(
                    "parts", JSONArray().put(
                        JSONObject().put("text", msg.text)
                    )
                )
            }
            contentsArray.put(content)
        }

        val root = JSONObject().apply {
            put("contents", contentsArray)
        }

        return root.toString()
    }

    /**
     * Extrae el texto de:
     * candidates[0].content.parts[0].text
     */
    private fun parseResponseText(json: String): String {
        val root = JSONObject(json)
        if (!root.has("candidates")) return "No se recibió respuesta del modelo."

        val candidates = root.getJSONArray("candidates")
        if (candidates.length() == 0) return "No se recibió respuesta del modelo."

        val first = candidates.getJSONObject(0)
        val content = first.getJSONObject("content")
        val parts = content.getJSONArray("parts")
        if (parts.length() == 0) return "Respuesta vacía."

        val text = parts.getJSONObject(0).optString("text", "")
        return if (text.isBlank()) "Respuesta vacía." else text
    }
}
