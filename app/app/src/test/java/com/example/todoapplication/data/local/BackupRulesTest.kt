package com.example.todoapplication.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Database cục bộ chứa task và lịch sử chat: không được đưa lên Auto Backup hay chuyển sang máy khác.
 * Test đọc thẳng file XML quy tắc (thư mục chạy unit test là module app), nên đổi tên database mà quên
 * sửa quy tắc sẽ bị phát hiện.
 */
class BackupRulesTest {

    private val databaseFiles = setOf(AppDatabase.NAME, "${AppDatabase.NAME}-wal", "${AppDatabase.NAME}-shm")

    private fun excludedDatabases(file: String, section: String): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file"))
        val parent = doc.getElementsByTagName(section).item(0) as Element
        val excludes = parent.getElementsByTagName("exclude")
        return (0 until excludes.length)
            .map { excludes.item(it) as Element }
            .filter { it.getAttribute("domain") == "database" }
            .map { it.getAttribute("path") }
            .toSet()
    }

    @Test
    fun `database is excluded from auto backup before Android 12`() {
        assertEquals(databaseFiles, excludedDatabases("backup_rules.xml", "full-backup-content"))
    }

    @Test
    fun `database is excluded from cloud backup on Android 12 and later`() {
        assertEquals(databaseFiles, excludedDatabases("data_extraction_rules.xml", "cloud-backup"))
    }

    @Test
    fun `database is excluded from device to device transfer`() {
        assertEquals(databaseFiles, excludedDatabases("data_extraction_rules.xml", "device-transfer"))
    }

    private fun excludedPrefs(file: String, section: String): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file"))
        val excludes = (doc.getElementsByTagName(section).item(0) as Element).getElementsByTagName("exclude")
        return (0 until excludes.length)
            .map { excludes.item(it) as Element }
            .filter { it.getAttribute("domain") == "sharedpref" }
            .map { it.getAttribute("path") }
            .toSet()
    }

    // Khóa database đã bọc chỉ dùng được trên đúng máy này: sao lưu nó vừa vô ích vừa thừa
    @Test
    fun `database key file is excluded from every backup path`() {
        val keyFile = "${DatabaseKeyStore.PREFS_NAME}.xml"
        listOf(
            "backup_rules.xml" to "full-backup-content",
            "data_extraction_rules.xml" to "cloud-backup",
            "data_extraction_rules.xml" to "device-transfer"
        ).forEach { (file, section) ->
            assertTrue("$file/$section", keyFile in excludedPrefs(file, section))
        }
    }
}
