package dev.josesantosl.scontrino.data.backup

import dev.josesantosl.scontrino.data.backup.BackupArchive.InvalidBackupException
import dev.josesantosl.scontrino.data.backup.BackupArchive.Reason
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupArchiveTest {

    private val content = """{"app":"scontrino","format":1,"stores":[{"name":"Lidl"}]}"""

    private fun assertFails(reason: Reason, block: () -> Unit) {
        try {
            block()
            fail("Expected $reason")
        } catch (e: InvalidBackupException) {
            assertEquals(reason, e.reason)
        }
    }

    @Test
    fun plainBackupIsTheContentItself() {
        val file = BackupArchive.write(content, password = null)
        assertFalse(BackupArchive.isEncrypted(file))
        assertEquals(content, BackupArchive.read(file, password = null))
    }

    @Test
    fun encryptedBackupIsJsonTooAndReadsBackWithItsPassword() {
        val file = BackupArchive.write(content, "correct horse".toCharArray())
        assertEquals("scontrino", JSONObject(file).getString("app"))
        assertTrue(BackupArchive.isEncrypted(file))
        assertFalse(file.contains("Lidl"))
        assertEquals(content, BackupArchive.read(file, "correct horse".toCharArray()))
    }

    @Test
    fun encryptedBackupNeedsThePassword() {
        val file = BackupArchive.write(content, "pw".toCharArray())
        assertFails(Reason.PASSWORD_NEEDED) { BackupArchive.read(file, password = null) }
        assertFails(Reason.WRONG_PASSWORD) { BackupArchive.read(file, "wrong".toCharArray()) }
    }

    @Test
    fun changedIterationCountIsRejected() {
        val root = JSONObject(BackupArchive.write(content, "pw".toCharArray()))
        val encrypted = root.getJSONObject("encrypted")
        encrypted.put("iterations", encrypted.getInt("iterations") + 1)
        assertFails(Reason.WRONG_PASSWORD) { BackupArchive.read(root.toString(), "pw".toCharArray()) }
    }

    @Test
    fun damagedEncryptedBackupIsNotABackup() {
        val root = JSONObject(BackupArchive.write(content, "pw".toCharArray()))
        root.getJSONObject("encrypted").put("salt", "not base64!")
        assertFails(Reason.NOT_A_BACKUP) { BackupArchive.read(root.toString(), "pw".toCharArray()) }
    }

    @Test
    fun otherFilesAreNotBackups() {
        assertFails(Reason.NOT_A_BACKUP) { BackupArchive.isEncrypted("just text") }
        assertFails(Reason.NOT_A_BACKUP) { BackupArchive.read("", null) }
    }
}
