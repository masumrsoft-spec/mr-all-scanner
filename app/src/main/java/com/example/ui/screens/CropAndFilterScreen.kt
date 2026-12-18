package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ScanFilterType
import com.example.imaging.ImageProcessor
import com.example.imaging.NormPoint
import com.example.ui.CropSessionState
import com.example.ui.theme.CyanSoft
import com.example.ui.theme.ElectricCobalt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min

private fun normToDisplay(pt: NormPoint, rotDeg: Int): NormPoint =
    when (((rotDeg % 360) + 360) % 360) {
        90 -> NormPoint(1f - pt.y, pt.x)
        180 -> NormPoint(1f - pt.x, 1f - pt.y)
        270 -> NormPoint(pt.y, 1f - pt.x)
        else -> pt
    }

private fun displayToNorm(pt: NormPoint, rotDeg: Int): NormPoint =
    when (((rotDeg % 360) + 360) % 360) {
        90 -> NormPoint(pt.y, 1f - pt.x)
        180 -> NormPoint(1f - pt.x, 1f - pt.y)
        270 -> NormPoint(1f - pt.y, pt.x)
        else -> pt
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropAndFilterScreen(
    session: CropSessionState,
    onSelectPageIndex: (Int) -> Unit,
    onUpdateCorners: (List<NormPoint>) -> Unit,
    onAutoDetectCorners: () -> Unit,
    onUpdateFilter: (ScanFilterType?, Float?, Float?, Int) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    BackHandler(onBack = onCancel)
    val activeDraft = session.pages.getOrNull(session.activeIndex)

    var showEnhanceStep by remember { mutableStateOf(false) }
    var rawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropDisplayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Load original image for active page at snappy display resolution
    LaunchedEffect(activeDraft?.originalPath) {
        val path = activeDraft?.originalPath
        if (path != null) {
            rawBitmap = withContext(Dispatchers.IO) {
                ImageProcessor.decodeSampledBitmap(path, 1200)
            }
        } else {
            rawBitmap = null
        }
    }

    // Prepare rotated crop preview bitmap when Rotate 90 is tapped in Crop mode
    val rotationDeg = ((activeDraft?.rotationDegrees ?: 0) % 360 + 360) % 360
    LaunchedEffect(rawBitmap, rotationDeg) {
        val base = rawBitmap
        if (base == null) {
            cropDisplayBitmap = null
        } else if (rotationDeg == 0) {
            cropDisplayBitmap = base
        } else {
            cropDisplayBitmap = withContext(Dispatchers.Default) {
                ImageProcessor.rotateBitmap(base, rotationDeg)
            }
        }
    }

    // Re-render filtered preview whenever in Enhance step or filter/rotation/sliders change
    LaunchedEffect(
        showEnhanceStep,
        rawBitmap,
        activeDraft?.corners,
        activeDraft?.filterType,
        activeDraft?.brightness,
        activeDraft?.contrast,
        activeDraft?.rotationDegrees
    ) {
        val bmp = rawBitmap ?: return@LaunchedEffect
        val draft = activeDraft ?: return@LaunchedEffect
        if (!showEnhanceStep) return@LaunchedEffect

        previewBitmap = withContext(Dispatchers.Default) {
            val warped = ImageProcessor.perspectiveWarp(bmp, draft.corners)
            val rotated = if (draft.rotationDegrees % 360 != 0) {
                ImageProcessor.rotateBitmap(warped, draft.rotationDegrees).also {
                    if (it !== warped) warped.recycle()
                }
            } else warped
            val filtered = ImageProcessor.applyFilter(
                rotated,
                draft.filterType,
                draft.brightness,
                draft.contrast
            )
            if (filtered !== rotated) rotated.recycle()
            filtered
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when {
                            session.isIdCardFlow && session.idFrontProcessedPath == null -> "Crop ID Front"
                            session.isIdCardFlow -> "Crop ID Back"
                            showEnhanceStep -> "Enhance & Filter"
                            else -> "Perspective Crop"
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (showEnhanceStep) showEnhanceStep = false else onCancel()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { showEnhanceStep = !showEnhanceStep },
                        modifier = Modifier.testTag("toggle_crop_filter_step")
                    ) {
                        Icon(
                            imageVector = if (showEnhanceStep) Icons.Default.Crop else Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (showEnhanceStep) "Re-Crop" else "Filters",
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeDraft != null && showEnhanceStep) {
                        // Filter chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ScanFilterType.entries.forEach { filter ->
                                FilterChip(
                                    selected = activeDraft.filterType == filter,
                                    onClick = { onUpdateFilter(filter, null, null, 0) },
                                    label = { Text(filter.label, maxLines = 1, softWrap = false) },
                                    leadingIcon = if (filter == ScanFilterType.MAGIC_COLOR) {
                                        { Icon(Icons.Default.AutoFixHigh, null, Modifier.size(16.dp)) }
                                    } else null
                                )
                            }
                        }

                        // Brightness & Contrast sliders + Rotate 90
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Brightness",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Slider(
                                    value = activeDraft.brightness,
                                    onValueChange = { onUpdateFilter(null, it, null, 0) },
                                    valueRange = -0.35f..0.35f,
                                    modifier = Modifier.height(28.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Contrast",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Slider(
                                    value = activeDraft.contrast,
                                    onValueChange = { onUpdateFilter(null, null, it, 0) },
                                    valueRange = 0.6f..1.8f,
                                    modifier = Modifier.height(28.dp)
                                )
                            }
                            IconButton(
                                onClick = { onUpdateFilter(null, null, null, 90) },
                                modifier = Modifier.testTag("rotate_90_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees")
                            }
                        }
                    }

                    // Row 1 (Quick tools in Crop step): Auto, Full, Rotate 90° evenly spaced
                    if (activeDraft != null && !showEnhanceStep) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onAutoDetectCorners,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("auto_detect_corners_button")
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Auto", maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = {
                                    onUpdateCorners(
                                        listOf(
                                            NormPoint(0f, 0f),
                                            NormPoint(1f, 0f),
                                            NormPoint(1f, 1f),
                                            NormPoint(0f, 1f)
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("full_page_corners_button")
                            ) {
                                Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Full", maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = { onUpdateFilter(null, null, null, 90) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rotate_90_crop_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rotate 90°", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    // Row 2 (Primary actions): Balanced Next: Enhance / Back to Crop + horizontal Save
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!showEnhanceStep) {
                            OutlinedButton(
                                onClick = { showEnhanceStep = true },
                                enabled = !session.isProcessing && activeDraft != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("crop_next_filter_button")
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Next: Enhance", maxLines = 1, softWrap = false)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { showEnhanceStep = false },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Back to Crop", maxLines = 1, softWrap = false)
                            }
                        }

                        Button(
                            onClick = onSave,
                            enabled = !session.isProcessing && activeDraft != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_scan_button")
                        ) {
                            if (session.isProcessing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        session.isIdCardFlow && session.idFrontProcessedPath == null -> "Next: Back"
                                        session.isIdCardFlow -> "Create A4 ID"
                                        else -> "Save"
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0B1120))
        ) {
            if (session.pages.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    session.pages.forEachIndexed { idx, _ ->
                        FilterChip(
                            selected = idx == session.activeIndex,
                            onClick = { onSelectPageIndex(idx) },
                            label = { Text("Page ${idx + 1}", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (showEnhanceStep) {
                    val bmp = previewBitmap ?: cropDisplayBitmap ?: rawBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Enhanced document preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CircularProgressIndicator(color = CyanSoft)
                    }
                } else {
                    val bmp = cropDisplayBitmap
                    val corners = activeDraft?.corners
                    if (bmp != null && corners != null) {
                        val displayCorners = remember(corners, rotationDeg) {
                            corners.map { normToDisplay(it, rotationDeg) }
                        }
                        PerspectiveCropOverlay(
                            bitmap = bmp,
                            corners = displayCorners,
                            onCornersChanged = { updatedDisplay ->
                                onUpdateCorners(updatedDisplay.map { displayToNorm(it, rotationDeg) })
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = CyanSoft)
                            if (session.isProcessing && activeDraft == null) {
                                Text(
                                    text = "Optimizing & detecting edges...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PerspectiveCropOverlay(
    bitmap: Bitmap,
    corners: List<NormPoint>,
    onCornersChanged: (List<NormPoint>) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeHandleIndex by remember { mutableIntStateOf(-1) }
    val latestCorners by rememberUpdatedState(corners)
    val latestOnCornersChanged by rememberUpdatedState(onCornersChanged)
    val hitRadiusPx = with(LocalDensity.current) { 52.dp.toPx() }
    val handleVisualRadiusPx = with(LocalDensity.current) { 10.dp.toPx() }
    val activeVisualRadiusPx = with(LocalDensity.current) { 13.dp.toPx() }
    val loupeRadiusPx = with(LocalDensity.current) { 54.dp.toPx() }

    val imagePaint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val availW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val availH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val scale = min(availW / bitmap.width.toFloat(), availH / bitmap.height.toFloat())
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val left = (availW - drawW) / 2f
        val top = (availH - drawH) / 2f

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                // Important: do NOT key pointerInput on `corners`, otherwise each corner move restarts pointer tracking!
                .pointerInput(drawW, drawH, left, top, hitRadiusPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startCorners = latestCorners
                        if (startCorners.size != 4) return@awaitEachGesture

                        var bestIdx = -1
                        var bestDist = Float.MAX_VALUE
                        var grabOffset = Offset.Zero
                        startCorners.forEachIndexed { idx, pt ->
                            val px = left + pt.x * drawW
                            val py = top + pt.y * drawH
                            val d = hypot(down.position.x - px, down.position.y - py)
                            if (d <= hitRadiusPx && d < bestDist) {
                                bestDist = d
                                bestIdx = idx
                                grabOffset = Offset(px - down.position.x, py - down.position.y)
                            }
                        }

                        if (bestIdx !in 0..3) return@awaitEachGesture
                        down.consume()
                        activeHandleIndex = bestIdx

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                val targetScreenX = change.position.x + grabOffset.x
                                val targetScreenY = change.position.y + grabOffset.y
                                val nx = ((targetScreenX - left) / drawW).coerceIn(0f, 1f)
                                val ny = ((targetScreenY - top) / drawH).coerceIn(0f, 1f)

                                val cur = latestCorners
                                if (cur.size == 4) {
                                    val updated = cur.toMutableList()
                                    updated[bestIdx] = NormPoint(nx, ny)
                                    latestOnCornersChanged(updated)
                                }
                            }
                        } finally {
                            activeHandleIndex = -1
                        }
                    }
                }
        ) {
            // Draw fitted bitmap
            drawContext.canvas.nativeCanvas.drawBitmap(
                bitmap,
                null,
                RectF(left, top, left + drawW, top + drawH),
                imagePaint
            )

            val pts = corners.map { Offset(left + it.x * drawW, top + it.y * drawH) }
            if (pts.size == 4) {
                val quadPath = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                drawPath(quadPath, color = CyanSoft.copy(alpha = 0.14f))
                drawPath(quadPath, color = CyanSoft, style = Stroke(width = 4.5f))

                // Subtle edge midpoints so boundary alignment is easy to judge
                for (i in 0..3) {
                    val a = pts[i]
                    val b = pts[(i + 1) % 4]
                    val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                    drawCircle(color = CyanSoft.copy(alpha = 0.85f), radius = 5f, center = mid)
                }

                // 4 Corner handles
                pts.forEachIndexed { idx, offset ->
                    val isActive = idx == activeHandleIndex
                    val r = if (isActive) activeVisualRadiusPx else handleVisualRadiusPx
                    drawCircle(
                        color = if (isActive) ElectricCobalt else Color.White,
                        radius = r,
                        center = offset
                    )
                    drawCircle(
                        color = CyanSoft,
                        radius = r,
                        center = offset,
                        style = Stroke(width = 4.5f)
                    )
                }

                // Top-left Loupe Magnifier accurately centered on the exact corner pixel under finger
                if (activeHandleIndex in 0..3) {
                    val activeNorm = corners[activeHandleIndex]
                    val activeScreen = pts[activeHandleIndex]
                    val margin = 20f
                    // Stay top-left by default; shift to top-right only when dragging inside the top-left loupe zone
                    val occludedTopLeft = activeScreen.x < (loupeRadiusPx * 2.2f + margin) &&
                        activeScreen.y < (loupeRadiusPx * 2.2f + margin)
                    val loupeCenter = Offset(
                        x = if (occludedTopLeft) size.width - loupeRadiusPx - margin else loupeRadiusPx + margin,
                        y = loupeRadiusPx + margin
                    )

                    val cropHalfPx = (min(bitmap.width, bitmap.height) * 0.10f).coerceAtLeast(32f)
                    val zoomScale = loupeRadiusPx / cropHalfPx
                    val focusPxX = activeNorm.x * bitmap.width.toFloat()
                    val focusPxY = activeNorm.y * bitmap.height.toFloat()
                    val zoomedDst = RectF(
                        loupeCenter.x - focusPxX * zoomScale,
                        loupeCenter.y - focusPxY * zoomScale,
                        loupeCenter.x + (bitmap.width.toFloat() - focusPxX) * zoomScale,
                        loupeCenter.y + (bitmap.height.toFloat() - focusPxY) * zoomScale
                    )

                    val clipPath = android.graphics.Path().apply {
                        addCircle(loupeCenter.x, loupeCenter.y, loupeRadiusPx, android.graphics.Path.Direction.CW)
                    }
                    drawContext.canvas.nativeCanvas.save()
                    drawContext.canvas.nativeCanvas.clipPath(clipPath)
                    drawContext.canvas.nativeCanvas.drawColor(android.graphics.Color.rgb(11, 17, 32))
                    drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null, zoomedDst, imagePaint)
                    drawContext.canvas.nativeCanvas.restore()

                    drawCircle(color = Color.White, radius = loupeRadiusPx + 2f, center = loupeCenter, style = Stroke(width = 6f))
                    drawCircle(color = CyanSoft, radius = loupeRadiusPx, center = loupeCenter, style = Stroke(width = 4f))
                    // Precision crosshair at exact corner point
                    drawLine(
                        CyanSoft,
                        Offset(loupeCenter.x - 18f, loupeCenter.y),
                        Offset(loupeCenter.x + 18f, loupeCenter.y),
                        strokeWidth = 3f
                    )
                    drawLine(
                        CyanSoft,
                        Offset(loupeCenter.x, loupeCenter.y - 18f),
                        Offset(loupeCenter.x, loupeCenter.y + 18f),
                        strokeWidth = 3f
                    )
                    drawCircle(color = ElectricCobalt, radius = 4f, center = loupeCenter)
                }
            }
        }
    }
}
