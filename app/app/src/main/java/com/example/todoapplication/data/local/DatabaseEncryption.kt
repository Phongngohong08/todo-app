package com.example.todoapplication.data.local

import android.content.Context
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Mã hóa database Room bằng SQLCipher (mục 15 trong docs/DE-XUAT-BAO-MAT.md).
 *
 * [prepare] phải chạy trước khi Room mở file; [openHelperFactory] gọi nó đúng lúc đó, trên luồng Room mở database
 * (luồng nền), không phải lúc app khởi động trên luồng giao diện. Nó xử lý ba trường hợp:
 *  - chưa có database: chỉ cần khóa;
 *  - database cũ chưa mã hóa (bản app trước): chuyển sang bản mã hóa, GIỮ NGUYÊN dữ liệu, kể cả thay đổi chưa đồng bộ;
 *  - database đã mã hóa nhưng mất khóa: không thể đọc lại, xóa để tải lại từ server và báo cho người dùng.
 */
object DatabaseEncryption {
    private const val TAG = "DatabaseEncryption"
    private const val NOTICE_PREFS = "todo_db_notice"
    private const val KEY_RESET = "database_reset"
    private val PLAINTEXT_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /** Factory cho Room: việc chuẩn bị được hoãn tới lần mở database đầu tiên. */
    fun openHelperFactory(
        context: Context,
        name: String,
        keys: DatabaseKeyStore = DatabaseKeyStore(context)
    ): SupportSQLiteOpenHelper.Factory = SupportSQLiteOpenHelper.Factory { configuration ->
        LazyOpenHelper(configuration) { prepare(context, name, keys) }
    }

    private fun prepare(
        context: Context,
        name: String,
        keys: DatabaseKeyStore = DatabaseKeyStore(context)
    ): SupportOpenHelperFactory {
        System.loadLibrary("sqlcipher")
        val file = context.getDatabasePath(name)
        File(file.path + EXPORT_SUFFIX).delete() // dở dang từ lần chuyển đổi bị ngắt giữa chừng

        var key = keys.load()
        when {
            !file.exists() || file.length() == 0L -> if (key == null) key = keys.create()
            isPlaintext(file) -> {
                if (key == null) key = keys.create()
                encryptInPlace(file, passphrase(key))
            }
            key == null || !canOpen(file, passphrase(key)) -> {
                Log.w(TAG, "không còn khóa của database: tạo database mới, dữ liệu sẽ tải lại từ server")
                deleteDatabaseFiles(file)
                key = keys.create()
                context.getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_RESET, true).commit()
            }
        }
        return SupportOpenHelperFactory(passphrase(checkNotNull(key)))
    }

    /** true đúng một lần sau khi database bị tạo lại vì mất khóa — để UI báo cho người dùng. */
    fun consumeResetNotice(context: Context): Boolean {
        val prefs = context.getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_RESET, false)) return false
        prefs.edit().remove(KEY_RESET).apply()
        return true
    }

    fun isPlaintext(file: File): Boolean {
        if (file.length() < PLAINTEXT_HEADER.size) return false
        val header = ByteArray(PLAINTEXT_HEADER.size)
        file.inputStream().use { if (it.read(header) != header.size) return false }
        return header.contentEquals(PLAINTEXT_HEADER)
    }

    /**
     * Khóa dạng "raw key" của SQLCipher (x'…64 chữ số hex…'): khóa đã ngẫu nhiên đủ 256 bit nên không cần
     * chạy PBKDF2 (tốn vài trăm mili giây mỗi lần mở).
     */
    private fun passphrase(key: ByteArray): ByteArray =
        ("x'" + key.joinToString("") { "%02x".format(it) } + "'").toByteArray(Charsets.US_ASCII)

    private const val EXPORT_SUFFIX = ".encrypting"

    /**
     * Xuất database chưa mã hóa sang file mới đã mã hóa rồi thay thế. Bản gốc chỉ bị thay ở bước đổi tên cuối
     * cùng, sau khi bản mới đã mở được bằng khóa; bị ngắt ở bất cứ bước nào trước đó thì lần sau làm lại.
     */
    private fun encryptInPlace(file: File, passphrase: ByteArray) {
        val target = File(file.path + EXPORT_SUFFIX)
        // CREATE_IF_NECESSARY: ATTACH dùng chung cờ mở với kết nối này, thiếu nó thì không tạo được file mã hóa
        val plain = SQLiteDatabase.openDatabase(
            file.path, "", null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, null
        )
        val version: Int
        try {
            // Dồn dữ liệu trong file -wal vào file chính để không sót thay đổi nào
            plain.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            version = plain.version
            plain.execSQL(
                "ATTACH DATABASE ? AS encrypted KEY ?",
                arrayOf<Any>(target.path, String(passphrase, Charsets.US_ASCII))
            )
            plain.rawQuery("SELECT sqlcipher_export('encrypted')", null).use { it.moveToFirst() }
            plain.execSQL("PRAGMA encrypted.user_version = $version") // sqlcipher_export không chép user_version
            plain.execSQL("DETACH DATABASE encrypted")
        } finally {
            plain.close()
        }

        check(canOpen(target, passphrase)) { "bản mã hóa không mở được, giữ nguyên database cũ" }
        // File -wal/-shm của bản cũ mà nằm cạnh bản mới sẽ làm hỏng database
        File(file.path + "-wal").delete()
        File(file.path + "-shm").delete()
        check(target.renameTo(file)) { "không thay được database bằng bản mã hóa" }
    }

    /** false chỉ khi file không giải mã được bằng khóa này; lỗi khác (đĩa đầy, file bị khóa) được ném ra. */
    private fun canOpen(file: File, passphrase: ByteArray): Boolean = try {
        val db = SQLiteDatabase.openDatabase(file.path, passphrase, null, SQLiteDatabase.OPEN_READWRITE, null, null)
        try {
            db.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }
        } finally {
            db.close()
        }
        true
    } catch (e: android.database.sqlite.SQLiteException) {
        if (e.message?.contains("not a database", ignoreCase = true) != true) throw e
        false
    }

    private fun deleteDatabaseFiles(file: File) {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) File(file.path + suffix).delete()
    }
}

/**
 * Bọc open helper thật: chỉ tạo nó (nạp thư viện native, đọc khóa từ Keystore, chuyển đổi database cũ) khi
 * database được mở lần đầu. Room tạo helper ngay lúc build() — thường trên luồng giao diện — nhưng chỉ mở
 * database ở luồng nền.
 */
private class LazyOpenHelper(
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val factory: () -> SupportSQLiteOpenHelper.Factory
) : SupportSQLiteOpenHelper {
    private var helper: SupportSQLiteOpenHelper? = null
    private var writeAheadLogging: Boolean? = null

    @Synchronized
    private fun helper(): SupportSQLiteOpenHelper =
        helper ?: factory().create(configuration).also { created ->
            writeAheadLogging?.let(created::setWriteAheadLoggingEnabled)
            helper = created
        }

    override val databaseName: String? get() = configuration.name
    override val writableDatabase: SupportSQLiteDatabase get() = helper().writableDatabase
    override val readableDatabase: SupportSQLiteDatabase get() = helper().readableDatabase

    @Synchronized
    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        writeAheadLogging = enabled
        helper?.setWriteAheadLoggingEnabled(enabled)
    }

    @Synchronized
    override fun close() {
        helper?.close()
    }
}
