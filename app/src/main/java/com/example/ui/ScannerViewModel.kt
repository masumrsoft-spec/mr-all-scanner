package com.example.ui

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.DocumentEntity
import com.example.data.local.DraftPageInput
import com.example.data.local.FolderEntity
import com.example.data.local.PageEntity
import com.example.data.local.PdfPageSize
import com.example.data.local.QrHistoryEntity
import com.example.data.local.ScanFilterType
import com.example.data.local.ScannerRepository
import com.example.data.local.SignatureEntity
import com.example.data.local.SyncStatus
import com.example.data.local.UserSettings
import com.example.drive.DriveAuthResult
import com.example.drive.DriveBackupFile
import com.example.drive.GoogleDriveManager
import com.example.imaging.ImageProcessor
import com.example.imaging.NormPoint
import com.example.imaging.PageAnnotations
import com.example.imaging.PdfExporter
import com.example.imaging.decodeCorners
import com.example.imaging.defaultCorners
import com.example.ai.AiMagicFixService
import com.example.ocr.OcrService
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class DraftScanPage(
    val id: String = UUID.randomUUID().toString(),
    val originalPath: String,
    val processedPath: String? = null,
    val corners: List<NormPoint> = defaultCorners(),
    val filterType: ScanFilterType = ScanFilterType.MAGIC_COLOR,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val rotationDegrees: Int = 0
)

enum class CaptureSessionMode {
    DOCUMENT,
    ID_CARD_FRONT,
    ID_CARD_BACK
}

data class CropSessionState(
    val pages: List<DraftScanPage> = emptyList(),
    val activeIndex: Int = 0,
    val targetDocumentId: Long? = null,
    val existingPageToEdit: PageEntity? = null,
    val isIdCardFlow: Boolean = false,
    val idFrontProcessedPath: String? = null,
    val idFrontOriginalPath: String? = null,
    val isProcessing: Boolean = false
)

sealed interface OcrUiState {
    data object Idle : OcrUiState
    data object Loading : OcrUiState
    data class Success(val pageId: Long, val text: String) : OcrUiState
    data class Error(val message: String) : OcrUiState
}

sealed interface AiFixUiState {
    data object Idle : AiFixUiState
    data class Loading(val instruction: String) : AiFixUiState
    data class Ready(
        val pageId: Long,
        val instruction: String,
        val explanation: String,
        val originalImagePath: String,
        val previewImagePath: String?,
        val recommendedFilter: ScanFilterType?,
        val beforeText: String,
        val afterText: String?,
        val isSaving: Boolean = false
    ) : AiFixUiState
    data class Error(val message: String) : AiFixUiState
}

enum class PendingDriveAction {
    BACKUP_ALL,
    BACKUP_SINGLE,
    LIST_BACKUPS,
    RESTORE_FILE
}

data class DriveUiState(
    val isSigningIn: Boolean = false,
    val isSyncing: Boolean = false,
    val isRestoring: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val remoteBackups: List<DriveBackupFile> = emptyList(),
    val pendingConsent: PendingIntent? = null,
    val pendingAction: PendingDriveAction? = null,
    val pendingDocId: Long? = null,
    val pendingRestoreFile: DriveBackupFile? = null
)

class ScannerViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    val repository = ScannerRepository(application, db.scannerDao())
    val preferences = AppPreferences(application)
    private val ocrService = OcrService()
    private val aiMagicFixService = AiMagicFixService()
    private val driveManager = GoogleDriveManager(application)

    val settings: StateFlow<UserSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val folders: StateFlow<List<FolderEntity>> = repository.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allDocuments: StateFlow<List<DocumentEntity>> = repository.observeAllDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allTrashedDocuments: StateFlow<List<DocumentEntity>> = repository.observeTrashedDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val signatures: StateFlow<List<SignatureEntity>> = repository.observeSignatures()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val qrHistory: StateFlow<List<QrHistoryEntity>> = repository.observeQrHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFolderId = MutableStateFlow<Long?>(null)
    val selectedFolderId: StateFlow<Long?> = _selectedFolderId.asStateFlow()

    private val _isTrashSelected = MutableStateFlow(false)
    val isTrashSelected: StateFlow<Boolean> = _isTrashSelected.asStateFlow()

    private val _unlockedFolderIds = MutableStateFlow<Set<Long>>(emptySet())
    val unlockedFolderIds: StateFlow<Set<Long>> = _unlockedFolderIds.asStateFlow()

    init {
        viewModelScope.launch {
            repository.purgeExpiredTrash()
            val clientChanged = preferences.syncOAuthClientId(driveManager.resolveClientId())
            if (clientChanged) {
                driveManager.signOut()
            }
        }
    }

    val filteredDocuments: StateFlow<List<DocumentEntity>> = combine(
        allDocuments,
        folders,
        _searchQuery,
        _selectedFolderId,
        _unlockedFolderIds
    ) { docs, folderList, query, folderId, unlockedIds ->
        val lockedFolderIds = folderList.filter { it.isLocked && it.id !in unlockedIds }.map { it.id }.toSet()
        docs.filter { doc ->
            val inLockedFolder = doc.folderId != null && doc.folderId in lockedFolderIds
            if (inLockedFolder && folderId != doc.folderId) {
                false
            } else {
                val matchesFolder = folderId == null || doc.folderId == folderId
                val q = query.trim().lowercase()
                val matchesQuery = q.isEmpty() ||
                    doc.title.lowercase().contains(q) ||
                    doc.tagsCsv.lowercase().contains(q)
                matchesFolder && matchesQuery
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedDocuments: StateFlow<List<DocumentEntity>> = combine(
        allTrashedDocuments,
        folders,
        _searchQuery,
        _unlockedFolderIds
    ) { docs, folderList, query, unlockedIds ->
        val lockedFolderIds = folderList.filter { it.isLocked && it.id !in unlockedIds }.map { it.id }.toSet()
        val q = query.trim().lowercase()
        docs.filter { doc ->
            val inLockedFolder = doc.folderId != null && doc.folderId in lockedFolderIds
            if (inLockedFolder) {
                false
            } else {
                q.isEmpty() ||
                    doc.title.lowercase().contains(q) ||
                    doc.tagsCsv.lowercase().contains(q)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cropSession = MutableStateFlow(CropSessionState())
    val cropSession: StateFlow<CropSessionState> = _cropSession.asStateFlow()

    private val _ocrState = MutableStateFlow<OcrUiState>(OcrUiState.Idle)
    val ocrState: StateFlow<OcrUiState> = _ocrState.asStateFlow()

    private val _aiFixState = MutableStateFlow<AiFixUiState>(AiFixUiState.Idle)
    val aiFixState: StateFlow<AiFixUiState> = _aiFixState.asStateFlow()

    private val _driveState = MutableStateFlow(DriveUiState())
    val driveState: StateFlow<DriveUiState> = _driveState.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun selectFolder(folderId: Long?) {
        _isTrashSelected.value = false
        _selectedFolderId.value = folderId
    }

    fun selectTrash(selected: Boolean) {
        _isTrashSelected.value = selected
        if (selected) {
            _selectedFolderId.value = null
            viewModelScope.launch { repository.purgeExpiredTrash() }
        }
    }

    fun unlockFolder(folderId: Long) {
        _unlockedFolderIds.value = _unlockedFolderIds.value + folderId
    }

    fun lockFolderSession(folderId: Long) {
        _unlockedFolderIds.value = _unlockedFolderIds.value - folderId
        if (_selectedFolderId.value == folderId) {
            _selectedFolderId.value = null
        }
    }

    fun observeDocument(docId: Long): Flow<DocumentEntity?> = repository.observeDocument(docId)
    fun observePages(docId: Long): Flow<List<PageEntity>> = repository.observePages(docId)

    // Settings mutations
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferences.setThemeMode(mode) }
    fun toggleGridView() = viewModelScope.launch { preferences.setGridView(!settings.value.isGridView) }
    fun setDefaultPageSize(size: PdfPageSize) = viewModelScope.launch { preferences.setDefaultPageSize(size) }
    fun setAutoBackupDrive(enabled: Boolean) = viewModelScope.launch { preferences.setAutoBackupDrive(enabled) }
    fun setFolderPin(pin: String?) = viewModelScope.launch {
        preferences.setFolderPin(pin)
        if (pin.isNullOrBlank()) {
            folders.value.filter { it.isLocked }.forEach { repository.toggleFolderLock(it, false) }
        }
    }

    fun verifyPin(pin: String): Boolean = preferences.verifyPin(pin, settings.value.folderPinHash)

    // Folder actions
    fun createFolder(name: String, colorHex: Long, isLocked: Boolean) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        val id = repository.createFolder(name, colorHex, isLocked)
        if (isLocked) unlockFolder(id)
        showToast("Folder \"$name\" created")
    }

    fun toggleFolderLock(folder: FolderEntity, locked: Boolean) = viewModelScope.launch {
        repository.toggleFolderLock(folder, locked)
        if (!locked) unlockFolder(folder.id) else lockFolderSession(folder.id)
    }

    fun deleteFolder(folder: FolderEntity) = viewModelScope.launch {
        repository.deleteFolder(folder)
        if (_selectedFolderId.value == folder.id) _selectedFolderId.value = null
    }

    // Document & Page actions
    fun renameDocument(docId: Long, newTitle: String) = viewModelScope.launch {
        repository.renameDocument(docId, newTitle)
        showToast("Renamed to \"$newTitle\"")
    }

    fun moveDocumentToFolder(docId: Long, folderId: Long?) = viewModelScope.launch {
        repository.moveDocumentToFolder(docId, folderId)
    }

    fun updateDocumentTags(docId: Long, tagsCsv: String) = viewModelScope.launch {
        repository.updateDocumentTags(docId, tagsCsv)
    }

    fun deleteDocument(docId: Long) = viewModelScope.launch {
        repository.moveDocumentToTrash(docId)
        showToast("Moved to Recycle Bin (kept 30 days)")
    }

    fun restoreDocument(docId: Long) = viewModelScope.launch {
        repository.restoreDocumentFromTrash(docId)
        showToast("Document restored")
    }

    fun deleteDocumentForever(docId: Long) = viewModelScope.launch {
        repository.deleteDocument(docId)
        showToast("Deleted permanently")
    }

    fun emptyTrash() = viewModelScope.launch {
        val count = repository.emptyTrash()
        if (count > 0) showToast("Recycle Bin emptied ($count deleted)")
    }

    fun deletePage(page: PageEntity) = viewModelScope.launch {
        repository.deletePage(page)
        showToast("Page removed")
    }

    fun movePage(docId: Long, pages: List<PageEntity>, fromIdx: Int, toIdx: Int) = viewModelScope.launch {
        if (fromIdx !in pages.indices || toIdx !in pages.indices || fromIdx == toIdx) return@launch
        val mutable = pages.toMutableList()
        val item = mutable.removeAt(fromIdx)
        mutable.add(toIdx, item)
        repository.reorderPages(docId, mutable)
    }

    fun saveAnnotations(pageId: Long, docId: Long, annotations: PageAnnotations) = viewModelScope.launch {
        repository.savePageAnnotations(pageId, docId, annotations)
        showToast("Annotations saved")
    }

    fun saveSignature(name: String, bitmap: Bitmap) = viewModelScope.launch {
        repository.saveSignatureBitmap(name, bitmap)
        showToast("Signature saved")
    }

    fun deleteSignature(signature: SignatureEntity) = viewModelScope.launch {
        repository.deleteSignature(signature)
    }

    // Gallery / Camera Draft Sessions
    fun startCameraCaptureSession(
        capturedFiles: List<File>,
        targetDocumentId: Long? = null,
        isIdCardFlow: Boolean = false,
        preserveIdFront: Boolean = false
    ) {
        val current = _cropSession.value
        val frontOrig = if (preserveIdFront) current.idFrontOriginalPath else null
        val frontProc = if (preserveIdFront) current.idFrontProcessedPath else null

        _cropSession.value = CropSessionState(
            pages = emptyList(),
            activeIndex = 0,
            targetDocumentId = targetDocumentId,
            isIdCardFlow = isIdCardFlow,
            idFrontOriginalPath = frontOrig,
            idFrontProcessedPath = frontProc,
            isProcessing = true
        )

        viewModelScope.launch {
            val drafts = capturedFiles.map { file ->
                repository.optimizeCapturedFile(file)
                val detected = ImageProcessor.detectDocumentCorners(file.absolutePath)
                DraftScanPage(
                    originalPath = file.absolutePath,
                    corners = detected
                )
            }
            _cropSession.value = CropSessionState(
                pages = drafts,
                activeIndex = 0,
                targetDocumentId = targetDocumentId,
                isIdCardFlow = isIdCardFlow,
                idFrontOriginalPath = frontOrig,
                idFrontProcessedPath = frontProc,
                isProcessing = false
            )
        }
    }

    fun importGalleryUris(
        uris: List<Uri>,
        targetDocumentId: Long? = null,
        onReady: () -> Unit
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _cropSession.value = _cropSession.value.copy(isProcessing = true)
            val files = uris.mapNotNull { repository.importUriToWorkingFile(it) }
            if (files.isEmpty()) {
                _cropSession.value = CropSessionState()
                showToast("Could not import selected image(s)")
                return@launch
            }
            val drafts = files.map { file ->
                val detected = ImageProcessor.detectDocumentCorners(file.absolutePath)
                DraftScanPage(
                    originalPath = file.absolutePath,
                    corners = detected
                )
            }
            _cropSession.value = CropSessionState(
                pages = drafts,
                activeIndex = 0,
                targetDocumentId = targetDocumentId,
                isProcessing = false
            )
            onReady()
        }
    }

    fun reDetectActiveDraftCorners() {
        val state = _cropSession.value
        val idx = state.activeIndex
        val draft = state.pages.getOrNull(idx) ?: return
        val draftId = draft.id
        viewModelScope.launch {
            val detected = ImageProcessor.detectDocumentCorners(draft.originalPath)
            val latest = _cropSession.value
            val latestIdx = latest.pages.indexOfFirst { it.id == draftId }
            if (latestIdx in latest.pages.indices) {
                val updated = latest.pages.toMutableList()
                updated[latestIdx] = updated[latestIdx].copy(corners = detected)
                _cropSession.value = latest.copy(pages = updated)
            }
        }
    }

    fun startReEditPage(page: PageEntity) {
        val filter = runCatching { ScanFilterType.valueOf(page.filterType) }
            .getOrDefault(ScanFilterType.MAGIC_COLOR)
        _cropSession.value = CropSessionState(
            pages = listOf(
                DraftScanPage(
                    originalPath = page.originalPath,
                    processedPath = page.processedPath,
                    corners = decodeCorners(page.cropCornersJson),
                    filterType = filter,
                    brightness = page.brightness,
                    contrast = page.contrast,
                    rotationDegrees = page.rotationDegrees
                )
            ),
            activeIndex = 0,
            targetDocumentId = page.documentId,
            existingPageToEdit = page
        )
    }

    fun startIdCardBackCapture(frontOriginalPath: String, frontProcessedPath: String) {
        _cropSession.value = _cropSession.value.copy(
            pages = emptyList(),
            isIdCardFlow = true,
            idFrontOriginalPath = frontOriginalPath,
            idFrontProcessedPath = frontProcessedPath
        )
    }

    fun updateActiveDraftCorners(corners: List<NormPoint>) {
        val state = _cropSession.value
        val idx = state.activeIndex
        if (idx !in state.pages.indices) return
        val updated = state.pages.toMutableList()
        updated[idx] = updated[idx].copy(corners = corners)
        _cropSession.value = state.copy(pages = updated)
    }

    fun updateActiveDraftFilter(
        filterType: ScanFilterType? = null,
        brightness: Float? = null,
        contrast: Float? = null,
        rotateDelta: Int = 0
    ) {
        val state = _cropSession.value
        val idx = state.activeIndex
        if (idx !in state.pages.indices) return
        val cur = state.pages[idx]
        val updated = state.pages.toMutableList()
        updated[idx] = cur.copy(
            filterType = filterType ?: cur.filterType,
            brightness = brightness ?: cur.brightness,
            contrast = contrast ?: cur.contrast,
            rotationDegrees = (cur.rotationDegrees + rotateDelta + 360) % 360
        )
        _cropSession.value = state.copy(pages = updated)
    }

    fun setActiveDraftIndex(index: Int) {
        val state = _cropSession.value
        if (index in state.pages.indices) {
            _cropSession.value = state.copy(activeIndex = index)
        }
    }

    fun commitCropAndSave(
        hostContext: Context,
        onDocumentSaved: (docId: Long) -> Unit,
        onNeedIdBackCapture: () -> Unit
    ) {
        val state = _cropSession.value
        if (state.pages.isEmpty()) return
        viewModelScope.launch {
            _cropSession.value = state.copy(isProcessing = true)
            try {
                // Case 1: Re-editing an existing saved page
                val existing = state.existingPageToEdit
                if (existing != null) {
                    val draft = state.pages.first()
                    repository.updatePageTransform(
                        page = existing,
                        corners = draft.corners,
                        filterType = draft.filterType,
                        brightness = draft.brightness,
                        contrast = draft.contrast,
                        rotationDegrees = draft.rotationDegrees
                    )
                    _cropSession.value = CropSessionState()
                    onDocumentSaved(existing.documentId)
                    return@launch
                }

                // Process all draft pages
                val processedInputs = mutableListOf<DraftPageInput>()
                for (draft in state.pages) {
                    val outFile = repository.createWorkingImageFile("proc")
                    val ok = ImageProcessor.processPage(
                        originalPath = draft.originalPath,
                        destProcessedPath = outFile.absolutePath,
                        corners = draft.corners,
                        filterType = draft.filterType,
                        brightness = draft.brightness,
                        contrast = draft.contrast,
                        rotationDegrees = draft.rotationDegrees
                    )
                    if (ok) {
                        processedInputs.add(
                            DraftPageInput(
                                originalPath = draft.originalPath,
                                processedPath = outFile.absolutePath,
                                corners = draft.corners,
                                filterType = draft.filterType,
                                brightness = draft.brightness,
                                contrast = draft.contrast,
                                rotationDegrees = draft.rotationDegrees
                            )
                        )
                    }
                }

                if (processedInputs.isEmpty()) {
                    _cropSession.value = state.copy(isProcessing = false)
                    showToast("Failed to process image")
                    return@launch
                }

                // Case 2: ID Card flow
                if (state.isIdCardFlow) {
                    val first = processedInputs.first()
                    if (state.idFrontProcessedPath == null) {
                        _cropSession.value = state.copy(
                            pages = emptyList(),
                            idFrontOriginalPath = first.originalPath,
                            idFrontProcessedPath = first.processedPath,
                            isProcessing = false
                        )
                        onNeedIdBackCapture()
                        return@launch
                    } else {
                        val docId = repository.createIdCardDocument(
                            frontOriginalPath = state.idFrontOriginalPath ?: first.originalPath,
                            frontProcessedPath = state.idFrontProcessedPath,
                            backOriginalPath = first.originalPath,
                            backProcessedPath = first.processedPath,
                            folderId = _selectedFolderId.value
                        )
                        _cropSession.value = CropSessionState()
                        if (settings.value.autoBackupDrive && settings.value.connectedGoogleEmail != null) {
                            backupSingleDocumentSilent(hostContext, docId)
                        }
                        onDocumentSaved(docId)
                        return@launch
                    }
                }

                // Case 3: Appending pages to existing document
                val targetDocId = state.targetDocumentId
                if (targetDocId != null) {
                    repository.appendPagesToDocument(targetDocId, processedInputs)
                    _cropSession.value = CropSessionState()
                    if (settings.value.autoBackupDrive && settings.value.connectedGoogleEmail != null) {
                        backupSingleDocumentSilent(hostContext, targetDocId)
                    }
                    onDocumentSaved(targetDocId)
                    return@launch
                }

                // Case 4: Creating a brand-new document
                val docId = repository.createDocumentFromProcessedPages(
                    folderId = _selectedFolderId.value,
                    pagesInput = processedInputs
                )
                _cropSession.value = CropSessionState()
                if (settings.value.autoBackupDrive && settings.value.connectedGoogleEmail != null) {
                    backupSingleDocumentSilent(hostContext, docId)
                }
                onDocumentSaved(docId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cropSession.value = _cropSession.value.copy(isProcessing = false)
                showToast(e.localizedMessage ?: "Failed to save scan")
            }
        }
    }

    // OCR Extraction (Bengali & English)
    fun runOcrForPage(page: PageEntity) {
        viewModelScope.launch {
            _ocrState.value = OcrUiState.Loading
            val result = ocrService.extractTextFromImagePath(page.processedPath)
            result.onSuccess { text ->
                repository.savePageOcrText(page.id, text)
                _ocrState.value = OcrUiState.Success(page.id, text)
            }.onFailure { err ->
                _ocrState.value = OcrUiState.Error(err.message ?: "OCR failed")
            }
        }
    }

    fun updateOcrText(pageId: Long, newText: String) {
        viewModelScope.launch {
            repository.savePageOcrText(pageId, newText)
            _ocrState.value = OcrUiState.Success(pageId, newText)
            showToast("OCR text saved")
        }
    }

    fun clearOcrState() {
        _ocrState.value = OcrUiState.Idle
    }

    // AI Magic Fix Assistant (Bengali & English)
    fun runAiMagicFix(page: PageEntity, instruction: String) {
        val cleanInstruction = instruction.trim()
        if (cleanInstruction.isEmpty()) {
            _aiFixState.value = AiFixUiState.Error("Please enter a fix instruction or choose a preset.")
            return
        }

        // Delete previous unsaved preview if user runs another fix
        (_aiFixState.value as? AiFixUiState.Ready)?.previewImagePath?.let { oldPath ->
            File(oldPath).delete()
        }

        viewModelScope.launch {
            _aiFixState.value = AiFixUiState.Loading(cleanInstruction)
            val analysisResult = aiMagicFixService.analyzeDocumentFix(
                imagePath = page.processedPath,
                existingOcrText = page.ocrText,
                userInstruction = cleanInstruction
            )
            analysisResult.onSuccess { plan ->
                var previewPath: String? = null
                if (plan.applyImageEnhancement) {
                    val tempFile = repository.createTempAiPreviewFile()
                    val ok = ImageProcessor.applyMagicFixToFile(
                        sourcePath = page.processedPath,
                        destPath = tempFile.absolutePath,
                        quarterTurnDegrees = plan.quarterTurnDegrees,
                        fineDeskewDegrees = plan.fineDeskewDegrees,
                        filterType = plan.filterMode,
                        removeShadows = plan.removeShadows,
                        brightnessDelta = plan.brightnessDelta,
                        contrastMultiplier = plan.contrastMultiplier,
                        sharpenInk = plan.sharpenInk
                    )
                    if (ok) {
                        previewPath = tempFile.absolutePath
                    } else {
                        tempFile.delete()
                    }
                }

                _aiFixState.value = AiFixUiState.Ready(
                    pageId = page.id,
                    instruction = cleanInstruction,
                    explanation = plan.explanation,
                    originalImagePath = page.processedPath,
                    previewImagePath = previewPath,
                    recommendedFilter = plan.filterMode,
                    beforeText = page.ocrText,
                    afterText = if (plan.applyTextFix) plan.fixedText else null
                )
            }.onFailure { err ->
                _aiFixState.value = AiFixUiState.Error(err.message ?: "AI Magic Fix failed")
            }
        }
    }

    fun approveAiMagicFix(editedText: String? = null) {
        val ready = _aiFixState.value as? AiFixUiState.Ready ?: return
        if (ready.isSaving) return
        viewModelScope.launch {
            _aiFixState.value = ready.copy(isSaving = true)
            val finalText = if (ready.afterText != null) editedText ?: ready.afterText else null
            val ok = repository.commitMagicFixToPage(
                pageId = ready.pageId,
                previewImagePath = ready.previewImagePath,
                newFilterType = ready.recommendedFilter,
                fixedOcrText = finalText
            )
            _aiFixState.value = AiFixUiState.Idle
            showToast(if (ok) "AI Magic Fix saved to page" else "Could not save fixed page")
        }
    }

    fun clearAiFixState() {
        (_aiFixState.value as? AiFixUiState.Ready)?.previewImagePath?.let { path ->
            File(path).delete()
        }
        _aiFixState.value = AiFixUiState.Idle
    }

    // Export, Share & Print
    fun exportAndSharePdf(context: Context, docId: Long, pageSize: PdfPageSize) {
        viewModelScope.launch {
            val file = repository.exportDocumentPdf(docId, pageSize)
            if (file != null) {
                PdfExporter.shareFile(context, file, "application/pdf", "Share PDF")
            } else {
                showToast("Could not generate PDF")
            }
        }
    }

    fun exportAndShareJpgs(context: Context, docId: Long) {
        viewModelScope.launch {
            val files = repository.exportDocumentJpgs(docId)
            if (files.isNotEmpty()) {
                PdfExporter.shareMultipleFiles(context, files, "image/jpeg", "Share JPGs")
            } else {
                showToast("Could not export JPGs")
            }
        }
    }

    fun printDocument(activity: Activity, docId: Long, pageSize: PdfPageSize) {
        viewModelScope.launch {
            val doc = repository.getDocument(docId)
            val file = repository.exportDocumentPdf(docId, pageSize)
            if (file != null) {
                PdfExporter.printPdf(activity, file, doc?.title ?: "MR All Scanner Document")
            } else {
                showToast("Could not prepare document for printing")
            }
        }
    }

    // QR History
    fun recordQrScan(rawValue: String, formatLabel: String, valueType: String) {
        viewModelScope.launch {
            repository.addQrHistory(rawValue, formatLabel, valueType)
        }
    }

    fun clearQrHistory() = viewModelScope.launch { repository.clearQrHistory() }

    // Google Sign-In & Google Drive Backup/Restore
    fun connectGoogleAccount(hostContext: Context, onConnected: (() -> Unit)? = null) {
        viewModelScope.launch {
            _driveState.value = _driveState.value.copy(isSigningIn = true, errorMessage = null)
            val res = driveManager.signInInteractive(hostContext)
            res.onSuccess { info ->
                preferences.setGoogleAccount(info.email, info.displayName)
                _driveState.value = _driveState.value.copy(
                    isSigningIn = false,
                    statusBanner = "Connected as ${info.email}"
                )
                onConnected?.invoke()
            }.onFailure { err ->
                _driveState.value = _driveState.value.copy(
                    isSigningIn = false,
                    errorMessage = if (err is androidx.credentials.exceptions.GetCredentialCancellationException) {
                        "Sign-in cancelled"
                    } else {
                        err.localizedMessage ?: "Google Sign-In failed"
                    }
                )
            }
        }
    }

    fun disconnectGoogleAccount() {
        viewModelScope.launch {
            driveManager.signOut()
            preferences.setGoogleAccount(null, null)
            _driveState.value = DriveUiState(statusBanner = "Google account disconnected")
        }
    }

    fun backupAllToDrive(hostContext: Context) {
        startDriveFlow(hostContext, PendingDriveAction.BACKUP_ALL)
    }

    fun backupSingleDocumentToDrive(hostContext: Context, docId: Long) {
        startDriveFlow(hostContext, PendingDriveAction.BACKUP_SINGLE, docId = docId)
    }

    fun fetchDriveBackups(hostContext: Context) {
        startDriveFlow(hostContext, PendingDriveAction.LIST_BACKUPS)
    }

    fun restoreBackupFromDrive(hostContext: Context, file: DriveBackupFile) {
        startDriveFlow(hostContext, PendingDriveAction.RESTORE_FILE, restoreFile = file)
    }

    fun consumeDriveMessages() {
        _driveState.value = _driveState.value.copy(statusBanner = null, errorMessage = null)
    }

    fun onDriveConsentResult(hostContext: Context, resultCode: Int, data: Intent?) {
        val action = _driveState.value.pendingAction
        val docId = _driveState.value.pendingDocId
        val restoreFile = _driveState.value.pendingRestoreFile
        _driveState.value = _driveState.value.copy(pendingConsent = null)

        if (resultCode != Activity.RESULT_OK) {
            _driveState.value = _driveState.value.copy(
                isSyncing = false,
                isRestoring = false,
                errorMessage = "Google Drive permission was not granted."
            )
            return
        }

        val tokenRes = driveManager.extractAccessTokenFromIntent(hostContext, data)
        tokenRes.onSuccess { token ->
            executeDriveActionWithToken(token, action, docId, restoreFile)
        }.onFailure { err ->
            _driveState.value = _driveState.value.copy(
                isSyncing = false,
                isRestoring = false,
                errorMessage = err.localizedMessage ?: "Failed to obtain Drive token"
            )
        }
    }

    private fun startDriveFlow(
        hostContext: Context,
        action: PendingDriveAction,
        docId: Long? = null,
        restoreFile: DriveBackupFile? = null
    ) {
        viewModelScope.launch {
            if (settings.value.connectedGoogleEmail.isNullOrBlank()) {
                _driveState.value = _driveState.value.copy(isSigningIn = true, errorMessage = null)
                val signInRes = driveManager.signInInteractive(hostContext)
                val info = signInRes.getOrElse { err ->
                    _driveState.value = _driveState.value.copy(
                        isSigningIn = false,
                        errorMessage = err.localizedMessage ?: "Please sign in with Google first."
                    )
                    return@launch
                }
                preferences.setGoogleAccount(info.email, info.displayName)
                _driveState.value = _driveState.value.copy(isSigningIn = false)
            }

            _driveState.value = _driveState.value.copy(
                isSyncing = action == PendingDriveAction.BACKUP_ALL || action == PendingDriveAction.BACKUP_SINGLE,
                isRestoring = action == PendingDriveAction.LIST_BACKUPS || action == PendingDriveAction.RESTORE_FILE,
                pendingAction = action,
                pendingDocId = docId,
                pendingRestoreFile = restoreFile,
                errorMessage = null
            )

            when (val auth = driveManager.authorizeDriveScope(hostContext)) {
                is DriveAuthResult.Authorized -> {
                    executeDriveActionWithToken(auth.accessToken, action, docId, restoreFile)
                }
                is DriveAuthResult.NeedsConsent -> {
                    _driveState.value = _driveState.value.copy(pendingConsent = auth.pendingIntent)
                }
                is DriveAuthResult.Error -> {
                    _driveState.value = _driveState.value.copy(
                        isSyncing = false,
                        isRestoring = false,
                        errorMessage = auth.message
                    )
                }
            }
        }
    }

    private fun backupSingleDocumentSilent(hostContext: Context, docId: Long) {
        viewModelScope.launch {
            val auth = driveManager.authorizeDriveScope(hostContext)
            if (auth is DriveAuthResult.Authorized) {
                executeDriveActionWithToken(auth.accessToken, PendingDriveAction.BACKUP_SINGLE, docId, null)
            }
        }
    }

    private fun executeDriveActionWithToken(
        token: String,
        action: PendingDriveAction?,
        docId: Long?,
        restoreFile: DriveBackupFile?
    ) {
        viewModelScope.launch {
            try {
                val cachedFolderId = settings.value.driveBackupFolderId
                val folderId = if (!cachedFolderId.isNullOrBlank() &&
                    driveManager.verifyFolderExists(token, cachedFolderId)
                ) {
                    cachedFolderId
                } else {
                    driveManager.findOrCreateBackupFolder(token).getOrThrow().also {
                        preferences.setDriveBackupFolderId(it)
                    }
                }

                when (action) {
                    PendingDriveAction.BACKUP_ALL -> {
                        val docsToBackup = allDocuments.value.filter { it.syncStatus != SyncStatus.SYNCED.name }
                            .ifEmpty { allDocuments.value }
                        if (docsToBackup.isEmpty()) {
                            _driveState.value = _driveState.value.copy(
                                isSyncing = false,
                                statusBanner = "All documents are already backed up."
                            )
                            return@launch
                        }
                        var syncedCount = 0
                        for (doc in docsToBackup) {
                            repository.updateSyncStatus(doc.id, SyncStatus.SYNCING, doc.driveFileId, doc.lastSyncedAt)
                            val pdf = repository.exportDocumentPdf(doc.id, settings.value.defaultPageSize)
                            if (pdf != null) {
                                val upRes = driveManager.uploadPdfToDrive(
                                    accessToken = token,
                                    folderId = folderId,
                                    pdfFile = pdf,
                                    displayTitle = doc.title,
                                    existingDriveFileId = doc.driveFileId
                                )
                                upRes.onSuccess { newDriveId ->
                                    val now = System.currentTimeMillis()
                                    repository.updateSyncStatus(doc.id, SyncStatus.SYNCED, newDriveId, now)
                                    syncedCount++
                                }.onFailure {
                                    repository.updateSyncStatus(doc.id, SyncStatus.LOCAL, doc.driveFileId, doc.lastSyncedAt)
                                }
                            } else {
                                repository.updateSyncStatus(doc.id, SyncStatus.LOCAL, doc.driveFileId, doc.lastSyncedAt)
                            }
                        }
                        preferences.setLastDriveBackupAt(System.currentTimeMillis())
                        _driveState.value = _driveState.value.copy(
                            isSyncing = false,
                            statusBanner = "Backed up $syncedCount PDF(s) to MR_All_Scanner_Backups"
                        )
                    }

                    PendingDriveAction.BACKUP_SINGLE -> {
                        val doc = docId?.let { repository.getDocument(it) }
                        if (doc == null) {
                            _driveState.value = _driveState.value.copy(isSyncing = false)
                            return@launch
                        }
                        repository.updateSyncStatus(doc.id, SyncStatus.SYNCING, doc.driveFileId, doc.lastSyncedAt)
                        val pdf = repository.exportDocumentPdf(doc.id, settings.value.defaultPageSize)
                        if (pdf == null) {
                            repository.updateSyncStatus(doc.id, SyncStatus.LOCAL, doc.driveFileId, doc.lastSyncedAt)
                            _driveState.value = _driveState.value.copy(
                                isSyncing = false,
                                errorMessage = "Unable to generate PDF for backup"
                            )
                            return@launch
                        }
                        val upRes = driveManager.uploadPdfToDrive(
                            accessToken = token,
                            folderId = folderId,
                            pdfFile = pdf,
                            displayTitle = doc.title,
                            existingDriveFileId = doc.driveFileId
                        )
                        upRes.onSuccess { newDriveId ->
                            val now = System.currentTimeMillis()
                            repository.updateSyncStatus(doc.id, SyncStatus.SYNCED, newDriveId, now)
                            preferences.setLastDriveBackupAt(now)
                            _driveState.value = _driveState.value.copy(
                                isSyncing = false,
                                statusBanner = "\"${doc.title}\" synced to Google Drive"
                            )
                        }.onFailure { err ->
                            repository.updateSyncStatus(doc.id, SyncStatus.LOCAL, doc.driveFileId, doc.lastSyncedAt)
                            _driveState.value = _driveState.value.copy(
                                isSyncing = false,
                                errorMessage = err.localizedMessage ?: "Drive backup failed"
                            )
                        }
                    }

                    PendingDriveAction.LIST_BACKUPS -> {
                        val listRes = driveManager.listBackupPdfs(token, folderId)
                        listRes.onSuccess { files ->
                            _driveState.value = _driveState.value.copy(
                                isRestoring = false,
                                remoteBackups = files,
                                statusBanner = if (files.isEmpty()) "No backups found in MR_All_Scanner_Backups" else null
                            )
                        }.onFailure { err ->
                            _driveState.value = _driveState.value.copy(
                                isRestoring = false,
                                errorMessage = err.localizedMessage ?: "Failed to load Drive backups"
                            )
                        }
                    }

                    PendingDriveAction.RESTORE_FILE -> {
                        val target = restoreFile ?: return@launch
                        val existing = repository.getDocumentByDriveId(target.id)
                        if (existing != null) {
                            _driveState.value = _driveState.value.copy(
                                isRestoring = false,
                                statusBanner = "\"${existing.title}\" is already on this device"
                            )
                            return@launch
                        }
                        val tempPdf = File(repository.exportsDir, "restore_${target.id}.pdf")
                        val dlRes = driveManager.downloadBackupPdf(token, target.id, tempPdf)
                        dlRes.onSuccess { file ->
                            val importedId = repository.importRestoredPdf(file, target.name, target.id)
                            file.delete()
                            _driveState.value = _driveState.value.copy(
                                isRestoring = false,
                                statusBanner = if (importedId != null) {
                                    "Restored \"${target.name}\" to your library"
                                } else {
                                    "Restored file was empty"
                                }
                            )
                        }.onFailure { err ->
                            _driveState.value = _driveState.value.copy(
                                isRestoring = false,
                                errorMessage = err.localizedMessage ?: "Failed to restore PDF"
                            )
                        }
                    }

                    null -> {
                        _driveState.value = _driveState.value.copy(isSyncing = false, isRestoring = false)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _driveState.value = _driveState.value.copy(
                    isSyncing = false,
                    isRestoring = false,
                    errorMessage = e.localizedMessage ?: "Google Drive operation failed"
                )
            }
        }
    }
}
