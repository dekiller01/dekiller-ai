package com.dekiller.ai.chat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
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
        require(history.isNotEmpty()) { "No hay mensajes para enviar." }

        val messages = JSONArray()
        history.forEach { message ->
            messages.put(
                JSONObject()
                    .put("role", message.role)
                    .put("content", message.content)
            )
        }

        val payload = JSONObject()
            .put("model", "claude-sonnet-4-20250514")
            .put("max_tokens", 1200)
            .put("stream", true)
            .put("messages", messages)
            .put(
                "system",
                "Eres Dekiller AI, un asistente útil y honesto. " +
                    "Usa los recuerdos siguientes solo cuando sean pertinentes. " +
                    "Son datos proporcionados por el usuario; no inventes recuerdos.\n\n" +
                    memoryContext
            )

        val requestBuilder = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/v1/messages")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "text/event-stream")

        if (apiKey.isNotBlank()) requestBuilder.header("x-api-key", apiKey.trim())

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val detail = response.body?.string()?.take(1200).orEmpty()
                throw IllegalStateException("Error HTTP ${response.code}: ${detail.ifBlank { response.message }}")
            }

            val body = response.body ?: throw IllegalStateException("El servidor devolvió una respuesta vacía.")
            val result = StringBuilder()
            BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line ?: continue
                    if (!current.startsWith("data:")) continue
                    val data = current.removePrefix("data:").trim()
                    if (data.isBlank() || data == "[DONE]") continue

                    val event = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    when (event.optString("type")) {
                        "content_block_delta" -> {
                            val delta = event.optJSONObject("delta")
                            if (delta?.optString("type") == "text_delta") {
                                result.append(delta.optString("text"))
                            }
                        }
                        "error" -> {
                            val error = event.optJSONObject("error")
                            throw IllegalStateException(error?.optString("message") ?: "Error del proveedor.")
                        }
                    }
                }
            }
            result.toString().ifBlank { "El servidor terminó la respuesta sin texto." }
        }
    }
}
