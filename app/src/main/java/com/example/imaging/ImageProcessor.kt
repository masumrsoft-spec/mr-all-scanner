package com.example.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.data.local.ScanFilterType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageProcessor {

    const val MAX_OPTIMAL_DIM = 2000
    const val OPTIMAL_JPEG_QUALITY = 85

    /**
     * Downscales and compresses an existing JPEG file (e.g. from CameraX) to max 2000px
     * and 85% JPEG quality while normalizing EXIF orientation so batch 30+ page scans stay fast.
     */
    suspend fun optimizeImageFileInPlace(file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext false
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false

            val exifRotation = readExifRotation(file.absolutePath)
            val needsResize = max(bounds.outWidth, bounds.outHeight) > MAX_OPTIMAL_DIM
            if (!needsResize && exifRotation == 0 && file.length() <= 650_000L) {
                return@withContext true
            }

            var bitmap = decodeSampledBitmap(file.absolutePath, MAX_OPTIMAL_DIM) ?: return@withContext false
            if (exifRotation != 0) {
                val rotated = rotateBitmap(bitmap, exifRotation)
                if (rotated !== bitmap) bitmap.recycle()
                bitmap = rotated
            }
            if (max(bitmap.width, bitmap.height) > MAX_OPTIMAL_DIM) {
                val scaled = scaleDownToMaxDim(bitmap, MAX_OPTIMAL_DIM)
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
            }

            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, OPTIMAL_JPEG_QUALITY, out)
            }
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun copyUriToFileWithExifFix(
        context: Context,
        uri: Uri,
        destFile: File
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_OPTIMAL_DIM)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@withContext false

            val rotation = resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                exifOrientationToDegrees(
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                )
            } ?: 0

            if (rotation != 0) {
                val rotated = rotateBitmap(bitmap, rotation)
                if (rotated !== bitmap) bitmap.recycle()
                bitmap = rotated
            }

            if (max(bitmap.width, bitmap.height) > MAX_OPTIMAL_DIM) {
                val scaled = scaleDownToMaxDim(bitmap, MAX_OPTIMAL_DIM)
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
            }

            destFile.parentFile?.mkdirs()
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, OPTIMAL_JPEG_QUALITY, out)
            }
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun readExifRotation(path: String): Int {
        return try {
            val exif = ExifInterface(path)
            exifOrientationToDegrees(
                exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            )
        } catch (_: Exception) {
            0
        }
    }

    private fun exifOrientationToDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }

    private fun scaleDownToMaxDim(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(1)
        val newH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    /**
     * CamScanner-style automatic 4-corner document edge detection.
     * Uses 3x3 smoothed grayscale luminance + Otsu thresholding + morphological closing +
     * connected-component rectangularity filtering to snap onto the largest bright rectangular
     * document against darker backgrounds, with single-contour Sobel fallback and 10% inset fallback.
     */
    suspend fun detectDocumentCorners(imagePath: String): List<NormPoint> = withContext(Dispatchers.Default) {
        val bmp = decodeSampledBitmap(imagePath, 280) ?: return@withContext defaultCorners()
        try {
            val w = bmp.width
            val h = bmp.height
            if (w < 32 || h < 32) return@withContext defaultCorners()

            val n = w * h
            val pixels = IntArray(n)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)

            val lum = IntArray(n)
            for (i in 0 until n) {
                val c = pixels[i]
                lum[i] = (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) shr 8
            }

            // 3x3 smoothing to suppress paper grain and printed text noise
            val smooth = IntArray(n)
            for (y in 0 until h) {
                val y0 = max(0, y - 1)
                val y2 = min(h - 1, y + 1)
                for (x in 0 until w) {
                    val x0 = max(0, x - 1)
                    val x2 = min(w - 1, x + 1)
                    val sum = lum[y0 * w + x0] + lum[y0 * w + x] + lum[y0 * w + x2] +
                        lum[y * w + x0] + lum[y * w + x] + lum[y * w + x2] +
                        lum[y2 * w + x0] + lum[y2 * w + x] + lum[y2 * w + x2]
                    smooth[y * w + x] = sum / 9
                }
            }

            // Step 1: Otsu bimodal thresholding for bright rectangular paper on darker background
            val hist = IntArray(256)
            for (v in smooth) hist[v.coerceIn(0, 255)]++

            var totalSum = 0L
            for (i in 0..255) totalSum += i.toLong() * hist[i]

            var sumBg = 0L
            var wBg = 0L
            var maxVar = -1.0
            var otsuT = 128
            var bestMuBg = 0f
            var bestMuFg = 0f

            for (t in 0..254) {
                wBg += hist[t]
                if (wBg == 0L) continue
                val wFg = n - wBg
                if (wFg == 0L) break
                sumBg += t.toLong() * hist[t]
                val muBg = sumBg.toDouble() / wBg.toDouble()
                val muFg = (totalSum - sumBg).toDouble() / wFg.toDouble()
                val diff = muBg - muFg
                val betweenVar = wBg.toDouble() * wFg.toDouble() * diff * diff
                if (betweenVar > maxVar) {
                    maxVar = betweenVar
                    otsuT = t
                    bestMuBg = muBg.toFloat()
                    bestMuFg = muFg.toFloat()
                }
            }

            val contrastGap = bestMuFg - bestMuBg
            if (contrastGap >= 28f && otsuT in 45..225) {
                val thresh = (otsuT - (contrastGap * 0.08f).toInt()).coerceIn(45, 220)
                val rawMask = BooleanArray(n)
                for (i in 0 until n) rawMask[i] = smooth[i] >= thresh

                // Check outer 3% border isn't already solid foreground paper
                var borderTotal = 0
                var borderBright = 0
                val bx = max(2, (w * 0.03f).toInt())
                val by = max(2, (h * 0.03f).toInt())
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        if (x < bx || x >= w - bx || y < by || y >= h - by) {
                            borderTotal++
                            if (rawMask[y * w + x]) borderBright++
                        }
                    }
                }
                val borderBrightRatio = borderBright.toFloat() / borderTotal.coerceAtLeast(1).toFloat()

                if (borderBrightRatio < 0.78f) {
                    // 3x3 morphological closing (dilate then erode) to fill text/logos inside paper
                    val closed = morphClose3x3(rawMask, w, h)
                    val bestQuad = findBestPaperComponentQuad(closed, w, h)
                    if (bestQuad != null) {
                        return@withContext bestQuad
                    }
                }
            }

            // Step 2: Single-contour Sobel edge fallback (never mixes disconnected background clutter)
            val gradMag = IntArray(n)
            var maxGrad = 1
            for (y in 2 until h - 2) {
                for (x in 2 until w - 2) {
                    val gx = -smooth[(y - 1) * w + (x - 1)] + smooth[(y - 1) * w + (x + 1)] -
                        2 * smooth[y * w + (x - 1)] + 2 * smooth[y * w + (x + 1)] -
                        smooth[(y + 1) * w + (x - 1)] + smooth[(y + 1) * w + (x + 1)]
                    val gy = -smooth[(y - 1) * w + (x - 1)] - 2 * smooth[(y - 1) * w + x] - smooth[(y - 1) * w + (x + 1)] +
                        smooth[(y + 1) * w + (x - 1)] + 2 * smooth[(y + 1) * w + x] + smooth[(y + 1) * w + (x + 1)]
                    val g = abs(gx) + abs(gy)
                    gradMag[y * w + x] = g
                    if (g > maxGrad) maxGrad = g
                }
            }

            val gradThresh = (maxGrad * 0.28f).toInt().coerceAtLeast(52)
            val edgeMask = BooleanArray(n)
            for (y in 3 until h - 3) {
                for (x in 3 until w - 3) {
                    if (gradMag[y * w + x] >= gradThresh) {
                        edgeMask[y * w + x] = true
                    }
                }
            }

            // Dilate edge map once to connect perimeter contour segments
            val bridgedEdges = morphDilate3x3(edgeMask, w, h)
            val edgeQuad = findLargestEdgeContourQuad(bridgedEdges, w, h)
            if (edgeQuad != null) {
                return@withContext edgeQuad
            }

            defaultCorners()
        } catch (_: Exception) {
            defaultCorners()
        } finally {
            bmp.recycle()
        }
    }

    private fun morphDilate3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (src[idx - w - 1] || src[idx - w] || src[idx - w + 1] ||
                    src[idx - 1] || src[idx] || src[idx + 1] ||
                    src[idx + w - 1] || src[idx + w] || src[idx + w + 1]
                ) {
                    out[idx] = true
                }
            }
        }
        return out
    }

    private fun morphClose3x3(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val dilated = morphDilate3x3(src, w, h)
        val eroded = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                if (dilated[idx - w - 1] && dilated[idx - w] && dilated[idx - w + 1] &&
                    dilated[idx - 1] && dilated[idx] && dilated[idx + 1] &&
                    dilated[idx + w - 1] && dilated[idx + w] && dilated[idx + w + 1]
                ) {
                    eroded[idx] = true
                }
            }
        }
        return eroded
    }

    private fun findBestPaperComponentQuad(mask: BooleanArray, w: Int, h: Int): List<NormPoint>? {
        val n = w * h
        val visited = BooleanArray(n)
        val queue = IntArray(n)
        val dirs = intArrayOf(-1, 1, -w, w)

        var bestArea = 0
        var bestQuad: List<NormPoint>? = null

        for (start in 0 until n) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true

            var minX = w
            var maxX = 0
            var minY = h
            var maxY = 0
            while (head < tail) {
                val cur = queue[head++]
                val cx = cur % w
                val cy = cur / w
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy
                for (d in dirs) {
                    val next = cur + d
                    if (next < 0 || next >= n) continue
                    val nx = next % w
                    val ny = next / w
                    if (abs(nx - cx) + abs(ny - cy) != 1) continue
                    if (mask[next] && !visited[next]) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }

            val areaFraction = tail.toFloat() / n.toFloat()
            val boxWFrac = (maxX - minX + 1).toFloat() / w.toFloat()
            val boxHFrac = (maxY - minY + 1).toFloat() / h.toFloat()
            if (areaFraction !in 0.15f..0.94f || boxWFrac < 0.25f || boxHFrac < 0.25f) continue

            // Extract only boundary pixels for crisp corner snapping
            val boundary = ArrayList<Int>(tail / 4)
            for (i in 0 until tail) {
                val p = queue[i]
                val px = p % w
                val py = p / w
                if (px == 0 || px == w - 1 || py == 0 || py == h - 1 ||
                    !mask[p - 1] || !mask[p + 1] || !mask[p - w] || !mask[p + w]
                ) {
                    boundary.add(p)
                }
            }
            if (boundary.size < 20) continue
            val quad = extractExtremeQuad(IntArray(boundary.size) { boundary[it] }, w, h)
            val quadArea = computeQuadArea(quad)
            val rectangularity = areaFraction / quadArea.coerceAtLeast(0.01f)

            if (rectangularity >= 0.70f && isValidDocumentQuad(quad) && tail > bestArea) {
                bestArea = tail
                bestQuad = quad
            }
        }
        return bestQuad
    }

    private fun findLargestEdgeContourQuad(edgeMask: BooleanArray, w: Int, h: Int): List<NormPoint>? {
        val n = w * h
        val visited = BooleanArray(n)
        val queue = IntArray(n)
        val dirs = intArrayOf(-1, 1, -w, w, -w - 1, -w + 1, w - 1, w + 1)

        var bestSpanScore = 0f
        var bestQuad: List<NormPoint>? = null

        for (start in 0 until n) {
            if (!edgeMask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true

            var minX = w
            var maxX = 0
            var minY = h
            var maxY = 0
            while (head < tail) {
                val cur = queue[head++]
                val cx = cur % w
                val cy = cur / w
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy
                for (d in dirs) {
                    val next = cur + d
                    if (next < 0 || next >= n) continue
                    val nx = next % w
                    val ny = next / w
                    if (abs(nx - cx) > 1 || abs(ny - cy) > 1) continue
                    if (edgeMask[next] && !visited[next]) {
                        visited[next] = true
                        queue[tail++] = next
                    }
                }
            }

            if (tail < 40) continue
            val boxWFrac = (maxX - minX + 1).toFloat() / w.toFloat()
            val boxHFrac = (maxY - minY + 1).toFloat() / h.toFloat()
            if (boxWFrac < 0.30f || boxHFrac < 0.30f) continue

            val quad = extractExtremeQuad(queue.copyOf(tail), w, h)
            if (isValidDocumentQuad(quad)) {
                val score = computeQuadArea(quad)
                if (score > bestSpanScore) {
                    bestSpanScore = score
                    bestQuad = quad
                }
            }
        }
        return bestQuad
    }

    private fun extractExtremeQuad(indices: IntArray, w: Int, h: Int): List<NormPoint> {
        var tlIdx = indices[0]
        var trIdx = indices[0]
        var brIdx = indices[0]
        var blIdx = indices[0]
        var minSum = Int.MAX_VALUE
        var maxDiff = Int.MIN_VALUE
        var maxSum = Int.MIN_VALUE
        var minDiff = Int.MAX_VALUE

        for (idx in indices) {
            val x = idx % w
            val y = idx / w
            val sum = x + y
            val diff = x - y
            if (sum < minSum) { minSum = sum; tlIdx = idx }
            if (diff > maxDiff) { maxDiff = diff; trIdx = idx }
            if (sum > maxSum) { maxSum = sum; brIdx = idx }
            if (diff < minDiff) { minDiff = diff; blIdx = idx }
        }

        val fw = (w - 1).coerceAtLeast(1).toFloat()
        val fh = (h - 1).coerceAtLeast(1).toFloat()
        return listOf(
            NormPoint((tlIdx % w) / fw, (tlIdx / w) / fh),
            NormPoint((trIdx % w) / fw, (trIdx / w) / fh),
            NormPoint((brIdx % w) / fw, (brIdx / w) / fh),
            NormPoint((blIdx % w) / fw, (blIdx / w) / fh)
        )
    }

    private fun computeQuadArea(corners: List<NormPoint>): Float {
        if (corners.size != 4) return 0f
        var area2 = 0f
        for (i in 0..3) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            area2 += (a.x * b.y - b.x * a.y)
        }
        return abs(area2) * 0.5f
    }

    private fun isValidDocumentQuad(corners: List<NormPoint>): Boolean {
        if (corners.size != 4) return false
        val area = computeQuadArea(corners)
        if (area < 0.16f || area > 0.96f) return false

        // Ensure all 4 sides have reasonable length and interior angles are document-like (between ~42° and ~138°)
        for (i in 0..3) {
            val prev = corners[(i + 3) % 4]
            val cur = corners[i]
            val next = corners[(i + 1) % 4]

            val v1x = prev.x - cur.x
            val v1y = prev.y - cur.y
            val v2x = next.x - cur.x
            val v2y = next.y - cur.y

            val len1 = hypot(v1x, v1y)
            val len2 = hypot(v2x, v2y)
            if (len1 < 0.22f || len2 < 0.22f) return false

            val cosAngle = (v1x * v2x + v1y * v2y) / (len1 * len2)
            if (abs(cosAngle) > 0.74f) return false

            // Convexity check: cross product (next - cur) x (prev - cur) is positive for clockwise quad in screen coords (y down)
            val cross = (next.x - cur.x) * (prev.y - cur.y) - (next.y - cur.y) * (prev.x - cur.x)
            if (cross <= 0f) return false
        }
        return true
    }

    fun decodeSampledBitmap(path: String, maxDim: Int = MAX_OPTIMAL_DIM): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    fun saveBitmapJpeg(bitmap: Bitmap, destFile: File, quality: Int = OPTIMAL_JPEG_QUALITY) {
        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
    }

    fun saveBitmapPng(bitmap: Bitmap, destFile: File) {
        destFile.parentFile?.mkdirs()
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    suspend fun processPage(
        originalPath: String,
        destProcessedPath: String,
        corners: List<NormPoint>,
        filterType: ScanFilterType,
        brightness: Float,
        contrast: Float,
        rotationDegrees: Int
    ): Boolean = withContext(Dispatchers.Default) {
        val raw = decodeSampledBitmap(originalPath, MAX_OPTIMAL_DIM) ?: return@withContext false
        var warped: Bitmap? = null
        var rotated: Bitmap? = null
        var filtered: Bitmap? = null
        try {
            warped = perspectiveWarp(raw, corners)
            raw.recycle()

            rotated = if (rotationDegrees % 360 != 0) {
                rotateBitmap(warped, rotationDegrees).also {
                    if (it !== warped) warped.recycle()
                }
            } else {
                warped
            }

            val capped = if (max(rotated.width, rotated.height) > MAX_OPTIMAL_DIM) {
                scaleDownToMaxDim(rotated, MAX_OPTIMAL_DIM).also {
                    if (it !== rotated) rotated.recycle()
                }
            } else {
                rotated
            }

            filtered = applyFilter(capped, filterType, brightness, contrast)
            if (filtered !== capped) capped.recycle()

            saveBitmapJpeg(filtered, File(destProcessedPath), quality = OPTIMAL_JPEG_QUALITY)
            true
        } finally {
            filtered?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    fun perspectiveWarp(source: Bitmap, corners: List<NormPoint>): Bitmap {
        if (corners.size != 4) return source.copy(Bitmap.Config.ARGB_8888, false)
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val tlX = corners[0].x.coerceIn(0f, 1f) * w
        val tlY = corners[0].y.coerceIn(0f, 1f) * h
        val trX = corners[1].x.coerceIn(0f, 1f) * w
        val trY = corners[1].y.coerceIn(0f, 1f) * h
        val brX = corners[2].x.coerceIn(0f, 1f) * w
        val brY = corners[2].y.coerceIn(0f, 1f) * h
        val blX = corners[3].x.coerceIn(0f, 1f) * w
        val blY = corners[3].y.coerceIn(0f, 1f) * h

        val topW = hypot((trX - tlX).toDouble(), (trY - tlY).toDouble())
        val bottomW = hypot((brX - blX).toDouble(), (brY - blY).toDouble())
        val leftH = hypot((blX - tlX).toDouble(), (blY - tlY).toDouble())
        val rightH = hypot((brX - trX).toDouble(), (brY - trY).toDouble())

        var outW = max(topW, bottomW).roundToInt().coerceAtLeast(120)
        var outH = max(leftH, rightH).roundToInt().coerceAtLeast(120)

        if (outW > MAX_OPTIMAL_DIM || outH > MAX_OPTIMAL_DIM) {
            val scale = MAX_OPTIMAL_DIM.toFloat() / max(outW, outH).toFloat()
            outW = (outW * scale).roundToInt().coerceAtLeast(120)
            outH = (outH * scale).roundToInt().coerceAtLeast(120)
        }

        val srcPoly = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPoly = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPoly, 0, dstPoly, 0, 4)
        if (!ok) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return source
        val matrix = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun applyFilter(
        source: Bitmap,
        filterType: ScanFilterType,
        brightness: Float = 0f,
        contrast: Float = 1f
    ): Bitmap {
        return when (filterType) {
            ScanFilterType.ORIGINAL -> {
                if (brightness == 0f && contrast == 1f) {
                    source.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    applyColorMatrix(source, buildBrightnessContrastMatrix(brightness, contrast))
                }
            }
            ScanFilterType.GRAYSCALE -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                val bc = buildBrightnessContrastMatrix(brightness + 0.03f, contrast * 1.15f)
                cm.postConcat(bc)
                applyColorMatrix(source, cm)
            }
            ScanFilterType.MAGIC_COLOR -> {
                val sat = ColorMatrix().apply { setSaturation(1.28f) }
                val bc = buildBrightnessContrastMatrix(brightness + 0.06f, contrast * 1.24f)
                sat.postConcat(bc)
                val boosted = applyColorMatrix(source, sat)
                val enhanced = enhanceWhitePaper(boosted, isBw = false)
                if (enhanced !== boosted) boosted.recycle()
                enhanced
            }
            ScanFilterType.BW_DOCUMENT -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                val bc = buildBrightnessContrastMatrix(brightness, contrast * 1.15f)
                cm.postConcat(bc)
                val gray = applyColorMatrix(source, cm)
                val doc = enhanceWhitePaper(gray, isBw = true)
                if (doc !== gray) gray.recycle()
                doc
            }
        }
    }

    private fun buildBrightnessContrastMatrix(brightness: Float, contrast: Float): ColorMatrix {
        val c = contrast.coerceIn(0.4f, 2.5f)
        val b = (brightness.coerceIn(-0.5f, 0.5f) * 255f)
        val t = (1f - c) * 128f + b
        return ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun applyColorMatrix(source: Bitmap, colorMatrix: ColorMatrix): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    private fun enhanceWhitePaper(
        source: Bitmap,
        isBw: Boolean,
        strongShadowRemoval: Boolean = false
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val gridCols = if (strongShadowRemoval) 24 else 16
        val gridRows = if (strongShadowRemoval) 24 else 16
        val cellW = max(1, w / gridCols)
        val cellH = max(1, h / gridRows)
        val cellMaxLum = IntArray(gridCols * gridRows) { 180 }
        val step = if (strongShadowRemoval) 2 else 4
        val minPaperFloor = if (strongShadowRemoval) 90 else 110

        for (gy in 0 until gridRows) {
            val yStart = gy * cellH
            val yEnd = if (gy == gridRows - 1) h else min(h, (gy + 1) * cellH)
            for (gx in 0 until gridCols) {
                val xStart = gx * cellW
                val xEnd = if (gx == gridCols - 1) w else min(w, (gx + 1) * cellW)
                var topLum = 0
                var y = yStart
                while (y < yEnd) {
                    var x = xStart
                    while (x < xEnd) {
                        val c = pixels[y * w + x]
                        val lum = (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) shr 8
                        if (lum > topLum) topLum = lum
                        x += step
                    }
                    y += step
                }
                cellMaxLum[gy * gridCols + gx] = topLum.coerceIn(minPaperFloor, 255)
            }
        }

        for (y in 0 until h) {
            val gy = min(gridRows - 1, y / cellH)
            val rowOff = y * w
            val gridRowOff = gy * gridCols
            for (x in 0 until w) {
                val gx = min(gridCols - 1, x / cellW)
                val localWhite = cellMaxLum[gridRowOff + gx]
                val c = pixels[rowOff + x]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)

                if (isBw) {
                    val lum = (r * 77 + g * 150 + b * 29) shr 8
                    val norm = (lum * 255) / localWhite
                    val whiteThresh = if (strongShadowRemoval) 168 else 178
                    val blackThresh = if (strongShadowRemoval) 102 else 95
                    val bw = when {
                        norm >= whiteThresh -> 255
                        norm <= blackThresh -> 16
                        else -> ((norm - blackThresh) * 239) / (whiteThresh - blackThresh) + 16
                    }
                    pixels[rowOff + x] = Color.rgb(bw, bw, bw)
                } else {
                    val boostGain = if (strongShadowRemoval) 268f else 255f
                    val scale = boostGain / localWhite.toFloat()
                    var nr = min(255, (r * scale).roundToInt())
                    var ng = min(255, (g * scale).roundToInt())
                    var nb = min(255, (b * scale).roundToInt())
                    if (strongShadowRemoval && nr > 218 && ng > 218 && nb > 218) {
                        val spread = max(nr, max(ng, nb)) - min(nr, min(ng, nb))
                        if (spread < 24) {
                            nr = 255
                            ng = 255
                            nb = 255
                        }
                    }
                    pixels[rowOff + x] = Color.rgb(nr, ng, nb)
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    suspend fun applyMagicFixToFile(
        sourcePath: String,
        destPath: String,
        quarterTurnDegrees: Int = 0,
        fineDeskewDegrees: Float = 0f,
        filterType: ScanFilterType? = null,
        removeShadows: Boolean = false,
        brightnessDelta: Float = 0f,
        contrastMultiplier: Float = 1f,
        sharpenInk: Float = 0f
    ): Boolean = withContext(Dispatchers.Default) {
        val raw = decodeSampledBitmap(sourcePath, MAX_OPTIMAL_DIM) ?: return@withContext false
        var current = raw
        try {
            val cleanQuarter = ((quarterTurnDegrees % 360) + 360) % 360
            if (cleanQuarter != 0) {
                val rot = rotateBitmap(current, cleanQuarter)
                if (rot !== current) current.recycle()
                current = rot
            }

            val clampedSkew = fineDeskewDegrees.coerceIn(-15f, 15f)
            if (abs(clampedSkew) >= 0.35f) {
                val deskewed = deskewBitmap(current, clampedSkew)
                if (deskewed !== current) current.recycle()
                current = deskewed
            }

            if (filterType != null) {
                val filtered = applyFilter(
                    source = current,
                    filterType = filterType,
                    brightness = brightnessDelta,
                    contrast = contrastMultiplier
                )
                if (filtered !== current) current.recycle()
                current = filtered
            } else if (abs(brightnessDelta) >= 0.01f || abs(contrastMultiplier - 1f) >= 0.01f) {
                val bc = applyColorMatrix(current, buildBrightnessContrastMatrix(brightnessDelta, contrastMultiplier))
                if (bc !== current) current.recycle()
                current = bc
            }

            if (removeShadows) {
                val shadowCleaned = enhanceWhitePaper(
                    source = current,
                    isBw = (filterType == ScanFilterType.BW_DOCUMENT),
                    strongShadowRemoval = true
                )
                if (shadowCleaned !== current) current.recycle()
                current = shadowCleaned
            }

            val clampedSharpen = sharpenInk.coerceIn(0f, 1f)
            if (clampedSharpen >= 0.05f) {
                val sharpened = sharpenBitmap(current, clampedSharpen)
                if (sharpened !== current) current.recycle()
                current = sharpened
            }

            if (max(current.width, current.height) > MAX_OPTIMAL_DIM) {
                val capped = scaleDownToMaxDim(current, MAX_OPTIMAL_DIM)
                if (capped !== current) current.recycle()
                current = capped
            }

            saveBitmapJpeg(current, File(destPath), quality = OPTIMAL_JPEG_QUALITY)
            true
        } finally {
            if (!current.isRecycled) current.recycle()
        }
    }

    fun deskewBitmap(source: Bitmap, angleDegrees: Float): Bitmap {
        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val matrix = Matrix().apply {
            postTranslate(-w / 2f, -h / 2f)
            postRotate(angleDegrees)
            postTranslate(w / 2f, h / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    fun sharpenBitmap(source: Bitmap, amount: Float): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3) return source
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)
        val strength = amount.coerceIn(0f, 1f) * 1.15f

        for (y in 1 until h - 1) {
            val row = y * w
            val prevRow = row - w
            val nextRow = row + w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val l = src[row + x - 1]
                val r = src[row + x + 1]
                val t = src[prevRow + x]
                val b = src[nextRow + x]

                val cr = Color.red(c)
                val cg = Color.green(c)
                val cb = Color.blue(c)

                val avgR = (Color.red(l) + Color.red(r) + Color.red(t) + Color.red(b)) shr 2
                val avgG = (Color.green(l) + Color.green(r) + Color.green(t) + Color.green(b)) shr 2
                val avgB = (Color.blue(l) + Color.blue(r) + Color.blue(t) + Color.blue(b)) shr 2

                val nr = (cr + ((cr - avgR) * strength)).roundToInt().coerceIn(0, 255)
                val ng = (cg + ((cg - avgG) * strength)).roundToInt().coerceIn(0, 255)
                val nb = (cb + ((cb - avgB) * strength)).roundToInt().coerceIn(0, 255)
                dst[row + x] = Color.rgb(nr, ng, nb)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        return out
    }

    fun composeIdCardA4Page(front: Bitmap, back: Bitmap): Bitmap {
        val a4W = 1414
        val a4H = 2000
        val out = Bitmap.createBitmap(a4W, a4H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val cardW = (a4W * 0.72f)
        val cardH = cardW / 1.586f
        val left = (a4W - cardW) / 2f
        val topFront = 240f
        val topBack = topFront + cardH + 190f

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 28f
            isFakeBoldText = true
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        canvas.drawText("FRONT SIDE", left, topFront - 24f, labelPaint)
        val frontRect = RectF(left, topFront, left + cardW, topFront + cardH)
        canvas.drawBitmap(front, null, frontRect, bitmapPaint)
        canvas.drawRoundRect(frontRect, 16f, 16f, borderPaint)

        canvas.drawText("BACK SIDE", left, topBack - 24f, labelPaint)
        val backRect = RectF(left, topBack, left + cardW, topBack + cardH)
        canvas.drawBitmap(back, null, backRect, bitmapPaint)
        canvas.drawRoundRect(backRect, 16f, 16f, borderPaint)

        return out
    }

    fun renderAnnotationsOntoBitmap(base: Bitmap, annotations: PageAnnotations): Bitmap {
        if (annotations.isEmpty()) return base
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        annotations.watermark?.takeIf { it.text.isNotBlank() }?.let { wm ->
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = wm.colorArgb.toInt()
                alpha = (wm.opacity.coerceIn(0.05f, 0.85f) * 255).roundToInt()
                textSize = max(34f, w * 0.055f)
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }
            if (wm.tiled) {
                canvas.save()
                val stepX = w * 0.48f
                val stepY = h * 0.28f
                var y = -h * 0.1f
                while (y < h * 1.2f) {
                    var x = -w * 0.1f
                    while (x < w * 1.2f) {
                        canvas.save()
                        canvas.translate(x, y)
                        canvas.rotate(-32f)
                        canvas.drawText(wm.text, 0f, 0f, wmPaint)
                        canvas.restore()
                        x += stepX
                    }
                    y += stepY
                }
                canvas.restore()
            } else {
                canvas.save()
                canvas.translate(w / 2f, h / 2f)
                canvas.rotate(-32f)
                wmPaint.textSize = max(56f, w * 0.09f)
                canvas.drawText(wm.text, 0f, 0f, wmPaint)
                canvas.restore()
            }
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        annotations.strokes.forEach { stroke ->
            if (stroke.points.size < 2) return@forEach
            strokePaint.color = stroke.colorArgb.toInt()
            strokePaint.alpha = if (stroke.isHighlighter) 95 else 255
            strokePaint.strokeWidth = (stroke.strokeWidthNorm * w).coerceAtLeast(3f)
            val path = Path()
            stroke.points.forEachIndexed { idx, pt ->
                val px = pt.x * w
                val py = pt.y * h
                if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            canvas.drawPath(path, strokePaint)
        }

        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        annotations.signatures.forEach { sig ->
            val sigBmp = decodeSampledBitmap(sig.signaturePath, 800) ?: return@forEach
            val left = sig.xNorm * w
            val top = sig.yNorm * h
            val rect = RectF(left, top, left + sig.widthNorm * w, top + sig.heightNorm * h)
            canvas.drawBitmap(sigBmp, null, rect, sigPaint)
            sigBmp.recycle()
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFakeBoldText = true
        }
        annotations.textBoxes.forEach { tb ->
            textPaint.color = tb.colorArgb.toInt()
            textPaint.textSize = (tb.fontSizeSp / 400f) * w
            val lines = tb.text.split("\n")
            var lineY = tb.yNorm * h
            val lineH = textPaint.textSize * 1.25f
            lines.forEach { line ->
                canvas.drawText(line, tb.xNorm * w, lineY, textPaint)
                lineY += lineH
            }
        }

        return out
    }

    private fun calculateInSampleSize(rawW: Int, rawH: Int, maxDim: Int): Int {
        var inSampleSize = 1
        var halfW = rawW
        var halfH = rawH
        while (max(halfW, halfH) > maxDim) {
            inSampleSize *= 2
            halfW /= 2
            halfH /= 2
        }
        return max(1, inSampleSize)
    }
}
