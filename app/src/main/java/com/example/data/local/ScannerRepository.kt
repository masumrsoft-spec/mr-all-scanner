package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.imaging.ImageProcessor
import com.example.imaging.NormPoint
import com.example.imaging.PageAnnotations
import com.example.imaging.PdfExporter
import com.example.imaging.decodeCorners
import com.example.imaging.defaultCorners
import com.example.imaging.encodeCorners
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ScannerRepository(
    private val context: Context,
    private val dao: ScannerDao
) {
    private val scansDir: File = File(context.filesDir, "scans").apply { mkdirs() }
    private val signaturesDir: File = File(context.filesDir, "signatures").apply { mkdirs() }
    val exportsDir: File = File(context.filesDir, "exports").apply { mkdirs() }

    fun observeFolders(): Flow<List<FolderEntity>> = dao.observeFolders()
    fun observeAllDocuments(): Flow<List<DocumentEntity>> = dao.observeActiveDocuments()
    fun observeTrashedDocuments(): Flow<List<DocumentEntity>> = dao.observeTrashedDocuments()
    fun observeDocument(docId: Long): Flow<DocumentEntity?> = dao.observeDocument(docId)
    fun observePages(docId: Long): Flow<List<PageEntity>> = dao.observePagesForDocument(docId)
    fun observeSignatures(): Flow<List<SignatureEntity>> = dao.observeSignatures()
    fun observeQrHistory(): Flow<List<QrHistoryEntity>> = dao.observeQrHistory()

    suspend fun getDocument(docId: Long): DocumentEntity? = dao.getDocumentById(docId)
    suspend fun getDocumentByDriveId(driveId: String): DocumentEntity? = dao.getDocumentByDriveId(driveId)
    suspend fun getPages(docId: Long): List<PageEntity> = dao.getPagesForDocument(docId)
    suspend fun getPage(pageId: Long): PageEntity? = dao.getPageById(pageId)

    fun createWorkingImageFile(prefix: String = "raw"): File {
        return File(scansDir, "${prefix}_${UUID.randomUUID()}.jpg")
    }

    suspend fun importUriToWorkingFile(uri: Uri): File? {
        val dest = createWorkingImageFile("import")
        val ok = ImageProcessor.copyUriToFileWithExifFix(context, uri, dest)
        return if (ok) dest else null
    }

    suspend fun optimizeCapturedFile(file: File): Boolean = ImageProcessor.optimizeImageFileInPlace(file)

    suspend fun createFolder(name: String, colorHex: Long, isLocked: Boolean): Long {
        return dao.insertFolder(
            FolderEntity(
                name = name.trim(),
                colorHex = colorHex,
                isLocked = isLocked
            )
        )
    }

    suspend fun toggleFolderLock(folder: FolderEntity, locked: Boolean) {
        dao.updateFolder(folder.copy(isLocked = locked))
    }

    suspend fun deleteFolder(folder: FolderEntity) {
        dao.deleteFolder(folder)
    }

    suspend fun createDocumentFromProcessedPages(
        title: String? = null,
        folderId: Long? = null,
        isIdCardDoc: Boolean = false,
        pagesInput: List<DraftPageInput>
    ): Long = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date())
        val finalTitle = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isIdCardDoc) "ID Card $stamp" else "Scan $stamp"

        val firstCover = pagesInput.firstOrNull()?.processedPath ?: ""
        val docId = dao.insertDocument(
            DocumentEntity(
                title = finalTitle,
                folderId = folderId,
                pageCount = pagesInput.size,
                coverPath = firstCover,
                syncStatus = SyncStatus.LOCAL.name,
                isIdCardDoc = isIdCardDoc
            )
        )

        val entities = pagesInput.mapIndexed { idx, p ->
            PageEntity(
                documentId = docId,
                pageOrder = idx,
                originalPath = p.originalPath,
                processedPath = p.processedPath,
                cropCornersJson = encodeCorners(p.corners),
                filterType = p.filterType.name,
                brightness = p.brightness,
                contrast = p.contrast,
                rotationDegrees = p.rotationDegrees
            )
        }
        dao.insertPages(entities)
        docId
    }

    suspend fun createIdCardDocument(
        frontOriginalPath: String,
        frontProcessedPath: String,
        backOriginalPath: String,
        backProcessedPath: String,
        folderId: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        val frontBmp = ImageProcessor.decodeSampledBitmap(frontProcessedPath, 1600)
            ?: throw IllegalStateException("Unable to read front ID image")
        val backBmp = ImageProcessor.decodeSampledBitmap(backProcessedPath, 1600)
            ?: throw IllegalStateException("Unable to read back ID image")

        val composed = ImageProcessor.composeIdCardA4Page(frontBmp, backBmp)
        frontBmp.recycle()
        backBmp.recycle()

        val composedOrig = File(scansDir, "id_a4_orig_${UUID.randomUUID()}.jpg")
        val composedProc = File(scansDir, "id_a4_proc_${UUID.randomUUID()}.jpg")
        ImageProcessor.saveBitmapJpeg(composed, composedOrig, 94)
        ImageProcessor.saveBitmapJpeg(composed, composedProc, 94)
        composed.recycle()

        val cornersFull = listOf(
            NormPoint(0f, 0f),
            NormPoint(1f, 0f),
            NormPoint(1f, 1f),
            NormPoint(0f, 1f)
        )

        createDocumentFromProcessedPages(
            title = "ID Card ${SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date())}",
            folderId = folderId,
            isIdCardDoc = true,
            pagesInput = listOf(
                DraftPageInput(
                    originalPath = composedOrig.absolutePath,
                    processedPath = composedProc.absolutePath,
                    corners = cornersFull,
                    filterType = ScanFilterType.ORIGINAL
                )
            )
        )
    }

    suspend fun appendPagesToDocument(
        docId: Long,
        newPages: List<DraftPageInput>
    ) = withContext(Dispatchers.IO) {
        if (newPages.isEmpty()) return@withContext
        val existing = dao.getPagesForDocument(docId)
        val startOrder = existing.size
        val entities = newPages.mapIndexed { idx, p ->
            PageEntity(
                documentId = docId,
                pageOrder = startOrder + idx,
                originalPath = p.originalPath,
                processedPath = p.processedPath,
                cropCornersJson = encodeCorners(p.corners),
                filterType = p.filterType.name,
                brightness = p.brightness,
                contrast = p.contrast,
                rotationDegrees = p.rotationDegrees
            )
        }
        dao.insertPages(entities)
        refreshDocumentSummary(docId, markLocal = true)
    }

    suspend fun updatePageTransform(
        page: PageEntity,
        corners: List<NormPoint>,
        filterType: ScanFilterType,
        brightness: Float,
        contrast: Float,
        rotationDegrees: Int
    ): Boolean = withContext(Dispatchers.IO) {
        val newProc = File(scansDir, "proc_${UUID.randomUUID()}.jpg")
        val ok = ImageProcessor.processPage(
            originalPath = page.originalPath,
            destProcessedPath = newProc.absolutePath,
            corners = corners,
            filterType = filterType,
            brightness = brightness,
            contrast = contrast,
            rotationDegrees = rotationDegrees
        )
        if (!ok) return@withContext false

        val oldProc = File(page.processedPath)
        if (oldProc.exists() && oldProc.absolutePath != page.originalPath) {
            oldProc.delete()
        }

        dao.updatePage(
            page.copy(
                processedPath = newProc.absolutePath,
                cropCornersJson = encodeCorners(corners),
                filterType = filterType.name,
                brightness = brightness,
                contrast = contrast,
                rotationDegrees = rotationDegrees,
                updatedAt = System.currentTimeMillis()
            )
        )
        refreshDocumentSummary(page.documentId, markLocal = true)
        true
    }

    suspend fun deletePage(page: PageEntity) = withContext(Dispatchers.IO) {
        dao.deletePage(page)
        val remaining = dao.getPagesForDocument(page.documentId)
        dao.savePageOrders(remaining)
        File(page.processedPath).delete()
        if (page.originalPath != page.processedPath) {
            File(page.originalPath).delete()
        }
        refreshDocumentSummary(page.documentId, markLocal = true)
    }

    suspend fun reorderPages(docId: Long, orderedPages: List<PageEntity>) = withContext(Dispatchers.IO) {
        dao.savePageOrders(orderedPages)
        refreshDocumentSummary(docId, markLocal = true)
    }

    suspend fun savePageAnnotations(pageId: Long, docId: Long, annotations: PageAnnotations) {
        dao.updatePageAnnotations(pageId, annotations.toJson())
        refreshDocumentSummary(docId, markLocal = true)
    }

    suspend fun savePageOcrText(pageId: Long, text: String) {
        dao.updatePageOcrText(pageId, text)
    }

    fun createTempAiPreviewFile(): File {
        val dir = File(context.cacheDir, "ai_preview").apply { mkdirs() }
        return File(dir, "aifix_${UUID.randomUUID()}.jpg")
    }

    suspend fun commitMagicFixToPage(
        pageId: Long,
        previewImagePath: String?,
        newFilterType: ScanFilterType?,
        fixedOcrText: String?
    ): Boolean = withContext(Dispatchers.IO) {
        val latestPage = dao.getPageById(pageId) ?: return@withContext false
        var finalProcessedPath = latestPage.processedPath

        if (!previewImagePath.isNullOrBlank()) {
            val previewFile = File(previewImagePath)
            if (previewFile.exists()) {
                val destFile = File(scansDir, "proc_${UUID.randomUUID()}.jpg")
                previewFile.copyTo(destFile, overwrite = true)
                previewFile.delete()

                val oldProc = File(latestPage.processedPath)
                if (oldProc.exists() && oldProc.absolutePath != latestPage.originalPath) {
                    oldProc.delete()
                }
                finalProcessedPath = destFile.absolutePath
            }
        }

        val updatedPage = latestPage.copy(
            processedPath = finalProcessedPath,
            filterType = newFilterType?.name ?: latestPage.filterType,
            ocrText = fixedOcrText ?: latestPage.ocrText,
            updatedAt = System.currentTimeMillis()
        )
        dao.updatePage(updatedPage)
        refreshDocumentSummary(latestPage.documentId, markLocal = true)
        true
    }

    suspend fun renameDocument(docId: Long, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isNotEmpty()) {
            dao.renameDocument(docId, clean)
        }
    }

    suspend fun moveDocumentToFolder(docId: Long, folderId: Long?) {
        dao.moveDocumentToFolder(docId, folderId)
    }

    suspend fun updateDocumentTags(docId: Long, tagsCsv: String) {
        dao.updateDocumentTags(docId, tagsCsv)
    }

    suspend fun moveDocumentToTrash(docId: Long) = withContext(Dispatchers.IO) {
        dao.moveDocumentToTrash(docId, System.currentTimeMillis())
    }

    suspend fun restoreDocumentFromTrash(docId: Long) = withContext(Dispatchers.IO) {
        dao.restoreDocumentFromTrash(docId, System.currentTimeMillis())
    }

    suspend fun deleteDocument(docId: Long) = withContext(Dispatchers.IO) {
        val pages = dao.getPagesForDocument(docId)
        dao.deleteDocumentById(docId)
        pages.forEach { p ->
            File(p.processedPath).delete()
            if (p.originalPath != p.processedPath) File(p.originalPath).delete()
        }
    }

    suspend fun purgeExpiredTrash(): Int = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - TRASH_RETENTION_MS
        val expired = dao.getExpiredTrashDocuments(cutoff)
        expired.forEach { doc -> deleteDocument(doc.id) }
        expired.size
    }

    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        val trashed = dao.getAllTrashedDocuments()
        trashed.forEach { doc -> deleteDocument(doc.id) }
        trashed.size
    }

    suspend fun updateSyncStatus(
        docId: Long,
        status: SyncStatus,
        driveFileId: String?,
        syncedAt: Long?
    ) {
        dao.updateSyncStatus(docId, status.name, driveFileId, syncedAt)
    }

    suspend fun saveSignatureBitmap(name: String, bitmap: Bitmap): Long = withContext(Dispatchers.IO) {
        val file = File(signaturesDir, "sig_${UUID.randomUUID()}.png")
        ImageProcessor.saveBitmapPng(bitmap, file)
        dao.insertSignature(SignatureEntity(name = name.ifBlank { "Signature" }, imagePath = file.absolutePath))
    }

    suspend fun deleteSignature(signature: SignatureEntity) = withContext(Dispatchers.IO) {
        dao.deleteSignature(signature)
        File(signature.imagePath).delete()
    }

    suspend fun addQrHistory(rawValue: String, formatLabel: String, valueType: String) {
        dao.insertQrHistory(
            QrHistoryEntity(
                rawValue = rawValue,
                formatLabel = formatLabel,
                valueType = valueType
            )
        )
    }

    suspend fun clearQrHistory() {
        dao.clearQrHistory()
    }

    private fun renderSinglePageBitmap(page: PageEntity): Bitmap? {
        val base = ImageProcessor.decodeSampledBitmap(page.processedPath, ImageProcessor.MAX_OPTIMAL_DIM)
            ?: return null
        val annotations = PageAnnotations.fromJson(page.annotationsJson)
        return if (annotations.isEmpty()) {
            base
        } else {
            val merged = ImageProcessor.renderAnnotationsOntoBitmap(base, annotations)
            if (merged !== base) base.recycle()
            merged
        }
    }

    suspend fun exportDocumentPdf(docId: Long, pageSize: PdfPageSize): File? = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(docId) ?: return@withContext null
        val pages = dao.getPagesForDocument(docId)
        if (pages.isEmpty()) return@withContext null
        val safeName = doc.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Scan" }
        val outFile = File(exportsDir, "${safeName}.pdf")
        val ok = PdfExporter.exportToPdfStreaming(
            pageCount = pages.size,
            outputFile = outFile,
            pageSize = pageSize
        ) { idx ->
            renderSinglePageBitmap(pages[idx])
        }
        if (ok) outFile else null
    }

    suspend fun exportDocumentJpgs(docId: Long): List<File> = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(docId) ?: return@withContext emptyList()
        val pages = dao.getPagesForDocument(docId)
        if (pages.isEmpty()) return@withContext emptyList()
        val safePrefix = doc.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "Scan" }
        val outFiles = mutableListOf<File>()
        pages.forEachIndexed { idx, page ->
            val bmp = renderSinglePageBitmap(page) ?: return@forEachIndexed
            try {
                val outFile = File(exportsDir, "${safePrefix}_page_${idx + 1}.jpg")
                ImageProcessor.saveBitmapJpeg(bmp, outFile, ImageProcessor.OPTIMAL_JPEG_QUALITY)
                outFiles.add(outFile)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
        outFiles
    }

    /**
     * Imports a restored PDF from Google Drive into Room as editable pages using Android PdfRenderer.
     */
    suspend fun importRestoredPdf(
        pdfFile: File,
        title: String,
        driveFileId: String
    ): Long? = withContext(Dispatchers.IO) {
        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val draftPages = mutableListOf<DraftPageInput>()
        try {
            val count = renderer.pageCount
            for (i in 0 until count) {
                val page = renderer.openPage(i)
                val maxSide = maxOf(page.width, page.height).coerceAtLeast(1)
                val desiredScale = 2f
                val clampedScale = if (maxSide * desiredScale > ImageProcessor.MAX_OPTIMAL_DIM) {
                    ImageProcessor.MAX_OPTIMAL_DIM.toFloat() / maxSide.toFloat()
                } else {
                    desiredScale
                }
                val targetW = (page.width * clampedScale).toInt().coerceIn(400, ImageProcessor.MAX_OPTIMAL_DIM)
                val targetH = (page.height * clampedScale).toInt().coerceIn(400, ImageProcessor.MAX_OPTIMAL_DIM)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                val orig = File(scansDir, "restored_orig_${UUID.randomUUID()}.jpg")
                val proc = File(scansDir, "restored_proc_${UUID.randomUUID()}.jpg")
                ImageProcessor.saveBitmapJpeg(bmp, orig, ImageProcessor.OPTIMAL_JPEG_QUALITY)
                ImageProcessor.saveBitmapJpeg(bmp, proc, ImageProcessor.OPTIMAL_JPEG_QUALITY)
                bmp.recycle()

                draftPages.add(
                    DraftPageInput(
                        originalPath = orig.absolutePath,
                        processedPath = proc.absolutePath,
                        corners = listOf(
                            NormPoint(0f, 0f),
                            NormPoint(1f, 0f),
                            NormPoint(1f, 1f),
                            NormPoint(0f, 1f)
                        ),
                        filterType = ScanFilterType.ORIGINAL
                    )
                )
            }
        } finally {
            renderer.close()
            pfd.close()
        }

        if (draftPages.isEmpty()) return@withContext null
        val cleanTitle = title.removeSuffix(".pdf")
        val docId = createDocumentFromProcessedPages(
            title = cleanTitle,
            pagesInput = draftPages
        )
        dao.updateSyncStatus(docId, SyncStatus.SYNCED.name, driveFileId, System.currentTimeMillis())
        docId
    }

    private suspend fun refreshDocumentSummary(docId: Long, markLocal: Boolean) {
        val doc = dao.getDocumentById(docId) ?: return
        val pages = dao.getPagesForDocument(docId)
        val newCover = pages.firstOrNull()?.processedPath ?: ""
        dao.updateDocument(
            doc.copy(
                pageCount = pages.size,
                coverPath = newCover,
                syncStatus = if (markLocal && doc.syncStatus == SyncStatus.SYNCED.name) {
                    SyncStatus.LOCAL.name
                } else {
                    doc.syncStatus
                },
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}

data class DraftPageInput(
    val originalPath: String,
    val processedPath: String,
    val corners: List<NormPoint> = defaultCorners(),
    val filterType: ScanFilterType = ScanFilterType.MAGIC_COLOR,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val rotationDegrees: Int = 0
)
