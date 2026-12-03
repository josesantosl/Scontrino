package com.pepesantos.scontrino.data.backup

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.pepesantos.scontrino.BuildConfig
import com.pepesantos.scontrino.data.AppDatabase
import com.pepesantos.scontrino.data.backup.BackupArchive.InvalidBackupException
import com.pepesantos.scontrino.data.backup.BackupArchive.Reason
import com.pepesantos.scontrino.data.model.Item
import com.pepesantos.scontrino.data.model.LoyaltyCard
import com.pepesantos.scontrino.data.model.Product
import com.pepesantos.scontrino.data.model.Receipt
import com.pepesantos.scontrino.data.model.Store
import com.pepesantos.scontrino.data.repository.ProductRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backups of the stores, loyalty cards and receipts in a file the user saves or shares: the app
 * itself never sends it anywhere. Meant for moving to a new phone, or for two people keeping
 * their shopping in sync by passing the file back and forth: importing only adds what this phone
 * lacks (see [BackupMerge]) and never deletes or changes anything.
 */
class BackupManager(context: Context) {

    private val appContext = context.applicationContext
    private val database get() = AppDatabase.getDatabase(appContext)
    private val shareDir get() = File(appContext.cacheDir, SHARE_DIR)

    /** A backup read and checked, waiting for the user to confirm the import. */
    class PreparedImport internal constructor(internal val data: BackupData, val plan: ImportPlan) {
        /** When the backup was made (epoch millis), or null if unknown. */
        val createdAt: Long? get() = data.createdAt.takeIf { it > 0 }
    }

    fun encryptionSupported(): Boolean = BackupArchive.encryptionSupported()

    /**
     * Suggested file name, with the date so several backups can be told apart. Always .json,
     * encrypted or not (see [BackupArchive]).
     */
    fun fileName(now: Date = Date()): String =
        "scontrino-${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(now)}.json"

    /** Writes a backup to [uri] (picked by the user), encrypted with [password] if given. */
    suspend fun export(uri: Uri, password: CharArray?) = withContext(Dispatchers.IO) {
        val file = backupFile(password)
        val out = appContext.contentResolver.openOutputStream(uri, "w") ?: throw IOException("No output for $uri")
        out.use { it.write(file.toByteArray()) }
    }

