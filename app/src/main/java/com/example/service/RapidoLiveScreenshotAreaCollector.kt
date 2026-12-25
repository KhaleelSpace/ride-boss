package com.example.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import com.example.model.RapidoScreenshotTitleParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Read-only live OCR for Rapido's visible top order card.
 *
 * The screenshot and OCR result remain in memory only. The parser returns only the two
 * locality-shaped title candidates; raw OCR text, customer details and image bytes are never
 * written to disk or logged.
 */
internal class RapidoLiveScreenshotAreaCollector : Closeable {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun captureTopCard(
        service: AccessibilityService,
        rapidoWindowId: Int
    ): RapidoScreenshotTitleParser.Outcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return RapidoScreenshotTitleParser.Outcome("BLOCKED_SCREENSHOT_API_UNAVAILABLE")
        }

        val screenshot = requestScreenshot(service, rapidoWindowId)
            ?: return RapidoScreenshotTitleParser.Outcome("BLOCKED_SCREENSHOT_FAILED")

        return try {
            withContext(Dispatchers.Default) {
                val hardwareBuffer = screenshot.hardwareBuffer
                val hardwareBitmap = try {
                    Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshot.colorSpace)
                } catch (_: Exception) {
                    null
                }

                if (hardwareBitmap == null) {
                    hardwareBuffer.close()
                    return@withContext RapidoScreenshotTitleParser.Outcome("BLOCKED_BITMAP_UNAVAILABLE")
                }

                val bitmap = try {
                    hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
                } catch (_: Exception) {
                    null
                } finally {
                    hardwareBitmap.recycle()
                    hardwareBuffer.close()
                }

                if (bitmap == null) {
                    return@withContext RapidoScreenshotTitleParser.Outcome("BLOCKED_BITMAP_UNAVAILABLE")
                }

                try {
                    val recognized = recognize(bitmap)
                    val lines = recognized.textBlocks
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
                    RapidoScreenshotTitleParser.parse(lines)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Do not log exception details or any screenshot/OCR content.
                    RapidoScreenshotTitleParser.Outcome("BLOCKED_OCR_FAILED")
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RapidoScreenshotTitleParser.Outcome("BLOCKED_SCREENSHOT_FAILED")
        }
    }

    private suspend fun requestScreenshot(
        service: AccessibilityService,
        rapidoWindowId: Int
    ): AccessibilityService.ScreenshotResult? {
        return withContext(Dispatchers.Main.immediate) {
            withTimeoutOrNull(SCREENSHOT_CALLBACK_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    val callback = object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            if (continuation.isActive) {
                                continuation.resume(screenshot)
                            } else {
                                runCatching { screenshot.hardwareBuffer.close() }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    }

                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            // API 34+: capture the Rapido window without Ride Boss overlay pixels.
                            service.takeScreenshotOfWindow(
                                rapidoWindowId,
                                service.mainExecutor,
                                callback
                            )
                        } else {
                            // API 30-33: capture the display. The parser still fails closed if
                            // an overlay or another visible element makes the top-card pair unclear.
                            service.takeScreenshot(
                                Display.DEFAULT_DISPLAY,
                                service.mainExecutor,
                                callback
                            )
                        }
                    } catch (_: Exception) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            }
        }
    }

    private suspend fun recognize(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { continuation ->
            try {
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { text ->
                        if (continuation.isActive) continuation.resume(text)
                    }
                    .addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            } catch (error: Exception) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }

    override fun close() {
        recognizer.close()
    }

    private companion object {
        const val SCREENSHOT_CALLBACK_TIMEOUT_MS = 4_000L
    }
}
