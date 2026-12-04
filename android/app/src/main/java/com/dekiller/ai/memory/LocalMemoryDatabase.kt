package com.dekiller.ai.memory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Private, on-device memory database. Android stores it in the app's internal
 * data directory; it is not written to shared storage or the repository.
 */
class LocalMemoryDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MEMORIES (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_CONTENT TEXT NOT NULL,
                $COLUMN_CATEGORY TEXT NOT NULL DEFAULT 'general',
                $COLUMN_CREATED_AT INTEGER NOT NULL,
                $COLUMN_UPDATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX idx_memories_updated ON $TABLE_MEMORIES($COLUMN_UPDATED_AT)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future schema migrations will be added here without deleting user data.
    }

    fun insertMemory(content: String, category: String): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put(COLUMN_CONTENT, content.trim())
            put(COLUMN_CATEGORY, category.trim().ifBlank { "general" })
            put(COLUMN_CREATED_AT, now)
            put(COLUMN_UPDATED_AT, now)
        }
        return writableDatabase.insertOrThrow(TABLE_MEMORIES, null, values)
    }

    fun updateMemory(id: Long, content: String, category: String): Int {
        val values = ContentValues().apply {
            put(COLUMN_CONTENT, content.trim())
            put(COLUMN_CATEGORY, category.trim().ifBlank { "general" })
            put(COLUMN_UPDATED_AT, System.currentTimeMillis())
        }
        return writableDatabase.update(
            TABLE_MEMORIES,
            values,
            "$COLUMN_ID = ?",
            arrayOf(id.toString())
        )
    }

    fun deleteMemory(id: Long): Int =
        writableDatabase.delete(TABLE_MEMORIES, "$COLUMN_ID = ?", arrayOf(id.toString()))

    fun getAllMemories(): List<MemoryItem> {
        val result = mutableListOf<MemoryItem>()
        readableDatabase.query(
            TABLE_MEMORIES,
            null,
            null,
            null,
            null,
            null,
            "$COLUMN_UPDATED_AT DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += MemoryItem(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_ID)),
                    content = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CONTENT)),
                    category = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CATEGORY)),
                    createdAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_CREATED_AT)),
                    updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow(COLUMN_UPDATED_AT))
                )
            }
        }
        return result
    }

    override fun close() {
        super.close()
    }

    companion object {
        private const val DATABASE_NAME = "dekiller_local_memory.db"
        private const val DATABASE_VERSION = 1

        private const val TABLE_MEMORIES = "memories"
        private const val COLUMN_ID = "id"
        private const val COLUMN_CONTENT = "content"
        private const val COLUMN_CATEGORY = "category"
        private const val COLUMN_CREATED_AT = "created_at"
        private const val COLUMN_UPDATED_AT = "updated_at"
    }
}
