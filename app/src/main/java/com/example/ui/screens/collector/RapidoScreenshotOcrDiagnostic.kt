package com.example.ui.screens.collector

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.RapidoScreenshotTitleParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Debug-only manual image test. It is not connected to AccessibilityService or ride actions. */
@Composable
internal fun RapidoScreenshotOcrDiagnosticCard() {
    val context = LocalContext.current
    var isProcessing by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<RapidoScreenshotTitleParser.Outcome?>(null) }

    val recognizer = remember {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    DisposableEffect(recognizer) {
        onDispose { recognizer.close() }
    }

    val screenshotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) {
            isProcessing = false
        } else {
            isProcessing = true
            outcome = null
            val inputImage = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
            if (inputImage == null) {
                outcome = RapidoScreenshotTitleParser.Outcome("BLOCKED_IMAGE_UNREADABLE")
                isProcessing = false
            } else {
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        // Keep only line text and geometry in memory; never persist/log the OCR transcript.
                        val lines = visionText.textBlocks
                            .flatMap { block -> block.lines }
                            .mapNotNull { line ->
                                val bounds = line.boundingBox ?: return@mapNotNull null
                                RapidoScreenshotTitleParser.OcrLine(
                                    text = line.text,
                                    top = bounds.top,
                                    bottom = bounds.bottom,
                                    left = bounds.left
                                )
                            }
                        outcome = RapidoScreenshotTitleParser.parse(lines)
                        isProcessing = false
                    }
                    .addOnFailureListener {
                        // Do not log exception details or any source image/text content.
                        outcome = RapidoScreenshotTitleParser.Outcome("BLOCKED_OCR_FAILED")
                        isProcessing = false
                    }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "MANUAL SCREENSHOT + TOP CARD OCR TEST",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "Choose a Rapido Orders screenshot, even when several cards are visible. The test reads only the two highest distance rows as the top order card and ignores cards below it. If the top card boundary is unclear, it returns BLOCKED.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Within the top card, upper title = Pickup • lower title = Drop. Test only: it does not add Monthly Areas, save the screenshot, or connect to the live ride-action path.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { screenshotPicker.launch("image/*") },
                    enabled = !isProcessing
                ) {
                    Text(if (isProcessing) "Reading…" else "Choose Screenshot")
                }
                OutlinedButton(
                    onClick = { outcome = null },
                    enabled = !isProcessing && outcome != null
                ) {
                    Text("Clear")
                }
            }
            outcome?.let { result ->
                Text(
                    result.status,
                    fontWeight = FontWeight.SemiBold,
                    color = if (result.isSuccess) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
                if (result.isSuccess) {
                    Text("Top card • Pickup", fontWeight = FontWeight.Bold)
                    Text(result.pickupTitle.orEmpty())
                    Text("Top card • Drop", fontWeight = FontWeight.Bold)
                    Text(result.dropTitle.orEmpty())
                } else {
                    Text(
                        "No locality will be saved. The top card could not be separated confidently; use a clearer screenshot and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
