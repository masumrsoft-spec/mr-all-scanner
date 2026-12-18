package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SyncStatus {
    LOCAL,
    SYNCING,
    SYNCED
}

enum class ScanFilterType(val label: String) {
    ORIGINAL("Original"),
    MAGIC_COLOR("Magic Color"),
    BW_DOCUMENT("B&W Doc"),
    GRAYSCALE("Grayscale")
}

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LEGAL("Legal", 612, 1008),
    FIT_TO_IMAGE("Fit to Image", 0, 0)
}

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: Long = 0xFF2563EB,
    val isLocked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

const val TRASH_RETENTION_DAYS = 30L
const val TRASH_RETENTION_MS = TRASH_RETENTION_DAYS * 24L * 60L * 60L * 1000L

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("folderId")]
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val folderId: Long? = null,
    val tagsCsv: String = "",
    val pageCount: Int = 0,
    val coverPath: String = "",
    val syncStatus: String = SyncStatus.LOCAL.name,
    val driveFileId: String? = null,
    val lastSyncedAt: Long? = null,
    val isIdCardDoc: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId")]
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val pageOrder: Int,
    val originalPath: String,
    val processedPath: String,
    val cropCornersJson: String = "[0.0,0.0,1.0,0.0,1.0,1.0,0.0,1.0]",
    val filterType: String = ScanFilterType.MAGIC_COLOR.name,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val rotationDegrees: Int = 0,
    val annotationsJson: String = "",
    val ocrText: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "signatures")
data class SignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val imagePath: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "qr_history")
data class QrHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawValue: String,
    val formatLabel: String,
    val valueType: String,
    val scannedAt: Long = System.currentTimeMillis()
)
