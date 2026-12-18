package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DocumentEntity
import com.example.data.local.FolderEntity
import com.example.data.local.SyncStatus
import com.example.data.local.TRASH_RETENTION_MS
import com.example.drive.DriveBackupFile
import com.example.ui.DriveUiState
import com.example.ui.theme.CyanLaser
import com.example.ui.theme.ElectricCobalt
import com.example.ui.theme.LocalAmber
import com.example.ui.theme.MidnightIndigo
import com.example.ui.theme.SyncedEmerald
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    documents: List<DocumentEntity>,
    trashedDocuments: List<DocumentEntity>,
    folders: List<FolderEntity>,
    selectedFolderId: Long?,
    isTrashSelected: Boolean,
    unlockedFolderIds: Set<Long>,
    searchQuery: String,
    isGridView: Boolean,
    hasFolderPin: Boolean,
    connectedEmail: String?,
    driveState: DriveUiState,
    onSearchChange: (String) -> Unit,
    onSelectFolder: (Long?) -> Unit,
    onSelectTrash: (Boolean) -> Unit,
    onUnlockFolder: (Long) -> Unit,
    onLockFolderSession: (Long) -> Unit,
    onVerifyPin: (String) -> Boolean,
    onSetNewPin: (String) -> Unit,
    onCreateFolder: (String, Long, Boolean) -> Unit,
    onToggleFolderLock: (FolderEntity, Boolean) -> Unit,
    onDeleteFolder: (FolderEntity) -> Unit,
    onToggleGridView: () -> Unit,
    onOpenScanCamera: () -> Unit,
    onOpenIdCardScan: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenGalleryImport: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onRenameDocument: (Long, String) -> Unit,
    onMoveDocument: (Long, Long?) -> Unit,
    onUpdateTags: (Long, String) -> Unit,
    onShareDocumentPdf: (Long) -> Unit,
    onBackupSingleDocument: (Long) -> Unit,
    onDeleteDocument: (Long) -> Unit,
    onRestoreDocument: (Long) -> Unit,
    onDeleteDocumentForever: (Long) -> Unit,
    onEmptyTrash: () -> Unit,
    onBackupAllDrive: () -> Unit,
    onConnectGoogle: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var pendingUnlockFolder by remember { mutableStateOf<FolderEntity?>(null) }
    var showSetPinForFolderLock by remember { mutableStateOf<FolderEntity?>(null) }
    var renameDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var moveDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var tagsDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var deleteForeverDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var inspectTrashDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_scan_mr_bg),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Image(
                                painter = painterResource(id = R.drawable.ic_scan_mr_foreground),
                                contentDescription = "MR All Scanner icon",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(29.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "MR All Scanner",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = connectedEmail ?: "Offline Ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (connectedEmail != null) SyncedEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (connectedEmail == null) onConnectGoogle() else onBackupAllDrive()
                        },
                        modifier = Modifier.testTag("top_drive_sync_button")
                    ) {
                        if (driveState.isSyncing || driveState.isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (connectedEmail != null) Icons.Default.CloudUpload else Icons.Default.CloudOff,
                                contentDescription = "Google Drive Backup",
                                tint = if (connectedEmail != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleGridView,
                        modifier = Modifier.testTag("toggle_view_button")
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = "Toggle Grid or List view"
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            if (!isTrashSelected) {
                ExtendedFloatingActionButton(
                    onClick = onOpenScanCamera,
                    icon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                    text = { Text("Scan") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("fab_scan")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            // Search field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_documents_input"),
                placeholder = { Text("Search documents or tags...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(Modifier.height(12.dp))

            // Quick Actions Grid Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Default.CameraAlt,
                    label = "Scan Doc",
                    tint = ElectricCobalt,
                    onClick = onOpenScanCamera,
                    modifier = Modifier.weight(1f).testTag("quick_scan_doc")
                )
                QuickActionTile(
                    icon = Icons.Default.Badge,
                    label = "ID / NID",
                    tint = CyanLaser,
                    onClick = onOpenIdCardScan,
                    modifier = Modifier.weight(1f).testTag("quick_id_card")
                )
                QuickActionTile(
                    icon = Icons.Default.QrCodeScanner,
                    label = "QR Code",
                    tint = Color(0xFF7C3AED),
                    onClick = onOpenQrScanner,
                    modifier = Modifier.weight(1f).testTag("quick_qr")
                )
                QuickActionTile(
                    icon = Icons.Default.PhotoLibrary,
                    label = "Import",
                    tint = SyncedEmerald,
                    onClick = onOpenGalleryImport,
                    modifier = Modifier.weight(1f).testTag("quick_gallery")
                )
            }

            Spacer(Modifier.height(12.dp))

            // Folders / Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !isTrashSelected && selectedFolderId == null,
                    onClick = { onSelectFolder(null) },
                    label = { Text("All Docs") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("folder_chip_all")
                )

                folders.forEach { folder ->
                    val isUnlocked = !folder.isLocked || folder.id in unlockedFolderIds
                    FilterChip(
                        selected = !isTrashSelected && selectedFolderId == folder.id,
                        onClick = {
                            if (folder.isLocked && folder.id !in unlockedFolderIds) {
                                pendingUnlockFolder = folder
                            } else {
                                onSelectFolder(folder.id)
                            }
                        },
                        label = { Text(folder.name) },
                        leadingIcon = {
                            Icon(
                                imageVector = when {
                                    folder.isLocked && !isUnlocked -> Icons.Default.Lock
                                    folder.isLocked && isUnlocked -> Icons.Default.LockOpen
                                    else -> Icons.Default.Folder
                                },
                                contentDescription = null,
                                tint = Color(folder.colorHex),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                FilterChip(
                    selected = isTrashSelected,
                    onClick = { onSelectTrash(!isTrashSelected) },
                    label = {
                        Text(
                            if (trashedDocuments.isNotEmpty()) {
                                "Recycle Bin (${trashedDocuments.size})"
                            } else {
                                "Recycle Bin"
                            }
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = if (isTrashSelected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("recycle_bin_chip")
                )

                FilterChip(
                    selected = false,
                    onClick = { showCreateFolderDialog = true },
                    label = { Text("New Folder") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("new_folder_chip")
                )
            }

            // Locked folder active banner
            val activeFolder = folders.find { it.id == selectedFolderId }
            AnimatedVisibility(visible = !isTrashSelected && activeFolder?.isLocked == true) {
                if (activeFolder != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${activeFolder.name} unlocked",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            TextButton(onClick = { onLockFolderSession(activeFolder.id) }) {
                                Text("Lock Now")
                            }
                        }
                    }
                }
            }

            // Recycle Bin info & Empty Trash banner
            AnimatedVisibility(visible = isTrashSelected) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Items stay here 30 days before permanent removal.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (trashedDocuments.isNotEmpty()) {
                            TextButton(
                                onClick = { showEmptyTrashDialog = true },
                                modifier = Modifier.testTag("empty_trash_button")
                            ) {
                                Text("Empty", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (isTrashSelected) {
                if (trashedDocuments.isEmpty()) {
                    EmptyTrashPlaceholder(hasQuery = searchQuery.isNotBlank())
                } else if (isGridView) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(trashedDocuments, key = { it.id }) { doc ->
                            TrashGridCard(
                                doc = doc,
                                onClick = { inspectTrashDoc = doc },
                                onRestore = { onRestoreDocument(doc.id) },
                                onDeleteForever = { deleteForeverDoc = doc }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(trashedDocuments, key = { it.id }) { doc ->
                            TrashListRow(
                                doc = doc,
                                onClick = { inspectTrashDoc = doc },
                                onRestore = { onRestoreDocument(doc.id) },
                                onDeleteForever = { deleteForeverDoc = doc }
                            )
                        }
                    }
                }
            } else if (documents.isEmpty()) {
                EmptyDashboardPlaceholder(
                    hasQuery = searchQuery.isNotBlank() || selectedFolderId != null,
                    onScanClick = onOpenScanCamera,
                    onImportClick = onOpenGalleryImport
                )
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(documents, key = { it.id }) { doc ->
                        DocumentGridCard(
                            doc = doc,
                            onClick = { onOpenDocument(doc.id) },
                            onRename = { renameDoc = doc },
                            onMove = { moveDoc = doc },
                            onEditTags = { tagsDoc = doc },
                            onSharePdf = { onShareDocumentPdf(doc.id) },
                            onBackupDrive = { onBackupSingleDocument(doc.id) },
                            onDelete = { deleteDoc = doc }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(documents, key = { it.id }) { doc ->
                        DocumentListRow(
                            doc = doc,
                            onClick = { onOpenDocument(doc.id) },
                            onRename = { renameDoc = doc },
                            onMove = { moveDoc = doc },
                            onEditTags = { tagsDoc = doc },
                            onSharePdf = { onShareDocumentPdf(doc.id) },
                            onBackupDrive = { onBackupSingleDocument(doc.id) },
                            onDelete = { deleteDoc = doc }
                        )
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            hasFolderPin = hasFolderPin,
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name, colorHex, locked, newPin ->
                if (!newPin.isNullOrBlank()) {
                    onSetNewPin(newPin)
                }
                onCreateFolder(name, colorHex, locked)
                showCreateFolderDialog = false
            }
        )
    }

    pendingUnlockFolder?.let { folder ->
        PinPromptDialog(
            title = "Unlock \"${folder.name}\"",
            subtitle = "Enter your private folder PIN",
            onDismiss = { pendingUnlockFolder = null },
            onVerify = { pin ->
                if (onVerifyPin(pin)) {
                    onUnlockFolder(folder.id)
                    onSelectFolder(folder.id)
                    pendingUnlockFolder = null
                    true
                } else {
                    false
                }
            }
        )
    }

    renameDoc?.let { doc ->
        RenameDocumentDialog(
            currentTitle = doc.title,
            onDismiss = { renameDoc = null },
            onSave = { newName ->
                onRenameDocument(doc.id, newName)
                renameDoc = null
            }
        )
    }

    moveDoc?.let { doc ->
        MoveToFolderDialog(
            folders = folders,
            currentFolderId = doc.folderId,
            onDismiss = { moveDoc = null },
            onSelectFolder = { targetId ->
                val targetFolder = folders.find { it.id == targetId }
                if (targetFolder?.isLocked == true && !hasFolderPin) {
                    showSetPinForFolderLock = targetFolder
                } else {
                    onMoveDocument(doc.id, targetId)
                    moveDoc = null
                }
            }
        )
    }

    tagsDoc?.let { doc ->
        TagsEditDialog(
            currentTags = doc.tagsCsv,
            onDismiss = { tagsDoc = null },
            onSave = { csv ->
                onUpdateTags(doc.id, csv)
                tagsDoc = null
            }
        )
    }

    deleteDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteDoc = null },
            title = { Text("Move to Recycle Bin?") },
            text = { Text("\"${doc.title}\" will stay in Recycle Bin for 30 days so you can restore it anytime.") },
            confirmButton = {
                Button(onClick = {
                    onDeleteDocument(doc.id)
                    deleteDoc = null
                }) { Text("Move to Bin") }
            },
            dismissButton = {
                TextButton(onClick = { deleteDoc = null }) { Text("Cancel") }
            }
        )
    }

    inspectTrashDoc?.let { doc ->
        val daysLeft = computeTrashDaysLeft(doc.deletedAt)
        AlertDialog(
            onDismissRequest = { inspectTrashDoc = null },
            title = { Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = { Text("${doc.pageCount} page(s) • $daysLeft day${if (daysLeft == 1L) "" else "s"} remaining before permanent deletion.") },
            confirmButton = {
                Button(onClick = {
                    onRestoreDocument(doc.id)
                    inspectTrashDoc = null
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = {
                    inspectTrashDoc = null
                    deleteForeverDoc = doc
                }) {
                    Text("Delete Forever", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    deleteForeverDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteForeverDoc = null },
            title = { Text("Delete Permanently?") },
            text = { Text("\"${doc.title}\" and all its pages will be permanently erased and cannot be recovered.") },
            confirmButton = {
                Button(onClick = {
                    onDeleteDocumentForever(doc.id)
                    deleteForeverDoc = null
                }) { Text("Delete Forever") }
            },
            dismissButton = {
                TextButton(onClick = { deleteForeverDoc = null }) { Text("Cancel") }
            }
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text("Empty Recycle Bin?") },
            text = { Text("Permanently erase all ${trashedDocuments.size} trashed document(s)? This cannot be undone.") },
            confirmButton = {
                Button(onClick = {
                    onEmptyTrash()
                    showEmptyTrashDialog = false
                }) { Text("Empty Bin") }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SyncBadge(statusName: String) {
    val status = runCatching { SyncStatus.valueOf(statusName) }.getOrDefault(SyncStatus.LOCAL)
    val (bg, fg, icon, label) = when (status) {
        SyncStatus.SYNCED -> Quad(SyncedEmerald.copy(alpha = 0.15f), SyncedEmerald, Icons.Default.CloudDone, "Synced")
        SyncStatus.SYNCING -> Quad(ElectricCobalt.copy(alpha = 0.15f), ElectricCobalt, Icons.Default.CloudSync, "Syncing")
        SyncStatus.LOCAL -> Quad(LocalAmber.copy(alpha = 0.15f), LocalAmber, Icons.Default.CloudOff, "Local")
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = fg)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun DocumentGridCard(
    doc: DocumentEntity,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditTags: () -> Unit,
    onSharePdf: () -> Unit,
    onBackupDrive: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(doc.updatedAt) {
        SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(doc.updatedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("doc_card_${doc.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (doc.coverPath.isNotBlank() && File(doc.coverPath).exists()) {
                    AsyncImage(
                        model = File(doc.coverPath),
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        modifier = Modifier
                            .size(44.dp)
                            .align(Alignment.Center),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Page count badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MidnightIndigo.copy(alpha = 0.78f)
                ) {
                    Text(
                        text = "${doc.pageCount} pg${if (doc.pageCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                if (doc.isIdCardDoc) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = CyanLaser
                    ) {
                        Text(
                            text = "ID A4",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "Document options",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DocumentActionMenu(
                            expanded = menuExpanded,
                            onDismiss = { menuExpanded = false },
                            onRename = onRename,
                            onMove = onMove,
                            onEditTags = onEditTags,
                            onSharePdf = onSharePdf,
                            onBackupDrive = onBackupDrive,
                            onDelete = onDelete
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SyncBadge(doc.syncStatus)
                }
            }
        }
    }
}

@Composable
private fun DocumentListRow(
    doc: DocumentEntity,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditTags: () -> Unit,
    onSharePdf: () -> Unit,
    onBackupDrive: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(doc.updatedAt) {
        SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(doc.updatedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 58.dp, height = 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (doc.coverPath.isNotBlank() && File(doc.coverPath).exists()) {
                    AsyncImage(
                        model = File(doc.coverPath),
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${doc.pageCount} page${if (doc.pageCount == 1) "" else "s"} • $dateStr",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SyncBadge(doc.syncStatus)
                    if (doc.tagsCsv.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = doc.tagsCsv.split(",").first().trim(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                DocumentActionMenu(
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onRename = onRename,
                    onMove = onMove,
                    onEditTags = onEditTags,
                    onSharePdf = onSharePdf,
                    onBackupDrive = onBackupDrive,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun DocumentActionMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onEditTags: () -> Unit,
    onSharePdf: () -> Unit,
    onBackupDrive: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Rename") },
            leadingIcon = { Icon(Icons.Default.Edit, null) },
            onClick = { onDismiss(); onRename() }
        )
        DropdownMenuItem(
            text = { Text("Move to Folder") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
            onClick = { onDismiss(); onMove() }
        )
        DropdownMenuItem(
            text = { Text("Tags") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, null) },
            onClick = { onDismiss(); onEditTags() }
        )
        DropdownMenuItem(
            text = { Text("Share PDF") },
            leadingIcon = { Icon(Icons.Default.Share, null) },
            onClick = { onDismiss(); onSharePdf() }
        )
        DropdownMenuItem(
            text = { Text("Backup to Drive") },
            leadingIcon = { Icon(Icons.Default.CloudUpload, null) },
            onClick = { onDismiss(); onBackupDrive() }
        )
        DropdownMenuItem(
            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun EmptyDashboardPlaceholder(
    hasQuery: Boolean,
    onScanClick: () -> Unit,
    onImportClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 64.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (hasQuery) "No matching documents" else "Ready to scan",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (hasQuery) {
                    "Try a different search keyword or switch folders."
                } else {
                    "Scan receipts, notes, NID cards, or import photos to create crisp multi-page PDFs."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasQuery) {
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onScanClick) {
                        Icon(Icons.Default.CameraAlt, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start Scan")
                    }
                    TextButton(onClick = onImportClick) {
                        Text("Import Photos")
                    }
                }
            }
        }
    }
}

private fun computeTrashDaysLeft(deletedAt: Long?): Long {
    val stamp = deletedAt ?: System.currentTimeMillis()
    val elapsed = (System.currentTimeMillis() - stamp).coerceAtLeast(0L)
    val remainingMs = (TRASH_RETENTION_MS - elapsed).coerceAtLeast(0L)
    return (remainingMs / (24L * 60L * 60L * 1000L) + 1L).coerceIn(1L, 30L)
}

@Composable
private fun TrashGridCard(
    doc: DocumentEntity,
    onClick: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val daysLeft = computeTrashDaysLeft(doc.deletedAt)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("trash_card_${doc.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.95f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (doc.coverPath.isNotBlank() && File(doc.coverPath).exists()) {
                    AsyncImage(
                        model = File(doc.coverPath),
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp).align(Alignment.Center),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = if (daysLeft <= 5L) MaterialTheme.colorScheme.error else MidnightIndigo.copy(alpha = 0.82f)
                ) {
                    Text(
                        text = "${daysLeft}d left",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onRestore) {
                        Icon(
                            Icons.Default.RestoreFromTrash,
                            contentDescription = "Restore document",
                            tint = SyncedEmerald
                        )
                    }
                    IconButton(onClick = onDeleteForever) {
                        Icon(
                            Icons.Default.DeleteForever,
                            contentDescription = "Delete permanently",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashListRow(
    doc: DocumentEntity,
    onClick: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val daysLeft = computeTrashDaysLeft(doc.deletedAt)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 66.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (doc.coverPath.isNotBlank() && File(doc.coverPath).exists()) {
                    AsyncImage(
                        model = File(doc.coverPath),
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.Description, null, modifier = Modifier.align(Alignment.Center))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${doc.pageCount} pg${if (doc.pageCount == 1) "" else "s"} • $daysLeft day${if (daysLeft == 1L) "" else "s"} left",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (daysLeft <= 5L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRestore) {
                Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore document", tint = SyncedEmerald)
            }
            IconButton(onClick = onDeleteForever) {
                Icon(Icons.Default.DeleteForever, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun EmptyTrashPlaceholder(hasQuery: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 64.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 340.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (hasQuery) "No trashed matches" else "Recycle Bin is empty",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Deleted documents are safely kept here for 30 days so you can restore them anytime.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CreateFolderDialog(
    hasFolderPin: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, colorHex: Long, isLocked: Boolean, newPin: String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedColor by remember { mutableLongStateOf(0xFF2563EB) }
    var isLocked by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    val colors = listOf(0xFF2563EB, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFF8B5CF6, 0xFFEF4444)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    colors.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(
                                    if (selectedColor == hex) {
                                        Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    } else Modifier
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lock with PIN", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Require PIN to view documents inside",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isLocked, onCheckedChange = { isLocked = it })
                }
                if (isLocked && !hasFolderPin) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all { ch -> ch.isDigit() }) newPin = it },
                        label = { Text("Set 4–6 digit PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, selectedColor, isLocked, if (isLocked && !hasFolderPin) newPin else null) },
                enabled = name.isNotBlank() && (!isLocked || hasFolderPin || newPin.length >= 4)
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PinPromptDialog(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onVerify: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 6 && it.all { ch -> ch.isDigit() }) {
                            pin = it
                            error = null
                        }
                    },
                    label = { Text("PIN") },
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!onVerify(pin)) {
                        error = "Incorrect PIN. Try again."
                    }
                },
                enabled = pin.length >= 4
            ) { Text("Unlock") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RenameDocumentDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Document") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Document name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(text) },
                enabled = text.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun MoveToFolderDialog(
    folders: List<FolderEntity>,
    currentFolderId: Long?,
    onDismiss: () -> Unit,
    onSelectFolder: (Long?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { onSelectFolder(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (currentFolderId == null) "✓ Unfiled (All Docs)" else "Unfiled (All Docs)",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                folders.forEach { folder ->
                    TextButton(
                        onClick = { onSelectFolder(folder.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (currentFolderId == folder.id) "✓ ${folder.name}" else folder.name,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun TagsEditDialog(
    currentTags: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentTags) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Tags") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Comma-separated tags (e.g. Receipt, Tax, NID)") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onSave(text) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
