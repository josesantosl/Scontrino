package dev.josesantosl.scontrino.data.backup

import dev.josesantosl.scontrino.data.backup.BackupArchive.InvalidBackupException
import dev.josesantosl.scontrino.data.backup.BackupArchive.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class BackupDataTest {

    private val data = BackupData(
        createdAt = 1_764_000_000_000,
        stores = listOf(
            BackupData.Store("Esselunga", color = 0xFFD32F2F, vatNumber = "04916380159"),
            BackupData.Store("Mercato", color = null, vatNumber = null),
        ),
        cards = listOf(BackupData.Card(store = 0, number = "2 6000 1234")),
        receipts = listOf(
            BackupData.Receipt(
                uid = "a1", date = 1_763_000_000_000, total = 12.34, tax = 0.0, currency = "EUR",
                note = null, store = 0,
                items = listOf(
                    BackupData.Item("LATTE INTERO", "dairy", 1.29, 2, weight = 1000.0),
                    BackupData.Item("BANANE", "fruit_veg", 9.76, 1, weight = null),
                ),
            ),
            BackupData.Receipt(
                uid = "b2", date = 1_763_100_000_000, total = 3.5, tax = 0.28, currency = "USD",
                note = "lista", store = 1, items = emptyList(),
            ),
        ),
        aliases = listOf(BackupData.Alias("latte", "dairy", listOf("LATTE INTERO", "LATTE PS 1L"))),
    )

    private fun assertFails(reason: Reason, json: String) {
        try {
            BackupData.fromJson(json)
            fail("Expected $reason")
        } catch (e: InvalidBackupException) {
            assertEquals(reason, e.reason)
        }
    }

    @Test
    fun roundTrip() {
        assertEquals(data, BackupData.fromJson(data.toJson(appVersion = "1.0")))
    }

    @Test
    fun backupsWithoutAliasesStillRead() {
        val json = """{"app":"scontrino","format":1,"stores":[],"cards":[],"receipts":[]}"""
        assertEquals(emptyList<BackupData.Alias>(), BackupData.fromJson(json).aliases)
    }

    @Test
    fun otherFilesAreNotBackups() {
        assertFails(Reason.NOT_A_BACKUP, "just text")
        assertFails(Reason.NOT_A_BACKUP, "")
        assertFails(Reason.NOT_A_BACKUP, """{"app":"other","format":1}""")
        // Ours, but a store index that doesn't exist.
        assertFails(
            Reason.NOT_A_BACKUP,
            """{"app":"scontrino","format":1,"stores":[],"cards":[{"store":0,"number":"1"}],"receipts":[]}""",
        )
    }

    @Test
    fun newerFormatAsksToUpdate() {
        assertFails(Reason.TOO_NEW, """{"app":"scontrino","format":99}""")
    }
}
