package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScannerDao {
    // Folders
    @Query("SELECT * FROM folders ORDER BY createdAt ASC")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getFolderById(id: Long): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Update
    suspend fun updateFolder(folder: FolderEntity)

    @Delete
    suspend fun deleteFolder(folder: FolderEntity)

    // Documents
    @Query("SELECT * FROM documents WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeActiveDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isDeleted = 1 ORDER BY deletedAt DESC")
    fun observeTrashedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :docId")
    fun observeDocument(docId: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :docId")
    suspend fun getDocumentById(docId: Long): DocumentEntity?

    @Query("SELECT * FROM documents WHERE driveFileId = :driveId AND isDeleted = 0 LIMIT 1")
    suspend fun getDocumentByDriveId(driveId: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity): Long

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET title = :newTitle, updatedAt = :updatedAt WHERE id = :docId")
    suspend fun renameDocument(docId: Long, newTitle: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET folderId = :folderId, updatedAt = :updatedAt WHERE id = :docId")
    suspend fun moveDocumentToFolder(docId: Long, folderId: Long?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET tagsCsv = :tagsCsv, updatedAt = :updatedAt WHERE id = :docId")
    suspend fun updateDocumentTags(docId: Long, tagsCsv: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET syncStatus = :status, driveFileId = :driveFileId, lastSyncedAt = :syncedAt WHERE id = :docId")
    suspend fun updateSyncStatus(docId: Long, status: String, driveFileId: String?, syncedAt: Long?)

    @Query("UPDATE documents SET isDeleted = 1, deletedAt = :deletedAt WHERE id = :docId")
    suspend fun moveDocumentToTrash(docId: Long, deletedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isDeleted = 0, deletedAt = NULL, updatedAt = :updatedAt WHERE id = :docId")
    suspend fun restoreDocumentFromTrash(docId: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM documents WHERE isDeleted = 1 AND deletedAt IS NOT NULL AND deletedAt <= :cutoffTime")
    suspend fun getExpiredTrashDocuments(cutoffTime: Long): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE isDeleted = 1")
    suspend fun getAllTrashedDocuments(): List<DocumentEntity>

    @Query("DELETE FROM documents WHERE id = :docId")
    suspend fun deleteDocumentById(docId: Long)

    // Pages
    @Query("SELECT * FROM pages WHERE documentId = :docId ORDER BY pageOrder ASC")
    fun observePagesForDocument(docId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE documentId = :docId ORDER BY pageOrder ASC")
    suspend fun getPagesForDocument(docId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :pageId")
    suspend fun getPageById(pageId: Long): PageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPage(page: PageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<PageEntity>)

    @Update
    suspend fun updatePage(page: PageEntity)

    @Query("UPDATE pages SET ocrText = :text, updatedAt = :updatedAt WHERE id = :pageId")
    suspend fun updatePageOcrText(pageId: Long, text: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE pages SET annotationsJson = :annotationsJson, updatedAt = :updatedAt WHERE id = :pageId")
    suspend fun updatePageAnnotations(pageId: Long, annotationsJson: String, updatedAt: Long = System.currentTimeMillis())

    @Delete
    suspend fun deletePage(page: PageEntity)

    @Transaction
    suspend fun savePageOrders(pages: List<PageEntity>) {
        pages.forEachIndexed { index, page ->
            updatePage(page.copy(pageOrder = index))
        }
    }

    // Signatures
    @Query("SELECT * FROM signatures ORDER BY createdAt DESC")
    fun observeSignatures(): Flow<List<SignatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignature(signature: SignatureEntity): Long

    @Delete
    suspend fun deleteSignature(signature: SignatureEntity)

    // QR History
    @Query("SELECT * FROM qr_history ORDER BY scannedAt DESC LIMIT 50")
    fun observeQrHistory(): Flow<List<QrHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQrHistory(entry: QrHistoryEntity): Long

    @Query("DELETE FROM qr_history")
    suspend fun clearQrHistory()
}
