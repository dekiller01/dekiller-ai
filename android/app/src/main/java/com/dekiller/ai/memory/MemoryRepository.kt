package com.dekiller.ai.memory

import android.content.Context
import java.util.Locale
import java.text.Normalizer

/**
 * Simple, deterministic keyword retrieval for the first offline-memory release.
 * It never sends memories to a server.
 */
class MemoryRepository(context: Context) {
    private val database = LocalMemoryDatabase(context.applicationContext)

    fun save(content: String, category: String): Long {
        require(content.isNotBlank()) { "El recuerdo no puede estar vacío." }
        return database.insertMemory(content, category)
    }

    fun saveIfNotExists(content: String, category: String): Long? {
        require(content.isNotBlank()) { "El recuerdo no puede estar vacío." }

        val normalized = normalizeContent(content)

        val alreadyExists = database.getAllMemories().any {
            normalizeContent(it.content) == normalized
        }

        if (alreadyExists) return null

        return database.insertMemory(content, category)
    }

    private fun normalizeContent(content: String): String {
        return Normalizer.normalize(content.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }

    fun updateIfNotDuplicate(id: Long, content: String, category: String): Boolean? {
        require(content.isNotBlank()) { "El recuerdo no puede estar vacío." }

        val normalized = normalizeContent(content)
        require(normalized.isNotBlank()) { "El recuerdo no contiene texto válido." }

        val alreadyExists = database.getAllMemories().any {
            it.id != id && normalizeContent(it.content) == normalized
        }

        if (alreadyExists) return null

        return database.updateMemory(id, content, category) > 0
    }

    fun update(id: Long, content: String, category: String): Boolean {
        require(content.isNotBlank()) { "El recuerdo no puede estar vacío." }
        return database.updateMemory(id, content, category) > 0
    }

    fun delete(id: Long): Boolean = database.deleteMemory(id) > 0

    fun all(): List<MemoryItem> = database.getAllMemories()

    /**
     * Returns the most relevant saved memories for a user message.
     * Matching is local and based on shared words; semantic/AI retrieval
     * will be a later upgrade.
     */
    fun searchRelevant(query: String, limit: Int = 5): List<MemoryItem> {
        if (query.isBlank()) return emptyList()

        val terms = query.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .toSet()

        if (terms.isEmpty()) return emptyList()

        return database.getAllMemories()
            .map { item ->
                val searchable = "${item.category} ${item.content}".lowercase(Locale.ROOT)
                val score = terms.count { term -> searchable.contains(term) }
                item to score
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<MemoryItem, Int>> { it.second }
                .thenByDescending { it.first.updatedAt })
            .take(limit)
            .map { it.first }
    }

    fun close() = database.close()
}
