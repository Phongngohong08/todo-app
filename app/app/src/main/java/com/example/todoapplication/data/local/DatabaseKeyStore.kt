package com.example.todoapplication.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Khóa của database cục bộ: 32 byte ngẫu nhiên, lưu ở dạng đã mã hóa (AES-GCM) bằng một khóa nằm trong
 * Android Keystore. Khóa Keystore không rời khỏi máy, nên bản sao file mang đi nơi khác không giải mã được.
 */
class DatabaseKeyStore(
    context: Context,
    private val prefsName: String = PREFS_NAME,
    private val alias: String = KEY_ALIAS
) {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    /**
     * Khóa đã lưu, hoặc null nếu chưa có hay không còn giải mã được (mất khóa Keystore, dữ liệu hỏng).
     * Lỗi tạm thời khác của Keystore được ném ra: thà dừng còn hơn kết luận nhầm là mất khóa rồi xóa dữ liệu.
     */
    fun load(): ByteArray? {
        val stored = prefs.getString(KEY_WRAPPED, null) ?: return null
        val wrappingKey = keystore().getKey(alias, null) as SecretKey? ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        } catch (e: AEADBadTagException) {
            null
        } catch (e: KeyPermanentlyInvalidatedException) {
            null
        } catch (e: IllegalArgumentException) {
            null // chuỗi lưu không phải Base64 hợp lệ
        }
    }

    /** Tạo khóa database mới, ghi đè khóa cũ. Ghi đồng bộ: khóa phải nằm trên đĩa trước khi dùng để mã hóa. */
    fun create(): ByteArray {
        val databaseKey = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        val wrapped = cipher.iv + cipher.doFinal(databaseKey)
        check(prefs.edit().putString(KEY_WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP)).commit()) {
            "không ghi được khóa database"
        }
        return databaseKey
    }

    /** Xóa khóa đã lưu và khóa Keystore (dùng trong test). */
    fun clear() {
        prefs.edit().clear().commit()
        keystore().deleteEntry(alias)
    }

    private fun keystore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun wrappingKey(): SecretKey {
        (keystore().getKey(alias, null) as SecretKey?)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        /** Cũng bị loại khỏi sao lưu (res/xml/backup_rules.xml, data_extraction_rules.xml). */
        const val PREFS_NAME = "todo_db_key"
        private const val KEY_ALIAS = "todo_database_key"
        private const val KEY_WRAPPED = "wrapped_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BYTES = 32
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
