package com.example.imaging

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.local.PdfPageSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.min

object PdfExporter {

    private const val PDF_SCALE = 2 // 144 DPI crisp layout

    /**
     * Streams one page bitmap at a time into PdfDocument and recycles each bitmap immediately
     * so 30+ page multi-page PDF generation runs with constant low memory and zero lag.
     */
    suspend fun exportToPdfStreaming(
        pageCount: Int,
        outputFile: File,
        pageSize: PdfPageSize,
        loadPageBitmap: suspend (index: Int) -> Bitmap?
    ): Boolean = withContext(Dispatchers.IO) {
        if (pageCount <= 0) return@withContext false
        val pdfDocument = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            var writtenPages = 0
            for (index in 0 until pageCount) {
                val bmp = loadPageBitmap(index) ?: continue
                try {
                    val (pageW, pageH) = when (pageSize) {
                        PdfPageSize.A4 -> PdfPageSize.A4.widthPt * PDF_SCALE to PdfPageSize.A4.heightPt * PDF_SCALE
                        PdfPageSize.LEGAL -> PdfPageSize.LEGAL.widthPt * PDF_SCALE to PdfPageSize.LEGAL.heightPt * PDF_SCALE
                        PdfPageSize.FIT_TO_IMAGE -> bmp.width.coerceAtLeast(100) to bmp.height.coerceAtLeast(100)
                    }

                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, writtenPages + 1).create()
                    val page = pdfDocument.startPage(pageInfo)
                    val canvas: Canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    if (pageSize == PdfPageSize.FIT_TO_IMAGE) {
                        canvas.drawBitmap(bmp, 0f, 0f, paint)
                    } else {
                        val margin = 24f * PDF_SCALE
                        val availW = pageW - margin * 2f
                        val availH = pageH - margin * 2f
                        val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        val left = (pageW - drawW) / 2f
                        val top = (pageH - drawH) / 2f
                        canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), paint)
                    }
                    pdfDocument.finishPage(page)
                    writtenPages++
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            if (writtenPages == 0) return@withContext false
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { out ->
                pdfDocument.writeTo(out)
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            pdfDocument.close()
        }
    }

    fun getUriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String = "Share via") {
        val uri = getUriForFile(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun shareMultipleFiles(
        context: Context,
        files: List<File>,
        mimeType: String,
        title: String = "Share pages via"
    ) {
        if (files.isEmpty()) return
        if (files.size == 1) {
            shareFile(context, files.first(), mimeType, title)
            return
        }
        val uris = ArrayList(files.map { getUriForFile(context, it) })
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun printPdf(activity: Activity, pdfFile: File, jobName: String) {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Invalid print destination")
                    return
                }
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (cancellationSignal?.isCanceled == true) {
                        callback?.onWriteCancelled()
                    } else {
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }
}
