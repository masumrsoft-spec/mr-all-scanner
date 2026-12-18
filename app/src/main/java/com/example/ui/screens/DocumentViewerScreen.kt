package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.DocumentEntity
import com.example.data.local.PageEntity
import com.example.data.local.PdfPageSize
import com.example.data.local.SyncStatus
import com.example.imaging.ImageProcessor
import com.example.imaging.PageAnnotations
import com.example.ui.AiFixUiState
import com.example.ui.OcrUiState
import com.example.ui.theme.SyncedEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerScreen(
    document: DocumentEntity?,
    pages: List<PageEntity>,
    defaultPageSize: PdfPageSize,
    ocrState: OcrUiState,
    aiFixState: AiFixUiState,
    isDriveSyncing: Boolean,
    onRenameDocument: (String) -> Unit,
    onAddPageCamera: () -> Unit,
    onAddPageGallery: () -> Unit,
    onReCropPage: (PageEntity) -> Unit,
    onAnnotatePage: (PageEntity) -> Unit,
    onExtractOcr: (PageEntity) -> Unit,
    onSaveOcrText: (Long, String) -> Unit,
    onClearOcrState: () -> Unit,
    onRunAiFix: (PageEntity, String) -> Unit,
    onApproveAiFix: (String?) -> Unit,
    onClearAiFix: () -> Unit,
    onMovePage: (fromIdx: Int, toIdx: Int) -> Unit,
    onDeletePage: (PageEntity) -> Unit,
    onExportSharePdf: (PdfPageSize) -> Unit,
    onExportShareJpgs: () -> Unit,
    onPrintPdf: (PdfPageSize) -> Unit,
    onBackupToDrive: () -> Unit,
    onToast: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })

    var showRenameDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showReorderSheet by remember { mutableStateOf(false) }
    var showAddPageSheet by remember { mutableStateOf(false) }
    var showAiFixSheet by remember { mutableStateOf(false) }
    var selectedPdfSize by remember(defaultPageSize) { mutableStateOf(defaultPageSize) }

    val currentPage = pages.getOrNull(pagerState.currentPage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column(
                        modifier = Modifier.clickable { showRenameDialog = true }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = document?.title ?: "Document",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Rename",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pages.isNotEmpty()) {
                            Text(
                                text = "Page ${pagerState.currentPage + 1} of ${pages.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onBackupToDrive,
                        modifier = Modifier.testTag("viewer_backup_drive_button")
                    ) {
                        if (isDriveSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            val synced = document?.syncStatus == SyncStatus.SYNCED.name
                            Icon(
                                imageVector = if (synced) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                                contentDescription = "Backup to Google Drive",
                                tint = if (synced) SyncedEmerald else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    IconButton(
                        onClick = { onPrintPdf(selectedPdfSize) },
                        enabled = pages.isNotEmpty(),
                        modifier = Modifier.testTag("viewer_print_button")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = "Print PDF")
                    }
                    IconButton(
                        onClick = { showExportSheet = true },
                        enabled = pages.isNotEmpty(),
                        modifier = Modifier.testTag("viewer_share_export_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Export & Share")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    // Thumbnail strip
                    if (pages.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pages.forEachIndexed { idx, pg ->
                                val selected = idx == pagerState.currentPage
                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(idx) }
                                        }
                                ) {
                                    AsyncImage(
                                        model = File(pg.processedPath),
                                        contentDescription = "Page ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    // Page & Document Tool Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        EditorToolAction(
                            icon = Icons.Default.AddAPhoto,
                            label = "Add Page",
                            onClick = { showAddPageSheet = true },
                            testTag = "tool_add_page"
                        )
                        EditorToolAction(
                            icon = Icons.Default.CropRotate,
                            label = "Crop/Filter",
                            enabled = currentPage != null,
                            onClick = { currentPage?.let(onReCropPage) },
                            testTag = "tool_recrop"
                        )
                        EditorToolAction(
                            icon = Icons.Default.AutoFixHigh,
                            label = "AI Fix",
                            enabled = currentPage != null,
                            onClick = {
                                if (currentPage != null) {
                                    onClearAiFix()
                                    showAiFixSheet = true
                                }
                            },
                            testTag = "tool_ai_fix"
                        )
                        EditorToolAction(
                            icon = Icons.Default.Draw,
                            label = "Annotate",
                            enabled = currentPage != null,
                            onClick = { currentPage?.let(onAnnotatePage) },
                            testTag = "tool_annotate"
                        )
                        EditorToolAction(
                            icon = Icons.Default.TextFields,
                            label = "OCR Text",
                            enabled = currentPage != null,
                            onClick = { currentPage?.let(onExtractOcr) },
                            testTag = "tool_ocr"
                        )
                        EditorToolAction(
                            icon = Icons.Default.Reorder,
                            label = "Pages",
                            enabled = pages.isNotEmpty(),
                            onClick = { showReorderSheet = true },
                            testTag = "tool_reorder"
                        )
                        EditorToolAction(
                            icon = Icons.Default.PictureAsPdf,
                            label = "Export",
                            enabled = pages.isNotEmpty(),
                            onClick = { showExportSheet = true },
                            testTag = "tool_export"
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            if (pages.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No pages in this document", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { showAddPageSheet = true }) {
                        Text("Add Page")
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    pageSpacing = 14.dp
                ) { pageIdx ->
                    val page = pages[pageIdx]
                    RenderedPageCard(page = page)
                }
            }
        }
    }

    if (showRenameDialog && document != null) {
        RenameDocumentDialog(
            currentTitle = document.title,
            onDismiss = { showRenameDialog = false },
            onSave = { newName ->
                onRenameDocument(newName)
                showRenameDialog = false
            }
        )
    }

    if (showAddPageSheet) {
        ModalBottomSheet(onDismissRequest = { showAddPageSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Add More Pages", style = MaterialTheme.typography.titleLarge)
                Button(
                    onClick = { showAddPageSheet = false; onAddPageCamera() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AddAPhoto, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Scan with Camera")
                }
                OutlinedButton(
                    onClick = { showAddPageSheet = false; onAddPageGallery() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import from Gallery")
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showExportSheet) {
        ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Export & Share", style = MaterialTheme.typography.titleLarge)
                Text("PDF Page Size", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfPageSize.entries.forEach { size ->
                        FilterChip(
                            selected = selectedPdfSize == size,
                            onClick = { selectedPdfSize = size },
                            label = { Text(size.label) }
                        )
                    }
                }
                Button(
                    onClick = {
                        showExportSheet = false
                        onExportSharePdf(selectedPdfSize)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("export_share_pdf_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export & Share PDF (${selectedPdfSize.label})")
                }
                OutlinedButton(
                    onClick = {
                        showExportSheet = false
                        onExportShareJpgs()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("export_share_jpg_button")
                ) {
                    Icon(Icons.Default.Image, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export & Share JPGs")
                }
                OutlinedButton(
                    onClick = {
                        showExportSheet = false
                        onPrintPdf(selectedPdfSize)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Print, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Print Document")
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showReorderSheet) {
        ModalBottomSheet(onDismissRequest = { showReorderSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("Manage & Reorder Pages", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(340.dp)
                ) {
                    itemsIndexed(pages, key = { _, p -> p.id }) { index, pg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = File(pg.processedPath),
                                    contentDescription = "Page ${index + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.width(12.dp))
                                Text("Page ${index + 1}", modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = { onMovePage(index, index - 1) },
                                    enabled = index > 0
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = { onMovePage(index, index + 1) },
                                    enabled = index < pages.lastIndex
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(
                                    onClick = { onDeletePage(pg) },
                                    enabled = pages.size > 1
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete page",
                                        tint = if (pages.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // OCR Result & Editor Modal (Bengali & English)
    if (ocrState !is OcrUiState.Idle) {
        OcrResultDialog(
            ocrState = ocrState,
            onDismiss = onClearOcrState,
            onSave = { pageId, edited -> onSaveOcrText(pageId, edited) },
            onCopy = { text ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("OCR Text", text))
                onToast("Extracted text copied")
            },
            onShare = { text ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(intent, "Share recognized text"))
            }
        )
    }

    if (showAiFixSheet && currentPage != null) {
        AiMagicFixSheet(
            pageIndexLabel = "Page ${pagerState.currentPage + 1}",
            aiFixState = aiFixState,
            onRunFix = { instruction -> onRunAiFix(currentPage, instruction) },
            onApproveSave = { editedText ->
                onApproveAiFix(editedText)
                showAiFixSheet = false
            },
            onCopyText = { text ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Fixed Document Text", text))
                onToast("Fixed text copied")
            },
            onDismiss = {
                showAiFixSheet = false
                onClearAiFix()
            }
        )
    }
}

@Composable
private fun RenderedPageCard(page: PageEntity) {
    var rendered by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(page.processedPath, page.annotationsJson, page.updatedAt) {
        rendered = withContext(Dispatchers.IO) {
            val base = ImageProcessor.decodeSampledBitmap(page.processedPath, 1200) ?: return@withContext null
            val ann = PageAnnotations.fromJson(page.annotationsJson)
            if (ann.isEmpty()) base
            else ImageProcessor.renderAnnotationsOntoBitmap(base, ann).also {
                if (it !== base) base.recycle()
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp,
        color = Color.White
    ) {
        val bmp = rendered
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Scanned page ${page.pageOrder + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp)
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun EditorToolAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
    }
}

@Composable
private fun OcrResultDialog(
    ocrState: OcrUiState,
    onDismiss: () -> Unit,
    onSave: (pageId: Long, text: String) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit
) {
    var editableText by remember(ocrState) {
        mutableStateOf(if (ocrState is OcrUiState.Success) ocrState.text else "")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Extract Text (Bengali & English)") },
        text = {
            when (ocrState) {
                is OcrUiState.Loading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Recognizing text...")
                    }
                }
                is OcrUiState.Error -> {
                    Text(ocrState.message, color = MaterialTheme.colorScheme.error)
                }
                is OcrUiState.Success -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = editableText,
                            onValueChange = { editableText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .testTag("ocr_editable_text_field"),
                            label = { Text("Recognized Text (Editable)") }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onCopy(editableText) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                            OutlinedButton(
                                onClick = { onShare(editableText) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share")
                            }
                        }
                    }
                }
                OcrUiState.Idle -> {}
            }
        },
        confirmButton = {
            if (ocrState is OcrUiState.Success) {
                Button(onClick = {
                    onSave(ocrState.pageId, editableText)
                    onDismiss()
                }) { Text("Save Text") }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            if (ocrState is OcrUiState.Success) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
