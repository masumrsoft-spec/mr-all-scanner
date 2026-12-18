package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.FolderEntity
import com.example.data.local.PdfPageSize
import com.example.data.local.UserSettings
import com.example.drive.BACKUP_FOLDER_NAME
import com.example.drive.DriveBackupFile
import com.example.ui.DriveUiState
import com.example.ui.theme.SyncedEmerald
import com.example.ui.theme.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAndDriveScreen(
    settings: UserSettings,
    folders: List<FolderEntity>,
    driveState: DriveUiState,
    onConnectGoogle: () -> Unit,
    onDisconnectGoogle: () -> Unit,
    onBackupAllToDrive: () -> Unit,
    onFetchDriveBackups: () -> Unit,
    onRestoreBackupFile: (DriveBackupFile) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDefaultPageSize: (PdfPageSize) -> Unit,
    onSetPin: (String?) -> Unit,
    onToggleFolderLock: (FolderEntity, Boolean) -> Unit,
    onDeleteFolder: (FolderEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showPinSetupDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings & Cloud Backup") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Google Drive Backup & Restore Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Google Drive Backup", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = settings.connectedGoogleEmail ?: "Not connected",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (settings.connectedGoogleEmail != null) SyncedEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (settings.connectedGoogleEmail != null) {
                                IconButton(onClick = onDisconnectGoogle) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Disconnect Google account")
                                }
                            }
                        }

                        Text(
                            text = "Saves multi-page PDFs privately in your Google Drive folder \"$BACKUP_FOLDER_NAME\" using drive.file access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (settings.lastDriveBackupAt != null) {
                            val formatted = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
                                .format(Date(settings.lastDriveBackupAt))
                            Text(
                                text = "Last backup: $formatted",
                                style = MaterialTheme.typography.labelSmall,
                                color = SyncedEmerald
                            )
                        }

                        if (settings.connectedGoogleEmail == null) {
                            Button(
                                onClick = onConnectGoogle,
                                enabled = !driveState.isSigningIn,
                                modifier = Modifier.fillMaxWidth().testTag("settings_connect_google_button")
                            ) {
                                if (driveState.isSigningIn) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("Sign in with Google")
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onBackupAllToDrive,
                                    enabled = !driveState.isSyncing,
                                    modifier = Modifier.weight(1f).testTag("settings_backup_drive_button")
                                ) {
                                    if (driveState.isSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.Default.CloudUpload, null, Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text("Backup Now")
                                }

                                OutlinedButton(
                                    onClick = onFetchDriveBackups,
                                    enabled = !driveState.isRestoring,
                                    modifier = Modifier.weight(1f).testTag("settings_restore_drive_button")
                                ) {
                                    if (driveState.isRestoring) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Default.CloudDownload, null, Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text("Restore")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Backup New Scans", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Automatically upload PDFs when saved",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.autoBackupDrive,
                                    onCheckedChange = onToggleAutoBackup
                                )
                            }
                        }

                        if (driveState.remoteBackups.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Available Drive Backups", style = MaterialTheme.typography.titleSmall)
                            driveState.remoteBackups.forEach { file ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, style = MaterialTheme.typography.bodyMedium)
                                            val kb = (file.sizeBytes / 1024).coerceAtLeast(1)
                                            Text(
                                                "${kb} KB • ${file.modifiedTime.take(10)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        TextButton(onClick = { onRestoreBackupFile(file) }) {
                                            Text("Restore")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Appearance & Export Defaults
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Appearance & PDF Defaults", style = MaterialTheme.typography.titleMedium)

                        Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }

                        Text("Default Export Page Size", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PdfPageSize.entries.forEach { size ->
                                FilterChip(
                                    selected = settings.defaultPageSize == size,
                                    onClick = { onSetDefaultPageSize(size) },
                                    label = { Text(size.label) }
                                )
                            }
                        }
                    }
                }
            }

            // Folder Privacy & PIN Security
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Private Folder PIN", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (settings.hasFolderPin) "PIN lock is active" else "No PIN configured",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row {
                                TextButton(onClick = { showPinSetupDialog = true }) {
                                    Text(if (settings.hasFolderPin) "Change PIN" else "Set PIN")
                                }
                                if (settings.hasFolderPin) {
                                    TextButton(onClick = { onSetPin(null) }) {
                                        Text("Remove", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }

                        if (folders.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Folders", style = MaterialTheme.typography.titleSmall)
                            folders.forEach { folder ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = Color(folder.colorHex),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(folder.name, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = {
                                            if (!settings.hasFolderPin && !folder.isLocked) {
                                                showPinSetupDialog = true
                                            } else {
                                                onToggleFolderLock(folder, !folder.isLocked)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (folder.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                            contentDescription = "Toggle folder lock"
                                        )
                                    }
                                    IconButton(onClick = { onDeleteFolder(folder) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete folder")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showPinSetupDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text(if (settings.hasFolderPin) "Change Folder PIN" else "Set Folder PIN") },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6 && it.all { ch -> ch.isDigit() }) pin = it },
                    label = { Text("Enter 4–6 digit PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetPin(pin)
                        showPinSetupDialog = false
                    },
                    enabled = pin.length >= 4
                ) { Text("Save PIN") }
            },
            dismissButton = {
                TextButton(onClick = { showPinSetupDialog = false }) { Text("Cancel") }
            }
        )
    }
}
