package com.dekiller.ai.chat

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChatHistoryRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("dekiller_chat", Context.MODE_PRIVATE)

    private val dbHelper = HistoryDatabase(context.applicationContext)

    fun getOrCreateActiveConversation(): Long {
        val savedId = prefs.getLong("active_conversation_id", -1L)

        if (savedId > 0 && conversationExists(savedId)) {
            return savedId
        }

        val values = ContentValues().apply {
            put("title", "Nueva conversación")
            put("created_at", System.currentTimeMillis())
            put("updated_at", System.currentTimeMillis())
        }

        val id = dbHelper.writableDatabase.insertOrThrow(
            "conversations", null, values
        )

        prefs.edit().putLong("active_conversation_id", id).apply()
        return id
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
