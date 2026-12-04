package com.dekiller.ai.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatConversation(
    val id: Long,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

class ChatHistoryRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("dekiller_chat", Context.MODE_PRIVATE)

    private val dbHelper = HistoryDatabase(context.applicationContext)

    fun getActiveConversationId(): Long {
        return prefs.getLong("active_conversation_id", -1L)
    }

    fun setActiveConversation(id: Long) {
        require(conversationExists(id)) {
            "La conversación no existe."
        }
        prefs.edit().putLong("active_conversation_id", id).apply()
    }

    fun getOrCreateActiveConversation(): Long {
        val savedId = getActiveConversationId()

        if (savedId > 0 && conversationExists(savedId)) {
            return savedId
        }

        val id = insertConversation("Nueva conversación")
        setActiveConversation(id)
        return id
    }

    fun createConversation(title: String = "Nueva conversación"): Long {
        val cleanTitle = title.trim().ifBlank { "Nueva conversación" }
        val id = insertConversation(cleanTitle)
        setActiveConversation(id)
        return id
    }

    private fun insertConversation(title: String): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("title", title)
            put("created_at", now)
            put("updated_at", now)
        }

        return dbHelper.writableDatabase.insertOrThrow(
            "conversations", null, values
        )
    }

    fun getConversations(): List<ChatConversation> {
        val conversations = mutableListOf<ChatConversation>()

        dbHelper.readableDatabase.query(
            "conversations",
            arrayOf("id", "title", "created_at", "updated_at"),
            null,
            null,
            null,
            null,
            "updated_at DESC, id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                conversations.add(
                    ChatConversation(
                        id = cursor.getLong(0),
                        title = cursor.getString(1),
                        createdAt = cursor.getLong(2),
                        updatedAt = cursor.getLong(3)
                    )
                )
            }
        }

        return conversations
    }

    fun renameConversation(id: Long, title: String) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotBlank()) {
            "El título no puede estar vacío."
        }

        val values = ContentValues().apply {
            put("title", cleanTitle.take(60))
            put("updated_at", System.currentTimeMillis())
        }

        val updated = dbHelper.writableDatabase.update(
            "conversations",
            values,
            "id = ?",
            arrayOf(id.toString())
        )

        require(updated > 0) {
            "No se encontró la conversación."
        }
    }

    fun deleteConversation(id: Long): Long {
        val db = dbHelper.writableDatabase
        val wasActive = getActiveConversationId() == id

        db.beginTransaction()
        try {
            val deleted = db.delete(
                "conversations",
                "id = ?",
                arrayOf(id.toString())
            )

            require(deleted > 0) {
                "No se encontró la conversación."
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        if (wasActive) {
            val next = getConversations().firstOrNull()
            val nextId = next?.id ?: insertConversation("Nueva conversación")
            setActiveConversation(nextId)
            return nextId
        }

        return getActiveConversationId()
    }

    private fun conversationExists(id: Long): Boolean {
        dbHelper.readableDatabase.rawQuery(
            "SELECT 1 FROM conversations WHERE id = ?",
            arrayOf(id.toString())
        ).use { return it.moveToFirst() }
    }

    fun addMessage(conversationId: Long, role: String, content: String) {
        require(role == "user" || role == "assistant") {
            "Rol de mensaje no válido."
        }
        require(content.isNotBlank()) {
            "El mensaje no puede estar vacío."
        }

        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()

        val values = ContentValues().apply {
            put("conversation_id", conversationId)
            put("role", role)
            put("content", content)
            put("created_at", now)
        }

        db.beginTransaction()
        try {
            db.insertOrThrow("chat_messages", null, values)

            val update = ContentValues().apply {
                put("updated_at", now)
            }

            db.update(
                "conversations",
                update,
                "id = ?",
                arrayOf(conversationId.toString())
            )

            if (role == "user") {
                db.rawQuery(
                    "SELECT title FROM conversations WHERE id = ?",
                    arrayOf(conversationId.toString())
                ).use { cursor ->
                    if (cursor.moveToFirst() &&
                        cursor.getString(0) == "Nueva conversación"
                    ) {
                        val title = content.replace(
                            Regex("\\s+"), " "
                        ).take(48)

                        val titleValues = ContentValues().apply {
                            put("title", title)
                        }

                        db.update(
                            "conversations",
                            titleValues,
                            "id = ?",
                            arrayOf(conversationId.toString())
                        )
                    }
                }
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getMessages(conversationId: Long): List<ChatMessage> {
        val messages = mutableListOf<ChatMessage>()

        dbHelper.readableDatabase.query(
            "chat_messages",
            arrayOf("role", "content"),
            "conversation_id = ?",
            arrayOf(conversationId.toString()),
            null,
            null,
            "id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                messages.add(
                    ChatMessage(
                        role = cursor.getString(0),
                        content = cursor.getString(1)
                    )
                )
            }
        }

        return messages
    }

    fun close() = dbHelper.close()

    private class HistoryDatabase(context: Context) :
        SQLiteOpenHelper(
            context,
            "dekiller_chat_history.db",
            null,
            1
        ) {

        override fun onConfigure(db: SQLiteDatabase) {
            db.setForeignKeyConstraintsEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE conversations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE chat_messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    conversation_id INTEGER NOT NULL,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY(conversation_id)
                        REFERENCES conversations(id)
                        ON DELETE CASCADE
                )
                """.trimIndent()
            )

            db.execSQL(
                "CREATE INDEX idx_chat_messages_conversation " +
                    "ON chat_messages(conversation_id, id)"
            )
        }

        override fun onUpgrade(
            db: SQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) {
            // Las migraciones futuras conservarán el historial.
        }
    }
}
