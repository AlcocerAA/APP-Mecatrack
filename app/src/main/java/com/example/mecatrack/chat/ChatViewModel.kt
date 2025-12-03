package com.example.mecatrack.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ChatViewModel : ViewModel() {

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun sendMessage(text: String) {
        if (text.isBlank() || _isLoading.value) return

        // limpiar error anterior
        _error.value = null

        // agregar mensaje del usuario al historial
        _messages.value = _messages.value + ChatMessage(text, isUser = true)

        viewModelScope.launch {
            _isLoading.value = true
            try {
                // mandamos TODO el historial para mantener contexto
                val reply = GeminiChatService.sendMessage(_messages.value)
                _messages.value = _messages.value + ChatMessage(reply, isUser = false)
            } catch (e: Exception) {
                val msg = e.message ?: "Error desconocido al llamar a Gemini."
                _error.value = when {
                    msg.contains("timeout", ignoreCase = true) ->
                        "La solicitud a Gemini tardó demasiado. Revisa tu conexión a internet o inténtalo otra vez."
                    msg.contains("401") ->
                        "Error 401 (no autorizado). Revisa tu API key en GeminiConfig y que el proyecto tenga la API habilitada."
                    msg.contains("429") ->
                        "Límite de uso de la API alcanzado (429). Espera un momento y vuelve a intentarlo."
                    else -> msg
                }
            } finally {
                _isLoading.value = false
            }
        }
    }
}
