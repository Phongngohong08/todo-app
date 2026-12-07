package com.example.todoapplication.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Chạy trên máy thật/máy ảo: cần Android Keystore và thư viện native của SQLCipher. */
@RunWith(AndroidJUnit4::class)
class DatabaseEncryptionTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    // Tên và khóa riêng cho test, không đụng database thật của app trên máy
    private val keys = DatabaseKeyStore(context, prefsName = "test_db_key", alias = "test_database_key")
    private val file: File get() = context.getDatabasePath(DB_NAME)

    @Before
    @After
    fun clean() {
        context.deleteDatabase(DB_NAME)
        keys.clear()
        DatabaseEncryption.consumeResetNotice(context)
    }

    private fun pendingTask(id: String) = TaskEntity(
        id = id, title = "Việc tạo lúc offline", description = "bí mật", priority = "HIGH", dueAt = null,
        status = "TODO", category = "OTHER", recurrence = "NONE", recurrenceDays = "", reminderOffsetMinutes = 0,
        completedAt = null, sortOrder = 1.0, spawnedFrom = null, createdAt = 1L, updatedAt = 2L,
        isDirty = true, localVersion = 3
    )

    /** Database như bản app trước mục 15: chưa mã hóa. */
    private fun createPlaintextDatabase() = runBlocking {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME).build()
        db.taskDao().upsert(pendingTask("t1"))
        db.categoryDao().insert(CategoryEntity("Học tập", 0))
        db.close()
        assertTrue("fixture must be a plaintext database", DatabaseEncryption.isPlaintext(file))
    }

    @Test
    fun newDatabaseIsEncryptedOnDisk() = runBlocking {
        val db = AppDatabase.open(context, DB_NAME, keys)
        db.taskDao().upsert(pendingTask("t1"))
        db.close()

        assertFalse(DatabaseEncryption.isPlaintext(file))
        assertFalse("task text must not be readable in the file", String(file.readBytes(), Charsets.UTF_8).contains("bí mật"))
    }

    @Test
    fun upgradingFromPlaintextKeepsDataIncludingUnsyncedChanges() = runBlocking {
        createPlaintextDatabase()

        val db = AppDatabase.open(context, DB_NAME, keys)
        try {
            assertEquals(listOf("t1"), db.taskDao().getAllIds())
            assertEquals("the pending change must still be waiting to sync", 1, db.taskDao().dirtyCount())
            db.openHelper.writableDatabase.query("SELECT title, localVersion FROM tasks").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Việc tạo lúc offline", c.getString(0))
                assertEquals(3, c.getInt(1))
            }
            db.openHelper.writableDatabase.query("SELECT name FROM categories").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Học tập", c.getString(0))
            }
        } finally {
            db.close()
        }
        assertFalse(DatabaseEncryption.isPlaintext(file))
        assertFalse(File(file.path + ".encrypting").exists())
        assertFalse(DatabaseEncryption.consumeResetNotice(context))
    }

    // Mở database trên luồng giao diện từng làm app bị ANR: build() không được đụng tới Keystore hay file
    @Test
    fun buildingTheDatabaseDefersAllEncryptionWork() {
        createPlaintextDatabase()

        val db = AppDatabase.open(context, DB_NAME, keys)

        assertNull("no key may be created before the first query", keys.load())
        assertTrue("the old database must not be converted yet", DatabaseEncryption.isPlaintext(file))
        db.openHelper.writableDatabase
        db.close()
        assertFalse(DatabaseEncryption.isPlaintext(file))
    }

    @Test
    fun reopeningUsesTheSameKey() = runBlocking {
        AppDatabase.open(context, DB_NAME, keys).apply { taskDao().upsert(pendingTask("t1")); close() }
        val first = keys.load()

        val db = AppDatabase.open(context, DB_NAME, keys)
        assertEquals(listOf("t1"), db.taskDao().getAllIds())
        db.close()
        assertArrayEquals(first, keys.load())
    }

    @Test
    fun lostKeyRecreatesAnEmptyDatabaseAndTellsTheUserOnce() = runBlocking {
        AppDatabase.open(context, DB_NAME, keys).apply { taskDao().upsert(pendingTask("t1")); close() }
        keys.clear() // như khi khóa Keystore bị mất
        assertNull(keys.load())

        val db = AppDatabase.open(context, DB_NAME, keys)
        assertEquals(emptyList<String>(), db.taskDao().getAllIds())
        db.close()
        assertTrue(DatabaseEncryption.consumeResetNotice(context))
        assertFalse("the notice is shown only once", DatabaseEncryption.consumeResetNotice(context))
    }

    @Test
    fun wrongKeyIsTreatedAsLost() = runBlocking {
        AppDatabase.open(context, DB_NAME, keys).apply { taskDao().upsert(pendingTask("t1")); close() }
        keys.create() // ghi đè bằng khóa khác

        val db = AppDatabase.open(context, DB_NAME, keys)
        assertEquals(emptyList<String>(), db.taskDao().getAllIds())
        db.close()
        assertTrue(DatabaseEncryption.consumeResetNotice(context))
    }

    private companion object {
        const val DB_NAME = "encryption-test.db"
    }
}
