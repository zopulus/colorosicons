package io.github.zopulus.cosicons.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Crash-proof software `ARGB_8888` bitmap & drawable helpers protecting the icon pipeline against:
 * - `Bitmap.Config.HARDWARE` bitmaps drawn onto software [Canvas] or accessed via `getPixels`
 * - `Bitmap.Config.ALPHA_8` / `RGBA_F16` / `RGB_565` bitmaps where `Bitmap.copy(ARGB_8888, false)` returns `null`
 * - Oversized 4K/8K/12K images or corrupt/0-byte streams that would otherwise throw [OutOfMemoryError] or [IllegalArgumentException]
 * - Concurrent thread mutation or exceptions thrown inside malformed third-party APK [Drawable.draw] implementations
 */
object SafeBitmaps {

    private val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun ensureSoftwareArgb(src: Bitmap, recycleInputIfConverted: Boolean = false): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        if (src.config == Bitmap.Config.ARGB_8888) {
            return src
        }
        if (src.config == Bitmap.Config.HARDWARE) {
            val sw = runCatching { src.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            if (sw != null) {
                if (recycleInputIfConverted && sw !== src) runCatching { src.recycle() }
                return sw
            }
            return Bitmap.createBitmap(src.width.coerceAtLeast(1), src.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        runCatching { Canvas(out).drawBitmap(src, 0f, 0f, null) }
        if (recycleInputIfConverted && out !== src) {
            runCatching { src.recycle() }
        }
        return out
    }

    /**
     * Always allocates and returns a **distinct** software `ARGB_8888` copy of [src] (never returns `null` and never aliases [src]).
     */
    fun copySoftwareArgb(src: Bitmap): Bitmap {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        if (src.config == Bitmap.Config.HARDWARE) {
            val copied = runCatching { src.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            if (copied != null && copied !== src) return copied
        }
        if (src.config == Bitmap.Config.ARGB_8888) {
            val copied = runCatching { src.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            if (copied != null && copied !== src) return copied
        }
        val sw = ensureSoftwareArgb(src, recycleInputIfConverted = false)
        return try {
            Bitmap.createBitmap(sw.width, sw.height, Bitmap.Config.ARGB_8888).also { out ->
                Canvas(out).drawBitmap(sw, 0f, 0f, null)
            }
        } finally {
            if (sw !== src) runCatching { sw.recycle() }
        }
    }

    fun decodeFile(file: File, maxEdge: Int = 2048): Bitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = buildSampledOptions(bounds.outWidth, bounds.outHeight, maxEdge)
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            normalizeDecoded(raw, maxEdge)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeByteArray(bytes: ByteArray, maxEdge: Int = 2048): Bitmap? {
        if (bytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = buildSampledOptions(bounds.outWidth, bounds.outHeight, maxEdge)
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            normalizeDecoded(raw, maxEdge)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeStream(openStream: () -> InputStream?, maxEdge: Int = 2048): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = buildSampledOptions(bounds.outWidth, bounds.outHeight, maxEdge)
            val raw = openStream()?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            normalizeDecoded(raw, maxEdge)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildSampledOptions(outW: Int, outH: Int, maxEdge: Int): BitmapFactory.Options {
        var sample = 1
        val maxDim = max(outW, outH)
        while (maxDim / sample > maxEdge * 2) {
            sample *= 2
        }
        return BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    }

    private fun normalizeDecoded(raw: Bitmap, maxEdge: Int): Bitmap? {
        if (raw.width <= 0 || raw.height <= 0) {
            runCatching { raw.recycle() }
            return null
        }
        val sw = ensureSoftwareArgb(raw, recycleInputIfConverted = true)
        val longest = max(sw.width, sw.height)
        if (longest <= maxEdge) return sw
        val sc = maxEdge.toFloat() / longest.toFloat()
        val nw = (sw.width * sc).roundToInt().coerceAtLeast(1)
        val nh = (sw.height * sc).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(sw, nw, nh, true)
        if (scaled !== sw) runCatching { sw.recycle() }
        return ensureSoftwareArgb(scaled, recycleInputIfConverted = true)
    }

    /**
     * Safely draws [drawable] onto software [canvas] at `[left, top, right, bottom]`, isolating shared
     * `ConstantState` instances across threads and transparently converting any `Config.HARDWARE`
     * [BitmapDrawable] layers so software rendering never throws.
     */
    fun drawDrawable(
        canvas: Canvas,
        drawable: Drawable?,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        if (drawable == null || right <= left || bottom <= top) return
        try {
            if (drawable is BitmapDrawable) {
                val bmp = drawable.bitmap ?: return
                if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return
                val sw = ensureSoftwareArgb(bmp, recycleInputIfConverted = false)
                try {
                    canvas.drawBitmap(
                        sw,
                        null,
                        RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()),
                        filterPaint,
                    )
                } finally {
                    if (sw !== bmp) runCatching { sw.recycle() }
                }
                return
            }
            val isolated = runCatching { drawable.constantState?.newDrawable()?.mutate() }.getOrNull()
                ?: runCatching { drawable.mutate() }.getOrDefault(drawable)
            isolated.setBounds(left, top, right, bottom)
            try {
                isolated.draw(canvas)
            } catch (_: IllegalArgumentException) {
                // Fallback if a composite Drawable wraps a Config.HARDWARE BitmapDrawable child
                drawCompositeHardwareFallback(canvas, isolated, left, top, right, bottom)
            }
        } catch (_: OutOfMemoryError) {
            System.gc()
        } catch (_: Throwable) {
            // Ignore malformed third-party APK drawables rather than crashing the scanner/composer
        }
    }

    private fun drawCompositeHardwareFallback(
        canvas: Canvas,
        d: Drawable,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        when (d) {
            is AdaptiveIconDrawable -> {
                drawDrawable(canvas, d.background, left, top, right, bottom)
                drawDrawable(canvas, d.foreground, left, top, right, bottom)
            }
            is LayerDrawable -> {
                for (i in 0 until d.numberOfLayers) {
                    drawDrawable(canvas, d.getDrawable(i), left, top, right, bottom)
                }
            }
            is DrawableWrapper -> {
                drawDrawable(canvas, d.drawable, left, top, right, bottom)
            }
        }
    }

    fun renderDrawable(drawable: Drawable, size: Int): Bitmap {
        val safeSize = size.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        drawDrawable(Canvas(bmp), drawable, 0, 0, safeSize, safeSize)
        return bmp
    }
}
