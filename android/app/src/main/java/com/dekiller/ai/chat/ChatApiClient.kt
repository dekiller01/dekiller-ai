package com.dekiller.ai.chat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ChatApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun send(
        baseUrl: String,
        apiKey: String,
        history: List<ChatMessage>,
        memoryContext: String
    ): String = withContext(Dispatchers.IO) {
        require(baseUrl.startsWith("https://") || baseUrl.startsWith("http://10.0.2.2")) {
            "Usa una dirección HTTPS válida para el servidor."
        }
        val latestMessage = history.lastOrNull { it.role == "user" }?.content
            ?: throw IllegalArgumentException("No hay un mensaje del usuario para enviar.")

        // El servicio actualmente desplegado en Render es Express/Node y expone POST /chat.
        // apiKey se conserva en la firma por compatibilidad con la pantalla de conexión,
        // pero este endpoint existente no utiliza autenticación por token.
        val payload = JSONObject()
            .put("message", latestMessage)
            .put("memoryContext", memoryContext)

        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/chat")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    "Error HTTP ${response.code}: ${responseText.take(1200).ifBlank { response.message }}"
                )
            }
            val json = runCatching { JSONObject(responseText) }.getOrElse {
                throw IllegalStateException("El servidor respondió con un formato inesperado.")
            }
            json.optString("reply").takeIf { it.isNotBlank() }
                ?: json.optString("error").takeIf { it.isNotBlank() }?.let {
                    throw IllegalStateException(it)
                }
                ?: "El servidor no devolvió una respuesta."
        }
    }
}
