package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.BrandingWatermark
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.PageEntity
import com.example.data.local.SignatureEntity
import com.example.imaging.ImageProcessor
import com.example.imaging.NormPoint
import com.example.imaging.PageAnnotations
import com.example.imaging.SignatureStampAnnotation
import com.example.imaging.StrokeAnnotation
import com.example.imaging.TextBoxAnnotation
import com.example.imaging.WatermarkConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

private enum class MarkupTool {
    PEN,
    HIGHLIGHTER,
    TEXT_BOX,
    SIGNATURE,
    WATERMARK
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationEditorScreen(
    page: PageEntity,
    savedSignatures: List<SignatureEntity>,
    onSaveSignature: (name: String, bitmap: Bitmap) -> Unit,
    onDeleteSignature: (SignatureEntity) -> Unit,
    onSaveAnnotations: (PageAnnotations) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val initial = remember(page.id) { PageAnnotations.fromJson(page.annotationsJson) }
    val strokes = remember(page.id) { mutableStateListOf<StrokeAnnotation>().apply { addAll(initial.strokes) } }
    val textBoxes = remember(page.id) { mutableStateListOf<TextBoxAnnotation>().apply { addAll(initial.textBoxes) } }
    val signatureStamps = remember(page.id) { mutableStateListOf<SignatureStampAnnotation>().apply { addAll(initial.signatures) } }
    var watermark by remember(page.id) { mutableStateOf(initial.watermark) }

    var activeTool by remember { mutableStateOf(MarkupTool.PEN) }
    var selectedColor by remember { mutableLongStateOf(0xFFEF4444) }
    var strokeWidthNorm by remember { mutableFloatStateOf(0.008f) }
    var activeDrawingPoints by remember { mutableStateOf<List<NormPoint>>(emptyList()) }

    var showAddTextDialog by remember { mutableStateOf(false) }
    var showSignaturePicker by remember { mutableStateOf(false) }
    var showSignaturePad by remember { mutableStateOf(false) }
    var showWatermarkDialog by remember { mutableStateOf(false) }

    var baseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page.processedPath) {
        baseBitmap = withContext(Dispatchers.IO) {
            ImageProcessor.decodeSampledBitmap(page.processedPath, 1400)
        }
    }

