package com.dekiller.ai.memory

data class MemoryItem(
    val id: Long,
    val content: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long
)