    /**
     * Writes a backup to the cache and returns the share sheet for it. The file stays until the
     * next share or [clearShared]: the receiving app may read it after the sheet closes.
     */
    suspend fun shareIntent(password: CharArray?): Intent = withContext(Dispatchers.IO) {
        val text = backupFile(password)
        clearShared()
        val file = File(shareDir.apply { mkdirs() }, fileName())
        file.writeText(text)
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}$SHARE_AUTHORITY_SUFFIX", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            // The ClipData carries the read grant through the chooser to the target app.
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, null)
    }

    fun clearShared() {
        shareDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * The text of the file at [uri], kept so a password can be asked and tried again. A file over
     * [MAX_FILE_BYTES] is no backup (decades of receipts take a few MB): NOT_A_BACKUP, before
     * reading it all into memory. Throws IOException if it can't be read, also when the app that
     * gave it took the permission back.
     */
    suspend fun readFile(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val input = appContext.contentResolver.openInputStream(uri) ?: throw IOException("No input for $uri")
            input.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > MAX_FILE_BYTES) throw InvalidBackupException(Reason.NOT_A_BACKUP)
                    out.write(buffer, 0, read)
                }
                out.toByteArray().decodeToString()
            }
        } catch (e: SecurityException) {
            throw IOException(e)
        }
    }

    /** Throws [InvalidBackupException] if [file] isn't even JSON. */
    fun isEncrypted(file: String): Boolean = BackupArchive.isEncrypted(file)

    /**
     * Reads a backup and works out what it would add, without touching anything. Throws
     * [BackupArchive.InvalidBackupException] when it can't be imported.
     */
    suspend fun prepareImport(file: String, password: CharArray?): PreparedImport = withContext(Dispatchers.Default) {
        val data = BackupData.fromJson(BackupArchive.read(file, password))
        PreparedImport(data, plan(data))
    }

    /** Adds what [prepared] brings and this phone lacks, all or nothing. */
    suspend fun import(prepared: PreparedImport) = withContext(Dispatchers.IO) {
        val db = database
        db.withTransaction {
            // Planned again inside the transaction, in case something was saved meanwhile.
            val data = prepared.data
            val plan = plan(data)
            val storeDao = db.storeDao()
            plan.storeFills.forEach { storeDao.update(it) }
            val newStoreIds = plan.newStores.map { store ->
                storeDao.insert(Store(name = store.name.trim(), color = store.color, vatNumber = store.vatNumber)).toInt()
            }
            fun storeId(index: Int): Int = when (val target = plan.storeTargets[index]) {
                is ImportPlan.StoreTarget.Existing -> target.id
                is ImportPlan.StoreTarget.New -> newStoreIds[target.index]
            }

            val cardDao = db.loyaltyCardDao()
            var position = cardDao.nextPosition()
            plan.newCards.forEach { card ->
                cardDao.insert(LoyaltyCard(storeId = storeId(card.store), cardNumber = card.number, position = position++))
            }

            val productDao = db.productDao()
            val products = productDao.getAll().associateByTo(HashMap()) { it.name.lowercase() }
            val categories = db.categoryDao().getAll().associate { it.label to it.id }
            val receiptDao = db.receiptDao()
            val itemDao = db.itemDao()
            plan.newReceipts.forEach { receipt ->
                val receiptId = receiptDao.insert(
                    Receipt(
                        date = receipt.date,
                        total = receipt.total,
                        storeId = storeId(receipt.store),
                        note = receipt.note,
                        currency = receipt.currency,
                        tax = receipt.tax,
                        uid = receipt.uid,
                    )
                ).toInt()
                itemDao.insertAll(receipt.items.map { item ->
                    // An existing product keeps its own category and alias.
                    val product = products.getOrPut(item.product.lowercase()) {
                        val new = Product(
                            name = item.product,
                            categoryId = categories[item.category] ?: ProductRepository.OTHER_CATEGORY_ID,
                        )
                        new.copy(id = productDao.insert(new).toInt())
                    }
                    Item(
                        productId = product.id,
                        price = item.price,
                        quantity = item.quantity,
                        receiptId = receiptId,
                        weight = item.weight,
                    )
                })
            }
        }
    }

    private suspend fun plan(data: BackupData): ImportPlan = BackupMerge.plan(
        backup = data,
        stores = database.storeDao().getAll(),
        cards = database.loyaltyCardDao().getAll(),
        receiptUids = database.receiptDao().getAllUids().toSet(),
    )

    private suspend fun backupFile(password: CharArray?): String {
        val db = database
        val stores = db.storeDao().getAll()
        val storeIndex = stores.withIndex().associate { (index, store) -> store.id to index }
        val products = db.productDao().getAll().associateBy { it.id }
        val categories = db.categoryDao().getAll().associate { it.id to it.label }
        val items = db.itemDao().getAll().groupBy { it.receiptId }
        val data = BackupData(
            createdAt = System.currentTimeMillis(),
            stores = stores.map { BackupData.Store(it.name, it.color, it.vatNumber) },
            cards = db.loyaltyCardDao().getAll().map { BackupData.Card(storeIndex.getValue(it.storeId), it.cardNumber) },
            receipts = db.receiptDao().getAll().map { receipt ->
                BackupData.Receipt(
                    uid = receipt.uid,
                    date = receipt.date,
                    total = receipt.total,
                    tax = receipt.tax,
                    currency = receipt.currency,
                    note = receipt.note,
                    store = storeIndex.getValue(receipt.storeId),
                    items = items[receipt.id].orEmpty().map { item ->
                        val product = products.getValue(item.productId)
                        BackupData.Item(
                            product = product.name,
                            category = categories[product.categoryId].orEmpty(),
                            price = item.price,
                            quantity = item.quantity,
                            weight = item.weight,
                        )
                    },
                )
            },
        )
        return BackupArchive.write(data.toJson(BuildConfig.VERSION_NAME), password)
    }

    private companion object {
        /** Must match res/xml/share_paths.xml. */
        const val SHARE_DIR = "backup-share"
        const val SHARE_AUTHORITY_SUFFIX = ".fileprovider"
        /** Encrypted or not; matches the "Open with" filter in the manifest. */
        const val MIME_TYPE = "application/json"

        /** Far beyond any real backup (a few MB after decades of receipts). */
        const val MAX_FILE_BYTES = 50 * 1024 * 1024
    }
}
