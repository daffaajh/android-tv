package com.anyfilm.app.ui.components

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.anyfilm.app.AnyFilmApp
import com.anyfilm.app.data.backend.deviceSupportsTv
import kotlin.math.roundToInt

private const val TV_HARD_MAX_DIMENSION = 720
private const val PHONE_HARD_MAX_DIMENSION = 1080
private const val TV_OR_LOW_RAM_CACHE_CAP_BYTES = 24L * 1024L * 1024L
private const val PHONE_CACHE_CAP_BYTES = 48L * 1024L * 1024L
private const val MIN_CACHE_BUDGET_BYTES = 8L * 1024L * 1024L

internal actual fun imageCacheBudgetBytes(): Long {
    val app = AnyFilmApp.app
    val am = runCatching {
        app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    }.getOrNull()
    val isLowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
    val isTv = runCatching { deviceSupportsTv() }.getOrDefault(false)
    val heapBytes = runCatching {
        val memClassBytes = (am?.memoryClass ?: 0).toLong() * 1024L * 1024L
        val runtimeMax = Runtime.getRuntime().maxMemory()
        if (memClassBytes > 0L) minOf(memClassBytes, runtimeMax) else runtimeMax
    }.getOrDefault(128L * 1024L * 1024L)
    val tenthOfHeap = heapBytes / 10L
    val capBytes = if (isLowRam || isTv) TV_OR_LOW_RAM_CACHE_CAP_BYTES else PHONE_CACHE_CAP_BYTES
    return tenthOfHeap.coerceIn(MIN_CACHE_BUDGET_BYTES, capBytes)
}

internal actual fun ImageBitmap.estimatedAllocationBytes(): Long {
    val androidBitmap = runCatching { asAndroidBitmap() }.getOrNull()
    if (androidBitmap != null) {
        return androidBitmap.allocationByteCount.toLong().coerceAtLeast(0L)
    }
    return width.toLong().coerceAtLeast(0L) * height.toLong().coerceAtLeast(0L) * 4L
}

/**
 * Returns true when the encoded image is known to be opaque (JPEG or non-alpha
 * WebP), so decoding into [Bitmap.Config.RGB_565] halves bitmap RAM usage with
 * no visual loss.
 */
private fun isOpaqueEncodedImage(mimeType: String?, bytes: ByteArray): Boolean {
    return when (mimeType?.lowercase()) {
        "image/jpeg", "image/jpg" -> true
        "image/webp" -> {
            if (bytes.size < 21) return false
            // RIFF....WEBP followed by chunk FourCC at bytes 12..15.
            val c0 = bytes[12].toInt().toChar()
            val c1 = bytes[13].toInt().toChar()
            val c2 = bytes[14].toInt().toChar()
            val c3 = bytes[15].toInt().toChar()
            when ("$c0$c1$c2$c3") {
                "VP8 " -> true // Lossy WebP without alpha.
                "VP8X" -> (bytes[20].toInt() and 0x10) == 0 // Extended WebP: bit 4 = alpha flag.
                else -> false
            }
        }
        else -> false
    }
}

/**
 * Decodes [bytes] with BitmapFactory and shrinks the bitmap so its longest
 * side is at most the cap computed by [imageDimensionCap] (never upscaling).
 * Uses power-of-two `inSampleSize` to bound peak memory before decoding,
 * `RGB_565` for opaque JPEG/WebP posters to halve RAM usage, and filters the
 * remaining scale difference.
 */
actual fun decodeImage(bytes: ByteArray, maxDimension: Int): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        if (sourceWidth <= 0 || sourceHeight <= 0) return null

        val isTv = runCatching { deviceSupportsTv() }.getOrDefault(false)
        val hardCap = if (isTv) TV_HARD_MAX_DIMENSION else PHONE_HARD_MAX_DIMENSION
        val cap = imageDimensionCap(sourceWidth, sourceHeight, minOf(maxDimension, hardCap))
        // Largest power-of-two sample whose result still covers the cap.
        var sample = 1
        while (maxOf(sourceWidth / (sample * 2), sourceHeight / (sample * 2)) >= cap) {
            sample *= 2
        }
        val preferredConfig = if (isOpaqueEncodedImage(bounds.outMimeType, bytes)) {
            Bitmap.Config.RGB_565
        } else {
            Bitmap.Config.ARGB_8888
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = preferredConfig
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val longestSide = maxOf(decoded.width, decoded.height)
        val result = if (longestSide > cap) {
            val scale = cap.toFloat() / longestSide
            val width = (decoded.width * scale).roundToInt().coerceAtLeast(1)
            val height = (decoded.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
            if (scaled !== decoded) decoded.recycle()
            scaled
        } else {
            decoded
        }
        result.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}
