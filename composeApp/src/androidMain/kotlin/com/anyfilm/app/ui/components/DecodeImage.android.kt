package com.anyfilm.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt

/**
 * Decodes [bytes] with BitmapFactory and shrinks the bitmap so its longest
 * side is at most the cap computed by [imageDimensionCap] (never upscaling).
 * Uses power-of-two `inSampleSize` to bound peak memory before decoding and
 * filters the remaining scale difference.
 */
actual fun decodeImage(bytes: ByteArray, maxDimension: Int): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        if (sourceWidth <= 0 || sourceHeight <= 0) return null

        val cap = imageDimensionCap(sourceWidth, sourceHeight, maxDimension)
        // Largest power-of-two sample whose result still covers the cap.
        var sample = 1
        while (maxOf(sourceWidth / (sample * 2), sourceHeight / (sample * 2)) >= cap) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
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
