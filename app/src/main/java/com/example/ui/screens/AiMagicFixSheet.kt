package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.imaging.ImageProcessor
import com.example.ui.AiFixUiState
import com.example.ui.theme.SyncedEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val AI_FIX_PRESETS = listOf(
    "Straighten & Clean Shadows",
    "Fix Spelling & Format",
    "Enhance Readability"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiMagicFixSheet(
    pageIndexLabel: String,
    aiFixState: AiFixUiState,
    onRunFix: (String) -> Unit,
    onApproveSave: (editedText: String?) -> Unit,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var promptInput by remember { mutableStateOf("") }
    var showAfterPreview by remember(aiFixState) { mutableStateOf(true) }
    var editedFixedText by remember(aiFixState) {
        mutableStateOf(
            if (aiFixState is AiFixUiState.Ready) aiFixState.afterText.orEmpty() else ""
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Magic Fix • $pageIndexLabel",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Ask in Bengali or English to straighten, clean, sharpen, or fix text",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_ai_fix_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close AI Fix")
                }
            }

            // Quick preset chips
            Text(
                text = "Quick Presets",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AI_FIX_PRESETS.forEachIndexed { idx, preset ->
                    AssistChip(
                        onClick = {
                            if (aiFixState !is AiFixUiState.Loading) {
                                promptInput = preset
                                onRunFix(preset)
                            }
                        },
                        enabled = aiFixState !is AiFixUiState.Loading,
                        label = { Text(preset) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("ai_fix_preset_$idx")
                    )
                }
            }

            // Custom bilingual instruction input
            OutlinedTextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                enabled = aiFixState !is AiFixUiState.Loading,
                minLines = 2,
                maxLines = 4,
                label = { Text("Custom Instruction (বাংলা / English)") },
                placeholder = {
                    Text("e.g. বাঁকা ডকুমেন্ট সোজা ও পরিষ্কার করো or Fix crooked layout")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_fix_prompt_input")
            )

            Button(
                onClick = { onRunFix(promptInput) },
                enabled = aiFixState !is AiFixUiState.Loading && promptInput.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("run_ai_fix_button")
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (aiFixState is AiFixUiState.Ready) "Re-run AI Fix" else "Apply AI Fix")
            }

            when (aiFixState) {
                AiFixUiState.Idle -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Tap a preset above or describe any fix you want. You will see a Before / After preview before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                is AiFixUiState.Loading -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 22.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Fixing document with AI...",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = aiFixState.instruction,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is AiFixUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = aiFixState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (promptInput.isNotBlank()) onRunFix(promptInput)
                                },
                                enabled = promptInput.isNotBlank()
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                is AiFixUiState.Ready -> {
                    // Explanation summary
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = aiFixState.explanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    // Before / After Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_fix_before_after_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Compare,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        FilterChip(
                            selected = showAfterPreview,
                            onClick = { showAfterPreview = true },
                            label = { Text("After (Fixed)") },
                            leadingIcon = if (showAfterPreview) {
                                { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.testTag("ai_fix_toggle_after")
                        )
                        FilterChip(
                            selected = !showAfterPreview,
                            onClick = { showAfterPreview = false },
                            label = { Text("Before (Original)") },
                            leadingIcon = if (!showAfterPreview) {
                                { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.testTag("ai_fix_toggle_before")
                        )
                    }

                    // Image Preview comparison (when visual enhancements were generated)
                    if (aiFixState.previewImagePath != null) {
                        AiFixBeforeAfterImagePreview(
                            beforePath = aiFixState.originalImagePath,
                            afterPath = aiFixState.previewImagePath,
                            showAfter = showAfterPreview
                        )
                    }

                    // Text fix comparison / editor (when text cleanup/spelling/formatting was generated)
                    if (aiFixState.afterText != null) {
                        if (showAfterPreview) {
                            OutlinedTextField(
                                value = editedFixedText,
                                onValueChange = { editedFixedText = it },
                                label = { Text("AI Cleaned & Formatted Text (Editable)") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 130.dp, max = 230.dp)
                                    .testTag("ai_fix_after_text_field")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(onClick = { onCopyText(editedFixedText) }) {
                                    Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy Fixed Text")
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Original Extracted Text",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = aiFixState.beforeText.ifBlank { "(No OCR text was saved on this page yet)" },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }

                    // Approve & Save / Discard bar
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !aiFixState.isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("discard_ai_fix_button")
                        ) {
                            Text("Discard")
                        }
                        Button(
                            onClick = {
                                onApproveSave(if (aiFixState.afterText != null) editedFixedText else null)
                            },
                            enabled = !aiFixState.isSaving &&
                                (aiFixState.previewImagePath != null || aiFixState.afterText != null),
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("approve_ai_fix_button")
                        ) {
                            if (aiFixState.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (aiFixState.isSaving) "Saving..." else "Save Fixed Page")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AiFixBeforeAfterImagePreview(
    beforePath: String,
    afterPath: String,
    showAfter: Boolean
) {
    var beforeBitmap by remember(beforePath) { mutableStateOf<Bitmap?>(null) }
    var afterBitmap by remember(afterPath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(beforePath, afterPath) {
        withContext(Dispatchers.IO) {
            beforeBitmap = ImageProcessor.decodeSampledBitmap(beforePath, 1200)
            afterBitmap = ImageProcessor.decodeSampledBitmap(afterPath, 1200)
        }
    }

    val activeBitmap = if (showAfter) afterBitmap else beforeBitmap

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(14.dp)
            ),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 2.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (activeBitmap != null) {
                Image(
                    bitmap = activeBitmap.asImageBitmap(),
                    contentDescription = if (showAfter) "AI Fixed page preview" else "Original page preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = if (showAfter) SyncedEmerald else MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
            ) {
                Text(
                    text = if (showAfter) "AFTER • AI FIXED" else "BEFORE • ORIGINAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
