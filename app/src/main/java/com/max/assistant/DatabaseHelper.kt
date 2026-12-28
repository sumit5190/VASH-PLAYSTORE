package com.max.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Message(
    val id: Long = 0,
    val role: String,        // "user" or "assistant"
    val content: String,     // text content
    val timestamp: Long = System.currentTimeMillis()
)

data class ReminderItem(
    val id: Long = 0,
    val message: String,
    val triggerMs: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = true
)

class DatabaseHelper(context: Context) : SQLiteOpenHelper(
    context, "mj_conversations.db", null, 3
) {
    companion object {
        private const val TAG = "DatabaseHelper"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS reminders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                message TEXT NOT NULL,
                trigger_ms INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                is_active INTEGER DEFAULT 1
            )
        """)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            )
        """)
        createStructuredMemoriesTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS reminders (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    message TEXT NOT NULL,
                    trigger_ms INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    is_active INTEGER DEFAULT 1
                )
            """)
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS memories (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    content TEXT NOT NULL,
                    timestamp INTEGER NOT NULL
                )
            """)
        }
        if (oldVersion < 3) {
            createStructuredMemoriesTable(db)
            migrateLegacyMemories(db)
        }
    }

    private fun createStructuredMemoriesTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS structured_memories (
                id TEXT PRIMARY KEY,
                type TEXT NOT NULL,
                category TEXT NOT NULL,
                content TEXT NOT NULL,
                importance REAL NOT NULL,
                confidence REAL NOT NULL,
                source TEXT NOT NULL,
                user_confirmed INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                last_used_at INTEGER NOT NULL,
                expires_at INTEGER,
                tags TEXT,
                superseded_by TEXT
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_mem_type ON structured_memories(type)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_mem_expires ON structured_memories(expires_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_mem_last_used ON structured_memories(last_used_at)")
    }

    private fun migrateLegacyMemories(db: SQLiteDatabase) {
        try {
            val cursor = db.rawQuery("SELECT content, timestamp FROM memories", null)
            cursor.use {
                while (it.moveToNext()) {
                    val content = it.getString(0)
                    val timestamp = it.getLong(1)
                    val values = ContentValues().apply {
                        put("id", UUID.randomUUID().toString())
                        put("type", MemoryType.PREFERENCE.name)
                        put("category", MemoryCategory.GENERAL)
                        put("content", content)
                        put("importance", 0.7)
                        put("confidence", 1.0)
                        put("source", MemorySource.EXPLICIT_USER.name)
                        put("user_confirmed", 1)
                        put("created_at", timestamp)
                        put("updated_at", timestamp)
                        put("last_used_at", timestamp)
                        putNull("expires_at")
                        put("tags", "[]")
                        putNull("superseded_by")
                    }
                    db.insertWithOnConflict("structured_memories", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            Log.d(TAG, "✅ Successfully migrated legacy memories to structured_memories")
        } catch (e: Exception) {
            Log.e(TAG, "Error migrating legacy memories: ${e.message}")
        }
    }

    // ── Structured Memory Management ───────────────────────────────────────

    fun saveStructuredMemory(item: MemoryItem): Boolean {
        return try {
            val db = writableDatabase
            val values = ContentValues().apply {
                put("id", item.id)
                put("type", item.type.name)
                put("category", item.category)
                put("content", item.content)
                put("importance", item.importance.toDouble())
                put("confidence", item.confidence.toDouble())
                put("source", item.source.name)
                put("user_confirmed", if (item.userConfirmed) 1 else 0)
                put("created_at", item.createdAt)
                put("updated_at", item.updatedAt)
                put("last_used_at", item.lastUsedAt)
                if (item.expiresAt != null) put("expires_at", item.expiresAt) else putNull("expires_at")
                put("tags", JSONArray(item.tags).toString())
                if (item.supersededBy != null) put("superseded_by", item.supersededBy) else putNull("superseded_by")
            }
            val rowId = db.insertWithOnConflict("structured_memories", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            rowId != -1L
        } catch (e: Exception) {
            Log.e(TAG, "saveStructuredMemory error: ${e.message}")
            false
        }
    }

    fun getStructuredMemories(includeExpired: Boolean = false): List<MemoryItem> {
        val list = mutableListOf<MemoryItem>()
        val db = readableDatabase
        val now = System.currentTimeMillis()
        val query = if (includeExpired) {
            "SELECT * FROM structured_memories WHERE superseded_by IS NULL ORDER BY last_used_at DESC"
        } else {
            "SELECT * FROM structured_memories WHERE superseded_by IS NULL AND (expires_at IS NULL OR expires_at > $now) ORDER BY last_used_at DESC"
        }

        try {
            val cursor = db.rawQuery(query, null)
            cursor.use {
                while (it.moveToNext()) {
                    val tagsJson = it.getString(it.getColumnIndexOrThrow("tags")) ?: "[]"
                    val tagsList = mutableListOf<String>()
                    try {
                        val arr = JSONArray(tagsJson)
                        for (i in 0 until arr.length()) tagsList.add(arr.getString(i))
                    } catch (e: Exception) { }

                    val item = MemoryItem(
                        id = it.getString(it.getColumnIndexOrThrow("id")),
                        type = try { MemoryType.valueOf(it.getString(it.getColumnIndexOrThrow("type"))) } catch (e: Exception) { MemoryType.PREFERENCE },
                        category = it.getString(it.getColumnIndexOrThrow("category")),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        importance = it.getDouble(it.getColumnIndexOrThrow("importance")).toFloat(),
                        confidence = it.getDouble(it.getColumnIndexOrThrow("confidence")).toFloat(),
                        source = try { MemorySource.valueOf(it.getString(it.getColumnIndexOrThrow("source"))) } catch (e: Exception) { MemorySource.EXPLICIT_USER },
                        userConfirmed = it.getInt(it.getColumnIndexOrThrow("user_confirmed")) == 1,
                        createdAt = it.getLong(it.getColumnIndexOrThrow("created_at")),
                        updatedAt = it.getLong(it.getColumnIndexOrThrow("updated_at")),
                        lastUsedAt = it.getLong(it.getColumnIndexOrThrow("last_used_at")),
                        expiresAt = if (!it.isNull(it.getColumnIndexOrThrow("expires_at"))) it.getLong(it.getColumnIndexOrThrow("expires_at")) else null,
                        tags = tagsList,
                        supersededBy = if (!it.isNull(it.getColumnIndexOrThrow("superseded_by"))) it.getString(it.getColumnIndexOrThrow("superseded_by")) else null
                    )
                    list.add(item)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "getStructuredMemories error: ${e.message}")
        }
        return list
    }

    fun deleteStructuredMemory(id: String): Boolean {
        return try {
            val db = writableDatabase
            db.delete("structured_memories", "id = ?", arrayOf(id)) > 0
        } catch (e: Exception) {
            Log.e(TAG, "deleteStructuredMemory error: ${e.message}")
            false
        }
    }

    fun markMemorySuperseded(oldId: String, newId: String): Boolean {
        return try {
            val db = writableDatabase
            val values = ContentValues().apply {
                put("superseded_by", newId)
                put("updated_at", System.currentTimeMillis())
            }
            db.update("structured_memories", values, "id = ?", arrayOf(oldId)) > 0
        } catch (e: Exception) {
            Log.e(TAG, "markMemorySuperseded error: ${e.message}")
            false
        }
    }

    fun clearAllStructuredMemories() {
        try {
            val db = writableDatabase
            db.execSQL("DELETE FROM structured_memories")
            db.execSQL("DELETE FROM memories")
        } catch (e: Exception) {
            Log.e(TAG, "clearAllStructuredMemories error: ${e.message}")
        }
    }

    // ── Reminders Management ──────────────────────────────────────────────

    fun saveReminder(message: String, triggerMs: Long): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("message", message)
            put("trigger_ms", triggerMs)
            put("created_at", System.currentTimeMillis())
            put("is_active", 1)
        }
        return db.insert("reminders", null, values)
    }

    fun getActiveReminders(): List<ReminderItem> {
        val list = mutableListOf<ReminderItem>()
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT id, message, trigger_ms, created_at, is_active FROM reminders WHERE is_active = 1 AND trigger_ms > ? ORDER BY trigger_ms ASC",
            arrayOf(System.currentTimeMillis().toString())
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(
                    ReminderItem(
                        id = it.getLong(0),
                        message = it.getString(1),
                        triggerMs = it.getLong(2),
                        createdAt = it.getLong(3),
                        isActive = it.getInt(4) == 1
                    )
                )
            }
        }
        return list
    }

    fun markReminderCompleted(triggerMs: Long) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("is_active", 0)
        }
        db.update("reminders", values, "trigger_ms = ?", arrayOf(triggerMs.toString()))
    }

    // ── Legacy Memory Compatibility ───────────────────────────────────────

    fun saveMemory(content: String): Long {
        val item = MemoryItem(
            content = content,
            type = MemoryType.PREFERENCE,
            category = MemoryCategory.GENERAL,
            importance = 0.7f,
            confidence = 1.0f,
            source = MemorySource.EXPLICIT_USER,
            userConfirmed = true
        )
        saveStructuredMemory(item)
        val db = writableDatabase
        val values = ContentValues().apply {
            put("content", content)
            put("timestamp", System.currentTimeMillis())
        }
        return db.insert("memories", null, values)
    }

    fun getAllMemories(): List<String> {
        val structured = getStructuredMemories(includeExpired = false)
        return if (structured.isNotEmpty()) {
            structured.map { it.content }
        } else {
            val list = mutableListOf<String>()
            val db = readableDatabase
            val cursor = db.rawQuery("SELECT content FROM memories ORDER BY timestamp DESC LIMIT 50", null)
            cursor.use {
                while (it.moveToNext()) {
                    list.add(it.getString(0))
                }
            }
            list
        }
    }

    fun clearMemories() {
        clearAllStructuredMemories()
    }

    // ── Messages Management ───────────────────────────────────────────────

    fun saveMessage(role: String, content: String): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("role", role)
            put("content", content)
            put("timestamp", System.currentTimeMillis())
        }
        return db.insert("messages", null, values)
    }

    fun getRecentMessages(limit: Int = 20): List<Message> {
        val messages = mutableListOf<Message>()
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT * FROM messages ORDER BY timestamp DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cursor.use {
            while (it.moveToNext()) {
                messages.add(
                    Message(
                        id = it.getLong(it.getColumnIndexOrThrow("id")),
                        role = it.getString(it.getColumnIndexOrThrow("role")),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        timestamp = it.getLong(it.getColumnIndexOrThrow("timestamp"))
                    )
                )
            }
        }
        return messages.reversed()
    }

    fun getHistoryAsJson(): JSONArray {
        val messages = getRecentMessages(20)
        val jsonArray = JSONArray()
        for (msg in messages) {
            jsonArray.put(JSONObject().apply {
                put("role", if (msg.role == "assistant") "model" else "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().apply {
                        put("text", msg.content)
                    })
                })
            })
        }
        return jsonArray
    }

    fun deleteMessages(ids: Collection<Long>) {
        val validIds = ids.filter { it > 0L }
        if (validIds.isEmpty()) return
        val placeholders = validIds.joinToString(",") { "?" }
        val args = validIds.map { it.toString() }.toTypedArray()
        writableDatabase.execSQL("DELETE FROM messages WHERE id IN ($placeholders)", args)
    }

    fun clearAll() {
        writableDatabase.execSQL("DELETE FROM messages")
    }

    fun debugDump(): String {
        return try {
            val db = readableDatabase
            val cursor = db.rawQuery("SELECT role, content, timestamp FROM messages ORDER BY timestamp DESC LIMIT 10", null)
            val sb = StringBuilder("DB total messages: ")
            val count = db.rawQuery("SELECT COUNT(*) FROM messages", null)
            count.moveToFirst()
            sb.append(count.getInt(0))
            sb.append("\n")
            count.close()
            cursor.use {
                while (it.moveToNext()) {
                    sb.append("${it.getString(0)}: ${it.getString(1).take(30)}...\n")
                }
            }
            sb.toString()
        } catch (e: Exception) {
            "DB Error: ${e.message}"
        }
    }
}