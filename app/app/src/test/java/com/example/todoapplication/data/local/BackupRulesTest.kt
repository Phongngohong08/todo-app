package com.example.todoapplication.data.local

import org.junit.Assert.assertEquals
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
}
