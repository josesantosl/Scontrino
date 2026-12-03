package dev.josesantosl.scontrino.ui.viewmodel

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josesantosl.scontrino.data.backup.BackupArchive.InvalidBackupException
import dev.josesantosl.scontrino.data.backup.BackupArchive.Reason
import dev.josesantosl.scontrino.data.backup.BackupManager
import dev.josesantosl.scontrino.data.backup.BackupManager.PreparedImport
import dev.josesantosl.scontrino.data.backup.ImportPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** What the backups screen shows besides its actions. */
sealed interface BackupUiState {
    data object Idle : BackupUiState
    data object Working : BackupUiState
    data object Exported : BackupUiState
    /** The share sheet to open, once. */
    data class Share(val intent: Intent) : BackupUiState
    /** The chosen file is encrypted; [wrong] after a password that didn't open it. */
    data class PasswordNeeded(val wrong: Boolean) : BackupUiState
    /** A valid backup and what it would add, waiting for the user to confirm. */
    data class ConfirmImport(val prepared: PreparedImport) : BackupUiState
    data class Imported(val plan: ImportPlan) : BackupUiState
    /** [reason] null: the file couldn't be read or written at all. */
    data class Failed(val reason: Reason?) : BackupUiState
}

/** Export (save or share) and import of the backup file (see [BackupManager]). */
class BackupViewModel(private val backupManager: BackupManager) : ViewModel() {

    private val _state = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /** The file being imported, kept while its password is asked. */
    private var pendingFile: String? = null

    val encryptionSupported: Boolean = backupManager.encryptionSupported()

    fun fileName(): String = backupManager.fileName()

    /** Saves a backup to [uri], picked by the user. */
    fun export(uri: Uri, password: CharArray?) = run(password) {
        backupManager.export(uri, password)
        BackupUiState.Exported
    }

    /** Prepares a backup to send with another app. */
    fun share(password: CharArray?) = run(password) {
        BackupUiState.Share(backupManager.shareIntent(password))
    }

    private fun run(password: CharArray?, block: suspend () -> BackupUiState) {
        _state.value = BackupUiState.Working
        viewModelScope.launch {
            _state.value = try {
                block()
            } catch (_: IOException) {
                BackupUiState.Failed(null)
            } finally {
                password?.fill('\u0000')
            }
        }
    }

    /** Reads the file picked to import; asks for its password if it has one. */
    fun open(uri: Uri) {
        _state.value = BackupUiState.Working
        viewModelScope.launch {
            val encrypted = try {
                val file = backupManager.readFile(uri)
                pendingFile = file
                backupManager.isEncrypted(file)
            } catch (_: IOException) {
                _state.value = BackupUiState.Failed(null)
                return@launch
            } catch (e: InvalidBackupException) {
                pendingFile = null
                _state.value = BackupUiState.Failed(e.reason)
                return@launch
            }
            if (encrypted) {
                _state.value = BackupUiState.PasswordNeeded(wrong = false)
            } else {
                prepare(pendingFile ?: return@launch, password = null)
            }
        }
    }

    fun unlock(password: CharArray) {
        val file = pendingFile ?: return
        _state.value = BackupUiState.Working
        viewModelScope.launch {
            try {
                prepare(file, password)
            } finally {
                password.fill('\u0000')
            }
        }
    }

    private suspend fun prepare(file: String, password: CharArray?) {
        _state.value = try {
            BackupUiState.ConfirmImport(backupManager.prepareImport(file, password)).also { pendingFile = null }
        } catch (e: InvalidBackupException) {
            if (e.reason == Reason.WRONG_PASSWORD) {
                BackupUiState.PasswordNeeded(wrong = true)
            } else {
                pendingFile = null
                BackupUiState.Failed(e.reason)
            }
        }
    }

    /** Adds the confirmed backup's new stores, cards and receipts, and its aliases with [includeAliases]. */
    fun confirmImport(includeAliases: Boolean) {
        val prepared = (_state.value as? BackupUiState.ConfirmImport)?.prepared ?: return
        _state.value = BackupUiState.Working
        viewModelScope.launch {
            backupManager.import(prepared, includeAliases)
            _state.value = BackupUiState.Imported(prepared.plan)
        }
    }

    /** Closes a dialog or message, dropping any import in progress. */
    fun dismiss() {
        pendingFile = null
        _state.value = BackupUiState.Idle
    }

    override fun onCleared() {
        backupManager.clearShared()
    }
}
