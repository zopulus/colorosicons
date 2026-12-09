package io.github.zopulus.cosicons.core

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import android.util.Size
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Crash-proof software `ARGB_8888` bitmap & drawable helpers protecting the icon pipeline against:
 * - `Bitmap.Config.HARDWARE` bitmaps drawn onto software [Canvas] or accessed via `getPixels`
 * - `Bitmap.Config.ALPHA_8` / `RGBA_F16` / `RGB_565` bitmaps where `Bitmap.copy(ARGB_8888, false)` returns `null`
 * - Oversized 4K/8K/12K/200MP images, HEIC/HEIF/AVIF/ProXDR containers, `.svg`/`.svgz` vectors, and one-shot pipe `Uri`s
 * - Concurrent thread mutation or exceptions thrown inside malformed third-party APK [Drawable.draw] implementations
 */
object SafeBitmaps {

    private const val MAX_IN_MEMORY_IMAGE_BYTES = 32 * 1024 * 1024
    private const val MAX_IN_MEMORY_SVG_BYTES = 16 * 1024 * 1024

    internal val SVG_NEEDS_CHROMIUM_REGEX = Regex(
        """<\s*(?:mask|text|tspan|filter|feDropShadow|foreignObject)\b|mask\s*=|paint-order|rgba\s*\(|hsla?\s*\(|var\s*\(""",
        RegexOption.IGNORE_CASE,
    )
    private val SVG_SCRIPT_TAG_REGEX = Regex("""<script\b[^>]*>[\s\S]*?</script>""", RegexOption.IGNORE_CASE)
    private val SVG_OPEN_TAG_FALLBACK_REGEX = Regex("""<svg\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SVG_VIEWBOX_ATTR_REGEX = Regex(
        """\bviewBox\s*=\s*["']\s*[-+]?\d*\.?\d+(?:e[-+]?\d+)?[\s,]+[-+]?\d*\.?\d+(?:e[-+]?\d+)?[\s,]+([-+]?\d*\.?\d+(?:e[-+]?\d+)?)[\s,]+([-+]?\d*\.?\d+(?:e[-+]?\d+)?)\s*["']""",
        RegexOption.IGNORE_CASE,
    )
    private val SVG_WIDTH_ATTR_REGEX = Regex("""\bwidth\s*=\s*["']\s*(\d+(?:\.\d+)?)\s*(?:px)?\s*["']""", RegexOption.IGNORE_CASE)
    private val SVG_HEIGHT_ATTR_REGEX = Regex("""\bheight\s*=\s*["']\s*(\d+(?:\.\d+)?)\s*(?:px)?\s*["']""", RegexOption.IGNORE_CASE)

    private val filterPaintLocal = ThreadLocal.withInitial {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }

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
        val safeMax = maxEdge.coerceAtLeast(1)
        val lower = file.name.lowercase()
        if ((lower.endsWith(".svg") || lower.endsWith(".svgz")) && file.length() <= MAX_IN_MEMORY_SVG_BYTES) {
            val svgBmp = runCatching { file.inputStream().use { readBoundedBytes(it, MAX_IN_MEMORY_SVG_BYTES) } }
                .getOrNull()
                ?.let { extractSvgText(it) }
                ?.let { decodeSvgString(it, safeMax) }
            if (svgBmp != null) return svgBmp
        }
        decodeViaImageDecoder(ImageDecoder.createSource(file), safeMax)?.let { return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                if (file.length() <= MAX_IN_MEMORY_SVG_BYTES) {
                    val svgText = file.inputStream().use { readBoundedBytes(it, MAX_IN_MEMORY_SVG_BYTES) }
                        ?.let { extractSvgText(it) }
                    if (svgText != null) return decodeSvgString(svgText, safeMax)
                }
                return null
            }
            val opts = buildSampledOptions(bounds.outWidth, bounds.outHeight, safeMax)
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            normalizeDecoded(raw, safeMax)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeByteArray(bytes: ByteArray, maxEdge: Int = 2048): Bitmap? {
        if (bytes.isEmpty()) return null
        val safeMax = maxEdge.coerceAtLeast(1)
        extractSvgText(bytes)?.let { svgText ->
            decodeSvgString(svgText, safeMax)?.let { return it }
        }
        decodeViaImageDecoder(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), safeMax)?.let { return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = buildSampledOptions(bounds.outWidth, bounds.outHeight, safeMax)
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            normalizeDecoded(raw, safeMax)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeStream(openStream: () -> InputStream?, maxEdge: Int = 2048): Bitmap? {
        val safeMax = maxEdge.coerceAtLeast(1)
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = openStream() ?: return null
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = buildSampledOptions(bounds.outWidth, bounds.outHeight, safeMax)
            val decodeInput = openStream() ?: return null
            val raw = decodeInput.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            normalizeDecoded(raw, safeMax)
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Universal [Uri] image decoder supporting:
     * - HEIC / HEIF / AVIF / 10-bit ProXDR / Ultra HDR / WebP / PNG / JPEG / GIF / BMP / ICO with EXIF rotation & sRGB color management
     * - `.svg` and `.svgz` vector graphics (fast `AndroidSVG` rasterization + sandboxed Chromium `WebView` fallback for SVG2/CSS vars/filters)
     * - One-shot pipe/clipboard/third-party `ContentProvider` streams (read in a single pass without reopening)
     * - Virtual/transcoded documents (`openTypedAssetFileDescriptor`) and RAW/DNG provider thumbnail fallback (`loadThumbnail`)
     */
    suspend fun decodeUri(context: Context, uri: Uri, maxEdge: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        val safeMax = maxEdge.coerceAtLeast(1)
        coroutineContext.ensureActive()

        if (uri.scheme.equals(ContentResolver.SCHEME_FILE, ignoreCase = true)) {
            val file = uri.path?.let(::File) ?: return@withContext null
            if (!file.isFile || file.length() <= 0L) return@withContext null
            if (file.length() <= MAX_IN_MEMORY_SVG_BYTES) {
                val probe = ByteArray(min(file.length(), 4096L).toInt())
                val read = runCatching { file.inputStream().use { it.read(probe) } }.getOrDefault(-1)
                if (read > 0 && mightBeSvgOrGzip(probe, read)) {
                    val bytes = runCatching { file.inputStream().use { readBoundedBytes(it, MAX_IN_MEMORY_SVG_BYTES) } }.getOrNull()
                    val svgText = bytes?.let(::extractSvgText)
                    if (svgText != null) {
                        CloudAiRedrawEngine.renderExternalSvgToBitmap(context, svgText, safeMax)?.let { return@withContext it }
                    }
                }
            }
            return@withContext decodeFile(file, safeMax)
        }

        val cr = context.contentResolver
        if (uri.scheme.equals(ContentResolver.SCHEME_ANDROID_RESOURCE, ignoreCase = true)) {
            return@withContext decodeViaImageDecoder(ImageDecoder.createSource(cr, uri), safeMax)
        }

        val rawMime = runCatching { cr.getType(uri)?.lowercase() }.getOrNull().orEmpty()
        val lowerName = queryDisplayName(cr, uri).lowercase()
        val lowerPath = uri.lastPathSegment?.lowercase().orEmpty()
        val hintedSvg = rawMime.contains("svg") ||
            lowerName.endsWith(".svg") ||
            lowerName.endsWith(".svgz") ||
            lowerPath.endsWith(".svg") ||
            lowerPath.endsWith(".svgz")

        if (hintedSvg) {
            val bytes = runCatching {
                openUriInputStream(cr, uri)?.use { readBoundedBytes(it, MAX_IN_MEMORY_IMAGE_BYTES) }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                extractSvgText(bytes)?.let { svgText ->
                    CloudAiRedrawEngine.renderExternalSvgToBitmap(context, svgText, safeMax)?.let { return@withContext it }
                }
                decodeByteArray(bytes, safeMax)?.let { return@withContext it }
            }
        }

        coroutineContext.ensureActive()
        val afd = openUriAssetFileDescriptor(cr, uri)
        val regularFileSize = getRegularSeekableFileSize(afd)

        if (regularFileSize <= 0L) {
            // Non-seekable pipe / socket / virtual stream: read ONCE into memory so one-shot URIs are never reopened.
            val stream = if (afd != null) {
                runCatching { afd.createInputStream() }.onFailure { runCatching { afd.close() } }.getOrNull()
            } else {
                openUriInputStream(cr, uri)
            }
            val bytes = runCatching {
                stream?.use { readBoundedBytes(it, MAX_IN_MEMORY_IMAGE_BYTES) }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                extractSvgText(bytes)?.let { svgText ->
                    CloudAiRedrawEngine.renderExternalSvgToBitmap(context, svgText, safeMax)?.let { return@withContext it }
                }
                decodeByteArray(bytes, safeMax)?.let { return@withContext it }
            }
        } else {
            // Seekable regular file: sniff a tiny 4KB header for unlabeled SVG/SVGZ, then stream-downsample via ImageDecoder.
            var sniffedSvgCandidate = false
            runCatching {
                afd!!.createInputStream().use { input ->
                    val probe = ByteArray(min(regularFileSize, 4096L).toInt())
                    var offset = 0
                    while (offset < probe.size) {
                        val r = input.read(probe, offset, probe.size - offset)
                        if (r <= 0) break
                        offset += r
                    }
                    if (offset > 0 && regularFileSize <= MAX_IN_MEMORY_SVG_BYTES && mightBeSvgOrGzip(probe, offset)) {
                        sniffedSvgCandidate = true
                    }
                }
            }.onFailure {
                runCatching { afd?.close() }
            }

            if (sniffedSvgCandidate) {
                val svgText = runCatching {
                    openUriInputStream(cr, uri)?.use { readBoundedBytes(it, MAX_IN_MEMORY_SVG_BYTES) }
                }.getOrNull()?.let(::extractSvgText)
                if (svgText != null) {
                    CloudAiRedrawEngine.renderExternalSvgToBitmap(context, svgText, safeMax)?.let { return@withContext it }
                }
            }

            coroutineContext.ensureActive()
            decodeViaImageDecoder(ImageDecoder.createSource(cr, uri), safeMax)?.let { return@withContext it }
            decodeViaImageDecoder(
                ImageDecoder.createSource {
                    openUriAssetFileDescriptor(cr, uri) ?: throw FileNotFoundException("Unable to open URI: $uri")
                },
                safeMax,
            )?.let { return@withContext it }
            decodeStream({ openUriInputStream(cr, uri) }, safeMax)?.let { return@withContext it }
        }

        coroutineContext.ensureActive()
        // Final rescue for RAW/DNG or provider-managed items where MediaStore / Gallery provides a rendered preview.
        runCatching { cr.loadThumbnail(uri, Size(safeMax, safeMax), null) }
            .getOrNull()
            ?.let { normalizeDecoded(it, safeMax) }
    }

    fun canOpenUri(context: Context, uri: Uri): Boolean {
        if (uri.scheme.equals(ContentResolver.SCHEME_FILE, ignoreCase = true)) {
            val f = uri.path?.let(::File) ?: return false
            return f.isFile && f.canRead() && f.length() > 0L
        }
        val cr = context.contentResolver
        openUriAssetFileDescriptor(cr, uri)?.let { afd ->
            runCatching { afd.close() }
            return true
        }
        openUriInputStream(cr, uri)?.let { stream ->
            runCatching { stream.close() }
            return true
        }
        return false
    }

    internal fun openUriAssetFileDescriptor(cr: ContentResolver, uri: Uri): AssetFileDescriptor? {
        runCatching { cr.openAssetFileDescriptor(uri, "r") }.getOrNull()?.let { return it }
        return runCatching { cr.openTypedAssetFileDescriptor(uri, "image/*", null) }.getOrNull()
    }

    internal fun openUriInputStream(cr: ContentResolver, uri: Uri): InputStream? {
        runCatching { cr.openInputStream(uri) }.getOrNull()?.let { return it }
        val typed = runCatching { cr.openTypedAssetFileDescriptor(uri, "image/*", null) }.getOrNull() ?: return null
        return runCatching { typed.createInputStream() }.onFailure { runCatching { typed.close() } }.getOrNull()
    }

    private fun getRegularSeekableFileSize(afd: AssetFileDescriptor?): Long {
        if (afd == null || afd.startOffset != 0L) return -1L
        return try {
            val stat = Os.fstat(afd.parcelFileDescriptor.fileDescriptor)
            if (OsConstants.S_ISREG(stat.st_mode) && stat.st_size > 0L) stat.st_size else -1L
        } catch (_: Throwable) {
            -1L
        }
    }

    private fun queryDisplayName(cr: ContentResolver, uri: Uri): String {
        return runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx).orEmpty() else ""
                } else {
                    ""
                }
            }.orEmpty()
        }.getOrDefault("")
    }

    internal fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        return try {
            val buf = ByteArrayOutputStream(min(maxBytes, 32 * 1024))
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val r = input.read(chunk)
                if (r < 0) break
                if (r == 0) continue
                total += r
                if (total > maxBytes) return null
                buf.write(chunk, 0, r)
            }
            buf.toByteArray()
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun mightBeSvgOrGzip(probe: ByteArray, length: Int = probe.size): Boolean {
        if (length < 4) return false
        if (probe[0] == 0x1F.toByte() && probe[1] == 0x8B.toByte()) return true
        val charset = detectXmlCharset(probe, length)
        val prefix = runCatching { String(probe, 0, length, charset) }.getOrNull() ?: return false
        return looksLikeSvgDocument(prefix, allowIncompleteHeader = length >= 4096)
    }

    internal fun extractSvgText(bytes: ByteArray, maxDecompressedBytes: Int = MAX_IN_MEMORY_SVG_BYTES): String? {
        if (bytes.size < 5) return null
        val raw = if (bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            runCatching {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
                    readBoundedBytes(gz, maxDecompressedBytes)
                }
            }.getOrNull() ?: return null
        } else {
            if (bytes.size > maxDecompressedBytes) return null
            bytes
        }
        if (raw.size < 5) return null
        val charset = detectXmlCharset(raw, raw.size)
        val prefixLen = min(raw.size, 16_384)
        val prefix = runCatching { String(raw, 0, prefixLen, charset) }.getOrNull() ?: return null
        if (!looksLikeSvgDocument(prefix, allowIncompleteHeader = false)) return null
        val full = runCatching { String(raw, charset) }.getOrNull() ?: return null
        return full.trimStart('\uFEFF').replace(SVG_SCRIPT_TAG_REGEX, "").trim()
    }

    private fun detectXmlCharset(bytes: ByteArray, length: Int): Charset {
        if (length >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFE && b1 == 0xFF) return Charsets.UTF_16BE
            if (b0 == 0xFF && b1 == 0xFE) return Charsets.UTF_16LE
        }
        return Charsets.UTF_8
    }

    private fun looksLikeSvgDocument(prefix: String, allowIncompleteHeader: Boolean): Boolean {
        var i = 0
        val n = prefix.length
        if (n > 0 && prefix[0] == '\uFEFF') i = 1
        var sawXmlHeaderOrComment = false
        while (i < n) {
            while (i < n && prefix[i].isWhitespace()) i++
            if (i >= n) return allowIncompleteHeader && sawXmlHeaderOrComment
            when {
                prefix.startsWith("<?", i) -> {
                    sawXmlHeaderOrComment = true
                    val end = prefix.indexOf("?>", i + 2)
                    if (end < 0) return allowIncompleteHeader
                    i = end + 2
                }
                prefix.startsWith("<!--", i) -> {
                    sawXmlHeaderOrComment = true
                    val end = prefix.indexOf("-->", i + 4)
                    if (end < 0) return allowIncompleteHeader
                    i = end + 3
                }
                prefix.startsWith("<!DOCTYPE", i, ignoreCase = true) -> {
                    sawXmlHeaderOrComment = true
                    val end = prefix.indexOf('>', i + 9)
                    if (end < 0) return allowIncompleteHeader
                    val doctype = prefix.substring(i, end + 1)
                    if (!doctype.contains("svg", ignoreCase = true)) return false
                    i = end + 1
                }
                else -> {
                    if (!prefix.startsWith("<svg", i, ignoreCase = true)) return false
                    val next = prefix.getOrNull(i + 4) ?: return allowIncompleteHeader
                    return next.isWhitespace() || next == '>' || next == '/'
                }
            }
        }
        return false
    }

    internal fun computeSvgTargetSize(svgText: String, maxEdge: Int): Pair<Int, Int> {
        val safeMax = maxEdge.coerceAtLeast(1)
        var natW = 0f
        var natH = 0f
        runCatching {
            val svg = SVG.getFromString(svgText)
            val vb = svg.documentViewBox
            val docW = svg.documentWidth
            val docH = svg.documentHeight
            if (vb != null && vb.width() > 0f && vb.height() > 0f) {
                natW = vb.width()
                natH = vb.height()
            } else if (docW > 0f && docH > 0f) {
                natW = docW
                natH = docH
            }
        }
        if (natW <= 0f || natH <= 0f) {
            val openTag = SVG_OPEN_TAG_FALLBACK_REGEX.find(svgText)?.value.orEmpty()
            val vbMatch = SVG_VIEWBOX_ATTR_REGEX.find(openTag)
            if (vbMatch != null) {
                natW = vbMatch.groupValues[1].toFloatOrNull() ?: 0f
                natH = vbMatch.groupValues[2].toFloatOrNull() ?: 0f
            }
            if (natW <= 0f || natH <= 0f) {
                natW = SVG_WIDTH_ATTR_REGEX.find(openTag)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
                natH = SVG_HEIGHT_ATTR_REGEX.find(openTag)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: 0f
            }
        }
        if (natW <= 0f || natH <= 0f || !natW.isFinite() || !natH.isFinite()) {
            return safeMax to safeMax
        }
        val longest = max(natW, natH)
        val scale = safeMax.toFloat() / longest
        val targetW = (natW * scale).roundToInt().coerceIn(1, safeMax)
        val targetH = (natH * scale).roundToInt().coerceIn(1, safeMax)
        return targetW to targetH
    }

    fun decodeSvgString(svgText: String, maxEdge: Int = 2048): Bitmap? {
        if (svgText.isBlank() || SVG_NEEDS_CHROMIUM_REGEX.containsMatchIn(svgText)) return null
        val safeMax = maxEdge.coerceAtLeast(1)
        return try {
            val svg = SVG.getFromString(svgText)
            val vb = svg.documentViewBox
            val docW = svg.documentWidth
            val docH = svg.documentHeight
            val natW: Float
            val natH: Float
            if (vb != null && vb.width() > 0f && vb.height() > 0f) {
                natW = vb.width()
                natH = vb.height()
            } else if (docW > 0f && docH > 0f) {
                natW = docW
                natH = docH
                svg.setDocumentViewBox(0f, 0f, docW, docH)
            } else {
                natW = safeMax.toFloat()
                natH = safeMax.toFloat()
                svg.setDocumentViewBox(0f, 0f, natW, natH)
            }
            val scale = safeMax.toFloat() / max(natW, natH).coerceAtLeast(1f)
            val targetW = (natW * scale).roundToInt().coerceIn(1, safeMax)
            val targetH = (natH * scale).roundToInt().coerceIn(1, safeMax)
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            svg.renderToCanvas(Canvas(bmp), RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()))
            if (hasAnyVisiblePixels(bmp)) {
                bmp
            } else {
                bmp.recycle()
                null
            }
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (_: Throwable) {
            null
        }
    }

    internal fun hasAnyVisiblePixels(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return false
        val step = max(1, min(w, h) / 128)
        val row = IntArray(w)
        var visible = 0
        var y = 0
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                if ((row[x] ushr 24) >= 8) {
                    visible++
                    if (visible >= 4) return true
                }
                x += step
            }
            y += step
        }
        return visible > 0
    }

    private fun decodeViaImageDecoder(source: ImageDecoder.Source, maxEdge: Int): Bitmap? {
        return try {
            val raw = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                decoder.setOnPartialImageListener { true }
                runCatching { decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB)) }
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (w > 0 && h > 0 && longest > maxEdge) {
                    val sc = maxEdge.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * sc).roundToInt().coerceAtLeast(1),
                        (h * sc).roundToInt().coerceAtLeast(1),
                    )
                }
            }
            normalizeDecoded(raw, maxEdge)
        } catch (e: CancellationException) {
            throw e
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
                        filterPaintLocal.get(),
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
