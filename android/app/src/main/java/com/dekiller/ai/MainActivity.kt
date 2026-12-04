package com.dekiller.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dekiller.ai.chat.ChatApiClient
import com.dekiller.ai.chat.ChatMessage
import com.dekiller.ai.chat.ChatHistoryRepository
import com.dekiller.ai.memory.MemoryItem
import com.dekiller.ai.memory.MemoryRepository
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var memoryRepository: MemoryRepository
    private lateinit var chatHistoryRepository: ChatHistoryRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memoryRepository = MemoryRepository(applicationContext)
        chatHistoryRepository = ChatHistoryRepository(applicationContext)
        val conversationId = chatHistoryRepository.getOrCreateActiveConversation()
        setContent {
            MaterialTheme {
                DekillerApp(
                    repository = memoryRepository,
                    chatHistoryRepository = chatHistoryRepository,
                    conversationId = conversationId
                )
            }
        }
    }

    override fun onDestroy() {
        if (::memoryRepository.isInitialized) memoryRepository.close()
        if (::chatHistoryRepository.isInitialized) chatHistoryRepository.close()
        super.onDestroy()
    }
}

@Composable
private fun DekillerApp(
    repository: MemoryRepository,
    chatHistoryRepository: ChatHistoryRepository,
    conversationId: Long
) {
    var page by remember { mutableStateOf("chat") }
    var memories by remember { mutableStateOf(repository.all()) }
    var content by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("general") }
    var searchQuery by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var memoryMessage by remember { mutableStateOf("Los recuerdos se guardan solo en este dispositivo.") }

    var serverUrl by remember { mutableStateOf("https://dekiller-ai.onrender.com") }
    var apiKey by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var chatError by remember { mutableStateOf("") }
    val chatMessages = remember(conversationId) {
        mutableStateListOf<ChatMessage>().apply {
            addAll(chatHistoryRepository.getMessages(conversationId))
        }
    }
    val scope = rememberCoroutineScope()
    val chatClient = remember { ChatApiClient() }

    val relevantMemories = remember(memories, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else repository.searchRelevant(searchQuery, 8)
    }

    fun refresh() { memories = repository.all() }
    fun clearEditor() {
        content = ""
        category = "general"
        editingId = null
    }

    fun sendMessage() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        if (serverUrl.isBlank()) {
            chatError = "Configura primero la dirección de tu servidor."
            page = "settings"
            return
        }

        draft = ""
        chatError = ""
        try {
            chatHistoryRepository.addMessage(conversationId, "user", text)
        } catch (error: Exception) {
            chatError = "No se pudo guardar el mensaje: ${error.message}"
            return
        }
        chatMessages.add(ChatMessage("user", text))
        sending = true
        scope.launch {
            try {
                val matches = repository.searchRelevant(text, 6)
                val memoryContext = if (matches.isEmpty()) {
                    "No hay recuerdos guardados relacionados con este mensaje."
                } else {
                    matches.joinToString("\n") { "- [${it.category}] ${it.content}" }
                }
                val answer = chatClient.send(
                    baseUrl = serverUrl,
                    apiKey = apiKey,
                    history = chatMessages.toList(),
                    memoryContext = memoryContext
                )
                chatHistoryRepository.addMessage(conversationId, "assistant", answer)
                chatMessages.add(ChatMessage("assistant", answer))
            } catch (error: Exception) {
                chatError = error.message ?: "No se pudo conectar con el servidor."
            } finally {
                sending = false
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "DEKILLER AI",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { page = "chat" }) { Text("Chat") }
                TextButton(onClick = { page = "memory" }) { Text("Memoria") }
                TextButton(onClick = { page = "settings" }) { Text("Conexión") }
            }

            when (page) {
                "settings" -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Conectar con Dekiller AI Core", style = MaterialTheme.typography.titleLarge)
                        Text("Introduce la URL base de tu servidor. No añadas /chat al final.")
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("URL del servidor (HTTPS)") },
                            placeholder = { Text("https://tu-servidor.example.com") },
                            singleLine = true
                        )
                        Text(
                            "El servidor actual usa la ruta /chat y no requiere token. Deja el campo siguiente vacío.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Token (no utilizado por este servidor)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true
                        )
                        Text("La app envía los recuerdos relevantes junto al mensaje; el servidor los usa solo para generar esa respuesta.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                "memory" -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Memoria local", style = MaterialTheme.typography.titleLarge)
                        Text("Los recuerdos relacionados se adjuntan al contexto del chat. No se envía toda tu memoria.")
                        OutlinedTextField(
                            value = content,
                            onValueChange = { content = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("¿Qué quieres que recuerde?") },
                            minLines = 3
                        )
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Categoría") },
                            singleLine = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (content.isNotBlank()) {
                                        if (editingId == null) repository.save(content, category)
                                        else repository.update(editingId!!, content, category)
                                        refresh()
                                        clearEditor()
                                        memoryMessage = "Recuerdo guardado."
                                    }
                                },
                                enabled = content.isNotBlank()
                            ) { Text(if (editingId == null) "Guardar" else "Actualizar") }
                            if (editingId != null) TextButton(onClick = { clearEditor() }) { Text("Cancelar") }
                        }
                        Text(memoryMessage, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Buscar recuerdos") },
                            singleLine = true
                        )
                        if (searchQuery.isNotBlank()) {
                            Text("Coincidencias", style = MaterialTheme.typography.titleMedium)
                            relevantMemories.forEach { item ->
                                MemoryCard(item, onEdit = {
                                    editingId = item.id; content = item.content; category = item.category
                                }, onDelete = {
                                    repository.delete(item.id); refresh()
                                    if (editingId == item.id) clearEditor()
                                    memoryMessage = "Recuerdo eliminado."
                                })
                            }
                        }
                        Text("Todos los recuerdos (${memories.size})", style = MaterialTheme.typography.titleMedium)
                        memories.forEach { item ->
                            MemoryCard(item, onEdit = {
                                editingId = item.id; content = item.content; category = item.category
                            }, onDelete = {
                                repository.delete(item.id); refresh()
                                if (editingId == item.id) clearEditor()
                                memoryMessage = "Recuerdo eliminado."
                            })
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (chatMessages.isEmpty()) {
                            item {
                                Text(
                                    "Tu chat está listo. Configura el servidor en Conexión y envía un mensaje.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        items(chatMessages) { item -> ChatBubble(item) }
                        if (sending) item { Text("Dekiller AI está pensando…") }
                    }
                    if (chatError.isNotBlank()) {
                        Text(chatError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Escribe un mensaje") },
                        enabled = !sending
                    )
                    Button(
                        onClick = { sendMessage() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = draft.isNotBlank() && !sending
                    ) { Text(if (sending) "Enviando…" else "Enviar") }
                    Text("Tus conversaciones se guardan localmente en este dispositivo.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                if (message.role == "user") "Tú" else "Dekiller AI",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(message.content, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun MemoryCard(item: MemoryItem, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(item.content, style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEdit) { Text("Editar") }
                TextButton(onClick = onDelete) { Text("Eliminar") }
            }
        }
    }
}
