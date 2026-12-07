package com.dekiller.ai

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dekiller.ai.chat.ChatApiClient
import com.dekiller.ai.chat.ChatConversation
import com.dekiller.ai.chat.ChatMessage
import com.dekiller.ai.chat.ChatHistoryRepository
import com.dekiller.ai.memory.MemoryItem
import com.dekiller.ai.memory.MemoryRepository
import com.dekiller.ai.memory.MemorySuggestion
import com.dekiller.ai.memory.MemorySuggestionEngine
import com.dekiller.ai.project.ProjectRepository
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
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ChatConversation?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatConversation?>(null) }
    var renameTitle by remember { mutableStateOf("") }

    var activeConversationId by remember { mutableStateOf(conversationId) }
    var conversations by remember {
        mutableStateOf(chatHistoryRepository.getConversations())
    }
    var memories by remember { mutableStateOf(repository.all()) }
    var content by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("general") }
    var searchQuery by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var memoryMessage by remember { mutableStateOf("Los recuerdos se guardan solo en este dispositivo.") }
    var pendingMemorySuggestion by remember { mutableStateOf<MemorySuggestion?>(null) }
    var suggestionContent by remember { mutableStateOf("") }
    var suggestionCategory by remember { mutableStateOf("general") }
    var showMemorySuggestionDialog by remember { mutableStateOf(false) }

    var serverUrl by remember { mutableStateOf("https://dekiller-ai.onrender.com") }
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("dekiller_settings", Context.MODE_PRIVATE) }
    val projectRepository = remember { ProjectRepository(context) }
    var lucyaEnabled by remember { mutableStateOf(projectRepository.isLucyaEnabled()) }
    var lucyaKnowledge by remember { mutableStateOf(projectRepository.getLucyaKnowledge()) }
    var projectMessage by remember { mutableStateOf("El conocimiento se guarda en este dispositivo.") }
    var apiKey by remember { mutableStateOf(settings.getString("api_token", "").orEmpty()) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var chatError by remember { mutableStateOf("") }
    val chatMessages = remember {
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

    fun refreshConversations() {
        conversations = chatHistoryRepository.getConversations()
    }

    fun switchConversation(id: Long) {
        if (sending || id == activeConversationId) return

        try {
            chatHistoryRepository.setActiveConversation(id)
            activeConversationId = id
            chatMessages.clear()
            chatMessages.addAll(chatHistoryRepository.getMessages(id))
            draft = ""
            chatError = ""
        } catch (error: Exception) {
            chatError = error.message ?: "No se pudo cambiar de conversación."
        }
    }

    fun createNewConversation() {
        if (sending) return

        try {
            val id = chatHistoryRepository.createConversation()
            activeConversationId = id
            chatMessages.clear()
            draft = ""
            chatError = ""
            refreshConversations()
        } catch (error: Exception) {
            chatError = error.message ?: "No se pudo crear la conversación."
        }
    }

    fun saveConversationRename() {
        val target = renameTarget ?: return

        try {
            chatHistoryRepository.renameConversation(target.id, renameTitle)
            refreshConversations()
            showRenameDialog = false
            renameTarget = null
            renameTitle = ""
            chatError = ""
        } catch (error: Exception) {
            chatError = error.message ?: "No se pudo renombrar la conversación."
        }
    }

    fun confirmConversationDelete() {
        val target = deleteTarget ?: return

        try {
            val nextId = chatHistoryRepository.deleteConversation(target.id)

            if (target.id == activeConversationId) {
                activeConversationId = nextId
                chatMessages.clear()
                chatMessages.addAll(chatHistoryRepository.getMessages(nextId))
                draft = ""
            }

            refreshConversations()
            showDeleteDialog = false
            deleteTarget = null
            chatError = ""
        } catch (error: Exception) {
            chatError = error.message ?: "No se pudo eliminar la conversación."
        }
    }

    fun sendMessage() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        if (serverUrl.isBlank()) {
            chatError = "Configura primero la dirección de tu servidor."
            page = "settings"
            return
        }

        val detectedSuggestion = MemorySuggestionEngine.detect(text)
        val requestConversationId = activeConversationId

        draft = ""
        chatError = ""
        try {
            chatHistoryRepository.addMessage(requestConversationId, "user", text)
            refreshConversations()
        } catch (error: Exception) {
            chatError = "No se pudo guardar el mensaje: ${error.message}"
            return
        }
        chatMessages.add(ChatMessage("user", text))
        val requestHistory = chatMessages.toList()
        sending = true
        scope.launch {
            try {
                val matches = repository.searchRelevant(text, 6)
                val personalContext = if (matches.isEmpty()) {
                    "No hay recuerdos personales relacionados con este mensaje."
                } else {
                    matches.joinToString("\n") { "- [${it.category}] ${it.content}" }
                }

                val projectContext = if (projectRepository.isLucyaEnabled()) {
                    projectRepository.getLucyaKnowledge().trim().take(3500)
                } else {
                    ""
                }

                val memoryContext = buildString {
                    append("=== MEMORIA PERSONAL ===\n")
                    append(personalContext.take(2000))

                    if (projectContext.isNotBlank()) {
                        append("\n\n=== PROYECTO ACTIVO: LUCYA ===\n")
                        append(projectContext)
                    }
                }.take(6000)
                val answer = chatClient.send(
                    baseUrl = serverUrl,
                    apiKey = apiKey,
                    history = requestHistory,
                    memoryContext = memoryContext
                )
                chatHistoryRepository.addMessage(requestConversationId, "assistant", answer)
                chatMessages.add(ChatMessage("assistant", answer))
                refreshConversations()
            } catch (error: Exception) {
                chatError = error.message ?: "No se pudo conectar con el servidor."
            } finally {
                sending = false
                if (detectedSuggestion != null && pendingMemorySuggestion == null) {
                    pendingMemorySuggestion = detectedSuggestion
                    suggestionContent = detectedSuggestion.content
                    suggestionCategory = detectedSuggestion.category
                    showMemorySuggestionDialog = true
                }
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
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = { page = "chat" }) { Text("Chat") }
                    TextButton(onClick = { page = "memory" }) { Text("Memoria") }
                    TextButton(onClick = { page = "projects" }) { Text("Proyectos") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = { page = "settings" }) { Text("Conexión") }
                    TextButton(onClick = { refreshConversations(); page = "conversations" }, enabled = !sending) { Text("Chats") }
                    TextButton(onClick = { createNewConversation(); page = "chat" }, enabled = !sending) { Text("Nuevo") }
                }
            }

            when (page) {
                "conversations" -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Mis conversaciones", style = MaterialTheme.typography.titleLarge)

                        if (conversations.isEmpty()) {
                            Text("Todavía no tienes conversaciones.")
                        }

                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(conversations) { conversation ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            conversation.title,
                                            style = MaterialTheme.typography.titleMedium
                                        )

                                        if (conversation.id == activeConversationId) {
                                            Text(
                                                "Conversación actual",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(
                                                onClick = {
                                                    switchConversation(conversation.id)
                                                    page = "chat"
                                                },
                                                enabled = !sending
                                            ) { Text("Abrir") }

                                            TextButton(
                                                onClick = {
                                                    renameTarget = conversation
                                                    renameTitle = conversation.title
                                                    showRenameDialog = true
                                                },
                                                enabled = !sending
                                            ) { Text("Renombrar") }

                                            TextButton(
                                                onClick = {
                                                    deleteTarget = conversation
                                                    showDeleteDialog = true
                                                },
                                                enabled = !sending
                                            ) { Text("Eliminar") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "projects" -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "Mis proyectos",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "Lucya",
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    "Proyecto de videojuego. Aquí puedes guardar su historia, personajes, mecánicas y decisiones de desarrollo."
                                )

                                Text(
                                    if (lucyaEnabled) {
                                        "Contexto de Lucya activado para el chat."
                                    } else {
                                        "Contexto de Lucya desactivado."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (lucyaEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )

                                Button(
                                    onClick = {
                                        lucyaEnabled = !lucyaEnabled
                                        projectRepository.setLucyaEnabled(lucyaEnabled)
                                        projectMessage = if (lucyaEnabled) {
                                            "Lucya se incluirá en el contexto de las próximas respuestas."
                                        } else {
                                            "Lucya ya no se incluirá en el contexto del chat."
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (lucyaEnabled) {
                                            "Desactivar contexto"
                                        } else {
                                            "Activar contexto"
                                        }
                                    )
                                }

                                OutlinedTextField(
                                    value = lucyaKnowledge,
                                    onValueChange = { lucyaKnowledge = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Conocimiento de Lucya") },
                                    placeholder = {
                                        Text("Historia, personajes, mecánicas, decisiones y detalles del juego...")
                                    },
                                    minLines = 8
                                )

                                Button(
                                    onClick = {
                                        projectRepository.saveLucyaKnowledge(lucyaKnowledge)
                                        projectMessage = "Conocimiento de Lucya guardado."
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = lucyaKnowledge.isNotBlank()
                                ) {
                                    Text("Guardar conocimiento")
                                }

                                Text(
                                    projectMessage,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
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
                            "Escribe el mismo token configurado en tu servidor. Se guarda en este dispositivo.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = {
                                apiKey = it
                                settings.edit().putString("api_token", it).apply()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Token del servidor") },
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
                                        if (editingId == null) {
                                            val saved = repository.saveIfNotExists(content, category)
                                            memoryMessage = if (saved == null) {
                                                "Este recuerdo ya existe."
                                            } else {
                                                "Recuerdo guardado."
                                            }
                                        } else {
                                            val updated = repository.updateIfNotDuplicate(
                                                editingId!!,
                                                content,
                                                category
                                            )
                                            memoryMessage = when (updated) {
                                                null -> "Ya existe otro recuerdo con ese contenido."
                                                true -> "Recuerdo actualizado."
                                                false -> "No se encontró el recuerdo."
                                            }
                                        }
                                        refresh()
                                        clearEditor()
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

        if (showRenameDialog && renameTarget != null) {
            AlertDialog(
                onDismissRequest = {
                    showRenameDialog = false
                    renameTarget = null
                },
                title = { Text("Renombrar conversación") },
                text = {
                    OutlinedTextField(
                        value = renameTitle,
                        onValueChange = { renameTitle = it.take(60) },
                        label = { Text("Nombre") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { saveConversationRename() },
                        enabled = renameTitle.isNotBlank()
                    ) { Text("Guardar") }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showRenameDialog = false
                            renameTarget = null
                        }
                    ) { Text("Cancelar") }
                }
            )
        }

        if (showDeleteDialog && deleteTarget != null) {
            AlertDialog(
                onDismissRequest = {
                    showDeleteDialog = false
                    deleteTarget = null
                },
                title = { Text("Eliminar conversación") },
                text = {
                    Text("¿Seguro que quieres eliminar \"${deleteTarget?.title}\"? También se borrarán sus mensajes. Esta acción no se puede deshacer.")
                },
                confirmButton = {
                    TextButton(
                        onClick = { confirmConversationDelete() }
                    ) { Text("Eliminar") }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showDeleteDialog = false
                            deleteTarget = null
                        }
                    ) { Text("Cancelar") }
                }
            )
        }
        if (showMemorySuggestionDialog && pendingMemorySuggestion != null) {
            AlertDialog(
                onDismissRequest = {
                    showMemorySuggestionDialog = false
                    pendingMemorySuggestion = null
                    suggestionContent = ""
                    suggestionCategory = "general"
                },
                title = { Text("¿Guardar este recuerdo?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Dekiller AI detectó algo que quizá quieras recordar. Revísalo antes de guardarlo.")
                        OutlinedTextField(
                            value = suggestionContent,
                            onValueChange = { suggestionContent = it.take(300) },
                            label = { Text("Contenido del recuerdo") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = suggestionCategory,
                            onValueChange = { suggestionCategory = it.take(40) },
                            label = { Text("Categoría") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            try {
                                val saved = repository.saveIfNotExists(
                                    suggestionContent.trim(),
                                    suggestionCategory.trim().ifBlank { "general" }
                                )
                                refresh()
                                memoryMessage = if (saved == null) {
                                    "Este recuerdo ya existe."
                                } else {
                                    "Recuerdo guardado desde una sugerencia."
                                }
                                showMemorySuggestionDialog = false
                                pendingMemorySuggestion = null
                                suggestionContent = ""
                                suggestionCategory = "general"
                            } catch (error: Exception) {
                                chatError = error.message ?: "No se pudo guardar el recuerdo."
                            }
                        },
                        enabled = suggestionContent.isNotBlank()
                    ) { Text("Guardar") }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showMemorySuggestionDialog = false
                            pendingMemorySuggestion = null
                            suggestionContent = ""
                            suggestionCategory = "general"
                        }
                    ) { Text("Descartar") }
                }
            )
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    val background = if (isUser) Color(0xFF1565C0) else Color(0xFFE8F4FF)
    val textColor = if (isUser) Color.White else Color(0xFF0D1B2A)
    val labelColor = if (isUser) Color(0xFFBBE6FF) else Color(0xFF1565C0)
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isUser) 18.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 18.dp
    )

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 300.dp),
            shape = shape,
            color = background,
            contentColor = textColor,
            border = if (isUser) null else BorderStroke(1.dp, Color(0xFF40C4FF))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    if (isUser) "Tú" else "Dekiller AI",
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor
                )
                Text(message.content, style = MaterialTheme.typography.bodyLarge)
            }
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
