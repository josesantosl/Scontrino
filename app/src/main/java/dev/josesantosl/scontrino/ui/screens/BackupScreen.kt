package dev.josesantosl.scontrino.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.josesantosl.scontrino.R
import dev.josesantosl.scontrino.data.backup.BackupArchive.Reason
import dev.josesantosl.scontrino.ui.viewmodel.BackupUiState
import dev.josesantosl.scontrino.ui.viewmodel.BackupViewModel
import java.text.DateFormat
import java.util.Date

/** Where an export goes: a file the user picks, or another app through the share sheet. */
private enum class ExportTarget { SAVE, SHARE }

/**
 * Backups of the stores, cards and receipts: exported (saved to a file or shared with another
 * app, asked when exporting) and imported on another phone, where only what it lacks is added.
 * The password is optional and off by default: a quiet checkbox in the export dialog, not a step
 * everyone goes through. [onImported]: other screens holding data to refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(viewModel: BackupViewModel, onImported: () -> Unit, onNavigateBack: () -> Unit) {
    BackHandler(onBack = onNavigateBack)
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val working = state == BackupUiState.Working
    var showExportDialog by remember { mutableStateOf(false) }
    var protect by rememberSaveable { mutableStateOf(false) }
    // Export waiting for its password.
    var passwordFor by remember { mutableStateOf<ExportTarget?>(null) }
    // Password chosen for a save, held only until the file picker returns.
    var savePassword by remember { mutableStateOf<String?>(null) }

    // JSON whether encrypted or not (see BackupArchive).
    val createFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val password = savePassword
        savePassword = null
        if (uri != null) viewModel.export(uri, password?.toCharArray())
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.open(uri)
    }

    fun startExport(target: ExportTarget, password: String?) {
        when (target) {
            ExportTarget.SAVE -> {
                savePassword = password
                createFile.launch(viewModel.fileName())
            }
            ExportTarget.SHARE -> viewModel.share(password?.toCharArray())
        }
    }

    fun export(target: ExportTarget) {
        if (protect) passwordFor = target else startExport(target, password = null)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val savedMessage = stringResource(R.string.backups_exported)
    val importedMessage = stringResource(R.string.backups_imported)
    LaunchedEffect(state) {
        when (val current = state) {
            is BackupUiState.Share -> {
                viewModel.dismiss()
                context.startActivity(current.intent)
            }
            // Dismissed after: dismissing first would change the key and cancel the snackbar.
            BackupUiState.Exported -> {
                snackbarHostState.showSnackbar(savedMessage)
                viewModel.dismiss()
            }
            is BackupUiState.Imported -> {
                onImported()
                snackbarHostState.showSnackbar(importedMessage)
                viewModel.dismiss()
            }
            else -> Unit
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backups_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.add_receipt_back)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            if (working) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(4.dp))
            }
            Text(
                stringResource(R.string.backups_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.backups_export)) },
                supportingContent = { Text(stringResource(R.string.backups_export_subtitle)) },
                leadingContent = { Icon(Icons.Filled.Upload, contentDescription = null) },
                modifier = Modifier.clickable(enabled = !working) { showExportDialog = true }
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.backups_import)) },
                supportingContent = { Text(stringResource(R.string.backups_import_subtitle)) },
                leadingContent = { Icon(Icons.Filled.Download, contentDescription = null) },
                modifier = Modifier.clickable(enabled = !working) { openFile.launch(arrayOf("*/*")) }
            )
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.backups_export)) },
            text = {
                // On the dialog's own background, not the list's.
                val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
                Column {
                    ListItem(
                        colors = itemColors,
                        headlineContent = { Text(stringResource(R.string.backups_save)) },
                        supportingContent = { Text(stringResource(R.string.backups_save_subtitle)) },
                        leadingContent = { Icon(Icons.Filled.Save, contentDescription = null) },
                        modifier = Modifier.clickable {
                            showExportDialog = false
                            export(ExportTarget.SAVE)
                        }
                    )
                    ListItem(
                        colors = itemColors,
                        headlineContent = { Text(stringResource(R.string.backups_share)) },
                        supportingContent = { Text(stringResource(R.string.backups_share_subtitle)) },
                        leadingContent = { Icon(Icons.Filled.Share, contentDescription = null) },
                        modifier = Modifier.clickable {
                            showExportDialog = false
                            export(ExportTarget.SHARE)
                        }
                    )
                    if (viewModel.encryptionSupported) {
                        HorizontalDivider()
                        ListItem(
                            colors = itemColors,
                            headlineContent = {
                                Text(
                                    stringResource(R.string.backups_password_protect),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            trailingContent = { Checkbox(checked = protect, onCheckedChange = null) },
                            modifier = Modifier.toggleable(
                                value = protect,
                                role = Role.Checkbox,
                                onValueChange = { protect = it },
                            )
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text(stringResource(R.string.delete_cancel))
                }
            },
        )
    }

    passwordFor?.let { target ->
        NewPasswordDialog(
            onConfirm = { password ->
                passwordFor = null
                startExport(target, password)
            },
            onDismiss = { passwordFor = null },
        )
    }

    when (val current = state) {
        is BackupUiState.PasswordNeeded -> UnlockDialog(
            wrong = current.wrong,
            onConfirm = { viewModel.unlock(it.toCharArray()) },
            onDismiss = viewModel::dismiss,
        )
        is BackupUiState.ConfirmImport -> {
            val prepared = current.prepared
            val plan = prepared.plan
            if (plan.isEmpty) {
                AlertDialog(
                    onDismissRequest = viewModel::dismiss,
                    text = { Text(stringResource(R.string.backups_import_nothing)) },
                    confirmButton = {
                        TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.add_receipt_ok)) }
                    },
                )
            } else {
                // Ticked by default only on a phone without aliases of its own (e.g. a new one).
                var includeAliases by remember(prepared) { mutableStateOf(!plan.phoneHasAliases) }
                val onlyAliases = plan.newReceipts.isEmpty() && plan.newStores.isEmpty() && plan.newCards.isEmpty()
                AlertDialog(
                    onDismissRequest = viewModel::dismiss,
                    title = { Text(stringResource(R.string.backups_import_title)) },
                    text = {
                        Column {
                            prepared.createdAt?.let {
                                Text(
                                    stringResource(
                                        R.string.backups_import_date,
                                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))
                                    )
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Text(stringResource(R.string.backups_import_new_receipts, plan.newReceipts.size))
                            if (plan.existingReceipts > 0) {
                                Text(stringResource(R.string.backups_import_existing_receipts, plan.existingReceipts))
                            }
                            if (plan.newStores.isNotEmpty()) {
                                Text(stringResource(R.string.backups_import_new_stores, plan.newStores.size))
                            }
                            if (plan.newCards.isNotEmpty()) {
                                Text(stringResource(R.string.backups_import_new_cards, plan.newCards.size))
                            }
                            if (plan.newAliases.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .toggleable(
                                            value = includeAliases,
                                            role = Role.Checkbox,
                                            onValueChange = { includeAliases = it },
                                        ),
                                ) {
                                    Checkbox(checked = includeAliases, onCheckedChange = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.backups_import_aliases, plan.newAliases.size))
                                }
                                Text(
                                    stringResource(R.string.backups_import_aliases_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.backups_import_message),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = { viewModel.confirmImport(includeAliases) },
                            enabled = !onlyAliases || includeAliases,
                        ) {
                            Text(stringResource(R.string.backups_import_confirm))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.delete_cancel)) }
                    },
                )
            }
        }
        is BackupUiState.Failed -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            text = {
                Text(
                    stringResource(
                        when (current.reason) {
                            null -> R.string.backups_error_io
                            Reason.TOO_NEW -> R.string.backups_error_too_new
                            Reason.ENCRYPTION_UNSUPPORTED -> R.string.backups_error_encryption
                            Reason.NOT_A_BACKUP, Reason.PASSWORD_NEEDED, Reason.WRONG_PASSWORD ->
                                R.string.backups_error_not_backup
                        }
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismiss) { Text(stringResource(R.string.add_receipt_ok)) }
            },
        )
        else -> Unit
    }
}

/** Password for a new backup, typed twice. Nothing else asked: no rules on its strength. */
@Composable
private fun NewPasswordDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val mismatch = repeat.isNotEmpty() && repeat != password
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backups_password_protect)) },
        text = {
            Column {
                PasswordField(value = password, onValueChange = { password = it }, label = R.string.backups_password)
                PasswordField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    label = R.string.backups_password_repeat,
                    error = if (mismatch) stringResource(R.string.backups_password_mismatch) else null,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.backups_password_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = password.isNotEmpty() && password == repeat,
            ) { Text(stringResource(R.string.add_receipt_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_cancel)) }
        },
    )
}

/** Password of an encrypted backup being imported. */
@Composable
private fun UnlockDialog(wrong: Boolean, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backups_unlock_title)) },
        text = {
            PasswordField(
                value = password,
                onValueChange = { password = it },
                label = R.string.backups_password,
                error = if (wrong) stringResource(R.string.backups_wrong_password) else null,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty()) {
                Text(stringResource(R.string.backups_unlock))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_cancel)) }
        },
    )
}

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: Int, error: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}