    val palette = listOf(0xFFEF4444, 0xFF2563EB, 0xFF10B981, 0xFFFACC15, 0xFF0F172A, 0xFF8B5CF6)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Annotate & Markup") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
                            else if (textBoxes.isNotEmpty()) textBoxes.removeAt(textBoxes.lastIndex)
                            else if (signatureStamps.isNotEmpty()) signatureStamps.removeAt(signatureStamps.lastIndex)
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    Button(
                        onClick = {
                            onSaveAnnotations(
                                PageAnnotations(
                                    strokes = strokes.toList(),
                                    textBoxes = textBoxes.toList(),
                                    signatures = signatureStamps.toList(),
                                    watermark = watermark
                                )
                            )
                        },
                        modifier = Modifier.padding(end = 8.dp).testTag("save_annotations_button")
                    ) {
                        Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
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
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Color & thickness row for drawing
                    if (activeTool == MarkupTool.PEN || activeTool == MarkupTool.HIGHLIGHTER) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                palette.forEach { hex ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .then(
                                                if (selectedColor == hex) {
                                                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                } else Modifier
                                            )
                                            .clickable { selectedColor = hex }
                                    )
                                }
                            }
                            Slider(
                                value = strokeWidthNorm,
                                onValueChange = { strokeWidthNorm = it },
                                valueRange = 0.004f..0.032f,
                                modifier = Modifier.width(120.dp)
                            )
                        }
                    }

                    // Tool chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeTool == MarkupTool.PEN,
                            onClick = { activeTool = MarkupTool.PEN },
                            label = { Text("Draw") },
                            leadingIcon = { Icon(Icons.Default.Draw, null, Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = activeTool == MarkupTool.HIGHLIGHTER,
                            onClick = {
                                activeTool = MarkupTool.HIGHLIGHTER
                                selectedColor = 0xFFFACC15
                                strokeWidthNorm = 0.024f
                            },
                            label = { Text("Highlight") },
                            leadingIcon = { Icon(Icons.Default.BorderColor, null, Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = activeTool == MarkupTool.TEXT_BOX,
                            onClick = {
                                activeTool = MarkupTool.TEXT_BOX
                                showAddTextDialog = true
                            },
                            label = { Text("Text Box") },
                            leadingIcon = { Icon(Icons.Default.TextFields, null, Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = activeTool == MarkupTool.SIGNATURE,
                            onClick = {
                                activeTool = MarkupTool.SIGNATURE
                                showSignaturePicker = true
                            },
                            label = { Text("E-Sign") },
                            leadingIcon = { Icon(Icons.Default.Gesture, null, Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = activeTool == MarkupTool.WATERMARK,
                            onClick = {
                                activeTool = MarkupTool.WATERMARK
                                showWatermarkDialog = true
                            },
                            label = { Text("Watermark") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.BrandingWatermark, null, Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0F172A))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = baseBitmap
            if (bmp != null) {
                val availW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val availH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val left = (availW - drawW) / 2f
                val top = (availH - drawH) / 2f

                Box(modifier = Modifier.fillMaxSize()) {
                    // Base document + strokes + watermark canvas
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(activeTool, selectedColor, strokeWidthNorm, drawW, drawH, left, top) {
                                if (activeTool == MarkupTool.PEN || activeTool == MarkupTool.HIGHLIGHTER) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val nx = ((start.x - left) / drawW).coerceIn(0f, 1f)
                                            val ny = ((start.y - top) / drawH).coerceIn(0f, 1f)
                                            activeDrawingPoints = listOf(NormPoint(nx, ny))
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val nx = ((change.position.x - left) / drawW).coerceIn(0f, 1f)
                                            val ny = ((change.position.y - top) / drawH).coerceIn(0f, 1f)
                                            activeDrawingPoints = activeDrawingPoints + NormPoint(nx, ny)
                                        },
                                        onDragEnd = {
                                            if (activeDrawingPoints.size >= 2) {
                                                strokes.add(
                                                    StrokeAnnotation(
                                                        id = UUID.randomUUID().toString(),
                                                        points = activeDrawingPoints,
                                                        colorArgb = selectedColor,
                                                        strokeWidthNorm = strokeWidthNorm,
                                                        isHighlighter = activeTool == MarkupTool.HIGHLIGHTER
                                                    )
                                                )
                                            }
                                            activeDrawingPoints = emptyList()
                                        }
                                    )
                                }
                            }
                    ) {
                        val imgBmp = bmp.asImageBitmap()
                        drawImage(
                            image = imgBmp,
                            dstOffset = androidx.compose.ui.unit.IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(drawW.roundToInt(), drawH.roundToInt())
                        )

                        // Existing strokes
                        strokes.forEach { s ->
                            if (s.points.size >= 2) {
                                val path = Path().apply {
                                    s.points.forEachIndexed { i, p ->
                                        val px = left + p.x * drawW
                                        val py = top + p.y * drawH
                                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(s.colorArgb).copy(alpha = if (s.isHighlighter) 0.38f else 1f),
                                    style = Stroke(
                                        width = (s.strokeWidthNorm * drawW).coerceAtLeast(3f),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        // Active stroke preview
                        if (activeDrawingPoints.size >= 2) {
                            val path = Path().apply {
                                activeDrawingPoints.forEachIndexed { i, p ->
                                    val px = left + p.x * drawW
                                    val py = top + p.y * drawH
                                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                                }
                            }
                            drawPath(
                                path = path,
                                color = Color(selectedColor).copy(
                                    alpha = if (activeTool == MarkupTool.HIGHLIGHTER) 0.38f else 1f
                                ),
                                style = Stroke(
                                    width = (strokeWidthNorm * drawW).coerceAtLeast(3f),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    // Draggable Signature Stamps
                    signatureStamps.forEachIndexed { idx, sig ->
                        val sx = left + sig.xNorm * drawW
                        val sy = top + sig.yNorm * drawH
                        val swDp = (sig.widthNorm * drawW / 2.5f).coerceIn(80f, 220f).dp
                        val shDp = (sig.heightNorm * drawH / 2.5f).coerceIn(40f, 110f).dp
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(sx.roundToInt(), sy.roundToInt()) }
                                .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(6.dp))
                                .pointerInput(sig.id, drawW, drawH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        val cur = signatureStamps[idx]
                                        signatureStamps[idx] = cur.copy(
                                            xNorm = (cur.xNorm + drag.x / drawW).coerceIn(0f, 0.85f),
                                            yNorm = (cur.yNorm + drag.y / drawH).coerceIn(0f, 0.9f)
                                        )
                                    }
                                }
                                .padding(2.dp)
                        ) {
                            AsyncImage(
                                model = File(sig.signaturePath),
                                contentDescription = "Signature stamp",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(width = swDp, height = shDp)
                            )
                        }
                    }

                    // Draggable Text Boxes
                    textBoxes.forEachIndexed { idx, tb ->
                        val tx = left + tb.xNorm * drawW
                        val ty = top + tb.yNorm * drawH
                        Surface(
                            modifier = Modifier
                                .offset { IntOffset(tx.roundToInt(), ty.roundToInt()) }
                                .pointerInput(tb.id, drawW, drawH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        val cur = textBoxes[idx]
                                        textBoxes[idx] = cur.copy(
                                            xNorm = (cur.xNorm + drag.x / drawW).coerceIn(0f, 0.85f),
                                            yNorm = (cur.yNorm + drag.y / drawH).coerceIn(0f, 0.92f)
                                        )
                                    }
                                },
                            shape = RoundedCornerShape(6.dp),
                            color = Color.White.copy(alpha = 0.75f)
                        ) {
                            Text(
                                text = tb.text,
                                color = Color(tb.colorArgb),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Watermark overlay preview badge
                    watermark?.takeIf { it.text.isNotBlank() }?.let { wm ->
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp),
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = "Watermark: ${wm.text}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddTextDialog) {
        var boxText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddTextDialog = false },
            title = { Text("Add Text Box") },
            text = {
                OutlinedTextField(
                    value = boxText,
                    onValueChange = { boxText = it },
                    label = { Text("Text (drag on page to move)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (boxText.isNotBlank()) {
                            textBoxes.add(
                                TextBoxAnnotation(
                                    id = UUID.randomUUID().toString(),
                                    text = boxText.trim(),
                                    xNorm = 0.2f,
                                    yNorm = 0.25f,
                                    colorArgb = selectedColor,
                                    fontSizeSp = 18f
                                )
                            )
                        }
                        showAddTextDialog = false
                    }
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTextDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSignaturePicker) {
        ModalBottomSheet(onDismissRequest = { showSignaturePicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Saved E-Signatures", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = {
                        showSignaturePicker = false
                        showSignaturePad = true
                    }) {
                        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Create New")
                    }
                }
                if (savedSignatures.isEmpty()) {
                    Text(
                        "No saved signatures yet. Create one to stamp onto any document!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    savedSignatures.forEach { sig ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    signatureStamps.add(
                                        SignatureStampAnnotation(
                                            id = UUID.randomUUID().toString(),
                                            signaturePath = sig.imagePath,
                                            xNorm = 0.34f,
                                            yNorm = 0.72f,
                                            widthNorm = 0.32f,
                                            heightNorm = 0.14f
                                        )
                                    )
                                    showSignaturePicker = false
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = File(sig.imagePath),
                                    contentDescription = sig.name,
                                    modifier = Modifier
                                        .size(width = 96.dp, height = 44.dp)
                                        .background(Color.White, RoundedCornerShape(6.dp))
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(sig.name, modifier = Modifier.weight(1f))
                                IconButton(onClick = { onDeleteSignature(sig) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete signature")
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showSignaturePad) {
        SignaturePadDialog(
            onDismiss = { showSignaturePad = false },
            onSave = { name, bmp ->
                onSaveSignature(name, bmp)
                showSignaturePad = false
                showSignaturePicker = true
            }
        )
    }

    if (showWatermarkDialog) {
        var wmText by remember { mutableStateOf(watermark?.text ?: "") }
        var wmTiled by remember { mutableStateOf(watermark?.tiled ?: true) }
        var wmOpacity by remember { mutableFloatStateOf(watermark?.opacity ?: 0.25f) }

        AlertDialog(
            onDismissRequest = { showWatermarkDialog = false },
            title = { Text("Apply Watermark") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = wmText,
                        onValueChange = { wmText = it },
                        label = { Text("Watermark text (e.g. CONFIDENTIAL)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Tiled across page")
                        Switch(checked = wmTiled, onCheckedChange = { wmTiled = it })
                    }
                    Text("Opacity: ${(wmOpacity * 100).roundToInt()}%")
                    Slider(
                        value = wmOpacity,
                        onValueChange = { wmOpacity = it },
                        valueRange = 0.1f..0.65f
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    watermark = if (wmText.isBlank()) null else WatermarkConfig(
                        text = wmText.trim(),
                        colorArgb = selectedColor,
                        opacity = wmOpacity,
                        tiled = wmTiled
                    )
                    showWatermarkDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = {
                    watermark = null
                    showWatermarkDialog = false
                }) { Text("Clear") }
            }
        )
    }
}

@Composable
private fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, bitmap: Bitmap) -> Unit
) {
    var name by remember { mutableStateOf("My Signature") }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var inkColor by remember { mutableLongStateOf(0xFF0F172A) }
    var padWidth by remember { mutableFloatStateOf(720f) }
    var padHeight by remember { mutableFloatStateOf(320f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create E-Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Signature label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0xFF0F172A, 0xFF1D4ED8, 0xFF000000).forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(
                                    if (inkColor == hex) {
                                        Modifier.border(2.5.dp, Color(0xFF38BDF8), CircleShape)
                                    } else Modifier
                                )
                                .clickable { inkColor = hex }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { strokes.clear(); currentStroke = emptyList() }) {
                        Text("Clear")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { pos -> currentStroke = listOf(pos) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentStroke = currentStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (currentStroke.size >= 2) strokes.add(currentStroke)
                                        currentStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        padWidth = size.width.coerceAtLeast(1f)
                        padHeight = size.height.coerceAtLeast(1f)
                        val all = strokes + listOf(currentStroke)
                        all.forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    pts.forEachIndexed { idx, p ->
                                        if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(inkColor),
                                    style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetW = 720f
                    val targetH = 320f
                    val bmp = Bitmap.createBitmap(targetW.toInt(), targetH.toInt(), Bitmap.Config.ARGB_8888)
                    val canvas = AndroidCanvas(bmp)
                    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = inkColor.toInt()
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = 10f
                        strokeCap = AndroidPaint.Cap.ROUND
                        strokeJoin = AndroidPaint.Join.ROUND
                    }
                    strokes.forEach { pts ->
                        if (pts.size >= 2) {
                            val path = AndroidPath()
                            pts.forEachIndexed { i, p ->
                                val sx = (p.x / padWidth * targetW).coerceIn(0f, targetW)
                                val sy = (p.y / padHeight * targetH).coerceIn(0f, targetH)
                                if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                            }
                            canvas.drawPath(path, paint)
                        }
                    }
                    onSave(name, bmp)
                },
                enabled = strokes.isNotEmpty()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
