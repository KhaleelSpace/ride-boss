package com.example.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.os.Build
import android.view.Display
import com.example.model.UberLiveOffer
import com.example.model.UberScreenshotOcrLine
import com.example.model.UberScreenshotOcrParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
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
 * Read-only screenshot/OCR observer for the exact Uber Driver accessibility window.
 * The caller decides whether an offer is valid and when its bitmap may be persisted.
 */
internal class UberLiveScreenshotObserver : Closeable {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    data class Captured(val bitmap: Bitmap, val offer: UberLiveOffer?)

    suspend fun capture(
        service: AccessibilityService,
        uberWindowId: Int
    ): Captured? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val screenshot = requestScreenshot(service, uberWindowId) ?: return null
        val bitmap = toSoftwareBitmap(screenshot) ?: return null
        val offer = try {
            withContext(Dispatchers.Default) {
                val recognized = recognize(bitmap)
                val lines = recognized.textBlocks
                    .flatMap { block -> block.lines }
                    .mapNotNull { line ->
                        val bounds = line.boundingBox ?: return@mapNotNull null
                        UberScreenshotOcrLine(
                            text = line.text,
                            top = bounds.top,
                            bottom = bounds.bottom,
                            left = bounds.left
                        )
                    }
                UberScreenshotOcrParser.parse(lines)
            }
        } catch (cancelled: CancellationException) {
            bitmap.recycle()
            throw cancelled
        } catch (_: Exception) {
            // Never log or persist raw OCR text or customer address fragments.
            null
        }
        return Captured(bitmap, offer)
    }

    private suspend fun requestScreenshot(
        service: AccessibilityService,
        uberWindowId: Int
    ): AccessibilityService.ScreenshotResult? = withContext(Dispatchers.Main.immediate) {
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
                        // Android 14+: capture Uber's window only, excluding Ride Boss overlay pixels.
                        service.takeScreenshotOfWindow(uberWindowId, service.mainExecutor, callback)
                    } else {
                        // Android 11-13 fallback. The service calls this only after verifying Uber's root.
                        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, callback)
                    }
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    private fun toSoftwareBitmap(screenshot: AccessibilityService.ScreenshotResult): Bitmap? {
        val hardwareBuffer = screenshot.hardwareBuffer
        val hardwareBitmap = try {
            val colorSpace = screenshot.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB)
            Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
        } catch (_: Exception) {
            null
        }
        if (hardwareBitmap == null) {
            runCatching { hardwareBuffer.close() }
            return null
        }
        return try {
            hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { hardwareBitmap.recycle() }
            runCatching { hardwareBuffer.close() }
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