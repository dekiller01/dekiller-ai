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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dekiller.ai.memory.MemoryItem
import com.dekiller.ai.memory.MemoryRepository

class MainActivity : ComponentActivity() {
    private lateinit var memoryRepository: MemoryRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memoryRepository = MemoryRepository(applicationContext)
        setContent {
            MaterialTheme {
                DekillerMemoryApp(repository = memoryRepository)
            }
        }
    }

    override fun onDestroy() {
        if (::memoryRepository.isInitialized) memoryRepository.close()
        super.onDestroy()
    }
}

@Composable
private fun DekillerMemoryApp(repository: MemoryRepository) {
    var memories by remember { mutableStateOf(repository.all()) }
    var content by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("general") }
    var searchQuery by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var message by remember { mutableStateOf("Los recuerdos se guardan solo en este dispositivo.") }

    val relevantMemories = remember(memories, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else repository.searchRelevant(searchQuery, 8)
    }

    fun refresh() {
        memories = repository.all()
    }

    fun clearEditor() {
        content = ""
        category = "general"
        editingId = null
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "DEKILLER AI",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text("Memoria local", style = MaterialTheme.typography.titleLarge)
            Text(
                "Guarda información que quieras que Dekiller AI recuerde. " +
                    "No se guarda automáticamente todo el chat.",
                style = MaterialTheme.typography.bodyMedium
            )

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
                supportingText = { Text("Ejemplos: personal, preferencias, proyectos, importante") },
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val text = content.trim()
                        if (text.isNotEmpty()) {
                            if (editingId == null) repository.save(text, category)
                            else repository.update(editingId!!, text, category)
                            refresh()
                            clearEditor()
                            message = "Recuerdo guardado en este dispositivo."
                        } else {
                            message = "Escribe algo antes de guardar."
                        }
                    },
                    enabled = content.isNotBlank()
                ) {
                    Text(if (editingId == null) "Guardar recuerdo" else "Actualizar")
                }
                if (editingId != null) {
                    TextButton(onClick = { clearEditor() }) { Text("Cancelar") }
                }
            }
            Text(message, style = MaterialTheme.typography.bodySmall)

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Buscar recuerdos para un contexto") },
                supportingText = { Text("Busca palabras relacionadas y muestra coincidencias locales.") },
                singleLine = true
            )

            if (searchQuery.isNotBlank()) {
                Text("Recuerdos relevantes", style = MaterialTheme.typography.titleMedium)
                if (relevantMemories.isEmpty()) {
                    Text("No encontré recuerdos relacionados.")
                } else {
                    relevantMemories.forEach { item ->
                        MemoryCard(
                            item = item,
                            onEdit = {
                                editingId = item.id
                                content = item.content
                                category = item.category
                            },
                            onDelete = {
                                repository.delete(item.id)
                                refresh()
                                if (editingId == item.id) clearEditor()
                                message = "Recuerdo eliminado."
                            }
                        )
                    }
                }
            }

            Text("Todos los recuerdos (${memories.size})", style = MaterialTheme.typography.titleMedium)
            if (memories.isEmpty()) {
                Text("Todavía no hay recuerdos. Añade uno para comenzar.")
            } else {
                memories.forEach { item ->
                    MemoryCard(
                        item = item,
                        onEdit = {
                            editingId = item.id
                            content = item.content
                            category = item.category
                        },
                        onDelete = {
                            repository.delete(item.id)
                            refresh()
                            if (editingId == item.id) clearEditor()
                            message = "Recuerdo eliminado."
                        }
                    )
                }
            }

            Text(
                "Privacidad: esta versión guarda los recuerdos en la base de datos privada de la aplicación. " +
                    "No los sincroniza ni los envía a Internet. No guardes contraseñas ni claves API.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun MemoryCard(
    item: MemoryItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(item.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(item.content, style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEdit) { Text("Editar") }
                TextButton(onClick = onDelete) { Text("Eliminar") }
            }
        }
    }
}
