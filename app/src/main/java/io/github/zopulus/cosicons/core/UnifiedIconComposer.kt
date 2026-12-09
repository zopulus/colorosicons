package io.github.zopulus.cosicons.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class IconTargetMode(val title: String, val shortTitle: String) {
    DARK("暗色图标", "暗色"),
    ART_PLUS("ART+ 图标", "ART+"),
    MONET("莫奈图标", "莫奈"),
}

enum class CustomTileSlot(
    val label: String,
    val aspectW: Float,
    val aspectH: Float,
    val cropWidthPx: Int,
    val cropHeightPx: Int,
) {
    TILE_1X1("1×1", 1f, 1f, 704, 704),
    TILE_2X1("2×1", 2.25f, 1f, 720, 320),
    TILE_1X2("1×2", 1f, 2.25f, 320, 720),
    TILE_2X2("2×2", 1f, 1f, 704, 704),
}

data class StudioStyleConfig(
    val darkBgColor: Int = 0xFF0F0F0F.toInt(),
    val darkSafeRatio: Float = 0.72f,
    val artSafeRatio: Float = 0.72f,
    val monetSafeRatio: Float = 0.72f,
    val tintPureWhiteForegroundWithBrand: Boolean = true,
)

data class GeneratedStudioBundle(
    val nsd240: Bitmap,
    val darkPack240: Bitmap,
    val recNight240: Bitmap,
    val recNight1x2: Bitmap,
    val recNight2x1: Bitmap,
    val recNight2x2: Bitmap,
    val monochrome240: Bitmap,
    val monoViewport190: Bitmap,
    val monochrome1x2: Bitmap,
    val monochrome2x1: Bitmap,
    val monochrome2x2: Bitmap,
    val artPreview240: Bitmap,
    val recFg240: Bitmap,
    val recFg1x2: Bitmap,
    val recFg2x1: Bitmap,
    val recFg2x2: Bitmap,
    val recBg240: Bitmap,
    val recBg1x2: Bitmap,
    val recBg2x1: Bitmap,
    val recBg2x2: Bitmap,
) {
    val hasArtPlusLargeTiles: Boolean
        get() {
            val stub = UnifiedIconComposer.stubBitmap1x1
            return recFg2x2 !== stub &&
                recFg1x2 !== stub &&
                recFg2x1 !== stub &&
                recBg2x2 !== stub &&
                recBg1x2 !== stub &&
                recBg2x1 !== stub
        }

    fun allBitmaps(): List<Bitmap> = listOf(
        monoViewport190,
        nsd240, darkPack240, recNight240, recNight1x2, recNight2x1, recNight2x2,
        monochrome240, monochrome1x2, monochrome2x1, monochrome2x2,
        artPreview240,
        recFg240, recFg1x2, recFg2x1, recFg2x2,
        recBg240, recBg1x2, recBg2x1, recBg2x2,
    )

    fun recycleOwnedBitmaps(preserve: List<Bitmap> = emptyList()) {
        val stub = UnifiedIconComposer.stubBitmap1x1
        for (bmp in allBitmaps()) {
            if (bmp !== stub && !bmp.isRecycled && preserve.none { it === bmp }) {
                runCatching { bmp.recycle() }
            }
        }
    }

    companion object {
        fun slotFileNames(mode: IconTargetMode, slots: Set<CustomTileSlot>): Set<String> {
            val out = LinkedHashSet<String>()
            for (slot in slots) {
                when (mode) {
                    IconTargetMode.DARK -> when (slot) {
                        CustomTileSlot.TILE_1X1 -> { out.add("nsd.png"); out.add("rec_night.png") }
                        CustomTileSlot.TILE_1X2 -> out.add("rec_night_1x2.png")
                        CustomTileSlot.TILE_2X1 -> out.add("rec_night_2x1.png")
                        CustomTileSlot.TILE_2X2 -> out.add("rec_night_2x2.png")
                    }
                    IconTargetMode.ART_PLUS -> when (slot) {
                        CustomTileSlot.TILE_1X1 -> { out.add("recfg.png"); out.add("recbg.png") }
                        CustomTileSlot.TILE_1X2 -> { out.add("recfg_1x2.png"); out.add("recbg_1x2.png") }
                        CustomTileSlot.TILE_2X1 -> { out.add("recfg_2x1.png"); out.add("recbg_2x1.png") }
                        CustomTileSlot.TILE_2X2 -> { out.add("recfg_2x2.png"); out.add("recbg_2x2.png") }
                    }
                    IconTargetMode.MONET -> when (slot) {
                        CustomTileSlot.TILE_1X1 -> out.add("monochrome.png")
                        CustomTileSlot.TILE_1X2 -> out.add("monochrome_1x2.png")
                        CustomTileSlot.TILE_2X1 -> out.add("monochrome_2x1.png")
                        CustomTileSlot.TILE_2X2 -> out.add("monochrome_2x2.png")
                    }
                }
            }
            return out
        }
    }

    fun writeSelectedSlotsToDirectory(dir: File, mode: IconTargetMode, slots: Set<CustomTileSlot>) {
        if (slots.isEmpty() || slots.size >= CustomTileSlot.entries.size) {
            writeModeToDirectory(dir, mode)
            return
        }
        if (!dir.exists()) dir.mkdirs()
        for (slot in slots) {
            when (mode) {
                IconTargetMode.DARK -> when (slot) {
                    CustomTileSlot.TILE_1X1 -> {
                        savePng(nsd240, File(dir, "nsd.png"))
                        savePng(recNight240, File(dir, "rec_night.png"))
                    }
                    CustomTileSlot.TILE_1X2 -> savePng(recNight1x2, File(dir, "rec_night_1x2.png"))
                    CustomTileSlot.TILE_2X1 -> savePng(recNight2x1, File(dir, "rec_night_2x1.png"))
                    CustomTileSlot.TILE_2X2 -> savePng(recNight2x2, File(dir, "rec_night_2x2.png"))
                }
                IconTargetMode.ART_PLUS -> when (slot) {
                    CustomTileSlot.TILE_1X1 -> {
                        savePng(recFg240, File(dir, "recfg.png"))
                        savePng(recBg240, File(dir, "recbg.png"))
                    }
                    CustomTileSlot.TILE_1X2 -> {
                        savePng(recFg1x2, File(dir, "recfg_1x2.png"))
                        savePng(recBg1x2, File(dir, "recbg_1x2.png"))
                    }
                    CustomTileSlot.TILE_2X1 -> {
                        savePng(recFg2x1, File(dir, "recfg_2x1.png"))
                        savePng(recBg2x1, File(dir, "recbg_2x1.png"))
                    }
                    CustomTileSlot.TILE_2X2 -> {
                        savePng(recFg2x2, File(dir, "recfg_2x2.png"))
                        savePng(recBg2x2, File(dir, "recbg_2x2.png"))
                    }
                }
                IconTargetMode.MONET -> when (slot) {
                    CustomTileSlot.TILE_1X1 -> savePng(monochrome240, File(dir, "monochrome.png"))
                    CustomTileSlot.TILE_1X2 -> savePng(monochrome1x2, File(dir, "monochrome_1x2.png"))
                    CustomTileSlot.TILE_2X1 -> savePng(monochrome2x1, File(dir, "monochrome_2x1.png"))
                    CustomTileSlot.TILE_2X2 -> savePng(monochrome2x2, File(dir, "monochrome_2x2.png"))
                }
            }
        }
    }

    fun writeModeToDirectory(dir: File, mode: IconTargetMode) {
        if (!dir.exists()) dir.mkdirs()
        when (mode) {
            IconTargetMode.DARK -> {
                savePng(nsd240, File(dir, "nsd.png"))
                savePng(recNight240, File(dir, "rec_night.png"))
                savePng(recNight1x2, File(dir, "rec_night_1x2.png"))
                savePng(recNight2x1, File(dir, "rec_night_2x1.png"))
                savePng(recNight2x2, File(dir, "rec_night_2x2.png"))
            }
            IconTargetMode.ART_PLUS -> {
                savePng(recFg240, File(dir, "recfg.png"))
                savePng(recBg240, File(dir, "recbg.png"))
                savePng(recFg1x2, File(dir, "recfg_1x2.png"))
                savePng(recFg2x1, File(dir, "recfg_2x1.png"))
                savePng(recFg2x2, File(dir, "recfg_2x2.png"))
                savePng(recBg1x2, File(dir, "recbg_1x2.png"))
                savePng(recBg2x1, File(dir, "recbg_2x1.png"))
                savePng(recBg2x2, File(dir, "recbg_2x2.png"))
            }
            IconTargetMode.MONET -> {
                savePng(monochrome240, File(dir, "monochrome.png"))
                savePng(monochrome1x2, File(dir, "monochrome_1x2.png"))
                savePng(monochrome2x1, File(dir, "monochrome_2x1.png"))
                savePng(monochrome2x2, File(dir, "monochrome_2x2.png"))
            }
        }
    }

    private fun savePng(bmp: Bitmap, file: File) {
        FileOutputStream(file).buffered().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}

class PreparedIconLayers internal constructor(
    internal val fgRgba342: Bitmap,
    internal val darkOverrideFg342: Bitmap?,
    internal val darkFullBleedHarmonized342: Bitmap?,
    internal val monoAlpha432: FloatArray,
    internal val plateTopColor: Int,
    internal val plateBotColor: Int,
    internal val brandColorOrNull: Int?,
    val bottomBleed: Boolean,
    internal val leftBleed: Boolean = false,
    internal val rightBleed: Boolean = false,
    internal val topBleed: Boolean = false,
    internal val dualCornerBleed: Boolean = false,
    internal val horizSpanBleed: Boolean = false,
    val isFullBleedIllustration: Boolean,
    internal val glyphScale: Float,
    internal val detectedClutterTags: List<String> = emptyList(),
    internal val splitCenterX: Float? = null,
    internal val splitCenterY: Float? = null,
    internal val domeParams: FloatArray? = null,
    internal val darkBgOverride342: Bitmap? = null,
    internal val preserveNativeScaleCap: Boolean = false,
    internal val officialRecNight240: Bitmap? = null,
    internal val officialOpaqueDark240: Bitmap? = null,
    internal val officialRecFg240: Bitmap? = null,
    internal val officialMonochrome240: Bitmap? = null,
    internal val recBg240: Bitmap,
    internal val recBg1x2: Bitmap,
    internal val recBg2x1: Bitmap,
    internal val recBg2x2: Bitmap,
) {
    fun plateBitmaps(): List<Bitmap> = listOf(recBg240, recBg1x2, recBg2x1, recBg2x2)

    fun recycle(includePlates: Boolean = false) {
        val stub = UnifiedIconComposer.stubBitmap1x1
        if (fgRgba342 !== stub && !fgRgba342.isRecycled) fgRgba342.recycle()
        if (darkOverrideFg342 != null && darkOverrideFg342 !== stub && darkOverrideFg342 !== fgRgba342 && !darkOverrideFg342.isRecycled) {
            darkOverrideFg342.recycle()
        }
        if (darkFullBleedHarmonized342 != null && darkFullBleedHarmonized342 !== stub && darkFullBleedHarmonized342 !== fgRgba342 && !darkFullBleedHarmonized342.isRecycled) {
            darkFullBleedHarmonized342.recycle()
        }
        if (darkBgOverride342 != null && darkBgOverride342 !== stub && !darkBgOverride342.isRecycled) {
            darkBgOverride342.recycle()
        }
        officialRecNight240?.let { if (it !== stub && !it.isRecycled) it.recycle() }
        officialOpaqueDark240?.let { if (it !== stub && !it.isRecycled) it.recycle() }
        officialRecFg240?.let { if (it !== stub && !it.isRecycled) it.recycle() }
        officialMonochrome240?.let { if (it !== stub && !it.isRecycled) it.recycle() }
        if (includePlates) {
            for (b in plateBitmaps()) {
                if (b !== stub && !b.isRecycled) b.recycle()
            }
        }
    }
}

/**
 * Unified ColorOS 17 End-Side AI Composer — Engine v4.0 (591-Pair Distilled U²-Netp + Capsule Completion + Anti-Burr SDF + Squircle Rim Guard).
 */
class UnifiedIconComposer(private val segmenter: OnnxSalientSegmenter) {

    companion object {
        private const val MASTER_SIZE = 704
        private const val SIZE_432 = 432
        private const val TOTAL_432 = SIZE_432 * SIZE_432
        private const val VP_OFF = 45
        private const val VP = 342
        private const val VP_N = VP * VP

        // ColorOS 16/17 official Dark Icon (`RectangleStyle` / `rec_night`) vertical linear gradient:
        // #383838 (top) -> #151515 (bottom); legacy `NightShadowStyle` (`nsd.png`) uses flat #0F0F0F.
        const val OFFICIAL_DARK_BG_TOP: Int = 0xFF383838.toInt()
        const val OFFICIAL_DARK_BG_BOTTOM: Int = 0xFF151515.toInt()

        fun drawOfficialDarkPlate(canvas: Canvas, width: Int, height: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    height.toFloat(),
                    OFFICIAL_DARK_BG_TOP,
                    OFFICIAL_DARK_BG_BOTTOM,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }

        fun renderOfficialDarkComposite240(recNight240: Bitmap): Bitmap =
            Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also { out ->
                val c = Canvas(out)
                drawOfficialDarkPlate(c, 240, 240)
                c.drawBitmap(recNight240, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }

        internal val stubBitmap1x1: Bitmap by lazy {
            Bitmap.createBitmap(intArrayOf(0), 1, 1, Bitmap.Config.ARGB_8888)
        }

        val emptyStubBundle: GeneratedStudioBundle by lazy {
            GeneratedStudioBundle(
                nsd240 = stubBitmap1x1,
                darkPack240 = stubBitmap1x1,
                recNight240 = stubBitmap1x1,
                recNight1x2 = stubBitmap1x1,
                recNight2x1 = stubBitmap1x1,
                recNight2x2 = stubBitmap1x1,
                monochrome240 = stubBitmap1x1,
                monoViewport190 = stubBitmap1x1,
                monochrome1x2 = stubBitmap1x1,
                monochrome2x1 = stubBitmap1x1,
                monochrome2x2 = stubBitmap1x1,
                artPreview240 = stubBitmap1x1,
                recFg240 = stubBitmap1x1,
                recFg1x2 = stubBitmap1x1,
                recFg2x1 = stubBitmap1x1,
                recFg2x2 = stubBitmap1x1,
                recBg240 = stubBitmap1x1,
                recBg1x2 = stubBitmap1x1,
                recBg2x1 = stubBitmap1x1,
                recBg2x2 = stubBitmap1x1,
            )
        }

        private fun sincPi(x: Float): Float {
            val ax = abs(x)
            if (ax < 1e-5f) return 1f
            val px = (PI * x).toFloat()
            return sin(px) / px
        }

        private fun lanczos2Weight(x: Float): Float {
            val ax = abs(x)
            return if (ax >= 2f) 0f else sincPi(x) * sincPi(x * 0.5f)
        }

        fun scaleLanczos2Premultiplied(src: Bitmap, dstW: Int, dstH: Int, clampEdge: Boolean = true): Bitmap {
            val nw = max(1, dstW); val nh = max(1, dstH)
            val out = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
            drawLanczos2Premultiplied(src, out, 0f, 0f, nw.toFloat(), nh.toFloat(), clampEdge)
            return out
        }

        fun drawLanczos2Premultiplied(
            src: Bitmap,
            dst: Bitmap,
            dstLeft: Float,
            dstTop: Float,
            dstW: Float,
            dstH: Float,
            clampEdge: Boolean = false,
        ) {
            val sw = src.width; val sh = src.height
            val cw = dst.width; val ch = dst.height
            if (sw <= 0 || sh <= 0 || dstW <= 0.5f || dstH <= 0.5f) return

            val pad = if (clampEdge) 0 else 2
            val ix0 = floor(dstLeft - pad).toInt().coerceIn(0, cw - 1)
            val ix1 = ceil(dstLeft + dstW + pad).toInt().coerceIn(0, cw)
            val iy0 = floor(dstTop - pad).toInt().coerceIn(0, ch - 1)
            val iy1 = ceil(dstTop + dstH + pad).toInt().coerceIn(0, ch)
            val rw = ix1 - ix0; val rh = iy1 - iy0
            if (rw <= 0 || rh <= 0) return

            val srcPx = IntArray(sw * sh)
            src.getPixels(srcPx, 0, sw, 0, 0, sw, sh)

            val scaleX = dstW / sw.toFloat()
            val fScaleX = min(1f, scaleX)
            val suppX = 2f / fScaleX

            val tA = FloatArray(sh * rw); val tR = FloatArray(sh * rw); val tG = FloatArray(sh * rw); val tB = FloatArray(sh * rw)
            val xK0 = IntArray(rw); val xKLen = IntArray(rw)
            val maxTapsX = ceil(2f * suppX + 3f).toInt()
            val xWeights = FloatArray(rw * maxTapsX)

            for (xi in 0 until rw) {
                val dx = ix0 + xi
                val sx = ((dx + 0.5f - dstLeft) / dstW) * sw.toFloat() - 0.5f
                val k0 = floor(sx - suppX).toInt()
                val k1 = ceil(sx + suppX).toInt()
                val len = (k1 - k0 + 1).coerceAtMost(maxTapsX)
                xK0[xi] = k0; xKLen[xi] = len
                var wSum = 0f
                val base = xi * maxTapsX
                for (t in 0 until len) {
                    val w = lanczos2Weight((sx - (k0 + t)) * fScaleX)
                    xWeights[base + t] = w; wSum += w
                }
                val inv = if (abs(wSum) > 1e-6f) 1f / wSum else 0f
                for (t in 0 until len) xWeights[base + t] *= inv
            }

            val rA = FloatArray(sw); val rR = FloatArray(sw); val rG = FloatArray(sw); val rB = FloatArray(sw)
            val inv255 = 1f / 255f
            for (sy in 0 until sh) {
                val sRow = sy * sw
                for (sx in 0 until sw) {
                    val c = srcPx[sRow + sx]
                    val a = ((c ushr 24) and 0xFF).toFloat()
                    rA[sx] = a
                    val f = a * inv255
                    rR[sx] = ((c ushr 16) and 0xFF) * f
                    rG[sx] = ((c ushr 8) and 0xFF) * f
                    rB[sx] = (c and 0xFF) * f
                }
                val tRow = sy * rw
                for (xi in 0 until rw) {
                    val k0 = xK0[xi]; val len = xKLen[xi]; val wBase = xi * maxTapsX
                    var aa = 0f; var rr = 0f; var gg = 0f; var bb = 0f
                    for (t in 0 until len) {
                        val kx = k0 + t
                        val w = xWeights[wBase + t]
                        if (kx in 0 until sw) {
                            aa += rA[kx] * w; rr += rR[kx] * w; gg += rG[kx] * w; bb += rB[kx] * w
                        } else if (clampEdge) {
                            val cx = kx.coerceIn(0, sw - 1)
                            aa += rA[cx] * w; rr += rR[cx] * w; gg += rG[cx] * w; bb += rB[cx] * w
                        }
                    }
                    tA[tRow + xi] = aa; tR[tRow + xi] = rr; tG[tRow + xi] = gg; tB[tRow + xi] = bb
                }
            }

            val scaleY = dstH / sh.toFloat()
            val fScaleY = min(1f, scaleY)
            val suppY = 2f / fScaleY
            val maxTapsY = ceil(2f * suppY + 3f).toInt()

            val dstPx = IntArray(rw * rh)
            dst.getPixels(dstPx, 0, rw, ix0, iy0, rw, rh)

            val yWeights = FloatArray(maxTapsY)
            for (yi in 0 until rh) {
                val dy = iy0 + yi
                val sy = ((dy + 0.5f - dstTop) / dstH) * sh.toFloat() - 0.5f
                val k0 = floor(sy - suppY).toInt()
                val k1 = ceil(sy + suppY).toInt()
                val len = (k1 - k0 + 1).coerceAtMost(maxTapsY)
                var wSum = 0f
                for (t in 0 until len) {
                    val w = lanczos2Weight((sy - (k0 + t)) * fScaleY)
                    yWeights[t] = w; wSum += w
                }
                val inv = if (abs(wSum) > 1e-6f) 1f / wSum else 0f
                for (t in 0 until len) yWeights[t] *= inv

                val dRow = yi * rw
                for (xi in 0 until rw) {
                    var aa = 0f; var rr = 0f; var gg = 0f; var bb = 0f
                    for (t in 0 until len) {
                        val ky = k0 + t
                        val w = yWeights[t]
                        if (ky in 0 until sh) {
                            val idx = ky * rw + xi
                            aa += tA[idx] * w; rr += tR[idx] * w; gg += tG[idx] * w; bb += tB[idx] * w
                        } else if (clampEdge) {
                            val idx = ky.coerceIn(0, sh - 1) * rw + xi
                            aa += tA[idx] * w; rr += tR[idx] * w; gg += tG[idx] * w; bb += tB[idx] * w
                        }
                    }
                    val aInt = aa.roundToInt().coerceIn(0, 255)
                    if (aInt > 0) {
                        val denom = max(1f, aa.coerceIn(1f, 255f))
                        val rInt = ((rr * 255f) / denom).roundToInt().coerceIn(0, 255)
                        val gInt = ((gg * 255f) / denom).roundToInt().coerceIn(0, 255)
                        val bInt = ((bb * 255f) / denom).roundToInt().coerceIn(0, 255)
                        val existing = dstPx[dRow + xi]
                        val exA = (existing ushr 24) and 0xFF
                        dstPx[dRow + xi] = if (exA == 0 || aInt == 255) {
                            (aInt shl 24) or (rInt shl 16) or (gInt shl 8) or bInt
                        } else {
                            val invSA = (255 - aInt) / 255f
                            val outA = (aInt + exA * invSA).roundToInt().coerceIn(1, 255)
                            val outR = (rr + ((existing ushr 16) and 0xFF) * (exA / 255f) * invSA) * (255f / outA)
                            val outG = (gg + ((existing ushr 8) and 0xFF) * (exA / 255f) * invSA) * (255f / outA)
                            val outB = (bb + (existing and 0xFF) * (exA / 255f) * invSA) * (255f / outA)
                            (outA shl 24) or (outR.roundToInt().coerceIn(0, 255) shl 16) or (outG.roundToInt().coerceIn(0, 255) shl 8) or outB.roundToInt().coerceIn(0, 255)
                        }
                    }
                }
            }
            dst.setPixels(dstPx, 0, rw, ix0, iy0, rw, rh)
        }
    }

    private class AiAnalysis(
        val fgRgba342: Bitmap,
        val monoAlpha432: FloatArray,
        val plateTopColor: Int,
        val plateBotColor: Int,
        val brandColorOrNull: Int?,
        val bottomBleed: Boolean,
        val leftBleed: Boolean = false,
        val rightBleed: Boolean = false,
        val topBleed: Boolean = false,
        val dualCornerBleed: Boolean = false,
        val isFullBleedIllustration: Boolean,
        val glyphScale: Float,
        val strategy: String,
        val detectedClutterTags: List<String>,
        val darkOverrideFg342: Bitmap? = null,
        val splitRightTopColor: Int? = null,
        val splitRightBotColor: Int? = null,
        val splitCenterX: Float? = null,
        val splitCenterY: Float? = null,
        val horizSpanBleed: Boolean = false,
        val domeParams: FloatArray? = null,
        val recBgOverride342: Bitmap? = null,
        val darkBgOverride342: Bitmap? = null,
        val preserveNativeScaleCap: Boolean = false,
    )

    private class HarmonicBg(
        val r: FloatArray,
        val g: FloatArray,
        val b: FloatArray,
        val sampR: FloatArray,
        val sampG: FloatArray,
        val sampB: FloatArray,
        val topColor: Int,
        val botColor: Int,
        val medColor: Int,
    )

    fun prepareLayers(
        layers: RawIconLayers,
        targetMode: IconTargetMode? = null,
        includeLargeTiles: Boolean = true,
    ): PreparedIconLayers {
        val officialRecNight = layers.romRecNight240?.takeIf { !it.isRecycled }?.let(SafeBitmaps::copySoftwareArgb)
        val officialOpaqueDark = (layers.romNsd240 ?: layers.nativeDark240)
            ?.takeIf { officialRecNight == null && !it.isRecycled }
            ?.let(SafeBitmaps::copySoftwareArgb)
        val officialRecFg = layers.romRecFg240?.takeIf { !it.isRecycled }?.let(SafeBitmaps::copySoftwareArgb)
        val officialMono = (layers.romMonochrome240 ?: layers.nativeMonochrome240)
            ?.takeIf { !it.isRecycled }
            ?.let(SafeBitmaps::copySoftwareArgb)
        val romBg = layers.romRecBg240?.takeIf { !it.isRecycled }

        // Fast-path: skip U²-Netp ONNX inference & 342×342 segmentation when single-mode preview/compose
        // already has authoritative ROM preset or APK-native passthrough layers for [targetMode].
        when (targetMode) {
            IconTargetMode.DARK -> if (officialRecNight != null || officialOpaqueDark != null) {
                officialRecFg?.recycle()
                officialMono?.recycle()
                return PreparedIconLayers(
                    fgRgba342 = stubBitmap1x1,
                    darkOverrideFg342 = null,
                    darkFullBleedHarmonized342 = null,
                    monoAlpha432 = FloatArray(0),
                    plateTopColor = OFFICIAL_DARK_BG_TOP,
                    plateBotColor = OFFICIAL_DARK_BG_BOTTOM,
                    brandColorOrNull = null,
                    bottomBleed = false,
                    isFullBleedIllustration = false,
                    glyphScale = 1f,
                    officialRecNight240 = officialRecNight,
                    officialOpaqueDark240 = officialOpaqueDark,
                    recBg240 = stubBitmap1x1,
                    recBg1x2 = stubBitmap1x1,
                    recBg2x1 = stubBitmap1x1,
                    recBg2x2 = stubBitmap1x1,
                )
            }
            IconTargetMode.MONET -> if (officialMono != null) {
                officialRecNight?.recycle()
                officialOpaqueDark?.recycle()
                officialRecFg?.recycle()
                return PreparedIconLayers(
                    fgRgba342 = stubBitmap1x1,
                    darkOverrideFg342 = null,
                    darkFullBleedHarmonized342 = null,
                    monoAlpha432 = FloatArray(0),
                    plateTopColor = 0xFFFBFBFB.toInt(),
                    plateBotColor = 0xFFFBFBFB.toInt(),
                    brandColorOrNull = null,
                    bottomBleed = false,
                    isFullBleedIllustration = false,
                    glyphScale = 1f,
                    officialMonochrome240 = officialMono,
                    recBg240 = stubBitmap1x1,
                    recBg1x2 = stubBitmap1x1,
                    recBg2x1 = stubBitmap1x1,
                    recBg2x2 = stubBitmap1x1,
                )
            }
            IconTargetMode.ART_PLUS -> if (officialRecFg != null && (romBg != null || isBitmapPerimeterOpaque(officialRecFg))) {
                officialRecNight?.recycle()
                officialOpaqueDark?.recycle()
                officialMono?.recycle()
                val (topC, botC) = sampleCustomEdgePlateColors(romBg ?: officialRecFg)
                val bg240 = romBg?.let(SafeBitmaps::copySoftwareArgb) ?: buildCleanGradientPlate(topC, botC, 240, 240)
                val bg1x2 = if (includeLargeTiles) buildCleanGradientPlate(topC, botC, 240, 820) else stubBitmap1x1
                val bg2x1 = if (includeLargeTiles) buildCleanGradientPlate(topC, botC, 820, 240) else stubBitmap1x1
                val bg2x2 = if (includeLargeTiles) buildCleanGradientPlate(topC, botC, 704, 704) else stubBitmap1x1
                return PreparedIconLayers(
                    fgRgba342 = stubBitmap1x1,
                    darkOverrideFg342 = null,
                    darkFullBleedHarmonized342 = null,
                    monoAlpha432 = FloatArray(0),
                    plateTopColor = topC,
                    plateBotColor = botC,
                    brandColorOrNull = null,
                    bottomBleed = false,
                    isFullBleedIllustration = false,
                    glyphScale = 1f,
                    officialRecFg240 = officialRecFg,
                    recBg240 = bg240,
                    recBg1x2 = bg1x2,
                    recBg2x1 = bg2x1,
                    recBg2x2 = bg2x2,
                )
            }
            null -> Unit
        }

        val ai = analyzeLayers(layers, stripPromoClutter = true)
        val needDark = targetMode == null || targetMode == IconTargetMode.DARK
        val needArtPlates = targetMode == null || targetMode == IconTargetMode.ART_PLUS
        val darkFullBleed = if (needDark && ai.isFullBleedIllustration && ai.darkOverrideFg342 == null) {
            harmonizeFullBleedIllustration(ai.fgRgba342)
        } else {
            null
        }
        val isHorizSplit = ai.splitCenterY != null
        val romBgEdgeColors = if (needArtPlates && includeLargeTiles) romBg?.let { sampleCustomEdgePlateColors(it) } else null
        val recBg240 = if (needArtPlates) {
            romBg?.let(SafeBitmaps::copySoftwareArgb)
                ?: ai.recBgOverride342?.let { buildExtendedMapPlate(it, 240, 240) }
                ?: buildCleanOrSplitPlate(ai.plateTopColor, ai.plateBotColor, ai.splitRightTopColor, ai.splitRightBotColor, 240, 240, isHorizSplit)
        } else {
            stubBitmap1x1
        }
        val recBg1x2 = if (needArtPlates && includeLargeTiles) {
            romBgEdgeColors?.let { (t, b) -> buildCleanGradientPlate(t, b, 240, 820) }
                ?: ai.recBgOverride342?.let { buildExtendedMapPlate(it, 240, 820) }
                ?: buildCleanOrSplitPlate(ai.plateTopColor, ai.plateBotColor, ai.splitRightTopColor, ai.splitRightBotColor, 240, 820, isHorizSplit)
        } else {
            stubBitmap1x1
        }
        val recBg2x1 = if (needArtPlates && includeLargeTiles) {
            romBgEdgeColors?.let { (t, b) -> buildCleanGradientPlate(t, b, 820, 240) }
                ?: ai.recBgOverride342?.let { buildExtendedMapPlate(it, 820, 240) }
                ?: buildCleanOrSplitPlate(ai.plateTopColor, ai.plateBotColor, ai.splitRightTopColor, ai.splitRightBotColor, 820, 240, isHorizSplit)
        } else {
            stubBitmap1x1
        }
        val recBg2x2 = if (needArtPlates && includeLargeTiles) {
            romBgEdgeColors?.let { (t, b) -> buildCleanGradientPlate(t, b, 704, 704) }
                ?: ai.recBgOverride342?.let { buildExtendedMapPlate(it, 704, 704) }
                ?: buildCleanOrSplitPlate(ai.plateTopColor, ai.plateBotColor, ai.splitRightTopColor, ai.splitRightBotColor, 704, 704, isHorizSplit)
        } else {
            stubBitmap1x1
        }
        ai.recBgOverride342?.let { if (!it.isRecycled) it.recycle() }

        return PreparedIconLayers(
            fgRgba342 = ai.fgRgba342,
            darkOverrideFg342 = ai.darkOverrideFg342,
            darkFullBleedHarmonized342 = darkFullBleed,
            monoAlpha432 = ai.monoAlpha432,
            plateTopColor = ai.plateTopColor,
            plateBotColor = ai.plateBotColor,
            brandColorOrNull = ai.brandColorOrNull,
            bottomBleed = ai.bottomBleed,
            leftBleed = ai.leftBleed,
            rightBleed = ai.rightBleed,
            topBleed = ai.topBleed,
            dualCornerBleed = ai.dualCornerBleed,
            horizSpanBleed = ai.horizSpanBleed,
            isFullBleedIllustration = ai.isFullBleedIllustration,
            glyphScale = ai.glyphScale,
            detectedClutterTags = ai.detectedClutterTags,
            splitCenterX = ai.splitCenterX,
            splitCenterY = ai.splitCenterY,
            domeParams = ai.domeParams,
            darkBgOverride342 = ai.darkBgOverride342,
            preserveNativeScaleCap = ai.preserveNativeScaleCap,
            officialRecNight240 = officialRecNight,
            officialOpaqueDark240 = officialOpaqueDark,
            officialRecFg240 = officialRecFg,
            officialMonochrome240 = officialMono,
            recBg240 = recBg240,
            recBg1x2 = recBg1x2,
            recBg2x1 = recBg2x1,
            recBg2x2 = recBg2x2,
        )
    }

    /**
     *Overlays user-cropped custom images **directly without AI segmentation or color alteration**
     * onto [baseBundle] for [mode]. Each customized slot in [customTiles] is scaled purely by [customScale]
     * (`1.0f` = 100% exact fill of the cropped frame), leaving any non-customized slots in [baseBundle] intact.
     */
    fun applyDirectCustomTiles(
        baseBundle: GeneratedStudioBundle,
        mode: IconTargetMode,
        customTiles: Map<CustomTileSlot, Bitmap>,
        customScale: Float,
        darkBgColor: Int = Color.parseColor("#0F0F0F"),
    ): GeneratedStudioBundle {
        if (customTiles.isEmpty()) return baseBundle
        val sc = customScale.coerceIn(0.40f, 1.35f)
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        return when (mode) {
            IconTargetMode.DARK -> {
                var nsd240 = baseBundle.nsd240
                var darkPack240 = baseBundle.darkPack240
                var recNight240 = baseBundle.recNight240
                var recNight2x1 = baseBundle.recNight2x1
                var recNight1x2 = baseBundle.recNight1x2
                var recNight2x2 = baseBundle.recNight2x2

                customTiles[CustomTileSlot.TILE_1X1]?.let { src ->
                    recNight240 = renderDirectSquareTile(src, 240, sc)
                    nsd240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also { out ->
                        Canvas(out).apply {
                            drawColor(darkBgColor)
                            drawBitmap(recNight240, 0f, 0f, filterPaint)
                        }
                    }
                    darkPack240 = renderOfficialDarkComposite240(recNight240)
                }
                customTiles[CustomTileSlot.TILE_2X1]?.let { src ->
                    recNight2x1 = renderDirectCapsuleTile(src, canvasW = 820, canvasH = 240, visibleW = 540f, visibleH = 240f, scale = sc)
                }
                customTiles[CustomTileSlot.TILE_1X2]?.let { src ->
                    recNight1x2 = renderDirectCapsuleTile(src, canvasW = 240, canvasH = 820, visibleW = 240f, visibleH = 540f, scale = sc)
                }
                customTiles[CustomTileSlot.TILE_2X2]?.let { src ->
                    recNight2x2 = renderDirectSquareTile(src, 704, sc)
                }

                baseBundle.copy(
                    nsd240 = nsd240,
                    darkPack240 = darkPack240,
                    recNight240 = recNight240,
                    recNight2x1 = recNight2x1,
                    recNight1x2 = recNight1x2,
                    recNight2x2 = recNight2x2,
                )
            }

            IconTargetMode.ART_PLUS -> {
                var artPreview240 = baseBundle.artPreview240
                var recFg240 = baseBundle.recFg240
                var recBg240 = baseBundle.recBg240
                var recFg2x1 = baseBundle.recFg2x1
                var recBg2x1 = baseBundle.recBg2x1
                var recFg1x2 = baseBundle.recFg1x2
                var recBg1x2 = baseBundle.recBg1x2
                var recFg2x2 = baseBundle.recFg2x2
                var recBg2x2 = baseBundle.recBg2x2

                customTiles[CustomTileSlot.TILE_1X1]?.let { src ->
                    val (topC, botC) = sampleCustomEdgePlateColors(src)
                    recBg240 = buildCleanGradientPlate(topC, botC, 240, 240)
                    recFg240 = renderDirectSquareTile(src, 240, sc)
                    artPreview240 = compositeFgOverBg(recBg240, recFg240, filterPaint)
                }
                customTiles[CustomTileSlot.TILE_2X1]?.let { src ->
                    val (topC, botC) = sampleCustomEdgePlateColors(src)
                    recBg2x1 = buildCleanGradientPlate(topC, botC, 820, 240)
                    recFg2x1 = renderDirectCapsuleTile(src, canvasW = 820, canvasH = 240, visibleW = 540f, visibleH = 240f, scale = sc)
                }
                customTiles[CustomTileSlot.TILE_1X2]?.let { src ->
                    val (topC, botC) = sampleCustomEdgePlateColors(src)
                    recBg1x2 = buildCleanGradientPlate(topC, botC, 240, 820)
                    recFg1x2 = renderDirectCapsuleTile(src, canvasW = 240, canvasH = 820, visibleW = 240f, visibleH = 540f, scale = sc)
                }
                customTiles[CustomTileSlot.TILE_2X2]?.let { src ->
                    val (topC, botC) = sampleCustomEdgePlateColors(src)
                    recBg2x2 = buildCleanGradientPlate(topC, botC, 704, 704)
                    recFg2x2 = renderDirectSquareTile(src, 704, sc)
                }

                baseBundle.copy(
                    artPreview240 = artPreview240,
                    recFg240 = recFg240,
                    recBg240 = recBg240,
                    recFg2x1 = recFg2x1,
                    recBg2x1 = recBg2x1,
                    recFg1x2 = recFg1x2,
                    recBg1x2 = recBg1x2,
                    recFg2x2 = recFg2x2,
                    recBg2x2 = recBg2x2,
                )
            }

            IconTargetMode.MONET -> {
                var monoVp190 = baseBundle.monoViewport190
                var mono240 = baseBundle.monochrome240
                var mono2x1 = baseBundle.monochrome2x1
                var mono1x2 = baseBundle.monochrome1x2
                var mono2x2 = baseBundle.monochrome2x2

                customTiles[CustomTileSlot.TILE_1X1]?.let { src ->
                    val mask = convertBitmapToDirectMonochromeMask(src)
                    try {
                        monoVp190 = renderDirectSquareTile(mask, 190, sc)
                        mono240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also { out ->
                            Canvas(out).drawBitmap(monoVp190, 25f, 25f, filterPaint)
                        }
                    } finally {
                        if (mask !== src) mask.recycle()
                    }
                }
                customTiles[CustomTileSlot.TILE_2X1]?.let { src ->
                    val mask = convertBitmapToDirectMonochromeMask(src)
                    try {
                        mono2x1 = renderDirectCapsuleTile(mask, canvasW = 820, canvasH = 240, visibleW = 540f, visibleH = 240f, scale = sc, extendOpaqueEdges = false)
                    } finally {
                        if (mask !== src) mask.recycle()
                    }
                }
                customTiles[CustomTileSlot.TILE_1X2]?.let { src ->
                    val mask = convertBitmapToDirectMonochromeMask(src)
                    try {
                        mono1x2 = renderDirectCapsuleTile(mask, canvasW = 240, canvasH = 820, visibleW = 240f, visibleH = 540f, scale = sc, extendOpaqueEdges = false)
                    } finally {
                        if (mask !== src) mask.recycle()
                    }
                }
                customTiles[CustomTileSlot.TILE_2X2]?.let { src ->
                    val mask = convertBitmapToDirectMonochromeMask(src)
                    try {
                        mono2x2 = renderDirectSquareTile(mask, 704, sc)
                    } finally {
                        if (mask !== src) mask.recycle()
                    }
                }

                baseBundle.copy(
                    monoViewport190 = monoVp190,
                    monochrome240 = mono240,
                    monochrome2x1 = mono2x1,
                    monochrome1x2 = mono1x2,
                    monochrome2x2 = mono2x2,
                )
            }
        }
    }

    private fun renderDirectSquareTile(src: Bitmap, canvasSize: Int, scale: Float): Bitmap {
        val out = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val dstW = (canvasSize * scale).coerceAtLeast(1f)
        val dstH = (canvasSize * scale).coerceAtLeast(1f)
        val left = (canvasSize - dstW) * 0.5f
        val top = (canvasSize - dstH) * 0.5f
        drawLanczos2Premultiplied(
            src = src,
            dst = out,
            dstLeft = left,
            dstTop = top,
            dstW = dstW,
            dstH = dstH,
            clampEdge = scale >= 0.995f && isBitmapPerimeterOpaque(src),
        )
        return out
    }

    private fun renderDirectCapsuleTile(
        src: Bitmap,
        canvasW: Int,
        canvasH: Int,
        visibleW: Float,
        visibleH: Float,
        scale: Float,
        extendOpaqueEdges: Boolean = true,
    ): Bitmap {
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val dstW = (visibleW * scale).coerceAtLeast(1f)
        val dstH = (visibleH * scale).coerceAtLeast(1f)
        val left = (canvasW - dstW) * 0.5f
        val top = (canvasH - dstH) * 0.5f
        val perimeterOpaque = extendOpaqueEdges && scale >= 0.995f && isBitmapPerimeterOpaque(src)
        drawLanczos2Premultiplied(
            src = src,
            dst = out,
            dstLeft = left,
            dstTop = top,
            dstW = dstW,
            dstH = dstH,
            clampEdge = perimeterOpaque,
        )
        // When filling full-bleed >= 100% on a capsule, extend edge pixels smoothly into outer bleed margins
        // so wider desktop grid columns never expose empty side/top margins.
        if (perimeterOpaque) {
            val ix0 = left.toInt().coerceIn(0, canvasW - 1)
            val ix1 = (left + dstW).toInt().coerceIn(1, canvasW) - 1
            val iy0 = top.toInt().coerceIn(0, canvasH - 1)
            val iy1 = (top + dstH).toInt().coerceIn(1, canvasH) - 1
            if (ix0 > 0 || ix1 < canvasW - 1 || iy0 > 0 || iy1 < canvasH - 1) {
                val px = IntArray(canvasW * canvasH)
                out.getPixels(px, 0, canvasW, 0, 0, canvasW, canvasH)
                for (y in iy0..iy1) {
                    val ro = y * canvasW
                    val leftC = px[ro + ix0]
                    val rightC = px[ro + ix1]
                    for (x in 0 until ix0) px[ro + x] = leftC
                    for (x in (ix1 + 1) until canvasW) px[ro + x] = rightC
                }
                for (y in 0 until iy0) {
                    System.arraycopy(px, iy0 * canvasW, px, y * canvasW, canvasW)
                }
                for (y in (iy1 + 1) until canvasH) {
                    System.arraycopy(px, iy1 * canvasW, px, y * canvasW, canvasW)
                }
                out.setPixels(px, 0, canvasW, 0, 0, canvasW, canvasH)
            }
        }
        return out
    }

    private fun isBitmapPerimeterOpaque(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return false
        return ((bmp.getPixel(0, 0) ushr 24) and 0xFF) >= 245 &&
            ((bmp.getPixel(w - 1, 0) ushr 24) and 0xFF) >= 245 &&
            ((bmp.getPixel(0, h - 1) ushr 24) and 0xFF) >= 245 &&
            ((bmp.getPixel(w - 1, h - 1) ushr 24) and 0xFF) >= 245 &&
            ((bmp.getPixel(w / 2, 0) ushr 24) and 0xFF) >= 245 &&
            ((bmp.getPixel(w / 2, h - 1) ushr 24) and 0xFF) >= 245
    }

    private fun sampleCustomEdgePlateColors(bmp: Bitmap): Pair<Int, Int> {
        val w = bmp.width
        val h = bmp.height
        var topR = 0L; var topG = 0L; var topB = 0L; var topN = 0
        var botR = 0L; var botG = 0L; var botB = 0L; var botN = 0
        val step = max(1, w / 24)
        for (x in 0 until w step step) {
            val pt = bmp.getPixel(x, (h * 0.04f).toInt().coerceIn(0, h - 1))
            if (((pt ushr 24) and 0xFF) >= 180) {
                topR += (pt ushr 16) and 0xFF
                topG += (pt ushr 8) and 0xFF
                topB += pt and 0xFF
                topN++
            }
            val pb = bmp.getPixel(x, (h * 0.96f).toInt().coerceIn(0, h - 1))
            if (((pb ushr 24) and 0xFF) >= 180) {
                botR += (pb ushr 16) and 0xFF
                botG += (pb ushr 8) and 0xFF
                botB += pb and 0xFF
                botN++
            }
        }
        val topC = if (topN > 0) {
            Color.rgb((topR / topN).toInt(), (topG / topN).toInt(), (topB / topN).toInt())
        } else {
            0xFFFBFBFB.toInt()
        }
        val botC = if (botN > 0) {
            Color.rgb((botR / botN).toInt(), (botG / botN).toInt(), (botB / botN).toInt())
        } else {
            topC
        }
        return topC to botC
    }

    private fun convertBitmapToDirectMonochromeMask(src: Bitmap): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        var transparentCount = 0
        var lumMin = 255f
        var lumMax = 0f
        var borderLumSum = 0f
        var borderCount = 0
        val lums = FloatArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a < 235) transparentCount++
            val l = 0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)
            lums[i] = l
            if (a >= 40) {
                if (l < lumMin) lumMin = l
                if (l > lumMax) lumMax = l
            }
            val x = i % w
            val y = i / w
            if (x == 0 || x == w - 1 || y == 0 || y == h - 1) {
                borderLumSum += l
                borderCount++
            }
        }

        val hasTransparency = transparentCount > px.size * 0.03f
        val range = (lumMax - lumMin).coerceAtLeast(1f)
        val outPx = IntArray(px.size)

        if (hasTransparency) {
            val multiTone = (lumMax - lumMin) >= 28f
            for (i in px.indices) {
                val a = (px[i] ushr 24) and 0xFF
                if (a == 0) continue
                val alphaOut = if (multiTone) {
                    val norm = ((lums[i] - lumMin) / range).coerceIn(0f, 1f)
                    (a * (0.42f + 0.58f * (1f - norm * 0.65f))).roundToInt().coerceIn(0, 255)
                } else {
                    a
                }
                outPx[i] = alphaOut shl 24
            }
        } else {
            val borderAvg = if (borderCount > 0) borderLumSum / borderCount else 200f
            val invert = borderAvg >= 112f // Dark ink on light background -> ink becomes foreground alpha
            for (i in px.indices) {
                val norm = ((lums[i] - lumMin) / range).coerceIn(0f, 1f)
                val strength = if (invert) (1f - norm) else norm
                val alphaOut = (strength * 255f).roundToInt().coerceIn(0, 255)
                outPx[i] = alphaOut shl 24
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * High-ROI single-mode batch composer:
     * 1. Bypasses `U²-Netp` ONNX inference and `342×342` flood segmentation completely whenever [layers]
     *    already carries authoritative ROM preset or APK-native layers for [mode];
     * 2. Renders **only** [mode] (and skips `1×2`, `2×1`, `2×2` capsule/master Lanczos renders when
     *    [includeLargeTiles] is `false`, e.g. Normal Mode `1×1` companion icon pack builds).
     */
    fun composeSingleMode(
        layers: RawIconLayers,
        mode: IconTargetMode,
        config: StudioStyleConfig = StudioStyleConfig(),
        includeLargeTiles: Boolean = true,
    ): GeneratedStudioBundle {
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when (mode) {
            IconTargetMode.DARK -> {
                val darkMult = (config.darkSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
                layers.romRecNight240?.takeIf { !it.isRecycled }?.let { srcNightFg ->
                    val (nsd, darkPack, recNight, n1x2, n2x1, n2x2) = renderOfficialRecNightSet(srcNightFg, darkMult, config.darkBgColor, includeLargeTiles)
                    return emptyStubBundle.copy(
                        nsd240 = nsd,
                        darkPack240 = darkPack,
                        recNight240 = recNight,
                        recNight1x2 = n1x2,
                        recNight2x1 = n2x1,
                        recNight2x2 = n2x2,
                    )
                }
                (layers.romNsd240 ?: layers.nativeDark240)?.takeIf { !it.isRecycled }?.let { srcOpaque ->
                    val (nsd, darkPack, recNight, n1x2, n2x1, n2x2) = renderOfficialOpaqueDarkSet(srcOpaque, darkMult, includeLargeTiles)
                    return emptyStubBundle.copy(
                        nsd240 = nsd,
                        darkPack240 = darkPack,
                        recNight240 = recNight,
                        recNight1x2 = n1x2,
                        recNight2x1 = n2x1,
                        recNight2x2 = n2x2,
                    )
                }
            }
            IconTargetMode.MONET -> {
                val monetMult = (config.monetSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
                (layers.romMonochrome240 ?: layers.nativeMonochrome240)?.takeIf { !it.isRecycled }?.let { srcMono ->
                    val (m240, mVp190, m1x2, m2x1, m2x2) = renderOfficialMonochromeSet(srcMono, monetMult, includeLargeTiles)
                    return emptyStubBundle.copy(
                        monochrome240 = m240,
                        monoViewport190 = mVp190,
                        monochrome1x2 = m1x2,
                        monochrome2x1 = m2x1,
                        monochrome2x2 = m2x2,
                    )
                }
            }
            IconTargetMode.ART_PLUS -> {
                val srcArtFg = layers.romRecFg240?.takeIf { !it.isRecycled }
                val srcArtBg = layers.romRecBg240?.takeIf { !it.isRecycled }
                if (srcArtFg != null && (srcArtBg != null || isBitmapPerimeterOpaque(srcArtFg))) {
                    val artMult = (config.artSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
                    val (fg240, fg1x2, fg2x1, fg2x2) = renderOfficialArtFgSet(srcArtFg, artMult, includeLargeTiles)
                    val (topC, botC) = sampleCustomEdgePlateColors(srcArtBg ?: srcArtFg)
                    val bg240 = srcArtBg?.let(SafeBitmaps::copySoftwareArgb) ?: buildCleanGradientPlate(topC, botC, 240, 240)
                    val bg1x2 = if (includeLargeTiles) buildCleanGradientPlate(topC, botC, 240, 820) else stubBitmap1x1
                    val bg2x1 = if (includeLargeTiles) buildCleanGradientPlate(topC, botC, 820, 240) else stubBitmap1x1
                    val bg2x2 = if (includeLargeTiles) buildCleanGradientPlate(topC, botC, 704, 704) else stubBitmap1x1
                    val preview = compositeFgOverBg(bg240, fg240, filterPaint)
                    return emptyStubBundle.copy(
                        artPreview240 = preview,
                        recFg240 = fg240,
                        recFg1x2 = fg1x2,
                        recFg2x1 = fg2x1,
                        recFg2x2 = fg2x2,
                        recBg240 = bg240,
                        recBg1x2 = bg1x2,
                        recBg2x1 = bg2x1,
                        recBg2x2 = bg2x2,
                    )
                }
            }
        }

        val prepared = prepareLayers(layers, targetMode = mode, includeLargeTiles = includeLargeTiles)
        return try {
            recomposeSingleMode(prepared, emptyStubBundle, mode, config, includeLargeTiles = includeLargeTiles)
        } finally {
            prepared.recycle(includePlates = mode != IconTargetMode.ART_PLUS)
        }
    }

    fun recomposeSingleMode(
        prepared: PreparedIconLayers,
        baseBundle: GeneratedStudioBundle,
        mode: IconTargetMode,
        config: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
    ): GeneratedStudioBundle = when (mode) {
        IconTargetMode.DARK -> {
            val (nsd240, darkPack240, recNight240, recNight1x2, recNight2x1, recNight2x2) = renderDarkSet(prepared, config, includeLargeTiles)
            baseBundle.copy(
                nsd240 = nsd240,
                darkPack240 = darkPack240,
                recNight240 = recNight240,
                recNight1x2 = recNight1x2,
                recNight2x1 = recNight2x1,
                recNight2x2 = recNight2x2,
            )
        }
        IconTargetMode.ART_PLUS -> {
            val (recFg240, recFg1x2, recFg2x1, recFg2x2) = renderArtForegroundSet(prepared, config, includeLargeTiles)
            val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            baseBundle.copy(
                artPreview240 = compositeFgOverBg(prepared.recBg240, recFg240, filterPaint),
                recFg240 = recFg240,
                recFg1x2 = recFg1x2,
                recFg2x1 = recFg2x1,
                recFg2x2 = recFg2x2,
                recBg240 = prepared.recBg240,
                recBg1x2 = prepared.recBg1x2,
                recBg2x1 = prepared.recBg2x1,
                recBg2x2 = prepared.recBg2x2,
            )
        }
        IconTargetMode.MONET -> {
            val (mono240, monoVp190, mono1x2, mono2x1, mono2x2) = renderMonetSet(prepared, config, includeLargeTiles)
            baseBundle.copy(
                monochrome240 = mono240,
                monoViewport190 = monoVp190,
                monochrome1x2 = mono1x2,
                monochrome2x1 = mono2x1,
                monochrome2x2 = mono2x2,
            )
        }
    }

    private data class SixBitmaps(
        val b1: Bitmap,
        val b2: Bitmap,
        val b3: Bitmap,
        val b4: Bitmap,
        val b5: Bitmap,
        val b6: Bitmap,
    )

    private data class FiveBitmaps(
        val b1: Bitmap,
        val b2: Bitmap,
        val b3: Bitmap,
        val b4: Bitmap,
        val b5: Bitmap,
    )

    private data class FourBitmaps(
        val b1: Bitmap,
        val b2: Bitmap,
        val b3: Bitmap,
        val b4: Bitmap,
    )

    private fun compositeFgOverBg(bg: Bitmap, fg: Bitmap, paint: Paint): Bitmap =
        Bitmap.createBitmap(bg.width, bg.height, Bitmap.Config.ARGB_8888).also { out ->
            Canvas(out).apply {
                drawBitmap(bg, 0f, 0f, null)
                drawBitmap(fg, 0f, 0f, paint)
            }
        }

    private fun renderOfficialRecNightSet(
        srcNightFg: Bitmap,
        darkMultiplier: Float,
        darkBgColor: Int,
        includeLargeTiles: Boolean,
    ): SixBitmaps {
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val recNight240 = if (abs(darkMultiplier - 1f) < 0.008f) {
            SafeBitmaps.copySoftwareArgb(srcNightFg)
        } else {
            renderDirectSquareTile(srcNightFg, 240, darkMultiplier)
        }
        val nsd240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                drawColor(darkBgColor)
                drawBitmap(recNight240, 0f, 0f, filterPaint)
            }
        }
        val darkPack240 = renderOfficialDarkComposite240(recNight240)
        val recNight2x2 = if (includeLargeTiles) renderDirectSquareTile(srcNightFg, 704, darkMultiplier) else stubBitmap1x1
        val recNight1x2 = if (includeLargeTiles) renderDirectCapsuleTile(srcNightFg, 240, 820, 240f, 240f, darkMultiplier, extendOpaqueEdges = false) else stubBitmap1x1
        val recNight2x1 = if (includeLargeTiles) renderDirectCapsuleTile(srcNightFg, 820, 240, 240f, 240f, darkMultiplier, extendOpaqueEdges = false) else stubBitmap1x1
        return SixBitmaps(nsd240, darkPack240, recNight240, recNight1x2, recNight2x1, recNight2x2)
    }

    private fun renderOfficialOpaqueDarkSet(
        srcOpaque: Bitmap,
        darkMultiplier: Float,
        includeLargeTiles: Boolean,
    ): SixBitmaps {
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val darkPack240 = if (abs(darkMultiplier - 1f) < 0.008f) {
            SafeBitmaps.copySoftwareArgb(srcOpaque)
        } else {
            Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also { out ->
                val c = Canvas(out)
                val (topC, botC) = sampleCustomEdgePlateColors(srcOpaque)
                val plate = buildCleanGradientPlate(topC, botC, 240, 240)
                c.drawBitmap(plate, 0f, 0f, null)
                plate.recycle()
                val tile = renderDirectSquareTile(srcOpaque, 240, darkMultiplier)
                c.drawBitmap(tile, 0f, 0f, filterPaint)
                tile.recycle()
            }
        }
        val nsd240 = SafeBitmaps.copySoftwareArgb(darkPack240)
        val recNight240 = SafeBitmaps.copySoftwareArgb(darkPack240)
        val recNight2x2 = if (includeLargeTiles) renderDirectSquareTile(srcOpaque, 704, darkMultiplier) else stubBitmap1x1
        val recNight1x2 = if (includeLargeTiles) renderDirectCapsuleTile(srcOpaque, 240, 820, 240f, 540f, darkMultiplier, extendOpaqueEdges = true) else stubBitmap1x1
        val recNight2x1 = if (includeLargeTiles) renderDirectCapsuleTile(srcOpaque, 820, 240, 540f, 240f, darkMultiplier, extendOpaqueEdges = true) else stubBitmap1x1
        return SixBitmaps(nsd240, darkPack240, recNight240, recNight1x2, recNight2x1, recNight2x2)
    }

    private fun renderOfficialArtFgSet(
        srcArtFg: Bitmap,
        artMultiplier: Float,
        includeLargeTiles: Boolean,
    ): FourBitmaps {
        val recFg240 = if (abs(artMultiplier - 1f) < 0.008f) {
            SafeBitmaps.copySoftwareArgb(srcArtFg)
        } else {
            renderDirectSquareTile(srcArtFg, 240, artMultiplier)
        }
        val recFg2x2 = if (includeLargeTiles) renderDirectSquareTile(srcArtFg, 704, artMultiplier) else stubBitmap1x1
        val recFg1x2 = if (includeLargeTiles) renderDirectCapsuleTile(srcArtFg, 240, 820, 240f, 240f, artMultiplier, extendOpaqueEdges = false) else stubBitmap1x1
        val recFg2x1 = if (includeLargeTiles) renderDirectCapsuleTile(srcArtFg, 820, 240, 240f, 240f, artMultiplier, extendOpaqueEdges = false) else stubBitmap1x1
        return FourBitmaps(recFg240, recFg1x2, recFg2x1, recFg2x2)
    }

    private fun renderOfficialMonochromeSet(
        srcMono240: Bitmap,
        monetMultiplier: Float,
        includeLargeTiles: Boolean,
    ): FiveBitmaps {
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val safeMono240 = if (srcMono240.width == 240 && srcMono240.height == 240) {
            srcMono240
        } else {
            Bitmap.createScaledBitmap(srcMono240, 240, 240, true)
        }
        val baseVp190 = Bitmap.createBitmap(safeMono240, 25, 25, 190, 190)
        val monoVp190: Bitmap
        val mono240: Bitmap
        if (abs(monetMultiplier - 1f) < 0.008f) {
            monoVp190 = baseVp190
            mono240 = SafeBitmaps.copySoftwareArgb(safeMono240)
        } else {
            monoVp190 = renderDirectSquareTile(baseVp190, 190, monetMultiplier)
            if (baseVp190 !== safeMono240) baseVp190.recycle()
            mono240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(monoVp190, 25f, 25f, filterPaint)
            }
        }
        if (safeMono240 !== srcMono240) safeMono240.recycle()
        val mono2x2 = if (includeLargeTiles) {
            val vp558 = renderDirectSquareTile(monoVp190, 558, 1f)
            Bitmap.createBitmap(704, 704, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(vp558, 73f, 73f, filterPaint)
                vp558.recycle()
            }
        } else {
            stubBitmap1x1
        }
        val mono2x1 = if (includeLargeTiles) {
            Bitmap.createBitmap(820, 240, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(monoVp190, 315f, 25f, filterPaint)
            }
        } else {
            stubBitmap1x1
        }
        val mono1x2 = if (includeLargeTiles) {
            Bitmap.createBitmap(240, 820, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(monoVp190, 25f, 315f, filterPaint)
            }
        } else {
            stubBitmap1x1
        }
        return FiveBitmaps(mono240, monoVp190, mono1x2, mono2x1, mono2x2)
    }

    private fun renderDarkSet(
        prepared: PreparedIconLayers,
        config: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
    ): SixBitmaps {
        val darkMultiplier = (config.darkSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        prepared.officialRecNight240?.takeIf { !it.isRecycled }?.let { srcNightFg ->
            return renderOfficialRecNightSet(srcNightFg, darkMultiplier, config.darkBgColor, includeLargeTiles)
        }

        prepared.officialOpaqueDark240?.takeIf { !it.isRecycled }?.let { srcOpaque ->
            return renderOfficialOpaqueDarkSet(srcOpaque, darkMultiplier, includeLargeTiles)
        }

        var ownsDarkFg = false
        val darkFg342: Bitmap = when {
            prepared.darkOverrideFg342 != null -> prepared.darkOverrideFg342
            prepared.isFullBleedIllustration -> {
                prepared.darkFullBleedHarmonized342
                    ?: harmonizeFullBleedIllustration(prepared.fgRgba342).also { ownsDarkFg = true }
            }
            else -> {
                ownsDarkFg = true
                val topC = prepared.plateTopColor
                val plateLum = 0.299f * Color.red(topC) + 0.587f * Color.green(topC) + 0.114f * Color.blue(topC)
                adaptGlyphColorsForDark(
                    glyph = prepared.fgRgba342,
                    brandColor = prepared.brandColorOrNull,
                    preferBrandTintOnWhite = config.tintPureWhiteForegroundWithBrand,
                    nativePlateIsDark = plateLum < 62f,
                )
            }
        }

        val splitCx = prepared.splitCenterX
        val splitCy = prepared.splitCenterY
        val hasEdgeBleed = prepared.bottomBleed || prepared.leftBleed || prepared.rightBleed ||
            prepared.topBleed || prepared.horizSpanBleed || prepared.dualCornerBleed || prepared.isFullBleedIllustration
        val capNativeScale = prepared.preserveNativeScaleCap && prepared.detectedClutterTags.isEmpty() && !hasEdgeBleed &&
            abs(config.darkSafeRatio - 0.72f) < 0.015f
        val fullTopHeaderSpan = prepared.topBleed && prepared.leftBleed && prepared.rightBleed && !prepared.bottomBleed
        val fullSquareSpan = prepared.isFullBleedIllustration || prepared.dualCornerBleed || prepared.horizSpanBleed || fullTopHeaderSpan

        val darkMaster704 = if (splitCx != null) {
            renderSplitPlateAlignedColor(darkFg342, splitCx, MASTER_SIZE, MASTER_SIZE, config.darkSafeRatio * prepared.glyphScale)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedColor(darkFg342, splitCy, MASTER_SIZE, MASTER_SIZE, config.darkSafeRatio * prepared.glyphScale)
        } else if (hasEdgeBleed) {
            placeBleedMaster(darkFg342, MASTER_SIZE, darkMultiplier * prepared.glyphScale, fullSquareSpan, prepared.leftBleed, prepared.bottomBleed, prepared.topBleed, prepared.rightBleed)
        } else {
            placeCenteredOpticalMaster(darkFg342, MASTER_SIZE, config.darkSafeRatio * prepared.glyphScale, capAtNativeScale = capNativeScale)
        }

        val darkFg240Raw = scaleLanczos2Premultiplied(darkMaster704, 240, 240, clampEdge = true)
        val recNight240 = prepared.darkBgOverride342?.let { dbg ->
            buildExtendedMapPlate(dbg, 240, 240).also {
                Canvas(it).drawBitmap(darkFg240Raw, 0f, 0f, filterPaint)
                darkFg240Raw.recycle()
            }
        } ?: darkFg240Raw

        val nsd240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                drawColor(config.darkBgColor)
                drawBitmap(recNight240, 0f, 0f, filterPaint)
            }
        }
        val darkPack240 = renderOfficialDarkComposite240(recNight240)

        if (!includeLargeTiles) {
            darkMaster704.recycle()
            if (ownsDarkFg && darkFg342 !== prepared.fgRgba342 && darkFg342 !== prepared.darkOverrideFg342 && darkFg342 !== prepared.darkFullBleedHarmonized342) {
                darkFg342.recycle()
            }
            return SixBitmaps(nsd240, darkPack240, recNight240, stubBitmap1x1, stubBitmap1x1, stubBitmap1x1)
        }

        val recNight2x2 = prepared.darkBgOverride342?.let { dbg ->
            buildExtendedMapPlate(dbg, 704, 704).also {
                Canvas(it).drawBitmap(darkMaster704, 0f, 0f, filterPaint)
                darkMaster704.recycle()
            }
        } ?: darkMaster704

        val rawNight1x2 = if (splitCx != null) {
            renderSplitPlateAlignedColor(darkFg342, splitCx, 240, 820, 0.68f * darkMultiplier)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedColor(darkFg342, splitCy, 240, 820, 0.68f * darkMultiplier)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeCapsuleColor(darkFg342, prepared.domeParams, 240, 820)
        } else if (prepared.dualCornerBleed) {
            renderDualCornerBleedCapsuleColor(darkFg342, 240, 820, darkMultiplier)
        } else {
            buildColorCapsule(darkFg342, 240, 820, prepared.bottomBleed, prepared.isFullBleedIllustration, darkMultiplier, prepared.leftBleed, prepared.topBleed, prepared.horizSpanBleed, prepared.rightBleed)
        }
        val recNight1x2 = prepared.darkBgOverride342?.let { dbg ->
            buildExtendedMapPlate(dbg, 240, 820).also {
                Canvas(it).drawBitmap(rawNight1x2, 0f, 0f, filterPaint)
                rawNight1x2.recycle()
            }
        } ?: rawNight1x2

        val rawNight2x1 = if (splitCx != null) {
            renderSplitPlateAlignedColor(darkFg342, splitCx, 820, 240, 0.68f * darkMultiplier)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedColor(darkFg342, splitCy, 820, 240, 0.68f * darkMultiplier)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeCapsuleColor(darkFg342, prepared.domeParams, 820, 240)
        } else if (prepared.dualCornerBleed) {
            renderDualCornerBleedCapsuleColor(darkFg342, 820, 240, darkMultiplier)
        } else {
            buildColorCapsule(darkFg342, 820, 240, prepared.bottomBleed, prepared.isFullBleedIllustration, darkMultiplier, prepared.leftBleed, prepared.topBleed, rightBleed = prepared.rightBleed)
        }
        val recNight2x1 = prepared.darkBgOverride342?.let { dbg ->
            buildExtendedMapPlate(dbg, 820, 240).also {
                Canvas(it).drawBitmap(rawNight2x1, 0f, 0f, filterPaint)
                rawNight2x1.recycle()
            }
        } ?: rawNight2x1

        if (ownsDarkFg && darkFg342 !== prepared.fgRgba342 && darkFg342 !== prepared.darkOverrideFg342 && darkFg342 !== prepared.darkFullBleedHarmonized342) {
            darkFg342.recycle()
        }
        return SixBitmaps(nsd240, darkPack240, recNight240, recNight1x2, recNight2x1, recNight2x2)
    }

    private fun renderArtForegroundSet(
        prepared: PreparedIconLayers,
        config: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
    ): FourBitmaps {
        val artMultiplier = (config.artSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
        prepared.officialRecFg240?.takeIf { !it.isRecycled }?.let { srcArtFg ->
            return renderOfficialArtFgSet(srcArtFg, artMultiplier, includeLargeTiles)
        }

        val splitCx = prepared.splitCenterX
        val splitCy = prepared.splitCenterY
        val hasEdgeBleed = prepared.bottomBleed || prepared.leftBleed || prepared.rightBleed ||
            prepared.topBleed || prepared.horizSpanBleed || prepared.dualCornerBleed || prepared.isFullBleedIllustration
        val capNativeScale = prepared.preserveNativeScaleCap && prepared.detectedClutterTags.isEmpty() && !hasEdgeBleed &&
            abs(config.artSafeRatio - 0.72f) < 0.015f
        val fullTopHeaderSpan = prepared.topBleed && prepared.leftBleed && prepared.rightBleed && !prepared.bottomBleed
        val fullSquareSpan = prepared.isFullBleedIllustration || prepared.dualCornerBleed || prepared.horizSpanBleed || fullTopHeaderSpan

        val artMaster704 = if (splitCx != null) {
            renderSplitPlateAlignedColor(prepared.fgRgba342, splitCx, MASTER_SIZE, MASTER_SIZE, config.artSafeRatio * prepared.glyphScale)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedColor(prepared.fgRgba342, splitCy, MASTER_SIZE, MASTER_SIZE, config.artSafeRatio * prepared.glyphScale)
        } else if (hasEdgeBleed) {
            placeBleedMaster(prepared.fgRgba342, MASTER_SIZE, artMultiplier * prepared.glyphScale, fullSquareSpan, prepared.leftBleed, prepared.bottomBleed, prepared.topBleed, prepared.rightBleed)
        } else {
            placeCenteredOpticalMaster(prepared.fgRgba342, MASTER_SIZE, config.artSafeRatio * prepared.glyphScale, capAtNativeScale = capNativeScale)
        }

        val recFg240 = scaleLanczos2Premultiplied(artMaster704, 240, 240, clampEdge = true)
        if (!includeLargeTiles) {
            artMaster704.recycle()
            return FourBitmaps(recFg240, stubBitmap1x1, stubBitmap1x1, stubBitmap1x1)
        }
        val recFg1x2 = if (splitCx != null) {
            renderSplitPlateAlignedColor(prepared.fgRgba342, splitCx, 240, 820, 0.68f * artMultiplier)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedColor(prepared.fgRgba342, splitCy, 240, 820, 0.68f * artMultiplier)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeCapsuleColor(prepared.fgRgba342, prepared.domeParams, 240, 820)
        } else if (prepared.dualCornerBleed) {
            renderDualCornerBleedCapsuleColor(prepared.fgRgba342, 240, 820, artMultiplier)
        } else {
            buildColorCapsule(prepared.fgRgba342, 240, 820, prepared.bottomBleed, prepared.isFullBleedIllustration, artMultiplier, prepared.leftBleed, prepared.topBleed, prepared.horizSpanBleed, prepared.rightBleed)
        }
        val recFg2x1 = if (splitCx != null) {
            renderSplitPlateAlignedColor(prepared.fgRgba342, splitCx, 820, 240, 0.68f * artMultiplier)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedColor(prepared.fgRgba342, splitCy, 820, 240, 0.68f * artMultiplier)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeCapsuleColor(prepared.fgRgba342, prepared.domeParams, 820, 240)
        } else if (prepared.dualCornerBleed) {
            renderDualCornerBleedCapsuleColor(prepared.fgRgba342, 820, 240, artMultiplier)
        } else {
            buildColorCapsule(prepared.fgRgba342, 820, 240, prepared.bottomBleed, prepared.isFullBleedIllustration, artMultiplier, prepared.leftBleed, prepared.topBleed, rightBleed = prepared.rightBleed)
        }
        return FourBitmaps(recFg240, recFg1x2, recFg2x1, artMaster704)
    }

    private fun renderMonetSet(
        prepared: PreparedIconLayers,
        config: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
    ): FiveBitmaps {
        val monetMultiplier = (config.monetSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
        prepared.officialMonochrome240?.takeIf { !it.isRecycled }?.let { srcMono240 ->
            return renderOfficialMonochromeSet(srcMono240, monetMultiplier, includeLargeTiles)
        }

        val monoScale = prepared.glyphScale * monetMultiplier
        val splitCx = prepared.splitCenterX
        val splitCy = prepared.splitCenterY
        val fullTopHeaderSpan = prepared.topBleed && prepared.leftBleed && prepared.rightBleed && !prepared.bottomBleed

        val mono240 = if (splitCx != null) {
            renderSplitPlateAlignedMono(prepared.fgRgba342, splitCx, 240, 240, monoScale, inset190 = true)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedMono(prepared.fgRgba342, splitCy, 240, 240, monoScale, inset190 = true)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeSquareMono(prepared.fgRgba342, prepared.domeParams, 240, insetViewport = true)
        } else if (prepared.dualCornerBleed || prepared.horizSpanBleed || fullTopHeaderSpan) {
            renderDualCornerBleedSquareMono(prepared.monoAlpha432, 240, inset190 = true)
        } else {
            renderMonochromeTile(prepared.monoAlpha432, prepared.bottomBleed, monoScale, 240, 240, 116f, 152f, prepared.leftBleed, prepared.topBleed, prepared.rightBleed)
        }
        val monoVp190 = Bitmap.createBitmap(mono240, 25, 25, 190, 190)
        if (!includeLargeTiles) {
            return FiveBitmaps(mono240, monoVp190, stubBitmap1x1, stubBitmap1x1, stubBitmap1x1)
        }

        val mono1x2 = if (splitCx != null) {
            renderSplitPlateAlignedMono(prepared.fgRgba342, splitCx, 240, 820, monoScale, inset190 = false)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedMono(prepared.fgRgba342, splitCy, 240, 820, monoScale, inset190 = false)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeCapsuleMono(prepared.fgRgba342, prepared.domeParams, 240, 820)
        } else if (prepared.dualCornerBleed) {
            renderDualCornerBleedCapsuleMono(prepared.monoAlpha432, 240, 820, monoScale)
        } else if (prepared.horizSpanBleed) {
            val bmp432 = alphaArrayToBlackBitmap(prepared.monoAlpha432, SIZE_432, SIZE_432)
            val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP); bmp432.recycle()
            buildColorCapsule(inner342, 240, 820, false, false, monoScale, horizSpanBleed = true).also { inner342.recycle() }
        } else {
            renderMonochromeTile(prepared.monoAlpha432, prepared.bottomBleed, monoScale, 240, 820, 162f, 200f, prepared.leftBleed, prepared.topBleed, prepared.rightBleed)
        }

        val mono2x1 = if (splitCx != null) {
            renderSplitPlateAlignedMono(prepared.fgRgba342, splitCx, 820, 240, monoScale, inset190 = false)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedMono(prepared.fgRgba342, splitCy, 820, 240, monoScale, inset190 = false)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeCapsuleMono(prepared.fgRgba342, prepared.domeParams, 820, 240)
        } else if (prepared.dualCornerBleed) {
            renderDualCornerBleedCapsuleMono(prepared.monoAlpha432, 820, 240, monoScale)
        } else {
            renderMonochromeTile(prepared.monoAlpha432, prepared.bottomBleed, monoScale, 820, 240, 162f, 200f, prepared.leftBleed, prepared.topBleed, prepared.rightBleed)
        }

        val mono2x2 = if (splitCx != null) {
            renderSplitPlateAlignedMono(prepared.fgRgba342, splitCx, 704, 704, monoScale, inset190 = false)
        } else if (splitCy != null) {
            renderHorizSplitPlateAlignedMono(prepared.fgRgba342, splitCy, 704, 704, monoScale, inset190 = false)
        } else if (prepared.domeParams != null) {
            renderBookmarkAndDomeSquareMono(prepared.fgRgba342, prepared.domeParams, 704, insetViewport = false)
        } else if (prepared.dualCornerBleed || prepared.horizSpanBleed || fullTopHeaderSpan) {
            renderDualCornerBleedSquareMono(prepared.monoAlpha432, 704, inset190 = false)
        } else {
            renderMonochromeTile(prepared.monoAlpha432, prepared.bottomBleed, monoScale, 704, 704, 338f, 424f, prepared.leftBleed, prepared.topBleed, prepared.rightBleed)
        }
        return FiveBitmaps(mono240, monoVp190, mono1x2, mono2x1, mono2x2)
    }

    /**
     * Composes a Cloud-AI redrawn bitmap (transparent SVG raster or full-bleed square image) for [targetMode],
     * merging cleanly into [baseBundle] so the other modes remain intact while respecting independent safe-zone ratios.
     */
    private data class CloudFgBleed(
        val leftBleed: Boolean,
        val rightBleed: Boolean,
        val topBleed: Boolean,
        val bottomBleed: Boolean,
        val horizSpanBleed: Boolean,
    ) {
        val hasAny: Boolean get() = leftBleed || rightBleed || topBleed || bottomBleed
    }

    private fun detectCloudForegroundBleed(fg342: Bitmap): CloudFgBleed {
        val px = IntArray(VP_N)
        fg342.getPixels(px, 0, VP, 0, 0, VP, VP)
        var leftHits = 0
        var rightHits = 0
        var topHits = 0
        var botHits = 0
        for (y in 0 until VP) {
            val ro = y * VP
            if ((0..5).any { ((px[ro + it] ushr 24) and 0xFF) >= 64 }) leftHits++
            if (((VP - 6) until VP).any { ((px[ro + it] ushr 24) and 0xFF) >= 64 }) rightHits++
        }
        for (x in 0 until VP) {
            if ((0..5).any { ((px[it * VP + x] ushr 24) and 0xFF) >= 64 }) topHits++
            if (((VP - 6) until VP).any { ((px[it * VP + x] ushr 24) and 0xFF) >= 64 }) botHits++
        }
        val minSide = (VP * 0.035f).toInt()
        val maxSide = (VP * 0.78f).toInt()
        if (leftHits > maxSide && rightHits > maxSide && topHits > maxSide && botHits > maxSide) {
            return CloudFgBleed(false, false, false, false, false)
        }
        val l = leftHits in minSide..maxSide
        val r = rightHits in minSide..maxSide
        val t = topHits in minSide..maxSide
        val b = botHits in (VP * 0.05f).toInt()..(VP * 0.85f).toInt()
        return CloudFgBleed(
            leftBleed = l,
            rightBleed = r,
            topBleed = t,
            bottomBleed = b,
            horizSpanBleed = l && r && !b && !t,
        )
    }

    private fun embed342Into432WithBleed(src342: FloatArray, bleed: CloudFgBleed): FloatArray {
        val base = embed342Into432(src342)
        if (!bleed.hasAny) return base
        val bmp = alphaArrayToBlackBitmap(base, SIZE_432, SIZE_432)
        if (bleed.leftBleed) {
            var lMinY = VP; var lMaxY = -1
            for (y in 0 until VP) {
                if ((0..5).any { src342[y * VP + it] >= 64f }) {
                    if (y < lMinY) lMinY = y; if (y > lMaxY) lMaxY = y
                }
            }
            val isThinShaft = lMaxY >= lMinY && (lMaxY - lMinY + 1) <= (VP * 0.36f).toInt()
            if (isThinShaft) {
                extendLeftBleedShaftRay(bmp, VP_OFF)
                val px4 = IntArray(TOTAL_432)
                bmp.getPixels(px4, 0, SIZE_432, 0, 0, SIZE_432, SIZE_432)
                for (i in 0 until TOTAL_432) base[i] = ((px4[i] ushr 24) and 0xFF).toFloat()
            } else {
                val refX = VP_OFF + 2
                for (y in 0 until SIZE_432) {
                    val v = base[y * SIZE_432 + refX]
                    if (v > 1f) for (x in 0..VP_OFF + 1) base[y * SIZE_432 + x] = v
                }
            }
        }
        if (bleed.rightBleed) {
            val refX = VP_OFF + VP - 3
            for (y in 0 until SIZE_432) {
                val v = base[y * SIZE_432 + refX]
                if (v > 1f) for (x in (VP_OFF + VP - 2) until SIZE_432) base[y * SIZE_432 + x] = v
            }
        }
        if (bleed.topBleed) {
            val refY = VP_OFF + 2
            for (y in 0..VP_OFF + 1) {
                System.arraycopy(base, refY * SIZE_432, base, y * SIZE_432, SIZE_432)
            }
        }
        if (bleed.bottomBleed) {
            val refY = VP_OFF + VP - 3
            for (y in (VP_OFF + VP - 2) until SIZE_432) {
                System.arraycopy(base, refY * SIZE_432, base, y * SIZE_432, SIZE_432)
            }
        }
        bmp.recycle()
        return base
    }

    private fun renderCloudSlotForeground(
        slotFg: Bitmap,
        outW: Int,
        outH: Int,
        scaleMult: Float,
        monochromeOnly: Boolean = false,
    ): Bitmap {
        val rawNorm = if (slotFg.width == outW && slotFg.height == outH) {
            slotFg
        } else {
            scaleLanczos2Premultiplied(slotFg, outW, outH, clampEdge = true)
        }
        val px0 = IntArray(outW * outH)
        rawNorm.getPixels(px0, 0, outW, 0, 0, outW, outH)
        var lHit = 0; var rHit = 0; var tHit = 0; var bHit = 0
        var minX = outW; var maxX = -1; var minY = outH; var maxY = -1
        for (y in 0 until outH) {
            val ro = y * outW
            if ((0..5).any { ((px0[ro + it] ushr 24) and 0xFF) >= 64 }) lHit++
            if (((outW - 6) until outW).any { ((px0[ro + it] ushr 24) and 0xFF) >= 64 }) rHit++
            for (x in 0 until outW) {
                if (((px0[ro + x] ushr 24) and 0xFF) >= 24) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
            }
        }
        for (x in 0 until outW) {
            if ((0..5).any { ((px0[it * outW + x] ushr 24) and 0xFF) >= 64 }) tHit++
            if (((outH - 6) until outH).any { ((px0[it * outW + x] ushr 24) and 0xFF) >= 64 }) bHit++
        }
        val lBleed = lHit >= max(6, (outH * 0.04f).toInt())
        val rBleed = rHit >= max(6, (outH * 0.04f).toInt())
        val tBleed = tHit >= max(6, (outW * 0.04f).toInt())
        val bBleed = bHit >= max(6, (outW * 0.04f).toInt())

        // ColorOS 17 Center-Crop Overscan Guard:
        // On phone grids (~2.24:1), 820x240 only exposes x in [142..678] (safe non-bleed window [198..622]),
        // and 240x820 only exposes y in [142..678] (safe non-bleed window [198..622]).
        // Auto-fit any overflowing non-bleeding text/lockup into the safe visible capsule window!
        var norm = rawNorm
        if (maxX >= minX && maxY >= minY) {
            if (outW == 820 && outH == 240) {
                if (!lBleed && !rBleed && (minX < 194 || maxX > 626)) {
                    val cw = (maxX - minX + 1).toFloat()
                    val ch = (maxY - minY + 1).toFloat()
                    val sc = min(1f, min(420f / cw, 152f / ch))
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val crop = Bitmap.createBitmap(rawNorm, minX, minY, maxX - minX + 1, maxY - minY + 1)
                    val dw = cw * sc; val dh = ch * sc
                    drawLanczos2Premultiplied(crop, fitted, (outW - dw) * 0.5f, (outH - dh) * 0.5f, dw, dh, clampEdge = false)
                    if (crop !== slotFg) crop.recycle()
                    if (rawNorm !== slotFg && rawNorm !== crop) rawNorm.recycle()
                    norm = fitted
                } else if (lBleed && !rBleed && maxX > 616) {
                    val sc = (610f / maxX.toFloat()).coerceIn(0.65f, 1f)
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val dw = outW * sc; val dh = outH * sc
                    drawLanczos2Premultiplied(rawNorm, fitted, 0f, (outH - dh) * 0.5f, dw, dh, clampEdge = false)
                    if (rawNorm !== slotFg) rawNorm.recycle()
                    norm = fitted
                } else if (rBleed && !lBleed && minX < 204) {
                    val spanFromRight = (outW - minX).toFloat()
                    val sc = (610f / spanFromRight).coerceIn(0.65f, 1f)
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val dw = outW * sc; val dh = outH * sc
                    drawLanczos2Premultiplied(rawNorm, fitted, outW - dw, (outH - dh) * 0.5f, dw, dh, clampEdge = false)
                    if (rawNorm !== slotFg) rawNorm.recycle()
                    norm = fitted
                }
            } else if (outW == 240 && outH == 820) {
                if (!tBleed && !bBleed && (minY < 194 || maxY > 626)) {
                    val cw = (maxX - minX + 1).toFloat()
                    val ch = (maxY - minY + 1).toFloat()
                    val sc = min(1f, min(152f / cw, 420f / ch))
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val crop = Bitmap.createBitmap(rawNorm, minX, minY, maxX - minX + 1, maxY - minY + 1)
                    val dw = cw * sc; val dh = ch * sc
                    drawLanczos2Premultiplied(crop, fitted, (outW - dw) * 0.5f, (outH - dh) * 0.5f, dw, dh, clampEdge = false)
                    if (crop !== slotFg) crop.recycle()
                    if (rawNorm !== slotFg && rawNorm !== crop) rawNorm.recycle()
                    norm = fitted
                } else if (tBleed && !bBleed && maxY > 616) {
                    val sc = (610f / maxY.toFloat()).coerceIn(0.65f, 1f)
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val dw = outW * sc; val dh = outH * sc
                    drawLanczos2Premultiplied(rawNorm, fitted, (outW - dw) * 0.5f, 0f, dw, dh, clampEdge = false)
                    if (rawNorm !== slotFg) rawNorm.recycle()
                    norm = fitted
                } else if (bBleed && !tBleed && minY < 204) {
                    val spanFromBot = (outH - minY).toFloat()
                    val sc = (610f / spanFromBot).coerceIn(0.65f, 1f)
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val dw = outW * sc; val dh = outH * sc
                    drawLanczos2Premultiplied(rawNorm, fitted, (outW - dw) * 0.5f, outH - dh, dw, dh, clampEdge = false)
                    if (rawNorm !== slotFg) rawNorm.recycle()
                    norm = fitted
                }
            } else if (outW == 704 && outH == 704) {
                if (!lBleed && !rBleed && !tBleed && !bBleed && (minX < 152 || maxX > 552 || minY < 152 || maxY > 552)) {
                    val cw = (maxX - minX + 1).toFloat()
                    val ch = (maxY - minY + 1).toFloat()
                    val sc = min(1f, min(376f / cw, 376f / ch))
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val crop = Bitmap.createBitmap(rawNorm, minX, minY, maxX - minX + 1, maxY - minY + 1)
                    val dw = cw * sc; val dh = ch * sc
                    drawLanczos2Premultiplied(crop, fitted, (outW - dw) * 0.5f, (outH - dh) * 0.5f, dw, dh, clampEdge = false)
                    if (crop !== slotFg) crop.recycle()
                    if (rawNorm !== slotFg && rawNorm !== crop) rawNorm.recycle()
                    norm = fitted
                } else if (lBleed && !rBleed && maxX > 560) {
                    val sc = (548f / maxX.toFloat()).coerceIn(0.72f, 1f)
                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val dw = outW * sc; val dh = outH * sc
                    drawLanczos2Premultiplied(rawNorm, fitted, 0f, (outH - dh) * 0.5f, dw, dh, clampEdge = false)
                    if (rawNorm !== slotFg) rawNorm.recycle()
                    norm = fitted
                }
            }
        }

        val scaled = if (abs(scaleMult - 1.0f) < 0.025f) {
            if (norm === slotFg) norm.copy(Bitmap.Config.ARGB_8888, false) else norm
        } else {
            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val dw = outW * scaleMult
            val dh = outH * scaleMult
            val left = when {
                lBleed && !rBleed -> 0f
                rBleed && !lBleed -> outW - dw
                else -> (outW - dw) * 0.5f
            }
            val top = when {
                tBleed && !bBleed -> 0f
                bBleed && !tBleed -> outH - dh
                else -> (outH - dh) * 0.5f
            }
            drawLanczos2Premultiplied(norm, out, left, top, dw, dh, clampEdge = false)
            if (norm !== slotFg) norm.recycle()
            out
        }
        if (!monochromeOnly) return scaled
        val mpx = IntArray(outW * outH)
        scaled.getPixels(mpx, 0, outW, 0, 0, outW, outH)
        scaled.recycle()
        for (i in mpx.indices) {
            val a = (mpx[i] ushr 24) and 0xFF
            mpx[i] = a shl 24
        }
        return Bitmap.createBitmap(mpx, outW, outH, Bitmap.Config.ARGB_8888)
    }

    fun composeFromCloudRedraw(
        aiBitmap: Bitmap,
        alreadyTransparentForeground: Boolean,
        targetMode: IconTargetMode,
        baseBundle: GeneratedStudioBundle? = null,
        config: StudioStyleConfig = StudioStyleConfig(),
        artBgBitmap: Bitmap? = null,
        multiRatioSlots: CloudMultiRatioSlots? = null,
        includeLargeTiles: Boolean = true,
    ): GeneratedStudioBundle {
        val safeAiBitmap = SafeBitmaps.ensureSoftwareArgb(aiBitmap, recycleInputIfConverted = false)
        val ownsSafeAi = safeAiBitmap !== aiBitmap
        try {
            val effectiveBase = baseBundle ?: emptyStubBundle
            if (targetMode == IconTargetMode.ART_PLUS && alreadyTransparentForeground && artBgBitmap != null && !artBgBitmap.isRecycled) {
                val safeArtBg = SafeBitmaps.ensureSoftwareArgb(artBgBitmap, recycleInputIfConverted = false)
                try {
                    val fg342 = Bitmap.createScaledBitmap(safeAiBitmap, VP, VP, true)
                    val bleed = detectCloudForegroundBleed(fg342)
                    val artMult = (config.artSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
                    val baseFg2x2 = if (bleed.hasAny) {
                        placeBleedMaster(
                            src342 = fg342,
                            masterSize = MASTER_SIZE,
                            scaleMultiplier = artMult,
                            isFullBleed = false,
                            leftBleed = bleed.leftBleed,
                            bottomBleed = bleed.bottomBleed,
                            topBleed = bleed.topBleed,
                            rightBleed = bleed.rightBleed,
                        )
                    } else {
                        placeCenteredOpticalMaster(fg342, MASTER_SIZE, config.artSafeRatio)
                    }
                    val recFg240 = scaleLanczos2Premultiplied(baseFg2x2, 240, 240, clampEdge = true)
                    val recFg2x2: Bitmap
                    val recFg1x2: Bitmap
                    val recFg2x1: Bitmap
                    if (includeLargeTiles) {
                        recFg2x2 = multiRatioSlots?.fg2x2?.takeIf { !it.isRecycled }?.let { s22 ->
                            baseFg2x2.recycle()
                            renderCloudSlotForeground(s22, MASTER_SIZE, MASTER_SIZE, artMult)
                        } ?: baseFg2x2
                        recFg1x2 = multiRatioSlots?.fg1x2?.takeIf { !it.isRecycled }?.let { s12 ->
                            renderCloudSlotForeground(s12, 240, 820, artMult)
                        } ?: buildColorCapsule(
                            fg342 = fg342,
                            canvasW = 240,
                            canvasH = 820,
                            bottomBleed = bleed.bottomBleed,
                            isFullBleedIllustration = false,
                            scaleMultiplier = artMult,
                            leftBleed = bleed.leftBleed,
                            topBleed = bleed.topBleed,
                            horizSpanBleed = bleed.horizSpanBleed,
                            rightBleed = bleed.rightBleed,
                        )
                        recFg2x1 = multiRatioSlots?.fg2x1?.takeIf { !it.isRecycled }?.let { s21 ->
                            renderCloudSlotForeground(s21, 820, 240, artMult)
                        } ?: buildColorCapsule(
                            fg342 = fg342,
                            canvasW = 820,
                            canvasH = 240,
                            bottomBleed = bleed.bottomBleed,
                            isFullBleedIllustration = false,
                            scaleMultiplier = artMult,
                            leftBleed = bleed.leftBleed,
                            topBleed = bleed.topBleed,
                            horizSpanBleed = bleed.horizSpanBleed,
                            rightBleed = bleed.rightBleed,
                        )
                    } else {
                        baseFg2x2.recycle()
                        recFg2x2 = stubBitmap1x1
                        recFg1x2 = stubBitmap1x1
                        recFg2x1 = stubBitmap1x1
                    }
                    if (fg342 !== safeAiBitmap) fg342.recycle()

                    val recBg240 = scaleLanczos2Premultiplied(safeArtBg, 240, 240, clampEdge = true)
                    val recBg2x2: Bitmap
                    val recBg1x2: Bitmap
                    val recBg2x1: Bitmap
                    if (includeLargeTiles) {
                        val topC = safeArtBg.getPixel(safeArtBg.width / 2, (safeArtBg.height * 0.12f).toInt().coerceIn(0, safeArtBg.height - 1))
                        val botC = safeArtBg.getPixel(safeArtBg.width / 2, (safeArtBg.height * 0.88f).toInt().coerceIn(0, safeArtBg.height - 1))
                        recBg2x2 = multiRatioSlots?.bg2x2?.takeIf { !it.isRecycled }?.let {
                            scaleLanczos2Premultiplied(it, 704, 704, clampEdge = true)
                        } ?: scaleLanczos2Premultiplied(safeArtBg, 704, 704, clampEdge = true)
                        recBg1x2 = multiRatioSlots?.bg1x2?.takeIf { !it.isRecycled }?.let {
                            scaleLanczos2Premultiplied(it, 240, 820, clampEdge = true)
                        } ?: buildCleanGradientPlate(topC, botC, 240, 820)
                        recBg2x1 = multiRatioSlots?.bg2x1?.takeIf { !it.isRecycled }?.let {
                            scaleLanczos2Premultiplied(it, 820, 240, clampEdge = true)
                        } ?: buildCleanGradientPlate(topC, botC, 820, 240)
                    } else {
                        recBg2x2 = stubBitmap1x1
                        recBg1x2 = stubBitmap1x1
                        recBg2x1 = stubBitmap1x1
                    }

                    val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    return effectiveBase.copy(
                        artPreview240 = compositeFgOverBg(recBg240, recFg240, filterPaint),
                        recFg240 = recFg240,
                        recFg1x2 = recFg1x2,
                        recFg2x1 = recFg2x1,
                        recFg2x2 = recFg2x2,
                        recBg240 = recBg240,
                        recBg1x2 = recBg1x2,
                        recBg2x1 = recBg2x1,
                        recBg2x2 = recBg2x2,
                    )
                } finally {
                    if (safeArtBg !== artBgBitmap) safeArtBg.recycle()
                }
            }
            if (targetMode == IconTargetMode.MONET && alreadyTransparentForeground) {
                val s342 = Bitmap.createScaledBitmap(safeAiBitmap, VP, VP, true)
                val bleed = detectCloudForegroundBleed(s342)
                val px = IntArray(VP_N)
                s342.getPixels(px, 0, VP, 0, 0, VP, VP)
                if (s342 !== safeAiBitmap) s342.recycle()
                val alpha342 = FloatArray(VP_N) { ((px[it] ushr 24) and 0xFF).toFloat() }
                val mono432 = embed342Into432WithBleed(alpha342, bleed)
                val monoScale = (config.monetSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
                val m240 = renderMonochromeTile(
                    monoAlpha432 = mono432,
                    bottomBleed = bleed.bottomBleed,
                    glyphScale = monoScale,
                    canvasW = 240,
                    canvasH = 240,
                    targetBox = 116f,
                    maxBox = 152f,
                    leftBleed = bleed.leftBleed,
                    topBleed = bleed.topBleed,
                    rightBleed = bleed.rightBleed,
                )
                val mVp190 = Bitmap.createBitmap(m240, 25, 25, 190, 190)
                val m1x2 = multiRatioSlots?.fg1x2?.takeIf { !it.isRecycled }?.let { s12 ->
                    renderCloudSlotForeground(s12, 240, 820, monoScale, monochromeOnly = true)
                } ?: renderMonochromeTile(
                    monoAlpha432 = mono432,
                    bottomBleed = bleed.bottomBleed,
                    glyphScale = monoScale,
                    canvasW = 240,
                    canvasH = 820,
                    targetBox = 162f,
                    maxBox = 200f,
                    leftBleed = bleed.leftBleed,
                    topBleed = bleed.topBleed,
                    rightBleed = bleed.rightBleed,
                )
                val m2x1 = multiRatioSlots?.fg2x1?.takeIf { !it.isRecycled }?.let { s21 ->
                    renderCloudSlotForeground(s21, 820, 240, monoScale, monochromeOnly = true)
                } ?: renderMonochromeTile(
                    monoAlpha432 = mono432,
                    bottomBleed = bleed.bottomBleed,
                    glyphScale = monoScale,
                    canvasW = 820,
                    canvasH = 240,
                    targetBox = 162f,
                    maxBox = 200f,
                    leftBleed = bleed.leftBleed,
                    topBleed = bleed.topBleed,
                    rightBleed = bleed.rightBleed,
                )
                val m2x2 = multiRatioSlots?.fg2x2?.takeIf { !it.isRecycled }?.let { s22 ->
                    renderCloudSlotForeground(s22, 704, 704, monoScale, monochromeOnly = true)
                } ?: renderMonochromeTile(
                    monoAlpha432 = mono432,
                    bottomBleed = bleed.bottomBleed,
                    glyphScale = monoScale,
                    canvasW = 704,
                    canvasH = 704,
                    targetBox = 338f,
                    maxBox = 424f,
                    leftBleed = bleed.leftBleed,
                    topBleed = bleed.topBleed,
                    rightBleed = bleed.rightBleed,
                )
                return effectiveBase.copy(
                    monochrome240 = m240,
                    monoViewport190 = mVp190,
                    monochrome1x2 = m1x2,
                    monochrome2x1 = m2x1,
                    monochrome2x2 = m2x2,
                )
            }
            if (targetMode == IconTargetMode.DARK && alreadyTransparentForeground) {
                val fg342 = Bitmap.createScaledBitmap(safeAiBitmap, VP, VP, true)
                val bleed = detectCloudForegroundBleed(fg342)
                val mult = (config.darkSafeRatio / 0.72f).coerceIn(0.60f, 1.55f)
                val base704 = if (bleed.hasAny) {
                    placeBleedMaster(
                        src342 = fg342,
                        masterSize = MASTER_SIZE,
                        scaleMultiplier = mult,
                        isFullBleed = false,
                        leftBleed = bleed.leftBleed,
                        bottomBleed = bleed.bottomBleed,
                        topBleed = bleed.topBleed,
                        rightBleed = bleed.rightBleed,
                    )
                } else {
                    placeCenteredOpticalMaster(fg342, MASTER_SIZE, config.darkSafeRatio)
                }
                val fg240 = scaleLanczos2Premultiplied(base704, 240, 240, clampEdge = true)
                val master704 = multiRatioSlots?.fg2x2?.takeIf { !it.isRecycled }?.let { s22 ->
                    base704.recycle()
                    renderCloudSlotForeground(s22, MASTER_SIZE, MASTER_SIZE, mult)
                } ?: base704
                val nsd = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also {
                    Canvas(it).apply {
                        drawColor(config.darkBgColor)
                        drawBitmap(fg240, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    }
                }
                val darkPack = renderOfficialDarkComposite240(fg240)
                val n1x2 = multiRatioSlots?.fg1x2?.takeIf { !it.isRecycled }?.let { s12 ->
                    renderCloudSlotForeground(s12, 240, 820, mult)
                } ?: buildColorCapsule(
                    fg342 = fg342,
                    canvasW = 240,
                    canvasH = 820,
                    bottomBleed = bleed.bottomBleed,
                    isFullBleedIllustration = false,
                    scaleMultiplier = mult,
                    leftBleed = bleed.leftBleed,
                    topBleed = bleed.topBleed,
                    horizSpanBleed = bleed.horizSpanBleed,
                    rightBleed = bleed.rightBleed,
                )
                val n2x1 = multiRatioSlots?.fg2x1?.takeIf { !it.isRecycled }?.let { s21 ->
                    renderCloudSlotForeground(s21, 820, 240, mult)
                } ?: buildColorCapsule(
                    fg342 = fg342,
                    canvasW = 820,
                    canvasH = 240,
                    bottomBleed = bleed.bottomBleed,
                    isFullBleedIllustration = false,
                    scaleMultiplier = mult,
                    leftBleed = bleed.leftBleed,
                    topBleed = bleed.topBleed,
                    horizSpanBleed = bleed.horizSpanBleed,
                    rightBleed = bleed.rightBleed,
                )
                if (fg342 !== safeAiBitmap) fg342.recycle()
                return effectiveBase.copy(
                    nsd240 = nsd,
                    darkPack240 = darkPack,
                    recNight240 = fg240,
                    recNight1x2 = n1x2,
                    recNight2x1 = n2x1,
                    recNight2x2 = master704,
                )
            }

            val prev240 = Bitmap.createScaledBitmap(safeAiBitmap, 240, 240, true)
            val syntheticLayers = if (alreadyTransparentForeground) {
                val fg432 = Bitmap.createBitmap(SIZE_432, SIZE_432, Bitmap.Config.ARGB_8888)
                val s300 = Bitmap.createScaledBitmap(safeAiBitmap, 300, 300, true)
                Canvas(fg432).drawBitmap(s300, 66f, 66f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                if (s300 !== safeAiBitmap) s300.recycle()
                RawIconLayers(fg432 = fg432, bg432 = null, full432 = fg432, legacy432 = null, preview240 = prev240)
            } else {
                val leg432 = Bitmap.createScaledBitmap(safeAiBitmap, SIZE_432, SIZE_432, true)
                RawIconLayers(fg432 = null, bg432 = null, full432 = null, legacy432 = leg432, preview240 = prev240)
            }

            val effectiveLargeTiles = if (targetMode == IconTargetMode.ART_PLUS) includeLargeTiles else true
            val prep = prepareLayers(syntheticLayers, targetMode = targetMode, includeLargeTiles = effectiveLargeTiles)
            return try {
                recomposeSingleMode(prep, effectiveBase, targetMode, config, includeLargeTiles = effectiveLargeTiles)
            } finally {
                prep.recycle(includePlates = targetMode != IconTargetMode.ART_PLUS)
                syntheticLayers.fg432?.recycle()
                syntheticLayers.legacy432?.let { if (it !== safeAiBitmap) it.recycle() }
                if (prev240 !== safeAiBitmap) prev240.recycle()
            }
        } finally {
            if (ownsSafeAi) safeAiBitmap.recycle()
        }
    }

    private fun placeBleedMaster(
        src342: Bitmap,
        masterSize: Int,
        scaleMultiplier: Float,
        isFullBleed: Boolean,
        leftBleed: Boolean = false,
        bottomBleed: Boolean = true,
        topBleed: Boolean = false,
        rightBleed: Boolean = false,
    ): Bitmap {
        // Seal any 1..8px sub-rim gap at bottom/left/right/top so ART+ and Dark bleed icons never expose a background seam strip!
        val workSrc = if (!isFullBleed && (bottomBleed || leftBleed || rightBleed || topBleed)) {
            val w = src342.width; val h = src342.height
            val spx = IntArray(w * h)
            src342.getPixels(spx, 0, w, 0, 0, w, h)
            var minXb = w; var maxXb = -1; var maxYb = -1; var minYb = h
            var rightRimHits = 0
            for (i in spx.indices) {
                if (((spx[i] ushr 24) and 0xFF) >= 96) {
                    val y = i / w; val x = i % w
                    if (x < minXb) minXb = x
                    if (x > maxXb) maxXb = x
                    if (y > maxYb) maxYb = y
                    if (y < minYb) minYb = y
                    if (x >= w - 12) rightRimHits++
                }
            }
            var mod = false
            if (bottomBleed && maxYb in (h - 14) until (h - 1)) {
                val srcRow = (maxYb - 1).coerceAtLeast(0)
                for (y in maxYb until h) System.arraycopy(spx, srcRow * w, spx, y * w, w)
                mod = true
            }
            if ((rightBleed || (bottomBleed && rightRimHits >= (h * 0.20f).toInt())) && maxXb in (w - 14) until (w - 1)) {
                val srcCol = (maxXb - 1).coerceAtLeast(0)
                for (y in 0 until h) {
                    val v = spx[y * w + srcCol]
                    for (x in maxXb until w) spx[y * w + x] = v
                }
                mod = true
            }
            if (bottomBleed && minXb in 1..12) {
                var leftRimHits = 0
                for (y in 0 until h) if (((spx[y * w + minXb] ushr 24) and 0xFF) >= 96) leftRimHits++
                if (leftRimHits >= (h * 0.16f).toInt()) {
                    val srcCol = (minXb + 1).coerceAtMost(w - 1)
                    for (y in 0 until h) {
                        val v = spx[y * w + srcCol]
                        for (x in 0..minXb) spx[y * w + x] = v
                    }
                    mod = true
                }
            }
            if (topBleed && minYb in 1..12) {
                val srcRow = (minYb + 1).coerceAtMost(h - 1)
                for (y in 0..minYb) System.arraycopy(spx, srcRow * w, spx, y * w, w)
                mod = true
            }
            if (leftBleed && minXb in 1..12) {
                val srcCol = (minXb + 1).coerceAtMost(w - 1)
                for (y in 0 until h) {
                    val v = spx[y * w + srcCol]
                    for (x in 0..minXb) spx[y * w + x] = v
                }
                mod = true
            }
            if (mod) Bitmap.createBitmap(spx, w, h, Bitmap.Config.ARGB_8888) else src342
        } else src342

        if (isFullBleed || abs(scaleMultiplier - 1.0f) < 0.03f) {
            val res = scaleLanczos2Premultiplied(workSrc, masterSize, masterSize, clampEdge = true)
            if (workSrc !== src342) workSrc.recycle()
            return res
        }
        val out = Bitmap.createBitmap(masterSize, masterSize, Bitmap.Config.ARGB_8888)
        val dstSize = (masterSize * scaleMultiplier).coerceIn(masterSize * 0.65f, masterSize * 1.25f)
        val left = when {
            leftBleed && !topBleed -> 0f
            rightBleed && !bottomBleed && !topBleed -> masterSize - dstSize
            else -> (masterSize - dstSize) / 2f
        }
        val top = when {
            topBleed && !bottomBleed -> 0f
            (leftBleed || rightBleed) && !bottomBleed -> (masterSize - dstSize) / 2f
            else -> masterSize - dstSize
        }
        drawLanczos2Premultiplied(workSrc, out, left, top, dstSize, dstSize, clampEdge = false)
        if (workSrc !== src342) workSrc.recycle()
        return out
    }

    // -----------------------------------------------------------------------
    // Layer & Plate Analysis (U²-Netp ONNX + v3.0 Segmentation & 牛皮癣 Stripper)
    // -----------------------------------------------------------------------

    private fun analyzeLayers(layers: RawIconLayers, stripPromoClutter: Boolean): AiAnalysis {
        // 1. Check Adaptive <foreground> first when genuinely pre-cutout transparent glyph
        layers.fg432?.let { fg432 ->
            val px432 = IntArray(TOTAL_432)
            fg432.getPixels(px432, 0, SIZE_432, 0, 0, SIZE_432, SIZE_432)

            var vpCnt = 0
            var vpOpaque = 0
            for (y in 45 until 387) {
                val ro = y * SIZE_432
                for (x in 45 until 387) {
                    vpCnt++
                    if (((px432[ro + x] ushr 24) and 0xFF) > 128) vpOpaque++
                }
            }
            val opaqueRatio = vpOpaque.toFloat() / max(1, vpCnt).toFloat()

            if (opaqueRatio in 0.015f..0.82f) {
                // Check if <foreground> is a pre-cutout bottom-bleed bust drawn strictly inside Android's 72dp [72..360] viewport
                // with a flat horizontal cut at y ~ 360 (e.g. #27 Taptap Send woodpecker bust stopping at y=359)!
                var fgMinX = SIZE_432; var fgMaxX = -1; var fgMinY = SIZE_432; var fgMaxY = -1
                var leftEdgeZeroHits = 0; var rightEdgeZeroHits = 0
                for (y4 in 0 until SIZE_432) {
                    val ro4 = y4 * SIZE_432
                    if (((px432[ro4 + 1] ushr 24) and 0xFF) > 150) leftEdgeZeroHits++
                    if (((px432[ro4 + SIZE_432 - 2] ushr 24) and 0xFF) > 150) rightEdgeZeroHits++
                    for (x4 in 0 until SIZE_432) {
                        if (((px432[ro4 + x4] ushr 24) and 0xFF) > 128) {
                            if (x4 < fgMinX) fgMinX = x4; if (x4 > fgMaxX) fgMaxX = x4
                            if (y4 < fgMinY) fgMinY = y4; if (y4 > fgMaxY) fgMaxY = y4
                        }
                    }
                }
                val trueLeftCanvasBleed = leftEdgeZeroHits >= 10 && rightEdgeZeroHits < 4 && fgMaxY < 382
                // Detect unclipped asymmetric overscan protrusions inside [4..44] or [388..427] (#47 京东 Joy's floppy left ear at x=17..344!)
                // so we preserve 100% of the ear AND horizontally center the mascot instead of slicing at x=45!
                val hasUnclippedOverscanEar = !trueLeftCanvasBleed && rightEdgeZeroHits < 4 && fgMinX in 4..43 && fgMaxX <= 415 && (fgMaxX - fgMinX) <= 376
                var botCutRowCnt = 0
                if (fgMaxY in 353..363) {
                    val chkY = (fgMaxY - 2).coerceIn(0, SIZE_432 - 1)
                    for (x4 in 72 until 360) if (((px432[chkY * SIZE_432 + x4] ushr 24) and 0xFF) > 160) botCutRowCnt++
                }
                val is72dpBottomBust = fgMinX >= 68 && fgMaxX <= 364 && fgMinY >= 78 && fgMaxY in 353..363 &&
                    botCutRowCnt >= max(24, ((fgMaxX - fgMinX + 1) * 0.35f).toInt())
                val fg342 = when {
                    is72dpBottomBust -> {
                        val vp288 = Bitmap.createBitmap(fg432, 72, 72, 288, 288)
                        val s342 = scaleLanczos2Premultiplied(vp288, VP, VP, clampEdge = true)
                        if (s342 !== vp288) vp288.recycle()
                        s342
                    }
                    trueLeftCanvasBleed -> {
                        // Preserve full [0..366] left-overscan shaft (#36 Steam) while centering crank joint optically!
                        val winSz = 366
                        val y0Win = ((fgMinY + fgMaxY - winSz) / 2).coerceIn(0, SIZE_432 - winSz)
                        val vpLeft = Bitmap.createBitmap(fg432, 0, y0Win, winSz, winSz)
                        val s342 = scaleLanczos2Premultiplied(vpLeft, VP, VP, clampEdge = true)
                        if (s342 !== vpLeft) vpLeft.recycle()
                        s342
                    }
                    hasUnclippedOverscanEar -> {
                        val spanX = fgMaxX - fgMinX + 1
                        val winSz = max(VP, spanX + 44).coerceAtMost(SIZE_432)
                        val cx432 = (fgMinX + fgMaxX) * 0.5f
                        val winX0 = (cx432 - winSz * 0.5f).roundToInt().coerceIn(0, SIZE_432 - winSz)
                        val winY0 = if (fgMaxY >= 385) (387 - winSz).coerceIn(0, SIZE_432 - winSz) else ((SIZE_432 - winSz) / 2)
                        val vpEar = Bitmap.createBitmap(fg432, winX0, winY0, winSz, winSz)
                        val s342 = scaleLanczos2Premultiplied(vpEar, VP, VP, clampEdge = true)
                        if (s342 !== vpEar && vpEar !== fg432) vpEar.recycle()
                        s342
                    }
                    else -> Bitmap.createBitmap(fg432, 45, 45, VP, VP)
                }
                val px = IntArray(VP_N)
                fg342.getPixels(px, 0, VP, 0, 0, VP, VP)

                // Strip peripheral decorative halftone dots baked into <foreground> (e.g. 红果免费漫剧 com.kylin.read yellow corner dots!)
                // so the central emblem stays centered and triggers clean Dark/Monet adaptation!
                run {
                    val fgSolid = BooleanArray(VP_N) { ((px[it] ushr 24) and 0xFF) >= 88 }
                    val (dLbl, dNum, dCnt) = labelComponents(fgSolid, VP, VP)
                    if (dNum >= 9) {
                        var mainDCid = 1
                        var totOp = 0
                        for (c in 1..dNum) {
                            totOp += dCnt[c]
                            if (dCnt[c] > dCnt[mainDCid]) mainDCid = c
                        }
                        val mainDArea = dCnt[mainDCid]
                        if (mainDArea >= 5000 && mainDArea >= totOp * 0.60f) {
                            val mainNear = dilate(BooleanArray(VP_N) { dLbl[it] == mainDCid }, VP, VP, 5)
                            val dotThresh = min(380, max(32, mainDArea / 110))
                            val killDot = BooleanArray(dNum + 1)
                            var dotCount = 0
                            for (c in 1..dNum) {
                                if (c == mainDCid || dCnt[c] > dotThresh) continue
                                var touchesMain = false
                                for (i in 0 until VP_N) if (dLbl[i] == c && mainNear[i]) { touchesMain = true; break }
                                if (!touchesMain) {
                                    killDot[c] = true
                                    dotCount++
                                }
                            }
                            if (dotCount >= 6) {
                                var mainChromCnt = 0
                                for (i in 0 until VP_N) {
                                    if (dLbl[i] == mainDCid) {
                                        val cc = px[i]
                                        if (maxOf(Color.red(cc), Color.green(cc), Color.blue(cc)) - minOf(Color.red(cc), Color.green(cc), Color.blue(cc)) > 75) {
                                            mainChromCnt++
                                        }
                                    }
                                }
                                val stripRimHalftone = mainChromCnt < mainDArea * 0.05f
                                val keptSolid = BooleanArray(VP_N) { idx ->
                                    if (dLbl[idx] == 0 || killDot[dLbl[idx]]) false
                                    else if (stripRimHalftone) {
                                        val cc = px[idx]
                                        (maxOf(Color.red(cc), Color.green(cc), Color.blue(cc)) - minOf(Color.red(cc), Color.green(cc), Color.blue(cc))) <= 70
                                    } else true
                                }
                                val keptGuard = dilate(keptSolid, VP, VP, 1)
                                for (i in 0 until VP_N) if (!keptGuard[i]) px[i] = 0
                                fg342.setPixels(px, 0, VP, 0, 0, VP, VP)
                            }
                        }
                    }
                }

                // Clean baked Material / Image Asset Studio cast, contact & ambient shadows and sloppy white rim halos on <foreground>:
                // Unmixes shadow/plate contamination from the 1-2px AA boundary while preserving intentional dual-tone >=50% layers!
                val stripCastShadow = cleanAdaptiveForegroundShadowsAndHalos(px)
                fg342.setPixels(px, 0, VP, 0, 0, VP, VP)

                val rawBin = pruneLowAlphaDetachedFgWisps(
                    mask = BooleanArray(VP_N) { ((px[it] ushr 24) and 0xFF) > 26 },
                    px = px,
                )
                val (cleanBin, strippedTags) = if (stripPromoClutter) {
                    pruneClutterComponents(rawBin, VP, VP, preserveFineDots = true, fromCleanFgLayer = true)
                } else {
                    rawBin to emptyList()
                }

                var minX = VP; var maxX = -1; var minY = VP; var maxY = -1; var fgArea = 0
                val lums = ArrayList<Float>()
                for (i in 0 until VP_N) {
                    if (cleanBin[i]) {
                        fgArea++
                        val y = i / VP; val x = i % VP
                        if (x < minX) minX = x; if (x > maxX) maxX = x
                        if (y < minY) minY = y; if (y > maxY) maxY = y
                        val c = px[i]
                        lums.add(0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c))
                    }
                }
                val bboxArea = max(1, (maxX - minX + 1) * (maxY - minY + 1))
                val bboxFill = fgArea.toFloat() / bboxArea.toFloat()
                val filled = fillHoles(cleanBin, VP, VP)
                var holeCnt = 0
                for (i in 0 until VP_N) if (filled[i] && !cleanBin[i]) holeCnt++
                val holeRatio = holeCnt.toFloat() / max(1, fgArea).toFloat()
                val lumStd = stdFloat(lums)

                if (opaqueRatio > 0.34f && bboxFill > 0.80f && holeRatio < 0.02f && lumStd > 18f) {
                    // Check if <foreground> is an inset 72dp [72..360] square card (e.g. Taptap Send, NekokoLPA)
                    // surrounded by transparent outer bleed inside [45..387]; normalizing to 342x342 preserves full bottom bleed!
                    var cMinX = SIZE_432; var cMaxX = -1; var cMinY = SIZE_432; var cMaxY = -1
                    for (y4 in 0 until SIZE_432) {
                        val ro4 = y4 * SIZE_432
                        for (x4 in 0 until SIZE_432) {
                            if (((px432[ro4 + x4] ushr 24) and 0xFF) > 160) {
                                if (x4 < cMinX) cMinX = x4; if (x4 > cMaxX) cMaxX = x4
                                if (y4 < cMinY) cMinY = y4; if (y4 > cMaxY) cMaxY = y4
                            }
                        }
                    }
                    val isInset72Card = cMinX in 26..86 && cMaxX in 345..406 && cMinY in 26..86 && cMaxY in 345..406 &&
                        (cMinX > 24 || cMaxX < 407 || cMinY > 24 || cMaxY < 407)
                    if (isInset72Card) {
                        fg342.recycle()
                        val botShadowTrim = if ((cMaxY - 216) - (216 - cMinY) >= 5) 8 else 3
                        val x0Card = (cMinX + 4).coerceIn(28, SIZE_432 - 32)
                        val y0Card = (cMinY + 4).coerceIn(28, SIZE_432 - 32)
                        val x1Card = (cMaxX + 1 - 4).coerceAtLeast(x0Card + 32)
                        val y1Card = (cMaxY + 1 - botShadowTrim).coerceAtLeast(y0Card + 32)
                        val vpCard = Bitmap.createBitmap(fg432, x0Card, y0Card, x1Card - x0Card, y1Card - y0Card)
                        val norm342 = scaleLanczos2Premultiplied(vpCard, VP, VP, clampEdge = true)
                        if (norm342 !== vpCard && vpCard !== fg432) vpCard.recycle()
                        val normPx = IntArray(VP_N)
                        norm342.getPixels(normPx, 0, VP, 0, 0, VP, VP)
                        val validCard = BooleanArray(VP_N) { ((normPx[it] ushr 24) and 0xFF) > 128 }
                        val res = segmentPlate342(norm342, validCard, stripPromoClutter)
                        norm342.recycle()
                        return res
                    }
                    val res = segmentPlate342(fg342, cleanBin, stripPromoClutter)
                    fg342.recycle()
                    return res
                }

                // If <background> itself contains a distinct concentric circular ring/badge behind <foreground> (e.g. #1 Animeko sky-blue ring + white disc around 'あ'),
                // segment the full composite so the ring is preserved in Dark, ART+, and Monet!
                if (layers.bg432 != null && layers.full432 != null && bgHasCentralEmblemRing(layers.bg432)) {
                    fg342.recycle()
                    val fullVp = Bitmap.createBitmap(layers.full432, 45, 45, VP, VP)
                    val fullPx = IntArray(VP_N)
                    fullVp.getPixels(fullPx, 0, VP, 0, 0, VP, VP)
                    val validFull = BooleanArray(VP_N) { ((fullPx[it] ushr 24) and 0xFF) > 128 }
                    val res = segmentPlate342(fullVp, validFull, stripPromoClutter)
                    fullVp.recycle()
                    return res
                }

                val bgInfo = analyzeAdaptiveBackground(layers.bg432, layers.full432, px432, stripPromoClutter)
                val allTags = ArrayList<String>().apply {
                    addAll(strippedTags)
                    if (bgInfo.hadPromoBanner) add("背景层促销横幅")
                }

                if (stripPromoClutter && bgInfo.hadPromoBanner && layers.full432 != null) {
                    val fullVp = Bitmap.createBitmap(layers.full432, 45, 45, VP, VP)
                    val fullPx = IntArray(VP_N)
                    fullVp.getPixels(fullPx, 0, VP, 0, 0, VP, VP)
                    val aiProb = runCatching { predictSaliency342(fullVp) }.getOrNull()
                    val bannerRes = tryStripPlatePromoBanner(fullPx, BooleanArray(VP_N) { true }, aiProb)
                    fullVp.recycle()
                    if (bannerRes != null) {
                        fg342.recycle()
                        return bannerRes
                    }
                }

                val guard = dilate(cleanBin, VP, VP, 2)
                val cleanPx = IntArray(VP_N)
                val softSil = FloatArray(VP_N)
                for (i in 0 until VP_N) {
                    if (guard[i]) {
                        cleanPx[i] = px[i]
                        softSil[i] = ((px[i] ushr 24) and 0xFF) / 255f
                    }
                }
                val cleanFg342 = Bitmap.createBitmap(cleanPx, VP, VP, Bitmap.Config.ARGB_8888)
                fg342.recycle()

                var botHit = 0; var botTot = 0
                for (y in (VP - 12) until VP) {
                    for (x in (VP * 0.22f).toInt() until (VP * 0.78f).toInt()) {
                        botTot++
                        if (cleanBin[y * VP + x]) botHit++
                    }
                }
                var topHit = 0; var topTot = 0
                for (y in 0 until 12) {
                    for (x in 0 until VP) {
                        topTot++
                        if (cleanBin[y * VP + x]) topHit++
                    }
                }
                val bottomBleed = (botHit.toFloat() / max(1, botTot).toFloat()) > 0.24f &&
                    (topHit.toFloat() / max(1, topTot).toFloat()) < 0.03f
                val fullWidthTopHeaderBand = !bottomBleed &&
                    (topHit.toFloat() / max(1, topTot).toFloat()) >= 0.90f
                var lowerRightHit = 0
                for (y in (VP * 0.26f).toInt() until VP) {
                    if ((VP - 4 until VP).any { cleanBin[y * VP + it] }) lowerRightHit++
                }
                val hasRightBleed = fullWidthTopHeaderBand || lowerRightHit >= (VP * 0.08f).toInt()

                // Detect genuine left-canvas edge bleed (#36 Steam piston arm bleeding across x=0!) vs full-width top header band (#38 AlipayHK)
                val hasLeftBleed = trueLeftCanvasBleed || fullWidthTopHeaderBand

                val (tonal342, kind) = computeFgLayerTonalAlpha(
                    cleanPx,
                    softSil,
                    bgInfo.hasBg,
                    Color.red(bgInfo.medColor).toFloat(),
                    Color.green(bgInfo.medColor).toFloat(),
                    Color.blue(bgInfo.medColor).toFloat(),
                )

                val mono432 = if (hasLeftBleed) {
                    val soft432 = FloatArray(TOTAL_432)
                    for (i in 0 until TOTAL_432) {
                        val c = px432[i]
                        val a = (c ushr 24) and 0xFF
                        if (stripCastShadow && a < 118 && (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) < 58f) {
                            soft432[i] = 0f
                        } else {
                            soft432[i] = a / 255f
                        }
                    }
                    computeFgLayerTonalAlpha(
                        px432,
                        soft432,
                        bgInfo.hasBg,
                        Color.red(bgInfo.medColor).toFloat(),
                        Color.green(bgInfo.medColor).toFloat(),
                        Color.blue(bgInfo.medColor).toFloat(),
                    ).first
                } else {
                    embed342Into432(tonal342)
                }

                val brandCol = vibrantOrNull(bgInfo.medColor) ?: extractVibrantFromPixels(cleanPx)
                return AiAnalysis(
                    fgRgba342 = cleanFg342,
                    monoAlpha432 = mono432,
                    plateTopColor = bgInfo.topColor,
                    plateBotColor = bgInfo.botColor,
                    brandColorOrNull = brandCol,
                    bottomBleed = bottomBleed,
                    leftBleed = hasLeftBleed,
                    topBleed = fullWidthTopHeaderBand,
                    rightBleed = hasRightBleed,
                    isFullBleedIllustration = false,
                    glyphScale = 1.0f,
                    strategy = "fg_$kind",
                    detectedClutterTags = allTags,
                )
            }
        }

        // 2. Full composite [45:387] or Legacy icon normalized to 342x342
        // When an APK has an empty <foreground> and puts a full-432 portrait card inside <background> (#50 小豆 mouth/chin at y=382..406!),
        // include up to y=408 so her smile and chin are never sliced off at y=387!
        val plate342 = when {
            layers.full432 != null -> {
                val f4 = layers.full432
                val f4Px = IntArray(TOTAL_432)
                f4.getPixels(f4Px, 0, SIZE_432, 0, 0, SIZE_432, SIZE_432)
                val topC4 = f4Px[48 * SIZE_432 + 216]
                val botC4 = f4Px[402 * SIZE_432 + 216]
                val sideC4 = f4Px[216 * SIZE_432 + 410]
                val dTopSide = pdist(Color.red(topC4).toFloat(), Color.green(topC4).toFloat(), Color.blue(topC4).toFloat(), Color.red(sideC4).toFloat(), Color.green(sideC4).toFloat(), Color.blue(sideC4).toFloat())
                val dTopBot = pdist(Color.red(topC4).toFloat(), Color.green(topC4).toFloat(), Color.blue(topC4).toFloat(), Color.red(botC4).toFloat(), Color.green(botC4).toFloat(), Color.blue(botC4).toFloat())
                val fgEmpty = layers.fg432 == null || run {
                    val fgChk = IntArray(TOTAL_432)
                    layers.fg432.getPixels(fgChk, 0, SIZE_432, 0, 0, SIZE_432, SIZE_432)
                    var op = 0
                    for (yy in 80..350 step 12) for (xx in 80..350 step 12) if (Color.alpha(fgChk[yy * SIZE_432 + xx]) > 64) op++
                    op < 3
                }
                if (fgEmpty && dTopSide < 24f && dTopBot > 48f) {
                    val vp380 = Bitmap.createBitmap(f4, 26, 28, 380, 380)
                    val s342 = scaleLanczos2Premultiplied(vp380, VP, VP, clampEdge = true)
                    if (s342 !== vp380) vp380.recycle()
                    s342
                } else {
                    Bitmap.createBitmap(f4, 45, 45, VP, VP)
                }
            }
            layers.legacy432 != null -> Bitmap.createScaledBitmap(layers.legacy432, VP, VP, true)
            else -> Bitmap.createScaledBitmap(layers.preview240, VP, VP, true)
        }
        val px = IntArray(VP_N)
        plate342.getPixels(px, 0, VP, 0, 0, VP, VP)
        val validPlate = BooleanArray(VP_N) { ((px[it] ushr 24) and 0xFF) > 128 }
        val res = segmentPlate342(plate342, validPlate, stripPromoClutter)
        if (plate342 !== layers.legacy432 && plate342 !== layers.preview240) plate342.recycle()
        return res
    }

    private fun predictSaliency342(bmp342: Bitmap): FloatArray? {
        return runCatching { segmenter.predictSaliency(bmp342, VP) }.getOrNull()
    }

    private fun segmentPlate342(
        bmp342: Bitmap,
        rawValidPlate: BooleanArray,
        stripPromoClutter: Boolean,
    ): AiAnalysis {
        val px = IntArray(VP_N)
        bmp342.getPixels(px, 0, VP, 0, 0, VP, VP)
        val validPlate = rawValidPlate.copyOf()
        var outerFrameBrandColor: Int? = null

        // 0a. Trim pre-baked white/black iOS/Web outer square corners when an inner squircle is present (#03 Zalo, #07 唯品会)
        var rawMinX = VP; var rawMaxX = -1; var rawMinY = VP; var rawMaxY = -1
        for (i in 0 until VP_N) {
            if (validPlate[i]) {
                val y = i / VP; val x = i % VP
                if (x < rawMinX) rawMinX = x; if (x > rawMaxX) rawMaxX = x
                if (y < rawMinY) rawMinY = y; if (y > rawMaxY) rawMaxY = y
            }
        }
        if (rawMinX <= 2 && rawMaxX >= VP - 3 && rawMinY <= 2 && rawMaxY >= VP - 3) {
            val cornerCoords = arrayOf(
                intArrayOf(2, 2, 26, 26),
                intArrayOf(2, VP - 3, 26, VP - 27),
                intArrayOf(VP - 3, 2, VP - 27, 26),
                intArrayOf(VP - 3, VP - 3, VP - 27, VP - 27),
            )
            var prebakedCornerHits = 0
            for (cc in cornerCoords) {
                val cOut = px[cc[0] * VP + cc[1]]
                val cIn = px[cc[2] * VP + cc[3]]
                val rO = Color.red(cOut).toFloat(); val gO = Color.green(cOut).toFloat(); val bO = Color.blue(cOut).toFloat()
                val lumO = 0.299f * rO + 0.587f * gO + 0.114f * bO
                val chrO = maxOf(rO, gO, bO) - minOf(rO, gO, bO)
                val dOI = pdist(rO, gO, bO, Color.red(cIn).toFloat(), Color.green(cIn).toFloat(), Color.blue(cIn).toFloat())
                if (((lumO > 244f && chrO < 12f) || (lumO < 14f && chrO < 12f)) && dOI > 32f) prebakedCornerHits++
            }
            if (prebakedCornerHits >= 1) {
                val half = VP * 0.5f
                val rad = half - 1.5f
                for (y in 0 until VP) {
                    val ny = abs(y + 0.5f - half) / rad
                    val ny4 = ny.toDouble().pow(4.2)
                    for (x in 0 until VP) {
                        val nx = abs(x + 0.5f - half) / rad
                        if (nx.toDouble().pow(4.2) + ny4 > 1.0) validPlate[y * VP + x] = false
                    }
                }
            }

            // 0b. Step inward past thin vivid decorative outer border frames wrapping a dark/textured inner canvas (#05 Soul cyan frame!)
            val outRs = ArrayList<Float>(); val outGs = ArrayList<Float>(); val outBs = ArrayList<Float>()
            val inRs = ArrayList<Float>(); val inGs = ArrayList<Float>(); val inBs = ArrayList<Float>()
            for (t in 56 until (VP - 56) step 4) {
                for (pos in intArrayOf(3 * VP + t, (VP - 4) * VP + t, t * VP + 3, t * VP + (VP - 4))) {
                    if (validPlate[pos]) {
                        val c = px[pos]
                        outRs.add(Color.red(c).toFloat()); outGs.add(Color.green(c).toFloat()); outBs.add(Color.blue(c).toFloat())
                    }
                }
                for (pos in intArrayOf(28 * VP + t, (VP - 29) * VP + t, t * VP + 28, t * VP + (VP - 29))) {
                    if (validPlate[pos]) {
                        val c = px[pos]
                        inRs.add(Color.red(c).toFloat()); inGs.add(Color.green(c).toFloat()); inBs.add(Color.blue(c).toFloat())
                    }
                }
            }
            if (outRs.size >= 24 && inRs.size >= 24) {
                val omR = medianFloat(outRs); val omG = medianFloat(outGs); val omB = medianFloat(outBs)
                val imR = medianFloat(inRs); val imG = medianFloat(inGs); val imB = medianFloat(inBs)
                val outStd = (stdFloat(outRs) + stdFloat(outGs) + stdFloat(outBs)) / 3f
                val inStd = (stdFloat(inRs) + stdFloat(inGs) + stdFloat(inBs)) / 3f
                val outChr = maxOf(omR, omG, omB) - minOf(omR, omG, omB)
                val inLum = 0.299f * imR + 0.587f * imG + 0.114f * imB
                if (outStd < 18f && outChr > 75f && inStd < 46f && inLum < 85f && pdist(omR, omG, omB, imR, imG, imB) > 95f) {
                    val frameBrand = Color.rgb(omR.roundToInt().coerceIn(0, 255), omG.roundToInt().coerceIn(0, 255), omB.roundToInt().coerceIn(0, 255))
                    outerFrameBrandColor = frameBrand
                    for (y in 0 until VP) {
                        for (x in 0 until VP) {
                            if (x < 25 || x >= VP - 25 || y < 25 || y >= VP - 25) validPlate[y * VP + x] = false
                        }
                    }
                    // Extract crisp bright/silver wordmark directly over textured dark inner backdrop (#05 Soul "S-o-u-l" over planet!)
                    val lumInner = FloatArray(VP_N)
                    val chrInner = FloatArray(VP_N)
                    for (i in 0 until VP_N) {
                        val c = px[i]
                        val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                        lumInner[i] = 0.299f * r + 0.587f * g + 0.114f * b
                        chrInner[i] = maxOf(r, g, b) - minOf(r, g, b)
                    }
                    val wideBgL = gaussianBlurFloat(lumInner, VP, VP, r = 12, passes = 2)
                    val wmAlpha = FloatArray(VP_N)
                    val isBrandAccentStroke = BooleanArray(VP_N)
                    var wmPixels = 0
                    for (y in 42 until (VP - 42)) {
                        for (x in 34 until (VP - 34)) {
                            val i = y * VP + x
                            if (!validPlate[i]) continue
                            val c = px[i]
                            val pr = Color.red(c).toFloat(); val pg = Color.green(c).toFloat(); val pb = Color.blue(c).toFloat()
                            val dFrame = pdist(pr, pg, pb, omR, omG, omB)
                            val localRise = lumInner[i] - wideBgL[i]
                            // Capture BOTH crisp white letters ("Sou") AND vivid frame-hued accent letters (#05 Soul's cyan 'l'!)
                            if (dFrame < 52f && chrInner[i] > 78f && (lumInner[i] - inLum) > 65f) {
                                val a = (((54f - dFrame) / 36f).coerceIn(0f, 1f) * ((chrInner[i] - 60f) / 60f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
                                wmAlpha[i] = max(wmAlpha[i], max(a, 0.85f) * 255f)
                                isBrandAccentStroke[i] = true
                                wmPixels++
                            } else if (chrInner[i] <= 30f) {
                                val isStroke = if (wideBgL[i] < 88f) {
                                    lumInner[i] > 152f && (lumInner[i] - inLum) > 105f && localRise > 14f
                                } else {
                                    lumInner[i] > 224f && localRise > 34f
                                }
                                if (isStroke) {
                                    val a = if (wideBgL[i] < 88f) {
                                        ((lumInner[i] - 148f) / 28f).coerceIn(0f, 1f)
                                    } else {
                                        ((lumInner[i] - 218f) / 30f).coerceIn(0f, 1f)
                                    }
                                    wmAlpha[i] = a * 255f
                                    if (a > 0.45f) wmPixels++
                                }
                            }
                        }
                    }
                    if (wmPixels in 600..18000) {
                        val wmBin = BooleanArray(VP_N) { wmAlpha[it] > 64f }
                        val (wLbl, wNum, wCnt) = labelComponents(wmBin, VP, VP)
                        var maxWCnt = 0
                        for (c in 1..wNum) if (wCnt[c] > maxWCnt) maxWCnt = wCnt[c]
                        val cleanWm = BooleanArray(VP_N) { idx ->
                            val cid = wLbl[idx]
                            cid > 0 && wCnt[cid] >= max(24, (maxWCnt * 0.06f).toInt())
                        }
                        val wmTags = emptyList<String>()
                        val wmGuard = dilate(cleanWm, VP, VP, 2)
                        val accentDil = dilate(isBrandAccentStroke, VP, VP, 2)
                        val wmRgba = IntArray(VP_N)
                        val wmMono = FloatArray(VP_N)
                        val fBr = omR.roundToInt().coerceIn(0, 255)
                        val fBg = omG.roundToInt().coerceIn(0, 255)
                        val fBb = omB.roundToInt().coerceIn(0, 255)
                        for (i in 0 until VP_N) {
                            if (!wmGuard[i] || wmAlpha[i] < 10f) continue
                            val aInt = wmAlpha[i].roundToInt().coerceIn(1, 255)
                            if (accentDil[i] && chrInner[i] > 35f) {
                                wmRgba[i] = Color.argb(aInt, fBr, fBg, fBb)
                            } else {
                                val tone = (lumInner[i] * 1.18f).roundToInt().coerceIn(195, 255)
                                wmRgba[i] = Color.argb(aInt, tone, tone, tone)
                            }
                            wmMono[i] = wmAlpha[i]
                        }
                        val darkPlate = Color.rgb(imR.roundToInt().coerceIn(0, 255), imG.roundToInt().coerceIn(0, 255), imB.roundToInt().coerceIn(0, 255))
                        return AiAnalysis(
                            fgRgba342 = Bitmap.createBitmap(wmRgba, VP, VP, Bitmap.Config.ARGB_8888),
                            monoAlpha432 = embed342Into432(wmMono),
                            plateTopColor = darkPlate,
                            plateBotColor = darkPlate,
                            brandColorOrNull = frameBrand,
                            bottomBleed = false,
                            isFullBleedIllustration = false,
                            glyphScale = 1.0f,
                            strategy = "framed_dark_wordmark",
                            detectedClutterTags = wmTags,
                        )
                    }
                }
            }
        }

        var minX = VP; var maxX = -1; var minY = VP; var maxY = -1; var pCnt = 0
        for (i in 0 until VP_N) {
            if (validPlate[i]) {
                pCnt++
                val y = i / VP; val x = i % VP
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (pCnt < 200) {
            return AiAnalysis(
                fgRgba342 = Bitmap.createBitmap(VP, VP, Bitmap.Config.ARGB_8888),
                monoAlpha432 = FloatArray(TOTAL_432),
                plateTopColor = Color.rgb(248, 249, 252),
                plateBotColor = Color.rgb(242, 244, 248),
                brandColorOrNull = null,
                bottomBleed = false,
                isFullBleedIllustration = false,
                glyphScale = 1.0f,
                strategy = "empty",
                detectedClutterTags = emptyList(),
            )
        }

        val aiProb = predictSaliency342(bmp342)

        // 1. Sibling 3-Zone Promo-Banner ("牛皮癣") Stripper + U²-Netp Mascot Fusion
        if (stripPromoClutter) {
            tryStripPlatePromoBanner(px, validPlate, aiProb)?.let { return it }
        }

        // 2. Full-Bleed Multi-Edge Detailed Illustration Check (e.g. 多邻国 fiery face)
        if (isFullBleedMultiEdgeIllustration(px, validPlate, minX, minY, maxX, maxY)) {
            val lum = FloatArray(VP_N)
            val chr = FloatArray(VP_N)
            val softSil = FloatArray(VP_N)
            for (i in 0 until VP_N) {
                val c = px[i]
                val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
                chr[i] = maxOf(r, g, b) - minOf(r, g, b)
                softSil[i] = if (validPlate[i]) (aiProb?.get(i)?.let { max(0.75f, it) } ?: 1f) else 0f
            }
            val harm = fitHarmonic2DBackground(px, validPlate, minX + 3, minY + 3, maxX - 3, maxY - 3, false)
            val (tonal342, _) = computeSegmentedPlateTonalAlpha(
                px, lum, chr, validPlate, softSil, harm.r, harm.g, harm.b,
                isWhitePlate = false, isBottomBleed = true,
            )
            return AiAnalysis(
                fgRgba342 = bmp342.copy(Bitmap.Config.ARGB_8888, false),
                monoAlpha432 = embed342Into432(tonal342),
                plateTopColor = harm.topColor,
                plateBotColor = harm.botColor,
                brandColorOrNull = extractVibrantFromPixels(px),
                bottomBleed = true,
                isFullBleedIllustration = true,
                glyphScale = 1.0f,
                strategy = "full_bleed_illustration",
                detectedClutterTags = emptyList(),
            )
        }

        val hy0 = (minY + 3).coerceAtMost(VP - 1)
        val hy1 = (maxY - 3).coerceAtLeast(hy0 + 1)
        val hx0 = (minX + 3).coerceAtMost(VP - 1)
        val hx1 = (maxX - 3).coerceAtLeast(hx0 + 1)
        val hpw = hx1 - hx0 + 1
        val hph = hy1 - hy0 + 1

        fun samplePatch(yStart: Int, yEnd: Int, xStart: Int, xEnd: Int, minPts: Int): FloatArray? {
            val rs = ArrayList<Float>(); val gs = ArrayList<Float>(); val bs = ArrayList<Float>()
            for (y in yStart.coerceIn(0, VP - 1)..yEnd.coerceIn(0, VP - 1)) {
                for (x in xStart.coerceIn(0, VP - 1)..xEnd.coerceIn(0, VP - 1)) {
                    val idx = y * VP + x
                    if (validPlate[idx]) {
                        val c = px[idx]
                        rs.add(Color.red(c).toFloat()); gs.add(Color.green(c).toFloat()); bs.add(Color.blue(c).toFloat())
                    }
                }
            }
            if (rs.size < minPts) return null
            return floatArrayOf(medianFloat(rs), medianFloat(gs), medianFloat(bs))
        }

        var isBotPortrait = false
        var isUpperSkyHorizon = false
        if (hpw >= 60 && hph >= 60) {
            val cTl = samplePatch(hy0, min(VP - 1, hy0 + 18), hx0 + (hpw * 0.04f).toInt(), hx0 + (hpw * 0.22f).toInt(), 6)
            val cTc = samplePatch(hy0, min(VP - 1, hy0 + 12), hx0 + (hpw * 0.32f).toInt(), hx0 + (hpw * 0.68f).toInt(), 8)
            val cTr = samplePatch(hy0, min(VP - 1, hy0 + 18), hx0 + (hpw * 0.78f).toInt(), hx0 + (hpw * 0.96f).toInt(), 6)
            val cMl = samplePatch(hy0 + (hph * 0.28f).toInt(), hy0 + (hph * 0.44f).toInt(), hx0, hx0 + 10, 5)
            val cMr = samplePatch(hy0 + (hph * 0.28f).toInt(), hy0 + (hph * 0.44f).toInt(), max(hx0, hx1 - 10), hx1, 5)
            val cBc = samplePatch(max(hy0, hy1 - 10), hy1, hx0 + (hpw * 0.34f).toInt(), hx0 + (hpw * 0.66f).toInt(), 8)
            val cLowSideL = samplePatch(hy0 + (hph * 0.76f).toInt(), hy1, hx0, hx0 + 9, 4)
            val cLowSideR = samplePatch(hy0 + (hph * 0.76f).toInt(), hy1, max(hx0, hx1 - 9), hx1, 4)
            val cBotCornerL = samplePatch(max(hy0, hy1 - 14), hy1, hx0 + 4, hx0 + 24, 5)
            val cBotCornerR = samplePatch(max(hy0, hy1 - 14), hy1, max(hx0, hx1 - 24), max(hx0, hx1 - 4), 5)
            if (cTl != null && cTc != null && cTr != null && cBc != null) {
                val dTopUniform = maxOf(
                    pdist(cTl[0], cTl[1], cTl[2], cTc[0], cTc[1], cTc[2]),
                    pdist(cTr[0], cTr[1], cTr[2], cTc[0], cTc[1], cTc[2]),
                )
                val dMidMatch = min(
                    cMl?.let { pdist(it[0], it[1], it[2], cTc[0], cTc[1], cTc[2]) } ?: 99f,
                    cMr?.let { pdist(it[0], it[1], it[2], cTc[0], cTc[1], cTc[2]) } ?: 99f,
                )
                val dLowSideMatch = min(
                    cLowSideL?.let { pdist(it[0], it[1], it[2], cTc[0], cTc[1], cTc[2]) } ?: 99f,
                    cLowSideR?.let { pdist(it[0], it[1], it[2], cTc[0], cTc[1], cTc[2]) } ?: 99f,
                )
                val dTopToBotCenter = pdist(cTc[0], cTc[1], cTc[2], cBc[0], cBc[1], cBc[2])
                var topCornerStd = 0f; var botCenterStd = 0f; var botStripTextEdges = 0; var botStripEdgeCols = 0
                run {
                    val tLums = ArrayList<Float>(); val rLums = ArrayList<Float>(); val bLums = ArrayList<Float>()
                    val colHit = BooleanArray(VP)
                    for (yy in hy0..min(VP - 1, hy0 + 18) step 2) {
                        for (xx in (hx0 + (hpw * 0.04f).toInt())..(hx0 + (hpw * 0.22f).toInt()) step 3) {
                            if (validPlate[yy * VP + xx]) {
                                val cc = px[yy * VP + xx]
                                tLums.add(0.299f * Color.red(cc) + 0.587f * Color.green(cc) + 0.114f * Color.blue(cc))
                            }
                        }
                        for (xx in (hx0 + (hpw * 0.78f).toInt())..(hx0 + (hpw * 0.96f).toInt()) step 3) {
                            if (validPlate[yy * VP + xx]) {
                                val cc = px[yy * VP + xx]
                                rLums.add(0.299f * Color.red(cc) + 0.587f * Color.green(cc) + 0.114f * Color.blue(cc))
                            }
                        }
                    }
                    for (yy in max(hy0, hy1 - 16)..hy1 step 2) {
                        for (xx in (hx0 + (hpw * 0.26f).toInt())..(hx0 + (hpw * 0.74f).toInt()) step 3) {
                            if (validPlate[yy * VP + xx]) {
                                val cc = px[yy * VP + xx]
                                bLums.add(0.299f * Color.red(cc) + 0.587f * Color.green(cc) + 0.114f * Color.blue(cc))
                            }
                        }
                    }
                    for (yy in max(hy0, hy1 - 36)..max(hy0, hy1 - 4)) {
                        for (xx in (hx0 + 20)..(hx1 - 20)) {
                            val c0 = px[yy * VP + xx]; val c1 = px[yy * VP + xx - 2]
                            if (pdist(Color.red(c0).toFloat(), Color.green(c0).toFloat(), Color.blue(c0).toFloat(), Color.red(c1).toFloat(), Color.green(c1).toFloat(), Color.blue(c1).toFloat()) > 35f) {
                                botStripTextEdges++
                                colHit[xx] = true
                            }
                        }
                    }
                    botStripEdgeCols = colHit.count { it }
                    if (tLums.size >= 6 && rLums.size >= 6) topCornerStd = max(stdFloat(tLums), stdFloat(rLums))
                    if (bLums.size >= 8) botCenterStd = stdFloat(bLums)
                }
                val isUniformBotPromoBanner = cBotCornerL != null && cBotCornerR != null &&
                    pdist(cBotCornerL[0], cBotCornerL[1], cBotCornerL[2], cBotCornerR[0], cBotCornerR[1], cBotCornerR[2]) < 26f &&
                    pdist(cBotCornerL[0], cBotCornerL[1], cBotCornerL[2], cBc[0], cBc[1], cBc[2]) < 36f &&
                    dTopToBotCenter > 65f && botStripTextEdges >= 80 && botStripEdgeCols >= 26
                val hasTexturedBotBust = topCornerStd < 7f && botCenterStd > 24f
                val isSymGradBust = hasTexturedBotBust &&
                    pdist(cTl[0], cTl[1], cTl[2], cTr[0], cTr[1], cTr[2]) < 28f &&
                    cMl != null && cMr != null && pdist(cMl[0], cMl[1], cMl[2], cMr[0], cMr[1], cMr[2]) < 18f
                val tcLum = 0.299f * cTc[0] + 0.587f * cTc[1] + 0.114f * cTc[2]
                val tcChr = maxOf(cTc[0], cTc[1], cTc[2]) - minOf(cTc[0], cTc[1], cTc[2])
                val bcLum = 0.299f * cBc[0] + 0.587f * cBc[1] + 0.114f * cBc[2]
                val bcChr = maxOf(cBc[0], cBc[1], cBc[2]) - minOf(cBc[0], cBc[1], cBc[2])
                // Full-width mountain/chart horizon below sky gradient (#14 同花顺期货通!):
                // Require sharp horizon-line contrast jump (> 65) on BOTH left & right borders so smooth rainbow gradients (#02 兴业生活!) NEVER match!
                fun topDom(a: FloatArray) = if (a[0] >= a[1] && a[0] >= a[2]) 0 else if (a[1] >= a[2]) 1 else 2
                val skySameHueGrad = topDom(cTl) == topDom(cTc) && topDom(cTr) == topDom(cTc) && dTopUniform < 68f
                var maxSideStepL = 0f; var maxSideStepR = 0f
                if (skySameHueGrad) {
                    val xl = (hx0 + 5).coerceIn(0, VP - 1); val xr = (hx1 - 5).coerceIn(0, VP - 1)
                    for (yy in (hy0 + 12)..(hy1 - 12) step 2) {
                        val cl0 = px[yy * VP + xl]; val cl1 = px[(yy - 6) * VP + xl]
                        val cr0 = px[yy * VP + xr]; val cr1 = px[(yy - 6) * VP + xr]
                        maxSideStepL = max(maxSideStepL, pdist(Color.red(cl0).toFloat(), Color.green(cl0).toFloat(), Color.blue(cl0).toFloat(), Color.red(cl1).toFloat(), Color.green(cl1).toFloat(), Color.blue(cl1).toFloat()))
                        maxSideStepR = max(maxSideStepR, pdist(Color.red(cr0).toFloat(), Color.green(cr0).toFloat(), Color.blue(cr0).toFloat(), Color.red(cr1).toFloat(), Color.green(cr1).toFloat(), Color.blue(cr1).toFloat()))
                    }
                }
                val isFlatSameHueTwoTonePlate = botCenterStd < 6f && topDom(cBc) == topDom(cTc) && botStripEdgeCols < 12
                val isTextFreeHorizonBelowSky = !isUniformBotPromoBanner && !isFlatSameHueTwoTonePlate && skySameHueGrad && tcChr >= 65f &&
                    min(maxSideStepL, maxSideStepR) > 65f &&
                    topCornerStd < 58f && dTopToBotCenter > 65f && botStripEdgeCols < 26 &&
                    cBotCornerL != null && cBotCornerR != null &&
                    pdist(cBotCornerL[0], cBotCornerL[1], cBotCornerL[2], cTc[0], cTc[1], cTc[2]) > 48f &&
                    pdist(cBotCornerR[0], cBotCornerR[1], cBotCornerR[2], cTc[0], cTc[1], cTc[2]) > 48f
                if (!isUniformBotPromoBanner && !isFlatSameHueTwoTonePlate && (((dTopUniform < 38f && dMidMatch < 38f && dLowSideMatch < 46f && (dTopToBotCenter > 38f || hasTexturedBotBust)) || isSymGradBust) || isTextFreeHorizonBelowSky)) {
                    // Guard against dark cast shadows on dark plates (#19 Monzo Bank!) mimicking a bottom portrait!
                    if (!(tcLum > 226f && tcChr < 20f) && !(tcLum < 96f && bcLum < tcLum + 8f && bcChr < 54f)) {
                        isBotPortrait = true
                        if (isTextFreeHorizonBelowSky) isUpperSkyHorizon = true
                    }
                }
            }
        }

        val harmRaw = if (isUpperSkyHorizon) {
            // Interpolate horizontal sky gradient from left sky to right sky across [0..VP-1] (#14 同花顺期货通: zero top-left sky residual in Monet!)
            val sL = samplePatch(hy0, hy0 + (hph * 0.14f).toInt(), hx0 + 4, hx0 + (hpw * 0.22f).toInt(), 8)
            val sR = samplePatch(hy0, hy0 + (hph * 0.14f).toInt(), hx0 + (hpw * 0.78f).toInt(), hx1 - 4, 8)
            if (sL != null && sR != null) {
                val hr = FloatArray(VP_N); val hg = FloatArray(VP_N); val hb = FloatArray(VP_N)
                for (y in 0 until VP) {
                    val ro = y * VP
                    for (x in 0 until VP) {
                        val tx = (x.toFloat() / (VP - 1).toFloat()).coerceIn(0f, 1f)
                        hr[ro + x] = sL[0] + (sR[0] - sL[0]) * tx
                        hg[ro + x] = sL[1] + (sR[1] - sL[1]) * tx
                        hb[ro + x] = sL[2] + (sR[2] - sL[2]) * tx
                    }
                }
                val mr = 0.5f * (sL[0] + sR[0]); val mg = 0.5f * (sL[1] + sR[1]); val mb = 0.5f * (sL[2] + sR[2])
                val scTop = Color.rgb(sR[0].roundToInt().coerceIn(0, 255), sR[1].roundToInt().coerceIn(0, 255), sR[2].roundToInt().coerceIn(0, 255))
                val scBot = Color.rgb(sL[0].roundToInt().coerceIn(0, 255), sL[1].roundToInt().coerceIn(0, 255), sL[2].roundToInt().coerceIn(0, 255))
                val scMed = Color.rgb(mr.roundToInt().coerceIn(0, 255), mg.roundToInt().coerceIn(0, 255), mb.roundToInt().coerceIn(0, 255))
                HarmonicBg(hr, hg, hb, floatArrayOf(sL[0], sR[0]), floatArrayOf(sL[1], sR[1]), floatArrayOf(sL[2], sR[2]), scTop, scBot, scMed)
            } else {
                fitHarmonic2DBackground(px, validPlate, hx0, hy0, hx1, hy1, skipBottomCenter = true)
            }
        } else {
            fitHarmonic2DBackground(px, validPlate, hx0, hy0, hx1, hy1, skipBottomCenter = isBotPortrait)
        }
        // 2a-split: Vertically Split Two-Column Plate (#18 流利说·英语, #07 书旗小说: left white + black "书旗" | right green + white "小说"!)
        if (!isBotPortrait && hpw > 160 && hph > 160) {
            fun sampleSplitBgPatch(yStart: Int, yEnd: Int, xStart: Int, xEnd: Int): FloatArray? {
                val pts = ArrayList<FloatArray>()
                for (y in yStart.coerceIn(0, VP - 1)..yEnd.coerceIn(0, VP - 1)) {
                    for (x in xStart.coerceIn(0, VP - 1)..xEnd.coerceIn(0, VP - 1)) {
                        val idx = y * VP + x
                        if (validPlate[idx]) {
                            val c = px[idx]
                            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                            pts.add(floatArrayOf(r, g, b, 0.299f * r + 0.587f * g + 0.114f * b))
                        }
                    }
                }
                if (pts.size < 5) return null
                pts.sortBy { it[3] }
                // If brush calligraphy strokes (lum < 85) bleed across a bright white border (lum > 235), pick the upper-quartile plate background!
                val pick = if (pts.last()[3] > 235f && pts.first()[3] < 85f) {
                    pts.subList(pts.size / 2, pts.size)
                } else pts
                return floatArrayOf(
                    medianFloat(pick.map { it[0] }),
                    medianFloat(pick.map { it[1] }),
                    medianFloat(pick.map { it[2] }),
                )
            }
            val sxL = (hx0 + 12).coerceIn(0, VP - 1)
            val sxR = (hx1 - 12).coerceIn(0, VP - 1)
            val syT = (hy0 + (hph * 0.20f).toInt()).coerceIn(0, VP - 1)
            val syM = (hy0 + (hph * 0.50f).toInt()).coerceIn(0, VP - 1)
            val syB = (hy0 + (hph * 0.80f).toInt()).coerceIn(0, VP - 1)
            val cTL = sampleSplitBgPatch(syT - 10, syT + 10, sxL - 6, sxL + 6)
            val cML = sampleSplitBgPatch(syM - 16, syM + 16, sxL - 6, sxL + 6)
            val cBL = sampleSplitBgPatch(syB - 10, syB + 10, sxL - 6, sxL + 6)
            val cTR = sampleSplitBgPatch(syT - 10, syT + 10, sxR - 6, sxR + 6)
            val cMR = sampleSplitBgPatch(syM - 16, syM + 16, sxR - 6, sxR + 6)
            val cBR = sampleSplitBgPatch(syB - 10, syB + 10, sxR - 6, sxR + 6)
            if (cTL != null && cML != null && cBL != null && cTR != null && cMR != null && cBR != null) {
                val linResL = pdist(cML[0], cML[1], cML[2], 0.5f * (cTL[0] + cBL[0]), 0.5f * (cTL[1] + cBL[1]), 0.5f * (cTL[2] + cBL[2]))
                val linResR = pdist(cMR[0], cMR[1], cMR[2], 0.5f * (cTR[0] + cBR[0]), 0.5f * (cTR[1] + cBR[1]), 0.5f * (cTR[2] + cBR[2]))
                val dLRTop = pdist(cTL[0], cTL[1], cTL[2], cTR[0], cTR[1], cTR[2])
                val dLRMid = pdist(cML[0], cML[1], cML[2], cMR[0], cMR[1], cMR[2])
                val dLRBot = pdist(cBL[0], cBL[1], cBL[2], cBR[0], cBR[1], cBR[2])
                if (linResL < 18f && linResR < 18f && dLRTop > 65f && dLRMid > 65f && dLRBot > 65f) {
                    // Match actual left-plate (cML) -> right-plate (cMR) transition across rows so bold black strokes ("书" in #07 书旗小说!) NEVER hijack splitX!
                    val seamXs = ArrayList<Float>()
                    var seamCheckedRows = 0
                    for (yy in (hy0 + 22)..(hy1 - 22) step 4) {
                        seamCheckedRows++
                        var rowBestX = -1; var rowBestScore = 999f
                        for (xx in (hx0 + (hpw * 0.28f).toInt())..(hx0 + (hpw * 0.72f).toInt())) {
                            val q0 = px[yy * VP + (xx - 3).coerceAtLeast(0)]
                            val q1 = px[yy * VP + (xx + 3).coerceAtMost(VP - 1)]
                            val dL = pdist(Color.red(q0).toFloat(), Color.green(q0).toFloat(), Color.blue(q0).toFloat(), cML[0], cML[1], cML[2])
                            val dR = pdist(Color.red(q1).toFloat(), Color.green(q1).toFloat(), Color.blue(q1).toFloat(), cMR[0], cMR[1], cMR[2])
                            if (dL < 38f && dR < 38f && dL + dR < rowBestScore) {
                                rowBestScore = dL + dR; rowBestX = xx
                            }
                        }
                        if (rowBestX != -1) seamXs.add(rowBestX.toFloat())
                    }
                    var splitX = hx0 + hpw / 2
                    var bestJump = 0f
                    if (seamCheckedRows >= 10 && seamXs.size >= max(6, (seamCheckedRows * 0.18f).toInt())) {
                        val medSplit = medianFloat(seamXs).roundToInt()
                        val inlierSeam = seamXs.count { abs(it - medSplit) <= 4f }
                        if (inlierSeam >= max(6, (seamXs.size * 0.42f).toInt())) {
                            splitX = medSplit
                            bestJump = 120f
                        }
                    }
                    if (bestJump > 45f) {
                        val spBgR = FloatArray(VP_N); val spBgG = FloatArray(VP_N); val spBgB = FloatArray(VP_N)
                        val spAlpha = FloatArray(VP_N)
                        val innerSplit = erode(validPlate, VP, VP, 2)
                        for (y in 0 until VP) {
                            val ty = ((y - syT).toFloat() / max(1f, (syB - syT).toFloat())).coerceIn(-0.25f, 1.25f)
                            val lr = cTL[0] + (cBL[0] - cTL[0]) * ty
                            val lg = cTL[1] + (cBL[1] - cTL[1]) * ty
                            val lb = cTL[2] + (cBL[2] - cTL[2]) * ty
                            val rr = cTR[0] + (cBR[0] - cTR[0]) * ty
                            val rg = cTR[1] + (cBR[1] - cTR[1]) * ty
                            val rb = cTR[2] + (cBR[2] - cTR[2]) * ty
                            val ro = y * VP
                            for (x in 0 until VP) {
                                val idx = ro + x
                                val useL = x < splitX
                                val br = if (useL) lr else rr
                                val bg = if (useL) lg else rg
                                val bb = if (useL) lb else rb
                                spBgR[idx] = br; spBgG[idx] = bg; spBgB[idx] = bb
                                if (innerSplit[idx] && abs(x - splitX) >= 2) {
                                    val cc = px[idx]
                                    val d = pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), br, bg, bb)
                                    spAlpha[idx] = (((d - 22f) / 30f).coerceIn(0f, 1f)) * 255f
                                }
                            }
                        }
                        // Close 3px seam across x = splitX inside continuous mouth/glyph bands & keep all valid strokes in 2x2 calligraphy grids (#07 书旗小说!)
                        val rawSpBin = erode(dilate(BooleanArray(VP_N) { spAlpha[it] > 96f }, VP, VP, 2), VP, VP, 2)
                        val (spLbl, spNum, spCnt) = labelComponents(rawSpBin, VP, VP)
                        val cleanSpBin = BooleanArray(VP_N) { spLbl[it] > 0 && spCnt[spLbl[it]] >= 18 }
                        val spTags = emptyList<String>()
                        if (cleanSpBin.count { it } in 400..(pCnt * 72 / 100)) {
                            val phiSp = gaussianBlurFloat(FloatArray(VP_N) { if (cleanSpBin[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
                            val silSp = levelSetSmoothAlpha(phiSp, VP, VP, thresh = 0.48f, aaHalfWidth = 0.58f)
                            val outSpArtRgba = IntArray(VP_N)
                            val outSpDarkRgba = IntArray(VP_N)
                            val outSpMono = FloatArray(VP_N)
                            val leftChr = maxOf(cML[0], cML[1], cML[2]) - minOf(cML[0], cML[1], cML[2])
                            val rightChr = maxOf(cMR[0], cMR[1], cMR[2]) - minOf(cMR[0], cMR[1], cMR[2])
                            val vivRef = if (rightChr >= leftChr) cMR else cML
                            val dkBotRef = if (rightChr >= leftChr) cBL else cBR
                            val vr = vivRef[0].roundToInt().coerceIn(0, 255)
                            val vg = vivRef[1].roundToInt().coerceIn(0, 255)
                            val vb = vivRef[2].roundToInt().coerceIn(0, 255)
                            val dr = dkBotRef[0].roundToInt().coerceIn(28, 72)
                            val dg = dkBotRef[1].roundToInt().coerceIn(24, 68)
                            val db = dkBotRef[2].roundToInt().coerceIn(24, 68)
                            val leftLum = 0.299f * cML[0] + 0.587f * cML[1] + 0.114f * cML[2]
                            val rightLum = 0.299f * cMR[0] + 0.587f * cMR[1] + 0.114f * cMR[2]
                            val isWhiteVsVividSplit = (leftLum > 232f && leftChr < 22f && rightChr > 65f) ||
                                (rightLum > 232f && rightChr < 22f && leftChr > 65f)
                            for (idx in 0 until VP_N) {
                                val a = silSp[idx]
                                if (a <= 0.01f) continue
                                val aInt = (a * 255f).roundToInt().coerceIn(1, 255)
                                val onVividPlateHalf = (rightChr >= leftChr && (idx % VP) >= splitX) || (leftChr > rightChr && (idx % VP) < splitX)
                                if (isWhiteVsVividSplit) {
                                    // #07 书旗小说 (white left + black "书旗" | vivid green right + white "小说"):
                                    // ART+: black ink on white half, crisp white ink on green half; Dark: crisp white on left, vivid brand green on right!
                                    if (onVividPlateHalf) {
                                        outSpArtRgba[idx] = Color.argb(aInt, 255, 255, 255)
                                        outSpDarkRgba[idx] = Color.argb(aInt, vr, vg, vb)
                                        outSpMono[idx] = a * 175f
                                    } else {
                                        outSpArtRgba[idx] = Color.argb(aInt, 20, 22, 26)
                                        outSpDarkRgba[idx] = Color.argb(aInt, 238, 242, 246)
                                        outSpMono[idx] = a * 255f
                                    }
                                } else if (onVividPlateHalf) {
                                    // On ART+ (genuine split plate!), keep authentic dark charcoal eye/half-mouth against the vivid green half;
                                    // On Dark mode (#141416), lift cleanly to soft warm light-grey with zero halo on the left eye!
                                    outSpArtRgba[idx] = Color.argb(aInt, dr, dg, db)
                                    outSpDarkRgba[idx] = Color.argb(aInt, 224, 230, 222)
                                    outSpMono[idx] = a * 180f
                                } else {
                                    outSpArtRgba[idx] = Color.argb(aInt, vr, vg, vb)
                                    outSpDarkRgba[idx] = Color.argb(aInt, vr, vg, vb)
                                    outSpMono[idx] = a * 255f
                                }
                            }
                            val pLeftTop = Color.rgb(cTL[0].roundToInt().coerceIn(0, 255), cTL[1].roundToInt().coerceIn(0, 255), cTL[2].roundToInt().coerceIn(0, 255))
                            val pLeftBot = Color.rgb(cBL[0].roundToInt().coerceIn(0, 255), cBL[1].roundToInt().coerceIn(0, 255), cBL[2].roundToInt().coerceIn(0, 255))
                            val pRightTop = Color.rgb(cTR[0].roundToInt().coerceIn(0, 255), cTR[1].roundToInt().coerceIn(0, 255), cTR[2].roundToInt().coerceIn(0, 255))
                            val pRightBot = Color.rgb(cBR[0].roundToInt().coerceIn(0, 255), cBR[1].roundToInt().coerceIn(0, 255), cBR[2].roundToInt().coerceIn(0, 255))
                            val fgSpBmp = Bitmap.createBitmap(outSpArtRgba, VP, VP, Bitmap.Config.ARGB_8888)
                            val fgSpDarkBmp = Bitmap.createBitmap(outSpDarkRgba, VP, VP, Bitmap.Config.ARGB_8888)
                            return AiAnalysis(
                                fgRgba342 = fgSpBmp,
                                monoAlpha432 = embed342Into432(outSpMono),
                                plateTopColor = pLeftTop,
                                plateBotColor = pLeftBot,
                                brandColorOrNull = Color.rgb(vr, vg, vb),
                                bottomBleed = false,
                                isFullBleedIllustration = false,
                                glyphScale = 1.0f,
                                strategy = "split_plate_emblem",
                                detectedClutterTags = spTags,
                                darkOverrideFg342 = fgSpDarkBmp,
                                splitRightTopColor = pRightTop,
                                splitRightBotColor = pRightBot,
                                splitCenterX = splitX.toFloat(),
                            )
                        }
                    }
                }
            }
            // 2a-hsplit: Horizontally Split Two-Row Brand Plate (#06 鱼泡直聘: top vivid blue + white "鱼泡" | bottom pale-ice/white + blue "直聘"!)
            val hsTopL = sampleSplitBgPatch(hy0 + 10, hy0 + 28, sxL - 6, sxL + 6)
            val hsTopR = sampleSplitBgPatch(hy0 + 10, hy0 + 28, sxR - 6, sxR + 6)
            val hsUpMidL = sampleSplitBgPatch(hy0 + (hph * 0.34f).toInt(), hy0 + (hph * 0.42f).toInt(), sxL - 6, sxL + 6)
            val hsUpMidR = sampleSplitBgPatch(hy0 + (hph * 0.34f).toInt(), hy0 + (hph * 0.42f).toInt(), sxR - 6, sxR + 6)
            val hsLoMidL = sampleSplitBgPatch(hy0 + (hph * 0.58f).toInt(), hy0 + (hph * 0.66f).toInt(), sxL - 6, sxL + 6)
            val hsLoMidR = sampleSplitBgPatch(hy0 + (hph * 0.58f).toInt(), hy0 + (hph * 0.66f).toInt(), sxR - 6, sxR + 6)
            val hsBotL = sampleSplitBgPatch(hy1 - 28, hy1 - 10, sxL - 6, sxL + 6)
            val hsBotR = sampleSplitBgPatch(hy1 - 28, hy1 - 10, sxR - 6, sxR + 6)
            if (hsTopL != null && hsTopR != null && hsUpMidL != null && hsUpMidR != null &&
                hsLoMidL != null && hsLoMidR != null && hsBotL != null && hsBotR != null
            ) {
                val uR = 0.5f * (hsTopL[0] + hsTopR[0]); val uG = 0.5f * (hsTopL[1] + hsTopR[1]); val uB = 0.5f * (hsTopL[2] + hsTopR[2])
                val lR = 0.5f * (hsBotL[0] + hsBotR[0]); val lG = 0.5f * (hsBotL[1] + hsBotR[1]); val lB = 0.5f * (hsBotL[2] + hsBotR[2])
                val topUnif = pdist(hsTopL[0], hsTopL[1], hsTopL[2], hsTopR[0], hsTopR[1], hsTopR[2]) < 24f &&
                    pdist(hsUpMidL[0], hsUpMidL[1], hsUpMidL[2], uR, uG, uB) < 26f &&
                    pdist(hsUpMidR[0], hsUpMidR[1], hsUpMidR[2], uR, uG, uB) < 26f
                val botUnif = pdist(hsBotL[0], hsBotL[1], hsBotL[2], hsBotR[0], hsBotR[1], hsBotR[2]) < 24f &&
                    pdist(hsLoMidL[0], hsLoMidL[1], hsLoMidL[2], lR, lG, lB) < 26f &&
                    pdist(hsLoMidR[0], hsLoMidR[1], hsLoMidR[2], lR, lG, lB) < 26f
                val dTB = pdist(uR, uG, uB, lR, lG, lB)
                val upChr = maxOf(uR, uG, uB) - minOf(uR, uG, uB)
                val loChr = maxOf(lR, lG, lB) - minOf(lR, lG, lB)
                val upLum = 0.299f * uR + 0.587f * uG + 0.114f * uB
                val loLum = 0.299f * lR + 0.587f * lG + 0.114f * lB
                if (topUnif && botUnif && dTB > 85f && ((upChr > 65f && loLum > 205f && loChr < 45f) || (loChr > 65f && upLum > 205f && upChr < 45f))) {
                    val colSeamRaw = IntArray(VP) { -1 }
                    val seamYs = ArrayList<Float>()
                    for (xx in (hx0 + 14)..(hx1 - 14) step 2) {
                        var bestY = -1; var bestSc = 999f
                        for (yy in (hy0 + (hph * 0.40f).toInt())..(hy0 + (hph * 0.58f).toInt())) {
                            val q0 = px[(yy - 3).coerceAtLeast(0) * VP + xx]
                            val q1 = px[(yy + 3).coerceAtMost(VP - 1) * VP + xx]
                            val dU = pdist(Color.red(q0).toFloat(), Color.green(q0).toFloat(), Color.blue(q0).toFloat(), uR, uG, uB)
                            val dL = pdist(Color.red(q1).toFloat(), Color.green(q1).toFloat(), Color.blue(q1).toFloat(), lR, lG, lB)
                            if (dU < 40f && dL < 40f && dU + dL < bestSc) { bestSc = dU + dL; bestY = yy }
                        }
                        if (bestY != -1) {
                            colSeamRaw[xx] = bestY
                            if ((xx - hx0) % 4 == 0) seamYs.add(bestY.toFloat())
                        }
                    }
                    if (seamYs.size >= 16) {
                        val splitY = medianFloat(seamYs).roundToInt()
                        if (seamYs.count { abs(it - splitY) <= 5f } >= (seamYs.size * 0.50f).toInt()) {
                            val colSeamY = IntArray(VP) { splitY }
                            var lastS = splitY
                            for (xx in 0 until VP) {
                                if (colSeamRaw[xx] != -1 && abs(colSeamRaw[xx] - splitY) <= 10) lastS = colSeamRaw[xx]
                                colSeamY[xx] = lastS
                            }
                            val hsAlpha = FloatArray(VP_N)
                            val innerHs = erode(validPlate, VP, VP, 6)
                            for (y in 0 until VP) {
                                val ro = y * VP
                                for (x in (hx0 + 16)..(hx1 - 16)) {
                                    val seamHere = colSeamY[x]
                                    if (abs(y - seamHere) <= 9 || abs(y - splitY) <= 9) continue
                                    val useTop = y < seamHere
                                    val br = if (useTop) uR else lR; val bg = if (useTop) uG else lG; val bb = if (useTop) uB else lB
                                    val idx = ro + x
                                    if (!innerHs[idx]) continue
                                    val cc = px[idx]
                                    val d = pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), br, bg, bb)
                                    hsAlpha[idx] = (((d - 30f) / 36f).coerceIn(0f, 1f)) * 255f
                                }
                            }
                            val rawHsBin = BooleanArray(VP_N) { hsAlpha[it] > 96f }
                            val (hsLbl, hsNum, hsCnt) = labelComponents(rawHsBin, VP, VP)
                            val cleanHsBin = BooleanArray(VP_N) { hsLbl[it] > 0 && hsCnt[hsLbl[it]] >= 24 }
                            var upGlyphCnt = 0; var loGlyphCnt = 0
                            for (i in 0 until VP_N) if (cleanHsBin[i]) {
                                if ((i / VP) < splitY) upGlyphCnt++ else loGlyphCnt++
                            }
                            if (upGlyphCnt in 800..28000 && loGlyphCnt in 800..28000 &&
                                min(upGlyphCnt, loGlyphCnt) >= max(upGlyphCnt, loGlyphCnt) * 0.35f
                            ) {
                                val phiHs = gaussianBlurFloat(FloatArray(VP_N) { if (cleanHsBin[it]) 1f else 0f }, VP, VP, r = 1, passes = 1)
                                val silHs = levelSetSmoothAlpha(phiHs, VP, VP, thresh = 0.46f, aaHalfWidth = 0.56f)
                                val vivRef = if (upChr >= loChr) floatArrayOf(uR, uG, uB) else floatArrayOf(lR, lG, lB)
                                val vr = vivRef[0].roundToInt().coerceIn(0, 255)
                                val vg = vivRef[1].roundToInt().coerceIn(0, 255)
                                val vb = vivRef[2].roundToInt().coerceIn(0, 255)
                                val (dkBrandTop, _) = ColorMath.harmonizeBrandForDarkBg(Color.rgb(vr, vg, vb))
                                val dbr = Color.red(dkBrandTop); val dbg = Color.green(dkBrandTop); val dbb = Color.blue(dkBrandTop)
                                val outHsArt = IntArray(VP_N)
                                val outHsDark = IntArray(VP_N)
                                val outHsMono = FloatArray(VP_N)
                                for (idx in 0 until VP_N) {
                                    val a = silHs[idx]
                                    if (a <= 0.01f) continue
                                    val aInt = (a * 255f).roundToInt().coerceIn(1, 255)
                                    val onVividRow = (upChr >= loChr && (idx / VP) < splitY) || (loChr > upChr && (idx / VP) >= splitY)
                                    if (onVividRow) {
                                        outHsArt[idx] = Color.argb(aInt, 255, 255, 255)
                                        outHsDark[idx] = Color.argb(aInt, 244, 247, 252)
                                        outHsMono[idx] = a * 255f
                                    } else {
                                        outHsArt[idx] = Color.argb(aInt, vr, vg, vb)
                                        outHsDark[idx] = Color.argb(aInt, dbr, dbg, dbb)
                                        outHsMono[idx] = a * 185f
                                    }
                                }
                                val pTopHalf = Color.rgb(uR.roundToInt().coerceIn(0, 255), uG.roundToInt().coerceIn(0, 255), uB.roundToInt().coerceIn(0, 255))
                                val pBotHalf = Color.rgb(lR.roundToInt().coerceIn(0, 255), lG.roundToInt().coerceIn(0, 255), lB.roundToInt().coerceIn(0, 255))
                                val fgHsBmp = Bitmap.createBitmap(outHsArt, VP, VP, Bitmap.Config.ARGB_8888)
                                val fgHsDarkBmp = Bitmap.createBitmap(outHsDark, VP, VP, Bitmap.Config.ARGB_8888)
                                return AiAnalysis(
                                    fgRgba342 = fgHsBmp,
                                    monoAlpha432 = embed342Into432(outHsMono),
                                    plateTopColor = pTopHalf,
                                    plateBotColor = pTopHalf,
                                    brandColorOrNull = Color.rgb(vr, vg, vb),
                                    bottomBleed = false,
                                    isFullBleedIllustration = false,
                                    glyphScale = 1.0f,
                                    strategy = "horiz_split_plate_emblem",
                                    detectedClutterTags = emptyList(),
                                    darkOverrideFg342 = fgHsDarkBmp,
                                    splitRightTopColor = pBotHalf,
                                    splitRightBotColor = pBotHalf,
                                    splitCenterY = splitY.toFloat(),
                                )
                            }
                        }
                    }
                } else if (topUnif && dTB > 48f && upChr > 55f && loChr > 55f &&
                    pdist(hsBotL[0], hsBotL[1], hsBotL[2], hsBotR[0], hsBotR[1], hsBotR[2]) < 68f
                ) {
                    // 2a-hsplit-wordmark: Two-tone chromatic wave/split plate with a central opposite-hue wordmark (#11 Tubi purple/lavender + yellow "tubi"!)
                    val uDom = if (uR >= uG && uR >= uB) 0 else if (uG >= uB) 1 else 2
                    val lDom = if (lR >= lG && lR >= lB) 0 else if (lG >= lB) 1 else 2
                    if (uDom == lDom) {
                        val innerWm = erode(validPlate, VP, VP, 14)
                        val wmRaw = BooleanArray(VP_N) { idx ->
                            if (!innerWm[idx]) false
                            else {
                                val cc = px[idx]
                                val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                                val pDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                                val pChr = maxOf(pr, pg, pb) - minOf(pr, pg, pb)
                                pDom != uDom && pChr >= 135
                            }
                        }
                        val (cleanWm, _) = pruneClutterComponents(wmRaw, VP, VP, preserveFineDots = true)
                        val wmCnt = cleanWm.count { it }
                        if (wmCnt in 1200..26000) {
                            val phiWm = gaussianBlurFloat(FloatArray(VP_N) { if (cleanWm[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
                            val silWm = levelSetSmoothAlpha(phiWm, VP, VP, thresh = 0.48f, aaHalfWidth = 0.58f)
                            val medR = ArrayList<Float>(); val medG = ArrayList<Float>(); val medB = ArrayList<Float>()
                            for (i in 0 until VP_N step 2) if (cleanWm[i]) {
                                val cc = px[i]
                                medR.add(Color.red(cc).toFloat()); medG.add(Color.green(cc).toFloat()); medB.add(Color.blue(cc).toFloat())
                            }
                            val wr = medianFloat(medR).roundToInt().coerceIn(0, 255)
                            val wg = medianFloat(medG).roundToInt().coerceIn(0, 255)
                            val wb = medianFloat(medB).roundToInt().coerceIn(0, 255)
                            val outWmArt = IntArray(VP_N)
                            val outWmMono = FloatArray(VP_N)
                            for (i in 0 until VP_N) {
                                val a = silWm[i]
                                if (a <= 0.01f) continue
                                outWmArt[i] = Color.argb((a * 255f).roundToInt().coerceIn(1, 255), wr, wg, wb)
                                outWmMono[i] = a * 255f
                            }
                            val pTopHalf = Color.rgb(uR.roundToInt().coerceIn(0, 255), uG.roundToInt().coerceIn(0, 255), uB.roundToInt().coerceIn(0, 255))
                            val pBotHalf = Color.rgb(lR.roundToInt().coerceIn(0, 255), lG.roundToInt().coerceIn(0, 255), lB.roundToInt().coerceIn(0, 255))
                            val fgWmBmp = Bitmap.createBitmap(outWmArt, VP, VP, Bitmap.Config.ARGB_8888)
                            return AiAnalysis(
                                fgRgba342 = fgWmBmp,
                                monoAlpha432 = embed342Into432(outWmMono),
                                plateTopColor = pTopHalf,
                                plateBotColor = pBotHalf,
                                brandColorOrNull = Color.rgb(wr, wg, wb),
                                bottomBleed = false,
                                isFullBleedIllustration = false,
                                glyphScale = 1.0f,
                                strategy = "two_tone_wave_wordmark",
                                detectedClutterTags = emptyList(),
                                preserveNativeScaleCap = true,
                            )
                        }
                    }
                }
            }
        }

        // 2a-bezel: Unwrap 4-sided square bezel frames enclosing a uniform interior board (#01 网易公开课 wooden frame around green chalkboard!)
        // so 1x2 & 2x1 capsules render a seamless full-bleed chalkboard plate + crisp central chalk glyph instead of a tiny square box!
        if (!isBotPortrait && hpw > 200 && hph > 200) {
            val fTop = samplePatch(hy0 + 4, hy0 + 20, hx0 + 60, hx1 - 60, 10)
            val fBot = samplePatch(hy1 - 20, hy1 - 4, hx0 + 60, hx1 - 60, 10)
            val fLeft = samplePatch(hy0 + 60, hy1 - 60, hx0 + 4, hx0 + 20, 10)
            val fRight = samplePatch(hy0 + 60, hy1 - 60, hx1 - 20, hx1 - 4, 10)
            if (fTop != null && fBot != null && fLeft != null && fRight != null) {
                val dLRBezel = pdist(fLeft[0], fLeft[1], fLeft[2], fRight[0], fRight[1], fRight[2])
                val fChr = maxOf(fLeft[0], fLeft[1], fLeft[2]) - minOf(fLeft[0], fLeft[1], fLeft[2])
                // Sample interior board perimeter at inset 42..58px
                val bTop = samplePatch(hy0 + 42, hy0 + 58, hx0 + 64, hx1 - 64, 10)
                val bBot = samplePatch(hy1 - 58, hy1 - 42, hx0 + 64, hx1 - 64, 10)
                val bLeft = samplePatch(hy0 + 64, hy1 - 64, hx0 + 42, hx0 + 58, 10)
                val bRight = samplePatch(hy0 + 64, hy1 - 64, hx1 - 58, hx1 - 42, 10)
                if (dLRBezel < 62f && fChr > 25f && bTop != null && bBot != null && bLeft != null && bRight != null) {
                    val dBoardLR = pdist(bLeft[0], bLeft[1], bLeft[2], bRight[0], bRight[1], bRight[2])
                    val dBoardTB = pdist(bTop[0], bTop[1], bTop[2], bBot[0], bBot[1], bBot[2])
                    val brMid = 0.5f * (bLeft[0] + bRight[0])
                    val bgMid = 0.5f * (bLeft[1] + bRight[1])
                    val bbMid = 0.5f * (bLeft[2] + bRight[2])
                    val dBezelBoard = minOf(
                        pdist(fTop[0], fTop[1], fTop[2], bTop[0], bTop[1], bTop[2]),
                        pdist(fBot[0], fBot[1], fBot[2], bBot[0], bBot[1], bBot[2]),
                        pdist(fLeft[0], fLeft[1], fLeft[2], brMid, bgMid, bbMid),
                        pdist(fRight[0], fRight[1], fRight[2], brMid, bgMid, bbMid),
                    )
                    if (dBoardLR < 22f && dBoardTB < 54f && dBezelBoard > 68f) {
                        val rawG = FloatArray(VP_N)
                        val yBoard0 = hy0 + 42; val yBoard1 = hy1 - 42
                        val spanBoardY = max(1, yBoard1 - yBoard0).toFloat()
                        for (y in yBoard0..yBoard1) {
                            val ty = ((y - yBoard0).toFloat() / spanBoardY).coerceIn(0f, 1f)
                            val locBr = bTop[0] + (bBot[0] - bTop[0]) * ty
                            val locBg = bTop[1] + (bBot[1] - bTop[1]) * ty
                            val locBb = bTop[2] + (bBot[2] - bTop[2]) * ty
                            val ro = y * VP
                            for (x in (hx0 + 42)..(hx1 - 42)) {
                                val c = px[ro + x]
                                val d = pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), locBr, locBg, locBb)
                                rawG[ro + x] = ((d - 22f) / 34f).coerceIn(0f, 1f)
                            }
                        }
                        val binG = BooleanArray(VP_N) { rawG[it] > 0.42f }
                        val (cleanG, gTags) = pruneClutterComponents(binG, VP, VP, preserveFineDots = true)
                        val gArea = cleanG.count { it }
                        if (gArea in 450..28000) {
                            val guardB = dilate(cleanG, VP, VP, 2)
                            val phiB = gaussianBlurFloat(FloatArray(VP_N) { if (guardB[it]) rawG[it] else 0f }, VP, VP, r = 1, passes = 1)
                            val smB = levelSetSmoothAlpha(phiB, VP, VP, thresh = 0.44f, aaHalfWidth = 0.56f)
                            val outRgbaB = IntArray(VP_N)
                            val outMonoB = FloatArray(VP_N)
                            for (i in 0 until VP_N) {
                                val a = smB[i]
                                if (a <= 0.01f) continue
                                val aInt = (a * 255f).roundToInt().coerceIn(1, 255)
                                val y = i / VP
                                val ty = ((y - yBoard0).toFloat() / spanBoardY).coerceIn(0f, 1f)
                                val locBr = bTop[0] + (bBot[0] - bTop[0]) * ty
                                val locBg = bTop[1] + (bBot[1] - bTop[1]) * ty
                                val locBb = bTop[2] + (bBot[2] - bTop[2]) * ty
                                val c = px[i]
                                val invA = 1f - a; val den = a.coerceAtLeast(0.35f)
                                val ur = ((Color.red(c) - invA * locBr) / den).roundToInt().coerceIn(0, 255)
                                val ug = ((Color.green(c) - invA * locBg) / den).roundToInt().coerceIn(0, 255)
                                val ub = ((Color.blue(c) - invA * locBb) / den).roundToInt().coerceIn(0, 255)
                                outRgbaB[i] = Color.argb(aInt, ur, ug, ub)
                                outMonoB[i] = a * 255f
                            }
                            val pTopCol = Color.rgb(bTop[0].roundToInt().coerceIn(0, 255), bTop[1].roundToInt().coerceIn(0, 255), bTop[2].roundToInt().coerceIn(0, 255))
                            val pBotCol = Color.rgb(bBot[0].roundToInt().coerceIn(0, 255), bBot[1].roundToInt().coerceIn(0, 255), bBot[2].roundToInt().coerceIn(0, 255))
                            val fgB = Bitmap.createBitmap(outRgbaB, VP, VP, Bitmap.Config.ARGB_8888)
                            return AiAnalysis(
                                fgRgba342 = fgB,
                                monoAlpha432 = embed342Into432(outMonoB),
                                plateTopColor = pTopCol,
                                plateBotColor = pBotCol,
                                brandColorOrNull = vibrantOrNull(pTopCol),
                                bottomBleed = false,
                                isFullBleedIllustration = false,
                                glyphScale = 1.0f,
                                strategy = "unwrapped_bezel_board",
                                detectedClutterTags = gTags,
                                preserveNativeScaleCap = true,
                            )
                        }
                    }
                }
            }
        }
        // (#03 番茄小说 white card with bottom tomato bleed, #09 必胜客 white card with full-width bottom red banner!),
        // lock the background surface to clean white!
        var whitePerimSamples = 0; var silverBotSamples = 0; var vividPerimSamples = 0
        for (k in harmRaw.sampR.indices) {
            val sr = harmRaw.sampR[k]; val sg = harmRaw.sampG[k]; val sb = harmRaw.sampB[k]
            val sl = 0.299f * sr + 0.587f * sg + 0.114f * sb
            val sc = maxOf(sr, sg, sb) - minOf(sr, sg, sb)
            if (sl > 238f && sc < 16f) {
                whitePerimSamples++
            } else if (sl in 160f..237f && sc < 14f) {
                silverBotSamples++
            } else if (sc > 45f) {
                vividPerimSamples++
            }
        }
        var upperWhiteCnt = 0; var upperTotCnt = 0
        for (y in hy0..(hy0 + hph / 2) step 2) {
            val ro = y * VP
            for (x in hx0..hx1 step 2) {
                if (!validPlate[ro + x]) continue
                upperTotCnt++
                val cc = px[ro + x]
                val cr = Color.red(cc); val cg = Color.green(cc); val cb = Color.blue(cc)
                if ((0.299f * cr + 0.587f * cg + 0.114f * cb) > 238f && (maxOf(cr, cg, cb) - minOf(cr, cg, cb)) < 16) upperWhiteCnt++
            }
        }
        val upperWhiteFrac = if (upperTotCnt > 0) upperWhiteCnt.toFloat() / upperTotCnt.toFloat() else 0f
        // 2a-map: Multi-quadrant pastel road map with centered vivid navigation arrow (#03 高德地图 only — NEVER #28 腾讯地图!)
        if (!isBotPortrait && hpw > 180 && hph > 180) {
            val innerMap = erode(validPlate, VP, VP, 16)
            var mTot = 0; var mGreen = 0; var mWater = 0; var mWhiteRoad = 0
            val navCand = BooleanArray(VP_N)
            for (i in 0 until VP_N) {
                if (!innerMap[i]) continue
                mTot++
                val cc = px[i]
                val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                val l = 0.299f * rr + 0.587f * gg + 0.114f * bb
                val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                if (ch >= 112 && l in 48f..208f && (bb > rr + 55 || rr > bb + 55)) {
                    navCand[i] = true
                } else if (gg > rr + 22 && gg > bb + 22 && l > 175f) {
                    mGreen++
                } else if (bb > rr + 26 && gg > rr + 14 && l > 175f) {
                    mWater++
                } else if (l >= 250f && ch < 6f) {
                    mWhiteRoad++
                }
            }
            val navCnt = navCand.count { it }
            val isAmapStyle = mGreen >= mTot * 0.06f && mWater >= mTot * 0.05f && mWhiteRoad >= mTot * 0.05f
            if (mTot >= 25000 && navCnt in (mTot * 7 / 100)..(mTot * 44 / 100) && isAmapStyle) {
                val (cleanNav, mapTags) = pruneClutterComponents(fillHoles(erode(dilate(navCand, VP, VP, 2), VP, VP, 2), VP, VP), VP, VP)
                val softNav = blurMask(cleanNav, VP, VP, 1)
                val lArr = FloatArray(VP_N); val cArr = FloatArray(VP_N)
                val wBg = FloatArray(VP_N) { 245f }
                for (i in 0 until VP_N) {
                    val cc = px[i]
                    val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                    lArr[i] = 0.299f * rr + 0.587f * gg + 0.114f * bb
                    cArr[i] = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                }
                val tonalNav = computeSegmentedPlateTonalAlpha(px, lArr, cArr, cleanNav, softNav, wBg, wBg, wBg, isWhitePlate = false, isBottomBleed = false).first
                val fgNav = buildDehaloedRgba(px, cleanNav, cleanNav, softNav, wBg, wBg, wBg)
                val (dayMap342, nightMapOnly342, mapMono342) = buildDayAndNightRoadMapBundle(px, cleanNav, tonalNav)
                return AiAnalysis(
                    fgRgba342 = fgNav,
                    monoAlpha432 = embed342Into432(mapMono342),
                    plateTopColor = Color.rgb(240, 244, 248),
                    plateBotColor = Color.rgb(232, 238, 245),
                    brandColorOrNull = extractVibrantFromPixels(px, cleanNav),
                    bottomBleed = false,
                    isFullBleedIllustration = false,
                    glyphScale = 1.0f,
                    strategy = "full_bleed_map_nav",
                    detectedClutterTags = mapTags,
                    recBgOverride342 = dayMap342,
                    darkBgOverride342 = nightMapOnly342,
                )
            }
        }

        val hasColoredUpperSides = run {
            val sL = samplePatch(hy0 + (hph * 0.18f).toInt(), hy0 + (hph * 0.56f).toInt(), hx0 + 6, hx0 + 22, 6)
            val sR = samplePatch(hy0 + (hph * 0.18f).toInt(), hy0 + (hph * 0.56f).toInt(), max(hx0, hx1 - 22), max(hx0, hx1 - 6), 6)
            val mL = samplePatch(hy0 + (hph * 0.34f).toInt(), hy0 + (hph * 0.66f).toInt(), hx0 + 6, hx0 + 22, 6)
            val mR = samplePatch(hy0 + (hph * 0.34f).toInt(), hy0 + (hph * 0.66f).toInt(), max(hx0, hx1 - 22), max(hx0, hx1 - 6), 6)
            val upColored = sL != null && sR != null &&
                (maxOf(sL[0], sL[1], sL[2]) - minOf(sL[0], sL[1], sL[2])) >= 25f &&
                (maxOf(sR[0], sR[1], sR[2]) - minOf(sR[0], sR[1], sR[2])) >= 25f
            val midColored = mL != null && mR != null &&
                (maxOf(mL[0], mL[1], mL[2]) - minOf(mL[0], mL[1], mL[2])) >= 46f &&
                (maxOf(mR[0], mR[1], mR[2]) - minOf(mR[0], mR[1], mR[2])) >= 46f
            upColored || midColored
        }
        val isAchromaticSilverGradPlate = silverBotSamples >= max(4, (harmRaw.sampR.size * 0.16f).toInt()) && vividPerimSamples == 0
        val forceWhiteCard = !isBotPortrait && !isAchromaticSilverGradPlate && !hasColoredUpperSides && harmRaw.sampR.size >= 16 && (
            whitePerimSamples >= (harmRaw.sampR.size * 0.60f).toInt() ||
                (whitePerimSamples >= (harmRaw.sampR.size * 0.44f).toInt() && upperWhiteFrac >= 0.34f)
            )
        if (forceWhiteCard) {
            tryReconstructBookmarkAndCircularDome(px, validPlate, minX, minY, maxX, maxY)?.let { return it }
        }
        // Detect uniform colored plate with a single-corner ribbon bleed (#10 ALDI MOBILE: 62% uniform navy + 38% red-orange corner arc!)
        // so the corner ribbon never contaminates harm.r/g/b or shifts sky-blue emblems green during dehaloing!
        var uniformClusterLock: FloatArray? = null
        if (!forceWhiteCard && !isBotPortrait && harmRaw.sampR.size >= 16) {
            var bestInliers = 0; var bestIdx = -1
            val nS = harmRaw.sampR.size
            for (i in 0 until nS) {
                var inl = 0
                for (j in 0 until nS) {
                    if (pdist(harmRaw.sampR[i], harmRaw.sampG[i], harmRaw.sampB[i], harmRaw.sampR[j], harmRaw.sampG[j], harmRaw.sampB[j]) <= 18f) inl++
                }
                if (inl > bestInliers) { bestInliers = inl; bestIdx = i }
            }
            if (bestIdx >= 0 && bestInliers >= (nS * 0.54f).toInt()) {
                val inR = ArrayList<Float>(); val inG = ArrayList<Float>(); val inB = ArrayList<Float>()
                var farOutliers = 0
                for (j in 0 until nS) {
                    val d = pdist(harmRaw.sampR[bestIdx], harmRaw.sampG[bestIdx], harmRaw.sampB[bestIdx], harmRaw.sampR[j], harmRaw.sampG[j], harmRaw.sampB[j])
                    if (d <= 18f) {
                        inR.add(harmRaw.sampR[j]); inG.add(harmRaw.sampG[j]); inB.add(harmRaw.sampB[j])
                    } else if (d > 85f) {
                        farOutliers++
                    }
                }
                if (farOutliers >= max(3, (nS * 0.14f).toInt())) {
                    uniformClusterLock = floatArrayOf(medianFloat(inR), medianFloat(inG), medianFloat(inB))
                }
            }
        }
        val hasSingleCornerRibbonOutlier = uniformClusterLock != null
        val harm = if (forceWhiteCard) {
            val wc = Color.rgb(252, 253, 255)
            HarmonicBg(FloatArray(VP_N) { 253f }, FloatArray(VP_N) { 253f }, FloatArray(VP_N) { 254f }, floatArrayOf(253f), floatArrayOf(253f), floatArrayOf(254f), wc, wc, wc)
        } else if (uniformClusterLock != null) {
            val ur = uniformClusterLock[0]; val ug = uniformClusterLock[1]; val ub = uniformClusterLock[2]
            val uc = Color.rgb(ur.roundToInt().coerceIn(0, 255), ug.roundToInt().coerceIn(0, 255), ub.roundToInt().coerceIn(0, 255))
            HarmonicBg(FloatArray(VP_N) { ur }, FloatArray(VP_N) { ug }, FloatArray(VP_N) { ub }, floatArrayOf(ur), floatArrayOf(ug), floatArrayOf(ub), uc, uc, uc)
        } else harmRaw
        val innerV = erode(validPlate, VP, VP, 4)
        var innerCount = 0
        val dist2 = FloatArray(VP_N)
        val lum = FloatArray(VP_N)
        val chroma = FloatArray(VP_N)
        val dvList = ArrayList<Float>(pCnt)

        for (i in 0 until VP_N) {
            val c = px[i]
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
            chroma[i] = maxOf(r, g, b) - minOf(r, g, b)
            val d = pdist(r, g, b, harm.r[i], harm.g[i], harm.b[i])
            dist2[i] = d
            if (innerV[i]) {
                innerCount++
                dvList.add(d)
            }
        }

        val bgMedR = medianFloat(harm.sampR.toList())
        val bgMedG = medianFloat(harm.sampG.toList())
        val bgMedB = medianFloat(harm.sampB.toList())
        val bgMedLum = 0.299f * bgMedR + 0.587f * bgMedG + 0.114f * bgMedB
        val bgChroma = maxOf(bgMedR, bgMedG, bgMedB) - minOf(bgMedR, bgMedG, bgMedB)
        val sortedDv = dvList.sorted()

        // 2b. Direct 2D Harmonic Contrast Matting (also allow pure-white vector bleed logos like #14 星巴克中国 where isBotPortrait was true!)
        val isWhiteCard = bgMedLum > 226f && bgChroma < 20f
        if (!isWhiteCard && sortedDv.size >= 400) {
            val p35 = sortedDv[(sortedDv.size * 0.35f).toInt()]
            val p99 = sortedDv[(sortedDv.size * 0.99f).toInt().coerceAtMost(sortedDv.size - 1)]
            if ((p35 <= 19f || (isBotPortrait && p35 <= 42f && bgChroma >= 75f)) && p99 >= 48f) {
                val candThresh = max(21f, min(36f, p35 + 12f))
                val bgDom = if (bgMedR >= bgMedG && bgMedR >= bgMedB) 0 else if (bgMedG >= bgMedB) 1 else 2
                var candCnt = 0; var brCnt = 0; var dkCnt = 0
                var whiteFgCnt = 0; var colorFgCnt = 0; var sameHueMidContrastCnt = 0
                for (i in 0 until VP_N) {
                    if (innerV[i] && dist2[i] > candThresh) {
                        candCnt++
                        val lumBg = 0.299f * harm.r[i] + 0.587f * harm.g[i] + 0.114f * harm.b[i]
                        if (lum[i] - lumBg > 12f) brCnt++
                        if (lum[i] - lumBg < -26f) dkCnt++
                        if (lum[i] > 230f && chroma[i] < 28f) whiteFgCnt++
                        val c = px[i]
                        val pr = Color.red(c); val pg = Color.green(c); val pb = Color.blue(c)
                        val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                        if (chroma[i] > 80f && pxDom != bgDom) colorFgCnt++
                        if (pxDom == bgDom && chroma[i] > 50f && dist2[i] < 95f) sameHueMidContrastCnt++
                    }
                }
                if (candCnt >= 35 && candCnt <= innerCount * 0.68f) {
                    val brRatio = brCnt.toFloat() / candCnt.toFloat()
                    val dkRatio = dkCnt.toFloat() / candCnt.toFloat()
                    // Require symmetric left+right border white contact for isPureWhiteBleedVector (#14 星巴克中国 = true, #08 语雀 left-only = false!),
                    // AND detect full-width bottom-spanning bright book/footer logos (#26 微信读书 = true!)
                    var rimBrightL = 0; var rimBrightR = 0; var rimBrightB = 0; var rimBrightT = 0
                    var rimContrastL = 0; var rimContrastR = 0; var rimContrastB = 0; var rimContrastT = 0
                    for (t in 0 until VP) {
                        val hitLeftBright = (0..8).any { dx ->
                            val ii = t * VP + (minX + dx).coerceIn(0, VP - 1)
                            validPlate[ii] && lum[ii] > 218f && dist2[ii] > 30f
                        }
                        if (hitLeftBright) rimBrightL++
                        val iL = t * VP + minX.coerceIn(0, VP - 1)
                        val iL2 = t * VP + (minX + 3).coerceIn(0, VP - 1)
                        if ((validPlate[iL] && dist2[iL] > 58f) || (validPlate[iL2] && dist2[iL2] > 58f)) rimContrastL++
                        val iR = t * VP + maxX.coerceIn(0, VP - 1)
                        val iR2 = t * VP + (maxX - 3).coerceIn(0, VP - 1)
                        val hitRightBright = (0..8).any { dx ->
                            val ii = t * VP + (maxX - dx).coerceIn(0, VP - 1)
                            validPlate[ii] && lum[ii] > 218f && dist2[ii] > 30f
                        }
                        if (hitRightBright) rimBrightR++
                        if ((validPlate[iR] && dist2[iR] > 58f) || (validPlate[iR2] && dist2[iR2] > 58f)) rimContrastR++
                        val iB = maxY.coerceIn(0, VP - 1) * VP + t
                        val iB2 = (maxY - 3).coerceIn(0, VP - 1) * VP + t
                        if ((validPlate[iB] && lum[iB] > 218f && dist2[iB] > 30f) || (validPlate[iB2] && lum[iB2] > 218f && dist2[iB2] > 30f)) rimBrightB++
                        if ((validPlate[iB] && dist2[iB] > 58f) || (validPlate[iB2] && dist2[iB2] > 58f)) rimContrastB++
                        val iT = minY.coerceIn(0, VP - 1) * VP + t
                        val iT2 = (minY + 3).coerceIn(0, VP - 1) * VP + t
                        if ((validPlate[iT] && lum[iT] > 218f && dist2[iT] > 30f) || (validPlate[iT2] && lum[iT2] > 218f && dist2[iT2] > 30f)) rimBrightT++
                        if ((validPlate[iT] && dist2[iT] > 58f) || (validPlate[iT2] && dist2[iT2] > 58f)) rimContrastT++
                    }
                    val isSingleCornerContrastPre = (rimContrastT >= 18 && rimContrastL >= 18 && rimContrastB < 6 && rimContrastR < 6) ||
                        (rimContrastT >= 18 && rimContrastR >= 18 && rimContrastB < 6 && rimContrastL < 6)
                    val isPureWhiteBleedVector = isBotPortrait && rimBrightL >= 16 && rimBrightR >= 16 &&
                        brRatio >= 0.88f && dkRatio < 0.02f &&
                        whiteFgCnt >= candCnt * 0.78f && colorFgCnt < max(20, (candCnt * 0.01f).toInt()) && bgChroma >= 70f
                    // Exclude shaded same-hue 3D surfaces (#34 南方航空 royal-blue shaded tailfin!) so U²-Netp + border flood preserves full silhouette!
                    val isBrightLogo = ((!isBotPortrait && brRatio >= 0.78f && dkRatio < 0.05f && sameHueMidContrastCnt < candCnt * 0.24f) || isPureWhiteBleedVector)
                    val isFullSpanBrightBleed = isBrightLogo && (
                        (rimBrightL >= 16 && rimBrightR >= 16 && rimBrightB >= 28) ||
                            rimBrightB >= (hpw * 0.65f).toInt()
                        )
                    val isTopBrightBleed = isBrightLogo && !isFullSpanBrightBleed &&
                        rimBrightT >= 12 && rimBrightB < 6 && rimBrightL < 6 && rimBrightR < 6
                    val isLeftBrightBleed = isBrightLogo && !isFullSpanBrightBleed && !isTopBrightBleed &&
                        rimBrightL >= 12 && rimBrightR < 6 && rimBrightT < 6 && rimBrightB < 6
                    val isHorizBrightBleed = isBrightLogo && !isFullSpanBrightBleed && !isTopBrightBleed &&
                        rimBrightL >= 16 && rimBrightR >= 16 && rimBrightT < 6 && rimBrightB < 6
                    val isDarkInkLogo = !isBotPortrait && dkRatio >= 0.78f && brRatio < 0.05f && bgChroma >= 45f
                    if (isBrightLogo || isDarkInkLogo) {
                        val lowD = max(18f, p35 + 10f)
                        val highD = max(lowD + 26f, p99 * 0.62f)
                        val dampColor = isBrightLogo && whiteFgCnt > 60 && colorFgCnt > 60
                        // Only use strict pure-white extraction when NO genuine opposite-hue secondary brand accent exists
                        // (protects #10 携程旅行's ~7% orange belly wave AND #16 iFAST GB's cyan dot-matrix arcs!)
                        val pureWhiteOnColor = isBrightLogo && whiteFgCnt >= candCnt * 0.68f &&
                            colorFgCnt < max(20, (candCnt * 0.012f).toInt()) &&
                            bgChroma >= 45f && bgMedLum < 195f
                        // Analytical Level-Set Curve Smoothing for dark-ink logos (#21 Lloyds black stallion w/ hollow tail/spine/head cutouts!):
                        // Eliminates all WebP 4x4 block burrs & pixel staircases while keeping 1px sub-pixel razor sharpness and 100% clean alpha=0 cutouts!
                        val pureBlackInkOnColor = isDarkInkLogo && colorFgCnt < candCnt * 0.05f
                        val darkInkAlphaArr = if (pureBlackInkOnColor) {
                            val tBg = FloatArray(VP_N) { idx ->
                                val cc = px[idx]
                                val pr = Color.red(cc).toFloat(); val pg = Color.green(cc).toFloat(); val pb = Color.blue(cc).toFloat()
                                val br = harm.r[idx]; val bg = harm.g[idx]; val bb = harm.b[idx]
                                ((pr * br + pg * bg + pb * bb) / max(1200f, br * br + bg * bg + bb * bb)).coerceIn(0f, 1f)
                            }
                            // Measure actual ink baseline tBg (#22 Lloyds pure black = 0.00; #01 KakaoTalk chocolate brown = 0.24!)
                            val inkSamples = ArrayList<Float>()
                            for (idx in 0 until VP_N step 2) if (innerV[idx] && tBg[idx] < 0.52f) inkSamples.add(tBg[idx])
                            inkSamples.sort()
                            val inkBaseT = if (inkSamples.size >= 20) inkSamples[(inkSamples.size * 0.25f).toInt()] else 0f

                            val outerHigh = max(0.78f, inkBaseT + 0.54f).coerceAtMost(0.94f)
                            val outerSpan = max(0.28f, outerHigh - (inkBaseT + 0.12f))
                            val outerRaw = FloatArray(VP_N) { idx -> if (innerV[idx]) ((outerHigh - tBg[idx]) / outerSpan).coerceIn(0f, 1f) else 0f }
                            val outerPhi = gaussianBlurFloat(outerRaw, VP, VP, r = 1, passes = 3)
                            val outerSmooth = levelSetSmoothAlpha(outerPhi, VP, VP, thresh = 0.50f, aaHalfWidth = 0.65f)

                            val solidThresh = (inkBaseT + 0.22f).coerceIn(0.44f, 0.68f)
                            val extThresh = (inkBaseT + 0.48f).coerceIn(0.72f, 0.88f)
                            val solidFilled = fillHoles(BooleanArray(VP_N) { innerV[it] && tBg[it] < solidThresh }, VP, VP)
                            val bgOrExt = BooleanArray(VP_N) { !solidFilled[it] || tBg[it] >= extThresh }
                            val bgOrExtDil2 = dilate(bgOrExt, VP, VP, 2)
                            val extGuardBlur = gaussianBlurFloat(FloatArray(VP_N) { if (bgOrExtDil2[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
                            val extGuardSoft = FloatArray(VP_N) { (1f - extGuardBlur[it]).coerceIn(0f, 1f) }

                            val tDenoise = gaussianBlurFloat(tBg, VP, VP, r = 1, passes = 2)
                            val tWide = gaussianBlurFloat(tDenoise, VP, VP, r = 4, passes = 2)
                            val cutStart = inkBaseT + 0.115f
                            val cutSpan = max(0.145f, (0.86f - cutStart) * 0.28f)
                            val cutFieldRaw = FloatArray(VP_N) { idx ->
                                val cs = ((tDenoise[idx] - cutStart) / cutSpan).coerceIn(0f, 1f)
                                val rs = (((tDenoise[idx] - tWide[idx]) - 0.036f) / 0.090f).coerceIn(0f, 1f)
                                max(cs, rs * 0.90f) * extGuardSoft[idx]
                            }
                            val (cLbl, cNum, cCnt) = labelComponents(BooleanArray(VP_N) { cutFieldRaw[it] > 0.35f }, VP, VP)
                            val keepCut = BooleanArray(cNum + 1)
                            var hasCutout = false
                            for (cid in 1..cNum) if (cCnt[cid] >= 10) { keepCut[cid] = true; hasCutout = true }

                            val cutPunch = if (hasCutout) {
                                val validZone = dilate(BooleanArray(VP_N) { keepCut[cLbl[it]] }, VP, VP, 5)
                                for (idx in 0 until VP_N) if (!validZone[idx]) cutFieldRaw[idx] = 0f
                                val cutPhi = gaussianBlurFloat(cutFieldRaw, VP, VP, r = 3, passes = 3)
                                val localPeak = maxFilterFloat(cutPhi, VP, VP, 5)
                                val cutPhiNorm = FloatArray(VP_N) { idx ->
                                    if (cutPhi[idx] > 0.06f) {
                                        (cutPhi[idx] / min(1f, max(0.32f, localPeak[idx]) * 1.06f)).coerceIn(0f, 1f)
                                    } else 0f
                                }
                                val cutPhiSmooth = gaussianBlurFloat(cutPhiNorm, VP, VP, r = 1, passes = 2)
                                val lsPunch = levelSetSmoothAlpha(cutPhiSmooth, VP, VP, thresh = 0.50f, aaHalfWidth = 0.65f)
                                FloatArray(VP_N) { idx -> lsPunch[idx] * (extGuardSoft[idx] * 1.2f).coerceIn(0f, 1f) }
                            } else FloatArray(VP_N)

                            FloatArray(VP_N) { idx ->
                                if (!innerV[idx]) 0f else outerSmooth[idx] * (1f - cutPunch[idx]) * 255f
                            }
                        } else null

                        val edgeCheckV = when {
                            isFullSpanBrightBleed || isHorizBrightBleed || isSingleCornerContrastPre || hasSingleCornerRibbonOutlier -> validPlate
                            isTopBrightBleed -> BooleanArray(VP_N) { idx -> if (idx / VP <= minY + 8) validPlate[idx] else innerV[idx] }
                            isLeftBrightBleed -> BooleanArray(VP_N) { idx -> if (idx % VP <= minX + 8) validPlate[idx] else innerV[idx] }
                            else -> innerV
                        }
                        val baseAlpha = FloatArray(VP_N)
                        for (i in 0 until VP_N) {
                            if (!edgeCheckV[i]) continue
                            val c = px[i]
                            val lumBg = 0.299f * harm.r[i] + 0.587f * harm.g[i] + 0.114f * harm.b[i]
                            val bgMin = minOf(harm.r[i], harm.g[i], harm.b[i])
                            val pxMin = minOf(Color.red(c), Color.green(c), Color.blue(c)).toFloat()
                            val tWhite = ((pxMin - bgMin) / max(35f, 255f - bgMin)).coerceIn(0f, 1f)
                            var a = if (pureWhiteOnColor) {
                                // Linear white-over-brand unmixing: preserves sub-pixel anti-aliasing with zero jaggies or erosion!
                                if (lum[i] > lumBg + 12f) ((tWhite - 0.06f) / 0.52f).coerceIn(0f, 1f) * 255f else 0f
                            } else if (darkInkAlphaArr != null) {
                                darkInkAlphaArr[i]
                            } else if (isBrightLogo && whiteFgCnt >= candCnt * 0.35f && lum[i] < lumBg - 2f && chroma[i] >= 32f) {
                                // Strip darker colored cast drop-shadows around bright white+accent emblems (#31 美颜相机 pink-purple halo on Dark mode!)
                                0f
                            } else {
                                val da = ((dist2[i] - lowD) / (highD - lowD)).coerceIn(0f, 1f) * 255f
                                if (isBrightLogo && lum[i] > lumBg + 14f && colorFgCnt < candCnt * 0.12f) {
                                    max(da, ((tWhite - 0.08f) / 0.54f).coerceIn(0f, 1f) * 255f)
                                } else da
                            }
                            if (dampColor && !pureWhiteOnColor) {
                                val pr = Color.red(c); val pg = Color.green(c); val pb = Color.blue(c)
                                val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                                // Never damp genuine opposite-hue brand accents (#10 携程旅行) OR high-luminance bright sky-blue emblems on dark navy (#10 ALDI MOBILE 'A' stripes!)
                                if (pxDom == bgDom && lum[i] < lumBg + 52f) {
                                    val cd = ((chroma[i] - 55f) / 55f).coerceIn(0f, 1f) * 0.38f
                                    a *= (1f - cd)
                                }
                            }
                            baseAlpha[i] = a
                        }

                        val rawBin = BooleanArray(VP_N) { baseAlpha[it] > if (pureWhiteOnColor) 36f else 38f }
                        val (cleanBin, tags) = if (stripPromoClutter) {
                            pruneClutterComponents(rawBin, VP, VP, preserveFineDots = !pureWhiteOnColor)
                        } else {
                            rawBin to emptyList()
                        }
                        // Prune faint translucent background reflection hairs (#10 Ctrip cid=3 max_a=119!)
                        val (hLbl, hNum, hCnt) = labelComponents(cleanBin, VP, VP)
                        if (hNum >= 2) {
                            var hMaxCnt = 0
                            val hMaxAlpha = FloatArray(hNum + 1)
                            for (i in 0 until VP_N) {
                                val cid = hLbl[i]
                                if (cid > 0) {
                                    if (hCnt[cid] > hMaxCnt) hMaxCnt = hCnt[cid]
                                    if (baseAlpha[i] > hMaxAlpha[cid]) hMaxAlpha[cid] = baseAlpha[i]
                                }
                            }
                            for (i in 0 until VP_N) {
                                val cid = hLbl[i]
                                if (cid > 0 && ((hCnt[cid] < hMaxCnt * 0.015f && hMaxAlpha[cid] < 155f) || (hCnt[cid] < hMaxCnt * 0.28f && hMaxAlpha[cid] < 135f))) {
                                    cleanBin[i] = false
                                }
                            }
                        }
                        // Strip iOS 26 Liquid-Glass outer squircle specular rim highlights (#06 DuckDuckGo, #24 KAYAK, #32 Trello, #42 Wattpad!)
                        // so outer icon boundaries are NEVER shrunk into the 72% center of generated icons!
                        val hasAnyHarmonicBleed = isFullSpanBrightBleed || isTopBrightBleed || isLeftBrightBleed ||
                            isHorizBrightBleed || isSingleCornerContrastPre || hasSingleCornerRibbonOutlier
                        if (!hasAnyHarmonicBleed) {
                            val innerSafe9 = erode(validPlate, VP, VP, 9)
                            val (rLbl, rNum, _) = labelComponents(cleanBin, VP, VP)
                            if (rNum >= 1) {
                                val touchesInner140 = BooleanArray(rNum + 1)
                                for (i in 0 until VP_N) {
                                    val c = rLbl[i]
                                    if (c > 0) {
                                        val ux = abs((i % VP) - 170.5f) / 140f
                                        val uy = abs((i / VP) - 170.5f) / 140f
                                        if ((ux * ux * ux * ux + uy * uy * uy * uy) <= 1.0f) touchesInner140[c] = true
                                    }
                                }
                                for (i in 0 until VP_N) {
                                    val c = rLbl[i]
                                    if (!innerSafe9[i] || (c > 0 && !touchesInner140[c])) {
                                        cleanBin[i] = false
                                    }
                                }
                            }
                        }
                        val cleanGuard = dilate(cleanBin, VP, VP, 2)
                        val outRgba = IntArray(VP_N)
                        for (i in 0 until VP_N) {
                            if (!cleanGuard[i]) {
                                baseAlpha[i] = 0f
                                continue
                            }
                            val aFloat = (baseAlpha[i] / 255f).coerceIn(0f, 1f)
                            if (aFloat < 0.05f) continue
                            val c = px[i]
                            if (pureWhiteOnColor || (isBrightLogo && lum[i] > 224f && chroma[i] < 32f)) {
                                outRgba[i] = Color.argb((aFloat * 255f).roundToInt().coerceIn(1, 255), 255, 255, 255)
                            } else if (isDarkInkLogo && lum[i] < 36f && chroma[i] < 18f) {
                                outRgba[i] = Color.argb((aFloat * 255f).roundToInt().coerceIn(1, 255), 14, 14, 16)
                            } else if (pureBlackInkOnColor && lum[i] < 85f) {
                                // Preserve dark chocolate/navy ink hue (#01 KakaoTalk brown bubble on yellow ART+!)
                                val invA = 1f - aFloat
                                val denom = aFloat.coerceAtLeast(0.45f)
                                val ur = ((Color.red(c) - invA * harm.r[i]) / denom).roundToInt().coerceIn(0, 110)
                                val ug = ((Color.green(c) - invA * harm.g[i]) / denom).roundToInt().coerceIn(0, 95)
                                val ub = ((Color.blue(c) - invA * harm.b[i]) / denom).roundToInt().coerceIn(0, 95)
                                outRgba[i] = Color.argb((aFloat * 255f).roundToInt().coerceIn(1, 255), ur, ug, ub)
                            } else {
                                val invA = 1f - aFloat
                                val denom = aFloat.coerceAtLeast(0.28f)
                                val ur = ((Color.red(c) - invA * harm.r[i]) / denom).roundToInt().coerceIn(0, 255)
                                val ug = ((Color.green(c) - invA * harm.g[i]) / denom).roundToInt().coerceIn(0, 255)
                                val ub = ((Color.blue(c) - invA * harm.b[i]) / denom).roundToInt().coerceIn(0, 255)
                                outRgba[i] = Color.argb((aFloat * 255f).roundToInt().coerceIn(1, 255), ur, ug, ub)
                            }
                        }
                        val monoOut = if (pureWhiteOnColor) {
                            FloatArray(VP_N) { (((baseAlpha[it] / 255f - 0.06f) / 0.42f).coerceIn(0f, 1f)) * 255f }
                        } else if (isBrightLogo && whiteFgCnt > 100 && colorFgCnt >= 20) {
                            // Crisp 2-tier Monet separation for white-plus-accent emblems (#10 携程旅行: white dolphin=255, orange wave=160)
                            val accInd = FloatArray(VP_N) { idx ->
                                val cc = px[idx]
                                val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                                val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                                if (cleanGuard[idx] && pxDom != bgDom && chroma[idx] > 65f) 1f else 0f
                            }
                            val accSmooth = levelSetSmoothAlpha(gaussianBlurFloat(accInd, VP, VP, r = 1, passes = 2), VP, VP)
                            FloatArray(VP_N) { idx ->
                                val sil = (((baseAlpha[idx] / 255f) - 0.06f) / 0.42f).coerceIn(0f, 1f)
                                val tier = 255f * (1f - accSmooth[idx]) + 160f * accSmooth[idx]
                                (tier * sil).coerceIn(0f, 255f)
                            }
                        } else baseAlpha
                        val bColContrast = outerFrameBrandColor ?: vibrantOrNull(harm.medColor) ?: extractVibrantFromPixels(outRgba)
                        var hBleedL = 0; var hBleedR = 0; var hBleedB = 0
                        if (isFullSpanBrightBleed) {
                            for (t in 0 until VP) {
                                if (cleanBin[t * VP + minX.coerceIn(0, VP - 1)] || cleanBin[t * VP + (minX + 2).coerceIn(0, VP - 1)]) hBleedL++
                                if (cleanBin[t * VP + maxX.coerceIn(0, VP - 1)] || cleanBin[t * VP + (maxX - 2).coerceIn(0, VP - 1)]) hBleedR++
                                if (cleanBin[maxY.coerceIn(0, VP - 1) * VP + t] || cleanBin[(maxY - 2).coerceIn(0, VP - 1) * VP + t]) hBleedB++
                            }
                        }
                        val isThreeEdgeWhiteBleed = isFullSpanBrightBleed && (
                            (hBleedL >= 16 && hBleedR >= 16 && hBleedB >= 28) ||
                                hBleedB >= (hpw * 0.65f).toInt()
                            )
                        var hBleedT = 0
                        if (isTopBrightBleed) {
                            for (t in 0 until VP) {
                                if (cleanBin[minY.coerceIn(0, VP - 1) * VP + t] || cleanBin[(minY + 2).coerceIn(0, VP - 1) * VP + t]) hBleedT++
                            }
                        }
                        val verifiedTopContrastBleed = isTopBrightBleed && hBleedT >= 12
                        var cBleedT = 0; var cBleedB = 0; var cBleedL = 0; var cBleedR = 0
                        if ((isSingleCornerContrastPre || hasSingleCornerRibbonOutlier) && !isThreeEdgeWhiteBleed && !verifiedTopContrastBleed) {
                            for (t in 0 until VP) {
                                if (cleanBin[minY.coerceIn(0, VP - 1) * VP + t] || cleanBin[(minY + 4).coerceIn(0, VP - 1) * VP + t]) cBleedT++
                                if (cleanBin[maxY.coerceIn(0, VP - 1) * VP + t] || cleanBin[(maxY - 4).coerceIn(0, VP - 1) * VP + t]) cBleedB++
                                if (cleanBin[t * VP + minX.coerceIn(0, VP - 1)] || cleanBin[t * VP + (minX + 4).coerceIn(0, VP - 1)]) cBleedL++
                                if (cleanBin[t * VP + maxX.coerceIn(0, VP - 1)] || cleanBin[t * VP + (maxX - 4).coerceIn(0, VP - 1)]) cBleedR++
                            }
                        }
                        val verifiedCornerRibbonBleed = (isSingleCornerContrastPre || hasSingleCornerRibbonOutlier) && (
                            (cBleedT >= 16 && cBleedL >= 16 && cBleedB < 6 && cBleedR < 6) ||
                                (cBleedT >= 16 && cBleedR >= 16 && cBleedB < 6 && cBleedL < 6)
                            )
                        if (verifiedCornerRibbonBleed) {
                            // Extrapolate corner ribbon across the prebaked superellipse corner mask so 1x1 & 2x2 dock 100% flush with zero gap!
                            val padC = 14
                            for (y in 0 until (VP / 2)) {
                                var firstOpX = -1
                                for (x in 0..padC) if (((outRgba[y * VP + x] ushr 24) and 0xFF) >= 128) { firstOpX = x; break }
                                if (firstOpX in 1..padC && cBleedL >= 16) {
                                    for (x in 0 until firstOpX) { outRgba[y * VP + x] = outRgba[y * VP + firstOpX]; monoOut[y * VP + x] = monoOut[y * VP + firstOpX] }
                                }
                                var lastOpX = -1
                                for (x in (VP - 1) downTo (VP - 1 - padC)) if (((outRgba[y * VP + x] ushr 24) and 0xFF) >= 128) { lastOpX = x; break }
                                if (lastOpX in (VP - 1 - padC) until (VP - 1) && cBleedR >= 16) {
                                    for (x in (lastOpX + 1) until VP) { outRgba[y * VP + x] = outRgba[y * VP + lastOpX]; monoOut[y * VP + x] = monoOut[y * VP + lastOpX] }
                                }
                            }
                            for (x in 0 until VP) {
                                var firstOpY = -1
                                for (y in 0..padC) if (((outRgba[y * VP + x] ushr 24) and 0xFF) >= 128) { firstOpY = y; break }
                                if (firstOpY in 1..padC && cBleedT >= 16) {
                                    for (y in 0 until firstOpY) { outRgba[y * VP + x] = outRgba[firstOpY * VP + x]; monoOut[y * VP + x] = monoOut[firstOpY * VP + x] }
                                }
                            }
                        }
                        var hBleedLContrast = 0
                        if (isLeftBrightBleed) {
                            for (t in 0 until VP) {
                                if ((0..8).any { dx -> cleanBin[t * VP + (minX + dx).coerceIn(0, VP - 1)] }) hBleedLContrast++
                            }
                        }
                        val verifiedLeftContrastBleed = isLeftBrightBleed && hBleedLContrast >= 12
                        var hBleedRContrast = 0
                        if (isHorizBrightBleed) {
                            for (t in 0 until VP) {
                                if ((0..8).any { dx -> cleanBin[t * VP + (minX + dx).coerceIn(0, VP - 1)] }) hBleedLContrast++
                                if ((0..8).any { dx -> cleanBin[t * VP + (maxX - dx).coerceIn(0, VP - 1)] }) hBleedRContrast++
                            }
                        }
                        val verifiedHorizContrastBleed = isHorizBrightBleed && hBleedLContrast >= 12 && hBleedRContrast >= 12
                        if (verifiedLeftContrastBleed || verifiedHorizContrastBleed) {
                            for (y in 0 until VP) {
                                var fx = -1
                                for (x in 0..12) if (((outRgba[y * VP + x] ushr 24) and 0xFF) >= 96) { fx = x; break }
                                if (fx in 1..12) {
                                    for (x in 0 until fx) { outRgba[y * VP + x] = outRgba[y * VP + fx]; monoOut[y * VP + x] = monoOut[y * VP + fx] }
                                }
                                if (verifiedHorizContrastBleed) {
                                    var lx = -1
                                    for (x in (VP - 1) downTo (VP - 13)) if (((outRgba[y * VP + x] ushr 24) and 0xFF) >= 96) { lx = x; break }
                                    if (lx in (VP - 13) until (VP - 1)) {
                                        for (x in (lx + 1) until VP) { outRgba[y * VP + x] = outRgba[y * VP + lx]; monoOut[y * VP + x] = monoOut[y * VP + lx] }
                                    }
                                }
                            }
                        }
                        val fgContrastBmp = Bitmap.createBitmap(outRgba, VP, VP, Bitmap.Config.ARGB_8888)
                        return AiAnalysis(
                            fgRgba342 = fgContrastBmp,
                            monoAlpha432 = embed342Into432(monoOut),
                            plateTopColor = harm.topColor,
                            plateBotColor = harm.botColor,
                            brandColorOrNull = bColContrast,
                            bottomBleed = isThreeEdgeWhiteBleed,
                            leftBleed = verifiedLeftContrastBleed,
                            topBleed = verifiedTopContrastBleed,
                            horizSpanBleed = verifiedHorizContrastBleed,
                            dualCornerBleed = verifiedCornerRibbonBleed,
                            isFullBleedIllustration = false,
                            glyphScale = 1.0f,
                            strategy = "harmonic2d_contrast_logo",
                            detectedClutterTags = tags,
                            preserveNativeScaleCap = pCnt >= (VP_N * 0.70f).toInt() && tags.isEmpty(),
                        )
                    }
                }
            }
        }

        // 2d. Busy Multi-Tile Map Background with Centered Vivid Emblem (e.g. 高德地图)
        // Never intercept bottom-bannered sky/colored plates (#01 驾考宝典 sky-blue plate + red "新规题库" banner!) before tryStripPlatePromoBanner!
        val hasContrastingBottomBanner = run {
            val bBot = samplePatch(max(hy0, hy1 - 14), hy1, hx0 + (hpw * 0.24f).toInt(), hx0 + (hpw * 0.76f).toInt(), 8)
            val bMidL = samplePatch(hy0 + (hph * 0.24f).toInt(), hy0 + (hph * 0.52f).toInt(), hx0 + 12, hx0 + 28, 5)
            val bMidR = samplePatch(hy0 + (hph * 0.24f).toInt(), hy0 + (hph * 0.52f).toInt(), max(hx0, hx1 - 28), max(hx0, hx1 - 12), 5)
            bBot != null && bMidL != null && bMidR != null &&
                pdist(bMidL[0], bMidL[1], bMidL[2], bMidR[0], bMidR[1], bMidR[2]) < 42f &&
                pdist(bBot[0], bBot[1], bBot[2], 0.5f * (bMidL[0] + bMidR[0]), 0.5f * (bMidL[1] + bMidR[1]), 0.5f * (bMidL[2] + bMidR[2])) > 72f
        }
        val hasUniformChromaticTop = run {
            val tLums = ArrayList<Float>(); val tRs = ArrayList<Float>(); val tGs = ArrayList<Float>(); val tBs = ArrayList<Float>()
            for (yy in (hy0 + 2)..min(VP - 1, hy0 + 18) step 2) {
                for (xx in (hx0 + (hpw * 0.16f).toInt())..(hx0 + (hpw * 0.84f).toInt()) step 4) {
                    if (validPlate[yy * VP + xx]) {
                        val cc = px[yy * VP + xx]
                        val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                        tRs.add(rr); tGs.add(gg); tBs.add(bb)
                        tLums.add(0.299f * rr + 0.587f * gg + 0.114f * bb)
                    }
                }
            }
            if (tLums.size >= 12) {
                val mr = medianFloat(tRs); val mg = medianFloat(tGs); val mb = medianFloat(tBs)
                stdFloat(tLums) < 14f && (maxOf(mr, mg, mb) - minOf(mr, mg, mb)) > 42f
            } else false
        }
        val nSamples = harm.sampR.size
        val boundaryStd = (stdFloat(harm.sampR.toList()) + stdFloat(harm.sampG.toList()) + stdFloat(harm.sampB.toList())) / 3f
        val rawBoundaryStd = if (harmRaw.sampR.size >= 4) {
            (stdFloat(harmRaw.sampR.toList()) + stdFloat(harmRaw.sampG.toList()) + stdFloat(harmRaw.sampB.toList())) / 3f
        } else boundaryStd

        // 2d-pre. Crisp Royal-Blue Duotone Navigation Emblem over Multi-Quadrant Pastel Map (#15 高德地图):
        // Uses rawBoundaryStd (immune to forceWhiteCard overwriting harm.sampR!) and analytically unmixes the 2-facet blue airplane!
        if (!isBotPortrait && rawBoundaryStd > 20f && (bgMedLum > 168f || forceWhiteCard)) {
            val bluePlaneCore = BooleanArray(VP_N) { idx ->
                if (!innerV[idx]) false
                else {
                    val cc = px[idx]
                    val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                    bb >= 205 && rr <= 42 && (bb - gg) >= 72 && (bb - rr) >= 145
                }
            }
            val (bpClean, bpTags) = pruneClutterComponents(bluePlaneCore, VP, VP)
            val bpCnt = bpClean.count { it }
            if (bpCnt in (innerCount * 8 / 100)..(innerCount * 45 / 100)) {
                val bpDil6 = dilate(bpClean, VP, VP, 6)
                var greenMapPx = 0; var waterMapPx = 0; var whiteRoadPx = 0; var extMapTot = 0
                for (i in 0 until VP_N) {
                    if (!innerV[i] || bpDil6[i]) continue
                    extMapTot++
                    val cc = px[i]
                    val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                    if (gg > rr + 20 && gg > bb + 20 && lum[i] > 170f) greenMapPx++
                    else if (bb > rr + 25 && gg > rr + 14 && (bb - gg) <= 45 && lum[i] > 170f) waterMapPx++
                    else if (lum[i] > 235f && chroma[i] < 24f) whiteRoadPx++
                }
                if (extMapTot >= 8000 && greenMapPx >= extMapTot * 0.06f && waterMapPx >= extMapTot * 0.05f && whiteRoadPx >= extMapTot * 0.08f) {
                    val bpEr2 = erode(bpClean, VP, VP, 2)
                    val gVals = ArrayList<Float>()
                    for (i in 0 until VP_N) if (bpEr2[i]) gVals.add(Color.green(px[i]).toFloat())
                    if (gVals.size >= 200) {
                        gVals.sort()
                        val gFold = gVals[(gVals.size * 0.08f).toInt()]
                        val gWing = gVals[(gVals.size * 0.72f).toInt()]
                        val bFold = 240f; val bWing = 254f
                        val bpGuard = dilate(bpClean, VP, VP, 3)
                        val covRaw = FloatArray(VP_N) { idx ->
                            if (!bpGuard[idx] || !validPlate[idx]) 0f
                            else {
                                val cc = px[idx]
                                val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                                val c1 = ((bb - gg) - 34f) / 84f
                                val c2 = ((140f - rr) / 128f).coerceIn(0f, 1f) * ((bb - 195f) / 48f).coerceIn(0f, 1f)
                                max(c1, c2).coerceIn(0f, 1f)
                            }
                        }
                        val covPhi = gaussianBlurFloat(covRaw, VP, VP, r = 1, passes = 2)
                        val smoothSil = levelSetSmoothAlpha(covPhi, VP, VP, thresh = 0.47f, aaHalfWidth = 0.56f)
                        val hasTwoBlueFacets = (gWing - gFold) >= 24f
                        val foldIndRaw = FloatArray(VP_N) { idx ->
                            if (bpClean[idx] && hasTwoBlueFacets && Color.green(px[idx]) < 0.5f * (gFold + gWing)) 1f else 0f
                        }
                        val foldSmooth = if (hasTwoBlueFacets) {
                            levelSetSmoothAlpha(gaussianBlurFloat(foldIndRaw, VP, VP, r = 1, passes = 2), VP, VP, thresh = 0.50f, aaHalfWidth = 0.60f)
                        } else FloatArray(VP_N)

                        val outNavRgba = IntArray(VP_N)
                        val outNavMono = FloatArray(VP_N)
                        for (i in 0 until VP_N) {
                            val a = smoothSil[i]
                            if (a <= 0.008f) continue
                            val f = foldSmooth[i]
                            val gr = 0
                            val gg = (gWing * (1f - f) + gFold * f).roundToInt().coerceIn(0, 255)
                            val gb = (bWing * (1f - f) + bFold * f).roundToInt().coerceIn(0, 255)
                            outNavRgba[i] = Color.argb((a * 255f).roundToInt().coerceIn(1, 255), gr, gg, gb)
                            val tier = 255f * (1f - f) + 148f * f
                            outNavMono[i] = (tier * a).coerceIn(0f, 255f)
                        }
                        val cleanNavBmp = Bitmap.createBitmap(outNavRgba, VP, VP, Bitmap.Config.ARGB_8888)
                        return AiAnalysis(
                            fgRgba342 = cleanNavBmp,
                            monoAlpha432 = embed342Into432(outNavMono),
                            plateTopColor = Color.rgb(250, 252, 255),
                            plateBotColor = Color.rgb(242, 247, 253),
                            brandColorOrNull = Color.rgb(0, gWing.roundToInt().coerceIn(90, 160), 254),
                            bottomBleed = false,
                            isFullBleedIllustration = false,
                            glyphScale = 1.0f,
                            strategy = "map_clean_emblem_2tier",
                            detectedClutterTags = bpTags,
                        )
                    }
                }
            }
        }

        // 2d-constellation. Crisp White Typography + Concentric Micro-Dot Constellation Ring on Smooth Gradient Plate (#31 iFAST GB):
        // Analytically unmixes individual round micro-dots via r=5 local high-pass normalized by r=6 peak envelope so all 4 concentric
        // dot arcs stay 100% round, separated, and complete from top-right around left to bottom-left (zero gap-bridging worms!).
        if (!isWhiteCard && !hasContrastingBottomBanner && rawBoundaryStd < 52f && bgMedLum < 165f && bgChroma > 28f) {
            val rArr = FloatArray(VP_N); val gArr = FloatArray(VP_N); val bArr = FloatArray(VP_N)
            for (i in 0 until VP_N) {
                val cc = px[i]
                rArr[i] = Color.red(cc).toFloat()
                gArr[i] = Color.green(cc).toFloat()
                bArr[i] = Color.blue(cc).toFloat()
            }
            val bR5 = boxBlurFloat(rArr, VP, VP, 5)
            val bG5 = boxBlurFloat(gArr, VP, VP, 5)
            val bB5 = boxBlurFloat(bArr, VP, VP, 5)

            val aRArr = FloatArray(VP_N); val aGArr = FloatArray(VP_N); val aBArr = FloatArray(VP_N)
            var pureWCnt = 0
            var wx0 = VP; var wx1 = -1; var wy0 = VP; var wy1 = -1
            for (i in 0 until VP_N) {
                if (!innerV[i]) continue
                val ar = ((rArr[i] - harm.r[i]) / max(35f, 255f - harm.r[i])).coerceIn(0f, 1f)
                val ag = ((gArr[i] - harm.g[i]) / max(35f, 255f - harm.g[i])).coerceIn(0f, 1f)
                val ab = ((bArr[i] - harm.b[i]) / max(35f, 255f - harm.b[i])).coerceIn(0f, 1f)
                aRArr[i] = ar; aGArr[i] = ag; aBArr[i] = ab
                val minA = minOf(ar, ag, ab)
                val spreadA = maxOf(ar, ag, ab) - minA
                if (minA > 0.85f && spreadA < 0.11f) {
                    pureWCnt++
                    val x = i % VP; val y = i / VP
                    if (x < wx0) wx0 = x; if (x > wx1) wx1 = x
                    if (y < wy0) wy0 = y; if (y > wy1) wy1 = y
                }
            }
            if (pureWCnt in 280..14000 && wx1 >= wx0 && wy1 >= wy0) {
                val wBoxX0 = (wx0 - 6).coerceAtLeast(0); val wBoxX1 = (wx1 + 6).coerceAtMost(VP - 1)
                val wBoxY0 = (wy0 - 6).coerceAtLeast(0); val wBoxY1 = (wy1 + 8).coerceAtMost(VP - 1)
                val wAlpha = FloatArray(VP_N)
                for (y in wBoxY0..wBoxY1) {
                    val ro = y * VP
                    for (x in wBoxX0..wBoxX1) {
                        val i = ro + x
                        if (!innerV[i]) continue
                        val minA = minOf(aRArr[i], aGArr[i], aBArr[i])
                        val spreadA = maxOf(aRArr[i], aGArr[i], aBArr[i]) - minA
                        if (spreadA < 0.28f) {
                            wAlpha[i] = ((minA - 0.05f) / 0.78f).coerceIn(0f, 1f)
                        }
                    }
                }
                val dotExcl = dilate(BooleanArray(VP_N) { wAlpha[it] > 0.12f }, VP, VP, 2)
                val dDot = FloatArray(VP_N)
                for (y in 22 until (VP - 22)) {
                    val ro = y * VP
                    for (x in 22 until (VP - 22)) {
                        val i = ro + x
                        if (innerV[i] && !dotExcl[i]) {
                            dDot[i] = maxOf(0f, rArr[i] - bR5[i], gArr[i] - bG5[i], bArr[i] - bB5[i])
                        }
                    }
                }
                val compassDx = intArrayOf(-4, 0, 4, -4, 4, -4, 0, 4)
                val compassDy = intArrayOf(-4, -4, -4, 0, 0, 4, 4, 4)
                var isolatedDotPeaks = 0
                for (y in 26 until (VP - 26)) {
                    val ro = y * VP
                    for (x in 26 until (VP - 26)) {
                        val i = ro + x
                        val v = dDot[i]
                        if (v < 15f) continue
                        var isLocalMax = true
                        for (dy in -1..1) {
                            for (dx in -1..1) {
                                if (dx == 0 && dy == 0) continue
                                val nv = dDot[(y + dy) * VP + (x + dx)]
                                if (nv > v || (nv == v && (dy < 0 || (dy == 0 && dx < 0)))) {
                                    isLocalMax = false
                                    break
                                }
                            }
                            if (!isLocalMax) break
                        }
                        if (!isLocalMax) continue
                        var lowDropDirs = 0
                        for (k in 0 until 8) {
                            if (dDot[(y + compassDy[k]) * VP + (x + compassDx[k])] <= v * 0.38f) lowDropDirs++
                        }
                        if (lowDropDirs >= 7) isolatedDotPeaks++
                    }
                }
                if (isolatedDotPeaks >= 32) {
                    val tmpMaxH = FloatArray(VP_N)
                    val envDot = FloatArray(VP_N)
                    val envR = 6
                    for (y in 0 until VP) {
                        val ro = y * VP
                        for (x in 0 until VP) {
                            var mv = 0f
                            val x0m = max(0, x - envR); val x1m = min(VP - 1, x + envR)
                            for (xx in x0m..x1m) if (dDot[ro + xx] > mv) mv = dDot[ro + xx]
                            tmpMaxH[ro + x] = mv
                        }
                    }
                    for (y in 0 until VP) {
                        val y0m = max(0, y - envR); val y1m = min(VP - 1, y + envR)
                        for (x in 0 until VP) {
                            var mv = 0f
                            for (yy in y0m..y1m) if (tmpMaxH[yy * VP + x] > mv) mv = tmpMaxH[yy * VP + x]
                            envDot[y * VP + x] = mv
                        }
                    }

                    val outConstRgba = IntArray(VP_N)
                    val outConstMono = FloatArray(VP_N)
                    for (i in 0 until VP_N) {
                        val wa = wAlpha[i]
                        val da = if (envDot[i] >= 13.5f) ((dDot[i] - 2.2f) / max(12.5f, envDot[i] * 0.78f)).coerceIn(0f, 1f) else 0f
                        val totA = max(wa, da * 0.95f)
                        if (totA <= 0.01f) continue
                        val wWeight = (wa / max(1e-4f, wa + da)).coerceIn(0f, 1f)
                        val estCov = maxOf(aRArr[i], aGArr[i], aBArr[i]).coerceIn(0.28f, 1f)
                        val dr = ((rArr[i] - harm.r[i] * (1f - estCov)) / estCov).coerceIn(18f, 255f)
                        val dg = ((gArr[i] - harm.g[i] * (1f - estCov)) / estCov).coerceIn(175f, 255f)
                        val db = ((bArr[i] - harm.b[i] * (1f - estCov)) / estCov).coerceIn(195f, 255f)
                        val fr = (255f * wWeight + dr * (1f - wWeight)).roundToInt().coerceIn(0, 255)
                        val fg = (255f * wWeight + dg * (1f - wWeight)).roundToInt().coerceIn(0, 255)
                        val fb = (255f * wWeight + db * (1f - wWeight)).roundToInt().coerceIn(0, 255)
                        outConstRgba[i] = Color.argb((totA * 255f).roundToInt().coerceIn(1, 255), fr, fg, fb)
                        outConstMono[i] = max(wa * 255f, da * 165f).coerceIn(0f, 255f)
                    }
                    val fgConstBmp = Bitmap.createBitmap(outConstRgba, VP, VP, Bitmap.Config.ARGB_8888)
                    return AiAnalysis(
                        fgRgba342 = fgConstBmp,
                        monoAlpha432 = embed342Into432(outConstMono),
                        plateTopColor = harm.topColor,
                        plateBotColor = harm.botColor,
                        brandColorOrNull = harm.botColor,
                        bottomBleed = false,
                        isFullBleedIllustration = false,
                        glyphScale = 1.0f,
                        strategy = "constellation_dot_emblem",
                        detectedClutterTags = emptyList(),
                        darkOverrideFg342 = fgConstBmp.copy(Bitmap.Config.ARGB_8888, false),
                        preserveNativeScaleCap = true,
                    )
                }
            }
        }

        // 2d-lineart. Closed Dark-Ink Line-Art Mascot with Pastel Shaded Fur & Sparkles on Pastel Glow Card (#37 NekokoLPA):
        // Prevents exteriorBg/dist2 from gouging a fake mouth hole through pastel-shaded lower fur or leaking radial white glow blobs!
        if (!isWhiteCard && rawBoundaryStd < 42f && bgMedLum in 148f..232f && bgChroma in 18f..95f) {
            val darkInk = BooleanArray(VP_N) { i ->
                innerV[i] && lum[i] < 118f && (chroma[i] < 78f || lum[i] < 68f)
            }
            val darkInkCnt = darkInk.count { it }
            if (darkInkCnt in 1200..16000) {
                val dkClosed = dilate(darkInk, VP, VP, 1)
                val extFlood = floodFromSeeds(
                    BooleanArray(VP_N) { !dkClosed[it] },
                    BooleanArray(VP_N) { !innerV[it] },
                    VP, VP,
                )
                val enclosedMascot = BooleanArray(VP_N) { innerV[it] && !extFlood[it] }
                var bodyCnt = 0; var bx0 = VP; var bx1 = -1; var by0 = VP; var by1 = -1
                var brightFurCnt = 0; var pastelShadeCnt = 0
                for (i in 0 until VP_N) if (enclosedMascot[i]) {
                    bodyCnt++
                    val x = i % VP; val y = i / VP
                    if (x < bx0) bx0 = x; if (x > bx1) bx1 = x
                    if (y < by0) by0 = y; if (y > by1) by1 = y
                    if (lum[i] > 215f) brightFurCnt++
                    if (!darkInk[i] && dist2[i] < 34f) pastelShadeCnt++
                }
                if (bodyCnt in 9000..(innerCount * 72 / 100) &&
                    bx0 >= minX + 10 && bx1 <= maxX - 10 && by0 >= minY + 10 && by1 <= maxY - 10 &&
                    brightFurCnt >= (bodyCnt * 0.42f).toInt() && pastelShadeCnt >= 220
                ) {
                    val bodyCore = erode(enclosedMascot, VP, VP, 1)
                    val bodyPhi = gaussianBlurFloat(FloatArray(VP_N) { if (bodyCore[it]) 1f else 0f }, VP, VP, r = 1, passes = 1)
                    val bodySil = levelSetSmoothAlpha(bodyPhi, VP, VP, thresh = 0.36f, aaHalfWidth = 0.52f)
                    val bodyNearWhisker = dilate(enclosedMascot, VP, VP, 36)
                    val bodyExclSparkle = dilate(enclosedMascot, VP, VP, 4)
                    val bLum7 = boxBlurFloat(lum, VP, VP, 7)

                    val outArtRgba = IntArray(VP_N)
                    val outDkRgba = IntArray(VP_N)
                    val outLineMono = FloatArray(VP_N)
                    val erodedCatIn = erode(enclosedMascot, VP, VP, 2)

                    for (i in 0 until VP_N) {
                        if (!innerV[i]) continue
                        val c = px[i]
                        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                        val hLum = 0.299f * harm.r[i] + 0.587f * harm.g[i] + 0.114f * harm.b[i]
                        val bs = bodySil[i]
                        val whiskerA = if (!enclosedMascot[i] && bodyNearWhisker[i] && lum[i] < hLum - 18f) {
                            ((hLum - lum[i] - 12f) / max(32f, hLum - 24f)).coerceIn(0f, 1f)
                        } else 0f
                        val sparkleA = if (!bodyExclSparkle[i] && lum[i] > 238f && chroma[i] < 28f) {
                            ((lum[i] - bLum7[i] - 6f) / 22f).coerceIn(0f, 1f)
                        } else 0f

                        val totA = maxOf(bs, whiskerA, sparkleA)
                        if (totA <= 0.01f) continue
                        val aInt = (totA * 255f).roundToInt().coerceIn(1, 255)
                        if (bs >= whiskerA && bs >= sparkleA) {
                            outArtRgba[i] = Color.argb(aInt, r, g, b)
                            outDkRgba[i] = Color.argb(aInt, r, g, b)
                        } else if (sparkleA >= whiskerA) {
                            outArtRgba[i] = Color.argb(aInt, 255, 255, 255)
                            outDkRgba[i] = Color.argb(aInt, 255, 255, 255)
                        } else {
                            outArtRgba[i] = Color.argb(aInt, 24, 34, 68)
                            outDkRgba[i] = Color.argb(aInt, 206, 224, 248)
                        }

                        val isYellowEye = enclosedMascot[i] && r > 220 && g > 205 && chroma[i] > 62f
                        val dkSoft = ((132f - lum[i]) / 74f).coerceIn(0f, 1f)
                        val furTier = (if (isYellowEye) 162f else 255f) * (1f - (if (erodedCatIn[i]) dkSoft else dkSoft * 0.35f))
                        outLineMono[i] = maxOf(furTier * bs, whiskerA * 165f, sparkleA * 204f).coerceIn(0f, 255f)
                    }
                    val artMascotBmp = Bitmap.createBitmap(outArtRgba, VP, VP, Bitmap.Config.ARGB_8888)
                    val dkMascotBmp = Bitmap.createBitmap(outDkRgba, VP, VP, Bitmap.Config.ARGB_8888)
                    return AiAnalysis(
                        fgRgba342 = artMascotBmp,
                        monoAlpha432 = embed342Into432(outLineMono),
                        plateTopColor = harm.topColor,
                        plateBotColor = harm.botColor,
                        brandColorOrNull = harm.topColor,
                        bottomBleed = false,
                        isFullBleedIllustration = false,
                        glyphScale = 1.0f,
                        strategy = "closed_lineart_mascot",
                        detectedClutterTags = emptyList(),
                        darkOverrideFg342 = dkMascotBmp,
                        preserveNativeScaleCap = true,
                    )
                }
            }
        }

        var minDToBorder: FloatArray? = null
        if (!isBotPortrait && !hasContrastingBottomBanner && !hasUniformChromaticTop && boundaryStd > 22f && nSamples >= 4) {
            val md = FloatArray(VP_N) { Float.MAX_VALUE }
            for (i in 0 until VP_N) {
                if (!validPlate[i]) continue
                val c = px[i]
                val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                var best = Float.MAX_VALUE
                for (k in 0 until nSamples) {
                    val d = pdist(r, g, b, harm.sampR[k], harm.sampG[k], harm.sampB[k])
                    if (d < best) best = d
                }
                md[i] = best
            }
            minDToBorder = md
            if (boundaryStd > 26f && innerCount > 100) {
                val minChromaSal = if (bgMedLum < 125f) 56f else 110f
                val minMdSal = if (bgMedLum < 125f) 38f else 52f
                val salBinRaw = BooleanArray(VP_N) { innerV[it] && md[it] > minMdSal && chroma[it] > minChromaSal }
                // Close narrow 2px 3D ribbon fold creases (#19 Monzo Bank center 'M' fold seam!) so no black gash appears!
                val salBin = if (bgMedLum < 125f) erode(dilate(salBinRaw, VP, VP, 3), VP, VP, 3) else salBinRaw
                val salCnt = salBin.count { it }
                if (salCnt >= innerCount * 0.07f && salCnt <= innerCount * 0.42f) {
                    val (cleanEmb, tags) = pruneClutterComponents(salBin, VP, VP)
                    var sumX = 0.0; var sumY = 0.0; var eCnt = 0
                    for (i in 0 until VP_N) if (cleanEmb[i]) { eCnt++; sumX += (i % VP) - hx0; sumY += (i / VP) - hy0 }
                    if (eCnt > 0) {
                        val cxN = (sumX / eCnt).toFloat() / max(1f, hpw.toFloat())
                        val cyN = (sumY / eCnt).toFloat() / max(1f, hph.toFloat())
                        if (cxN in 0.34f..0.66f && cyN in 0.34f..0.66f) {
                            val softEmb = blurMask(cleanEmb, VP, VP, 1)
                            val (tonalE, _) = computeSegmentedPlateTonalAlpha(
                                px, lum, chroma, cleanEmb, softEmb, harm.r, harm.g, harm.b,
                                isWhitePlate = false, isBottomBleed = false,
                            )
                            val fgEmb = buildDehaloedRgba(px, cleanEmb, cleanEmb, softEmb, harm.r, harm.g, harm.b)

                            // Check if background is a multi-quadrant pastel road map (e.g. 高德地图: pastel green park + sky-blue river + white road grid):
                            // Preserve clean map grid in ART+ AND render Night-Navigation dark map + glowing nav arrow in Dark mode!
                            var greenQuadCnt = 0; var waterQuadCnt = 0; var roadWhiteCnt = 0; var mapBgCnt = 0
                            val embDil5 = dilate(cleanEmb, VP, VP, 5)
                            for (i in 0 until VP_N) {
                                if (!innerV[i] || embDil5[i]) continue
                                mapBgCnt++
                                val cc = px[i]
                                val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                                if (gg > rr + 22 && gg > bb + 22 && lum[i] > 175f) greenQuadCnt++
                                else if (bb > rr + 26 && gg > rr + 14 && lum[i] > 175f) waterQuadCnt++
                                else if (lum[i] > 246f && chroma[i] < 12f) roadWhiteCnt++
                            }
                            if (bgMedLum >= 175f && mapBgCnt >= 8000 && greenQuadCnt >= mapBgCnt * 0.08f &&
                                waterQuadCnt >= mapBgCnt * 0.06f && roadWhiteCnt >= mapBgCnt * 0.08f
                            ) {
                                val (dayMap342, nightMapOnly342, mapMono342) = buildDayAndNightRoadMapBundle(px, cleanEmb, tonalE)
                                return AiAnalysis(
                                    fgRgba342 = fgEmb,
                                    monoAlpha432 = embed342Into432(mapMono342),
                                    plateTopColor = Color.rgb(240, 244, 248),
                                    plateBotColor = Color.rgb(232, 238, 245),
                                    brandColorOrNull = extractVibrantFromPixels(px, cleanEmb),
                                    bottomBleed = false,
                                    isFullBleedIllustration = false,
                                    glyphScale = 1.0f,
                                    strategy = "full_bleed_map_nav",
                                    detectedClutterTags = tags,
                                    recBgOverride342 = dayMap342,
                                    darkBgOverride342 = nightMapOnly342,
                                )
                            }

                            return AiAnalysis(
                                fgRgba342 = fgEmb,
                                monoAlpha432 = embed342Into432(tonalE),
                                plateTopColor = if (bgMedLum < 125f) harm.topColor else Color.rgb(245, 248, 252),
                                plateBotColor = if (bgMedLum < 125f) harm.botColor else Color.rgb(236, 242, 250),
                                brandColorOrNull = extractVibrantFromPixels(px, cleanEmb),
                                bottomBleed = false,
                                isFullBleedIllustration = false,
                                glyphScale = 1.0f,
                                strategy = "salient_central_emblem",
                                detectedClutterTags = tags,
                            )
                        }
                    }
                }
            }
            if (boundaryStd > 32f && sortedDv.size >= 400 && sortedDv[(sortedDv.size * 0.35f).toInt()] > 23f &&
                isFullBleedMultiEdgeIllustration(px, validPlate, minX, minY, maxX, maxY)
            ) {
                val softSil = FloatArray(VP_N) { i -> if (validPlate[i]) (aiProb?.get(i)?.let { max(0.72f, it) } ?: 1f) else 0f }
                val (tonalIll, _) = computeSegmentedPlateTonalAlpha(
                    px, lum, chroma, validPlate, softSil, harm.r, harm.g, harm.b,
                    isWhitePlate = false, isBottomBleed = true,
                )
                return AiAnalysis(
                    fgRgba342 = bmp342.copy(Bitmap.Config.ARGB_8888, false),
                    monoAlpha432 = embed342Into432(tonalIll),
                    plateTopColor = harm.topColor,
                    plateBotColor = harm.botColor,
                    brandColorOrNull = extractVibrantFromPixels(px),
                    bottomBleed = true,
                    isFullBleedIllustration = true,
                    glyphScale = 1.0f,
                    strategy = "full_bleed_illustration",
                    detectedClutterTags = emptyList(),
                )
            }
        }

        // 3. Primary U²-Netp ONNX AI + v3.0 White-Plate/Colored-Plate Border-Flood Segmentation
        val isWhitePlate = bgMedLum > 228f && bgChroma < 18f
        val domC = if (bgMedR >= bgMedG && bgMedR >= bgMedB) 0 else if (bgMedG >= bgMedB) 1 else 2
        val oppC = if (bgMedR <= bgMedG && bgMedR <= bgMedB) 0 else if (bgMedG <= bgMedB) 1 else 2
        val p95 = if (sortedDv.isNotEmpty()) sortedDv[(sortedDv.size * 0.95f).toInt().coerceAtMost(sortedDv.size - 1)] else 30f
        val neutralThresh = (p95 * 0.20f).coerceIn(16f, 34f)

        var hasVividFgOnWhite = false
        if (isWhitePlate) {
            val vividChrs = ArrayList<Float>()
            for (i in 0 until VP_N) if (innerV[i] && dist2[i] > 35f) vividChrs.add(chroma[i])
            if (vividChrs.size > 30) {
                vividChrs.sort()
                hasVividFgOnWhite = vividChrs[(vividChrs.size * 0.75f).toInt()] > 85f
            }
        }

        var vividHighCnt = 0; var crispLightNeutralCnt = 0
        val innerSafe18 = erode(validPlate, VP, VP, 18)
        if (bgMedLum < 105f) {
            for (i in 0 until VP_N) {
                if (!innerSafe18[i]) continue
                val x = i % VP; val y = i / VP
                val inRightOrCornerPromo = x >= (VP * 0.75f).toInt() && y >= (VP * 0.15f).toInt()
                if (chroma[i] > 95f && lum[i] > 80f) vividHighCnt++
                else if (!inRightOrCornerPromo && lum[i] > 205f && chroma[i] < 28f) crispLightNeutralCnt++
            }
        }
        val isPureVividOnDarkPlate = vividHighCnt >= 3200 && crispLightNeutralCnt < vividHighCnt * 0.12f

        val isBgLike = BooleanArray(VP_N)
        val isDarkPlateShadow = BooleanArray(VP_N)
        for (i in 0 until VP_N) {
            if (!validPlate[i]) {
                isBgLike[i] = true
                continue
            }
            val c = px[i]
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            val localBgLum = 0.299f * harm.r[i] + 0.587f * harm.g[i] + 0.114f * harm.b[i]
            val inOuterSquircleRim = (i % VP) !in 18..(VP - 19) || (i / VP) !in 18..(VP - 19)
            if (isPureVividOnDarkPlate && ((chroma[i] < 58f && lum[i] < 165f) || (inOuterSquircleRim && chroma[i] < 78f))) {
                isDarkPlateShadow[i] = true
                isBgLike[i] = true
                continue
            }
            if (!isBotPortrait && bgMedLum < 75f && p95 > 65f && lum[i] < localBgLum + 7f && chroma[i] < 40f) {
                // Strip dark 45-degree cast drop-shadows & glossy slate bevels on dark plates (#19 Monzo Bank!)
                isDarkPlateShadow[i] = true
                isBgLike[i] = true
                continue
            }
            if (bgChroma > 35f) {
                val rgb = floatArrayOf(r, g, b)
                val bgr = floatArrayOf(harm.r[i], harm.g[i], harm.b[i])
                val vw0 = 255f - bgr[0]; val vw1 = 255f - bgr[1]; val vw2 = 255f - bgr[2]
                val normSq = vw0 * vw0 + vw1 * vw1 + vw2 * vw2 + 1e-6f
                // Protect translucent-white / warm-cream mascot heads, peach portrait skin on gold/orange (#23 欢乐斗地主), & coins (#04 京东金融)!
                val isWarmTanPlate = localBgLum in 145f..205f && bgChroma in 52f..128f
                val isWarmPortraitPlate = isBotPortrait && localBgLum in 135f..215f && bgChroma >= 80f && bgr[0] > bgr[2] + 65f
                val brightHeadLift = if (isWarmTanPlate || isWarmPortraitPlate) 12f else min(40f, max(20f, (255f - localBgLum) * 0.34f))
                val isUltraFlatSolidPlate = !isBotPortrait && rawBoundaryStd < 8.5f
                val isPortraitSameHueSkyGlow = isBotPortrait && chroma[i] >= 46f && rgb[domC] >= maxOf(r, g, b) - 1f
                val maxTProj = if (isUltraFlatSolidPlate && innerV[i] && dist2[i] > 30f) 0.08f
                else if ((isWarmTanPlate || isWarmPortraitPlate) && lum[i] > localBgLum + brightHeadLift) 0.06f
                else if (!isPortraitSameHueSkyGlow && (innerV[i] || (lum[i] > 205f && chroma[i] < 36f)) && lum[i] > localBgLum + brightHeadLift && lum[i] > 178f) 0.22f
                else if (isBotPortrait) 0.88f else 0.82f
                val tProj = (((r - bgr[0]) * vw0 + (g - bgr[1]) * vw1 + (b - bgr[2]) * vw2) / normSq).coerceIn(0f, maxTProj)
                val gr0 = bgr[0] + tProj * vw0; val gr1 = bgr[1] + tProj * vw1; val gr2 = bgr[2] + tProj * vw2
                val dg = pdist(r, g, b, gr0, gr1, gr2)
                val hueOpp = (rgb[oppC] - rgb[domC]) - (bgr[oppC] - bgr[domC]) * (1f - tProj)
                val crispWhiteFg = lum[i] > 244f && chroma[i] < 12f
                var bgMatch = ((dist2[i] < 24f) || (dg < (if (isBotPortrait) 24f else 22f) && hueOpp < 28f)) && !crispWhiteFg
                if (minDToBorder != null && minDToBorder[i] < 36f && !crispWhiteFg) bgMatch = true
                isBgLike[i] = bgMatch
            } else if (isWhitePlate) {
                val minRgb = minOf(r, g, b)
                val yPx = i / VP; val xPx = i % VP
                val inLowerSloganBand = yPx > (VP * 0.66f).toInt()
                // Protect anti-aliased fine typography & seal gridlines (#02 网上国网 circular text!) from diffuse pastel shadow stripping!
                var nearCrispStroke = false
                if (xPx in 2 until (VP - 2) && yPx in 2 until (VP - 2)) {
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (lum[(yPx + dy) * VP + (xPx + dx)] < 164f) { nearCrispStroke = true; break }
                        }
                        if (nearCrispStroke) break
                    }
                    if (!nearCrispStroke) {
                        val hValley = 0.5f * (lum[i - 2] + lum[i + 2]) - lum[i] > 7.5f
                        val vValley = 0.5f * (lum[i - 2 * VP] + lum[i + 2 * VP]) - lum[i] > 7.5f
                        if (hValley || vValley) nearCrispStroke = true
                    }
                }
                val pastelShadow = !nearCrispStroke && hasVividFgOnWhite && (
                    (lum[i] > 184f && minRgb > 114f && chroma[i] >= 15f && (aiProb == null || aiProb[i] < 0.36f)) ||
                        (inLowerSloganBand && lum[i] > 194f && minRgb > 136f && chroma[i] >= 12f && (aiProb == null || aiProb[i] < 0.52f))
                    )
                isBgLike[i] = (dist2[i] < 12.0f) || (lum[i] > 242f && chroma[i] < 14f) || pastelShadow
            } else {
                isBgLike[i] = dist2[i] < neutralThresh
            }
        }

        val isLegacySquircle = minX > 8 || maxX < VP - 9 || minY > 8 || maxY < VP - 9
        val rimErodePx = if (isLegacySquircle) 10 else if (isWhitePlate) 6 else 3
        val erodedRim = erode(validPlate, VP, VP, rimErodePx)
        // On a bottom-bleed portrait (#50 小豆) or edge-bleeding contrast logo (#04 京东金融, #08 语雀, #27 七猫小说),
        // NEVER seed exteriorBg on rim pixels that strongly contrast with the fitted plate background!
        val seeds = BooleanArray(VP_N) { i ->
            val y = i / VP; val x = i % VP
            if (isBotPortrait && y > minY + 1 && x in (hx0 + (hpw * 0.08f).toInt())..(hx0 + (hpw * 0.92f).toInt())) {
                false
            } else if (validPlate[i] && bgChroma > 35f && dist2[i] > 30f) {
                false
            } else {
                !validPlate[i] || (validPlate[i] && !erodedRim[i])
            }
        }
        val exteriorBg = floodFromSeeds(isBgLike, seeds, VP, VP)
        // Punch interior negative-space cutouts whose color matches the vivid plate inside a closed pure-white emblem (#48 TIM "大" inside white speech bubble!)
        // so U²-Netp saliency never fills half of the cutout back in while leaving the other half transparent!
        val interiorPlateCutout = if (!isWhitePlate && bgChroma > 55f) {
            var pureWIn = 0; var contrastIn = 0
            val wEmb = BooleanArray(VP_N)
            for (i in 0 until VP_N) {
                if (validPlate[i] && !exteriorBg[i] && dist2[i] > 34f) {
                    contrastIn++
                    if (lum[i] > 235f && chroma[i] < 22f) {
                        pureWIn++
                        wEmb[i] = true
                    }
                }
            }
            if (pureWIn >= 3800 && pureWIn >= (contrastIn * 0.68f).toInt()) {
                val wEmbFilled = fillHoles(dilate(wEmb, VP, VP, 1), VP, VP)
                BooleanArray(VP_N) { i -> wEmbFilled[i] && !wEmb[i] && isBgLike[i] && dist2[i] < 22f }
            } else null
        } else null

        var subjectRaw = BooleanArray(VP_N) { i ->
            validPlate[i] && !exteriorBg[i] && !isDarkPlateShadow[i] && (interiorPlateCutout == null || !interiorPlateCutout[i])
        }

        var usedAi = false
        if (aiProb != null) {
            var aiArea = 0; var floodArea = 0
            for (i in 0 until VP_N) {
                if (aiProb[i] > 0.42f && validPlate[i]) aiArea++
                if (subjectRaw[i]) floodArea++
            }
            if (aiArea in 200..(pCnt * 88 / 100)) {
                usedAi = true
                val fused = BooleanArray(VP_N)
                for (i in 0 until VP_N) {
                    if (interiorPlateCutout != null && interiorPlateCutout[i]) {
                        fused[i] = false
                        continue
                    }
                    val isCrispTextOrAccent = subjectRaw[i] && innerV[i] &&
                        ((lum[i] > 224f && chroma[i] < 40f && dist2[i] > 34f) ||
                            (lum[i] < 45f && chroma[i] < 22f && bgMedLum > 180f) ||
                            (isWhitePlate && lum[i] < 128f))
                    fused[i] = if (floodArea < (pCnt * 0.05f).toInt() || floodArea > (pCnt * 0.88f).toInt()) {
                        (aiProb[i] > 0.42f && validPlate[i] && !(exteriorBg[i] && (isWhitePlate || dist2[i] < 28f))) || isCrispTextOrAccent
                    } else {
                        // Never let blurry U²-Netp saliency pull exterior sky/plate rim-glow (#50 小豆 blue sky halo!) back into subjectRaw,
                        // AND never let low saliency chop off a bottom-bleed portrait's chin/cheeks where dist2 > 24f!
                        val notExteriorPocket = !exteriorBg[i] && !isDarkPlateShadow[i]
                        val minContrastKeep = if (isBotPortrait || (bgMedLum in 145f..205f && bgChroma in 52f..128f)) 24f else 32f
                        !isDarkPlateShadow[i] && ((subjectRaw[i] && (aiProb[i] > 0.16f || dist2[i] > minContrastKeep)) ||
                            (aiProb[i] > 0.55f && validPlate[i] && notExteriorPocket) ||
                            isCrispTextOrAccent)
                    }
                }
                subjectRaw = fused
            }
        }
        if (isUpperSkyHorizon) {
            // Preserve 100% of contrasting horizon/mountain facets below the upper sky (#14 同花顺期货通 blue+slate mountain!),
            // while stripping leaked sky/quadrant tints above a full-width white trend ridge line (keeping crisp neon-mint crosshair!)
            val whiteRidgeTopY = IntArray(VP) { -1 }
            var ridgeCols = 0
            for (x in 0 until VP) {
                for (y in (VP * 0.16f).toInt() until (VP * 0.82f).toInt()) {
                    val idx = y * VP + x
                    if (validPlate[idx] && lum[idx] > 232f && chroma[idx] < 26f) {
                        whiteRidgeTopY[x] = y
                        ridgeCols++
                        break
                    }
                }
            }
            if (ridgeCols >= (VP * 0.80f).toInt()) {
                var lastRy = (VP * 0.55f).toInt()
                for (x in 0 until VP) {
                    if (whiteRidgeTopY[x] != -1) lastRy = whiteRidgeTopY[x] else whiteRidgeTopY[x] = lastRy
                }
                for (y in 0 until VP) {
                    val ro = y * VP
                    for (x in 0 until VP) {
                        val idx = ro + x
                        if (!validPlate[idx]) {
                            subjectRaw[idx] = false
                            continue
                        }
                        val cc = px[idx]
                        val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                        val isMintCrosshair = gg >= 195 && (gg - rr) >= 115 && chroma[idx] >= 115f
                        subjectRaw[idx] = (y >= whiteRidgeTopY[x]) || isMintCrosshair
                    }
                }
            } else {
                for (i in 0 until VP_N) {
                    if (validPlate[i] && (i / VP) >= (VP * 0.28f).toInt() && dist2[i] > 38f) {
                        subjectRaw[i] = true
                    }
                }
            }
        }

        // On white plates, pure-white interior bowls inside vivid outline/ring emblems WITHOUT dark cartoon borders (#01 滴滴 hollow orange 'D'!)
        // are always white background negative space, never solid white milk fills!
        if (isWhitePlate) {
            var vivSubCnt = 0; var dkSubCnt = 0
            for (i in 0 until VP_N) {
                if (!subjectRaw[i]) continue
                if (chroma[i] > 85f) vivSubCnt++
                else if (lum[i] < 85f && chroma[i] < 40f) dkSubCnt++
            }
            if (vivSubCnt >= 800 && dkSubCnt < vivSubCnt * 0.06f) {
                // If the icon has a genuine large white negative-space bowl (#01 滴滴 hollow 'D', #54 元宝 white face >= 8% of vivid area),
                // punch ALL pure-white background pixels cleanly (zero leftover white crumbs around #54's eyes!);
                // otherwise (#50 山姆会员商店 where max white letter 'S' is < 3%!), keep all fine white brand lettering intact!
                val candW = BooleanArray(VP_N) { subjectRaw[it] && lum[it] > 236f && chroma[it] < 20f }
                val (_, wNum, wCnt) = labelComponents(candW, VP, VP)
                var maxWComp = 0
                for (cid in 1..wNum) if (wCnt[cid] > maxWComp) maxWComp = wCnt[cid]
                val isMultiLetterWhiteWordmark = wNum >= 5 && maxWComp < (vivSubCnt * 0.09f).toInt()
                if (!isMultiLetterWhiteWordmark && maxWComp >= max(240, (vivSubCnt * 0.060f).toInt())) {
                    for (i in 0 until VP_N) {
                        if (candW[i]) subjectRaw[i] = false
                    }
                }
            } else if (dkSubCnt >= 350 && vivSubCnt < dkSubCnt * 0.25f) {
                val dkMask = BooleanArray(VP_N) { subjectRaw[it] && lum[it] < 105f && chroma[it] < 45f }
                if (erode(dkMask, VP, VP, 6).count { it } < dkSubCnt * 0.24f) {
                    for (i in 0 until VP_N) {
                        if (subjectRaw[i] && lum[i] > 210f && chroma[i] < 38f) subjectRaw[i] = false
                    }
                }
            }
        }

        // Same-hue bottom mascot fill (#10 闲鱼 cute yellow spiky fish with black eyes/mouth on yellow plate — NEVER #24 美柚 white "MeetYou" text or #16 爱回收 white bottom band!)
        var botDarkMascotPx = 0
        var botWhiteBandPx = 0
        var botBandCheckTot = 0
        var botWhiteLeftRim = 0; var botLeftRimTot = 0
        var botWhiteRightRim = 0; var botRightRimTot = 0
        for (y in (VP * 0.68f).toInt() until (VP * 0.94f).toInt()) {
            val ro = y * VP
            for (x in (VP * 0.12f).toInt() until (VP * 0.88f).toInt()) {
                val idx = ro + x
                if (validPlate[idx]) {
                    botBandCheckTot++
                    if (lum[idx] > 235f && chroma[idx] < 28f) botWhiteBandPx++
                }
            }
            for (x in (minX + 6).coerceIn(0, VP - 1)..(minX + 30).coerceIn(0, VP - 1)) {
                val idx = ro + x
                if (validPlate[idx]) {
                    botLeftRimTot++
                    if (lum[idx] > 232f && chroma[idx] < 28f) botWhiteLeftRim++
                }
            }
            for (x in (maxX - 30).coerceIn(0, VP - 1)..(maxX - 6).coerceIn(0, VP - 1)) {
                val idx = ro + x
                if (validPlate[idx]) {
                    botRightRimTot++
                    if (lum[idx] > 232f && chroma[idx] < 28f) botWhiteRightRim++
                }
            }
        }
        // Require BOTH left & right outer rims to be white so corner/bottom 3D white mascot faces (#04 米游社!) are NEVER mistaken for #16 爱回收's full-width white text band!
        val hasBottomWhiteTextBand = botBandCheckTot > 100 && botWhiteBandPx >= botBandCheckTot * 0.36f &&
            botLeftRimTot >= 20 && botWhiteLeftRim >= botLeftRimTot * 0.42f &&
            botRightRimTot >= 20 && botWhiteRightRim >= botRightRimTot * 0.42f
        if (hasBottomWhiteTextBand) {
            // Strip pure-white background counter-holes ("回" in #16 爱回收) & yellow-to-white seam AA crumbs in the white bottom band!
            for (y in (VP * 0.63f).toInt() until VP) {
                val ro = y * VP
                for (x in 0 until VP) {
                    val idx = ro + x
                    if (!subjectRaw[idx]) continue
                    val isWhiteBgHole = y >= (VP * 0.68f).toInt() && lum[idx] > 224f && chroma[idx] < 28f
                    val isSeamYellowCrumb = lum[idx] > 208f && chroma[idx] > 32f && (aiProb == null || aiProb[idx] < 0.52f)
                    if (isWhiteBgHole || isSeamYellowCrumb) subjectRaw[idx] = false
                }
            }
        }
        if (!hasBottomWhiteTextBand && bgChroma > 140f && bgMedR > 225f && bgMedG > 180f) {
            for (y in (VP * 0.42f).toInt() until (VP * 0.94f).toInt()) {
                val ro = y * VP
                for (x in (VP * 0.12f).toInt() until (VP * 0.88f).toInt()) {
                    if (validPlate[ro + x] && lum[ro + x] < 85f && chroma[ro + x] < 48f) botDarkMascotPx++
                }
            }
        }
        if (!hasBottomWhiteTextBand && bgChroma > 140f && bgMedR > 225f && bgMedG > 180f && botDarkMascotPx >= 25 && aiProb != null) {
            var botMascot = BooleanArray(VP_N)
            var lastRowMinX = -1; var lastRowMaxX = -1
            for (y in (VP * 0.54f).toInt() until VP) {
                var rMinX = VP; var rMaxX = -1
                for (x in (VP * 0.08f).toInt() until (VP * 0.92f).toInt()) {
                    val i = y * VP + x
                    val isCreamCheek = lum[i] > 240f && chroma[i] < 65f && validPlate[i]
                    if (subjectRaw[i] || isCreamCheek || (aiProb[i] > 0.32f && validPlate[i])) {
                        botMascot[i] = true
                        if (x < rMinX) rMinX = x
                        if (x > rMaxX) rMaxX = x
                    }
                }
                if (rMaxX - rMinX in 18..(VP * 0.70f).toInt()) {
                    for (x in rMinX..rMaxX) if (validPlate[y * VP + x]) botMascot[y * VP + x] = true
                    lastRowMinX = rMinX; lastRowMaxX = rMaxX
                } else if (lastRowMaxX > lastRowMinX && y >= (VP * 0.76f).toInt()) {
                    for (x in lastRowMinX..lastRowMaxX) if (validPlate[y * VP + x]) botMascot[y * VP + x] = true
                }
            }
            botMascot = erode(fillHoles(dilate(botMascot, VP, VP, 6), VP, VP), VP, VP, 5)
            if (lastRowMaxX > lastRowMinX) {
                for (y in (VP * 0.54f).toInt() until VP) {
                    for (x in (VP * 0.08f).toInt() until (VP * 0.92f).toInt()) {
                        val i = y * VP + x
                        if (botMascot[i] && validPlate[i]) subjectRaw[i] = true
                    }
                }
                isBotPortrait = true
            }
        }

        // Sever full-width vivid colored bottom promo ribbons (flat OR horizontal gradient like #08 交易猫 "AI估值"!) touching upper subjects on white plates (#08 i呷哺, #10 凯叔讲故事!)
        var severedWhitePlateBanner = false
        if (isWhitePlate && stripPromoClutter) {
            val scanY0 = (VP * 0.66f).toInt()
            val xProbeL = (minX + 20).coerceIn(0, VP - 1)
            val xProbeR = (maxX - 20).coerceIn(0, VP - 1)
            val lRibR = ArrayList<Float>(); val rRibR = ArrayList<Float>()
            var firstRibY = -1
            var vertConstRows = 0
            for (y in scanY0..maxY.coerceAtMost(VP - 1)) {
                val cL = px[y * VP + xProbeL]
                val cR = px[y * VP + xProbeR]
                val chL = maxOf(Color.red(cL), Color.green(cL), Color.blue(cL)) - minOf(Color.red(cL), Color.green(cL), Color.blue(cL))
                val chR = maxOf(Color.red(cR), Color.green(cR), Color.blue(cR)) - minOf(Color.red(cR), Color.green(cR), Color.blue(cR))
                val lumL = 0.299f * Color.red(cL) + 0.587f * Color.green(cL) + 0.114f * Color.blue(cL)
                val lumR = 0.299f * Color.red(cR) + 0.587f * Color.green(cR) + 0.114f * Color.blue(cR)
                val dLR = pdist(Color.red(cL).toFloat(), Color.green(cL).toFloat(), Color.blue(cL).toFloat(), Color.red(cR).toFloat(), Color.green(cR).toFloat(), Color.blue(cR).toFloat())
                val isVertConstGrad = if (y >= scanY0 + 4) {
                    val pL = px[(y - 4) * VP + xProbeL]; val pR = px[(y - 4) * VP + xProbeR]
                    pdist(Color.red(cL).toFloat(), Color.green(cL).toFloat(), Color.blue(cL).toFloat(), Color.red(pL).toFloat(), Color.green(pL).toFloat(), Color.blue(pL).toFloat()) < 14f &&
                        pdist(Color.red(cR).toFloat(), Color.green(cR).toFloat(), Color.blue(cR).toFloat(), Color.red(pR).toFloat(), Color.green(pR).toFloat(), Color.blue(pR).toFloat()) < 14f
                } else false
                val minChRib = if (y >= (VP * 0.72f).toInt()) 34 else 46
                if (chL >= minChRib && chR >= minChRib && lumL < 235f && lumR < 235f && (dLR <= 52f || isVertConstGrad)) {
                    if (firstRibY == -1) firstRibY = y
                    lRibR.add(Color.red(cL).toFloat()); rRibR.add(Color.red(cR).toFloat())
                    if (isVertConstGrad) vertConstRows++
                }
            }
            // Verify that the bottom-center band is ALSO colored ribbon (rejects #26 美团众包 left yellow hip + right brown corner sash with pure-white center!)
            var centerBotTot = 0; var centerBotPureW = 0
            for (y in max(scanY0, maxY - 22)..(maxY - 4).coerceAtLeast(scanY0)) {
                for (x in (VP * 0.36f).toInt()..(VP * 0.64f).toInt() step 2) {
                    if (!validPlate[y * VP + x]) continue
                    centerBotTot++
                    val cc = px[y * VP + x]
                    val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                    if (minOf(rr, gg, bb) > 236 && maxOf(rr, gg, bb) - minOf(rr, gg, bb) < 18) centerBotPureW++
                }
            }
            val centerIsColoredRibbon = centerBotTot >= 20 && centerBotPureW < centerBotTot * 0.38f
            if (firstRibY != -1 && centerIsColoredRibbon && (lRibR.size >= 14 || vertConstRows >= 16)) {
                var textEdges = 0
                for (y in (firstRibY + 2)..(maxY - 4).coerceAtLeast(firstRibY + 2)) {
                    for (x in 24 until (VP - 24)) {
                        val c0 = px[y * VP + x]; val c1 = px[y * VP + x - 2]
                        if (pdist(Color.red(c0).toFloat(), Color.green(c0).toFloat(), Color.blue(c0).toFloat(), Color.red(c1).toFloat(), Color.green(c1).toFloat(), Color.blue(c1).toFloat()) > 36f) {
                            textEdges++
                        }
                    }
                }
                if (textEdges >= 120) {
                    // Build column-local ribbon RGB reference from bottom rows (handles both flat & horizontal-gradient ribbons!)
                    val refColR = FloatArray(VP); val refColG = FloatArray(VP); val refColB = FloatArray(VP)
                    val sampY0 = max(firstRibY + 6, maxY - 26).coerceIn(0, VP - 1)
                    val sampY1 = (maxY - 4).coerceAtLeast(sampY0).coerceIn(0, VP - 1)
                    for (x in 0 until VP) {
                        val rs = ArrayList<Float>(); val gs = ArrayList<Float>(); val bs = ArrayList<Float>()
                        val xc = x.coerceIn(xProbeL, xProbeR)
                        for (dx in -6..6 step 2) {
                            val xx = (xc + dx).coerceIn(xProbeL, xProbeR)
                            for (yy in sampY0..sampY1 step 2) {
                                val cc = px[yy * VP + xx]
                                val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                                val ll = 0.299f * rr + 0.587f * gg + 0.114f * bb
                                val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                                if (ll < 232f || ch >= 32f) { rs.add(rr); gs.add(gg); bs.add(bb) }
                            }
                        }
                        refColR[x] = if (rs.isNotEmpty()) medianFloat(rs) else 200f
                        refColG[x] = if (gs.isNotEmpty()) medianFloat(gs) else 140f
                        refColB[x] = if (bs.isNotEmpty()) medianFloat(bs) else 180f
                    }
                    // Check for a genuine FULL-ROW pure-white plate gap (>= 66% across width) separating an upper same-color ring (#04 闪送!)
                    // from a concave bottom wave banner — NEVER match white promo letters inside the banner!
                    val globalScan0 = (firstRibY - 18).coerceAtLeast((VP * 0.60f).toInt())
                    var fullRowWhiteGapY = -1
                    for (y in globalScan0..(firstRibY + 18).coerceAtMost(maxY - 26).coerceAtLeast(globalScan0)) {
                        var rTot = 0; var rPureW = 0
                        for (xx in (xProbeL + 12)..(xProbeR - 12) step 2) {
                            rTot++
                            val cc = px[y * VP + xx]
                            val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                            if (minOf(rr, gg, bb) > 236 && (maxOf(rr, gg, bb) - minOf(rr, gg, bb)) < 20) rPureW++
                        }
                        if (rTot >= 20 && rPureW >= rTot * 0.66f) fullRowWhiteGapY = y
                    }
                    val colRibTop = IntArray(VP) { firstRibY }
                    for (x in 0 until VP) {
                        val scanStart = if (fullRowWhiteGapY != -1 && x in (minX + 52)..(maxX - 52)) {
                            fullRowWhiteGapY + 1
                        } else globalScan0
                        for (y in scanStart..maxY.coerceAtMost(VP - 1)) {
                            val cc = px[y * VP + x]
                            if (pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), refColR[x], refColG[x], refColB[x]) < 54f) {
                                colRibTop[x] = y
                                break
                            }
                        }
                    }
                    for (x in 0 until VP) {
                        val winVals = ArrayList<Float>(15)
                        for (dx in -7..7) winVals.add(colRibTop[(x + dx).coerceIn(0, VP - 1)].toFloat())
                        val cutY = (medianFloat(winVals).toInt() - 2).coerceAtLeast((VP * 0.60f).toInt())
                        for (y in cutY until VP) subjectRaw[y * VP + x] = false
                    }
                    // Shave asymmetric festive banner streamers sticking out horizontally right above cutY (#10 凯叔讲故事 right purple streamer!)
                    var upBodyMinX = VP; var upBodyMaxX = -1
                    val upScanEnd = (firstRibY - 22).coerceAtLeast((VP * 0.38f).toInt())
                    for (y in (VP * 0.16f).toInt()..upScanEnd) {
                        for (x in 0 until VP) if (subjectRaw[y * VP + x]) {
                            if (x < upBodyMinX) upBodyMinX = x
                            if (x > upBodyMaxX) upBodyMaxX = x
                        }
                    }
                    if (upBodyMaxX > upBodyMinX && (upBodyMaxX - upBodyMinX) in 60..(VP * 0.72f).toInt()) {
                        for (y in (upScanEnd + 1) until VP) {
                            for (x in 0 until VP) {
                                if (x < upBodyMinX - 10 || x > upBodyMaxX + 10) subjectRaw[y * VP + x] = false
                            }
                        }
                    }
                    severedWhitePlateBanner = true
                }
            }
        }

        // Strip 45-degree vivid diagonal corner promo sashes via parallel outer/inner sash-rim detection (#05 旅行青蛙·中国之旅 top-left red "中国之旅" sash!)
        var strippedDiagSash = false
        if (stripPromoClutter) {
            for (isTopLeft in booleanArrayOf(true, false)) {
                var outerS = -1; var innerS = -1
                var rimR = 0f; var rimG = 0f; var rimB = 0f
                for (s in 58..154 step 4) {
                    var totD = 0; var vivD = 0
                    val dRs = ArrayList<Float>(); val dGs = ArrayList<Float>(); val dBs = ArrayList<Float>()
                    for (y in 8..(s - 8)) {
                        val x = if (isTopLeft) (s - y) else (VP - 1 - (s - y))
                        if (x !in 8 until (VP - 8) || !validPlate[y * VP + x]) continue
                        totD++
                        val cc = px[y * VP + x]
                        val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                        val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                        if (ch >= 68f && pdist(rr, gg, bb, bgMedR, bgMedG, bgMedB) >= 58f) {
                            vivD++
                            dRs.add(rr); dGs.add(gg); dBs.add(bb)
                        }
                    }
                    if (totD >= 14 && vivD >= totD * 0.72f) {
                        val mr = medianFloat(dRs); val mg = medianFloat(dGs); val mb = medianFloat(dBs)
                        if (outerS == -1) {
                            outerS = s; innerS = s; rimR = mr; rimG = mg; rimB = mb
                        } else if (pdist(mr, mg, mb, rimR, rimG, rimB) <= 36f && s - outerS <= 78) {
                            innerS = s
                        }
                    }
                }
                if (outerS != -1 && innerS - outerS >= 32 && innerS <= 156) {
                    var outCheck = 0; var outDiff = 0
                    val sOut = innerS + 16
                    for (y in 8..(sOut - 8) step 2) {
                        val x = if (isTopLeft) (sOut - y) else (VP - 1 - (sOut - y))
                        if (x !in 8 until (VP - 8)) continue
                        outCheck++
                        val cc = px[y * VP + x]
                        if (pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), rimR, rimG, rimB) > 55f) outDiff++
                    }
                    if (outCheck >= 10 && outDiff >= outCheck * 0.72f) {
                        val rimDom = if (rimR >= rimG && rimR >= rimB) 0 else if (rimG >= rimB) 1 else 2
                        val cutS = innerS + 9
                        val extS = innerS + 22
                        for (y in 0..extS.coerceAtMost(VP - 1)) {
                            for (dx in 0..(extS - y).coerceAtMost(VP - 1)) {
                                val x = if (isTopLeft) dx else (VP - 1 - dx)
                                val idx = y * VP + x
                                val sHere = dx + y
                                val erase = if (sHere <= cutS) true else {
                                    val cc = px[idx]
                                    val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                                    val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                                    val pxDom = if (rr >= gg && rr >= bb) 0 else if (gg >= bb) 1 else 2
                                    ch >= 42 && pxDom == rimDom
                                }
                                if (erase) {
                                    subjectRaw[idx] = false
                                    px[idx] = Color.rgb(bgMedR.roundToInt().coerceIn(0, 255), bgMedG.roundToInt().coerceIn(0, 255), bgMedB.roundToInt().coerceIn(0, 255))
                                }
                            }
                        }
                        strippedDiagSash = true
                    }
                }
            }
            // Also strip bottom-right corner promo badges/triangles (#19 好省 gold lightning badge, #07 天天象棋 fiery corner badge!)
            val tlPatch = samplePatch(hy0 + 6, hy0 + 28, hx0 + 6, hx0 + 28, 8)
            val trPatch = samplePatch(hy0 + 6, hy0 + 28, max(hx0, hx1 - 28), max(hx0, hx1 - 6), 8)
            val blPatch = samplePatch(max(hy0, hy1 - 28), max(hy0, hy1 - 6), hx0 + 6, hx0 + 28, 8)
            val brPatch = samplePatch(max(hy0, hy1 - 28), max(hy0, hy1 - 6), max(hx0, hx1 - 28), max(hx0, hx1 - 6), 8)
            val brCornerOccupied = brPatch == null || (tlPatch != null && trPatch != null && minOf(
                pdist(brPatch[0], brPatch[1], brPatch[2], tlPatch[0], tlPatch[1], tlPatch[2]),
                pdist(brPatch[0], brPatch[1], brPatch[2], trPatch[0], trPatch[1], trPatch[2]),
            ) >= 48f)
            if (tlPatch != null && trPatch != null && blPatch != null && brCornerOccupied) {
                var brOuterS = -1; var brInnerS = -1
                var brR = 0f; var brG = 0f; var brB = 0f
                for (s in 44..136 step 6) {
                    var totC = 0; var actC = 0
                    val cRs = ArrayList<Float>(); val cGs = ArrayList<Float>(); val cBs = ArrayList<Float>()
                    for (dy in 10..(s - 10)) {
                        val dx = s - dy
                        val x = VP - 1 - dx; val y = VP - 1 - dy
                        if (x !in 8 until (VP - 8) || y !in 8 until (VP - 8) || !validPlate[y * VP + x]) continue
                        totC++
                        val cc = px[y * VP + x]
                        val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                        val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                        val ll = 0.299f * rr + 0.587f * gg + 0.114f * bb
                        if (ch >= 72f || ll >= 215f || (isWhitePlate && ll <= 112f)) {
                            actC++
                            cRs.add(rr); cGs.add(gg); cBs.add(bb)
                        }
                    }
                    if (totC >= 12 && actC >= totC * 0.68f) {
                        val mr = medianFloat(cRs); val mg = medianFloat(cGs); val mb = medianFloat(cBs)
                        val minCornerDist = minOf(
                            pdist(mr, mg, mb, tlPatch[0], tlPatch[1], tlPatch[2]),
                            pdist(mr, mg, mb, trPatch[0], trPatch[1], trPatch[2]),
                            pdist(mr, mg, mb, blPatch[0], blPatch[1], blPatch[2]),
                        )
                        if (minCornerDist >= 72f) {
                            if (brOuterS == -1) {
                                brOuterS = s; brInnerS = s; brR = mr; brG = mg; brB = mb
                            } else if (s - brInnerS <= 24) {
                                brInnerS = s
                            }
                        }
                    }
                }
                if (brOuterS in 44..62 && brInnerS in 68..148) {
                    var outChk = 0; var outBack = 0
                    val sOut = brInnerS + 22
                    for (dy in 12..(sOut - 12) step 2) {
                        val x = VP - 1 - (sOut - dy); val y = VP - 1 - dy
                        if (x !in 8 until (VP - 8) || y !in 8 until (VP - 8) || !validPlate[y * VP + x]) continue
                        outChk++
                        val cc = px[y * VP + x]
                        val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                        val dToBadge = pdist(rr, gg, bb, brR, brG, brB)
                        val dToOther = minOf(
                            pdist(rr, gg, bb, tlPatch[0], tlPatch[1], tlPatch[2]),
                            pdist(rr, gg, bb, trPatch[0], trPatch[1], trPatch[2]),
                            pdist(rr, gg, bb, blPatch[0], blPatch[1], blPatch[2]),
                        )
                        val isPureWOut = isWhitePlate && minOf(rr, gg, bb) > 236f
                        if (isPureWOut || (dToBadge > 48f && dToOther < dToBadge)) outBack++
                    }
                    if (outChk >= 10 && outBack >= outChk * 0.65f) {
                        val brLum = 0.299f * brR + 0.587f * brG + 0.114f * brB
                        val cutS = brInnerS + 18
                        val extS = brInnerS + 38
                        for (dy in 0..extS.coerceAtMost(VP - 1)) {
                            for (dx in 0..(extS - dy).coerceAtMost(VP - 1)) {
                                val x = VP - 1 - dx; val y = VP - 1 - dy
                                val idx = y * VP + x
                                val sHere = dx + dy
                                val cc = px[idx]
                                val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                                val ll = 0.299f * rr + 0.587f * gg + 0.114f * bb
                                val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                                val isStarRayTip = !isWhitePlate && sHere <= brInnerS + 38 && (ll >= 208f || (rr > bb + 72f && ch >= 68f))
                                val isDarkSashEdge = isWhitePlate && brLum < 115f && sHere <= brInnerS + 26 && ll < 165f
                                val erase = sHere <= cutS || pdist(rr, gg, bb, brR, brG, brB) < 44f || isStarRayTip || isDarkSashEdge
                                if (erase) {
                                    subjectRaw[idx] = false
                                    px[idx] = if (isWhitePlate) Color.rgb(255, 255, 255) else Color.rgb(
                                        harm.r[idx].roundToInt().coerceIn(0, 255),
                                        harm.g[idx].roundToInt().coerceIn(0, 255),
                                        harm.b[idx].roundToInt().coerceIn(0, 255),
                                    )
                                    lum[idx] = if (isWhitePlate) 255f else 0.299f * harm.r[idx] + 0.587f * harm.g[idx] + 0.114f * harm.b[idx]
                                    chroma[idx] = if (isWhitePlate) 0f else maxOf(harm.r[idx], harm.g[idx], harm.b[idx]) - minOf(harm.r[idx], harm.g[idx], harm.b[idx])
                                    dist2[idx] = 0f
                                }
                            }
                        }
                        strippedDiagSash = true
                    }
                }
            }
        }

        // Strip bottom 3D pyramid / corner vignette shading below strictly-interior pure-white typography (#13 成本管家, #22 奢侈品旗舰店!)
        if (!isWhitePlate && bgChroma >= 28f) {
            val pwCore = BooleanArray(VP_N) { innerV[it] && lum[it] > 240f && chroma[it] < 16f }
            var pwCnt = 0; var pwMinX = VP; var pwMaxX = -1; var pwMinY = VP; var pwMaxY = -1
            var dkEyeCnt = 0; var oppVivCnt = 0; var botShadeCnt = 0
            for (i in 0 until VP_N) {
                if (pwCore[i]) {
                    pwCnt++
                    val x = i % VP; val y = i / VP
                    if (x < pwMinX) pwMinX = x; if (x > pwMaxX) pwMaxX = x
                    if (y < pwMinY) pwMinY = y; if (y > pwMaxY) pwMaxY = y
                }
                if (subjectRaw[i] && innerV[i]) {
                    if (lum[i] < 65f && chroma[i] < 38f) dkEyeCnt++
                    val cc = px[i]
                    val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                    val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                    if (pxDom != domC && chroma[i] > 85f) oppVivCnt++
                    if ((i / VP) >= maxY - 8 && lum[i] < 238f && chroma[i] >= 18f) botShadeCnt++
                }
            }
            if (pwCnt >= 5500 && dkEyeCnt < 25 && oppVivCnt < 120 && botShadeCnt >= 30 &&
                pwMinX >= minX + 16 && pwMaxX <= maxX - 16 && pwMinY >= minY + 16 && pwMaxY <= maxY - 18
            ) {
                val pwDil = dilate(pwCore, VP, VP, 2)
                for (i in 0 until VP_N) {
                    subjectRaw[i] = pwDil[i] && innerV[i] && lum[i] > 205f && chroma[i] < 42f
                }
                isBotPortrait = false
            }
        }

        var botHits = 0; var botCheck = 0; var botRowMaxRun = 0
        for (y in max(0, maxY - 5)..maxY) {
            var curRun = 0
            for (x in (hx0 + (hpw * 0.14f).toInt())..(hx0 + (hpw * 0.86f).toInt())) {
                botCheck++
                if (subjectRaw[y * VP + x]) {
                    botHits++
                    curRun++
                    if (curRun > botRowMaxRun) botRowMaxRun = curRun
                } else {
                    curRun = 0
                }
            }
        }
        // Check raw open-bottom arch presence so guardRim doesn't shave 6px off #05 易车's bottom shark fins before pruneClutterComponents,
        // while FINAL openBottomArchCid verification runs AFTER pruneClutterComponents so #21 太平洋汽车 ("广州车展" banner stripped!) stays centered!
        var rawOpenArch = false
        if (isWhitePlate) {
            val (oaLbl0, oaNum0, oaCnt0) = labelComponents(subjectRaw, VP, VP)
            for (cid in 1..oaNum0) {
                if (oaCnt0[cid] < 1800) continue
                var cTop = VP; var bMinX = VP; var bMaxX = -1; var bCnt = 0
                for (i in 0 until VP_N) if (oaLbl0[i] == cid) {
                    val y = i / VP; val x = i % VP
                    if (y < cTop) cTop = y
                    if (y >= maxY - 3) { bCnt++; if (x < bMinX) bMinX = x; if (x > bMaxX) bMaxX = x }
                }
                if (bCnt >= 20 && bMinX <= hx0 + (hpw * 0.35f).toInt() && bMaxX >= hx0 + (hpw * 0.65f).toInt() &&
                    (bMaxX - bMinX) >= (hpw * 0.44f).toInt() && cTop <= hy0 + (hph * 0.62f).toInt()
                ) {
                    rawOpenArch = true; break
                }
            }
        }

        var rawLeftWallHits = 0; var rawRightWallHits = 0
        for (y in (hy0 + (hph * 0.14f).toInt())..(hy0 + (hph * 0.86f).toInt())) {
            if ((0..4).any { dx -> subjectRaw[y * VP + (minX + dx).coerceAtMost(VP - 1)] }) rawLeftWallHits++
            if ((0..4).any { dx -> subjectRaw[y * VP + (maxX - dx).coerceAtLeast(0)] }) rawRightWallHits++
        }
        val hasRawLeftBleed = rawLeftWallHits >= (hph * 0.22f).toInt() && rawRightWallHits < (hph * 0.08f).toInt()
        val hasRawRightBleed = rawRightWallHits >= (hph * 0.09f).toInt() && rawLeftWallHits == 0

        val hasBottomBleed = isBotPortrait || rawOpenArch || (botCheck > 0 && botHits.toFloat() / botCheck.toFloat() > 0.26f && botRowMaxRun >= (hpw * 0.28f).toInt())
        if (!hasBottomBleed) {
            val guardRim = erode(validPlate, VP, VP, rimErodePx)
            for (i in 0 until VP_N) {
                val preserveLeftWall = hasRawLeftBleed && (i % VP) <= minX + rimErodePx + 2 && validPlate[i]
                val preserveRightWall = hasRawRightBleed && (i % VP) >= maxX - rimErodePx - 2 && validPlate[i]
                subjectRaw[i] = subjectRaw[i] && (guardRim[i] || preserveLeftWall || preserveRightWall)
            }
        }

        // Trapped colored background pocket cleanup on white-body mascots (#05 京东 red pocket under right ear)
        if (bgChroma > 85f) {
            val subLums = ArrayList<Float>(); val subChrs = ArrayList<Float>()
            for (i in 0 until VP_N step 2) if (subjectRaw[i]) { subLums.add(lum[i]); subChrs.add(chroma[i]) }
            if (subLums.size > 80 && medianFloat(subLums) > 210f && medianFloat(subChrs) < 24f) {
                for (i in 0 until VP_N) {
                    if (subjectRaw[i] && dist2[i] < 32f && chroma[i] > 70f) subjectRaw[i] = false
                }
            }
        }

        val filledAll = fillHoles(subjectRaw, VP, VP)
        val monoFilled = if (isWhitePlate) {
            val er6 = erode(subjectRaw, VP, VP, 6)
            var subRawCnt = 0; var er6Cnt = 0
            val pLums = ArrayList<Float>(); val pChrs = ArrayList<Float>()
            for (i in 0 until VP_N) if (subjectRaw[i]) {
                subRawCnt++
                if (er6[i]) er6Cnt++ else { pLums.add(lum[i]); pChrs.add(chroma[i]) }
            }
            // Also detect closed vivid outer emblem rings enclosing a pastel interior canvas disc (#11 Komikku magenta ring + pale-pink disc!)
            // so U²-Netp interior saliency dropouts never create broken helmet holes before tryQuantizeDiscreteGraphicTiers punches the disc cleanly!
            val filledEr3 = erode(filledAll, VP, VP, 3)
            var ringPerimTot = 0; var ringPerimInSubj = 0
            val ringPerimChrs = ArrayList<Float>()
            for (i in 0 until VP_N) if (filledAll[i] && !filledEr3[i]) {
                ringPerimTot++
                if (subjectRaw[i]) {
                    ringPerimInSubj++
                    ringPerimChrs.add(chroma[i])
                }
            }
            val isClosedVividEmblemRing = ringPerimTot >= 160 && ringPerimInSubj >= ringPerimTot * 0.85f &&
                ringPerimChrs.size >= 80 && medianFloat(ringPerimChrs) > 75f
            if (isClosedVividEmblemRing) {
                for (i in 0 until VP_N) if (filledAll[i]) subjectRaw[i] = true
            }
            // Only fill enclosed white eyes inside thick cartoon silhouettes (#24 多抓鱼 cat, #30 墨墨背单词 owl where er6Cnt >= 22%!)
            // or closed vivid emblem rings (#11 Komikku), NEVER dark Chinese calligraphy counter-holes (#16 爱回收 "回", #43 虎嗅 "嗅")!
            if (isClosedVividEmblemRing || (er6Cnt >= subRawCnt * 0.22f && pLums.size > 40 && medianFloat(pLums) < 85f && medianFloat(pChrs) < 95f)) filledAll else subjectRaw.copyOf()
        } else {
            if (bgChroma > 35f) {
                val srEr3 = erode(subjectRaw, VP, VP, 3)
                var srPerimTot = 0; var srPerimPureW = 0
                for (i in 0 until VP_N) if (subjectRaw[i] && !srEr3[i]) {
                    srPerimTot++
                    if (lum[i] > 228f && chroma[i] < 32f) srPerimPureW++
                }
                val isPureWhiteRingOnGrad = srPerimTot >= 120 && srPerimPureW >= srPerimTot * 0.56f
                val holeDistThresh = if (isPureWhiteRingOnGrad) 58f else 19f
                // Punch out enclosed plate-colored holes across the whole icon (keeping #04 米游社 3D white face solid & punching #33 甜盐相机 / #48 TIM Speech Bubble cutout across 100% height!)
                BooleanArray(VP_N) { i ->
                    if (interiorPlateCutout != null && interiorPlateCutout[i]) {
                        false
                    } else {
                        val allowPunch = isPureWhiteRingOnGrad || !hasBottomBleed || (i / VP) < (VP * 0.52f).toInt()
                        val isWhiteBandHole = hasBottomWhiteTextBand && (i / VP) >= (VP * 0.68f).toInt() && lum[i] > 224f && chroma[i] < 28f
                        val isEnclosedGradHole = dist2[i] < holeDistThresh && !(lum[i] > 226f && chroma[i] < 30f) &&
                            (isPureWhiteRingOnGrad || aiProb == null || aiProb[i] < 0.48f)
                        filledAll[i] && !(allowPunch && (isEnclosedGradHole || isWhiteBandHole))
                    }
                }
            } else filledAll
        }

        var preSeveredRightVertCol = false
        if (stripPromoClutter && !isWhitePlate && bgMedLum < 65f) {
            // Sever right-margin vertical promotional text/badge columns BEFORE pruneClutterComponents (#04 三国杀 "福利季 16" at x=275..330, preserving "殺"'s fiery "戈" hook!)
            var bestValX = -1; var bestValCnt = VP * 10
            for (xs in (hx0 + (hpw * 0.76f).toInt())..(hx0 + (hpw * 0.82f).toInt())) {
                var cAct = 0
                for (yy in hy0..(hy0 + (hph * 0.68f).toInt())) {
                    val idx = yy * VP + xs
                    if (monoFilled[idx] && (lum[idx] > 95f || chroma[idx] > 62f)) cAct++
                }
                if (cAct <= bestValCnt) { bestValCnt = cAct; bestValX = xs }
            }
            if (bestValX > 0 && bestValCnt <= (hph * 0.24f).toInt()) {
                var leftSal = 0; var leftVivid = 0; var rightSal = 0; var peakRightCol = 0; var rMinY = VP; var rMaxY = -1; var rMaxX = -1
                for (xx in (bestValX + 3)..hx1) {
                    var rc = 0
                    for (yy in hy0..hy1) {
                        val idx = yy * VP + xx
                        if (monoFilled[idx] && (lum[idx] > 95f || chroma[idx] > 62f)) {
                            rc++; rightSal++
                            if (yy < rMinY) rMinY = yy; if (yy > rMaxY) rMaxY = yy; if (xx > rMaxX) rMaxX = xx
                        }
                    }
                    if (rc > peakRightCol) peakRightCol = rc
                }
                for (xx in hx0 until bestValX) {
                    for (yy in hy0..hy1) {
                        val idx = yy * VP + xx
                        if (monoFilled[idx] && (lum[idx] > 95f || chroma[idx] > 62f)) {
                            leftSal++
                            if (chroma[idx] > 75f) leftVivid++
                        }
                    }
                }
                var sharedHorizTextRows = 0
                for (yy in hy0..hy1) {
                    var hasL = false; var hasR = false
                    for (xx in max(hx0, bestValX - 48)..max(hx0, bestValX - 2)) {
                        val idx = yy * VP + xx
                        if (monoFilled[idx] && lum[idx] > 195f && chroma[idx] < 38f) { hasL = true; break }
                    }
                    if (hasL) {
                        for (xx in min(hx1, bestValX + 2)..min(hx1, bestValX + 48)) {
                            val idx = yy * VP + xx
                            if (monoFilled[idx] && lum[idx] > 195f && chroma[idx] < 38f) { hasR = true; break }
                        }
                    }
                    if (hasL && hasR) sharedHorizTextRows++
                }
                if (sharedHorizTextRows < 6 && leftSal >= 6500 && leftVivid >= 3500 && rightSal in 1200..(leftSal * 62 / 100) && peakRightCol >= max(18, (bestValCnt * 2.2f).toInt()) &&
                    (rMaxY - rMinY) >= (hph * 0.55f).toInt() && (rMaxX - bestValX) <= (hpw * 0.25f).toInt()
                ) {
                    val hookSafeY0 = hy0 + (hph * 0.66f).toInt()
                    for (yy in 0 until VP) {
                        for (xx in bestValX until VP) {
                            val idx = yy * VP + xx
                            val cc = px[idx]
                            val isFieryHookTip = yy in hookSafeY0..(hy0 + (hph * 0.80f).toInt()) && xx <= bestValX + 8 &&
                                Color.red(cc) > Color.blue(cc) + 85 && chroma[idx] > 95f && (xx + yy) < 516
                            if (!isFieryHookTip) monoFilled[idx] = false
                        }
                    }
                    for (yy in (hy0 + (hph * 0.70f).toInt()) until VP) {
                        for (xx in (hx0 + (hpw * 0.70f).toInt()) until VP) {
                            if (xx + yy >= 516) monoFilled[yy * VP + xx] = false
                        }
                    }
                    preSeveredRightVertCol = true
                }
            }
        }
        var preSeveredBottomPill = false
        if (stripPromoClutter && isBotPortrait && !isWhitePlate) {
            // Sever narrow vertical touch-point (< 36px wide, e.g. #04 舅舅家 heart tip at y=296..307!) above a wide (>= 150px) extreme-bottom promo pill!
            var neckY = -1; var minNeckW = VP
            for (yy in (hy0 + (hph * 0.82f).toInt())..(hy0 + (hph * 0.91f).toInt())) {
                var rw = 0
                for (xx in hx0..hx1) if (monoFilled[yy * VP + xx]) rw++
                if (rw < minNeckW) { minNeckW = rw; neckY = yy }
            }
            if (neckY > 0 && minNeckW <= 54) {
                var pillMaxW = 0; var pillEdges = 0
                for (yy in (neckY + 2)..hy1) {
                    var rw = 0
                    for (xx in hx0..hx1) {
                        if (monoFilled[yy * VP + xx]) rw++
                        if (xx >= hx0 + 16 && xx <= hx1 - 16) {
                            val c0 = px[yy * VP + xx]; val c1 = px[yy * VP + xx - 2]
                            if (pdist(Color.red(c0).toFloat(), Color.green(c0).toFloat(), Color.blue(c0).toFloat(), Color.red(c1).toFloat(), Color.green(c1).toFloat(), Color.blue(c1).toFloat()) > 32f) pillEdges++
                        }
                    }
                    if (rw > pillMaxW) pillMaxW = rw
                }
                if (pillMaxW >= (hpw * 0.44f).toInt() && pillMaxW >= minNeckW * 4 && pillEdges >= 70) {
                    for (yy in neckY until VP) for (xx in 0 until VP) monoFilled[yy * VP + xx] = false
                    var tipMinX = VP; var tipMaxX = -1
                    val refRow = (neckY - 7).coerceAtLeast(0)
                    for (xx in hx0..hx1) if (monoFilled[refRow * VP + xx]) {
                        if (xx < tipMinX) tipMinX = xx; if (xx > tipMaxX) tipMaxX = xx
                    }
                    if (tipMaxX > tipMinX && (tipMaxX - tipMinX) in 12..56) {
                        val tipCx = 0.5f * (tipMinX + tipMaxX)
                        val refHalf = 0.5f * (tipMaxX - tipMinX)
                        for (yy in (neckY - 7).coerceAtLeast(0) until neckY) {
                            val frac = ((neckY - yy).toFloat() / 8f).coerceIn(0.12f, 1f)
                            val allowHalf = max(2f, refHalf * frac)
                            for (xx in 0 until VP) {
                                val idx = yy * VP + xx
                                if (!monoFilled[idx]) continue
                                val cc = px[idx]
                                val isOrangePillGlow = Color.red(cc) > 210 && Color.green(cc) > 85 && Color.blue(cc) < 60
                                if (abs(xx - tipCx) > allowHalf || isOrangePillGlow) monoFilled[idx] = false
                            }
                        }
                    }
                    isBotPortrait = false
                    preSeveredBottomPill = true
                }
            }
        }
        var (subjectCleanMono, tags) = if (stripPromoClutter) {
            pruneClutterComponents(monoFilled, VP, VP)
        } else {
            monoFilled to emptyList()
        }
        // Strip peripheral comic halftone dot clusters baked onto Legacy/plate icons (#35 红果免费漫剧 yellow corner halftone dots!)
        run {
            val (hdLbl, hdNum, hdCnt) = labelComponents(subjectCleanMono, VP, VP)
            if (hdNum >= 8) {
                var hdMain = 1; var hdTot = 0
                for (c in 1..hdNum) {
                    hdTot += hdCnt[c]
                    if (hdCnt[c] > hdCnt[hdMain]) hdMain = c
                }
                val mainAreaHd = hdCnt[hdMain]
                if (mainAreaHd >= 9000 && mainAreaHd >= hdTot * 0.58f) {
                    var mainVivPx = 0
                    for (i in 0 until VP_N) if (hdLbl[i] == hdMain && chroma[i] > 75f) mainVivPx++
                    if (mainVivPx < mainAreaHd * 0.06f) {
                        val mainNearHd = dilate(BooleanArray(VP_N) { hdLbl[it] == hdMain }, VP, VP, 5)
                        val dotLim = min(420, max(36, mainAreaHd / 95))
                        val killHd = BooleanArray(hdNum + 1)
                        var killedDots = 0
                        for (c in 1..hdNum) {
                            if (c == hdMain || hdCnt[c] > dotLim) continue
                            var touchesM = false
                            for (i in 0 until VP_N) if (hdLbl[i] == c && mainNearHd[i]) { touchesM = true; break }
                            if (!touchesM) { killHd[c] = true; killedDots++ }
                        }
                        if (killedDots >= 6) {
                            for (i in 0 until VP_N) {
                                if (hdLbl[i] == 0 || killHd[hdLbl[i]] || chroma[i] > 68f) {
                                    subjectCleanMono[i] = false
                                }
                            }
                        }
                    }
                }
            }
        }
        if (preSeveredRightVertCol && !tags.contains("右侧竖排促销字")) {
            tags = tags + "右侧竖排促销字"
        }
        if (preSeveredBottomPill && !tags.contains("底部促销横幅")) {
            tags = tags + "底部促销横幅"
        }
        if (severedWhitePlateBanner && !tags.contains("底部促销横幅")) {
            tags = tags + "底部促销横幅"
            // Strip flanking festive confetti/wings left outside the main logo width right above cutY (#03 58同城 left green/blue dot & right pink dot!)
            val (cfLbl, cfNum, cfCnt) = labelComponents(subjectCleanMono, VP, VP)
            if (cfNum >= 2) {
                var cfMain = 1
                for (c in 2..cfNum) if (cfCnt[c] > cfCnt[cfMain]) cfMain = c
                var mMinX = VP; var mMaxX = -1
                for (i in 0 until VP_N) if (cfLbl[i] == cfMain) {
                    val x = i % VP
                    if (x < mMinX) mMinX = x; if (x > mMaxX) mMaxX = x
                }
                for (c in 1..cfNum) {
                    if (c == cfMain || cfCnt[c] >= cfCnt[cfMain] * 0.050f) continue
                    var cx0 = VP; var cx1 = -1; var cy0 = VP; var cy1 = -1
                    for (i in 0 until VP_N) if (cfLbl[i] == c) {
                        val x = i % VP; val y = i / VP
                        if (x < cx0) cx0 = x; if (x > cx1) cx1 = x
                        if (y < cy0) cy0 = y; if (y > cy1) cy1 = y
                    }
                    val isLowFlankConfetti = cfCnt[c] < cfCnt[cfMain] * 0.035f && cy0 >= (VP * 0.44f).toInt() && (cx1 < mMinX - 4 || cx0 > mMaxX + 4)
                    val isTopCornerSubBadge = cx0 >= (VP * 0.72f).toInt() && cy1 <= (VP * 0.24f).toInt() &&
                        abs((cx1 - cx0) - (cy1 - cy0)) <= 10
                    if (isLowFlankConfetti || isTopCornerSubBadge) {
                        for (i in 0 until VP_N) if (cfLbl[i] == c) subjectCleanMono[i] = false
                    }
                }
            }
        }
        if (strippedDiagSash && !tags.contains("边角促销角标")) {
            tags = tags + "边角促销角标"
        }
        if (stripPromoClutter) {
            var leftRimHits = 0
            for (y in minY..maxY) if (subjectCleanMono[y * VP + minX.coerceIn(0, VP - 1)] || subjectCleanMono[y * VP + (minX + 3).coerceIn(0, VP - 1)]) leftRimHits++
            if (leftRimHits < (hph * 0.18f).toInt()) {
                val beforeBadge = subjectCleanMono
                subjectCleanMono = stripProtrudingCircleCornerBadge(subjectCleanMono, px, hasBottomBleed)
                if (!beforeBadge.contentEquals(subjectCleanMono)) {
                    tags = tags + "圆章边角促销角标"
                    // Recompute lum/chroma/dist2 on any symmetrically inpainted ring pixels!
                    for (i in 0 until VP_N) {
                        val c = px[i]
                        val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                        lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
                        chroma[i] = maxOf(r, g, b) - minOf(r, g, b)
                        dist2[i] = pdist(r, g, b, harm.r[i], harm.g[i], harm.b[i])
                    }
                }
            }
        }
        if (stripPromoClutter && !preSeveredRightVertCol && !isWhitePlate && bgMedLum < 65f) {
            // Strip right-margin vertical promotional text/badge columns (#04 三国杀 "福利季 16" at x=272..330!)
            var bestValX = -1; var bestValCnt = VP
            for (xs in (hx0 + (hpw * 0.75f).toInt())..(hx0 + (hpw * 0.82f).toInt())) {
                var cAct = 0
                for (yy in hy0..(hy0 + (hph * 0.68f).toInt())) if (subjectCleanMono[yy * VP + xs]) cAct++
                if (cAct <= bestValCnt) { bestValCnt = cAct; bestValX = xs }
            }
            if (bestValX > 0 && bestValCnt <= (hph * 0.20f).toInt()) {
                var leftArea = 0; var leftVivArea = 0; var rightArea = 0; var rMinY = VP; var rMaxY = -1; var rMaxX = -1
                for (i in 0 until VP_N) if (subjectCleanMono[i]) {
                    val x = i % VP; val y = i / VP
                    if (x < bestValX) {
                        leftArea++
                        if (chroma[i] > 75f) leftVivArea++
                    } else if (x > bestValX + 1) {
                        rightArea++
                        if (y < rMinY) rMinY = y; if (y > rMaxY) rMaxY = y; if (x > rMaxX) rMaxX = x
                    }
                }
                var sharedHorizRows2 = 0
                for (yy in hy0..hy1) {
                    var hasL = false; var hasR = false
                    for (xx in max(hx0, bestValX - 48)..max(hx0, bestValX - 2)) {
                        val idx = yy * VP + xx
                        if (subjectCleanMono[idx] && lum[idx] > 195f && chroma[idx] < 38f) { hasL = true; break }
                    }
                    if (hasL) {
                        for (xx in min(hx1, bestValX + 2)..min(hx1, bestValX + 48)) {
                            val idx = yy * VP + xx
                            if (subjectCleanMono[idx] && lum[idx] > 195f && chroma[idx] < 38f) { hasR = true; break }
                        }
                    }
                    if (hasL && hasR) sharedHorizRows2++
                }
                if (sharedHorizRows2 < 6 && leftArea >= 9500 && leftVivArea >= 3500 && rightArea in 1000..(leftArea * 45 / 100) &&
                    (rMaxY - rMinY) >= (hph * 0.52f).toInt() && (rMaxX - bestValX) <= (hpw * 0.24f).toInt()
                ) {
                    for (yy in 0 until VP) for (xx in bestValX until VP) {
                        val idx = yy * VP + xx
                        val cc = px[idx]
                        val isFieryHookTip = yy in (hy0 + (hph * 0.66f).toInt())..(hy0 + (hph * 0.80f).toInt()) && xx <= bestValX + 8 &&
                            Color.red(cc) > Color.blue(cc) + 85 && chroma[idx] > 95f && (xx + yy) < 516
                        if (!isFieryHookTip) subjectCleanMono[idx] = false
                    }
                    tags = tags + "右侧竖排促销字"
                }
            }
        }

        // Complete smooth 3D extruded wooden/coin puck cylinder when top elliptical face is bright maple/gold with red/dark calligraphy
        // while its shaded 3D barrel wall blended into a warm wooden board (#07 天天象棋 "将" chess piece!)
        if (!isWhitePlate && bgMedLum in 62f..132f && bgChroma in 24f..88f && bgMedR > bgMedB + 28f) {
            val topFace = BooleanArray(VP_N) { i ->
                val y = i / VP; val x = i % VP
                subjectCleanMono[i] && y < (VP * 0.66f).toInt() && x in 14 until (VP - 14) && lum[i] > 158f
            }
            val topFilled = fillHoles(topFace, VP, VP)
            var tfCnt = 0; var tx0 = VP; var tx1 = -1; var ty0 = VP; var ty1 = -1; var redCarvedCnt = 0
            for (i in 0 until VP_N) if (topFilled[i]) {
                tfCnt++
                val x = i % VP; val y = i / VP
                if (x < tx0) tx0 = x; if (x > tx1) tx1 = x
                if (y < ty0) ty0 = y; if (y > ty1) ty1 = y
                val cc = px[i]
                if (Color.red(cc) > Color.green(cc) + 75 && chroma[i] > 85f) redCarvedCnt++
            }
            val tw = tx1 - tx0 + 1; val th = ty1 - ty0 + 1
            if (tfCnt >= 28000 && redCarvedCnt >= 1200 && tw in 240..316 && th in 165..230 && ty0 in 4..42) {
                val cxTop = 0.5f * (tx0 + tx1)
                val cyTop = 0.5f * (ty0 + ty1)
                val rxPuck = 0.5f * tw + 2f
                val ryPuck = 0.5f * th + 2f
                var shadowY = (cyTop + ryPuck + 78f).roundToInt().coerceAtMost(VP - 18)
                val cxi = cxTop.roundToInt().coerceIn(20, VP - 21)
                var bestDrop = 0f
                for (yy in (ty1 + 28).coerceAtMost(VP - 24)..(ty1 + 105).coerceAtMost(VP - 14)) {
                    val drop = lum[(yy - 4) * VP + cxi] - lum[(yy + 6) * VP + cxi]
                    if (drop > bestDrop && lum[(yy + 6) * VP + cxi] < 68f) { bestDrop = drop; shadowY = yy }
                }
                val barrelH = (shadowY - (cyTop + ryPuck)).coerceIn(52f, 92f)
                val cxBot = cxTop - 5f
                val cyBot = cyTop + barrelH
                for (y in 0 until VP) {
                    val ro = y * VP
                    for (x in 0 until VP) {
                        val uTop = (x - cxTop) / rxPuck; val vTop = (y - cyTop) / ryPuck
                        val inTop = uTop * uTop + vTop * vTop <= 1.0f
                        val uBot = (x - cxBot) / (rxPuck + 1f); val vBot = (y - cyBot) / ryPuck
                        val inBot = uBot * uBot + vBot * vBot <= 1.0f
                        val inBarrel = y >= cyTop && y <= cyBot && abs(x - (cxTop + (cxBot - cxTop) * ((y - cyTop) / max(1f, barrelH)))) <= rxPuck + 0.5f
                        val insidePuck = (inTop || inBot || inBarrel) && validPlate[ro + x]
                        subjectCleanMono[ro + x] = insidePuck
                        val isRemainingStarGlow = x > cxTop + 10f && y > cyTop + ryPuck * 0.72f && lum[ro + x] > 156f
                        if (insidePuck && ((x > cxTop + 20f && y > cyTop + ryPuck * 0.65f && dist2[ro + x] < 4f) || isRemainingStarGlow)) {
                            val mx = (2f * cxBot - x).roundToInt().coerceIn(12, VP - 13)
                            px[ro + x] = px[ro + mx]
                            val mc = px[ro + mx]
                            lum[ro + x] = 0.299f * Color.red(mc) + 0.587f * Color.green(mc) + 0.114f * Color.blue(mc)
                            chroma[ro + x] = (maxOf(Color.red(mc), Color.green(mc), Color.blue(mc)) - minOf(Color.red(mc), Color.green(mc), Color.blue(mc))).toFloat()
                            dist2[ro + x] = 48f
                        }
                    }
                }
            }
        }

        if (!subjectCleanMono.any { it }) subjectCleanMono = validPlate.copyOf()

        // Pure-white geometric ring/symbol on pastel sky/lavender gradient plate (#33 甜盐相机!):
        // Strips leaked pastel gradient crescents both outside & inside the ring so 1x1, 2x2, 2x1, & 1x2 get a 100% complete smooth circular ring!
        if (!isWhitePlate && bgMedLum > 162f && bgChroma in 28f..145f) {
            var pwRingCnt = 0; var dkEyeCnt = 0; var ultraVivCnt = 0
            for (i in 0 until VP_N) if (subjectCleanMono[i]) {
                if (lum[i] > 235f && chroma[i] < 24f) pwRingCnt++
                else if (lum[i] < 72f && chroma[i] < 40f) dkEyeCnt++
                else if (chroma[i] > 148f && dist2[i] > 65f) ultraVivCnt++
            }
            if (pwRingCnt >= 5500 && dkEyeCnt < 25 && ultraVivCnt < 80 && pwRingCnt < subjectCleanMono.count { it } * 0.72f) {
                val pureRingRaw = BooleanArray(VP_N) { innerV[it] && lum[it] > 224f && chroma[it] < 30f }
                val (cleanRing, _) = pruneClutterComponents(pureRingRaw, VP, VP)
                if (cleanRing.count { it } >= 4500) {
                    subjectCleanMono = cleanRing
                }
            }
        }
        // around crisp pure-white logos on vivid plates, plus corner aurora glows (#03 领克) on dark plates!
        // Never strip crisp 3D isometric geometric facets on ultra-flat solid plates (#25 SurfingTile lower-left blue diamond face!)
        if (!isUpperSkyHorizon && !isWhitePlate && bgChroma > 70f && rawBoundaryStd >= 8.5f) {
            val cleanLums = ArrayList<Float>(); val cleanChrs = ArrayList<Float>()
            var pureWSub = 0; var crossHueVivSub = 0; var darkFeatSub = 0
            for (i in 0 until VP_N) {
                if (!subjectCleanMono[i]) continue
                if ((i and 1) == 0) { cleanLums.add(lum[i]); cleanChrs.add(chroma[i]) }
                if (lum[i] > 235f && chroma[i] < 22f) pureWSub++
                else if (lum[i] < 55f && chroma[i] < 38f) darkFeatSub++
                val cc = px[i]
                val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                if (pxDom != domC && chroma[i] > 75f) crossHueVivSub++
            }
            if (cleanLums.size > 120 && medianFloat(cleanLums) > 205f && medianFloat(cleanChrs) < 38f) {
                for (i in 0 until VP_N) {
                    if (!subjectCleanMono[i]) continue
                    val cc = px[i]
                    val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                    val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                    if (pxDom == domC && chroma[i] > 82f && dist2[i] < 65f) {
                        subjectCleanMono[i] = false
                    }
                }
            }
            if (bgChroma > 90f && pureWSub >= 1500 && crossHueVivSub < 150 && darkFeatSub < 80) {
                val whiteCore = BooleanArray(VP_N) { subjectCleanMono[it] && lum[it] > 212f && chroma[it] < 44f }
                val whiteProtected = dilate(fillHoles(whiteCore, VP, VP), VP, VP, 2)
                for (i in 0 until VP_N) {
                    if (!subjectCleanMono[i] || whiteProtected[i]) continue
                    val cc = px[i]
                    val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                    val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                    if (pxDom == domC && chroma[i] > 48f && lum[i] < max(175f, bgMedLum + 32f)) {
                        subjectCleanMono[i] = false
                    }
                }
                val (pClean, _) = pruneClutterComponents(subjectCleanMono, VP, VP)
                if (pClean.any { it }) subjectCleanMono = pClean
            } else if (bgChroma > 90f && crossHueVivSub >= 1800 && pureWSub < 120 && darkFeatSub < 80) {
                // Strip border-connected same-hue background wave plates (#11 Tubi purple wave below yellow "tubi"!)
                val oppCore = BooleanArray(VP_N) { i ->
                    if (!subjectCleanMono[i]) false
                    else {
                        val cc = px[i]
                        val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                        val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                        pxDom != domC && chroma[i] > 115f
                    }
                }
                val oppGuard = dilate(oppCore, VP, VP, 2)
                val innerRim8 = erode(validPlate, VP, VP, 8)
                val sameHueCand = BooleanArray(VP_N) { i ->
                    if (!subjectCleanMono[i] || oppGuard[i]) false
                    else {
                        val cc = px[i]
                        val pr = Color.red(cc); val pg = Color.green(cc); val pb = Color.blue(cc)
                        val pxDom = if (pr >= pg && pr >= pb) 0 else if (pg >= pb) 1 else 2
                        pxDom == domC
                    }
                }
                val borderWave = floodFromSeeds(sameHueCand, BooleanArray(VP_N) { sameHueCand[it] && !innerRim8[it] }, VP, VP)
                if (borderWave.count { it } >= 2500) {
                    for (i in 0 until VP_N) if (borderWave[i]) subjectCleanMono[i] = false
                    val (pClean2, _) = pruneClutterComponents(subjectCleanMono, VP, VP, preserveFineDots = true)
                    if (pClean2.any { it }) subjectCleanMono = pClean2
                }
            }
        } else if (!isWhitePlate && bgMedLum < 68f) {
            // Strip border-bleeding corner aurora spotlights (#03 领克) AND punch enclosed dark-plate interiors inside white line-art (#05 Chipotle spiral pepper!)
            val pwInterior = BooleanArray(VP_N) { i ->
                val y = i / VP; val x = i % VP
                subjectCleanMono[i] && lum[i] > 225f && chroma[i] < 28f && x in (minX + 12)..(maxX - 12) && y in (minY + 12)..(maxY - 12)
            }
            val pwIntCnt = pwInterior.count { it }
            var warmCalligraphyCnt = 0
            for (i in 0 until VP_N) if (subjectCleanMono[i]) {
                val cc = px[i]
                if (Color.red(cc) > Color.blue(cc) + 55 && chroma[i] > 75f) warmCalligraphyCnt++
            }
            if (bgMedLum < 38f && pwIntCnt >= 2200 && warmCalligraphyCnt < 600) {
                val auroraRim = erode(validPlate, VP, VP, rimErodePx + 6)
                val auroraCand = BooleanArray(VP_N) {
                    subjectCleanMono[it] && !(lum[it] > 218f && chroma[it] < 32f)
                }
                val auroraSeeds = BooleanArray(VP_N) { i ->
                    auroraCand[i] && !auroraRim[i]
                }
                val borderAurora = floodFromSeeds(auroraCand, auroraSeeds, VP, VP)
                if (borderAurora.count { it } >= 1500) {
                    for (i in 0 until VP_N) if (borderAurora[i]) subjectCleanMono[i] = false
                    val (cleanPostAurora, _) = pruneClutterComponents(subjectCleanMono, VP, VP)
                    if (cleanPostAurora.any { it }) subjectCleanMono = cleanPostAurora
                }
            } else if (pwIntCnt >= 900) {
                var otherVivSub = 0
                for (i in 0 until VP_N) {
                    if (subjectCleanMono[i] && lum[i] > bgMedLum + 42f && chroma[i] > 65f) otherVivSub++
                }
                if (otherVivSub < 120) {
                    val wGuard = dilate(pwInterior, VP, VP, 1)
                    for (i in 0 until VP_N) {
                        if (subjectCleanMono[i] && !wGuard[i] && lum[i] < bgMedLum + 38f && dist2[i] < 48f) {
                            subjectCleanMono[i] = false
                        }
                    }
                }
            }
        }

        // Re-verify open-bottom white-belly mascot arch AFTER pruneClutterComponents (#05 易车 = true; #21 太平洋汽车 after banner stripped = false!)
        var openBottomArchCid = 0; var openArchMinY = VP; var openArchBotMinX = VP; var openArchBotMaxX = -1
        if (isWhitePlate) {
            val (oaLbl, oaNum, oaCnt) = labelComponents(subjectCleanMono, VP, VP)
            for (cid in 1..oaNum) {
                if (oaCnt[cid] < 1800) continue
                var cTop = VP; var bMinX = VP; var bMaxX = -1; var bCnt = 0
                for (i in 0 until VP_N) if (oaLbl[i] == cid) {
                    val y = i / VP; val x = i % VP
                    if (y < cTop) cTop = y
                    if (y >= maxY - 3) { bCnt++; if (x < bMinX) bMinX = x; if (x > bMaxX) bMaxX = x }
                }
                if (bCnt >= 20 && bMinX <= hx0 + (hpw * 0.35f).toInt() && bMaxX >= hx0 + (hpw * 0.65f).toInt() &&
                    (bMaxX - bMinX) >= (hpw * 0.44f).toInt() && cTop <= hy0 + (hph * 0.62f).toInt()
                ) {
                    openBottomArchCid = cid; openArchMinY = cTop; openArchBotMinX = bMinX; openArchBotMaxX = bMaxX
                    break
                }
            }
        }

        // Re-verify bottomBleed AFTER pruneClutterComponents so stripped banners (#21 太平洋汽车!) stay centered,
        // while genuine bottom/corner-bleeding landscapes & scenes (#04 阳光惠生活, #05 旅行青蛙) dock 1:1 flush to edges!
        val verifiedBottomBleed = run {
            var postBotHits = 0; var postBotMaxRun = 0
            for (y in max(0, maxY - 10)..maxY) {
                var rRun = 0
                for (x in (hx0 + (hpw * 0.10f).toInt())..(hx0 + (hpw * 0.90f).toInt())) {
                    if (subjectCleanMono[y * VP + x]) {
                        if (y >= maxY - 6) postBotHits++
                        rRun++
                        if (rRun > postBotMaxRun) postBotMaxRun = rRun
                    } else {
                        rRun = 0
                    }
                }
            }
            val isWideSceneBottomBleed = !severedWhitePlateBanner && tags.none { it.contains("底部") } &&
                postBotMaxRun >= (hpw * 0.45f).toInt() && run {
                    var sMinX = VP; var sMaxX = -1; var sMaxY = -1
                    for (i in 0 until VP_N) if (subjectCleanMono[i]) {
                        val x = i % VP; val y = i / VP
                        if (x < sMinX) sMinX = x; if (x > sMaxX) sMaxX = x; if (y > sMaxY) sMaxY = y
                    }
                    sMaxY >= maxY - 9 && ((!isWhitePlate && (sMaxX >= maxX - 9 || sMinX <= minX + 9)) || (sMaxX >= maxX - 9 && strippedDiagSash))
                }
            val minBotRunReq = if (isBotPortrait) (hpw * 0.14f).toInt() else (hpw * 0.28f).toInt()
            if (hasBottomBleed) {
                openBottomArchCid > 0 || (postBotHits >= 30 && postBotMaxRun >= minBotRunReq) || isWideSceneBottomBleed
            } else {
                isWideSceneBottomBleed
            }
        }
        if (hasBottomBleed && !verifiedBottomBleed) {
            val guardRimPost = erode(validPlate, VP, VP, rimErodePx)
            for (i in 0 until VP_N) subjectCleanMono[i] = subjectCleanMono[i] && guardRimPost[i]
        }

        val verifiedLeftBleed = run {
            var leftHits = 0; var rightHits = 0; var tbHits = 0
            val lReach = rimErodePx + 3
            for (y in (hy0 + (hph * 0.12f).toInt())..(hy0 + (hph * 0.94f).toInt())) {
                var hitL = false
                for (x in minX..(minX + lReach).coerceAtMost(VP - 1)) if (subjectCleanMono[y * VP + x]) { hitL = true; break }
                if (hitL) leftHits++
                for (x in (maxX - 5).coerceAtLeast(0)..maxX) if (subjectCleanMono[y * VP + x]) { rightHits++; break }
            }
            for (x in (hx0 + 18)..(hx1 - 18)) {
                if (subjectCleanMono[minY.coerceIn(0, VP - 1) * VP + x] || subjectCleanMono[maxY.coerceIn(0, VP - 1) * VP + x]) tbHits++
            }
            (leftHits >= (hph * 0.22f).toInt() && rightHits < (hph * 0.08f).toInt()) ||
                (leftHits >= (hph * 0.11f).toInt() && rightHits == 0 && tbHits < 4)
        }
        val verifiedDualCornerBleed = run {
            val (dcLbl, dcNum, dcCnt) = labelComponents(subjectCleanMono, VP, VP)
            if (dcNum >= 2) {
                var hasBL = false; var hasTR = false; var hasTL = false; var hasBR = false
                val minCornerComp = max(1800, (pCnt * 0.025f).toInt())
                for (cid in 1..dcNum) {
                    if (dcCnt[cid] < minCornerComp) continue
                    var cx0 = VP; var cx1 = -1; var cy0 = VP; var cy1 = -1
                    for (i in 0 until VP_N) if (dcLbl[i] == cid) {
                        val y = i / VP; val x = i % VP
                        if (x < cx0) cx0 = x; if (x > cx1) cx1 = x
                        if (y < cy0) cy0 = y; if (y > cy1) cy1 = y
                    }
                    if (cx0 <= minX + 5 && cy1 >= maxY - 5 && cx1 < maxX - 18 && cy0 > minY + 18) hasBL = true
                    if (cx1 >= maxX - 5 && cy0 <= minY + 5 && cx0 > minX + 18 && cy1 < maxY - 18) hasTR = true
                    if (cx0 <= minX + 5 && cy0 <= minY + 5 && cx1 < maxX - 18 && cy1 < maxY - 18) hasTL = true
                    if (cx1 >= maxX - 5 && cy1 >= maxY - 5 && cx0 > minX + 18 && cy0 > minY + 18) hasBR = true
                }
                (hasBL && hasTR) || (hasTL && hasBR)
            } else false
        }
        val effBottomBleed = verifiedBottomBleed && !verifiedDualCornerBleed
        val effLeftBleed = verifiedLeftBleed && !verifiedDualCornerBleed
        val effRightBleed = if (!effBottomBleed && !effLeftBleed && !verifiedDualCornerBleed) {
            var leftHitsR = 0; var rightHitsR = 0; var tbHitsR = 0
            val rReach = rimErodePx + 3
            for (y in (hy0 + (hph * 0.12f).toInt())..(hy0 + (hph * 0.94f).toInt())) {
                for (x in minX..(minX + 5).coerceAtMost(VP - 1)) if (subjectCleanMono[y * VP + x]) { leftHitsR++; break }
                var hitR = false
                for (x in (maxX - rReach).coerceAtLeast(0)..maxX) if (subjectCleanMono[y * VP + x]) { hitR = true; break }
                if (hitR) rightHitsR++
            }
            for (x in (hx0 + 18)..(hx1 - 18)) {
                if (subjectCleanMono[minY.coerceIn(0, VP - 1) * VP + x] || subjectCleanMono[maxY.coerceIn(0, VP - 1) * VP + x]) tbHitsR++
            }
            rightHitsR >= (hph * 0.09f).toInt() && leftHitsR == 0 && tbHitsR < 4
        } else false
        val effTopBleed = if (!effBottomBleed && !effLeftBleed && !effRightBleed && !verifiedDualCornerBleed) {
            var topRimHits = 0; var sideBotHits = 0
            for (t in 0 until VP) {
                if (subjectCleanMono[minY.coerceIn(0, VP - 1) * VP + t] || subjectCleanMono[(minY + 3).coerceIn(0, VP - 1) * VP + t]) topRimHits++
                if (subjectCleanMono[maxY.coerceIn(0, VP - 1) * VP + t]) sideBotHits++
                if (subjectCleanMono[t * VP + minX.coerceIn(0, VP - 1)] || subjectCleanMono[t * VP + maxX.coerceIn(0, VP - 1)]) sideBotHits++
            }
            topRimHits >= 12 && sideBotHits < 6
        } else false

        val anyEdgeBleed = effBottomBleed || effLeftBleed || effRightBleed || effTopBleed || verifiedDualCornerBleed
        if (!anyEdgeBleed) {
            // Strip pre-baked outer squircle bevel/border wires BEFORE building rgbaMask — including 45-degree rounded-square corner arcs (#25 扇贝单词 at 302..333, 307..333!)
            val innerSafe13 = erode(validPlate, VP, VP, 13)
            val squircleSafe = BooleanArray(VP_N) { idx ->
                if (!innerSafe13[idx]) false
                else {
                    val ux = abs((idx % VP) - 170.5f) / 154f
                    val uy = abs((idx / VP) - 170.5f) / 154f
                    val ux2 = ux * ux; val uy2 = uy * uy
                    (ux2 * ux2 + uy2 * uy2) <= 1.0f
                }
            }
            val erCore3 = erode(subjectCleanMono, VP, VP, 3)
            val (rwLbl, rwNum, _) = labelComponents(subjectCleanMono, VP, VP)
            if (rwNum >= 1) {
                val hasThickInterior = BooleanArray(rwNum + 1)
                val allInOuterRim = BooleanArray(rwNum + 1) { true }
                for (i in 0 until VP_N) {
                    val c = rwLbl[i]
                    if (c > 0) {
                        if (erCore3[i] && squircleSafe[i]) hasThickInterior[c] = true
                        if (squircleSafe[i]) allInOuterRim[c] = false
                    }
                }
                for (i in 0 until VP_N) {
                    val c = rwLbl[i]
                    if (c > 0 && (allInOuterRim[c] || (!squircleSafe[i] && !hasThickInterior[c]))) {
                        subjectCleanMono[i] = false
                    }
                }
            }
            val innerSafe8 = erode(validPlate, VP, VP, 8)
            for (i in 0 until VP_N) if (!innerSafe8[i]) subjectCleanMono[i] = false
        } else {
            if (effLeftBleed) {
                // Seal left rimErodePx margin to x=0 (#26 美团众包 & #02 United Airlines bottom-left globe!)
                val padL = rimErodePx + 4
                for (y in 0 until VP) {
                    var fx = -1
                    for (x in 0..padL.coerceAtMost(VP - 1)) if (subjectCleanMono[y * VP + x]) { fx = x; break }
                    if (fx in 1..padL) {
                        for (x in 0 until fx) {
                            subjectCleanMono[y * VP + x] = true
                            px[y * VP + x] = px[y * VP + fx]
                        }
                    }
                }
            }
            if (effRightBleed) {
                // Seal right rimErodePx margin to x=VP-1 (#37 Medium right-bleed 'Me'!)
                val padR = rimErodePx + 4
                for (y in 0 until VP) {
                    var lx = -1
                    for (x in (VP - 1) downTo (VP - 1 - padR).coerceAtLeast(0)) if (subjectCleanMono[y * VP + x]) { lx = x; break }
                    if (lx in (VP - 1 - padR) until (VP - 1)) {
                        for (x in (lx + 1) until VP) {
                            subjectCleanMono[y * VP + x] = true
                            px[y * VP + x] = px[y * VP + lx]
                        }
                    }
                }
            }
            if (effBottomBleed) {
                val padB = rimErodePx + 4
                for (x in 0 until VP) {
                    var ly = -1
                    for (y in (VP - 1) downTo (VP - 1 - padB).coerceAtLeast(0)) if (subjectCleanMono[y * VP + x]) { ly = y; break }
                    if (ly in (VP - 1 - padB) until (VP - 1)) {
                        for (y in (ly + 1) until VP) {
                            subjectCleanMono[y * VP + x] = true
                            px[y * VP + x] = px[ly * VP + x]
                        }
                    }
                }
            }
        }

        val baseRgbaMask = buildRgbaSubjectMask(subjectCleanMono, lum, isWhitePlate)
        val rgbaMask = if (openBottomArchCid > 0) {
            // Seal bottom opening between left/right mascot legs (#05 易车 shark fins) and fill ONLY inside the mascot hood (preserving upper hollow '易车'!)
            val bridged = baseRgbaMask.copyOf()
            for (yy in max(0, maxY - 3)..maxY.coerceAtMost(VP - 1)) {
                for (xx in openArchBotMinX.coerceAtLeast(0)..openArchBotMaxX.coerceAtMost(VP - 1)) {
                    bridged[yy * VP + xx] = true
                }
            }
            val filledArch = fillHoles(bridged, VP, VP)
            BooleanArray(VP_N) { idx ->
                baseRgbaMask[idx] || ((idx / VP) >= openArchMinY + 4 && filledArch[idx] && validPlate[idx])
            }
        } else baseRgbaMask
        val monoGuard = dilate(subjectCleanMono, VP, VP, 1)
        val softSilMono = buildSubpixelPlateSilhouette(subjectCleanMono, monoGuard, dist2, isWhitePlate, anyEdgeBleed)

        val rgbaGuard = if (anyEdgeBleed) rgbaMask else dilate(rgbaMask, VP, VP, 1)
        val softSilRgba = buildSubpixelPlateSilhouette(rgbaMask, rgbaGuard, dist2, isWhitePlate, anyEdgeBleed)

        var fgRgbaRaw = buildDehaloedRgba(px, rgbaMask, rgbaGuard, softSilRgba, harm.r, harm.g, harm.b)
        var (tonalRaw, subKind) = computeSegmentedPlateTonalAlpha(
            px, lum, chroma, subjectCleanMono, softSilMono, harm.r, harm.g, harm.b,
            isWhitePlate = isWhitePlate, isBottomBleed = effBottomBleed,
        )
        if (verifiedDualCornerBleed) {
            // Seal the 3px outer rimErodePx margin on dual-corner bleed icons (#04 京东金融) so 1x1 & 2x2 dock 100% flush to edges!
            val fpx = IntArray(VP_N)
            fgRgbaRaw.getPixels(fpx, 0, VP, 0, 0, VP, VP)
            val pad = 4
            for (y in pad until (VP - pad)) {
                if (((fpx[y * VP + pad] ushr 24) and 0xFF) >= 96) {
                    for (x in 0 until pad) { fpx[y * VP + x] = fpx[y * VP + pad]; tonalRaw[y * VP + x] = tonalRaw[y * VP + pad] }
                }
                if (((fpx[y * VP + VP - 1 - pad] ushr 24) and 0xFF) >= 96) {
                    for (x in (VP - pad) until VP) { fpx[y * VP + x] = fpx[y * VP + VP - 1 - pad]; tonalRaw[y * VP + x] = tonalRaw[y * VP + VP - 1 - pad] }
                }
            }
            for (x in 0 until VP) {
                if (((fpx[pad * VP + x] ushr 24) and 0xFF) >= 96) {
                    for (y in 0 until pad) { fpx[y * VP + x] = fpx[pad * VP + x]; tonalRaw[y * VP + x] = tonalRaw[pad * VP + x] }
                }
                if (((fpx[(VP - 1 - pad) * VP + x] ushr 24) and 0xFF) >= 96) {
                    for (y in (VP - pad) until VP) { fpx[y * VP + x] = fpx[(VP - 1 - pad) * VP + x]; tonalRaw[y * VP + x] = tonalRaw[(VP - 1 - pad) * VP + x] }
                }
            }
            fgRgbaRaw.setPixels(fpx, 0, VP, 0, 0, VP, VP)
        }
        var darkOverrideSpecial: Bitmap? = null
        // Pure-black silhouette with glowing plate-colored eye/mouth cutouts (#27 七猫小说 black '7'-cat with yellow eyes on yellow plate!):
        // Reconstruct crisp black body + glowing eyes for ART+, solid 255 body + 0 eye cutouts for Monet, and brand-tinted body + dark cutouts for Dark!
        if (!isWhitePlate && bgChroma > 85f && bgMedLum > 135f) {
            val blkCore = BooleanArray(VP_N) { subjectCleanMono[it] && lum[it] < 55f && chroma[it] < 38f }
            val blkCnt = blkCore.count { it }
            val totSub = max(1, subjectCleanMono.count { it })
            if (blkCnt >= totSub * 0.72f && blkCnt >= 8000) {
                val blkFilled = fillHoles(erode(dilate(blkCore, VP, VP, 2), VP, VP, 2), VP, VP)
                val eyeCutRaw = BooleanArray(VP_N) { blkFilled[it] && !blkCore[it] && (dist2[it] < 76f || lum[it] > 120f) }
                val eyeCnt = eyeCutRaw.count { it }
                if (eyeCnt in 60..(totSub * 0.38f).toInt()) {
                    val outerPhi = gaussianBlurFloat(FloatArray(VP_N) { if (blkFilled[it]) 1f else 0f }, VP, VP, r = 1, passes = 3)
                    val outerSm = levelSetSmoothAlpha(outerPhi, VP, VP, thresh = 0.50f, aaHalfWidth = 0.60f)
                    val eyePhi = gaussianBlurFloat(FloatArray(VP_N) { if (eyeCutRaw[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
                    val eyeSm = levelSetSmoothAlpha(eyePhi, VP, VP, thresh = 0.46f, aaHalfWidth = 0.58f)
                    val catArt = IntArray(VP_N)
                    val catDark = IntArray(VP_N)
                    val catMono = FloatArray(VP_N)
                    val bCol = vibrantOrNull(harm.medColor) ?: Color.rgb(bgMedR.roundToInt(), bgMedG.roundToInt(), bgMedB.roundToInt())
                    val (topB, botB) = ColorMath.harmonizeBrandForDarkBg(bCol)
                    for (i in 0 until VP_N) {
                        val netA = (outerSm[i] * (1f - eyeSm[i])).coerceIn(0f, 1f)
                        if (netA <= 0.01f) continue
                        val aInt = (netA * 255f).roundToInt().coerceIn(1, 255)
                        catArt[i] = Color.argb(aInt, 14, 14, 16)
                        val yr = (i / VP).toFloat() / (VP - 1).toFloat()
                        val gr = (Color.red(topB) + (Color.red(botB) - Color.red(topB)) * yr).roundToInt().coerceIn(0, 255)
                        val gg = (Color.green(topB) + (Color.green(botB) - Color.green(topB)) * yr).roundToInt().coerceIn(0, 255)
                        val gb = (Color.blue(topB) + (Color.blue(botB) - Color.blue(topB)) * yr).roundToInt().coerceIn(0, 255)
                        catDark[i] = Color.argb(aInt, gr, gg, gb)
                        catMono[i] = netA * 255f
                    }
                    fgRgbaRaw.recycle()
                    fgRgbaRaw = Bitmap.createBitmap(catArt, VP, VP, Bitmap.Config.ARGB_8888)
                    darkOverrideSpecial = Bitmap.createBitmap(catDark, VP, VP, Bitmap.Config.ARGB_8888)
                    tonalRaw = catMono
                    subKind = "discrete_1tier"
                }
            }
        }
        // Vector-smooth bimodal black+white pop-art badge reconstruction (#61 红果免费漫剧, #04 Waze):
        // Strips any bright chromatic halftone dots touching the black outer rim and reconstructs 100% Bezier-smooth ART+/Dark/Monet contours!
        if (!anyEdgeBleed && darkOverrideSpecial == null) {
            val bwWhiteCore = BooleanArray(VP_N) { subjectCleanMono[it] && lum[it] > 202f && chroma[it] < 32f }
            val bwBlackCore = BooleanArray(VP_N) { subjectCleanMono[it] && lum[it] < 65f && chroma[it] < 26f }
            val wCntPop = bwWhiteCore.count { it }
            val kCntPop = bwBlackCore.count { it }
            val totSubj = max(1, subjectCleanMono.count { it })
            val erSubj2 = erode(subjectCleanMono, VP, VP, 2)
            var vividInSubj = 0
            for (i in 0 until VP_N) if (erSubj2[i] && chroma[i] > 72f && dist2[i] > 38f) vividInSubj++
            val dilWPop = dilate(bwWhiteCore, VP, VP, 2)
            var wPerimTot = 0; var wTouchBlk = 0
            for (i in 0 until VP_N) if (dilWPop[i] && !bwWhiteCore[i]) {
                wPerimTot++
                if (bwBlackCore[i]) wTouchBlk++
            }
            val whiteEnclosedByBlack = wPerimTot >= 40 && wTouchBlk >= wPerimTot * 0.58f
            val isThinOutlinedWhiteBadge = wCntPop >= 4000 && kCntPop >= 460 && wTouchBlk >= wPerimTot * 0.64f
            if (whiteEnclosedByBlack && vividInSubj < totSubj * 0.05f && (subKind == "discrete_popart_2tier" || isThinOutlinedWhiteBadge || (wCntPop >= 1200 && kCntPop >= 1200 && (wCntPop + kCntPop) >= totSubj * 0.65f))) {
                val pureBadgeRaw = fillHoles(BooleanArray(VP_N) { bwWhiteCore[it] || bwBlackCore[it] }, VP, VP)
                val closedBadge = erodeDisk(dilateDisk(pureBadgeRaw, VP, VP, 3), VP, VP, 3)
                val outerPhi = gaussianBlurFloat(FloatArray(VP_N) { if (closedBadge[it]) 1f else 0f }, VP, VP, r = 2, passes = 3)
                val outerSmooth = levelSetSmoothAlpha(outerPhi, VP, VP, thresh = 0.50f, aaHalfWidth = 0.62f)

                val wClosed = erode(dilate(bwWhiteCore, VP, VP, 1), VP, VP, 1)
                val wFilled = fillHoles(wClosed, VP, VP)
                val innerDarkRaw = BooleanArray(VP_N) { wFilled[it] && !wClosed[it] && lum[it] < 110f }
                val hasInnerSym = innerDarkRaw.count { it } >= 30
                val wEnvPhi = gaussianBlurFloat(FloatArray(VP_N) { if (wFilled[it]) 1f else 0f }, VP, VP, r = 1, passes = 3)
                val wEnvSmooth = levelSetSmoothAlpha(wEnvPhi, VP, VP, thresh = 0.50f, aaHalfWidth = 0.60f)
                val inPlaySmooth = if (hasInnerSym) {
                    val inPhi = gaussianBlurFloat(FloatArray(VP_N) { if (innerDarkRaw[it]) 1f else 0f }, VP, VP, r = 1, passes = 3)
                    levelSetSmoothAlpha(inPhi, VP, VP, thresh = 0.50f, aaHalfWidth = 0.60f)
                } else FloatArray(VP_N)

                // Sample true dark-ink RGB inside eroded black core (preserves #04 Waze black vs any dark navy badge!)
                val inkRs = ArrayList<Float>(); val inkGs = ArrayList<Float>(); val inkBs = ArrayList<Float>()
                val erBlk = erode(bwBlackCore, VP, VP, 1)
                for (i in 0 until VP_N step 3) if (erBlk[i]) {
                    val c = px[i]
                    inkRs.add(Color.red(c).toFloat()); inkGs.add(Color.green(c).toFloat()); inkBs.add(Color.blue(c).toFloat())
                }
                val inkR = if (inkRs.isNotEmpty()) medianFloat(inkRs).roundToInt().coerceIn(0, 45) else 12
                val inkG = if (inkGs.isNotEmpty()) medianFloat(inkGs).roundToInt().coerceIn(0, 45) else 12
                val inkB = if (inkBs.isNotEmpty()) medianFloat(inkBs).roundToInt().coerceIn(0, 48) else 14

                val popRgba = IntArray(VP_N)
                val popMono = FloatArray(VP_N)
                for (i in 0 until VP_N) {
                    val oa = outerSmooth[i]
                    if (oa <= 0.005f) continue
                    val wFrac = (wEnvSmooth[i] * (1f - inPlaySmooth[i])).coerceIn(0f, 1f)
                    val rr = (inkR * (1f - wFrac) + 255f * wFrac).roundToInt().coerceIn(0, 255)
                    val gg = (inkG * (1f - wFrac) + 255f * wFrac).roundToInt().coerceIn(0, 255)
                    val bb = (inkB * (1f - wFrac) + 255f * wFrac).roundToInt().coerceIn(0, 255)
                    popRgba[i] = Color.argb((oa * 255f).roundToInt().coerceIn(1, 255), rr, gg, bb)

                    val rimFrac = (1f - wEnvSmooth[i]).coerceIn(0f, 1f)
                    popMono[i] = ((wFrac * 255f + rimFrac * 140f) * oa).coerceIn(0f, 255f)
                }
                fgRgbaRaw.recycle()
                fgRgbaRaw = Bitmap.createBitmap(popRgba, VP, VP, Bitmap.Config.ARGB_8888)
                tonalRaw = popMono
                subKind = "discrete_popart_2tier"
            }
        }
        val (fgRgba342, tonal342, didCompleteArc) = if (!verifiedBottomBleed && !verifiedLeftBleed && !effRightBleed) {
            tryCompleteBorderClippedBubble(fgRgbaRaw, tonalRaw, validPlate)
        } else {
            Triple(fgRgbaRaw, tonalRaw, false)
        }
        val brandCol = outerFrameBrandColor ?: vibrantOrNull(harm.medColor) ?: extractVibrantFromPixels(px, rgbaMask)
        val stratSuffix = if (didCompleteArc) "_completed_arc" else ""

        var outPlateTop = if (isWhitePlate) Color.rgb(250, 251, 253) else harm.topColor
        var outPlateBot = if (isWhitePlate) Color.rgb(245, 247, 250) else harm.botColor
        var effBrandCol = brandCol
        if (!isWhitePlate && tags.any { it.contains("底部") }) {
            // Prevent stripped bottom promo banners (#09 豌豆公主 gold "黑五" banner on jet-black bag!) from tinting ART+ plateBotColor!
            val pTop = samplePatch(hy0 + (hph * 0.08f).toInt(), hy0 + (hph * 0.24f).toInt(), hx0 + 6, hx0 + 22, 6)
            val pMid = samplePatch(hy0 + (hph * 0.30f).toInt(), hy0 + (hph * 0.50f).toInt(), hx0 + 6, hx0 + 22, 6)
            if (pTop != null && pMid != null) {
                outPlateTop = Color.rgb(pTop[0].roundToInt().coerceIn(0, 255), pTop[1].roundToInt().coerceIn(0, 255), pTop[2].roundToInt().coerceIn(0, 255))
                outPlateBot = Color.rgb(pMid[0].roundToInt().coerceIn(0, 255), pMid[1].roundToInt().coerceIn(0, 255), pMid[2].roundToInt().coerceIn(0, 255))
                effBrandCol = vibrantOrNull(outPlateTop) ?: vibrantOrNull(outPlateBot)
            }
        } else if (isWhitePlate && severedWhitePlateBanner && hasColoredUpperSides) {
            // Preserve pastel/sky-blue gradient plate above a severed red/vivid bottom banner (#01 驾考宝典!) instead of flattening to white!
            val pTop = samplePatch(hy0 + (hph * 0.08f).toInt(), hy0 + (hph * 0.24f).toInt(), hx0 + 6, hx0 + 22, 6)
            val pBot = samplePatch(hy0 + (hph * 0.42f).toInt(), hy0 + (hph * 0.60f).toInt(), hx0 + 6, hx0 + 22, 6)
            if (pTop != null && pBot != null) {
                outPlateTop = Color.rgb(pTop[0].roundToInt().coerceIn(0, 255), pTop[1].roundToInt().coerceIn(0, 255), pTop[2].roundToInt().coerceIn(0, 255))
                outPlateBot = Color.rgb(pBot[0].roundToInt().coerceIn(0, 255), pBot[1].roundToInt().coerceIn(0, 255), pBot[2].roundToInt().coerceIn(0, 255))
                effBrandCol = vibrantOrNull(outPlateBot) ?: effBrandCol
            }
        }

        return AiAnalysis(
            fgRgba342 = fgRgba342,
            monoAlpha432 = embed342Into432(tonal342),
            plateTopColor = outPlateTop,
            plateBotColor = outPlateBot,
            brandColorOrNull = effBrandCol,
            bottomBleed = effBottomBleed,
            leftBleed = effLeftBleed,
            rightBleed = effRightBleed,
            topBleed = effTopBleed,
            dualCornerBleed = verifiedDualCornerBleed,
            isFullBleedIllustration = false,
            glyphScale = 1.0f,
            strategy = (if (usedAi) "u2netp_$subKind" else "segmented_$subKind") + stratSuffix,
            detectedClutterTags = tags,
            darkOverrideFg342 = darkOverrideSpecial,
            preserveNativeScaleCap = pCnt >= (VP_N * 0.70f).toInt() && tags.isEmpty() && !didCompleteArc,
        )
    }

    private fun buildRgbaSubjectMask(monoClean: BooleanArray, lum: FloatArray, isWhitePlate: Boolean): BooleanArray {
        if (!isWhitePlate) return monoClean
        val filled = fillHoles(monoClean, VP, VP)
        val holes = BooleanArray(VP_N) { filled[it] && !monoClean[it] }
        if (!holes.any { it }) return monoClean

        val (hLbl, hNum, hCnt) = labelComponents(holes, VP, VP)
        val bodyArea = monoClean.count { it }.coerceAtLeast(1)
        val out = monoClean.copyOf()
        var maxHoleArea = 0
        for (cid in 1..hNum) if (hCnt[cid] > maxHoleArea) maxHoleArea = hCnt[cid]
        var dkBodyCnt = 0
        for (i in 0 until VP_N) if (monoClean[i] && lum[i] < 115f) dkBodyCnt++
        // Thin dark-ink typography on white plates (#43 虎嗅, #16 爱回收, #28 石墨文档): never fill enclosed counter-holes ("口/回/目/自") with white!
        if (dkBodyCnt >= bodyArea * 0.52f && erode(monoClean, VP, VP, 5).count { it } < bodyArea * 0.22f) {
            return monoClean
        }
        // When >= 5 small enclosed white holes exist inside a chromatic badge WITHOUT dark mascot eyes (#50 山姆会员商店 white "Sam's CLUB", #23 Redfin "Redfin",
        // NEVER #54 元宝's 4 tiny AA gaps around its black eyes!), keep those white letters solid in RGBA so Dark Mode & ART+ render crisp white text!
        val isSmallWhiteLetteringSet = hNum >= 5 && maxHoleArea <= (bodyArea * 0.068f).toInt() && dkBodyCnt < (bodyArea * 0.01f).toInt()

        for (cid in 1..hNum) {
            val hArea = hCnt[cid]
            val thisHole = BooleanArray(VP_N) { hLbl[it] == cid }
            if (isSmallWhiteLetteringSet && hArea >= 6) {
                for (i in 0 until VP_N) if (thisHole[i]) out[i] = true
                continue
            }
            // Sample eroded interior of hole so 1px AA orange/colored/dark boundary pixels (#01 滴滴 hollow 'D' bowl, #43 虎嗅 narrow '自' slits!) never fake 3D fold shading!
            val erHole = erode(thisHole, VP, VP, 2)
            val hasInteriorCore = erHole.any { it }
            val sampleMask = if (hasInteriorCore) erHole else thisHole
            val hLums = ArrayList<Float>(hArea)
            for (i in 0 until VP_N) if (sampleMask[i]) hLums.add(lum[i])
            hLums.sort()
            val p10L = if (hLums.isNotEmpty()) hLums[(hLums.size * 0.10f).toInt()] else 255f
            val maxL = if (hLums.isNotEmpty()) hLums.last() else 255f
            val stdL = stdFloat(hLums)
            val has3DFoldShading = if (hasInteriorCore) (p10L < 236f || stdL > 5.5f) else (maxL < 240f)
            if (has3DFoldShading || (hasInteriorCore && hArea in 18..(bodyArea * 0.05f).toInt() && p10L < 245f)) {
                for (i in 0 until VP_N) if (thisHole[i]) out[i] = true
            }
        }
        return out
    }

    // -----------------------------------------------------------------------
    // 3-Zone Promo-Banner ("牛皮癣") Stripper + U²-Netp Mascot Fusion
    // -----------------------------------------------------------------------

    private fun tryStripPlatePromoBanner(
        px: IntArray,
        validPlate: BooleanArray,
        aiProb: FloatArray?,
    ): AiAnalysis? {
        var minX = VP; var maxX = -1; var minY = VP; var maxY = -1; var cnt = 0
        for (i in 0 until VP_N) {
            if (validPlate[i]) {
                cnt++
                val y = i / VP; val x = i % VP
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (cnt < 400) return null
        val y0 = minY + 3; val y1 = maxY - 3
        val x0 = minX + 3; val x1 = maxX - 3
        val ph = y1 - y0 + 1; val pw = x1 - x0 + 1
        if (ph < 80 || pw < 80) return null

        val leftR = FloatArray(ph); val leftG = FloatArray(ph); val leftB = FloatArray(ph)
        val rightR = FloatArray(ph); val rightG = FloatArray(ph); val rightB = FloatArray(ph)
        val validRowList = ArrayList<Int>()
        val minRowSpan = max(22, (pw * 0.35f).toInt())

        for (r in 0 until ph) {
            val gy = y0 + r
            var fx = -1; var lx = -1
            for (rx in 0 until pw) {
                if (validPlate[gy * VP + x0 + rx]) {
                    if (fx == -1) fx = rx
                    lx = rx
                }
            }
            if (fx != -1 && lx - fx >= minRowSpan) {
                validRowList.add(r)
                val lx0 = fx + 3; val rx1 = lx - 3
                val lrs = ArrayList<Float>(6); val lgs = ArrayList<Float>(6); val lbs = ArrayList<Float>(6)
                val rrs = ArrayList<Float>(6); val rgs = ArrayList<Float>(6); val rbs = ArrayList<Float>(6)
                for (k in 0 until 6) {
                    val lc = px[gy * VP + x0 + min(pw - 1, lx0 + k)]
                    lrs.add(Color.red(lc).toFloat()); lgs.add(Color.green(lc).toFloat()); lbs.add(Color.blue(lc).toFloat())
                    val rc = px[gy * VP + x0 + max(0, rx1 - k)]
                    rrs.add(Color.red(rc).toFloat()); rgs.add(Color.green(rc).toFloat()); rbs.add(Color.blue(rc).toFloat())
                }
                leftR[r] = medianFloat(lrs); leftG[r] = medianFloat(lgs); leftB[r] = medianFloat(lbs)
                rightR[r] = medianFloat(rrs); rightG[r] = medianFloat(rgs); rightB[r] = medianFloat(rbs)
            }
        }
        if (validRowList.size < ph * 0.72f) return null

        val tcRs = ArrayList<Float>(); val tcGs = ArrayList<Float>(); val tcBs = ArrayList<Float>()
        val bcRs = ArrayList<Float>(); val bcGs = ArrayList<Float>(); val bcBs = ArrayList<Float>()
        val minColSpan = (ph * 0.50f).toInt()
        for (rx in (pw * 0.30f).toInt() until (pw * 0.70f).toInt()) {
            val gx = x0 + rx
            var fy = -1; var ly = -1
            for (ry in 0 until ph) {
                if (validPlate[(y0 + ry) * VP + gx]) {
                    if (fy == -1) fy = ry
                    ly = ry
                }
            }
            if (fy != -1 && ly - fy >= minColSpan) {
                val ty0 = fy + 3; val by1 = ly - 3
                val crs = ArrayList<Float>(6); val cgs = ArrayList<Float>(6); val cbs = ArrayList<Float>(6)
                val brs = ArrayList<Float>(6); val bgs = ArrayList<Float>(6); val bbs = ArrayList<Float>(6)
                for (k in 0 until 6) {
                    val tc = px[(y0 + min(ph - 1, ty0 + k)) * VP + gx]
                    crs.add(Color.red(tc).toFloat()); cgs.add(Color.green(tc).toFloat()); cbs.add(Color.blue(tc).toFloat())
                    val bc = px[(y0 + max(0, by1 - k)) * VP + gx]
                    brs.add(Color.red(bc).toFloat()); bgs.add(Color.green(bc).toFloat()); bbs.add(Color.blue(bc).toFloat())
                }
                tcRs.add(medianFloat(crs)); tcGs.add(medianFloat(cgs)); tcBs.add(medianFloat(cbs))
                bcRs.add(medianFloat(brs)); bcGs.add(medianFloat(bgs)); bcBs.add(medianFloat(bbs))
            }
        }
        if (tcRs.size < 12 || bcRs.size < 12) return null

        val upCount = max(6, (validRowList.size * 0.25f).toInt())
        val ulRs = ArrayList<Float>(upCount); val ulGs = ArrayList<Float>(upCount); val ulBs = ArrayList<Float>(upCount)
        val urRs = ArrayList<Float>(upCount); val urGs = ArrayList<Float>(upCount); val urBs = ArrayList<Float>(upCount)
        for (i in 0 until upCount) {
            val r = validRowList[i]
            ulRs.add(leftR[r]); ulGs.add(leftG[r]); ulBs.add(leftB[r])
            urRs.add(rightR[r]); urGs.add(rightG[r]); urBs.add(rightB[r])
        }
        val ulR = medianFloat(ulRs); val ulG = medianFloat(ulGs); val ulB = medianFloat(ulBs)
        val urR = medianFloat(urRs); val urG = medianFloat(urGs); val urB = medianFloat(urBs)
        val tcR = medianFloat(tcRs); val tcG = medianFloat(tcGs); val tcB = medianFloat(tcBs)

        val botStart = (validRowList.size * 0.80f).toInt()
        val blRs = ArrayList<Float>(); val blGs = ArrayList<Float>(); val blBs = ArrayList<Float>()
        val brRs = ArrayList<Float>(); val brGs = ArrayList<Float>(); val brBs = ArrayList<Float>()
        for (i in botStart until validRowList.size) {
            val r = validRowList[i]
            blRs.add(leftR[r]); blGs.add(leftG[r]); blBs.add(leftB[r])
            brRs.add(rightR[r]); brGs.add(rightG[r]); brBs.add(rightB[r])
        }
        val blR = medianFloat(blRs); val blG = medianFloat(blGs); val blB = medianFloat(blBs)
        val brR = medianFloat(brRs); val brG = medianFloat(brGs); val brB = medianFloat(brBs)
        val bcR = medianFloat(bcRs); val bcG = medianFloat(bcGs); val bcB = medianFloat(bcBs)

        val chrUl = maxOf(ulR, ulG, ulB) - minOf(ulR, ulG, ulB)
        val chrUr = maxOf(urR, urG, urB) - minOf(urR, urG, urB)
        val chrTc = maxOf(tcR, tcG, tcB) - minOf(tcR, tcG, tcB)
        val lumUl = 0.299f * ulR + 0.587f * ulG + 0.114f * ulB
        val lumUr = 0.299f * urR + 0.587f * urG + 0.114f * urB
        val lumTc = 0.299f * tcR + 0.587f * tcG + 0.114f * tcB

        if (minOf(lumUl, lumUr, lumTc) > 208f && maxOf(chrUl, chrUr, chrTc) < 28f) return null

        val dUlTc = pdist(ulR, ulG, ulB, tcR, tcG, tcB)
        val dUrTc = pdist(urR, urG, urB, tcR, tcG, tcB)
        val dUlUr = pdist(ulR, ulG, ulB, urR, urG, urB)
        val maxUpperDist = maxOf(dUlTc, dUrTc, dUlUr)

        val chrBl = maxOf(blR, blG, blB) - minOf(blR, blG, blB)
        val chrBc = maxOf(bcR, bcG, bcB) - minOf(bcR, bcG, bcB)
        val chrBr = maxOf(brR, brG, brB) - minOf(brR, brG, brB)
        val maxBotSpanDist = maxOf(
            pdist(blR, blG, blB, bcR, bcG, bcB),
            pdist(brR, brG, brB, bcR, bcG, bcB),
            pdist(blR, blG, blB, brR, brG, brB),
        )

        val brandR = medianFloat(ArrayList<Float>().apply { addAll(ulRs); addAll(urRs); if (maxUpperDist <= 44f) addAll(tcRs) })
        val brandG = medianFloat(ArrayList<Float>().apply { addAll(ulGs); addAll(urGs); if (maxUpperDist <= 44f) addAll(tcGs) })
        val brandB = medianFloat(ArrayList<Float>().apply { addAll(ulBs); addAll(urBs); if (maxUpperDist <= 44f) addAll(tcBs) })

        val stepWin = max(4, (validRowList.size * 0.04f).toInt())
        var maxStepL = 0f; var maxStepR = 0f
        for (i in stepWin until validRowList.size) {
            val rNow = validRowList[i]; val rPrev = validRowList[i - stepWin]
            maxStepL = max(maxStepL, pdist(leftR[rNow], leftG[rNow], leftB[rNow], leftR[rPrev], leftG[rPrev], leftB[rPrev]))
            maxStepR = max(maxStepR, pdist(rightR[rNow], rightG[rNow], rightB[rNow], rightR[rPrev], rightG[rPrev], rightB[rPrev]))
        }

        val botDivL = ArrayList<Float>(); val botDivR = ArrayList<Float>()
        for (i in (validRowList.size * 0.78f).toInt() until validRowList.size) {
            val r = validRowList[i]
            botDivL.add(pdist(leftR[r], leftG[r], leftB[r], brandR, brandG, brandB))
            botDivR.add(pdist(rightR[r], rightG[r], rightB[r], brandR, brandG, brandB))
        }
        val minBotDiv = min(medianFloat(botDivL), medianFloat(botDivR))
        val maxStep = max(maxStepL, maxStepR)

        fun domCh(r: Float, g: Float, b: Float): Int = if (r >= g && r >= b) 0 else if (g >= b) 1 else 2

        val lumBl = 0.299f * blR + 0.587f * blG + 0.114f * blB
        val lumBc = 0.299f * bcR + 0.587f * bcG + 0.114f * bcB
        val lumBr = 0.299f * brR + 0.587f * brG + 0.114f * brB
        val matchChromaticBrand = maxUpperDist <= 44f && minOf(chrUl, chrUr, chrTc) >= 38f &&
            ((minBotDiv > 80f && maxStep > 44f) || (minBotDiv > 54f && min(maxStepL, maxStepR) > 52f))
        val matchUniformDarkOrPastel = maxUpperDist <= 22f && minOf(chrBl, chrBc, chrBr) >= 85f &&
            maxBotSpanDist <= 48f && minBotDiv > 130f && maxStep > 72f
        val isYellowOrangeToRedBanner = (0.5f * (ulG + urG) - bcG) > 46f &&
            pdist(bcR, bcG, bcB, brandR, brandG, brandB) > 46f && maxStep > 28f
        val matchSameHueGradOppositeBanner = domCh(ulR, ulG, ulB) == domCh(urR, urG, urB) && dUlUr <= 78f &&
            min(chrUl, chrUr) >= 65f && maxBotSpanDist <= 58f && minOf(chrBl, chrBc, chrBr) >= 92f &&
            ((domCh(bcR, bcG, bcB) != domCh(ulR, ulG, ulB) && minBotDiv > 140f && maxStep > 85f) || isYellowOrangeToRedBanner)
        val matchSingleSideOccludedTop = min(dUlTc, dUrTc) <= 46f && chrTc >= 90f &&
            maxBotSpanDist <= 38f && minOf(chrBl, chrBc, chrBr) >= 92f &&
            pdist(tcR, tcG, tcB, bcR, bcG, bcB) > 125f && maxStep > 60f
        val mid55Idx = validRowList[(validRowList.size * 0.56f).toInt().coerceIn(0, validRowList.size - 1)]
        val lumMid55L = 0.299f * leftR[mid55Idx] + 0.587f * leftG[mid55Idx] + 0.114f * leftB[mid55Idx]
        val lumMid55R = 0.299f * rightR[mid55Idx] + 0.587f * rightG[mid55Idx] + 0.114f * rightB[mid55Idx]
        val matchWhiteSnowPromoBanner = dUlUr <= 45f && min(chrUl, chrUr) >= 68f &&
            max(lumMid55L, lumMid55R) < 198f &&
            minOf(lumBl, lumBc, lumBr) >= 202f && maxOf(chrBl, chrBc) <= 32f &&
            minBotDiv > 92f && maxStep > 52f
        val matchBottomPillBanner = maxUpperDist <= 28f && chrTc >= 90f && chrBc >= 110f &&
            minBotDiv > 52f && pdist(tcR, tcG, tcB, bcR, bcG, bcB) > 78f

        if (!matchChromaticBrand && !matchUniformDarkOrPastel && !matchSameHueGradOppositeBanner &&
            !matchSingleSideOccludedTop && !matchWhiteSnowPromoBanner && !matchBottomPillBanner
        ) {
            return null
        }

        // Guard against text-free pitch-black night silhouettes (#03 Amazon Kindle boy reading under starry tree!)
        if (maxOf(lumBl, lumBc, lumBr) < 24f && maxOf(chrBl, chrBc, chrBr) < 22f) {
            var brightPromoTextPx = 0
            for (ry in max(0, ph - 18) until (ph - 3)) {
                val py = y0 + ry
                for (rx in (pw * 0.14f).toInt()..(pw * 0.86f).toInt()) {
                    val cc = px[py * VP + (x0 + rx)]
                    if (0.299f * Color.red(cc) + 0.587f * Color.green(cc) + 0.114f * Color.blue(cc) > 145f) {
                        brightPromoTextPx++
                    }
                }
            }
            if (brightPromoTextPx < 12) return null
        }

        val upperRows = validRowList.filter { it < (ph * 0.36f).toInt() }
        if (upperRows.size < 6) return null
        val topRowsSample = upperRows.take(8)
        val midRowsSample = upperRows.takeLast(8)
        val useLeftOnly = matchSingleSideOccludedTop && dUlUr > 58f && dUlTc <= dUrTc
        val useRightOnly = matchSingleSideOccludedTop && dUlUr > 58f && dUrTc < dUlTc
        val topR = medianFloat(topRowsSample.flatMap { if (useLeftOnly) listOf(leftR[it]) else if (useRightOnly) listOf(rightR[it]) else listOf(leftR[it], rightR[it]) })
        val topG = medianFloat(topRowsSample.flatMap { if (useLeftOnly) listOf(leftG[it]) else if (useRightOnly) listOf(rightG[it]) else listOf(leftG[it], rightG[it]) })
        val topB = medianFloat(topRowsSample.flatMap { if (useLeftOnly) listOf(leftB[it]) else if (useRightOnly) listOf(rightB[it]) else listOf(leftB[it], rightB[it]) })
        val midR = medianFloat(midRowsSample.flatMap { if (useLeftOnly) listOf(leftR[it]) else if (useRightOnly) listOf(rightR[it]) else listOf(leftR[it], rightR[it]) })
        val midG = medianFloat(midRowsSample.flatMap { if (useLeftOnly) listOf(leftG[it]) else if (useRightOnly) listOf(rightG[it]) else listOf(leftG[it], rightG[it]) })
        val midB = medianFloat(midRowsSample.flatMap { if (useLeftOnly) listOf(leftB[it]) else if (useRightOnly) listOf(rightB[it]) else listOf(leftB[it], rightB[it]) })

        val subN = ph * pw
        val distToBrand = FloatArray(subN)
        val subLum = FloatArray(subN)
        val subChroma = FloatArray(subN)
        val floodPassable = BooleanArray(subN)

        for (ry in 0 until ph) {
            val maxExtrapT = if (isYellowOrangeToRedBanner) 0.85f else 1.35f
            val t = (ry.toFloat() / max(1f, ph * 0.42f)).coerceIn(0f, maxExtrapT)
            val gr = topR + (midR - topR) * t
            val gg = topG + (midG - topG) * t
            val gb = topB + (midB - topB) * t
            val rowLeftR = if (ry < upperRows.last()) leftR[ry] else midR
            val rowLeftG = if (ry < upperRows.last()) leftG[ry] else midG
            val rowLeftB = if (ry < upperRows.last()) leftB[ry] else midB
            val rowRightR = if (ry < upperRows.last()) rightR[ry] else midR
            val rowRightG = if (ry < upperRows.last()) rightG[ry] else midG
            val rowRightB = if (ry < upperRows.last()) rightB[ry] else midB

            for (rx in 0 until pw) {
                val gIdx = (y0 + ry) * VP + (x0 + rx)
                val sIdx = ry * pw + rx
                val c = px[gIdx]
                val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                val tx = rx.toFloat() / max(1f, (pw - 1).toFloat())
                val hr = rowLeftR + (rowRightR - rowLeftR) * tx
                val hg = rowLeftG + (rowRightG - rowLeftG) * tx
                val hb = rowLeftB + (rowRightB - rowLeftB) * tx
                val d = minOf(
                    pdist(r, g, b, brandR, brandG, brandB),
                    pdist(r, g, b, gr, gg, gb),
                    if (ry < (ph * 0.45f).toInt()) pdist(r, g, b, hr, hg, hb) else Float.MAX_VALUE,
                )
                distToBrand[sIdx] = d
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val chr = maxOf(r, g, b) - minOf(r, g, b)
                subLum[sIdx] = lum
                subChroma[sIdx] = chr
            }
        }

        val vpSub = BooleanArray(subN) { idx -> validPlate[(y0 + idx / pw) * VP + (x0 + idx % pw)] }
        val vpEroded = erode(vpSub, pw, ph, 3)

        // Guard against full-bleed close-up character illustrations where NO uniform upper brand plate exists:
        var upperZoneTot = 0; var upperBrandMatch = 0
        for (ry in (ph * 0.06f).toInt() until (ph * 0.48f).toInt()) {
            for (rx in (pw * 0.12f).toInt() until (pw * 0.88f).toInt()) {
                val sIdx = ry * pw + rx
                if (vpSub[sIdx]) {
                    upperZoneTot++
                    if (distToBrand[sIdx] < 28f) upperBrandMatch++
                }
            }
        }
        val minUpperMatchFrac = if (dUlUr <= 32f && min(chrUl, chrUr) >= 95f) 0.022f else if (dUlUr <= 42f && min(chrUl, chrUr) >= 65f) 0.11f else 0.22f
        if (upperZoneTot > 100 && upperBrandMatch < upperZoneTot * minUpperMatchFrac) return null

        // Check whether the top [0.04..0.38]*ph zone holds a wide primary white brand wordmark separated by a clean empty row gap
        // from a seasonal campaign mascot below (#07 唯品会 "唯品会" above festive rabbit + "特卖大会", without touching #06 得物 or #11 瑞幸!):
        var topWordmarkWhiteCnt = 0; var topWmMinX = pw; var topWmMaxX = -1
        val rowWhiteCnt = IntArray(ph)
        val colWhiteTop = IntArray(pw)
        for (ry in 0 until (ph * 0.62f).toInt()) {
            for (rx in (pw * 0.08f).toInt() until (pw * 0.92f).toInt()) {
                val sIdx = ry * pw + rx
                val gc = px[(y0 + ry) * VP + (x0 + rx)]
                val isWarmBrightStroke = subLum[sIdx] > 236f && Color.red(gc) >= Color.blue(gc) + 12 &&
                    minOf(Color.red(gc), Color.green(gc), Color.blue(gc)) >= 175 && distToBrand[sIdx] > 58f
                if (vpEroded[sIdx] && ((subLum[sIdx] > 232f && subChroma[sIdx] < 26f && distToBrand[sIdx] > 50f) || isWarmBrightStroke)) {
                    rowWhiteCnt[ry]++
                }
            }
        }
        // Detect small top promo header pill (#06 一淘 "天猫双11" in ry=10..42) separated by >= 10 empty rows above a 3.5x larger central wordmark ("一淘")!
        var topPromoCutRy = -1
        run {
            var hdrWhite = 0; var hdrLastRy = -1
            for (ry in 0 until (ph * 0.16f).toInt()) {
                if (rowWhiteCnt[ry] > 0) { hdrWhite += rowWhiteCnt[ry]; hdrLastRy = ry }
            }
            if (hdrWhite in 80..2600 && hdrLastRy > 0) {
                var emptyRun = 0; var gapMidRy = -1
                for (ry in (hdrLastRy + 1) until (ph * 0.25f).toInt()) {
                    if (rowWhiteCnt[ry] == 0) {
                        emptyRun++
                        if (emptyRun >= 10) gapMidRy = ry
                    } else if (emptyRun < 10) {
                        emptyRun = 0
                    } else break
                }
                if (gapMidRy > 0) {
                    var midBrandWhite = 0
                    for (ry in (gapMidRy + 1) until (ph * 0.56f).toInt()) midBrandWhite += rowWhiteCnt[ry]
                    if (midBrandWhite >= hdrWhite * 3.5f && midBrandWhite >= 3200) {
                        topPromoCutRy = gapMidRy
                        for (ry in 0..topPromoCutRy) rowWhiteCnt[ry] = 0
                    }
                }
            }
        }
        val wmScanStart = if (topPromoCutRy > 0) topPromoCutRy + 1 else (ph * 0.04f).toInt()
        val wmScanEnd = if (topPromoCutRy > 0) (ph * 0.56f).toInt() else (ph * 0.39f).toInt()
        for (ry in wmScanStart until wmScanEnd) {
            for (rx in (pw * 0.08f).toInt() until (pw * 0.92f).toInt()) {
                val sIdx = ry * pw + rx
                val gc = px[(y0 + ry) * VP + (x0 + rx)]
                val isWarmBrightStroke = subLum[sIdx] > 236f && Color.red(gc) >= Color.blue(gc) + 12 &&
                    minOf(Color.red(gc), Color.green(gc), Color.blue(gc)) >= 175 && distToBrand[sIdx] > 58f
                if (vpEroded[sIdx] && ((subLum[sIdx] > 232f && subChroma[sIdx] < 26f && distToBrand[sIdx] > 50f) || isWarmBrightStroke)) {
                    topWordmarkWhiteCnt++
                    colWhiteTop[rx]++
                    if (rx < topWmMinX) topWmMinX = rx
                    if (rx > topWmMaxX) topWmMaxX = rx
                }
            }
        }
        var wmGapRow = -1
        if (topWordmarkWhiteCnt >= (subN * 0.025f).toInt() && (topWmMaxX - topWmMinX + 1) >= pw * 0.45f) {
            var seenWideWordmarkRow = false
            var peakWmRow = 0
            var zeroRun = 0
            var steepDropRun = 0
            val gapSearchStart = max((ph * 0.08f).toInt(), wmScanStart)
            val gapSearchEnd = if (topPromoCutRy > 0) (ph * 0.62f).toInt() else (ph * 0.44f).toInt()
            for (ry in gapSearchStart until gapSearchEnd) {
                if (rowWhiteCnt[ry] > peakWmRow) peakWmRow = rowWhiteCnt[ry]
                if (rowWhiteCnt[ry] >= (pw * 0.18f).toInt()) {
                    seenWideWordmarkRow = true
                    zeroRun = 0
                    steepDropRun = 0
                } else if (seenWideWordmarkRow) {
                    if (rowWhiteCnt[ry] <= 2) {
                        zeroRun++
                        if (zeroRun >= 2 || (topPromoCutRy > 0 && zeroRun >= 1 && ry >= (ph * 0.52f).toInt())) {
                            wmGapRow = ry - 1; break
                        }
                    } else {
                        zeroRun = 0
                    }
                    if (topPromoCutRy <= 0 && peakWmRow >= (pw * 0.25f).toInt() && rowWhiteCnt[ry] <= (peakWmRow * 0.16f).toInt()) {
                        steepDropRun++
                        if (steepDropRun >= 3) {
                            wmGapRow = ry - 4; break
                        }
                    } else {
                        steepDropRun = 0
                    }
                }
            }
        }
        var isolateUpperWordmarkOnly = false

        // Pre-detect BEFORE banner flood whether the upper-middle [0.24..0.72*ph] holds a true 3D mascot with facial eyes (#06 bunny, #09 hippo, #38 sheep)
        // vs single-tone typography/vector logos (#01 淘宝闪购, #08 淘特, #31 得物, #45 云闪付, #54 拼多多, #57 淘宝, #62 起点)!
        // IMPORTANT: test ACTUAL non-brand pixels (not U²-Netp's blurry bounding blob which covers background between text strokes!).
        var hasPre3DMascot = false
        var preMascotShield = BooleanArray(subN)
        var preCreamBody = BooleanArray(subN)
        if (aiProb != null) {
            var darkFacialPixels = 0
            var actualFgCnt = 0
            var pureWhiteFgCnt = 0
            val actualFgMask = BooleanArray(subN)
            for (ry in (ph * 0.24f).toInt() until (ph * 0.72f).toInt()) {
                for (rx in (pw * 0.16f).toInt() until (pw * 0.84f).toInt()) {
                    val sIdx = ry * pw + rx
                    val gIdx = (y0 + ry) * VP + (x0 + rx)
                    if (!vpSub[sIdx]) continue
                    val isFg = aiProb[gIdx] > 0.48f && (distToBrand[sIdx] > 22f || aiProb[gIdx] > 0.72f)
                    if (isFg) {
                        actualFgMask[sIdx] = true
                        actualFgCnt++
                        if (subLum[sIdx] > 228f && subChroma[sIdx] < 28f) pureWhiteFgCnt++
                    }
                    // Dark eyes / mouth inside central mascot face zone (require dark lum < 58 AND far from navy/dark brand plate!)
                    if (ry >= (ph * 0.30f).toInt() && rx in (pw * 0.22f).toInt()..(pw * 0.78f).toInt() &&
                        subLum[sIdx] < 58f && distToBrand[sIdx] > 58f && aiProb[gIdx] > 0.45f
                    ) {
                        darkFacialPixels++
                    }
                }
            }
            var actualFgMaxY = 0; var flatBwFgCnt = 0
            var fgMinRx = pw; var fgMaxRx = -1; var yellowTitlePx = 0
            for (ry in 0 until ph) {
                for (rx in 0 until pw) {
                    val sIdx = ry * pw + rx
                    if (actualFgMask[sIdx]) {
                        if (ry > actualFgMaxY) actualFgMaxY = ry
                        if (rx < fgMinRx) fgMinRx = rx; if (rx > fgMaxRx) fgMaxRx = rx
                        if ((subLum[sIdx] < 55f && subChroma[sIdx] < 30f) || (subLum[sIdx] > 230f && subChroma[sIdx] < 28f)) flatBwFgCnt++
                    }
                    if (ry in (ph * 0.04f).toInt()..(ph * 0.30f).toInt() && vpEroded[sIdx] && subChroma[sIdx] > 115f && subLum[sIdx] > 185f && distToBrand[sIdx] > 85f) {
                        yellowTitlePx++
                    }
                }
            }
            // Reject full-width story illustrations with a disconnected bright-yellow upper book title (#03 圣经故事, NOT continuous orange anime hair #06 腾讯动漫!)
            if (yellowTitlePx >= 900 && (fgMaxRx - fgMinRx) >= (pw * 0.65f).toInt() && darkFacialPixels >= 16) {
                var hasHorizTitleGap = false
                for (ry in (ph * 0.24f).toInt()..(ph * 0.36f).toInt()) {
                    var rowYel = 0
                    for (rx in (pw * 0.15f).toInt()..(pw * 0.85f).toInt()) {
                        val sIdx = ry * pw + rx
                        if (distToBrand[sIdx] > 38f) rowYel++
                    }
                    if (rowYel <= 6) { hasHorizTitleGap = true; break }
                }
                if (hasHorizTitleGap) return null
            }
            val erodedActualFg = erode(actualFgMask, pw, ph, 4).count { it }
            val whiteShare = pureWhiteFgCnt.toFloat() / max(1, actualFgCnt).toFloat()
            val flatBwShare = flatBwFgCnt.toFloat() / max(1, actualFgCnt).toFloat()
            // Flat 2D black+white horizontal wordmarks (#05 卡游 "[KA]YOU" maxY=0.54*ph, flatBwShare=0.94!) are NEVER 3D mascots!
            val isFlat2DBwWordmark = actualFgMaxY < (ph * 0.58f).toInt() && flatBwShare > 0.85f
            val rawMascotDetected = !isFlat2DBwWordmark && darkFacialPixels >= 18 &&
                actualFgMaxY >= (ph * 0.56f).toInt() &&
                actualFgCnt >= (subN * 0.08f).toInt() &&
                erodedActualFg >= (actualFgCnt * 0.46f).toInt() &&
                !(whiteShare > 0.88f && darkFacialPixels < 25)
            // Deterministically check raw pixel dark-eye/pastel/cream-fur features below wmGapRow so even after U²-Netp weights update,
            // both campaign-doll isolation (#07 唯品会) AND signature cream-white mascots (#04 一嗨租车 rabbit!) stay 100% deterministic!
            var rawBelowDarkPx = 0
            var rawCreamMascotPx = 0
            var rawBelowPureWhitePx = 0
            if (wmGapRow > 0) {
                for (ry in (wmGapRow + 3) until (ph * 0.74f).toInt()) {
                    for (rx in (pw * 0.18f).toInt()..(pw * 0.82f).toInt()) {
                        val sIdx = ry * pw + rx
                        if (vpSub[sIdx]) {
                            if (ry < (ph * 0.68f).toInt() && subLum[sIdx] < 65f && distToBrand[sIdx] > 55f) rawBelowDarkPx++
                            if (subLum[sIdx] > 202f && subChroma[sIdx] < 65f && distToBrand[sIdx] > 48f) rawCreamMascotPx++
                            if (subLum[sIdx] > 228f && subChroma[sIdx] < 28f && distToBrand[sIdx] > 48f) rawBelowPureWhitePx++
                        }
                    }
                }
            }
            // Keep signature 3D giant pure-white/black brand mascots (#05 京东快递 / #06 京东秒送 Joy dog, #09 赶集招聘 donkey!)
            // while isolating upper wordmarks ONLY above small campaign dolls (#04 一嗨租车 rabbit, #07 唯品会, #12 天虹官方APP)!
            val isSignatureWhiteMascot = if (topPromoCutRy > 0 && wmGapRow >= (ph * 0.50f).toInt()) {
                false
            } else if (wmGapRow > 0) {
                (rawBelowPureWhitePx >= 4200 && rawBelowDarkPx >= 45) || rawBelowDarkPx >= 420
            } else {
                rawMascotDetected && (
                    (whiteShare >= 0.46f && pureWhiteFgCnt >= (subN * 0.075f).toInt()) ||
                        (actualFgCnt >= (subN * 0.14f).toInt() && darkFacialPixels >= 45)
                    )
            }
            isolateUpperWordmarkOnly = wmGapRow > 0 && !isSignatureWhiteMascot && (rawMascotDetected || rawBelowDarkPx >= 14)
            if (isolateUpperWordmarkOnly) {
                hasPre3DMascot = false
            } else if (rawMascotDetected || isSignatureWhiteMascot) {
                hasPre3DMascot = true
                val creamPass = BooleanArray(subN) { sIdx ->
                    val ry = sIdx / pw; val rx = sIdx % pw
                    ry < (ph * 0.78f).toInt() && rx in (pw * 0.15f).toInt()..(pw * 0.85f).toInt() &&
                        vpSub[sIdx] && subLum[sIdx] > 200f && subChroma[sIdx] < 66f && distToBrand[sIdx] > 46f
                }
                val creamSeed = BooleanArray(subN) { sIdx ->
                    creamPass[sIdx] && (sIdx / pw) in (ph * 0.36f).toInt()..(ph * 0.64f).toInt()
                }
                val creamBody = floodFromSeeds(creamPass, creamSeed, pw, ph)
                preCreamBody = creamBody
                val aiPre = BooleanArray(subN) { sIdx ->
                    val ry = sIdx / pw; val rx = sIdx % pw
                    creamBody[sIdx] || (
                        ry < (ph * 0.72f).toInt() &&
                            rx in (pw * 0.14f).toInt()..(pw * 0.86f).toInt() &&
                            vpSub[sIdx] && aiProb[(y0 + ry) * VP + (x0 + rx)] > 0.46f
                        )
                }
                preMascotShield = dilate(aiPre, pw, ph, 3)
            }
        }

        // Compute row-wise horizontal pure-white run-length so thin white logo strokes/V-tips (#54 拼多多 bottom 90° V-point down to y=222)
        // stay protected from banner flooding while wide white promo arches ("11.11" run>=41) are cleanly severed!
        val isPureWhiteSub = BooleanArray(subN) { subLum[it] > 232f && subChroma[it] < 28f }
        val whiteRunLen = IntArray(subN)
        val whiteRunTouchesBorder = BooleanArray(subN)
        for (ry in 0 until ph) {
            val ro = ry * pw
            var rx = 0
            while (rx < pw) {
                if (isPureWhiteSub[ro + rx]) {
                    val st = rx
                    while (rx < pw && isPureWhiteSub[ro + rx]) rx++
                    val len = rx - st
                    val touchesSide = st <= 6 || rx >= pw - 6
                    for (k in st until rx) {
                        whiteRunLen[ro + k] = len
                        whiteRunTouchesBorder[ro + k] = touchesSide
                    }
                } else {
                    rx++
                }
            }
        }
        val maxNarrowRun = max(54, (pw * 0.16f).toInt())
        val narrowCand = BooleanArray(subN) { sIdx ->
            val ry = sIdx / pw
            !hasPre3DMascot && isPureWhiteSub[sIdx] && ry < (ph * 0.84f).toInt() && whiteRunLen[sIdx] < maxNarrowRun
        }
        val sideWhiteSeeds = BooleanArray(subN) { sIdx ->
            val rx = sIdx % pw
            narrowCand[sIdx] && (rx <= 6 || rx >= pw - 7)
        }
        val sideWaveWhite = floodFromSeeds(narrowCand, sideWhiteSeeds, pw, ph)
        val narrowLogoWhite = BooleanArray(subN) { sIdx ->
            val rx = sIdx % pw
            narrowCand[sIdx] && !sideWaveWhite[sIdx] && rx in (pw * 0.10f).toInt()..(pw * 0.90f).toInt()
        }
        val narrowShield = dilateH(narrowLogoWhite, pw, ph, 3)

        // Shield interior pure-white emblem bodies (#11 瑞幸咖啡 white stag head & neck!) that connect upward to [0.06..0.44*ph]
        // without spanning >58% of width or touching the left/right borders or sideWaveWhite arches (#22 蜂鸟众包 white banner arch!)
        val interiorWhitePass = BooleanArray(subN) { sIdx ->
            val ry = sIdx / pw
            !hasPre3DMascot && isPureWhiteSub[sIdx] && !sideWaveWhite[sIdx] && ry < (ph * 0.73f).toInt() &&
                !whiteRunTouchesBorder[sIdx] && whiteRunLen[sIdx] < (pw * 0.58f).toInt()
        }
        val interiorWhiteSeed = BooleanArray(subN) { sIdx ->
            val ry = sIdx / pw; val rx = sIdx % pw
            interiorWhitePass[sIdx] && ry < (ph * 0.44f).toInt() && rx in (pw * 0.08f).toInt()..(pw * 0.92f).toInt()
        }
        val interiorWhiteBody = dilate(floodFromSeeds(interiorWhitePass, interiorWhiteSeed, pw, ph), pw, ph, 2)
        // Strict digital-white stroke connectivity (#12 天虹官方APP, #42 小蚕惠生活 "虫" bottom bar, #46 淘宝 "勹" bottom curve!)
        val strictDigitalWhitePass = BooleanArray(subN) { sIdx ->
            val ry = sIdx / pw; val rx = sIdx % pw
            !hasPre3DMascot && subLum[sIdx] > 235f && subChroma[sIdx] < 18f &&
                ry < (ph * 0.68f).toInt() && rx in 2 until (pw - 2) &&
                (!whiteRunTouchesBorder[sIdx] || whiteRunLen[sIdx] < (pw * 0.28f).toInt()) &&
                whiteRunLen[sIdx] < (pw * 0.56f).toInt()
        }
        val strictDigitalWhiteSeed = BooleanArray(subN) { sIdx ->
            val ry = sIdx / pw; val rx = sIdx % pw
            strictDigitalWhitePass[sIdx] && ry < (ph * 0.44f).toInt() && rx in (pw * 0.08f).toInt()..(pw * 0.92f).toInt()
        }
        val strictDigitalWhiteCore = floodFromSeeds(strictDigitalWhitePass, strictDigitalWhiteSeed, pw, ph)
        val strictDigitalWhiteBody = dilate(strictDigitalWhiteCore, pw, ph, 1)
        val strictDigitalWhiteHaloGuard = dilate(strictDigitalWhiteCore, pw, ph, 3)

        for (ry in 0 until ph) {
            for (rx in 0 until pw) {
                val gIdx = (y0 + ry) * VP + (x0 + rx)
                val sIdx = ry * pw + rx
                val d = distToBrand[sIdx]
                val whiteLogoLimY = if (hasPre3DMascot) (ph * 0.72f).toInt() else (ph * 0.56f).toInt()
                val inLogoZone = (isPureWhiteSub[sIdx] && ry < whiteLogoLimY && rx > (pw * 0.06f).toInt() && rx < (pw * 0.94f).toInt()) ||
                    narrowShield[sIdx] || interiorWhiteBody[sIdx] || strictDigitalWhiteHaloGuard[sIdx]
                val shieldMascot = hasPre3DMascot && preMascotShield[sIdx] && ry < (if (matchBottomPillBanner) (ph * 0.88f).toInt() else (ph * 0.78f).toInt())
                val minFloodD = if (isYellowOrangeToRedBanner && ry >= (ph * 0.70f).toInt()) 28f else 44f
                floodPassable[sIdx] = d > minFloodD && validPlate[gIdx] && !inLogoZone && !shieldMascot
            }
        }

        val seedMask = BooleanArray(subN)
        var shieldMaxRy = 0
        if (hasPre3DMascot) {
            for (sIdx in 0 until subN) if (preMascotShield[sIdx] && (sIdx / pw) > shieldMaxRy) shieldMaxRy = sIdx / pw
        }
        val seedStartRatio = if (hasPre3DMascot) (if (shieldMaxRy >= (ph * 0.66f).toInt()) 0.78f else 0.74f) else 0.48f
        for (i in (validRowList.size * seedStartRatio).toInt() until validRowList.size) {
            val ry = validRowList[i]
            val gy = y0 + ry
            var fx = -1; var lx = -1
            for (rx in 0 until pw) {
                if (validPlate[gy * VP + x0 + rx]) {
                    if (fx == -1) fx = rx
                    lx = rx
                }
            }
            if (fx != -1 && lx - fx >= 12) {
                for (k in 0..3) {
                    val lxIdx = min(pw - 1, fx + k)
                    val rxIdx = max(0, lx - k)
                    val lc = px[gy * VP + x0 + lxIdx]
                    val rc = px[gy * VP + x0 + rxIdx]
                    val allowL = ry >= (ph * 0.72f).toInt() || (distToBrand[ry * pw + lxIdx] > 56f && pdist(Color.red(lc).toFloat(), Color.green(lc).toFloat(), Color.blue(lc).toFloat(), bcR, bcG, bcB) < 88f)
                    val allowR = ry >= (ph * 0.72f).toInt() || (distToBrand[ry * pw + rxIdx] > 56f && pdist(Color.red(rc).toFloat(), Color.green(rc).toFloat(), Color.blue(rc).toFloat(), bcR, bcG, bcB) < 88f)
                    if (allowL) seedMask[ry * pw + lxIdx] = true
                    if (allowR) seedMask[ry * pw + rxIdx] = true
                }
            }
        }
        for (i in max(0, validRowList.size - 8) until validRowList.size) {
            val ry = validRowList[i]
            for (rx in 0 until pw) if (validPlate[(y0 + ry) * VP + x0 + rx]) seedMask[ry * pw + rx] = true
        }

        val bannerConn = floodFromSeeds(floodPassable, seedMask, pw, ph)
        val searchTop = if (matchBottomPillBanner) {
            (ph * 0.82f).toInt()
        } else if (hasPre3DMascot) {
            if (shieldMaxRy >= (ph * 0.66f).toInt()) max((ph * 0.63f).toInt(), min((ph * 0.74f).toInt(), shieldMaxRy - 2)) else (ph * 0.63f).toInt()
        } else (ph * 0.45f).toInt()
        val rawCut = IntArray(pw) { -1 }
        var validCols = 0
        for (rx in 0 until pw) {
            for (ry in searchTop until ph) {
                if (bannerConn[ry * pw + rx]) {
                    rawCut[rx] = ry
                    validCols++
                    break
                }
            }
        }
        if (validCols < pw * 0.25f) return null

        val interpCut = IntArray(pw)
        var lastValid = ph
        for (rx in 0 until pw) if (rawCut[rx] != -1) { lastValid = rawCut[rx]; break }
        for (rx in 0 until pw) {
            if (rawCut[rx] != -1) lastValid = rawCut[rx]
            interpCut[rx] = lastValid
        }
        val win = max(7, pw / 14)
        val yCutRawMed = IntArray(pw)
        val yCut = IntArray(pw)
        for (rx in 0 until pw) {
            val vals = ArrayList<Float>(win)
            for (dx in -(win / 2)..(win / 2)) vals.add(interpCut[(rx + dx).coerceIn(0, pw - 1)].toFloat())
            val m = medianFloat(vals).toInt()
            yCutRawMed[rx] = m.coerceIn(searchTop, ph)
            yCut[rx] = (m - 5).coerceIn(searchTop, ph)
        }
        val medCut = medianFloat(yCut.map { it.toFloat() })
        if (medCut < ph * 0.59f) return null
        // Guard against solid blank geometric/cloud foreground shapes (#26 微信读书 bottom white book pages, #22 飞常准 pure-white cloud sea!)
        // that have ZERO promotional text strokes inside the bottom band!
        run {
            var bannerStepEdges = 0
            val edgeColsHit = BooleanArray(pw)
            var botNonBgCnt = 0; var botPureWhiteCnt = 0; var botVividPromoCnt = 0
            val chkY0 = (medCut.toInt() + 4).coerceIn(0, ph - 1)
            val chkY1 = (ph - 6).coerceAtLeast(chkY0)
            for (ry in chkY0..chkY1) {
                val gy = y0 + ry
                for (rx in 16 until (pw - 16)) {
                    val sIdx = ry * pw + rx
                    if (!vpSub[sIdx]) continue
                    if (distToBrand[sIdx] > 38f) {
                        botNonBgCnt++
                        if (subLum[sIdx] > 240f && subChroma[sIdx] < 16f) botPureWhiteCnt++
                        if (subChroma[sIdx] > 95f) botVividPromoCnt++
                    }
                    if (rx in 20 until (pw - 20)) {
                        val c0 = px[gy * VP + x0 + rx]
                        val c1 = px[gy * VP + x0 + rx - 2]
                        if (pdist(
                                Color.red(c0).toFloat(), Color.green(c0).toFloat(), Color.blue(c0).toFloat(),
                                Color.red(c1).toFloat(), Color.green(c1).toFloat(), Color.blue(c1).toFloat(),
                            ) > 35f
                        ) {
                            bannerStepEdges++
                            edgeColsHit[rx] = true
                        }
                    }
                }
            }
            val minReqEdges = if (medCut > ph * 0.80f) 75 else 210
            // True horizontal promo text spans >= 28 distinct X-columns (rejects #14 同花顺期货通's single vertical/diagonal mountain crease!)
            if (bannerStepEdges < minReqEdges || edgeColsHit.count { it } < 28) return null
            if (botNonBgCnt >= 2500 && botPureWhiteCnt >= botNonBgCnt * 0.92f && botVividPromoCnt < 30) return null
            // Verify a genuine horizontal banner boundary across yCutRawMed (rejects bottom-bleed 3D portraits like 小豆 where hair/forehead/sky pass seamlessly across yCut!)
            var vBoundTot = 0; var vBoundHits = 0
            for (rx in (pw * 0.14f).toInt() until (pw * 0.86f).toInt()) {
                val yc = yCutRawMed[rx]
                val ya = (yc - 7).coerceIn(0, ph - 1)
                val yb = (yc + 9).coerceIn(0, ph - 1)
                if (!vpSub[ya * pw + rx] || !vpSub[yb * pw + rx]) continue
                vBoundTot++
                val ca = px[(y0 + ya) * VP + (x0 + rx)]
                val cb = px[(y0 + yb) * VP + (x0 + rx)]
                if (pdist(
                        Color.red(ca).toFloat(), Color.green(ca).toFloat(), Color.blue(ca).toFloat(),
                        Color.red(cb).toFloat(), Color.green(cb).toFloat(), Color.blue(cb).toFloat(),
                    ) > 28f
                ) {
                    vBoundHits++
                }
            }
            if (vBoundTot >= 60 && vBoundHits < (vBoundTot * 0.28f).toInt()) return null
        }
        if (isolateUpperWordmarkOnly && wmGapRow > 0) {
            for (rx in 0 until pw) {
                yCut[rx] = min(yCut[rx], wmGapRow)
                yCutRawMed[rx] = min(yCutRawMed[rx], wmGapRow)
            }
        } else if (!hasPre3DMascot) {
            // Exact 3-layer sandwich detector (BrandBg -> White Border Arch -> Contrasting Promo Banner) for curved/flat white-rimmed banners (#22 蜂鸟众包 "城市骑士"!)
            val ryProbe = (ph * 0.55f).toInt()
            val firstRimRy = IntArray(pw) { -1 }
            var bgProbeCols = 0
            var sandwichCols = 0
            for (rx in 4 until (pw - 4)) {
                var bgAnchorRy = -1
                val pIdx0 = ryProbe * pw + rx
                val pc0 = px[(y0 + ryProbe) * VP + (x0 + rx)]
                val pr0 = Color.red(pc0).toFloat(); val pg0 = Color.green(pc0).toFloat(); val pb0 = Color.blue(pc0).toFloat()
                if (distToBrand[pIdx0] < 40f || pdist(pr0, pg0, pb0, urR, urG, urB) < 38f) {
                    bgAnchorRy = ryProbe
                } else {
                    // When an upper wordmark stroke (#46 淘宝 "勹" bottom curve at y=188..225!) crosses ryProbe,
                    // find the genuine clean brand-background gap below that stroke before the concave U-banner begins!
                    var bgRun = 0
                    for (ry in (ryProbe + 2) until (ph - 16)) {
                        val sI = ry * pw + rx
                        val cc = px[(y0 + ry) * VP + (x0 + rx)]
                        if (distToBrand[sI] < 36f || pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), urR, urG, urB) < 36f) {
                            bgRun++
                            if (bgRun >= 4) { bgAnchorRy = ry - 2; break }
                        } else {
                            bgRun = 0
                        }
                    }
                }
                if (bgAnchorRy == -1) continue
                bgProbeCols++
                var scanAnchorRy = bgAnchorRy
                var hitRy = -1
                repeat(3) {
                    val ac = px[(y0 + scanAnchorRy) * VP + (x0 + rx)]
                    val pr = Color.red(ac).toFloat(); val pg = Color.green(ac).toFloat(); val pb = Color.blue(ac).toFloat()
                    var candHit = -1
                    for (ry in (scanAnchorRy + 2) until (ph - 10)) {
                        val cHere = px[(y0 + ry) * VP + (x0 + rx)]
                        val rH = Color.red(cHere).toFloat(); val gH = Color.green(cHere).toFloat(); val bH = Color.blue(cHere).toFloat()
                        if (pdist(rH, gH, bH, pr, pg, pb) > 36f) {
                            candHit = ry
                            break
                        }
                    }
                    if (candHit == -1) {
                        hitRy = -1
                        return@repeat
                    }
                    // If candHit is an upper white character stroke (#46 淘宝 "勹" inward bottom hook "勾" at ry=204..231!)
                    // either connected via strictDigitalWhiteBody or followed by another clean BrandBg gap before yCutRawMed,
                    // advance scanAnchorRy below the character stroke instead of slicing a vertical slit through the hook!
                    val hitInUpperLogoStroke = strictDigitalWhiteBody[candHit * pw + rx] ||
                        strictDigitalWhiteBody[min(ph - 1, candHit + 1) * pw + rx]
                    var lowerBgAnchor = -1
                    var strokeTouchesBannerWithoutGap = false
                    if (hitInUpperLogoStroke || subLum[candHit * pw + rx] > 210f || subLum[min(ph - 1, candHit + 2) * pw + rx] > 224f) {
                        var bgRun2 = 0
                        val minReqBgRun = if (hitInUpperLogoStroke) 1 else 4
                        val searchLim = min(ph - 14, yCutRawMed[rx] + 4)
                        var scanStartRy = candHit + 2
                        if (hitInUpperLogoStroke) {
                            while (scanStartRy < searchLim && strictDigitalWhiteBody[scanStartRy * pw + rx]) {
                                scanStartRy++
                            }
                        }
                        for (ry2 in scanStartRy until searchLim) {
                            val sI2 = ry2 * pw + rx
                            val cc2 = px[(y0 + ry2) * VP + (x0 + rx)]
                            val r2 = Color.red(cc2).toFloat(); val g2 = Color.green(cc2).toFloat(); val b2 = Color.blue(cc2).toFloat()
                            val isBrand = (distToBrand[sI2] < 38f || pdist(r2, g2, b2, urR, urG, urB) < 38f) &&
                                pdist(r2, g2, b2, bcR, bcG, bcB) > 62f
                            if (isBrand) {
                                bgRun2++
                                if (bgRun2 >= minReqBgRun) {
                                    lowerBgAnchor = (ry2 - (minReqBgRun / 2)).coerceAtLeast(candHit + 1)
                                    break
                                }
                            } else {
                                bgRun2 = 0
                            }
                        }
                        if (hitInUpperLogoStroke && lowerBgAnchor == -1) {
                            strokeTouchesBannerWithoutGap = true
                        }
                    }
                    if (lowerBgAnchor != -1 && lowerBgAnchor > scanAnchorRy + 2) {
                        scanAnchorRy = lowerBgAnchor
                    } else if (strokeTouchesBannerWithoutGap) {
                        // Never anchor firstRimRy on top of a verified upper character stroke; let surrounding columns interpolate!
                        hitRy = -1
                        return@repeat
                    } else {
                        hitRy = candHit
                        return@repeat
                    }
                }
                if (hitRy != -1) {
                    var hasWhiteRim = false; var hasBannerBelow = false
                    for (ry in hitRy..min(ph - 4, hitRy + 16)) {
                        if (subLum[ry * pw + rx] > 205f && subChroma[ry * pw + rx] < 44f) hasWhiteRim = true
                    }
                    for (ry in (hitRy + 3)..min(ph - 2, hitRy + 26)) {
                        val cB = px[(y0 + ry) * VP + (x0 + rx)]
                        if (pdist(Color.red(cB).toFloat(), Color.green(cB).toFloat(), Color.blue(cB).toFloat(), bcR, bcG, bcB) < 68f) {
                            hasBannerBelow = true; break
                        }
                    }
                    if (hasWhiteRim && hasBannerBelow) {
                        firstRimRy[rx] = hitRy
                        sandwichCols++
                    }
                }
            }
            if (bgProbeCols >= (pw * 0.45f).toInt() && sandwichCols >= bgProbeCols * 0.62f) {
                // Linearly interpolate firstRimRy across interior logo columns (e.g. hummingbird torso at x=88..166)
                var prevX = -1; var prevY = -1
                for (rx in 0 until pw) {
                    if (firstRimRy[rx] != -1) {
                        if (prevX == -1) {
                            for (k in 0 until rx) firstRimRy[k] = firstRimRy[rx]
                        } else if (rx > prevX + 1) {
                            for (k in (prevX + 1) until rx) {
                                val t = (k - prevX).toFloat() / (rx - prevX).toFloat()
                                firstRimRy[k] = (prevY + t * (firstRimRy[rx] - prevY)).roundToInt()
                            }
                        }
                        prevX = rx; prevY = firstRimRy[rx]
                    }
                }
                if (prevX != -1) {
                    for (k in (prevX + 1) until pw) firstRimRy[k] = prevY
                }
                // Horizontal median filter (win=19) to reject any narrow 1-4px upward spikes into character hooks/descenders
                val rimWinHalf = max(8, pw / 36)
                val smoothedRimRy = IntArray(pw) { rx ->
                    val winVals = ArrayList<Float>(rimWinHalf * 2 + 1)
                    for (dx in -rimWinHalf..rimWinHalf) {
                        winVals.add(firstRimRy[(rx + dx).coerceIn(0, pw - 1)].toFloat())
                    }
                    medianFloat(winVals).roundToInt()
                }
                for (rx in 0 until pw) {
                    val cleanArchCut = (smoothedRimRy[rx] - 2).coerceAtLeast(ryProbe)
                    yCut[rx] = min(yCut[rx], cleanArchCut)
                    yCutRawMed[rx] = min(yCutRawMed[rx], cleanArchCut)
                    val whiteBleedsPastBanner = strictDigitalWhiteCore[min(ph - 1, cleanArchCut + 3) * pw + rx]
                    for (ry in cleanArchCut until ph) {
                        val sIdx = ry * pw + rx
                        if (whiteBleedsPastBanner) {
                            strictDigitalWhiteBody[sIdx] = false
                        }
                        narrowLogoWhite[sIdx] = false
                        interiorWhiteBody[sIdx] = false
                    }
                }
            }
        }

        val is3DMascotAboveBanner = hasPre3DMascot

        val upperDists = ArrayList<Float>()
        for (ry in 0 until ph) {
            for (rx in 0 until pw) {
                val sIdx = ry * pw + rx
                if (ry < yCut[rx] && vpEroded[sIdx]) upperDists.add(distToBrand[sIdx])
            }
        }
        if (upperDists.size < 100) return null
        upperDists.sort()
        val p98 = upperDists[(upperDists.size * 0.98f).toInt().coerceAtMost(upperDists.size - 1)]
        if (p98 < 32f && !is3DMascotAboveBanner) return null

        val low = max(25f, p98 * 0.22f)
        val high = max(low + 18f, p98 * 0.58f)

        val fgMask342 = BooleanArray(VP_N)
        val rawLogoAlpha342 = FloatArray(VP_N)

        var extractedCrispWhiteOnly = false
        val accentStrokeAlpha = FloatArray(subN)
        var keptAccentMedR = 255f
        var keptAccentMedG = 226f
        var keptAccentMedB = 0f
        if (is3DMascotAboveBanner && aiProb != null) {
            // Sample pure top-corner sky/plate color so mid-height wide headwear (#38 green cabbage crown!) is never absorbed into brandBg!
            val cornerRs = ArrayList<Float>(); val cornerGs = ArrayList<Float>(); val cornerBs = ArrayList<Float>()
            for (ry in 2..min(ph - 1, 14)) {
                for (rx in 2..min(pw - 1, 14)) {
                    if (vpSub[ry * pw + rx]) {
                        val c = px[(y0 + ry) * VP + (x0 + rx)]
                        cornerRs.add(Color.red(c).toFloat()); cornerGs.add(Color.green(c).toFloat()); cornerBs.add(Color.blue(c).toFloat())
                    }
                }
                for (rx in max(0, pw - 15)..max(0, pw - 3)) {
                    if (vpSub[ry * pw + rx]) {
                        val c = px[(y0 + ry) * VP + (x0 + rx)]
                        cornerRs.add(Color.red(c).toFloat()); cornerGs.add(Color.green(c).toFloat()); cornerBs.add(Color.blue(c).toFloat())
                    }
                }
            }
            val cBrR = if (cornerRs.isNotEmpty()) medianFloat(cornerRs) else topR
            val cBrG = if (cornerGs.isNotEmpty()) medianFloat(cornerGs) else topG
            val cBrB = if (cornerBs.isNotEmpty()) medianFloat(cornerBs) else topB

            val cDom = domCh(cBrR, cBrG, cBrB)
            val brandBgPass = BooleanArray(subN) { sIdx ->
                val ry = sIdx / pw; val rx = sIdx % pw
                val gIdx = (y0 + ry) * VP + (x0 + rx)
                val c = px[gIdx]
                val pr = Color.red(c).toFloat(); val pg = Color.green(c).toFloat(); val pb = Color.blue(c).toFloat()
                val dCorner = pdist(pr, pg, pb, cBrR, cBrG, cBrB)
                val dThresh = if (aiProb[gIdx] > 0.35f) 12f else 22f
                val gradBrandOk = distToBrand[sIdx] < 24f && (aiProb[gIdx] < 0.35f || (dCorner < 56f && subChroma[sIdx] > 95f && ry <= (ph * 0.20f).toInt()))
                val sameHueBgRay = !preMascotShield[sIdx] && domCh(pr, pg, pb) == cDom && dCorner < 52f && subChroma[sIdx] > 85f && subLum[sIdx] < 218f && ry < (ph * 0.56f).toInt()
                val flatBrandPocket = !preMascotShield[sIdx] && (
                    (dCorner < 24f && distToBrand[sIdx] < 22f && subChroma[sIdx] > 95f && subLum[sIdx] < 205f) ||
                        (domCh(pr, pg, pb) == cDom && dCorner < 54f && subChroma[sIdx] > 165f && subLum[sIdx] < 205f)
                    )
                val salientBodyProtected = !sameHueBgRay && !flatBrandPocket && ((aiProb[gIdx] > 0.28f && ry > (ph * 0.16f).toInt()) || preMascotShield[sIdx])
                (!salientBodyProtected && (dCorner < dThresh || gradBrandOk || sameHueBgRay || flatBrandPocket)) &&
                    !(subLum[sIdx] > 202f && subChroma[sIdx] < 65f && distToBrand[sIdx] > 46f)
            }
            val topSideSeeds = BooleanArray(subN) { sIdx ->
                val ry = sIdx / pw; val rx = sIdx % pw
                val gIdx = (y0 + ry) * VP + (x0 + rx)
                ry < yCut[rx] && !preMascotShield[sIdx] && (
                    (ry <= 3 && aiProb[gIdx] < 0.45f) ||
                        ((rx <= 4 || rx >= pw - 5) && ry < yCut[rx] - 3 && (distToBrand[sIdx] < 30f || aiProb[gIdx] < 0.35f))
                    )
            }
            val extBrand = floodFromSeeds(brandBgPass, topSideSeeds, pw, ph)
            val nonBrandAbove = BooleanArray(subN) { sIdx ->
                val ry = sIdx / pw; val rx = sIdx % pw
                ry < yCut[rx] && vpSub[sIdx] && !extBrand[sIdx]
            }
            // Keep the main connected mascot component reaching into the lower mascot zone (ry >= 0.45*ph) so upper title characters ("嗨" in #04 一嗨租车!) NEVER steal mainNbCid!
            val (nbLbl, nbNum, nbCnt) = labelComponents(nonBrandAbove, pw, ph)
            val nbMaxY = IntArray(nbNum + 1)
            for (sIdx in 0 until subN) {
                val c = nbLbl[sIdx]
                if (c > 0 && (sIdx / pw) > nbMaxY[c]) nbMaxY[c] = sIdx / pw
            }
            var mainNbCid = 0
            for (c in 1..nbNum) {
                if (nbMaxY[c] >= (ph * 0.45f).toInt() && nbCnt[c] > (if (mainNbCid == 0) 0 else nbCnt[mainNbCid])) mainNbCid = c
            }
            if (mainNbCid == 0) {
                for (c in 1..nbNum) if (nbCnt[c] > (if (mainNbCid == 0) 0 else nbCnt[mainNbCid])) mainNbCid = c
            }

            val mainNear10 = if (mainNbCid > 0) dilate(BooleanArray(subN) { nbLbl[it] == mainNbCid }, pw, ph, 10) else BooleanArray(subN)
            val keepMascotWing = BooleanArray(nbNum + 1)
            if (mainNbCid > 0) {
                keepMascotWing[mainNbCid] = true
                for (c in 1..nbNum) {
                    if (c == mainNbCid || nbCnt[c] < 150 || nbMaxY[c] > (ph * 0.54f).toInt()) continue
                    var nearMain = false; var salWingPx = 0
                    for (sIdx in 0 until subN) if (nbLbl[sIdx] == c) {
                        if (mainNear10[sIdx]) nearMain = true
                        if (aiProb[(y0 + sIdx / pw) * VP + (x0 + sIdx % pw)] > 0.42f) salWingPx++
                    }
                    if (nearMain && salWingPx >= nbCnt[c] * 0.45f) keepMascotWing[c] = true
                }
            }
            var nbPureWhiteCnt = 0; var nbTotCnt = 0
            for (sIdx in 0 until subN) if (mainNbCid > 0 && keepMascotWing[nbLbl[sIdx]]) {
                nbTotCnt++
                if (subLum[sIdx] > 226f && subChroma[sIdx] < 30f) nbPureWhiteCnt++
            }
            val isDominantlyWhiteMascot = nbTotCnt >= 800 && nbPureWhiteCnt >= nbTotCnt * 0.65f
            for (ry in 0 until ph) {
                if (topPromoCutRy > 0 && ry <= topPromoCutRy) continue
                for (rx in 0 until pw) {
                    val sIdx = ry * pw + rx
                    if (ry >= yCut[rx] || !vpSub[sIdx]) continue
                    // Shave curved colored banner border clinging under pure-white mascots (#06 京东秒送 gold banner rim!)
                    // AND right-margin cyan banner splash clinging to anime hair (#06 腾讯动漫!)
                    if (isDominantlyWhiteMascot && ry >= yCut[rx] - 9 && subChroma[sIdx] > 52f && subLum[sIdx] < 224f) continue
                    if (rx >= (pw * 0.78f).toInt() && ry >= medCut.toInt() - 28) {
                        val gc = px[(y0 + ry) * VP + (x0 + rx)]
                        if (Color.blue(gc) > Color.red(gc) + 55 && domCh(cBrR, cBrG, cBrB) != 1 && subChroma[sIdx] > 75f) continue
                    }
                    val gIdx = (y0 + ry) * VP + (x0 + rx)
                    val isMainMascot = mainNbCid > 0 && keepMascotWing[nbLbl[sIdx]]
                    // Also keep crisp floating flashcards above puppy mascots (#03 帮帮识字 "识/字" cards!)
                    val isUpperBrandTitle = ry < (ph * 0.35f).toInt() &&
                        rx in (pw * 0.06f).toInt()..(pw * 0.94f).toInt() &&
                        vpEroded[sIdx] &&
                        ((subLum[sIdx] > 234f && subChroma[sIdx] < 24f && distToBrand[sIdx] > 52f) ||
                            (matchWhiteSnowPromoBanner && aiProb[gIdx] > 0.45f && distToBrand[sIdx] > 38f))
                    if (isMainMascot || isUpperBrandTitle) {
                        fgMask342[gIdx] = true
                        rawLogoAlpha342[gIdx] = 255f
                    }
                }
            }
        } else {
            val borderTagSeed = BooleanArray(subN) { sIdx ->
                val ry = sIdx / pw; val rx = sIdx % pw
                val gIdx = (y0 + ry) * VP + (x0 + rx)
                ry < yCut[rx] && (rx <= 3 || rx >= pw - 4 || ry <= 2) &&
                    distToBrand[sIdx] > 38f &&
                    !(subLum[sIdx] > 238f && subChroma[sIdx] < 18f) &&
                    (aiProb == null || aiProb[gIdx] < 0.25f)
            }
            val borderTagPass = BooleanArray(subN) { sIdx ->
                val ry = sIdx / pw; val rx = sIdx % pw
                val isPrimaryDarkWordmarkBox = subLum[sIdx] < 72f && subChroma[sIdx] < 36f && ry in (ph * 0.22f).toInt()..(ph * 0.66f).toInt()
                ry < yCut[rx] && (rx < pw * 0.24f || rx > pw * 0.76f) && distToBrand[sIdx] > 34f &&
                    !(subLum[sIdx] > 240f && subChroma[sIdx] < 16f) && !isPrimaryDarkWordmarkBox
            }
            val cornerTagConn = floodFromSeeds(borderTagPass, borderTagSeed, pw, ph)

            // When the upper zone holds a crisp pure-white logo on a vivid brand plate (#54 拼多多, 淘宝, 淘宝闪购, 云闪付, 小蚕惠生活),
            // extract pure white strokes directly so multi-shade colored diamond facets/rays never leak in as muddy gray triangles!
            var pureWhiteUpCnt = 0; var darkUpCnt = 0; var otherColorUpCnt = 0
            for (ry in 0 until ph) {
                val tChk = (ry.toFloat() / max(1f, ph * 0.42f)).coerceIn(0f, 1.35f)
                val grChk = topR + (midR - topR) * tChk
                val ggChk = topG + (midG - topG) * tChk
                val gbChk = topB + (midB - topB) * tChk
                val bgMinChk = minOf(grChk, ggChk, gbChk)
                for (rx in 0 until pw) {
                    val sIdx = ry * pw + rx
                    if (ry < yCut[rx] && vpEroded[sIdx] && !cornerTagConn[sIdx]) {
                        val isPureW = subLum[sIdx] > 224f && subChroma[sIdx] < 30f
                        if (isPureW) {
                            pureWhiteUpCnt++
                        } else if (distToBrand[sIdx] > 42f && ry < yCut[rx] - 4) {
                            // Exclude linear [Brand -> White] anti-aliasing border pixels (#07 淘宝闪购 orange-white AA edges!)
                            val gc = px[(y0 + ry) * VP + (x0 + rx)]
                            val pr = Color.red(gc).toFloat(); val pg = Color.green(gc).toFloat(); val pb = Color.blue(gc).toFloat()
                            val tw = ((minOf(pr, pg, pb) - bgMinChk) / max(35f, 255f - bgMinChk)).coerceIn(0f, 1f)
                            val enw = pdist(pr, pg, pb, (1f - tw) * grChk + tw * 255f, (1f - tw) * ggChk + tw * 255f, (1f - tw) * gbChk + tw * 255f)
                            if (enw > 46f) otherColorUpCnt++
                        }
                        if (subLum[sIdx] < 70f && distToBrand[sIdx] > 45f) darkUpCnt++
                    }
                }
            }
            val brandChr = maxOf(brandR, brandG, brandB) - minOf(brandR, brandG, brandB)
            // Never collapse multi-color or dual-layer pastel emblems (#06 达美乐 red+blue domino, #26 微信读书 sky-blue + white bubbles!) to pure-white-only!
            val useCrispWhiteOnly = isolateUpperWordmarkOnly ||
                (pureWhiteUpCnt >= 180 && darkUpCnt < 25 && brandChr > 80f && otherColorUpCnt < max(260, (pureWhiteUpCnt * 0.14f).toInt()))
            extractedCrispWhiteOnly = useCrispWhiteOnly

            // Preserve compact vivid accent strokes inside a white wordmark (e.g. #57 淘宝's bright yellow top-left dot of "淘"!)
            // while still rejecting background diamond facets (#54 拼多多) and tiny halftone dots!
            if (useCrispWhiteOnly) {
                val eNonWhite = FloatArray(subN)
                val accCore = BooleanArray(subN)
                val maxAccY = (ph * 0.56f).toInt()
                for (ry in 0 until ph) {
                    val t = (ry.toFloat() / max(1f, ph * 0.42f)).coerceIn(0f, 1.35f)
                    val gr = topR + (midR - topR) * t
                    val gg = topG + (midG - topG) * t
                    val gb = topB + (midB - topB) * t
                    val bgMin = minOf(gr, gg, gb)
                    for (rx in 0 until pw) {
                        val sIdx = ry * pw + rx
                        if (!vpSub[sIdx]) continue
                        val c = px[(y0 + ry) * VP + (x0 + rx)]
                        val pr = Color.red(c).toFloat(); val pg = Color.green(c).toFloat(); val pb = Color.blue(c).toFloat()
                        val tw = ((minOf(pr, pg, pb) - bgMin) / max(35f, 255f - bgMin)).coerceIn(0f, 1f)
                        val predR = (1f - tw) * gr + tw * 255f
                        val predG = (1f - tw) * gg + tw * 255f
                        val predB = (1f - tw) * gb + tw * 255f
                        val enw = pdist(pr, pg, pb, predR, predG, predB)
                        eNonWhite[sIdx] = enw
                        if (ry < min(yCut[rx] - 3, maxAccY) && vpEroded[sIdx] && !cornerTagConn[sIdx] && enw > 68f) {
                            accCore[sIdx] = true
                        }
                    }
                }
                val (accLbl, accNum, accCnt) = labelComponents(accCore, pw, ph)
                if (accNum > 0) {
                    // Measure pure-white primary wordmark horizontal box so peripheral winter snowflakes (#12 天虹 icy snowflake left of "天"!) are rejected!
                    var wBoxMinX = pw; var wBoxMaxX = -1
                    for (sIdx in 0 until subN) {
                        if (ryFromS(sIdx, pw) < yCut[sIdx % pw] && subLum[sIdx] > 244f && subChroma[sIdx] < 12f) {
                            val rx = sIdx % pw
                            if (rx < wBoxMinX) wBoxMinX = rx
                            if (rx > wBoxMaxX) wBoxMaxX = rx
                        }
                    }
                    val brandPlateLum = 0.299f * brandR + 0.587f * brandG + 0.114f * brandB
                    val keepCid = BooleanArray(accNum + 1)
                    var anyKept = false
                    val keptRs = ArrayList<Float>(); val keptGs = ArrayList<Float>(); val keptBs = ArrayList<Float>()
                    for (cid in 1..accNum) {
                        if (accCnt[cid] !in 45..2500) continue
                        var ax0 = pw; var ax1 = -1; var ay0 = ph
                        val accChrs = ArrayList<Float>()
                        val accLums = ArrayList<Float>()
                        for (sIdx in 0 until subN) {
                            if (accLbl[sIdx] == cid) {
                                val ry = sIdx / pw; val rx = sIdx % pw
                                if (rx < ax0) ax0 = rx; if (rx > ax1) ax1 = rx; if (ry < ay0) ay0 = ry
                                accChrs.add(subChroma[sIdx])
                                accLums.add(subLum[sIdx])
                            }
                        }
                        val medAccChr = if (accChrs.isNotEmpty()) medianFloat(accChrs) else 0f
                        val medAccLum = if (accLums.isNotEmpty()) medianFloat(accLums) else 0f
                        val insideWordmarkBox = wBoxMaxX < wBoxMinX || (ax0 >= wBoxMinX - 26 && ax1 <= wBoxMaxX + 26)
                        // Require bright vivid accent (medAccLum >= 175 && > brandPlateLum + 16, e.g. #46 淘宝 yellow dot lum=209),
                        // rejecting dark/muddy shadows inside enclosed character holes (#42 小蚕惠生活 "虫" holes!)
                        if (ax0 > 6 && ax1 < pw - 7 && ay0 > 4 && insideWordmarkBox &&
                            medAccChr >= 85f && medAccLum >= 175f && medAccLum >= brandPlateLum + 16f
                        ) {
                            keepCid[cid] = true; anyKept = true
                            for (sIdx in 0 until subN) if (accLbl[sIdx] == cid) {
                                val cc = px[(y0 + sIdx / pw) * VP + (x0 + sIdx % pw)]
                                keptRs.add(Color.red(cc).toFloat())
                                keptGs.add(Color.green(cc).toFloat())
                                keptBs.add(Color.blue(cc).toFloat())
                            }
                        }
                    }
                    if (anyKept) {
                        if (keptRs.isNotEmpty()) {
                            keptAccentMedR = medianFloat(keptRs)
                            keptAccentMedG = medianFloat(keptGs)
                            keptAccentMedB = medianFloat(keptBs)
                        }
                        val keptSeed = BooleanArray(subN) { keepCid[accLbl[it]] }
                        val seedGuard = dilate(keptSeed, pw, ph, 3)
                        val accRaw = BooleanArray(subN) { seedGuard[it] && eNonWhite[it] > 42f }
                        val accFilled = fillHoles(erode(dilate(accRaw, pw, ph, 1), pw, ph, 1), pw, ph)
                        val accPhi = gaussianBlurFloat(FloatArray(subN) { if (accFilled[it]) 1f else 0f }, pw, ph, r = 2, passes = 3)
                        val accSmooth = levelSetSmoothAlpha(accPhi, pw, ph, thresh = 0.50f, aaHalfWidth = 0.65f)
                        for (sIdx in 0 until subN) {
                            accentStrokeAlpha[sIdx] = accSmooth[sIdx] * 255f
                        }
                    }
                }
            }

            // When isolating a pure-white upper brand wordmark above a 3D doll/mascot promo (#12 天虹官方APP),
            // clamp strictly at the flat pure-white baseline row so warm-cream doll bonnets right under "虹" never leak in!
            var flatPureWhiteBaseRy = ph
            if (isolateUpperWordmarkOnly && wmGapRow <= 0 && useCrispWhiteOnly) {
                val rowPureW = IntArray(ph)
                var peakPureW = 0
                for (ry in 0 until ph) {
                    var cntW = 0
                    for (rx in 0 until pw) {
                        val sIdx = ry * pw + rx
                        if (ry < yCut[rx] && vpEroded[sIdx] && subLum[sIdx] > 245f && subChroma[sIdx] < 9f) cntW++
                    }
                    rowPureW[ry] = cntW
                    if (cntW > peakPureW) peakPureW = cntW
                }
                if (peakPureW >= 40) {
                    var lastStrongRy = -1
                    for (ry in 0 until ph) {
                        if (rowPureW[ry] >= (peakPureW * 0.32f).toInt()) lastStrongRy = ry
                    }
                    if (lastStrongRy in 24 until (ph - 4) && rowPureW[(lastStrongRy + 3).coerceAtMost(ph - 1)] <= (peakPureW * 0.08f).toInt()) {
                        flatPureWhiteBaseRy = lastStrongRy + 1
                    }
                }
            }

            for (ry in 0 until ph) {
                if (topPromoCutRy > 0 && ry <= topPromoCutRy) continue
                if (ry > flatPureWhiteBaseRy) continue
                val t = (ry.toFloat() / max(1f, ph * 0.42f)).coerceIn(0f, 1.35f)
                val gr = topR + (midR - topR) * t
                val gg = topG + (midG - topG) * t
                val gb = topB + (midB - topB) * t
                val bgMin = minOf(gr, gg, gb)
                val bgLum = 0.299f * gr + 0.587f * gg + 0.114f * gb
                for (rx in 0 until pw) {
                    val sIdx = ry * pw + rx
                    val aboveCut = (ry < yCut[rx]) || strictDigitalWhiteBody[sIdx] || (useCrispWhiteOnly && narrowLogoWhite[sIdx] && ry < yCutRawMed[rx])
                    if (aboveCut && vpEroded[sIdx] && !cornerTagConn[sIdx]) {
                        val gIdx = (y0 + ry) * VP + (x0 + rx)
                        val c = px[gIdx]
                        val pxMin = minOf(Color.red(c), Color.green(c), Color.blue(c)).toFloat()
                        val tWhite = ((pxMin - bgMin) / max(35f, 255f - bgMin)).coerceIn(0f, 1f)
                        val offWhiteBonnetGuard = isolateUpperWordmarkOnly && ry >= flatPureWhiteBaseRy - 12 && subChroma[sIdx] > 11f
                        val wb = if (!offWhiteBonnetGuard && subLum[sIdx] > bgLum + 12f) ((tWhite - 0.06f) / 0.50f).coerceIn(0f, 1f) * 255f else 0f
                        val a = if (useCrispWhiteOnly) {
                            max(wb, accentStrokeAlpha[sIdx])
                        } else {
                            val da = ((distToBrand[sIdx] - low) / (high - low)).coerceIn(0f, 1f) * 255f
                            max(da, wb)
                        }
                        if (a > 12f) {
                            rawLogoAlpha342[gIdx] = a
                            if (a > 54f) fgMask342[gIdx] = true
                        }
                    }
                }
            }
        }

        var (cleanBin, extraTags) = pruneClutterComponents(fgMask342, VP, VP)
        // Strip tiny orphan curved-ribbon wing tips left along the outer side borders near medCut (#21 多点 "11.11" curved wing slivers!)
        run {
            val (wLbl, wNum, wCnt) = labelComponents(cleanBin, VP, VP)
            if (wNum >= 2) {
                var wMax = 0
                val wMinX = IntArray(wNum + 1) { VP }; val wMaxX = IntArray(wNum + 1) { -1 }
                val wMinY = IntArray(wNum + 1) { VP }; val wMaxY = IntArray(wNum + 1) { -1 }
                for (i in 0 until VP_N) {
                    val c = wLbl[i]
                    if (c > 0) {
                        if (wCnt[c] > wMax) wMax = wCnt[c]
                        val xx = i % VP; val yy = i / VP
                        if (xx < wMinX[c]) wMinX[c] = xx; if (xx > wMaxX[c]) wMaxX[c] = xx
                        if (yy < wMinY[c]) wMinY[c] = yy; if (yy > wMaxY[c]) wMaxY[c] = yy
                    }
                }
                var wMain = 1
                for (c in 2..wNum) if (wCnt[c] > wCnt[wMain]) wMain = c
                wMax = wCnt[wMain]
                var mainSubMinX = wMinX[wMain]; var mainSubMaxX = wMaxX[wMain]
                var wordBandMinY = wMinY[wMain]; var wordBandMaxY = wMaxY[wMain]
                val isSameRowComp = BooleanArray(wNum + 1)
                isSameRowComp[wMain] = true
                for (c in 1..wNum) {
                    val ovRow = min(wMaxY[c], wMaxY[wMain]) - max(wMinY[c], wMinY[wMain]) + 1
                    val cRowH = max(1, wMaxY[c] - wMinY[c] + 1)
                    val mRowH = max(1, wMaxY[wMain] - wMinY[wMain] + 1)
                    val minRowH = min(cRowH, mRowH)
                    if (ovRow >= minRowH * 0.58f && cRowH >= mRowH * 0.42f && wCnt[c] >= 65) {
                        isSameRowComp[c] = true
                        if (wMinX[c] < mainSubMinX) mainSubMinX = wMinX[c]
                        if (wMaxX[c] > mainSubMaxX) mainSubMaxX = wMaxX[c]
                        if (wMinY[c] < wordBandMinY) wordBandMinY = wMinY[c]
                        if (wMaxY[c] > wordBandMaxY) wordBandMaxY = wMaxY[c]
                    }
                }
                // Propagate across multi-stroke Chinese character radicals ("阝"+"佥" -> "险", "氵" top-left dot -> "淘" in #07 淘宝闪购 & #46 淘宝!)
                var changedWord = true
                while (changedWord) {
                    changedWord = false
                    for (c in 1..wNum) {
                        if (isSameRowComp[c] || wCnt[c] < 4) continue
                        val insideHorizSpan = wMinX[c] >= mainSubMinX - 18 && wMaxX[c] <= mainSubMaxX + 18
                        if (wCnt[c] < 12 && !insideHorizSpan) continue
                        // Reject tiny ear-tip / confetti dots (< 48px) sitting near the very bottom baseline in an inter-character gap (#04 一嗨租车!)
                        val isBottomGapCrumb = isolateUpperWordmarkOnly && wCnt[c] < 48 && wMinY[c] >= wordBandMaxY - 10 &&
                            (wMaxX[c] < wMinX[wMain] - 4 || wMinX[c] > wMaxX[wMain] + 4)
                        if (isBottomGapCrumb) continue
                        if (wMinY[c] >= wordBandMinY - 14 && wMaxY[c] <= wordBandMaxY + 8 &&
                            wMinX[c] <= mainSubMaxX + 26 && wMaxX[c] >= mainSubMinX - 26
                        ) {
                            isSameRowComp[c] = true
                            if (wMinX[c] < mainSubMinX) mainSubMinX = wMinX[c]
                            if (wMaxX[c] > mainSubMaxX) mainSubMaxX = wMaxX[c]
                            if (wMinY[c] < wordBandMinY) wordBandMinY = wMinY[c]
                            changedWord = true
                        }
                    }
                }
                var totalWordArea = 0
                for (c in 1..wNum) if (isSameRowComp[c]) totalWordArea += wCnt[c]
                val mainNearRad = dilate(BooleanArray(VP_N) { wLbl[it] > 0 && isSameRowComp[wLbl[it]] }, VP, VP, 16)
                val killWing = BooleanArray(wNum + 1)
                var killedAny = false
                for (c in 1..wNum) {
                    val isSameRowWordmarkLetter = isSameRowComp[c]
                    var nearWordBody = false
                    if (!isSameRowWordmarkLetter) {
                        for (idx in 0 until VP_N) if (wLbl[idx] == c && mainNearRad[idx]) { nearWordBody = true; break }
                    }
                    val outsideMainHoriz = wMaxX[c] < mainSubMinX - 8 || wMinX[c] > mainSubMaxX + 8 || wMinX[c] <= x0 + 22 || wMaxX[c] >= x1 - 22
                    val isTinyFestivalSparkle = !nearWordBody && wCnt[c] < max(56, (wMax * 0.018f).toInt()) &&
                        (wMaxX[c] < mainSubMinX - 6 || wMinX[c] > mainSubMaxX + 6)
                    // Also strip wave-crest / flat or slanted banner-rim remnants left below the main logo along yCut (#41 起点读书 slanted "狂欢阅" zigzag step tip, #18 本来生活!)
                    // while keeping multi-letter brand English subtitles like #51 云闪付 "UnionPay" intact!
                    val cSpanW = wMaxX[c] - wMinX[c] + 1; val cSpanH = max(1, wMaxY[c] - wMinY[c] + 1)
                    val isFlatBannerRimBar = wMinY[c] >= y0 + medCut.toInt() - 32 && wMinY[c] > wMaxY[wMain] + 14 &&
                        cSpanW > 3 * cSpanH && (wMinX[c] <= x0 + 20 || wMaxX[c] >= x1 - 20 || (wMaxY[c] >= y0 + medCut.toInt() - 16 && cSpanH <= 42))
                    val isWaveCrestRemnant = (wMinY[c] >= wMaxY[wMain] - 1 && wCnt[c] < wMax * 0.055f) || isFlatBannerRimBar
                    val isSideRimSliver = !isSameRowWordmarkLetter && wCnt[c] < wMax * 0.09f && (wMinX[c] <= x0 + 18 || wMaxX[c] >= x1 - 18) && (wMaxX[c] < mainSubMinX - 4 || wMinX[c] > mainSubMaxX + 4)
                    val isUpperCornerMiniBadge = !isSameRowWordmarkLetter && !nearWordBody && (
                        (wCnt[c] < wMax * 0.055f && cSpanW in 14..58 && cSpanH in 14..58 && abs(cSpanW - cSpanH) <= 9 &&
                            wMinX[c] >= x0 + (pw * 0.72f).toInt() && wMaxY[c] <= y0 + (ph * 0.28f).toInt() &&
                            wMaxY[c] <= wMinY[wMain] + max(6, ((wMaxY[wMain] - wMinY[wMain]) * 0.14f).toInt())) ||
                            (wCnt[c] < wMax * 0.28f && wMinX[c] <= x0 + 48 && wMinY[c] <= y0 + 48 &&
                                (wMinX[c] + wMinY[c]) <= x0 + y0 + 68 &&
                                wMaxX[c] <= x0 + (pw * 0.38f).toInt() && wMaxY[c] <= y0 + (ph * 0.38f).toInt())
                        )
                    val isInterCharEarCrumb = isolateUpperWordmarkOnly && wCnt[c] < 48 && wMinY[c] >= wordBandMaxY - 12 &&
                        (wMaxX[c] < wMinX[wMain] - 4 || wMinX[c] > wMaxX[wMain] + 4)
                    if (c != wMain && !isSameRowWordmarkLetter && ((wCnt[c] < wMax * 0.08f && outsideMainHoriz && wMaxY[c] >= y0 + medCut.toInt() - 40) || isSideRimSliver || isTinyFestivalSparkle || isWaveCrestRemnant || isUpperCornerMiniBadge || isInterCharEarCrumb)) {
                        killWing[c] = true; killedAny = true
                    }
                }
                if (killedAny) {
                    cleanBin = BooleanArray(VP_N) { idx -> wLbl[idx] > 0 && !killWing[wLbl[idx]] }
                    for (idx in 0 until VP_N) if (!cleanBin[idx] && wLbl[idx] > 0 && killWing[wLbl[idx]]) rawLogoAlpha342[idx] = 0f
                }
            }
        }
        // Shave bottom banner-arch V-apex T-stubs clinging to downward-pointing heart/shield tips (#55 拼多多 bottom heart vertex touching "11.11" white arch!)
        if (!is3DMascotAboveBanner) {
            var curMaxY = -1; var curMinY = VP
            for (i in 0 until VP_N) if (cleanBin[i]) {
                val yy = i / VP
                if (yy > curMaxY) curMaxY = yy
                if (yy < curMinY) curMinY = yy
            }
            if (curMaxY - curMinY >= 80 && curMaxY in 120 until (VP - 8)) {
                val rMinX = IntArray(VP) { VP }
                val rMaxX = IntArray(VP) { -1 }
                for (yy in max(0, curMaxY - 28)..curMaxY) {
                    for (xx in 0 until VP) if (cleanBin[yy * VP + xx]) {
                        if (xx < rMinX[yy]) rMinX[yy] = xx
                        if (xx > rMaxX[yy]) rMaxX[yy] = xx
                    }
                }
                var neckY = -1; var minNeckSpan = VP
                for (yy in max(0, curMaxY - 8)..(curMaxY - 1)) {
                    if (rMaxX[yy] >= rMinX[yy]) {
                        val sp = rMaxX[yy] - rMinX[yy] + 1
                        if (sp < minNeckSpan) { minNeckSpan = sp; neckY = yy }
                    }
                }
                var maxFlareBelow = 0
                if (neckY != -1) {
                    for (yy in (neckY + 1)..curMaxY) {
                        if (rMaxX[yy] >= rMinX[yy]) maxFlareBelow = max(maxFlareBelow, rMaxX[yy] - rMinX[yy] + 1)
                    }
                }
                // Verify genuine V-cone narrowing above neckY (e.g. heart converging from ~52px down to ~18px over 12 rows!)
                val checkUpY = (neckY - 12).coerceAtLeast(0)
                val upSpan = if (neckY > 12 && rMaxX[checkUpY] >= rMinX[checkUpY]) (rMaxX[checkUpY] - rMinX[checkUpY] + 1) else 0
                val isFlaredHeartTip = neckY != -1 && minNeckSpan in 8..34 &&
                    maxFlareBelow >= minNeckSpan + 5 &&
                    upSpan >= minNeckSpan + 16 &&
                    abs(0.5f * (rMinX[neckY] + rMaxX[neckY]) - VP * 0.5f) <= VP * 0.12f
                if (isFlaredHeartTip) {
                    // Erase the flared banner-arch T-stub below neckY and extrapolate the clean 90° V-point to a sharp apex!
                    for (yy in (neckY + 1) until VP) {
                        for (xx in 0 until VP) {
                            cleanBin[yy * VP + xx] = false
                            rawLogoAlpha342[yy * VP + xx] = 0f
                        }
                    }
                    val lSlope = ((rMinX[neckY] - rMinX[checkUpY]).toFloat() / 12f).coerceIn(0.8f, 1.8f)
                    val rSlope = ((rMaxX[checkUpY] - rMaxX[neckY]).toFloat() / 12f).coerceIn(0.8f, 1.8f)
                    val maxTipRows = min(10, (minNeckSpan / (lSlope + rSlope)).roundToInt())
                    for (dy in 1..maxTipRows) {
                        val yy = (neckY + dy).coerceAtMost(VP - 1)
                        val lxF = rMinX[neckY] + lSlope * dy
                        val rxF = rMaxX[neckY] - rSlope * dy
                        if (rxF < lxF) break
                        for (xx in (lxF.toInt() - 1).coerceAtLeast(0)..(rxF.toInt() + 1).coerceAtMost(VP - 1)) {
                            val covL = (xx + 0.5f - lxF + 0.5f).coerceIn(0f, 1f)
                            val covR = (rxF + 0.5f - (xx + 0.5f)).coerceIn(0f, 1f)
                            val cov = min(covL, covR)
                            if (cov > 0.05f) {
                                rawLogoAlpha342[yy * VP + xx] = cov * 255f
                                if (cov >= 0.45f) cleanBin[yy * VP + xx] = true
                            }
                        }
                    }
                }
            }
        }
        // Heal sticker-bitten asymmetric right limb (#20 大众点评 single connected stick-figure emblem — NEVER multi-character text like #42 小蚕!)
        val (_, preHealCompNum, preHealCompCnt) = labelComponents(cleanBin, VP, VP)
        val sigCompCnt = (1..preHealCompNum).count { preHealCompCnt[it] >= 120 }
        if (!is3DMascotAboveBanner && sigCompCnt == 1) {
            var rightMinCut = ph
            for (rx in (pw * 0.72f).toInt() until pw) if (yCut[rx] < rightMinCut) rightMinCut = yCut[rx]
            if (rightMinCut < medCut.toInt() - 22) {
                // Measure unoccluded left leg maxY and median chord width
                val leftWidths = ArrayList<Float>()
                var leftMaxY = -1
                val probeStartY = (y0 + rightMinCut - 8).coerceIn(0, VP - 1)
                for (yy in probeStartY until (y0 + medCut.toInt()).coerceAtMost(VP)) {
                    var lx0 = -1; var lx1 = -1
                    for (xx in 0 until (VP / 2)) {
                        if (cleanBin[yy * VP + xx]) {
                            if (lx0 == -1) lx0 = xx
                            lx1 = xx
                        }
                    }
                    if (lx0 != -1 && lx1 - lx0 in 18..58) {
                        leftWidths.add((lx1 - lx0 + 1).toFloat())
                        if (yy > leftMaxY) leftMaxY = yy
                    }
                }
                var rightMaxY = -1
                for (yy in probeStartY until VP) {
                    for (xx in (VP / 2) until VP) if (cleanBin[yy * VP + xx]) { if (yy > rightMaxY) rightMaxY = yy }
                }
                if (leftWidths.size >= 8 && leftMaxY > rightMaxY + 14) {
                    // Mirror the clean unoccluded left leg across the true crotch-arch symmetry axis (#20 大众点评!)
                    val crotchXs = ArrayList<Float>()
                    val archY0 = (y0 + rightMinCut - 16).coerceAtLeast(0)
                    val archY1 = (y0 + rightMinCut - 2).coerceAtLeast(archY0)
                    for (yy in archY0..archY1) {
                        var lIn = -1; var rIn = -1
                        for (xx in 0 until (VP * 56 / 100)) if (cleanBin[yy * VP + xx]) lIn = xx
                        for (xx in (VP - 1) downTo (VP * 56 / 100)) if (cleanBin[yy * VP + xx]) rIn = xx
                        if (lIn != -1 && rIn != -1 && rIn - lIn in 36..135) {
                            crotchXs.add(0.5f * (lIn + rIn))
                        }
                    }
                    if (crotchXs.size >= 4) {
                        val crotchX = medianFloat(crotchXs)
                        val mirY0 = (y0 + rightMinCut - 8).coerceAtLeast(0)
                        val legPatch = FloatArray(VP_N)
                        for (yy in mirY0..leftMaxY.coerceAtMost(VP - 1)) {
                            var lx0 = -1; var lx1 = -1
                            for (xx in 0 until crotchX.toInt().coerceIn(1, VP - 1)) {
                                if (cleanBin[yy * VP + xx]) {
                                    if (lx0 == -1) lx0 = xx
                                    lx1 = xx
                                }
                            }
                            if (lx0 != -1 && lx1 - lx0 in 18..58) {
                                // Smooth slight taper on the final 4 bottom rows so neither leg looks razor-chopped!
                                val rowsFromEnd = leftMaxY - yy
                                val inset = if (rowsFromEnd <= 3) (4 - rowsFromEnd) * 2 else 0
                                val rx0 = (2f * crotchX - lx1 + inset).roundToInt().coerceIn(0, VP - 1)
                                val rx1 = (2f * crotchX - lx0 - inset).roundToInt().coerceIn(rx0, VP - 1)
                                for (xx in rx0..rx1) legPatch[yy * VP + xx] = 1f
                            }
                        }
                        val smoothLeg = levelSetSmoothAlpha(gaussianBlurFloat(legPatch, VP, VP, r = 1, passes = 2), VP, VP, thresh = 0.46f, aaHalfWidth = 0.56f)
                        for (i in 0 until VP_N) {
                            val sl = smoothLeg[i]
                            if (sl > 0.02f) {
                                if (sl >= 0.45f) cleanBin[i] = true
                                rawLogoAlpha342[i] = max(rawLogoAlpha342[i], sl * 255f)
                            }
                        }
                    }
                }
            }
        }
        // Detect pure-white primary wordmark above banner even when 3D promo dolls touched the letters (wmGapRow == -1, e.g. #12 天虹官方APP!)
        val isPureWhitePrimaryWordmark = !is3DMascotAboveBanner && run {
            val (pLbl, pNum, pCnt) = labelComponents(cleanBin, VP, VP)
            var pMax = 0
            for (c in 1..pNum) if (pCnt[c] > pMax) pMax = pCnt[c]
            if (pMax < 1200) false
            else {
                var primTot = 0; var primPureW = 0
                val erP = erode(cleanBin, VP, VP, 1)
                for (i in 0 until VP_N) {
                    val cid = pLbl[i]
                    if (cid > 0 && pCnt[cid] >= pMax * 0.25f && erP[i]) {
                        primTot++
                        val cc = px[i]
                        val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                        val l = 0.299f * rr + 0.587f * gg + 0.114f * bb
                        val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                        if (l > 244f && ch < 10) primPureW++
                    }
                }
                primTot >= 600 && primPureW >= primTot * 0.84f
            }
        }
        if (isolateUpperWordmarkOnly || isPureWhitePrimaryWordmark) {
            if (isPureWhitePrimaryWordmark) {
                extractedCrispWhiteOnly = true
                // 1) Strip small non-white peripheral promo ornaments (#12 天虹 icy blue-gray winter snowflake left of "天"!)
                val (sLbl, sNum, sCnt) = labelComponents(cleanBin, VP, VP)
                var sMax = 0
                for (c in 1..sNum) if (sCnt[c] > sMax) sMax = sCnt[c]
                val dropOrn = BooleanArray(sNum + 1)
                var anyOrn = false
                for (c in 1..sNum) {
                    if (sCnt[c] >= sMax * 0.18f) continue
                    val lumsC = ArrayList<Float>(); val chrsC = ArrayList<Float>()
                    var pureWhiteCorePx = 0
                    var hasKeptAccent = false
                    for (i in 0 until VP_N) if (sLbl[i] == c) {
                        val cc = px[i]
                        val rr = Color.red(cc).toFloat(); val gg = Color.green(cc).toFloat(); val bb = Color.blue(cc).toFloat()
                        val ll = 0.299f * rr + 0.587f * gg + 0.114f * bb
                        val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                        lumsC.add(ll)
                        chrsC.add(ch)
                        if (ll > 243f && ch < 14f) pureWhiteCorePx++
                        val ryC = (i / VP) - y0; val rxC = (i % VP) - x0
                        if (ryC in 0 until ph && rxC in 0 until pw && accentStrokeAlpha[ryC * pw + rxC] > 80f) {
                            hasKeptAccent = true
                        }
                    }
                    if (!hasKeptAccent && pureWhiteCorePx < 2 && lumsC.isNotEmpty() && (medianFloat(lumsC) < 238f || medianFloat(chrsC) > 15f)) {
                        dropOrn[c] = true; anyOrn = true
                    }
                }
                if (anyOrn) {
                    for (i in 0 until VP_N) if (dropOrn[sLbl[i]]) { cleanBin[i] = false; rawLogoAlpha342[i] = 0f }
                }
                // 2) Shave warm-cream 3D doll bonnet hooks clinging right below a flat pure-white wordmark baseline (#12 天虹 under "虹": pure_w=104 -> 4, cream=23..45!)
                val rowPure = IntArray(VP); val rowCream = IntArray(VP)
                var peakPure = 0
                for (yy in 0 until VP) {
                    var pwCnt = 0; var crCnt = 0
                    val ro = yy * VP
                    for (xx in 0 until VP) if (cleanBin[ro + xx]) {
                        val cc = px[ro + xx]
                        val rr = Color.red(cc); val gg = Color.green(cc); val bb = Color.blue(cc)
                        val l = 0.299f * rr + 0.587f * gg + 0.114f * bb
                        val ch = maxOf(rr, gg, bb) - minOf(rr, gg, bb)
                        if (l > 245f && ch < 9) pwCnt++
                        else if (l > 210f && ch >= 9) crCnt++
                    }
                    rowPure[yy] = pwCnt; rowCream[yy] = crCnt
                    if (pwCnt > peakPure) peakPure = pwCnt
                }
                if (wmGapRow <= 0 && peakPure >= 40) {
                    var baseWhiteY = -1
                    for (yy in 0 until VP) if (rowPure[yy] >= (peakPure * 0.32f).toInt()) baseWhiteY = yy
                    var pureBelowSum = 0
                    var maxPureBelow = 0
                    if (baseWhiteY in 40 until (VP - 4)) {
                        for (yy in (baseWhiteY + 1) until VP) {
                            pureBelowSum += rowPure[yy]
                            if (yy >= baseWhiteY + 3 && rowPure[yy] > maxPureBelow) maxPureBelow = rowPure[yy]
                        }
                    }
                    if (baseWhiteY in 40 until (VP - 4) &&
                        pureBelowSum < 32 && maxPureBelow <= 9 &&
                        rowPure[(baseWhiteY + 2).coerceAtMost(VP - 1)] <= 8 &&
                        rowCream[(baseWhiteY + 2).coerceAtMost(VP - 1)] > rowPure[(baseWhiteY + 2).coerceAtMost(VP - 1)]
                    ) {
                        val cutBonnetY = baseWhiteY + 1
                        for (yy in (baseWhiteY - 8).coerceAtLeast(0) until VP) {
                            val ro = yy * VP
                            for (xx in 0 until VP) {
                                if (!cleanBin[ro + xx]) continue
                                val cc = px[ro + xx]
                                val ch = maxOf(Color.red(cc), Color.green(cc), Color.blue(cc)) - minOf(Color.red(cc), Color.green(cc), Color.blue(cc))
                                if (yy > cutBonnetY || ch >= 12) {
                                    cleanBin[ro + xx] = false
                                    rawLogoAlpha342[ro + xx] = 0f
                                }
                            }
                        }
                    }
                }
            }
            // Strip thin decorative campaign ribbons/confetti arcs below the bold primary brand wordmark (#07 唯品会)
            val (uLbl, uNum, uCnt) = labelComponents(cleanBin, VP, VP)
            val er2U = erode(cleanBin, VP, VP, 2)
            val erCnt = IntArray(uNum + 1)
            val cMaxYU = IntArray(uNum + 1)
            for (i in 0 until VP_N) {
                val cid = uLbl[i]
                if (cid > 0) {
                    if (er2U[i]) erCnt[cid]++
                    val y = i / VP
                    if (y > cMaxYU[cid]) cMaxYU[cid] = y
                }
            }
            var mainBoldMaxY = 0
            for (c in 1..uNum) if (uCnt[c] >= 120 && erCnt[c] >= uCnt[c] * 0.22f && cMaxYU[c] > mainBoldMaxY) mainBoldMaxY = cMaxYU[c]
            if (mainBoldMaxY > 0) {
                if (isolateUpperWordmarkOnly) {
                    cleanBin = BooleanArray(VP_N) { idx ->
                        val cid = uLbl[idx]
                        cid > 0 && !(erCnt[cid] < uCnt[cid] * 0.16f && (idx / VP) > mainBoldMaxY - 4)
                    }
                }
                // Extrapolate straight diagonal character leg occluded by an overlapping 3D promo doll hat (#12 天虹 '天' right leg '捺'!)
                // ONLY when isolateUpperWordmarkOnly is active on an individual single character (cx1 - cx0 < pw * 0.48f), NEVER multi-char "起点"!
                val (cLbl2, cNum2, cCnt2) = labelComponents(cleanBin, VP, VP)
                val strokePatch = FloatArray(VP_N)
                var anyPatched = false
                for (cid in 1..cNum2) {
                    if (!isolateUpperWordmarkOnly || cCnt2[cid] < 1200) continue
                    var cx0 = VP; var cx1 = -1; var cy0 = VP; var cy1 = -1
                    for (i in 0 until VP_N) if (cLbl2[i] == cid) {
                        val x = i % VP; val y = i / VP
                        if (x < cx0) cx0 = x; if (x > cx1) cx1 = x
                        if (y < cy0) cy0 = y; if (y > cy1) cy1 = y
                    }
                    val charMidX = (cx0 + cx1) / 2
                    if (cx1 - cx0 !in 48..(pw * 0.48f).toInt() || cy1 < mainBoldMaxY - 3) continue
                    var leftLegMaxY = -1; var rightLegCleanMaxY = -1
                    for (yy in (cy0 + (cy1 - cy0) / 3)..cy1) {
                        for (xx in cx0 until charMidX) if (cLbl2[yy * VP + xx] == cid) { leftLegMaxY = yy; break }
                    }
                    val fitYs = ArrayList<Float>(); val fitX0s = ArrayList<Float>(); val fitX1s = ArrayList<Float>()
                    for (yy in (cy0 + (cy1 - cy0) / 3)..leftLegMaxY) {
                        // Check single unoccluded stroke run in right half of this character (including detached '捺' strokes like #12 天虹 '天'!)
                        var rRuns = 0; var rx0 = -1; var rx1 = -1; var inRun = false
                        for (xx in charMidX..(cx1 + 8).coerceAtMost(VP - 1)) {
                            if (cleanBin[yy * VP + xx]) {
                                if (!inRun) { rRuns++; if (rx0 == -1) rx0 = xx; inRun = true }
                                rx1 = xx
                            } else {
                                inRun = false
                            }
                        }
                        if (rRuns == 1 && (rx1 - rx0 + 1) in 14..34) {
                            fitYs.add(yy.toFloat()); fitX0s.add(rx0.toFloat()); fitX1s.add(rx1.toFloat())
                            rightLegCleanMaxY = yy
                        } else if (fitYs.size >= 5 && rRuns == 1 && (rx1 - rx0 + 1) > 34) {
                            rightLegCleanMaxY = leftLegMaxY
                            break
                        } else if (fitYs.size >= 5 && (rRuns >= 2 || (rRuns == 1 && (rx1 - rx0 + 1) <= 13))) {
                            break
                        }
                    }
                    if (leftLegMaxY >= mainBoldMaxY - 3 && fitYs.size >= 5 && rightLegCleanMaxY < leftLegMaxY - 6) {
                        // Clear jagged bitten remnants in the right-leg zone below rightLegCleanMaxY before drawing clean extrapolated stroke
                        val tail = fitYs.size.coerceAtMost(8)
                        val ysSub = fitYs.subList(fitYs.size - tail, fitYs.size)
                        val x0Sub = fitX0s.subList(fitX0s.size - tail, fitX0s.size)
                        val x1Sub = fitX1s.subList(fitX1s.size - tail, fitX1s.size)
                        val my = ysSub.average().toFloat()
                        val mx0 = x0Sub.average().toFloat(); val mx1 = x1Sub.average().toFloat()
                        var num0 = 0f; var num1 = 0f; var den = 1e-5f
                        for (k in ysSub.indices) {
                            val dy = ysSub[k] - my
                            num0 += dy * (x0Sub[k] - mx0); num1 += dy * (x1Sub[k] - mx1); den += dy * dy
                        }
                        val rawSlope = 0.5f * (num0 / den + num1 / den)
                        if (rawSlope >= 0.28f) {
                            for (yy in (rightLegCleanMaxY + 1)..leftLegMaxY) {
                                for (xx in charMidX..(cx1 + 10).coerceAtMost(VP - 1)) {
                                    cleanBin[yy * VP + xx] = false
                                    rawLogoAlpha342[yy * VP + xx] = 0f
                                }
                            }
                            val slope = rawSlope.coerceIn(0.28f, 1.35f)
                            val halfW = 0.5f * (mx1 - mx0)
                            val midCenter = 0.5f * (mx0 + mx1)
                            for (yy in (rightLegCleanMaxY - 2)..leftLegMaxY) {
                                val predCx = midCenter + (yy - my) * slope
                                val sx0 = (predCx - halfW).roundToInt().coerceIn(0, VP - 1)
                                val sx1 = (predCx + halfW).roundToInt().coerceIn(sx0, VP - 1)
                                for (xx in sx0..sx1) strokePatch[yy * VP + xx] = 1f
                            }
                            anyPatched = true
                        }
                    }
                }
                if (anyPatched) {
                    val smStroke = levelSetSmoothAlpha(gaussianBlurFloat(strokePatch, VP, VP, r = 1, passes = 2), VP, VP, thresh = 0.46f, aaHalfWidth = 0.56f)
                    for (i in 0 until VP_N) {
                        if (smStroke[i] > 0.02f) {
                            if (smStroke[i] >= 0.45f) cleanBin[i] = true
                            rawLogoAlpha342[i] = max(rawLogoAlpha342[i], smStroke[i] * 255f)
                        }
                    }
                }
            }
        }
        val guard = dilate(cleanBin, VP, VP, 2)
        var nonZero = 0
        var subjMinY = VP; var subjMaxY = -1; var subjMinX = VP; var subjMaxX = -1
        for (i in 0 until VP_N) {
            if (!guard[i]) {
                rawLogoAlpha342[i] = 0f
            } else if (rawLogoAlpha342[i] > 96f || cleanBin[i]) {
                nonZero++
                val y = i / VP; val x = i % VP
                if (y < subjMinY) subjMinY = y; if (y > subjMaxY) subjMaxY = y
                if (x < subjMinX) subjMinX = x; if (x > subjMaxX) subjMaxX = x
            }
        }
        if (nonZero < 40) return null

        val lumAll = FloatArray(VP_N)
        val chrAll = FloatArray(VP_N)
        val brandBgR = FloatArray(VP_N)
        val brandBgG = FloatArray(VP_N)
        val brandBgB = FloatArray(VP_N)
        for (y in 0 until VP) {
            val t = ((y - y0).toFloat() / max(1f, ph * 0.45f)).coerceIn(0f, 1.2f)
            val gr = topR + (midR - topR) * t
            val gg = topG + (midG - topG) * t
            val gb = topB + (midB - topB) * t
            val ro = y * VP
            for (x in 0 until VP) {
                val i = ro + x
                val c = px[i]
                val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                lumAll[i] = 0.299f * r + 0.587f * g + 0.114f * b
                chrAll[i] = maxOf(r, g, b) - minOf(r, g, b)
                brandBgR[i] = gr; brandBgG[i] = gg; brandBgB[i] = gb
            }
        }

        var outRgbaPx = IntArray(VP_N)
        val outMono342: FloatArray
        var finalBleed = false
        var finalLeftBleed = false
        var isClosedCartoonCircle = false

        // Clip to closed dark cartoon circular/oval outline when a complete outlined mascot sits above the promo banner (#04 蜜源 round yellow bee!)
        if (is3DMascotAboveBanner) {
            val darkRingCand = BooleanArray(VP_N) { idx ->
                val yy = idx / VP; val xx = idx % VP
                val rx = (xx - x0).coerceIn(0, pw - 1)
                cleanBin[idx] && yy < y0 + yCutRawMed[rx] - 2 && lumAll[idx] < 72f && chrAll[idx] < 54f
            }
            val darkRingClosed = erode(dilate(darkRingCand, VP, VP, 1), VP, VP, 1)
            val darkRingFilled = fillHoles(darkRingClosed, VP, VP)
            val enclosedAdded = darkRingFilled.count { it } - darkRingClosed.count { it }
            if (enclosedAdded >= 11000) {
                var rx0 = VP; var rx1 = -1; var ry0 = VP; var ry1 = -1
                for (i in 0 until VP_N) if (darkRingFilled[i]) {
                    val xx = i % VP; val yy = i / VP
                    if (xx < rx0) rx0 = xx; if (xx > rx1) rx1 = xx
                    if (yy < ry0) ry0 = yy; if (yy > ry1) ry1 = yy
                }
                val rw = max(1, rx1 - rx0 + 1); val rh = max(1, ry1 - ry0 + 1)
                val aspectRing = rw.toFloat() / rh.toFloat()
                if (aspectRing in 0.80f..1.24f && rw >= (pw * 0.46f).toInt() && ry1 <= y0 + medCut.toInt() - 4) {
                    isClosedCartoonCircle = true
                    val safeCircle = dilate(darkRingFilled, VP, VP, 1)
                    cleanBin = BooleanArray(VP_N) { cleanBin[it] && safeCircle[it] }
                    val newGuard = dilate(cleanBin, VP, VP, 2)
                    subjMinX = VP; subjMaxX = -1; subjMinY = VP; subjMaxY = -1
                    for (i in 0 until VP_N) {
                        if (!newGuard[i]) rawLogoAlpha342[i] = 0f
                        if (cleanBin[i]) {
                            val xx = i % VP; val yy = i / VP
                            if (xx < subjMinX) subjMinX = xx; if (xx > subjMaxX) subjMaxX = xx
                            if (yy < subjMinY) subjMinY = yy; if (yy > subjMaxY) subjMaxY = yy
                        }
                    }
                }
            }
        }

        if (is3DMascotAboveBanner) {
            val softSil = blurMask(cleanBin, VP, VP, 1)
            for (i in 0 until VP_N) if (!guard[i]) softSil[i] = 0f
            val fgBmpTmp = buildDehaloedRgba(px, cleanBin, guard, softSil, brandBgR, brandBgG, brandBgB)
            fgBmpTmp.getPixels(outRgbaPx, 0, VP, 0, 0, VP, VP)
            fgBmpTmp.recycle()

            // True upper brand title row is disconnected pure-white digital typography (#06 唯品会, #05 京东快递, #04 一嗨租车), NEVER panda ears (#03 宝宝巴士) or anime hair (#06 腾讯动漫)!
            val hasUpperTitleRow = subjMinY < y0 + (ph * 0.14f).toInt() && run {
                val band = BooleanArray(VP_N)
                for (yy in y0..(y0 + (ph * 0.30f).toInt()).coerceAtMost(VP - 1)) {
                    for (xx in 0 until VP) if (cleanBin[yy * VP + xx] && lumAll[yy * VP + xx] > 234f && chrAll[yy * VP + xx] < 24f) band[yy * VP + xx] = true
                }
                val (_, bNum, bCnt) = labelComponents(band, VP, VP)
                var validTitleChars = 0
                for (c in 1..bNum) if (bCnt[c] >= 45) validTitleChars++
                validTitleChars >= 2
            }
            var botCutMinX = VP; var botCutMaxX = -1
            for (yy in max(0, subjMaxY - 22)..subjMaxY.coerceAtMost(VP - 1)) {
                val ro = yy * VP
                for (xx in subjMinX..subjMaxX) if (cleanBin[ro + xx]) {
                    if (xx < botCutMinX) botCutMinX = xx
                    if (xx > botCutMaxX) botCutMaxX = xx
                }
            }
            val botCutSpan = if (botCutMaxX >= botCutMinX) botCutMaxX - botCutMinX + 1 else 0
            var minSubjYCut = ph
            for (xx in subjMinX..subjMaxX) {
                val rx = (xx - x0).coerceIn(0, pw - 1)
                if (yCut[rx] < minSubjYCut) minSubjYCut = yCut[rx]
            }
            val cutRightAtBanner = !isClosedCartoonCircle &&
                (subjMaxY >= y0 + medCut.toInt() - 16 || subjMaxY >= y0 + minSubjYCut - 10) &&
                (subjMaxX - subjMinX) >= (pw * 0.44f).toInt() &&
                botCutSpan >= (subjMaxX - subjMinX) * 0.42f
            if (cutRightAtBanner) {
                // Seal concave-bowl banner cuts (#09 钱大妈, #03 宝宝巴士, #06 腾讯动漫, #04 一嗨租车!) so banner-cut busts NEVER float in mid-air!
                val sealDepth = min(26, max(6, (subjMaxY - subjMinY) / 7))
                for (xx in subjMinX..subjMaxX) {
                    var lowestSolidY = -1
                    for (yy in subjMaxY downTo max(subjMinY, subjMaxY - sealDepth)) {
                        if (((outRgbaPx[yy * VP + xx] ushr 24) and 0xFF) >= 210) {
                            lowestSolidY = yy
                            break
                        }
                    }
                    // Only extrapolate torso columns (not high floating bok-choy leaves > sealDepth above subjMaxY!)
                    if (lowestSolidY in (subjMaxY - sealDepth) until subjMaxY) {
                        val refY = max(subjMinY, lowestSolidY - 1)
                        val fillRgba = outRgbaPx[refY * VP + xx]
                        val fillOrig = px[refY * VP + xx]
                        for (yy in lowestSolidY..subjMaxY) {
                            outRgbaPx[yy * VP + xx] = fillRgba
                            px[yy * VP + xx] = fillOrig
                            cleanBin[yy * VP + xx] = true
                        }
                    }
                }
                // Proportionally scale the banner-cut half-body bust (#09 盒马 hippo, #38 叮咚买菜 sheep, #03 宝宝巴士, #06 腾讯动漫, #04 一嗨租车)
                // while anchored flush to the bottom edge!
                val cw = max(1, subjMaxX - subjMinX + 1)
                val ch = max(1, subjMaxY - subjMinY + 1)
                val srcCrop = Bitmap.createBitmap(Bitmap.createBitmap(outRgbaPx, VP, VP, Bitmap.Config.ARGB_8888), subjMinX, subjMinY, cw, ch)
                val srcOrigCrop = Bitmap.createBitmap(Bitmap.createBitmap(px, VP, VP, Bitmap.Config.ARGB_8888), subjMinX, subjMinY, cw, ch)
                val maxHFrac = if (hasUpperTitleRow) 0.91f else 0.86f
                val sc = min((VP * 1.00f) / cw.toFloat(), (VP * maxHFrac) / ch.toFloat()).coerceIn(1.0f, 1.48f)
                val dstW = max(1, (cw * sc).roundToInt()).coerceAtMost(VP)
                val dstH = max(1, (ch * sc).roundToInt()).coerceAtMost(VP)
                val dstLeft = (VP - dstW) / 2f
                val dstTop = (VP - dstH).toFloat()

                val anchoredRgbaBmp = Bitmap.createBitmap(VP, VP, Bitmap.Config.ARGB_8888)
                Canvas(anchoredRgbaBmp).drawBitmap(srcCrop, Rect(0, 0, cw, ch), RectF(dstLeft, dstTop, dstLeft + dstW, VP.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                srcCrop.recycle()
                anchoredRgbaBmp.getPixels(outRgbaPx, 0, VP, 0, 0, VP, VP)
                anchoredRgbaBmp.recycle()

                val anchoredOrigBmp = Bitmap.createBitmap(VP, VP, Bitmap.Config.ARGB_8888)
                Canvas(anchoredOrigBmp).drawBitmap(srcOrigCrop, Rect(0, 0, cw, ch), RectF(dstLeft, dstTop, dstLeft + dstW, VP.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                srcOrigCrop.recycle()
                val anchoredOrigPx = IntArray(VP_N)
                anchoredOrigBmp.getPixels(anchoredOrigPx, 0, VP, 0, 0, VP, VP)
                anchoredOrigBmp.recycle()

                val aSil = FloatArray(VP_N) { ((outRgbaPx[it] ushr 24) and 0xFF) / 255f }
                val aBin = BooleanArray(VP_N) { aSil[it] > 0.45f }
                val aLum = FloatArray(VP_N); val aChr = FloatArray(VP_N)
                var aTot = 0; var aPureW = 0; var aPureDk = 0
                for (i in 0 until VP_N) {
                    val c = anchoredOrigPx[i]
                    val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
                    aLum[i] = 0.299f * r + 0.587f * g + 0.114f * b
                    aChr[i] = maxOf(r, g, b) - minOf(r, g, b)
                    if (aBin[i]) {
                        aTot++
                        if (aLum[i] > 218f && aChr[i] < 32f) aPureW++
                        else if (aLum[i] < 68f && aChr[i] < 38f) aPureDk++
                    }
                }
                outMono342 = if (hasUpperTitleRow && aTot > 400 && (aPureW + aPureDk) >= aTot * 0.72f) {
                    // Crisp 2-tier Monet for white title + black mascot ears (#09 赶集招聘: white "赶集"/eyes = 255, black donkey ears = 148!)
                    val wField = FloatArray(VP_N) { if (aBin[it] && aLum[it] > 180f && aChr[it] < 42f) 1f else 0f }
                    val wSmooth = levelSetSmoothAlpha(gaussianBlurFloat(wField, VP, VP, r = 1, passes = 1), VP, VP, thresh = 0.45f, aaHalfWidth = 0.54f)
                    FloatArray(VP_N) { idx ->
                        if (aSil[idx] <= 0.01f) 0f else ((148f + 107f * wSmooth[idx]) * aSil[idx]).coerceIn(0f, 255f)
                    }
                } else if (aTot > 400 && aPureW >= aTot * 0.42f) {
                    // White-body mascot + title (#06 京东秒送 Joy + "秒送", #04 一嗨租车 rabbit + "一嗨", #03 帮帮识字 puppy!):
                    // Keep white fur & white title crisp 255, enclosed dark eyes/mouth = 0 cutout, colored ears/accents = 152!
                    val wCore = BooleanArray(VP_N) { aBin[it] && aLum[it] > 205f && aChr[it] < 38f }
                    val wEnv = fillHoles(wCore, VP, VP)
                    val eyeCut = BooleanArray(VP_N) { wEnv[it] && !wCore[it] && aLum[it] < 95f }
                    val wSm = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(VP_N) { if (wCore[it]) 1f else 0f }, VP, VP, r = 1, passes = 1), VP, VP, thresh = 0.45f, aaHalfWidth = 0.54f)
                    val eSm = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(VP_N) { if (eyeCut[it]) 1f else 0f }, VP, VP, r = 1, passes = 1), VP, VP, thresh = 0.44f, aaHalfWidth = 0.52f)
                    FloatArray(VP_N) { idx ->
                        if (aSil[idx] <= 0.01f) 0f
                        else (((152f + 103f * wSm[idx]) * (1f - eSm[idx])) * aSil[idx]).coerceIn(0f, 255f)
                    }
                } else {
                    computeSegmentedPlateTonalAlpha(
                        anchoredOrigPx, aLum, aChr, aBin, aSil, brandBgR, brandBgG, brandBgB,
                        isWhitePlate = false, isBottomBleed = true,
                    ).first
                }
                finalBleed = true
            } else {
                // Light/white mascot below upper brand title (e.g. #06 唯品会 white rabbit + "唯品会"):
                // keep white fur solid & visible (~155..255) with dark eyes at 255 instead of punching white fur out!
                val mLums = ArrayList<Float>()
                for (i in 0 until VP_N) if (cleanBin[i]) mLums.add(lumAll[i])
                val whiteFaceRaw = BooleanArray(VP_N) { cleanBin[it] && lumAll[it] > 224f && chrAll[it] < 28f }
                val whiteFaceEnv = fillHoles(whiteFaceRaw, VP, VP)
                val innerFaceFeatures = BooleanArray(VP_N) { whiteFaceEnv[it] && !whiteFaceRaw[it] && (lumAll[it] < 115f || chrAll[it] > 70f) }
                val hasCartoonWhiteFaceWithFeatures = !hasUpperTitleRow && whiteFaceRaw.count { it } >= 800 && innerFaceFeatures.count { it } >= 35
                outMono342 = if (hasCartoonWhiteFaceWithFeatures) {
                    // Crisp 2-tier cartoon Monet (#11 懒人听书: white face=255, outer headphones=150, eyes '︶ ︶' & mouth 'o' = 0 cutout!)
                    val featSmooth = levelSetSmoothAlpha(
                        gaussianBlurFloat(FloatArray(VP_N) { if (innerFaceFeatures[it]) 1f else 0f }, VP, VP, r = 1, passes = 1),
                        VP, VP, thresh = 0.42f, aaHalfWidth = 0.52f,
                    )
                    val faceSmooth = levelSetSmoothAlpha(
                        gaussianBlurFloat(FloatArray(VP_N) { if (whiteFaceEnv[it]) 1f else 0f }, VP, VP, r = 1, passes = 1),
                        VP, VP, thresh = 0.48f, aaHalfWidth = 0.55f,
                    )
                    FloatArray(VP_N) { i ->
                        val sil = softSil[i]
                        if (sil <= 0.01f) 0f
                        else {
                            val baseTier = 150f * (1f - faceSmooth[i]) + 255f * faceSmooth[i]
                            (baseTier * (1f - featSmooth[i]) * sil).coerceIn(0f, 255f)
                        }
                    }
                } else if (medianFloat(mLums) > 205f) {
                    val blurL = boxBlurFloat(lumAll, VP, VP, 5)
                    val xs = floatArrayOf(0f, 0.12f, 0.35f, 0.65f, 1.0f)
                    val ys = floatArrayOf(145f, 158f, 208f, 248f, 255f)
                    FloatArray(VP_N) { i ->
                        if (softSil[i] <= 0.01f) 0f
                        else {
                            val det = (lumAll[i] + 0.40f * (lumAll[i] - blurL[i])).coerceIn(0f, 255f)
                            (interp1D(1f - det / 255f, xs, ys) * softSil[i]).coerceIn(0f, 255f)
                        }
                    }
                } else {
                    computeSegmentedPlateTonalAlpha(
                        px, lumAll, chrAll, cleanBin, softSil, brandBgR, brandBgG, brandBgB,
                        isWhitePlate = false, isBottomBleed = false,
                    ).first
                }
                if (hasUpperTitleRow) {
                    // Ensure upper bold white brand title (e.g. "唯品会" in #06) stays crisp solid 255 in Monet!
                    for (ry in 0 until (ph * 0.36f).toInt()) {
                        for (rx in 0 until pw) {
                            val gIdx = (y0 + ry) * VP + (x0 + rx)
                            if (cleanBin[gIdx] && lumAll[gIdx] > 232f && chrAll[gIdx] < 24f) {
                                outMono342[gIdx] = 255f
                            }
                        }
                    }
                }
            }
        } else {
            // Check if a clean single-tone brand emblem (#11 瑞幸咖啡 white stag!) had its wide neck/base sliced flat by yCut:
            // Anchor it flush to the bottom edge with natural top headroom so no chopped neck floats in mid-air!
            var neckMaxRun = 0
            var botTipMaxRun = 0
            if (subjMaxY >= y0 + medCut.toInt() - 9) {
                for (ry in max(0, subjMaxY - 6)..subjMaxY) {
                    var run = 0
                    for (rx in 0 until VP) {
                        if (cleanBin[ry * VP + rx]) {
                            run++
                            if (run > neckMaxRun) neckMaxRun = run
                            if (ry >= subjMaxY - 1 && run > botTipMaxRun) botTipMaxRun = run
                        } else {
                            run = 0
                        }
                    }
                }
            }
            // Require a genuinely flat-sliced bottom base (botTipMaxRun >= 72% of neckMaxRun), NOT a rounded droplet curve (#21 多点)!
            val isBannerCutNeckBust = neckMaxRun >= (pw * 0.18f).toInt() &&
                botTipMaxRun >= (neckMaxRun * 0.72f).toInt() &&
                (subjMaxY - subjMinY) >= (ph * 0.42f).toInt()

            // Vector-crisp SDF / 2x Bicubic Super-Resolution for extracted white brand wordmarks & emblems
            // (eliminates upscale blur on #07 唯品会 AND eliminates translucent orange "发虚" strokes on #59 淘宝闪购 ART+!)
            val touchesLeftWallLogo = !isBannerCutNeckBust && !isolateUpperWordmarkOnly && subjMinX <= x0 + 6 && subjMaxX <= x1 - 18
            if (extractedCrispWhiteOnly && !isBannerCutNeckBust) {
                val cw = max(1, subjMaxX - subjMinX + 1)
                val ch = max(1, subjMaxY - subjMinY + 1)
                val accentFull342 = FloatArray(VP_N)
                for (ry in 0 until ph) {
                    for (rx in 0 until pw) {
                        val sIdx = ry * pw + rx
                        if (accentStrokeAlpha[sIdx] > 1f) {
                            accentFull342[(y0 + ry) * VP + (x0 + rx)] = (accentStrokeAlpha[sIdx] / 255f).coerceIn(0f, 1f)
                        }
                    }
                }
                val whiteNorm342 = FloatArray(VP_N) { if (guard[it]) (rawLogoAlpha342[it] / 255f).coerceIn(0f, 1f) else 0f }
                if (touchesLeftWallLogo) {
                    val phiW = gaussianBlurFloat(whiteNorm342, VP, VP, r = 1, passes = 1)
                    val crispW = levelSetSmoothAlpha(phiW, VP, VP, thresh = 0.40f, aaHalfWidth = 0.52f)
                    val srMono = FloatArray(VP_N)
                    for (i in 0 until VP_N) {
                        if (!guard[i]) continue
                        val aVal = crispW[i]
                        if (aVal <= 0.015f) continue
                        outRgbaPx[i] = Color.argb((aVal * 255f).roundToInt().coerceIn(1, 255), 255, 255, 255)
                        srMono[i] = aVal * 255f
                    }
                    for (yy in 0 until VP) {
                        var fx = -1
                        for (xx in 0..9) if (((outRgbaPx[yy * VP + xx] ushr 24) and 0xFF) >= 96) { fx = xx; break }
                        if (fx in 1..9) {
                            for (xx in 0 until fx) { outRgbaPx[yy * VP + xx] = outRgbaPx[yy * VP + fx]; srMono[yy * VP + xx] = srMono[yy * VP + fx] }
                        }
                    }
                    outMono342 = srMono
                    finalLeftBleed = true
                } else if (max(cw, ch) in 40..232) {
                    // 2x Bicubic SDF Super-Resolution directly to targetSpan=276 inside 342x342 (#07 唯品会 192x76 -> 276x109!)
                    val pad = 4
                    val sx0 = (subjMinX - pad).coerceAtLeast(0)
                    val sy0 = (subjMinY - pad).coerceAtLeast(0)
                    val sx1 = (subjMaxX + pad).coerceAtMost(VP - 1)
                    val sy1 = (subjMaxY + pad).coerceAtMost(VP - 1)
                    val sw = sx1 - sx0 + 1; val sh = sy1 - sy0 + 1
                    val sc = (276f / max(sw, sh).toFloat()).coerceIn(1.12f, 2.35f)
                    val dw = (sw * sc).roundToInt().coerceIn(1, VP - 16)
                    val dh = (sh * sc).roundToInt().coerceIn(1, VP - 16)
                    val dx0 = (VP - dw) / 2
                    val dy0 = (VP - dh) / 2

                    val cropW = FloatArray(sw * sh)
                    val cropAcc = FloatArray(sw * sh)
                    for (yy in 0 until sh) {
                        for (xx in 0 until sw) {
                            val gi = (sy0 + yy) * VP + (sx0 + xx)
                            cropW[yy * sw + xx] = whiteNorm342[gi]
                            cropAcc[yy * sw + xx] = accentFull342[gi]
                        }
                    }
                    val upW = bicubicUpsampleFloat(cropW, sw, sh, dw, dh)
                    val upPhi = gaussianBlurFloat(upW, dw, dh, r = 1, passes = 1)
                    val upSmooth = levelSetSmoothAlpha(upPhi, dw, dh, thresh = 0.42f, aaHalfWidth = 0.50f)
                    val upAcc = bicubicUpsampleFloat(cropAcc, sw, sh, dw, dh)

                    outRgbaPx = IntArray(VP_N)
                    val srMono = FloatArray(VP_N)
                    for (yy in 0 until dh) {
                        for (xx in 0 until dw) {
                            val ui = yy * dw + xx
                            val aVal = upSmooth[ui]
                            if (aVal <= 0.01f) continue
                            val gi = (dy0 + yy) * VP + (dx0 + xx)
                            val accW = (upAcc[ui] * 1.25f).coerceIn(0f, 1f)
                            val aInt = (aVal * 255f).roundToInt().coerceIn(1, 255)
                            if (accW > 0.25f) {
                                val rr = ((1f - accW) * 255f + accW * keptAccentMedR).roundToInt().coerceIn(0, 255)
                                val gg = ((1f - accW) * 255f + accW * keptAccentMedG).roundToInt().coerceIn(0, 255)
                                val bb = ((1f - accW) * 255f + accW * keptAccentMedB).roundToInt().coerceIn(0, 255)
                                outRgbaPx[gi] = Color.argb(aInt, rr, gg, bb)
                            } else {
                                outRgbaPx[gi] = Color.argb(aInt, 255, 255, 255)
                            }
                            srMono[gi] = aVal * 255f
                        }
                    }
                    outMono342 = srMono
                } else {
                    // Already full-size wordmark (#59 淘宝闪购, #58 淘宝, #06 得物): apply crisp level-set stroke reconstruction
                    // so stroke interiors reach 100% solid alpha=255 pure white (#FFFFFF) with razor-sharp 1px AA edges!
                    val phiW = gaussianBlurFloat(whiteNorm342, VP, VP, r = 1, passes = 1)
                    val crispW = levelSetSmoothAlpha(phiW, VP, VP, thresh = 0.40f, aaHalfWidth = 0.52f)
                    for (i in 0 until VP_N) {
                        if (!guard[i]) continue
                        val aVal = max(crispW[i], accentFull342[i])
                        if (aVal <= 0.015f) continue
                        val aInt = (aVal * 255f).roundToInt().coerceIn(1, 255)
                        val accW = accentFull342[i]
                        if (accW > 0.35f) {
                            val ur = ((1f - accW) * 255f + accW * keptAccentMedR).roundToInt().coerceIn(0, 255)
                            val ug = ((1f - accW) * 255f + accW * keptAccentMedG).roundToInt().coerceIn(0, 255)
                            val ub = ((1f - accW) * 255f + accW * keptAccentMedB).roundToInt().coerceIn(0, 255)
                            outRgbaPx[i] = Color.argb(aInt, ur, ug, ub)
                        } else {
                            outRgbaPx[i] = Color.argb(aInt, 255, 255, 255)
                        }
                    }
                    outMono342 = FloatArray(VP_N) { idx -> if (guard[idx]) max(crispW[idx], accentFull342[idx]) * 255f else 0f }
                }
            } else if (isBannerCutNeckBust) {
                // Smoothly dock banner-cut emblem bust (#11 瑞幸咖啡 white stag!) flush to bottom edge with rounded top antler tips!
                val pad = 4
                val sx0 = (subjMinX - pad).coerceAtLeast(0)
                val sy0 = (subjMinY - pad).coerceAtLeast(0)
                val sx1 = (subjMaxX + pad).coerceAtMost(VP - 1)
                val sy1 = subjMaxY.coerceAtMost(VP - 1)
                val sw = sx1 - sx0 + 1; val sh = sy1 - sy0 + 1
                val cropN = FloatArray(sw * sh)
                for (yy in 0 until sh) {
                    for (xx in 0 until sw) {
                        cropN[yy * sw + xx] = (rawLogoAlpha342[(sy0 + yy) * VP + (sx0 + xx)] / 255f).coerceIn(0f, 1f)
                    }
                }
                // Level-set smooth the silhouette + extend bottom 5 rows of the neck downward so bottom docks 100% flat!
                for (yy in max(0, sh - 6) until sh) {
                    val refY = max(0, sh - 7)
                    for (xx in 0 until sw) cropN[yy * sw + xx] = max(cropN[yy * sw + xx], cropN[refY * sw + xx])
                }
                val sc = min((VP * 0.92f) / sw.toFloat(), (VP * 0.85f) / sh.toFloat()).coerceIn(0.85f, 1.35f)
                val dw = max(1, (sw * sc).roundToInt()).coerceAtMost(VP)
                val dh = max(1, (sh * sc).roundToInt()).coerceAtMost(VP)
                val upN = bicubicUpsampleFloat(cropN, sw, sh, dw, dh)
                val upPhi = gaussianBlurFloat(upN, dw, dh, r = 1, passes = 2)
                val upSil = levelSetSmoothAlpha(upPhi, dw, dh, thresh = 0.44f, aaHalfWidth = 0.55f)
                // Keep bottom 3 rows crisp flush at y = VP - 1!
                if (dh >= 6) {
                    for (yy in (dh - 3) until dh) System.arraycopy(upSil, (dh - 4) * dw, upSil, yy * dw, dw)
                }
                val touchesRightBorder = subjMaxX >= x1 - 6 && subjMinX >= x0 + 16
                val touchesLeftBorder = !touchesRightBorder && subjMinX <= x0 + 6 && subjMaxX <= x1 - 16
                val dx0 = when {
                    touchesRightBorder -> VP - dw
                    touchesLeftBorder -> 0
                    else -> (VP - dw) / 2
                }
                val dy0 = VP - dh
                outRgbaPx = IntArray(VP_N)
                val bustMono = FloatArray(VP_N)
                for (yy in 0 until dh) {
                    for (xx in 0 until dw) {
                        val aVal = upSil[yy * dw + xx]
                        if (aVal <= 0.01f) continue
                        val gi = (dy0 + yy) * VP + (dx0 + xx)
                        outRgbaPx[gi] = Color.argb((aVal * 255f).roundToInt().coerceIn(1, 255), 255, 255, 255)
                        bustMono[gi] = aVal * 255f
                    }
                }
                if (touchesRightBorder && dw >= 8) {
                    for (yy in 0 until VP) {
                        var lastX = -1
                        for (xx in (VP - 1) downTo (VP - 8)) if (((outRgbaPx[yy * VP + xx] ushr 24) and 0xFF) >= 96) { lastX = xx; break }
                        if (lastX in (VP - 8) until (VP - 1)) {
                            for (xx in (lastX + 1) until VP) { outRgbaPx[yy * VP + xx] = outRgbaPx[yy * VP + lastX]; bustMono[yy * VP + xx] = bustMono[yy * VP + lastX] }
                        }
                    }
                } else if (touchesLeftBorder && dw >= 8) {
                    for (yy in 0 until VP) {
                        var firstX = -1
                        for (xx in 0..7) if (((outRgbaPx[yy * VP + xx] ushr 24) and 0xFF) >= 96) { firstX = xx; break }
                        if (firstX in 1..7) {
                            for (xx in 0 until firstX) { outRgbaPx[yy * VP + xx] = outRgbaPx[yy * VP + firstX]; bustMono[yy * VP + xx] = bustMono[yy * VP + firstX] }
                        }
                    }
                }
                outMono342 = bustMono
                finalBleed = true
                finalLeftBleed = touchesLeftBorder
            } else {
                val erCore = erode(cleanBin, VP, VP, 1)
                val coreSample = if (erCore.any { it }) erCore else cleanBin
                val activeLums = ArrayList<Float>()
                val activeChrs = ArrayList<Float>()
                for (i in 0 until VP_N) if (coreSample[i]) { activeLums.add(lumAll[i]); activeChrs.add(chrAll[i]) }

                val medLum = medianFloat(activeLums)
                val medChr = medianFloat(activeChrs)
                val stdLum = stdFloat(activeLums)
                val isPureWhiteSingleLogo = medLum > 205f && medChr < 28f && stdLum < 42f
                val isDarkStampWithWhiteKnockout = medLum < 55f && medChr < 28f && stdLum >= 42f
                val isSingleToneLogo = isPureWhiteSingleLogo || (medLum < 55f && medChr < 28f && stdLum < 42f) || stdLum < 32f

                if (isPureWhiteSingleLogo) {
                    // Clean pure-white single-tone logo (#42 小蚕惠生活!): reconstruct crisp pure-white strokes
                    // without unmixing muddy background/wave colors into enclosed counter holes in Dark mode!
                    val cleanW = FloatArray(VP_N) {
                        if (guard[it]) ((rawLogoAlpha342[it] / 255f - 0.08f) / 0.42f).coerceIn(0f, 1f) else 0f
                    }
                    val smW = levelSetSmoothAlpha(gaussianBlurFloat(cleanW, VP, VP, r = 1, passes = 1), VP, VP, thresh = 0.44f, aaHalfWidth = 0.52f)
                    for (i in 0 until VP_N) {
                        val aVal = if (guard[i]) smW[i] else 0f
                        if (aVal > 0.015f) {
                            outRgbaPx[i] = Color.argb((aVal * 255f).roundToInt().coerceIn(1, 255), 255, 255, 255)
                        }
                    }
                    outMono342 = FloatArray(VP_N) { if (guard[it]) smW[it] * 255f else 0f }
                } else {
                    for (i in 0 until VP_N) {
                        val a = rawLogoAlpha342[i]
                        if (a < 10f) continue
                        val aFloat = (a / 255f).coerceIn(0f, 1f)
                        val c = px[i]
                        if (lumAll[i] > 224f && chrAll[i] < 30f) {
                            outRgbaPx[i] = Color.argb(a.roundToInt().coerceIn(1, 255), 255, 255, 255)
                        } else if (lumAll[i] < 45f && chrAll[i] < 28f && 0.299f * topR + 0.587f * topG + 0.114f * topB > 120f) {
                            outRgbaPx[i] = Color.argb(a.roundToInt().coerceIn(1, 255), 18, 18, 22)
                        } else {
                            val invA = 1f - aFloat
                            val denom = aFloat.coerceAtLeast(0.30f)
                            val ur = ((Color.red(c) - invA * brandBgR[i]) / denom).roundToInt().coerceIn(0, 255)
                            val ug = ((Color.green(c) - invA * brandBgG[i]) / denom).roundToInt().coerceIn(0, 255)
                            val ub = ((Color.blue(c) - invA * brandBgB[i]) / denom).roundToInt().coerceIn(0, 255)
                            outRgbaPx[i] = Color.argb(a.roundToInt().coerceIn(1, 255), ur, ug, ub)
                        }
                    }

                    outMono342 = if (isDarkStampWithWhiteKnockout) {
                        // Preserve negative-space white letters inside dark stamp boxes alongside dark wordmarks (#05 卡游 "[K]AYOU"!)
                        FloatArray(VP_N) { idx ->
                            val sil = ((rawLogoAlpha342[idx] / 255f - 0.06f) / 0.38f).coerceIn(0f, 1f)
                            val darkFrac = 1f - ((lumAll[idx] - 110f) / 105f).coerceIn(0f, 1f)
                            sil * darkFrac * 255f
                        }
                    } else if (isSingleToneLogo) {
                        FloatArray(VP_N) { (((rawLogoAlpha342[it] / 255f - 0.06f) / 0.38f).coerceIn(0f, 1f)) * 255f }
                    } else {
                        val softSil = FloatArray(VP_N) { (rawLogoAlpha342[it] / 255f).coerceIn(0f, 1f) }
                        computeSegmentedPlateTonalAlpha(
                            px, lumAll, chrAll, cleanBin, softSil, brandBgR, brandBgG, brandBgB,
                            isWhitePlate = false, isBottomBleed = false,
                        ).first
                    }
                }
            }
        }

        var cleanTopCol = Color.rgb(topR.roundToInt().coerceIn(0, 255), topG.roundToInt().coerceIn(0, 255), topB.roundToInt().coerceIn(0, 255))
        var cleanBotCol = Color.rgb(midR.roundToInt().coerceIn(0, 255), midG.roundToInt().coerceIn(0, 255), midB.roundToInt().coerceIn(0, 255))
        val vivFromMascot = extractVibrantFromPixels(px, cleanBin)
        val brandCol = vibrantOrNull(cleanTopCol) ?: vibrantOrNull(cleanBotCol) ?: vivFromMascot
        // When a 3D pastel mascot (#09 盒马 ice-blue hippo!) had a pale near-white sky header above a bright promo banner,
        // deepen ART+ recbg using the mascot's own vivid brand hue (#0E7FE8 -> #0A62C4) so the pastel mascot pops with crisp contrast!
        if (is3DMascotAboveBanner && vivFromMascot != null && (0.299f * topR + 0.587f * topG + 0.114f * topB) > 210f) {
            val subLs = ArrayList<Float>()
            for (i in 0 until VP_N step 3) if (cleanBin[i]) subLs.add(lumAll[i])
            if (subLs.size > 40 && medianFloat(subLs) > 155f) {
                val okV = ColorMath.argbToOklch(vivFromMascot)
                cleanTopCol = ColorMath.oklchToArgb(ColorMath.Oklch(0.62, okV.c.coerceIn(0.12, 0.19), okV.hRad))
                cleanBotCol = ColorMath.oklchToArgb(ColorMath.Oklch(0.52, okV.c.coerceIn(0.14, 0.20), okV.hRad))
            }
        }

        val allTags = ArrayList<String>().apply {
            add("底部促销横幅")
            if (topPromoCutRy > 0) add("顶部促销角标")
            addAll(extraTags)
        }
        return AiAnalysis(
            fgRgba342 = Bitmap.createBitmap(outRgbaPx, VP, VP, Bitmap.Config.ARGB_8888),
            monoAlpha432 = embed342Into432(outMono342),
            plateTopColor = cleanTopCol,
            plateBotColor = cleanBotCol,
            brandColorOrNull = brandCol,
            bottomBleed = finalBleed,
            leftBleed = finalLeftBleed,
            isFullBleedIllustration = false,
            glyphScale = 1.0f,
            strategy = "banner_stripped_logo",
            detectedClutterTags = allTags.distinct(),
        )
    }

    // -----------------------------------------------------------------------
    // v3.0 Discrete Flat Alpha Tiers + 8-Bit Tonal Mappers
    // -----------------------------------------------------------------------

    private fun computeFgLayerTonalAlpha(
        px: IntArray,
        softSil: FloatArray,
        hasBg: Boolean,
        bgMedR: Float,
        bgMedG: Float,
        bgMedB: Float,
    ): Pair<FloatArray, String> {
        val n = px.size
        val lum = FloatArray(n)
        val chroma = FloatArray(n)
        val activeBin = BooleanArray(n)
        val activeLums = ArrayList<Float>()

        for (i in 0 until n) {
            val c = px[i]
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            lum[i] = l
            chroma[i] = maxOf(r, g, b) - minOf(r, g, b)
            if (softSil[i] > 0.5f) {
                activeBin[i] = true
                activeLums.add(l)
            }
        }
        if (activeLums.size < 20) return FloatArray(n) { softSil[it] * 255f } to "flat"

        val lumStd = stdFloat(activeLums)
        activeLums.sort()
        val p10 = activeLums[(activeLums.size * 0.10f).toInt()]
        val p50 = activeLums[(activeLums.size * 0.50f).toInt()]
        val p90 = activeLums[(activeLums.size * 0.90f).toInt().coerceAtMost(activeLums.size - 1)]

        if (lumStd < 18f && (p90 - p10) < 40f) {
            return FloatArray(n) { (((softSil[it] - 0.10f) / 0.36f).coerceIn(0f, 1f)) * 255f } to "solid"
        }

        val bgMedLum = 0.299f * bgMedR + 0.587f * bgMedG + 0.114f * bgMedB
        val bgIsDark = hasBg && bgMedLum < 85f && maxOf(bgMedR, bgMedG, bgMedB) < 120f
        if (bgIsDark && p90 > 180f) {
            val span = max(25f, p90 - p10)
            val out = FloatArray(n) { i ->
                if (softSil[i] <= 0f) 0f
                else {
                    val c = px[i]
                    val normBright = ((lum[i] - p10) / span).coerceIn(0f, 1f)
                    val tonal = 153f + 102f * normBright
                    val dToBg = pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), bgMedR, bgMedG, bgMedB)
                    // Only carve dark grooves on opaque interior pixels (>0.85) so anti-aliased text edges (#66 NeriPlayer) stay crisp!
                    val grooveVis = if (softSil[i] > 0.85f) ((dToBg - 28f) / 22f).coerceIn(0f, 1f) else 1f
                    val hardSil = ((softSil[i] - 0.08f) / 0.42f).coerceIn(0f, 1f)
                    (tonal * grooveVis * hardSil).coerceIn(0f, 255f)
                }
            }
            return out to "bright_on_dark_fg"
        }

        val side = sqrt(n.toDouble()).roundToInt()
        val filled = fillHoles(activeBin, side, side)
        var filledArea = 0; var holeArea = 0
        for (i in 0 until n) if (filled[i]) { filledArea++; if (!activeBin[i]) holeArea++ }
        val holeRatio = holeArea.toFloat() / max(1, filledArea).toFloat()
        val er5 = erode(activeBin, side, side, 5)
        val perimLums = ArrayList<Float>()
        for (i in 0 until n) if (activeBin[i] && !er5[i]) perimLums.add(lum[i])
        val perimMedLum = if (perimLums.size > 20) medianFloat(perimLums) else p50
        val darkFeatureRatio = activeLums.count { it < 90f }.toFloat() / activeLums.size.toFloat()

        if (perimMedLum > 215f && p50 > 200f && holeRatio < 0.04f && darkFeatureRatio >= 0.015f) {
            val lumBlur = boxBlurFloat(lum, side, side, 5)
            val xs = floatArrayOf(0f, 0.12f, 0.35f, 0.65f, 1.0f)
            val ys = floatArrayOf(115f, 128f, 195f, 248f, 255f)
            return FloatArray(n) { i ->
                if (softSil[i] <= 0f) 0f
                else {
                    val ld = (lum[i] + 0.40f * (lum[i] - lumBlur[i])).coerceIn(0f, 255f)
                    (interp1D(1f - ld / 255f, xs, ys) * softSil[i]).coerceIn(0f, 255f)
                }
            } to "tonal_light_mascot"
        }

        val p05 = activeLums[(activeLums.size * 0.05f).toInt()]
        val p99 = activeLums[(activeLums.size * 0.99f).toInt().coerceAtMost(activeLums.size - 1)]
        val span = max(22f, p99 - p05)
        val cutBase = max(236f, p50 + 52f)
        return FloatArray(n) { i ->
            if (softSil[i] <= 0f) 0f
            else {
                // Use p99..p05 span so multi-tier overlapping marks (#30 PayPal 191/231/255) preserve all 3 tonal tiers!
                var t = 140f + 115f * ((p99 - lum[i]) / span).coerceIn(0f, 1f)
                if (p50 < 185f) {
                    val cf = ((lum[i] - cutBase) / 16f).coerceIn(0f, 1f) * ((26f - chroma[i]) / 16f).coerceIn(0f, 1f)
                    t *= (1f - cf)
                }
                (t * softSil[i]).coerceIn(0f, 255f)
            }
        } to "multitone_graphic"
    }

    private fun tryQuantizeDiscreteGraphicTiers(
        px: IntArray,
        lum: FloatArray,
        chroma: FloatArray,
        active: BooleanArray,
        softSil: FloatArray,
        isWhitePlate: Boolean,
        isBottomBleed: Boolean,
    ): Pair<FloatArray, String>? {
        val totalActive = active.count { it }
        if (totalActive < 40 || isBottomBleed) return null

        val er3 = erode(active, VP, VP, 3)
        val perimL = ArrayList<Float>(); val perimC = ArrayList<Float>(); val allL = ArrayList<Float>(totalActive)
        for (i in 0 until VP_N) if (active[i]) {
            allL.add(lum[i])
            if (!er3[i]) { perimL.add(lum[i]); perimC.add(chroma[i]) }
        }
        allL.sort()
        // Two-half opposite-hue vivid emblem on a white plate (#28 腾讯地图: NE red half = 255, SW blue half = 142, ignoring 3D specular bevel!):
        if (isWhitePlate && totalActive >= 1200) {
            var redHalfCnt = 0; var blueHalfCnt = 0
            for (i in 0 until VP_N) if (active[i]) {
                val cc = px[i]
                val rr = Color.red(cc); val bb = Color.blue(cc)
                if (rr > bb + 55 && chroma[i] > 75f) redHalfCnt++
                else if (bb > rr + 55 && chroma[i] > 75f) blueHalfCnt++
            }
            if (redHalfCnt >= totalActive * 0.28f && blueHalfCnt >= totalActive * 0.28f && (redHalfCnt + blueHalfCnt) >= totalActive * 0.78f) {
                val redInd = FloatArray(VP_N) { idx ->
                    val cc = px[idx]
                    if (active[idx] && Color.red(cc) >= Color.blue(cc)) 1f else 0f
                }
                val redSm = levelSetSmoothAlpha(gaussianBlurFloat(redInd, VP, VP, r = 1, passes = 2), VP, VP)
                val outCompass = FloatArray(VP_N) { idx ->
                    if (softSil[idx] <= 0f) 0f else ((142f + 113f * redSm[idx]) * softSil[idx]).coerceIn(0f, 255f)
                }
                return outCompass to "discrete_2tier"
            }
        }

        // Bimodal Black-and-White Pop-Art Badge (e.g. #60 红果免费漫剧: crisp white play badge + black inner play symbol + black 3D comic extrusion!):
        // Map white front plate -> 255, enclosed inner black play symbol -> 0 (punchout!), outer black 3D shadow rim -> 140!
        var bwDarkCnt = 0; var bwWhiteCnt = 0; var bwMidCnt = 0
        for (i in 0 until VP_N) if (active[i]) {
            val l = lum[i]; val ch = chroma[i]
            if (l < 55f && ch < 26f) bwDarkCnt++
            else if (l > 212f && ch < 32f) bwWhiteCnt++
            else if (l in 65f..195f || ch >= 36f) bwMidCnt++
        }
        if (bwDarkCnt >= totalActive * 0.16f && bwWhiteCnt >= totalActive * 0.24f && bwMidCnt < totalActive * 0.14f) {
            val whiteFace = BooleanArray(VP_N) { active[it] && lum[it] > 198f && chroma[it] < 36f }
            val blkFace = BooleanArray(VP_N) { active[it] && lum[it] < 75f && chroma[it] < 28f }
            val dilWF = dilate(whiteFace, VP, VP, 2)
            var wfPerim = 0; var wfTouchBlk = 0
            for (i in 0 until VP_N) if (dilWF[i] && !whiteFace[i]) { wfPerim++; if (blkFace[i]) wfTouchBlk++ }
            if (wfPerim >= 40 && wfTouchBlk >= wfPerim * 0.58f) {
                val whiteFilled = fillHoles(whiteFace, VP, VP)
                val outerDarkRim = BooleanArray(VP_N) { active[it] && !whiteFilled[it] && lum[it] < 85f && chroma[it] < 32f }
                val wSil = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(VP_N) { if (whiteFace[it]) 1f else 0f }, VP, VP, r = 1, passes = 3), VP, VP)
                val rSil = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(VP_N) { if (outerDarkRim[it]) 1f else 0f }, VP, VP, r = 1, passes = 3), VP, VP)
                val outPop = FloatArray(VP_N) { i ->
                    ((wSil[i] * 255f + rSil[i] * 140f) * softSil[i]).coerceIn(0f, 255f)
                }
                return outPop to "discrete_popart_2tier"
            } else if (!isWhitePlate) {
                // Bimodal black-and-white mascot/animal on colored plate (#05 斑马AI学 zebra: white fur = 255, enclosed eyes & mouth = 0, black stripes/snout/ears = 132!)
                val whiteFilled = fillHoles(whiteFace, VP, VP)
                val enclosedFeat = BooleanArray(VP_N) { whiteFilled[it] && !whiteFace[it] && (blkFace[it] || chroma[it] > 75f) }
                val wSil = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(VP_N) { if (whiteFilled[it]) 1f else 0f }, VP, VP, r = 1, passes = 2), VP, VP)
                val eyeSil = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(VP_N) { if (enclosedFeat[it]) 1f else 0f }, VP, VP, r = 1, passes = 1), VP, VP)
                val outZebra = FloatArray(VP_N) { i ->
                    if (softSil[i] <= 0.01f) 0f
                    else (((132f + 123f * wSil[i]) * (1f - eyeSil[i])) * softSil[i]).coerceIn(0f, 255f)
                }
                return outZebra to "discrete_2tier"
            }
        }

        if (perimL.size > 40 && medianFloat(perimL) < 85f && medianFloat(perimC) < 95f && allL[(allL.size * 0.75f).toInt()] > 135f) {
            return null
        }

        // Only punch pure-white cutouts when on a WHITE plate OR when the subject is NOT a pure-white mascot/emblem body on a colored plate
        // (protects #32 菜鸟's white astronaut helmet AND #04 京东金融's white Joy face from X-ray negative inversion in Monet!)
        var perimWhiteCnt = 0
        for (i in 0 until VP_N) if (active[i] && !er3[i] && lum[i] > 230f && chroma[i] < 24f) perimWhiteCnt++
        val perimIsWhiteBody = !isWhitePlate && (
            (perimL.isNotEmpty() && perimWhiteCnt > perimL.size * 0.24f) ||
                bwWhiteCnt > totalActive * 0.28f
            )

        val whiteCut = FloatArray(VP_N) { i ->
            if (perimIsWhiteBody) 0f
            else ((lum[i] - 231f) / 14f).coerceIn(0f, 1f) * ((23f - chroma[i]) / 12f).coerceIn(0f, 1f)
        }
        val auxGray = BooleanArray(VP_N) { i -> isWhitePlate && active[i] && chroma[i] < 18f && lum[i] in 165f..236f }
        val coreMask = BooleanArray(VP_N) { i -> active[i] && whiteCut[i] < 0.5f && !auxGray[i] }
        val strictCore = BooleanArray(VP_N) { i -> active[i] && whiteCut[i] < 0.08f && !auxGray[i] }
        val coreEr3 = erode(strictCore, VP, VP, 3)
        val coreEr2 = erode(coreMask, VP, VP, 2)
        val sampleMask = when {
            coreEr3.count { it } >= 60 -> coreEr3
            coreEr2.count { it } >= 60 -> coreEr2
            else -> coreMask
        }

        val ptsIdx = ArrayList<Int>()
        for (i in 0 until VP_N) if (sampleMask[i]) ptsIdx.add(i)
        if (ptsIdx.size < 40) return null

        val step = max(1, ptsIdx.size / 3000)
        val subR = ArrayList<Float>(); val subG = ArrayList<Float>(); val subB = ArrayList<Float>()
        for (k in 0 until ptsIdx.size step step) {
            val c = px[ptsIdx[k]]
            subR.add(Color.red(c).toFloat()); subG.add(Color.green(c).toFloat()); subB.add(Color.blue(c).toFloat())
        }
        val nPts = subR.size

        val centers = ArrayList<FloatArray>()
        centers.add(floatArrayOf(medianFloat(subR), medianFloat(subG), medianFloat(subB)))
        repeat(2) {
            val minDists = FloatArray(nPts)
            for (p in 0 until nPts) {
                var md = Float.MAX_VALUE
                for (ctr in centers) {
                    val d = pdist(subR[p], subG[p], subB[p], ctr[0], ctr[1], ctr[2])
                    if (d < md) md = d
                }
                minDists[p] = md
            }
            val sortedD = minDists.sorted()
            if (sortedD[(nPts * 0.92f).toInt()] < 19f) return@repeat
            val p88 = sortedD[(nPts * 0.88f).toInt()]
            val fr = ArrayList<Float>(); val fg = ArrayList<Float>(); val fb = ArrayList<Float>()
            for (p in 0 until nPts) if (minDists[p] >= p88) { fr.add(subR[p]); fg.add(subG[p]); fb.add(subB[p]) }
            val newC = floatArrayOf(medianFloat(fr), medianFloat(fg), medianFloat(fb))
            if (centers.minOf { pdist(newC[0], newC[1], newC[2], it[0], it[1], it[2]) } >= 19f) {
                centers.add(newC)
            }
        }

        val assign = IntArray(nPts)
        repeat(8) {
            for (p in 0 until nPts) {
                var bestK = 0; var bestD = Float.MAX_VALUE
                for (k in centers.indices) {
                    val d = pdist(subR[p], subG[p], subB[p], centers[k][0], centers[k][1], centers[k][2])
                    if (d < bestD) { bestD = d; bestK = k }
                }
                assign[p] = bestK
            }
            for (k in centers.indices) {
                val kr = ArrayList<Float>(); val kg = ArrayList<Float>(); val kb = ArrayList<Float>()
                for (p in 0 until nPts) if (assign[p] == k) { kr.add(subR[p]); kg.add(subG[p]); kb.add(subB[p]) }
                if (kr.isNotEmpty()) centers[k] = floatArrayOf(medianFloat(kr), medianFloat(kg), medianFloat(kb))
            }
        }

        val gradFull = FloatArray(VP_N)
        for (y in 2 until VP - 2) {
            val ro = y * VP
            for (x in 2 until VP - 2) {
                val i = ro + x
                val cu = px[i - 2 * VP]; val cd = px[i + 2 * VP]
                val cl = px[i - 2]; val cr = px[i + 2]
                val dv = pdist(Color.red(cd).toFloat(), Color.green(cd).toFloat(), Color.blue(cd).toFloat(), Color.red(cu).toFloat(), Color.green(cu).toFloat(), Color.blue(cu).toFloat())
                val dh = pdist(Color.red(cr).toFloat(), Color.green(cr).toFloat(), Color.blue(cr).toFloat(), Color.red(cl).toFloat(), Color.green(cl).toFloat(), Color.blue(cl).toFloat())
                gradFull[i] = max(dv, dh)
            }
        }

        val lblInit = IntArray(VP_N)
        val countsInit = IntArray(centers.size)
        for (i in 0 until VP_N) {
            if (!coreMask[i]) continue
            val c = px[i]
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            var bestK = 0; var bestD = Float.MAX_VALUE
            for (k in centers.indices) {
                val d = pdist(r, g, b, centers[k][0], centers[k][1], centers[k][2])
                if (d < bestD) { bestD = d; bestK = k }
            }
            lblInit[i] = bestK
            countsInit[bestK]++
        }
        val totalCore = max(1, countsInit.sum())
        val order = centers.indices.sortedByDescending { countsInit[it] }
        val keepC = ArrayList<FloatArray>()
        val keepIdx = ArrayList<Int>()
        for (k in order) {
            if (countsInit[k].toFloat() / totalCore.toFloat() < 0.045f) continue
            var merged = false
            for (idx in keepC.indices) {
                val qc = keepC[idx]; val qi = keepIdx[idx]
                val cdist = pdist(centers[k][0], centers[k][1], centers[k][2], qc[0], qc[1], qc[2])
                if (cdist < 18.5f) { merged = true; break }
                if (cdist < 42f) {
                    val dilK = dilate(BooleanArray(VP_N) { coreMask[it] && lblInit[it] == k }, VP, VP, 2)
                    val seamG = ArrayList<Float>()
                    for (i in 0 until VP_N) if (dilK[i] && coreMask[i] && lblInit[i] == qi) seamG.add(gradFull[i])
                    if (seamG.size >= 15 && medianFloat(seamG) < 11f) { merged = true; break }
                }
            }
            if (!merged) { keepC.add(centers[k]); keepIdx.add(k) }
        }
        if (keepC.isEmpty()) keepC.add(centers[0])

        val errs = ArrayList<Float>(nPts)
        for (p in 0 until nPts) errs.add(keepC.minOf { pdist(subR[p], subG[p], subB[p], it[0], it[1], it[2]) })
        errs.sort()
        if (medianFloat(errs) > 19f || errs[(errs.size * 0.85f).toInt()] > 34f) return null

        val kLen = keepC.size
        val lblC = IntArray(VP_N)
        val countsC = IntArray(kLen)
        val dImg = Array(kLen) { FloatArray(VP_N) }
        for (i in 0 until VP_N) {
            val c = px[i]
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            var bk = 0; var bd = Float.MAX_VALUE
            for (k in 0 until kLen) {
                val d = pdist(r, g, b, keepC[k][0], keepC[k][1], keepC[k][2])
                dImg[k][i] = d
                if (d < bd) { bd = d; bk = k }
            }
            lblC[i] = bk
            if (coreMask[i]) countsC[bk]++
        }
        val cLums = FloatArray(kLen) { k -> 0.299f * keepC[k][0] + 0.587f * keepC[k][1] + 0.114f * keepC[k][2] }
        val cChrs = FloatArray(kLen) { k -> maxOf(keepC[k][0], keepC[k][1], keepC[k][2]) - minOf(keepC[k][0], keepC[k][1], keepC[k][2]) }
        val tierVals = FloatArray(kLen) { 255f }

        if (kLen == 2) {
            val bigK = if (countsC[0] >= countsC[1]) 0 else 1
            val smlK = 1 - bigK
            // On a colored plate (#24 美柚 white grapefruit rind + central heart + "MeetYou" = 255, pink grapefruit segments = 132!),
            // pure-white graphic structure/text is ALWAYS the brightest primary Monet tier (255)!
            if (!isWhitePlate && cLums[smlK] > 232f && cChrs[smlK] < 28f && cLums[bigK] < 195f) {
                tierVals[smlK] = 255f; tierVals[bigK] = 132f
            } else if (!isWhitePlate && cLums[bigK] > 232f && cChrs[bigK] < 28f && cLums[smlK] < 195f) {
                tierVals[bigK] = 255f; tierVals[smlK] = 132f
            } else if (countsC[bigK] >= 2 * max(1, countsC[smlK])) {
                if (isWhitePlate && cLums[bigK] > 208f && cChrs[bigK] < 16f) {
                    tierVals[bigK] = 0f; tierVals[smlK] = 255f
                } else if (cLums[bigK] > 195f && cLums[smlK] < cLums[bigK] - 30f && isWhitePlate) {
                    tierVals[smlK] = 255f; tierVals[bigK] = 165f
                } else {
                    tierVals[bigK] = 255f
                    val smlM = BooleanArray(VP_N) { coreMask[it] && lblC[it] == smlK }
                    val dilSml = dilate(smlM, VP, VP, 3)
                    var touchBig = 0; var perimSml = 0
                    for (i in 0 until VP_N) if (dilSml[i] && !smlM[i]) { perimSml++; if (coreMask[i] && lblC[i] == bigK) touchBig++ }
                    val touchRatio = touchBig.toFloat() / max(1, perimSml).toFloat()
                    tierVals[smlK] = if (cLums[smlK] < cLums[bigK] - 20f && touchRatio > 0.55f) 108f else 153f
                }
            } else {
                val dkK = if (cLums[0] <= cLums[1]) 0 else 1
                tierVals[dkK] = 255f; tierVals[1 - dkK] = 153f
            }
        } else if (kLen >= 3) {
            val sizeOrd = (0 until kLen).sortedByDescending { countsC[it] }
            // Only punch interior pale canvas discs (#19 Komikku enclosed inside a vivid outer ring), NEVER warm peach human heads (#10 凯叔讲故事!)
            var topPerimCnt = 0; var allPerimCnt = 0
            for (i in 0 until VP_N) if (active[i] && !er3[i]) {
                allPerimCnt++
                if (lblC[i] == sizeOrd[0]) topPerimCnt++
            }
            val isEnclosedCanvasDisc = allPerimCnt > 20 && topPerimCnt < allPerimCnt * 0.32f
            if (isWhitePlate && countsC[sizeOrd[0]] >= 1.25f * max(1, countsC[sizeOrd[1]]) && cLums[sizeOrd[0]] > 208f && cChrs[sizeOrd[0]] < 44f && (cChrs[sizeOrd[0]] < 15f || isEnclosedCanvasDisc)) {
                // Pale pastel/near-white interior canvas disc inside an emblem (#19 Komikku pale pink disc around "こ"):
                // Punch canvas disc to 0 (matching #1 Animeko), keep vivid primary ring + glyph at 255, and 3D shadow rim at 148!
                tierVals[sizeOrd[0]] = 0f
                val rem = sizeOrd.drop(1)
                val hasVividAndDarkRim = rem.any { cChrs[it] > 80f } && rem.any { cLums[it] < 55f }
                if (hasVividAndDarkRim) {
                    for (rk in rem) tierVals[rk] = if (cChrs[rk] > 80f) 255f else 148f
                } else {
                    val remLum = rem.sortedBy { cLums[it] }
                    tierVals[remLum[0]] = 255f
                    for (rk in remLum.drop(1)) tierVals[rk] = 153f
                }
            } else if (!isWhitePlate && cLums[sizeOrd[0]] > 228f && cChrs[sizeOrd[0]] < 28f) {
                // Dominant pure-white mascot/emblem on a colored plate (#04 京东金融 white Joy = 255, gold coin = 228, red bubble/collar = 128, dark eyes = 0!):
                val lumDesc = (0 until kLen).sortedByDescending { cLums[it] }
                for ((idxD, k) in lumDesc.withIndex()) {
                    tierVals[k] = when {
                        cLums[k] > 232f && cChrs[k] < 28f -> 255f
                        cLums[k] > 195f -> 228f
                        cLums[k] < 65f && cChrs[k] < 42f -> 0f
                        idxD == kLen - 1 -> 128f
                        else -> 148f
                    }
                }
            } else if (countsC[sizeOrd[0]] >= 1.75f * max(1, countsC[sizeOrd[1]])) {
                val hasDarkAndLightRem = sizeOrd.drop(1).any { cLums[it] < 48f && cChrs[it] < 38f } &&
                    sizeOrd.drop(1).any { cLums[it] > 180f }
                if (hasDarkAndLightRem && cLums[sizeOrd[0]] in 52f..170f && cChrs[sizeOrd[0]] > 90f) {
                    // Vivid torso/heart + dark hat/eyes + bright skin/text (#04 舅舅家: bright face/"舅"=255, red heart=178, black hat/eyes=98!)
                    val lumDesc = (0 until kLen).sortedByDescending { cLums[it] }
                    val preset = floatArrayOf(255f, 178f, 98f)
                    for ((idxD, k) in lumDesc.withIndex()) tierVals[k] = preset[min(idxD, 2)]
                } else if (cLums[sizeOrd[0]] > 195f) {
                    val lumOrd = (0 until kLen).sortedBy { cLums[it] }
                    val preset = floatArrayOf(255f, 204f, 153f)
                    for ((idxL, k) in lumOrd.withIndex()) tierVals[k] = preset[min(idxL, 2)]
                } else {
                    tierVals[sizeOrd[0]] = 255f
                    val rem = sizeOrd.drop(1).sortedBy { cLums[it] }
                    tierVals[rem[0]] = 204f
                    for (rk in rem.drop(1)) tierVals[rk] = 153f
                }
            } else {
                val lumOrd = (0 until kLen).sortedBy { cLums[it] }
                val preset = floatArrayOf(255f, 196f, 145f)
                for ((idxL, k) in lumOrd.withIndex()) tierVals[k] = preset[min(idxL, 2)]
            }
        }

        // On colored plates with a dominant pure-white emblem body (#03 Zalo white speech bubble w/ blue "Zalo" text inside, #11 作业帮 notepad!),
        // punch ONLY genuinely enclosed interior text/symbols ("100") to 0 while keeping outer header/cap bands (#11 yellow notepad header!) at 148!
        if (!isWhitePlate && kLen >= 2) {
            val topIdx = (0 until kLen).maxByOrNull { countsC[it] } ?: 0
            if (countsC[topIdx] >= countsC.sum() * 0.62f && cLums[topIdx] > 228f && cChrs[topIdx] < 24f) {
                var anyInteriorHole = false
                val punchCluster = BooleanArray(kLen)
                for (k in 0 until kLen) {
                    if (k == topIdx) continue
                    val kMask = BooleanArray(VP_N) { active[it] && lblC[it] == k }
                    val dilK = dilate(kMask, VP, VP, 3)
                    var touchWhite = 0; var touchExt = 0; var perimK = 0
                    for (i in 0 until VP_N) {
                        if (dilK[i] && !kMask[i]) {
                            perimK++
                            if (!active[i]) touchExt++
                            else if (lblC[i] == topIdx) touchWhite++
                        }
                    }
                    if (perimK > 10 && touchWhite >= perimK * 0.72f && touchExt <= perimK * 0.08f) {
                        punchCluster[k] = true
                        anyInteriorHole = true
                    }
                }
                if (anyInteriorHole) {
                    for (k in 0 until kLen) {
                        tierVals[k] = when {
                            k == topIdx -> 255f
                            punchCluster[k] -> 0f
                            else -> 148f
                        }
                    }
                }
            }
        }

        // Smooth each discrete tier's spatial indicator with a 3-pass isotropic Gaussian + level-set partition of unity
        // so curved internal seams (#1 Animeko ring, #18 Komikku, #47 坚果云) are 100% stair-free while flat plateaus stay crisp!
        val smoothTierInd = Array(kLen) { k ->
            val rawInd = FloatArray(VP_N) { i -> if (lblC[i] == k) 1f else 0f }
            val phiK = gaussianBlurFloat(rawInd, VP, VP, r = 1, passes = 3)
            levelSetSmoothAlpha(phiK, VP, VP, thresh = 0.50f, aaHalfWidth = 0.65f)
        }
        // Punch enclosed dark mascot eyes/nose/mouth (< 8% area, lum < 68) inside a pure-white body on colored plates (#04 京东金融 Joy eyes/smile!)
        val darkFacialCut = if (perimIsWhiteBody && !isWhitePlate) {
            val whiteBody = BooleanArray(VP_N) { active[it] && lum[it] > 224f && chroma[it] < 32f }
            val whiteBodyFilled = fillHoles(dilate(whiteBody, VP, VP, 2), VP, VP)
            val dkRaw = BooleanArray(VP_N) { active[it] && whiteBodyFilled[it] && lum[it] < 72f && chroma[it] < 45f }
            val dkCnt = dkRaw.count { it }
            if (dkCnt in 25..(totalActive * 0.10f).toInt()) {
                val phiDk = gaussianBlurFloat(FloatArray(VP_N) { if (dkRaw[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
                levelSetSmoothAlpha(phiDk, VP, VP, thresh = 0.46f, aaHalfWidth = 0.58f)
            } else null
        } else null

        val hasZeroPunchTier = tierVals.any { it == 0f }
        val out = FloatArray(VP_N)
        for (i in 0 until VP_N) {
            if (softSil[i] <= 0f) continue
            if (auxGray[i] && !hasZeroPunchTier) {
                out[i] = (135f * softSil[i] * (1f - whiteCut[i])).coerceIn(0f, 255f)
                continue
            }
            var wSum = 0f; var tSum = 0f
            for (k in 0 until kLen) {
                val w = smoothTierInd[k][i] + 1e-4f
                wSum += w; tSum += w * tierVals[k]
            }
            val eyeFactor = if (darkFacialCut != null) (1f - darkFacialCut[i]) else 1f
            out[i] = ((tSum / max(1e-6f, wSum)) * (1f - whiteCut[i]) * eyeFactor * softSil[i]).coerceIn(0f, 255f)
        }
        return out to "discrete_${kLen}tier"
    }

    private fun computeSegmentedPlateTonalAlpha(
        px: IntArray,
        lum: FloatArray,
        chroma: FloatArray,
        active: BooleanArray,
        softSil: FloatArray,
        bgR: FloatArray,
        bgG: FloatArray,
        bgB: FloatArray,
        isWhitePlate: Boolean,
        isBottomBleed: Boolean,
    ): Pair<FloatArray, String> {
        val activeLums = ArrayList<Float>()
        val activeBgLums = ArrayList<Float>()
        val activeBgChromas = ArrayList<Float>()
        var subjMinY = VP; var subjMaxY = 0
        for (i in 0 until VP_N) {
            if (active[i]) {
                val y = i / VP
                if (y < subjMinY) subjMinY = y; if (y > subjMaxY) subjMaxY = y
                activeLums.add(lum[i])
                activeBgLums.add(0.299f * bgR[i] + 0.587f * bgG[i] + 0.114f * bgB[i])
                activeBgChromas.add(maxOf(bgR[i], bgG[i], bgB[i]) - minOf(bgR[i], bgG[i], bgB[i]))
            }
        }
        if (activeLums.size < 20) return FloatArray(VP_N) { softSil[it] * 255f } to "flat"

        tryQuantizeDiscreteGraphicTiers(px, lum, chroma, active, softSil, isWhitePlate, isBottomBleed)?.let { return it }

        val lumStd = stdFloat(activeLums)
        activeLums.sort()
        val p10 = activeLums[(activeLums.size * 0.10f).toInt()]
        val p50 = activeLums[(activeLums.size * 0.50f).toInt()]
        val p90 = activeLums[(activeLums.size * 0.90f).toInt().coerceAtMost(activeLums.size - 1)]

        if (lumStd < 16f && (p90 - p10) < 35f) return FloatArray(VP_N) { softSil[it] * 255f } to "solid"

        val bgMedChroma = medianFloat(activeBgChromas)
        if (!isWhitePlate) {
            val er5 = erode(active, VP, VP, 5)
            val perimL = ArrayList<Float>()
            for (i in 0 until VP_N) if (active[i] && !er5[i]) perimL.add(lum[i])
            val perimMedLum = if (perimL.size > 20) medianFloat(perimL) else p50
            var samePlateEyeCnt = 0
            for (i in 0 until VP_N) if (active[i] && chroma[i] > 70f) {
                val cc = px[i]
                if (pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), bgR[i], bgG[i], bgB[i]) < 28f) samePlateEyeCnt++
            }
            val darkFeatRatio = (activeLums.count { it < 95f } + samePlateEyeCnt).toFloat() / activeLums.size.toFloat()
            if (perimMedLum > 208f && p50 > 195f && darkFeatRatio >= 0.012f) {
                var pureWhiteMascotCnt = 0
                for (i in 0 until VP_N) if (active[i] && lum[i] > 218f && chroma[i] < 38f) pureWhiteMascotCnt++
                if (pureWhiteMascotCnt >= activeLums.size * 0.42f) {
                    // Pure-white mascot on colored plate (#04 京东金融 Joy + gold coin, #04 米游社 white rabbit + sky-blue eyes):
                    // Keep white fur = 255, gold/yellow smile = 216, red bubble/collar = 132, and dark OR plate-colored eyes = 0 cutout!
                    val dkEyeRaw = FloatArray(VP_N) { idx ->
                        if (!active[idx]) 0f
                        else if (lum[idx] < 88f && chroma[idx] < 54f) 1f
                        else {
                            val cc = px[idx]
                            if (chroma[idx] > 70f && pdist(Color.red(cc).toFloat(), Color.green(cc).toFloat(), Color.blue(cc).toFloat(), bgR[idx], bgG[idx], bgB[idx]) < 28f) 1f else 0f
                        }
                    }
                    val dkEyeSm = levelSetSmoothAlpha(gaussianBlurFloat(dkEyeRaw, VP, VP, r = 1, passes = 2), VP, VP, thresh = 0.46f, aaHalfWidth = 0.58f)
                    val redAccRaw = FloatArray(VP_N) { idx -> if (active[idx] && chroma[idx] >= 75f && lum[idx] <= 192f) 1f else 0f }
                    val redAccSm = levelSetSmoothAlpha(gaussianBlurFloat(redAccRaw, VP, VP, r = 1, passes = 2), VP, VP)
                    val goldAccRaw = FloatArray(VP_N) { idx -> if (active[idx] && chroma[idx] >= 46f && lum[idx] > 192f) 1f else 0f }
                    val goldAccSm = levelSetSmoothAlpha(gaussianBlurFloat(goldAccRaw, VP, VP, r = 1, passes = 2), VP, VP)
                    return FloatArray(VP_N) { i ->
                        if (softSil[i] <= 0f) 0f
                        else {
                            val wRed = redAccSm[i]
                            val wGold = goldAccSm[i] * (1f - wRed)
                            val wWhite = (1f - wRed - wGold).coerceAtLeast(0f)
                            val baseTier = 255f * wWhite + 224f * wGold + 130f * wRed
                            (baseTier * (1f - dkEyeSm[i]) * softSil[i]).coerceIn(0f, 255f)
                        }
                    } to "discrete_3tier"
                }
                val lumBlur = boxBlurFloat(lum, VP, VP, 5)
                val xs = floatArrayOf(0f, 0.12f, 0.35f, 0.65f, 1.0f)
                val ys = floatArrayOf(115f, 128f, 195f, 248f, 255f)
                return FloatArray(VP_N) { i ->
                    if (softSil[i] <= 0f) 0f
                    else {
                        val ld = (lum[i] + 0.40f * (lum[i] - lumBlur[i])).coerceIn(0f, 255f)
                        (interp1D(1f - ld / 255f, xs, ys) * softSil[i]).coerceIn(0f, 255f)
                    }
                } to "tonal_light_mascot"
            }
        }

        if (p50 > 185f && p10 > 105f && bgMedChroma > 45f) {
            val span = max(20f, p90 - p10)
            return FloatArray(VP_N) { i ->
                if (softSil[i] <= 0f) 0f
                else ((135f + 120f * ((p90 - lum[i]) / span).coerceIn(0f, 1f)) * softSil[i]).coerceIn(0f, 255f)
            } to "light_3d_object"
        }

        if (lumStd < 42f && (p90 - p10) < 105f) {
            val span = max(25f, p90 - p10)
            val cutBase = max(228f, p50 + 35f)
            return FloatArray(VP_N) { i ->
                if (softSil[i] <= 0f) 0f
                else {
                    var t = 165f + 90f * ((p90 - lum[i]) / span).coerceIn(0f, 1f)
                    if (p50 < 200f) {
                        val cf = ((lum[i] - cutBase) / 18f).coerceIn(0f, 1f) * ((30f - chroma[i]) / 18f).coerceIn(0f, 1f)
                        t *= (1f - cf)
                    }
                    (t * softSil[i]).coerceIn(0f, 255f)
                }
            } to "multitone_graphic"
        }

        val lumBlur = boxBlurFloat(lum, VP, VP, 5)
        val lumDetail = FloatArray(VP_N) { i -> (lum[i] + 0.42f * (lum[i] - lumBlur[i])).coerceIn(0f, 255f) }

        val bgMedLum = medianFloat(activeBgLums)
        if (bgMedLum > 228f) {
            val wXs = floatArrayOf(0f, 0.06f, 0.18f, 0.40f, 0.70f, 1.0f)
            val wYs = floatArrayOf(0f, 20f, 110f, 175f, 235f, 255f)
            return FloatArray(VP_N) { i ->
                if (softSil[i] <= 0f) 0f
                else {
                    val c = px[i]
                    val dw = pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), bgR[i], bgG[i], bgB[i])
                    val colorPres = ((dw - 22f) / 45f).coerceIn(0f, 1f) * 145f
                    val tDark = interp1D(1f - lumDetail[i] / 255f, wXs, wYs)
                    (max(tDark, colorPres) * softSil[i]).coerceIn(0f, 255f)
                }
            } to "tonal_on_white_plate"
        }

        val silBin = BooleanArray(VP_N) { softSil[it] > 0.25f }
        val (labels, numComp, counts) = labelComponents(silBin, VP, VP)
        val detachedBright = BooleanArray(VP_N)
        if (numComp > 1) {
            var mainCid = 1
            for (c in 2..numComp) if (counts[c] > counts[mainCid]) mainCid = c
            val compLums = Array(numComp + 1) { ArrayList<Float>() }
            for (i in 0 until VP_N) {
                val cid = labels[i]
                if (cid > 0 && cid != mainCid) compLums[cid].add(lum[i])
            }
            val brightCid = BooleanArray(numComp + 1)
            for (c in 1..numComp) if (c != mainCid && compLums[c].isNotEmpty() && medianFloat(compLums[c]) > 208f) brightCid[c] = true
            for (i in 0 until VP_N) if (brightCid[labels[i]]) detachedBright[i] = true
        }
        val scleraTopY = subjMinY + ((subjMaxY - subjMinY) * 0.28f).toInt()

        // Human / Character 3D Portrait Bust (e.g. #49 小豆):
        // Avoid X-ray negative inversion in Dark Monet (and forehead holes in Light Monet!) by keeping skin solid (~148),
        // hair + detached speech rays at 245..255, dark brows/lashes/pupils at 255, and white eye sclera softly punched (~72)!
        if (isBottomBleed) {
            val skinRaw = BooleanArray(VP_N)
            var skinCnt = 0; var hairCnt = 0
            for (i in 0 until VP_N) {
                if (!active[i] || detachedBright[i]) continue
                val c = px[i]
                val r = Color.red(c).toFloat(); val b = Color.blue(c).toFloat()
                if (lum[i] > 145f && r > b + 10f) {
                    skinRaw[i] = true
                    skinCnt++
                } else if (lum[i] < 115f) {
                    hairCnt++
                }
            }
            if (skinCnt >= totalActiveCount(active) * 0.14f && hairCnt >= totalActiveCount(active) * 0.16f) {
                val faceEnv = erode(fillHoles(dilate(skinRaw, VP, VP, 3), VP, VP), VP, VP, 3)
                val outBust = FloatArray(VP_N)
                for (i in 0 until VP_N) {
                    if (softSil[i] <= 0f) continue
                    if (detachedBright[i]) {
                        outBust[i] = (255f * softSil[i]).coerceIn(0f, 255f)
                    } else if (faceEnv[i]) {
                        val isEyeSclera = lum[i] > 224f && chroma[i] < 26f
                        if (isEyeSclera) {
                            outBust[i] = (72f * softSil[i]).coerceIn(0f, 255f)
                        } else {
                            val dip = ((lumBlur[i] - lum[i] - 6f) / 30f).coerceIn(0f, 1f)
                            val absDark = ((135f - lum[i]) / 55f).coerceIn(0f, 1f)
                            val feat = max(dip, absDark)
                            outBust[i] = ((146f + 109f * feat) * softSil[i]).coerceIn(0f, 255f)
                        }
                    } else {
                        val hairTone = 228f + 27f * ((105f - lum[i]) / 75f).coerceIn(0f, 1f)
                        outBust[i] = (hairTone * softSil[i]).coerceIn(0f, 255f)
                    }
                }
                return outBust to "tonal_portrait_bust"
            }
        }

        val dXs = floatArrayOf(0.00f, 0.05f, 0.12f, 0.24f, 0.45f, 0.68f, 0.85f, 1.00f)
        val dYs = floatArrayOf(18.0f, 34.0f, 68.0f, 112.0f, 166.0f, 216.0f, 246.0f, 255.0f)
        val out = FloatArray(VP_N)
        for (i in 0 until VP_N) {
            if (softSil[i] <= 0f) continue
            val y = i / VP
            val isUpperWhiteTitle = y < scleraTopY && lum[i] > 228f && chroma[i] < 24f
            if (detachedBright[i] || isUpperWhiteTitle) {
                out[i] = (238f * softSil[i]).coerceIn(0f, 255f)
            } else {
                var t = interp1D(1f - lumDetail[i] / 255f, dXs, dYs)
                val sw = ((lum[i] - 234f) / 16f).coerceIn(0f, 1f) * ((20f - chroma[i]) / 14f).coerceIn(0f, 1f)
                t *= (1f - 0.88f * sw)
                out[i] = (t * softSil[i]).coerceIn(0f, 255f)
            }
        }
        return out to "tonal_3d_shaded"
    }

    // -----------------------------------------------------------------------
    // Safe-Zone Optical Scaling, Dark Color Adaptation & Tile Renderers
    // -----------------------------------------------------------------------

    /**
     * Converts a full-width top bleed header bar with enclosed cutout letters (e.g. #1 AlipayHK's full-width [=== HK ===]
     * top bar above "支") into standalone crisp cutout letters ("HK") for non-square 2x1 / 1x2 capsules so no chopped
     * horizontal rectangular brick floats in the middle of the wide capsule.
     */
    private fun unwrapTopBleedHeaderCutoutRgba(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        if (w < 64 || h < 64) return src
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val rowOp = IntArray(h)
        for (y in 0 until h) {
            val ro = y * w
            var c = 0
            for (x in 0 until w) if (((px[ro + x] ushr 24) and 0xFF) >= 128) c++
            rowOp[y] = c
        }
        var barStart = -1
        for (y in 0..min(8, h - 1)) if (rowOp[y] >= (w * 0.94f).toInt()) { barStart = y; break }
        if (barStart == -1) return src

        var barEnd = barStart
        val maxBarH = (h * 0.38f).toInt()
        for (y in barStart until min(h, maxBarH)) {
            if (rowOp[y] >= (w * 0.72f).toInt()) barEnd = y else break
        }
        if (barEnd - barStart < 20) return src

        // Must be followed by a clean horizontal separator gap (>= 5 empty rows) and a main symbol below
        var gapRows = 0
        for (y in (barEnd + 1) until min(h, barEnd + 24)) {
            if (rowOp[y] <= 2) gapRows++ else if (gapRows >= 5) break else return src
        }
        if (gapRows < 5) return src
        var belowArea = 0
        for (y in (barEnd + gapRows) until h) belowArea += rowOp[y]
        if (belowArea < 200) return src

        val barH = barEnd + 1
        val barN = w * barH
        val barSolid = BooleanArray(barN) { ((px[it] ushr 24) and 0xFF) >= 160 }
        val barFilled = fillHoles(barSolid, w, barH)
        val holes = BooleanArray(barN) { barFilled[it] && !barSolid[it] }
        val holeArea = holes.count { it }
        val barArea = barSolid.count { it }.coerceAtLeast(1)
        if (holeArea !in 45..(barArea * 0.42f).toInt()) return src

        // Sample the bar's clean interior RGB so the inverted "HK" letters match the exact glyph color/tint!
        val rs = ArrayList<Float>(); val gs = ArrayList<Float>(); val bs = ArrayList<Float>()
        for (i in 0 until barN step 3) {
            if (barSolid[i] && ((px[i] ushr 24) and 0xFF) >= 240) {
                val c = px[i]
                rs.add(Color.red(c).toFloat()); gs.add(Color.green(c).toFloat()); bs.add(Color.blue(c).toFloat())
            }
        }
        if (rs.isEmpty()) return src
        val tr = medianFloat(rs).roundToInt().coerceIn(0, 255)
        val tg = medianFloat(gs).roundToInt().coerceIn(0, 255)
        val tb = medianFloat(bs).roundToInt().coerceIn(0, 255)

        val holeZone = dilate(holes, w, barH, 2)
        val outPx = px.copyOf()
        for (i in 0 until barN) {
            if (holeZone[i]) {
                val invA = (255 - ((px[i] ushr 24) and 0xFF)).coerceIn(0, 255)
                outPx[i] = if (invA >= 8) Color.argb(invA, tr, tg, tb) else 0
            } else {
                outPx[i] = 0
            }
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun unwrapTopBleedHeaderMono432(monoAlpha432: FloatArray): FloatArray {
        val vpAlpha = FloatArray(VP_N)
        for (vy in 0 until VP) {
            System.arraycopy(monoAlpha432, (VP_OFF + vy) * SIZE_432 + VP_OFF, vpAlpha, vy * VP, VP)
        }
        val rowOp = IntArray(VP)
        for (y in 0 until VP) {
            val ro = y * VP; var c = 0
            for (x in 0 until VP) if (vpAlpha[ro + x] >= 128f) c++
            rowOp[y] = c
        }
        var barStart = -1
        for (y in 0..8) if (rowOp[y] >= (VP * 0.94f).toInt()) { barStart = y; break }
        if (barStart == -1) return monoAlpha432

        var barEnd = barStart
        for (y in barStart until (VP * 0.38f).toInt()) {
            if (rowOp[y] >= (VP * 0.72f).toInt()) barEnd = y else break
        }
        if (barEnd - barStart < 20) return monoAlpha432

        var gapRows = 0
        for (y in (barEnd + 1) until min(VP, barEnd + 24)) {
            if (rowOp[y] <= 2) gapRows++ else if (gapRows >= 5) break else return monoAlpha432
        }
        if (gapRows < 5) return monoAlpha432
        var belowArea = 0
        for (y in (barEnd + gapRows) until VP) belowArea += rowOp[y]
        if (belowArea < 200) return monoAlpha432

        val barH = barEnd + 1
        val barN = VP * barH
        val barSolid = BooleanArray(barN) { vpAlpha[it] >= 150f }
        val barFilled = fillHoles(barSolid, VP, barH)
        val holes = BooleanArray(barN) { barFilled[it] && !barSolid[it] }
        val holeArea = holes.count { it }
        if (holeArea !in 45..(barSolid.count { it }.coerceAtLeast(1) * 0.42f).toInt()) return monoAlpha432

        val vals = ArrayList<Float>()
        for (i in 0 until barN step 3) if (barSolid[i]) vals.add(vpAlpha[i])
        val peakVal = if (vals.isNotEmpty()) medianFloat(vals).coerceIn(180f, 255f) else 255f
        val holeZone = dilate(holes, VP, barH, 2)
        for (i in 0 until barN) {
            vpAlpha[i] = if (holeZone[i]) ((peakVal - vpAlpha[i]).coerceIn(0f, 255f)) else 0f
        }
        val out432 = FloatArray(TOTAL_432)
        for (vy in 0 until VP) {
            System.arraycopy(vpAlpha, vy * VP, out432, (VP_OFF + vy) * SIZE_432 + VP_OFF, VP)
        }
        return out432
    }

    /**
     * Completes border-clipped circular/oval speech bubbles or badges (#03 Zalo oversized white bubble clipped flat at top & right)
     * by fitting a symmetric oval/circle to the unclipped interior arc and smoothly synthesizing the missing rounded cap!
     */
    private fun tryCompleteBorderClippedBubble(
        fgRgba342: Bitmap,
        tonal342: FloatArray,
        validPlate: BooleanArray,
    ): Triple<Bitmap, FloatArray, Boolean> {
        val solid = BooleanArray(VP_N) { tonal342[it] >= 128f }
        if (solid.count { it } < (VP_N * 0.25f).toInt()) return Triple(fgRgba342, tonal342, false)

        val plateRim = BooleanArray(VP_N)
        val erPlate = erode(validPlate, VP, VP, 6)
        for (i in 0 until VP_N) if (validPlate[i] && !erPlate[i]) plateRim[i] = true

        var minX = VP; var maxX = -1; var minY = VP; var maxY = -1
        var rimTouches = 0
        for (i in 0 until VP_N) {
            if (solid[i]) {
                val y = i / VP; val x = i % VP
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                if (plateRim[i] || x <= 5 || x >= VP - 6 || y <= 5 || y >= VP - 6) rimTouches++
            }
        }
        // Must be clipped on 1 or 2 edges while leaving >= 22px clean margin on the opposite edges (#03 Zalo: minX=37, maxY=301, minY=2, maxX=339!)
        val clipTop = minY <= 8
        val clipRight = maxX >= VP - 9
        val clipLeft = minX <= 8
        val clipClipCnt = (if (clipTop) 1 else 0) + (if (clipRight) 1 else 0) + (if (clipLeft) 1 else 0)
        val unclipCnt = (if (minX >= 22) 1 else 0) + (if (maxX <= VP - 23) 1 else 0) + (if (minY >= 22) 1 else 0) + (if (maxY <= VP - 23) 1 else 0)
        if (rimTouches < 35 || clipClipCnt !in 1..2 || unclipCnt < 2) return Triple(fgRgba342, tonal342, false)

        val filled = fillHoles(solid, VP, VP)
        val holes = BooleanArray(VP_N) { filled[it] && !solid[it] }
        val holeCnt = holes.count { it }
        val filledCnt = filled.count { it }
        if (holeCnt < filledCnt * 0.03f || holeCnt > filledCnt * 0.42f) return Triple(fgRgba342, tonal342, false)

        // Disk opening strips protruding bottom-left speech tail so Kåsa algebraic circle fit measures pure unclipped bubble arc!
        val opened = dilateDisk(erodeDisk(filled, VP, VP, 22), VP, VP, 22)
        if (opened.count { it } < filledCnt * 0.75f) return Triple(fgRgba342, tonal342, false)

        val erOpen = erode(opened, VP, VP, 1)
        val innerSafe = erode(validPlate, VP, VP, 18)
        val arcXs = ArrayList<Double>()
        val arcYs = ArrayList<Double>()
        for (i in 0 until VP_N) {
            if (opened[i] && !erOpen[i] && innerSafe[i]) {
                val y = i / VP; val x = i % VP
                if (x in 18..(VP - 19) && y in 18..(VP - 19)) {
                    arcXs.add(x.toDouble())
                    arcYs.add(y.toDouble())
                }
            }
        }
        if (arcXs.size < 60) return Triple(fgRgba342, tonal342, false)

        // Kåsa algebraic circle fit: (2*x)*cx + (2*y)*cy + 1*c0 = x^2 + y^2 via 3x3 normal equations
        var s00 = 0.0; var s01 = 0.0; var s02 = 0.0
        var s11 = 0.0; var s12 = 0.0; var s22 = arcXs.size.toDouble()
        var b0 = 0.0; var b1 = 0.0; var b2 = 0.0
        for (k in arcXs.indices) {
            val ax = 2.0 * arcXs[k]; val ay = 2.0 * arcYs[k]
            val rhs = arcXs[k] * arcXs[k] + arcYs[k] * arcYs[k]
            s00 += ax * ax; s01 += ax * ay; s02 += ax
            s11 += ay * ay; s12 += ay
            b0 += ax * rhs; b1 += ay * rhs; b2 += rhs
        }
        val m = arrayOf(
            doubleArrayOf(s00, s01, s02, b0),
            doubleArrayOf(s01, s11, s12, b1),
            doubleArrayOf(s02, s12, s22, b2),
        )
        for (col in 0..2) {
            var piv = col
            for (r in (col + 1)..2) if (abs(m[r][col]) > abs(m[piv][col])) piv = r
            val tmp = m[col]; m[col] = m[piv]; m[piv] = tmp
            if (abs(m[col][col]) < 1e-9) return Triple(fgRgba342, tonal342, false)
            for (r in (col + 1)..2) {
                val f = m[r][col] / m[col][col]
                for (c in col..3) m[r][c] -= f * m[col][c]
            }
        }
        val sol = DoubleArray(3)
        for (r in 2 downTo 0) {
            var s = m[r][3]
            for (c in (r + 1)..2) s -= m[r][c] * sol[c]
            sol[r] = s / m[r][r]
        }
        val cx = sol[0].toFloat()
        val cy = sol[1].toFloat()
        val rSqFit = sol[2] + sol[0] * sol[0] + sol[1] * sol[1]
        if (rSqFit <= 0.0) return Triple(fgRgba342, tonal342, false)
        val radFit = sqrt(rSqFit).toFloat()
        if (radFit !in 95f..210f) return Triple(fgRgba342, tonal342, false)

        val fitErrs = ArrayList<Float>(arcXs.size)
        for (k in arcXs.indices) {
            val dx = arcXs[k].toFloat() - cx; val dy = arcYs[k].toFloat() - cy
            fitErrs.add(abs(sqrt(dx * dx + dy * dy) - radFit))
        }
        if (medianFloat(fitErrs) > 4.2f) return Triple(fgRgba342, tonal342, false)
        val rx = radFit
        val ry = radFit

        val srcPx = IntArray(VP_N)
        fgRgba342.getPixels(srcPx, 0, VP, 0, 0, VP, VP)
        val bRs = ArrayList<Float>(); val bGs = ArrayList<Float>(); val bBs = ArrayList<Float>()
        val erSolid = erode(solid, VP, VP, 3)
        for (i in 0 until VP_N step 3) {
            if (erSolid[i]) {
                val c = srcPx[i]
                if (Color.alpha(c) >= 240) {
                    bRs.add(Color.red(c).toFloat()); bGs.add(Color.green(c).toFloat()); bBs.add(Color.blue(c).toFloat())
                }
            }
        }
        if (bRs.isEmpty()) return Triple(fgRgba342, tonal342, false)
        val bodyR = medianFloat(bRs).roundToInt().coerceIn(0, 255)
        val bodyG = medianFloat(bGs).roundToInt().coerceIn(0, 255)
        val bodyB = medianFloat(bBs).roundToInt().coerceIn(0, 255)

        val expMinX = min(minX.toFloat(), cx - rx - 4f).floorToInt()
        val expMaxX = max(maxX.toFloat(), cx + rx + 4f).ceilToInt()
        val expMinY = min(minY.toFloat(), cy - ry - 4f).floorToInt()
        val expMaxY = max(maxY.toFloat(), cy + ry + 4f).ceilToInt()
        val ew = expMaxX - expMinX + 1
        val eh = expMaxY - expMinY + 1
        val expRgba = IntArray(ew * eh)
        val expMono = FloatArray(ew * eh)
        val holeGuard = dilate(holes, VP, VP, 3)

        for (ey in 0 until eh) {
            val gy = expMinY + ey
            for (ex in 0 until ew) {
                val gx = expMinX + ex
                val ei = ey * ew + ex
                val inVp = gx in 0 until VP && gy in 0 until VP
                val gi = if (inVp) gy * VP + gx else -1
                if (inVp) {
                    expRgba[ei] = srcPx[gi]
                    expMono[ei] = tonal342[gi]
                }
                val isProtectedInterior = inVp && holeGuard[gi]
                if (!isProtectedInterior) {
                    val nx = (gx - cx) / rx
                    val ny = (gy - cy) / ry
                    val rNorm = sqrt(nx * nx + ny * ny)
                    val cov = ((1f - rNorm) * min(rx, ry) + 0.5f).coerceIn(0f, 1f)
                    val inClippedHalf = (clipRight && gx > cx) || (clipTop && gy < cy) || (clipLeft && gx < cx)
                    if (inClippedHalf) {
                        // In border-clipped quadrants (#03 Zalo top-right corner), replace frame-corner square protrusion with exact smooth circle arc!
                        val synA = (cov * 255f).roundToInt().coerceIn(0, 255)
                        expRgba[ei] = if (synA > 0) Color.argb(synA, bodyR, bodyG, bodyB) else 0
                        expMono[ei] = cov * 255f
                    } else if (cov > 0.01f) {
                        val synA = (cov * 255f).roundToInt().coerceIn(1, 255)
                        val curA = Color.alpha(expRgba[ei])
                        if (synA > curA) {
                            expRgba[ei] = Color.argb(synA, bodyR, bodyG, bodyB)
                        }
                        if (cov * 255f > expMono[ei]) {
                            expMono[ei] = cov * 255f
                        }
                    }
                }
            }
        }

        // Fit completed bubble cleanly back into 342x342 with 16px safe padding
        val dstSpan = VP - 32f
        val sc = dstSpan / max(ew, eh).toFloat()
        val dw = ew * sc; val dh = eh * sc
        val dstLeft = (VP - dw) * 0.5f; val dstTop = (VP - dh) * 0.5f

        val expBmp = Bitmap.createBitmap(expRgba, ew, eh, Bitmap.Config.ARGB_8888)
        val outFg = Bitmap.createBitmap(VP, VP, Bitmap.Config.ARGB_8888)
        drawLanczos2Premultiplied(expBmp, outFg, dstLeft, dstTop, dw, dh, clampEdge = false)
        expBmp.recycle()
        fgRgba342.recycle()

        val expMonoBmp = alphaArrayToBlackBitmap(expMono, ew, eh)
        val outMonoBmp = Bitmap.createBitmap(VP, VP, Bitmap.Config.ARGB_8888)
        drawLanczos2Premultiplied(expMonoBmp, outMonoBmp, dstLeft, dstTop, dw, dh, clampEdge = false)
        expMonoBmp.recycle()
        val mPx = IntArray(VP_N)
        outMonoBmp.getPixels(mPx, 0, VP, 0, 0, VP, VP)
        outMonoBmp.recycle()
        val outMono = FloatArray(VP_N) { ((mPx[it] ushr 24) and 0xFF).toFloat() }

        return Triple(outFg, outMono, true)
    }

    private fun Float.floorToInt(): Int = kotlin.math.floor(this).toInt()
    private fun Float.ceilToInt(): Int = kotlin.math.ceil(this).toInt()

    private data class OpticalBodyAnchor(
        val cxInFull: Float,
        val cyInFull: Float,
        val effCoreSpan: Float,
    )

    /**
     * Unified Optical Body Center:
     * 1. Excludes detached small auxiliary sparkles/dots (<15% of main component area, e.g. #19 Keep's top-right '✦' star!)
     *    so the primary letter/emblem ('K') stays anchored at the human designer's center just like the original icon!
     * 2. For compact solid/filled blocks with a narrow protruding tail/stem (filledRatio >= 0.58 & openRatio >= 0.76,
     *    e.g. #00 DITO, #01 KakaoTalk, #02 LINE, #03 Zalo speech bubbles), shaves off the asymmetric tail via disk opening
     *    while leaving concave curved animals/symbols (#10 Ctrip dolphin, #24 SIMHub, #31 VirtualRegion) untouched!
     */
    private fun computeOpticalBodyAnchor(
        solidMask: BooleanArray,
        w: Int,
        h: Int,
        fullMinX: Int,
        fullMinY: Int,
        rawCoreMinX: Int,
        rawCoreMaxX: Int,
        rawCoreMinY: Int,
        rawCoreMaxY: Int,
    ): OpticalBodyAnchor {
        // Step 1: Group nearby lockup strokes/radicals/speed-lines within 14px (#29 货拉拉!) while still excluding genuinely
        // distant small auxiliary sparkles (>14px gap & <15% area, e.g. #19 Keep's detached top-right star '✦')!
        var coreMinX = rawCoreMinX; var coreMaxX = rawCoreMaxX
        var coreMinY = rawCoreMinY; var coreMaxY = rawCoreMaxY
        val groupedMask = dilateH(dilate(solidMask, w, h, 7), w, h, 10)
        val (gLbl, gNum, _) = labelComponents(groupedMask, w, h)
        val gSolidCnt = IntArray(gNum + 1)
        for (i in 0 until w * h) if (solidMask[i] && gLbl[i] > 0) gSolidCnt[gLbl[i]]++
        var effectiveSolid = solidMask
        if (gNum >= 2) {
            var mainGCid = 1
            for (c in 2..gNum) if (gSolidCnt[c] > gSolidCnt[mainGCid]) mainGCid = c
            val maxGCnt = gSolidCnt[mainGCid]
            val cMinXG = IntArray(gNum + 1) { w }; val cMaxXG = IntArray(gNum + 1) { -1 }
            val cMinYG = IntArray(gNum + 1) { h }
            for (i in 0 until w * h) {
                val cid = gLbl[i]
                if (solidMask[i] && cid > 0) {
                    val x = i % w; val y = i / w
                    if (x < cMinXG[cid]) cMinXG[cid] = x
                    if (x > cMaxXG[cid]) cMaxXG[cid] = x
                    if (y < cMinYG[cid]) cMinYG[cid] = y
                }
            }
            val mainSpanW = max(1, cMaxXG[mainGCid] - cMinXG[mainGCid] + 1)
            val mainMidX = 0.5f * (cMinXG[mainGCid] + cMaxXG[mainGCid])
            val keepGCid = BooleanArray(gNum + 1)
            for (c in 1..gNum) {
                val cSpanW = max(0, cMaxXG[c] - cMinXG[c] + 1)
                val cMidX = 0.5f * (cMinXG[c] + cMaxXG[c])
                // Keep Horizontally-Centered Brand Wordmarks (#24 美柚 "MeetYou", #24 众安保险 lower "Ai"!)
                // while still excluding small off-center corner sparkles (#19 Keep top-right star '✦')!
                val isCenteredWordmark = gSolidCnt[c] >= max(50, (maxGCnt * 0.025f).toInt()) && (
                    (cSpanW >= mainSpanW * 0.30f && abs(cMidX - mainMidX) <= mainSpanW * 0.22f) ||
                        (cMinYG[c] > cMinYG[mainGCid] && cSpanW >= mainSpanW * 0.13f && abs(cMidX - mainMidX) <= mainSpanW * 0.14f)
                    )
                if (gSolidCnt[c] >= maxGCnt * 0.15f || isCenteredWordmark) keepGCid[c] = true
            }
            var pMinX = w; var pMaxX = -1; var pMinY = h; var pMaxY = -1
            val primaryMask = BooleanArray(w * h)
            var keptAny = false
            for (i in 0 until w * h) {
                val cid = gLbl[i]
                if (solidMask[i] && cid > 0 && keepGCid[cid]) {
                    primaryMask[i] = true
                    keptAny = true
                    val y = i / w; val x = i % w
                    if (x < pMinX) pMinX = x; if (x > pMaxX) pMaxX = x
                    if (y < pMinY) pMinY = y; if (y > pMaxY) pMaxY = y
                }
            }
            if (keptAny && pMaxX >= pMinX && pMaxY >= pMinY) {
                coreMinX = pMinX; coreMaxX = pMaxX; coreMinY = pMinY; coreMaxY = pMaxY
                effectiveSolid = primaryMask
            }
        }

        val coreW = max(1, coreMaxX - coreMinX + 1)
        val coreH = max(1, coreMaxY - coreMinY + 1)
        val rawMidX = coreMinX + (coreW - 1) * 0.5f
        var massCnt = 0; var massSumX = 0.0
        var leftSpineHits = 0; var rightSpineHits = 0
        for (yy in coreMinY..coreMaxY) {
            val ro = yy * w
            var hitL = false; var hitR = false
            for (xx in coreMinX..coreMaxX) {
                if (effectiveSolid[ro + xx]) {
                    massCnt++
                    massSumX += xx.toDouble()
                    if (xx <= coreMinX + 6) hitL = true
                    if (xx >= coreMaxX - 6) hitR = true
                }
            }
            if (hitL) leftSpineHits++
            if (hitR) rightSpineHits++
        }
        val massCx = if (massCnt > 0) (massSumX / massCnt).toFloat() else rawMidX
        val isLeftSpineRightApex = coreW <= coreH * 1.35f && leftSpineHits >= coreH * 0.42f && rightSpineHits <= coreH * 0.22f && (rawMidX - massCx) >= coreW * 0.065f
        val isRightSpineLeftApex = coreW <= coreH * 1.35f && rightSpineHits >= coreH * 0.42f && leftSpineHits <= coreH * 0.22f && (massCx - rawMidX) >= coreW * 0.065f
        val spineApexShiftX = if (isLeftSpineRightApex || isRightSpineLeftApex) 0.48f * (massCx - rawMidX) else 0f
        val baseCx = (coreMinX - fullMinX) + coreW * 0.5f + spineApexShiftX
        val baseCy = (coreMinY - fullMinY) + coreH * 0.5f
        val baseSpan = max(coreW, coreH).toFloat()
        if (min(coreW, coreH) < 20) return OpticalBodyAnchor(baseCx, baseCy, baseSpan)

        val step = max(1, max(coreW, coreH) / 140)
        val cwSub = max(1, (coreW + step - 1) / step)
        val chSub = max(1, (coreH + step - 1) / step)
        val gw = cwSub + 4
        val gh = chSub + 4
        val sub = BooleanArray(gw * gh)
        for (sy in 2 until (gh - 2)) {
            val y0 = coreMinY + (sy - 2) * step
            val y1 = min(coreMaxY, y0 + step - 1)
            for (sx in 2 until (gw - 2)) {
                val x0 = coreMinX + (sx - 2) * step
                val x1 = min(coreMaxX, x0 + step - 1)
                var hit = false
                for (yy in y0..y1) {
                    val ro = yy * w
                    for (xx in x0..x1) if (effectiveSolid[ro + xx]) { hit = true; break }
                    if (hit) break
                }
                sub[sy * gw + sx] = hit
            }
        }
        val closed = erode(fillHoles(dilate(sub, gw, gh, 1), gw, gh), gw, gh, 1)
        val filled = fillHoles(closed, gw, gh)
        val filledCnt = filled.count { it }
        // Guard against concave C-shaped / crescent emblems (#10 Ctrip dolphin has filledCnt/(cwSub*chSub) ~ 0.38 < 0.56!)
        if (filledCnt < 40 || filledCnt < cwSub * chSub * 0.56f) return OpticalBodyAnchor(baseCx, baseCy, baseSpan)

        // Use rOpen = 18% of min(cwSub, chSub) (diameter = 36%) so wide-base speech-bubble tails (#00 DITO) are cleanly shaved off!
        val rOpen = max(2, (0.18f * min(cwSub, chSub)).roundToInt())
        val eroded = erodeDisk(filled, gw, gh, rOpen)
        val opened = dilateDisk(eroded, gw, gh, rOpen)
        val openCnt = opened.count { it }
        if (openCnt < filledCnt * 0.84f) return OpticalBodyAnchor(baseCx, baseCy, baseSpan)

        var ox0 = gw; var ox1 = -1; var oy0 = gh; var oy1 = -1
        for (i in opened.indices) {
            if (opened[i]) {
                val y = i / gw; val x = i % gw
                if (x < ox0) ox0 = x; if (x > ox1) ox1 = x
                if (y < oy0) oy0 = y; if (y > oy1) oy1 = y
            }
        }
        if (ox1 < ox0 || oy1 < oy0) return OpticalBodyAnchor(baseCx, baseCy, baseSpan)

        val openMinX = (coreMinX + (ox0 - 2) * step).coerceIn(coreMinX, coreMaxX)
        val openMaxX = (coreMinX + (ox1 - 2) * step + step - 1).coerceIn(openMinX, coreMaxX)
        val openMinY = (coreMinY + (oy0 - 2) * step).coerceIn(coreMinY, coreMaxY)
        val openMaxY = (coreMinY + (oy1 - 2) * step + step - 1).coerceIn(openMinY, coreMaxY)

        val trimL = (openMinX - coreMinX).toFloat()
        val trimR = (coreMaxX - openMaxX).toFloat()
        val trimT = (openMinY - coreMinY).toFloat()
        val trimB = (coreMaxY - openMaxY).toFloat()

        // Guard: only treat trimmed pixels as an asymmetric speech-bubble tail/beak when their perpendicular span <= 44%
        // (prevents open scissor tips like #29 剪映 remSpanX=0.98 or circular trefoil lobes like #26 百度网盘 remSpanX=0.61 from shifting off-center!)
        var remMinYForX = gh; var remMaxYForX = -1
        if (trimR != trimL) {
            val checkRight = trimR > trimL
            for (sy in 0 until gh) {
                val ro = sy * gw
                val xRange = if (checkRight) (ox1 + 1) until gw else 0 until ox0
                for (sx in xRange) {
                    if (filled[ro + sx] && !opened[ro + sx]) {
                        if (sy < remMinYForX) remMinYForX = sy
                        if (sy > remMaxYForX) remMaxYForX = sy
                    }
                }
            }
        }
        val remSpanXRatio = if (remMaxYForX >= remMinYForX) (remMaxYForX - remMinYForX + 1).toFloat() / max(1, chSub).toFloat() else 1f

        var remMinXForY = gw; var remMaxXForY = -1
        if (trimB != trimT) {
            val checkBot = trimB > trimT
            val yRange = if (checkBot) (oy1 + 1) until gh else 0 until oy0
            for (sy in yRange) {
                val ro = sy * gw
                for (sx in 0 until gw) {
                    if (filled[ro + sx] && !opened[ro + sx]) {
                        if (sx < remMinXForY) remMinXForY = sx
                        if (sx > remMaxXForY) remMaxXForY = sx
                    }
                }
            }
        }
        val remSpanYRatio = if (remMaxXForY >= remMinXForY) (remMaxXForY - remMinXForY + 1).toFloat() / max(1, cwSub).toFloat() else 1f

        val (_, rawSolidCompNum, _) = labelComponents(effectiveSolid, w, h)
        var neckXHits = 0
        if (trimR != trimL) {
            val neckX = (if (trimR > trimL) ox1 else ox0).coerceIn(0, gw - 1)
            for (sy in 0 until gh) if (filled[sy * gw + neckX]) neckXHits++
        }
        val neckXRatio = neckXHits.toFloat() / max(1, chSub).toFloat()

        var neckYHits = 0
        if (trimB != trimT) {
            val neckY = (if (trimB > trimT) oy1 else oy0).coerceIn(0, gh - 1)
            for (sx in 0 until gw) if (filled[neckY * gw + sx]) neckYHits++
        }
        val neckYRatio = neckYHits.toFloat() / max(1, cwSub).toFloat()

        val asymX = abs(trimL - trimR) / coreW.toFloat()
        val asymY = abs(trimT - trimB) / coreH.toFloat()
        val wx = if (!isLeftSpineRightApex && !isRightSpineLeftApex && remSpanXRatio <= 0.44f && neckXRatio <= 0.30f && asymX <= 0.14f) {
            0.92f * ((asymX - 0.04f) / 0.07f).coerceIn(0f, 1f)
        } else 0f
        val remMidXForY = if (remMaxXForY >= remMinXForY) 0.5f * (remMinXForY + remMaxXForY) else cwSub * 0.5f
        val isSymmetricTopCrown = trimT > trimB && abs(remMidXForY - (cwSub * 0.5f + 2f)) <= cwSub * 0.16f
        // Guard wy: never treat disconnected bottom brand wordmarks (#24 美柚 "MeetYou" rawSolidCompNum >= 2!), wide teardrop pin cones (#46 百度地图), or symmetric top '+' crowns (#41 微医) as speech-bubble tails!
        val wy = if (rawSolidCompNum == 1 && !isSymmetricTopCrown && remSpanYRatio <= 0.44f && neckYRatio <= 0.30f) {
            0.92f * ((asymY - 0.04f) / 0.07f).coerceIn(0f, 1f)
        } else 0f
        if (wx <= 0.001f && wy <= 0.001f) return OpticalBodyAnchor(baseCx, baseCy, baseSpan)

        val openCx = (openMinX - fullMinX) + (openMaxX - openMinX + 1) * 0.5f
        val openCy = (openMinY - fullMinY) + (openMaxY - openMinY + 1) * 0.5f
        val optCx = (1f - wx) * baseCx + wx * openCx
        val optCy = (1f - wy) * baseCy + wy * openCy
        val openSpan = max(openMaxX - openMinX + 1, openMaxY - openMinY + 1).toFloat()
        val wMax = max(wx, wy)
        val effSpan = (1f - 0.65f * wMax) * baseSpan + 0.65f * wMax * openSpan
        return OpticalBodyAnchor(optCx, optCy, effSpan.coerceAtLeast(1f))
    }

    private fun erodeDisk(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val out = BooleanArray(w * h)
        val rSq = r * r
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!src[y * w + x]) continue
                var ok = true
                for (dy in -r..r) {
                    val ny = y + dy
                    if (ny !in 0 until h) { ok = false; break }
                    for (dx in -r..r) {
                        if (dx * dx + dy * dy > rSq) continue
                        val nx = x + dx
                        if (nx !in 0 until w || !src[ny * w + nx]) { ok = false; break }
                    }
                    if (!ok) break
                }
                out[y * w + x] = ok
            }
        }
        return out
    }

    private fun dilateDisk(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val out = BooleanArray(w * h)
        val rSq = r * r
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (!src[y * w + x]) continue
                for (dy in -r..r) {
                    val ny = y + dy
                    if (ny !in 0 until h) continue
                    for (dx in -r..r) {
                        if (dx * dx + dy * dy > rSq) continue
                        val nx = x + dx
                        if (nx in 0 until w) out[ny * w + nx] = true
                    }
                }
            }
        }
        return out
    }

    private fun placeCenteredOpticalMaster(
        srcRgba: Bitmap,
        masterSize: Int,
        scaleRatio: Float,
        capAtNativeScale: Boolean = false,
    ): Bitmap {
        val out = Bitmap.createBitmap(masterSize, masterSize, Bitmap.Config.ARGB_8888)
        val w = srcRgba.width; val h = srcRgba.height
        val px = IntArray(w * h)
        srcRgba.getPixels(px, 0, w, 0, 0, w, h)

        var fullMinX = w; var fullMaxX = -1; var fullMinY = h; var fullMaxY = -1
        var coreMinX = w; var coreMaxX = -1; var coreMinY = h; var coreMaxY = -1
        val solidMask = BooleanArray(w * h)
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                val a = (px[ro + x] ushr 24) and 0xFF
                if (a >= 24) {
                    if (x < fullMinX) fullMinX = x; if (x > fullMaxX) fullMaxX = x
                    if (y < fullMinY) fullMinY = y; if (y > fullMaxY) fullMaxY = y
                }
                if (a >= 115) {
                    solidMask[ro + x] = true
                    if (x < coreMinX) coreMinX = x; if (x > coreMaxX) coreMaxX = x
                    if (y < coreMinY) coreMinY = y; if (y > coreMaxY) coreMaxY = y
                }
            }
        }
        if (fullMaxX < fullMinX || fullMaxY < fullMinY) return out
        if (coreMaxX < coreMinX || coreMaxY < coreMinY) {
            coreMinX = fullMinX; coreMaxX = fullMaxX; coreMinY = fullMinY; coreMaxY = fullMaxY
        }

        val fullW = fullMaxX - fullMinX + 1; val fullH = fullMaxY - fullMinY + 1
        val coreW = coreMaxX - coreMinX + 1; val coreH = coreMaxY - coreMinY + 1
        var denseCnt = 0; var boxCnt = 0
        for (y in coreMinY..coreMaxY) {
            val ro = y * w
            for (x in coreMinX..coreMaxX) {
                boxCnt++
                if (((px[ro + x] ushr 24) and 0xFF) > 120) denseCnt++
            }
        }
        val density = denseCnt.toFloat() / max(1, boxCnt).toFloat()
        val aspect = min(coreW, coreH).toFloat() / max(1, max(coreW, coreH)).toFloat()
        val optFactor = when {
            coreW > coreH && aspect < 0.68f -> 1.0f + 0.16f * ((0.68f - aspect) / 0.32f).coerceIn(0f, 1f)
            density > 0.68f && aspect > 0.86f -> 0.90f
            density < 0.24f -> 1.05f
            else -> 0.96f
        }
        val anchor = computeOpticalBodyAnchor(solidMask, w, h, fullMinX, fullMinY, coreMinX, coreMaxX, coreMinY, coreMaxY)
        val effectiveRatio = (scaleRatio * optFactor).coerceIn(0.38f, 0.96f)
        val desiredMax = masterSize * effectiveRatio
        val margin = masterSize * 0.055f
        val maxHalfW = max(1f, max(anchor.cxInFull, fullW - anchor.cxInFull))
        val maxHalfH = max(1f, max(anchor.cyInFull, fullH - anchor.cyInFull))
        val rawSc = min(desiredMax / anchor.effCoreSpan, (masterSize * 0.5f - margin) / max(maxHalfW, maxHalfH))
        val nativeCapSc = (masterSize.toFloat() / max(1, w).toFloat()) * 1.03f * (scaleRatio / 0.72f).coerceIn(0.75f, 1.35f)
        val sc = if (capAtNativeScale) min(rawSc, nativeCapSc) else rawSc

        val cropped = Bitmap.createBitmap(srcRgba, fullMinX, fullMinY, fullW, fullH)
        val fW = fullW * sc
        val fH = fullH * sc
        val left = masterSize * 0.5f - anchor.cxInFull * sc
        val top = masterSize * 0.5f - anchor.cyInFull * sc
        drawLanczos2Premultiplied(cropped, out, left, top, fW, fH, clampEdge = false)
        if (cropped !== srcRgba) cropped.recycle()
        return out
    }

    private fun buildColorCapsule(
        fg342: Bitmap,
        canvasW: Int,
        canvasH: Int,
        bottomBleed: Boolean,
        isFullBleedIllustration: Boolean,
        scaleMultiplier: Float,
        leftBleed: Boolean = false,
        topBleed: Boolean = false,
        horizSpanBleed: Boolean = false,
        rightBleed: Boolean = false,
    ): Bitmap {
        if (horizSpanBleed && canvasW < canvasH) {
            // 1x2 vertical capsule for full left-to-right horizontal bleed (#07 GoFun出行 'GOF'): span full 240px width so G & F dock flush to walls!
            val outH = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
            val sc = canvasW.toFloat() / VP.toFloat()
            val nh = VP * sc
            drawLanczos2Premultiplied(fg342, outH, 0f, (canvasH - nh) * 0.5f, canvasW.toFloat(), nh, clampEdge = true)
            return outH
        }
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        if (isFullBleedIllustration) {
            val badge240 = maskRoundedSquircle(scaleLanczos2Premultiplied(fg342, 240, 240, clampEdge = true), 240)
            val sz = (172f * scaleMultiplier).coerceIn(132f, 212f)
            val left = (canvasW - sz) / 2f; val top = (canvasH - sz) / 2f
            drawLanczos2Premultiplied(badge240, out, left, top, sz, sz, clampEdge = false)
            badge240.recycle()
            return out
        }

        val workFg = if (canvasW != canvasH) unwrapTopBleedHeaderCutoutRgba(fg342) else fg342
        val effBottomBleed = if (workFg !== fg342) false else bottomBleed
        val effLeftBleed = if (workFg !== fg342) false else leftBleed
        val effRightBleed = if (workFg !== fg342) false else rightBleed
        val effTopBleed = if (workFg !== fg342) false else topBleed
        val w = workFg.width; val h = workFg.height
        val px = IntArray(w * h)
        workFg.getPixels(px, 0, w, 0, 0, w, h)
        var fullMinX = w; var fullMaxX = -1; var fullMinY = h; var fullMaxY = -1
        var coreMinX = w; var coreMaxX = -1; var coreMinY = h; var coreMaxY = -1
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                val a = (px[ro + x] ushr 24) and 0xFF
                if (a >= 10) {
                    if (x < fullMinX) fullMinX = x; if (x > fullMaxX) fullMaxX = x
                    if (y < fullMinY) fullMinY = y; if (y > fullMaxY) fullMaxY = y
                }
                if (a >= 115) {
                    if (x < coreMinX) coreMinX = x; if (x > coreMaxX) coreMaxX = x
                    if (y < coreMinY) coreMinY = y; if (y > coreMaxY) coreMaxY = y
                }
            }
        }
        if (fullMaxX < fullMinX || fullMaxY < fullMinY) {
            if (workFg !== fg342) workFg.recycle()
            return out
        }
        if (coreMaxX < coreMinX || coreMaxY < coreMinY) {
            coreMinX = fullMinX; coreMaxX = fullMaxX; coreMinY = fullMinY; coreMaxY = fullMaxY
        }
        val cw = fullMaxX - fullMinX + 1; val ch = fullMaxY - fullMinY + 1
        val coreW = coreMaxX - coreMinX + 1; val coreH = coreMaxY - coreMinY + 1
        val cropped = Bitmap.createBitmap(workFg, fullMinX, fullMinY, cw, ch)
        if (workFg !== fg342 && workFg !== cropped) workFg.recycle()
        fun recycleCropped() {
            if (cropped !== fg342) cropped.recycle()
        }

        if (effLeftBleed && !effBottomBleed) {
            if (canvasW <= canvasH) {
                // 1x2 vertical capsule (240x820): dock shaft flush to left wall x=0 at vertical center!
                val nw = (188f * scaleMultiplier).coerceIn(136f, 214f)
                val sc = nw / cw.toFloat()
                val nh = max(1f, ch * sc)
                val top = (canvasH - nh) * 0.5f
                drawLanczos2Premultiplied(cropped, out, 0f, top, nw, nh, clampEdge = true)
                recycleCropped()
                return out
            } else {
                // 2x1 horizontal capsule (820x240): only extrapolate single thin piston shafts (#36 Steam);
                // dock tall left-bleed mascots/wordmarks (#05 斑马AI学, #26 美团众包, #07 GoFun) flush to left wall x=0!
                var lMinY = h; var lMaxY = -1
                for (yy in 0 until h) {
                    if ((0..4).any { dx -> ((px[yy * w + (fullMinX + dx).coerceAtMost(w - 1)] ushr 24) and 0xFF) >= 96 }) {
                        if (yy < lMinY) lMinY = yy; if (yy > lMaxY) lMaxY = yy
                    }
                }
                val isThinShaftBleed = lMaxY >= lMinY && (lMaxY - lMinY + 1) <= (h * 0.32f).toInt()
                if (isThinShaftBleed) {
                    val nw = (192f * scaleMultiplier).coerceIn(140f, 220f)
                    val sc = nw / cw.toFloat()
                    val nh = max(1f, ch * sc)
                    val left = (canvasW * 0.5f - nw * 0.56f).roundToInt().toFloat()
                    val top = (canvasH - nh) * 0.5f
                    drawLanczos2Premultiplied(cropped, out, left, top, nw, nh, clampEdge = false)
                    recycleCropped()
                    extendLeftBleedShaftRay(out, left.roundToInt())
                } else {
                    var sc = (204f * scaleMultiplier).coerceIn(152f, 228f) / ch.toFloat()
                    if (cw * sc > 224f) sc = 224f / cw.toFloat()
                    val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
                    // ColorOS 17 Center-Crop: 820x240 exposes [142..678] on phones; dock at x=142 and extrude [0..142] for foldables!
                    val left = if (canvasW == 820 && canvasH == 240) 142f else 0f
                    val top = (canvasH - nh) * 0.5f
                    drawLanczos2Premultiplied(cropped, out, left, top, nw, nh, clampEdge = true)
                    recycleCropped()
                    if (left > 0f) {
                        val spx = IntArray(canvasW * canvasH)
                        out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                        val refX = (left.roundToInt() + 1).coerceIn(0, canvasW - 1)
                        for (yy in 0 until canvasH) {
                            val v = spx[yy * canvasW + refX]
                            if (v != 0) for (xx in 0..left.roundToInt()) spx[yy * canvasW + xx] = v
                        }
                        out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                    }
                }
                return out
            }
        }

        if (effRightBleed && !effBottomBleed) {
            if (canvasW <= canvasH) {
                val nw = (188f * scaleMultiplier).coerceIn(136f, 214f)
                val sc = nw / cw.toFloat()
                val nh = max(1f, ch * sc)
                drawLanczos2Premultiplied(cropped, out, canvasW - nw, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
                recycleCropped()
                return out
            } else {
                var sc = (188f * scaleMultiplier).coerceIn(140f, 224f) / ch.toFloat()
                if (cw * sc > 224f) sc = 224f / cw.toFloat()
                val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
                val rightEdge = if (canvasW == 820 && canvasH == 240) 678f else canvasW.toFloat()
                val left = rightEdge - nw
                drawLanczos2Premultiplied(cropped, out, left, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
                recycleCropped()
                if (rightEdge < canvasW) {
                    val spx = IntArray(canvasW * canvasH)
                    out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                    val refX = (rightEdge.roundToInt() - 2).coerceIn(0, canvasW - 1)
                    for (yy in 0 until canvasH) {
                        val v = spx[yy * canvasW + refX]
                        if (v != 0) for (xx in (rightEdge.roundToInt() - 1) until canvasW) spx[yy * canvasW + xx] = v
                    }
                    out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                }
                return out
            }
        }

        if (effTopBleed && !effBottomBleed && !effLeftBleed && !effRightBleed) {
            // In 1x2 vertical pill (240x820, top cap radius = 120), use 158px width + 18px top inset so ring tips meet the curved cap cleanly
            // while lower characters (#52 天天基金 "基金") keep generous side margins!
            val isVertPill = canvasW < canvasH
            val targetW = if (isVertPill) min(158f, cw * (240f / 342f) * 0.92f) else min(210f, cw * (240f / 342f) * 1.08f)
            var sc = (targetW * scaleMultiplier) / cw.toFloat()
            if (ch * sc > canvasH * 0.80f) sc = (canvasH * 0.80f) / ch.toFloat()
            val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
            val left = (canvasW - nw) / 2f
            val topOff = if (isVertPill) 142f else 0f
            drawLanczos2Premultiplied(cropped, out, left, topOff, nw, nh, clampEdge = true)
            recycleCropped()
            if (topOff > 0f) {
                val spx = IntArray(canvasW * canvasH)
                out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                val refY = (topOff.roundToInt() + 1).coerceIn(0, canvasH - 1)
                for (yy in 0..topOff.roundToInt()) System.arraycopy(spx, refY * canvasW, spx, yy * canvasW, canvasW)
                out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
            }
            return out
        }

        if (effBottomBleed) {
            var topBorderHits = 0
            for (x in fullMinX..fullMaxX) if (((px[2 * w + x] ushr 24) and 0xFF) >= 160) topBorderHits++
            if (topBorderHits > cw * 0.45f) {
                recycleCropped()
                val badge240 = maskRoundedSquircle(scaleLanczos2Premultiplied(fg342, 240, 240, clampEdge = true), 240)
                val sz = (172f * scaleMultiplier).coerceIn(132f, 212f)
                val left = (canvasW - sz) / 2f; val top = (canvasH - sz) / 2f
                drawLanczos2Premultiplied(badge240, out, left, top, sz, sz, clampEdge = false)
                badge240.recycle()
                return out
            }
            val fullWidthBottomSpan = fullMinX <= 8 && fullMaxX >= w - 9
            // Horizontal 2x1 capsule (820x240) for full-width bottom book pages (#26 微信读书), wings+clouds (#22 飞常准), or mountain/horizon landscapes (#04 阳光惠生活):
            // Render 240x240 at center and seamlessly extend left/right horizons/foothills across [0..820] so ZERO abrupt square cliffs appear!
            val isBookSpan = fullWidthBottomSpan && isCleanHorizontalBottomBookSpan(px, w, h)
            val isWingCloud = fullWidthBottomSpan && !isBookSpan && isWingAndCloudBottomSpan(px, w, h)
            val isHorizonScene = fullWidthBottomSpan && !isBookSpan && !isWingCloud && isContinuousBottomHorizonSpan(px, w, h)
            if (canvasW > canvasH && (isBookSpan || isWingCloud || isHorizonScene)) {
                recycleCropped()
                val sz = canvasH.toFloat()
                val cxLeft = ((canvasW - canvasH) / 2).toFloat()
                drawLanczos2Premultiplied(fg342, out, cxLeft, 0f, sz, sz, clampEdge = true)
                when {
                    isWingCloud -> extendWingAndCloudInPlace(out, cxLeft.roundToInt(), (cxLeft + sz).roundToInt() - 1)
                    isHorizonScene -> extendHorizonFoothillsInPlace(out, cxLeft.roundToInt(), (cxLeft + sz).roundToInt() - 1)
                    else -> extendHorizontalBookPagesInPlace(out, cxLeft.roundToInt(), (cxLeft + sz).roundToInt() - 1)
                }
                return out
            }
            val targetW = if (canvasW == 240 && fullWidthBottomSpan) {
                240f
            } else if (canvasW == 240) {
                min(204f, cw * (240f / 342f) * 1.15f)
            } else {
                min(214f, cw * (240f / 342f) * 1.10f)
            }
            val sc = if (canvasW == 240 && fullWidthBottomSpan) 240f / cw.toFloat() else (targetW * scaleMultiplier) / cw.toFloat()
            val botAnchor = if (canvasW == 240 && canvasH == 820) 678f else canvasH.toFloat()
            val maxVisH = if (canvasW == 240 && canvasH == 820) 536f * 0.76f else canvasH * 0.80f
            val effSc = if (ch * sc > maxVisH) maxVisH / ch.toFloat() else sc
            val nw = max(1f, cw * effSc); val nh = max(1f, ch * effSc)
            // Keep 2x1 horizontal capsules centered ((canvasW - nw) / 2f) matching Monet 2x1 (#01 好游快爆!);
            // only dock right in narrow 240px-wide 1x2 vertical capsules when genuine right-wall bleed exists!
            val isRightCornerBleed = canvasW < canvasH && fullMaxX >= w - 6 && fullMinX >= 22
            val isLeftCornerBleed = effLeftBleed && fullMinX <= 6 && fullMaxX <= w - 16
            val left = when {
                isLeftCornerBleed -> if (canvasW == 820 && canvasH == 240) 142f else 0f
                isRightCornerBleed -> (canvasW - nw)
                else -> (canvasW - nw) / 2f
            }
            val top = botAnchor - nh
            drawLanczos2Premultiplied(cropped, out, left, top, nw, nh, clampEdge = isLeftCornerBleed || isRightCornerBleed)
            recycleCropped()
            if (botAnchor < canvasH) {
                val spx = IntArray(canvasW * canvasH)
                out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                val refY = (botAnchor.roundToInt() - 2).coerceIn(0, canvasH - 1)
                for (yy in (botAnchor.roundToInt() - 1) until canvasH) System.arraycopy(spx, refY * canvasW, spx, yy * canvasW, canvasW)
                out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
            }
            if (canvasW == 240 && canvasH == 820 && fullWidthBottomSpan && isHorizonScene && top >= 8f) {
                extendVerticalCrosshairUpwardInPlace(out, top.roundToInt())
            }
            return out
        }

        val solidMaskCap = BooleanArray(w * h) { (((px[it] ushr 24) and 0xFF) >= 115) }
        val anchorCap = computeOpticalBodyAnchor(solidMaskCap, w, h, fullMinX, fullMinY, coreMinX, coreMaxX, coreMinY, coreMaxY)
        val aspect = min(coreW, coreH).toFloat() / max(1, max(coreW, coreH)).toFloat()
        val opt = if (coreW > coreH && aspect < 0.68f) 1.14f else 1.0f
        val targetBox = (154f * opt * scaleMultiplier).coerceIn(106f, 206f)
        val maxHalfCapW = max(1f, max(anchorCap.cxInFull, cw - anchorCap.cxInFull))
        val maxHalfCapH = max(1f, max(anchorCap.cyInFull, ch - anchorCap.cyInFull))
        val sc = min(targetBox / anchorCap.effCoreSpan, min((canvasW * 0.5f - 10f) / maxHalfCapW, (canvasH * 0.5f - 10f) / maxHalfCapH))
        val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
        val left = canvasW * 0.5f - anchorCap.cxInFull * sc
        val top = canvasH * 0.5f - anchorCap.cyInFull * sc
        drawLanczos2Premultiplied(cropped, out, left, top, nw, nh, clampEdge = false)
        recycleCropped()
        return out
    }

    private fun extendLeftBleedShaftRay(canvasBmp: Bitmap, joinX: Int) {
        val w = canvasBmp.width; val h = canvasBmp.height
        if (joinX <= 2 || joinX + 26 >= w) return
        val px = IntArray(w * h)
        canvasBmp.getPixels(px, 0, w, 0, 0, w, h)

        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (dx in 3..24) {
            val cx = joinX + dx
            var wSum = 0f; var ySum = 0f
            for (y in 0 until h) {
                val a = ((px[y * w + cx] ushr 24) and 0xFF).toFloat()
                if (a > 60f) { wSum += a; ySum += y * a }
            }
            if (wSum > 200f) {
                xs.add(cx.toFloat())
                ys.add(ySum / wSum)
            }
        }
        if (xs.size < 8) return
        val mx = xs.average().toFloat(); val my = ys.average().toFloat()
        var num = 0f; var den = 1e-5f
        for (k in xs.indices) {
            val dx = xs[k] - mx
            num += dx * (ys[k] - my)
            den += dx * dx
        }
        val slope = (num / den).coerceIn(-1.5f, 1.5f)
        val xRef = joinX + 4
        val refA = FloatArray(h); val refR = FloatArray(h); val refG = FloatArray(h); val refB = FloatArray(h)
        for (y in 0 until h) {
            val c = px[y * w + xRef]
            val a = ((c ushr 24) and 0xFF).toFloat()
            refA[y] = a
            val f = a / 255f
            refR[y] = ((c ushr 16) and 0xFF) * f
            refG[y] = ((c ushr 8) and 0xFF) * f
            refB[y] = (c and 0xFF) * f
        }
        for (x in 0..(joinX + 3)) {
            val shiftY = (x - xRef) * slope
            for (y in 0 until h) {
                val sy = y - shiftY
                val y0 = floor(sy).toInt()
                if (y0 < -1 || y0 >= h) continue
                val wy = sy - y0
                val a0 = if (y0 in 0 until h) refA[y0] else 0f
                val a1 = if ((y0 + 1) in 0 until h) refA[y0 + 1] else 0f
                val aa = a0 * (1f - wy) + a1 * wy
                val aInt = aa.roundToInt().coerceIn(0, 255)
                if (aInt <= 1) continue
                val rr = (if (y0 in 0 until h) refR[y0] else 0f) * (1f - wy) + (if ((y0 + 1) in 0 until h) refR[y0 + 1] else 0f) * wy
                val gg = (if (y0 in 0 until h) refG[y0] else 0f) * (1f - wy) + (if ((y0 + 1) in 0 until h) refG[y0 + 1] else 0f) * wy
                val bb = (if (y0 in 0 until h) refB[y0] else 0f) * (1f - wy) + (if ((y0 + 1) in 0 until h) refB[y0 + 1] else 0f) * wy
                val denom = max(1f, aa)
                val rInt = ((rr * 255f) / denom).roundToInt().coerceIn(0, 255)
                val gInt = ((gg * 255f) / denom).roundToInt().coerceIn(0, 255)
                val bInt = ((bb * 255f) / denom).roundToInt().coerceIn(0, 255)
                val curA = (px[y * w + x] ushr 24) and 0xFF
                if (aInt >= curA) {
                    px[y * w + x] = (aInt shl 24) or (rInt shl 16) or (gInt shl 8) or bInt
                }
            }
        }
        canvasBmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun extendVerticalCrosshairUpwardInPlace(canvasBmp: Bitmap, joinY: Int) {
        val w = canvasBmp.width; val h = canvasBmp.height
        val yRef = (joinY + 3).coerceIn(0, h - 1)
        if (yRef <= 4) return
        val px = IntArray(w * h)
        canvasBmp.getPixels(px, 0, w, 0, 0, w, h)
        var runs = 0; var rx0 = -1; var rx1 = -1; var inR = false
        for (x in 0 until w) {
            val op = ((px[yRef * w + x] ushr 24) and 0xFF) >= 80
            if (op) {
                if (!inR) { runs++; if (rx0 == -1) rx0 = x; inR = true }
                rx1 = x
            } else inR = false
        }
        if (runs == 1 && (rx1 - rx0 + 1) in 2..14) {
            for (y in 0 until yRef) {
                for (x in (rx0 - 2).coerceAtLeast(0)..(rx1 + 2).coerceAtMost(w - 1)) {
                    px[y * w + x] = px[yRef * w + x]
                }
            }
            canvasBmp.setPixels(px, 0, w, 0, 0, w, h)
        }
    }

    private fun isContinuousBottomHorizonSpan(px: IntArray, w: Int, h: Int): Boolean {
        var isMonoAlphaOnly = true
        for (k in 0 until (w * h) step 19) {
            val c = px[k]
            if (((c ushr 24) and 0xFF) >= 40 && ((c and 0x00FFFFFF) != 0)) { isMonoAlphaOnly = false; break }
        }
        val minOpAlpha = if (isMonoAlphaOnly) 22 else 96
        val inset = max(6, (w * 0.085f).toInt())
        var topRowOp = 0
        for (x in inset..(w - 1 - inset) step 2) {
            if (((px[6 * w + x] ushr 24) and 0xFF) >= minOpAlpha) topRowOp++
        }
        if (topRowOp >= ((w - 2 * inset) / 2) * 0.25f) return false
        for (xEdge in intArrayOf(inset, w - 1 - inset)) {
            if (((px[(h - 8) * w + xEdge] ushr 24) and 0xFF) < minOpAlpha) return false
            // Scan bottom-up to find the continuous bottom mountain/horizon top (immune to detached thin horizontal crosshairs in the sky!)
            var ridgeTopY = h - 8
            var clearRun = 0
            for (y in (h - 8) downTo 6) {
                val op = ((px[y * w + xEdge] ushr 24) and 0xFF) >= minOpAlpha
                if (op) {
                    if (clearRun <= 4) {
                        ridgeTopY = y
                        clearRun = 0
                    } else break
                } else {
                    clearRun++
                }
            }
            if (ridgeTopY !in (h * 0.14f).toInt()..(h * 0.94f).toInt()) return false
        }
        // Reject busy multi-character illustrations (#03 圣经故事!) so human faces are never stretched horizontally across 820px!
        var busySteps = 0
        for (y in (h * 0.62f).toInt() until (h - 8) step 3) {
            for (x in (inset + 8) until (w - inset - 8) step 2) {
                val c0 = px[y * w + x]; val c1 = px[y * w + x - 2]
                if (((c0 ushr 24) and 0xFF) >= minOpAlpha && ((c1 ushr 24) and 0xFF) >= minOpAlpha) {
                    val d = if (isMonoAlphaOnly) abs(((c0 ushr 24) and 0xFF) - ((c1 ushr 24) and 0xFF)).toFloat()
                    else pdist(Color.red(c0).toFloat(), Color.green(c0).toFloat(), Color.blue(c0).toFloat(), Color.red(c1).toFloat(), Color.green(c1).toFloat(), Color.blue(c1).toFloat())
                    if (d > 38f) busySteps++
                }
            }
        }
        return busySteps <= 180
    }

    private fun extendHorizonFoothillsInPlace(canvasBmp: Bitmap, leftJoinX: Int, rightJoinX: Int) {
        val w = canvasBmp.width; val h = canvasBmp.height
        val px = IntArray(w * h)
        canvasBmp.getPixels(px, 0, w, 0, 0, w, h)
        var isMonoAlphaOnly = true
        for (k in 0 until (w * h) step 23) {
            val c = px[k]
            if (((c ushr 24) and 0xFF) >= 40 && ((c and 0x00FFFFFF) != 0)) { isMonoAlphaOnly = false; break }
        }
        val minRidgeA = if (isMonoAlphaOnly) 24 else 128
        val seamPad = 4
        val lRef = (leftJoinX + seamPad).coerceIn(0, w - 1)
        val rRef = (rightJoinX - seamPad).coerceIn(0, w - 1)

        // Detect optional thin horizontal crosshair line above the solid mountain body (#14 同花顺期货通 horizontal mint crosshair at y~94!)
        var crossTopY = -1; var crossBotY = -1
        for (y in 8 until (h * 0.62f).toInt()) {
            val lOp = ((px[y * w + lRef] ushr 24) and 0xFF) >= minRidgeA
            val rOp = ((px[y * w + (leftJoinX + (rightJoinX - leftJoinX) / 2)] ushr 24) and 0xFF) >= minRidgeA
            if (lOp && rOp) {
                if (crossTopY == -1) crossTopY = y
                crossBotY = y
            } else if (crossTopY != -1) {
                break
            }
        }
        val hasThinCrosshair = crossTopY != -1 && (crossBotY - crossTopY + 1) in 2..10 &&
            ((px[(crossBotY + 5).coerceAtMost(h - 1) * w + lRef] ushr 24) and 0xFF) < minRidgeA

        // Find solid continuous mountain top at lRef and rRef (skipping any detached thin horizontal crosshair above!)
        fun findMountainTop(xCol: Int): Int {
            for (y in 4 until (h - 6)) {
                if (hasThinCrosshair && y <= crossBotY + 3) continue
                if (((px[y * w + xCol] ushr 24) and 0xFF) >= minRidgeA) {
                    var solidBelow = 0
                    for (dy in 1..10) {
                        if (((px[(y + dy).coerceAtMost(h - 1) * w + xCol] ushr 24) and 0xFF) >= minRidgeA) solidBelow++
                    }
                    if (solidBelow >= 8) return y
                }
            }
            return h
        }
        val lTopY = findMountainTop(lRef)
        val rTopY = findMountainTop(rRef)
        val ridgeCapPx = 14f
        if (lTopY < h - 6 && lRef > 0) {
            val joinH = (h - lTopY).toFloat()
            val endH = max((h * 0.28f).coerceAtLeast(36f), min(joinH, joinH * 0.72f))
            for (x in 0 until lRef) {
                val u = (lRef - x).toFloat() / max(1f, lRef.toFloat())
                val ease = 0.5f - 0.5f * kotlin.math.cos(PI * u.coerceIn(0f, 1f)).toFloat()
                val curTop = h - (joinH + (endH - joinH) * ease)
                val spanCur = max(1f, h - curTop)
                for (y in 0 until h) {
                    val cov = (y + 0.5f - curTop + 0.6f).coerceIn(0f, 1f)
                    if (cov <= 0.01f) continue
                    val dyFromTop = (y - curTop).coerceAtLeast(0f)
                    val srcY = if (dyFromTop < ridgeCapPx && joinH > ridgeCapPx + 4f) {
                        (lTopY + dyFromTop).roundToInt().coerceIn(lTopY, h - 1)
                    } else {
                        val remCur = max(1f, spanCur - ridgeCapPx)
                        val remJoin = max(1f, joinH - ridgeCapPx)
                        (lTopY + ridgeCapPx + ((dyFromTop - ridgeCapPx) / remCur) * remJoin).roundToInt().coerceIn(lTopY, h - 1)
                    }
                    val sc = px[srcY * w + lRef]
                    val sa = ((sc ushr 24) and 0xFF)
                    val outA = (sa * cov).roundToInt().coerceIn(1, 255)
                    px[y * w + x] = (outA shl 24) or (sc and 0x00FFFFFF)
                }
            }
        }
        if (rTopY < h - 6 && rRef < w - 1) {
            val joinH = (h - rTopY).toFloat()
            val endH = max((h * 0.28f).coerceAtLeast(36f), min(joinH, joinH * 0.62f))
            val spanX = max(1f, (w - 1 - rRef).toFloat())
            for (x in (rRef + 1) until w) {
                val u = (x - rRef).toFloat() / spanX
                val ease = 0.5f - 0.5f * kotlin.math.cos(PI * u.coerceIn(0f, 1f)).toFloat()
                val curTop = h - (joinH + (endH - joinH) * ease)
                val spanCur = max(1f, h - curTop)
                for (y in 0 until h) {
                    val cov = (y + 0.5f - curTop + 0.6f).coerceIn(0f, 1f)
                    if (cov <= 0.01f) continue
                    val dyFromTop = (y - curTop).coerceAtLeast(0f)
                    val srcY = if (dyFromTop < ridgeCapPx && joinH > ridgeCapPx + 4f) {
                        (rTopY + dyFromTop).roundToInt().coerceIn(rTopY, h - 1)
                    } else {
                        val remCur = max(1f, spanCur - ridgeCapPx)
                        val remJoin = max(1f, joinH - ridgeCapPx)
                        (rTopY + ridgeCapPx + ((dyFromTop - ridgeCapPx) / remCur) * remJoin).roundToInt().coerceIn(rTopY, h - 1)
                    }
                    val sc = px[srcY * w + rRef]
                    val sa = ((sc ushr 24) and 0xFF)
                    val outA = (sa * cov).roundToInt().coerceIn(1, 255)
                    px[y * w + x] = (outA shl 24) or (sc and 0x00FFFFFF)
                }
            }
        }
        // Extend thin horizontal crosshair line seamlessly across [0..lRef] and [rRef..w-1] (#14 同花顺期货通!)
        if (hasThinCrosshair) {
            for (y in (crossTopY - 1).coerceAtLeast(0)..(crossBotY + 1).coerceAtMost(h - 1)) {
                val cSample = px[y * w + lRef]
                val csA = (cSample ushr 24) and 0xFF
                if (csA >= minRidgeA / 2) {
                    for (x in 0 until lRef) {
                        if (((px[y * w + x] ushr 24) and 0xFF) < csA) px[y * w + x] = cSample
                    }
                    for (x in (rRef + 1) until w) {
                        if (((px[y * w + x] ushr 24) and 0xFF) < csA) px[y * w + x] = cSample
                    }
                }
            }
        }
        canvasBmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun isWingAndCloudBottomSpan(px: IntArray, w: Int, h: Int): Boolean {
        val topClearLimit = (h * 0.44f).toInt()
        for (xEdge in intArrayOf(2, w - 3)) {
            var runs = 0; var inRun = false; var botOp = false
            var chromaticEdgePx = 0
            for (y in 0 until h) {
                val c = px[y * w + xEdge]
                val op = ((c ushr 24) and 0xFF) >= 96
                if (y < topClearLimit && op) return false
                if (op) {
                    val rr = (c ushr 16) and 0xFF; val gg = (c ushr 8) and 0xFF; val bb = c and 0xFF
                    if (maxOf(rr, gg, bb) - minOf(rr, gg, bb) > 36) chromaticEdgePx++
                }
                if (op && !inRun) { runs++; inRun = true }
                else if (!op) inRun = false
                if (y >= h - 2 && op) botOp = true
            }
            if (runs != 2 || !botOp || chromaticEdgePx > 6) return false
        }
        return true
    }

    private fun extendWingAndCloudInPlace(canvasBmp: Bitmap, leftJoinX: Int, rightJoinX: Int) {
        val w = canvasBmp.width; val h = canvasBmp.height
        val px = IntArray(w * h)
        canvasBmp.getPixels(px, 0, w, 0, 0, w, h)
        val lRef = (leftJoinX + 2).coerceIn(0, w - 1)
        val rRef = (rightJoinX - 2).coerceIn(0, w - 1)
        // 1) Extend bottom cloud horizon smoothly across [0..lRef] and [rRef..w-1]
        for (y in (h * 0.68f).toInt() until h) {
            val ro = y * w
            val lv = px[ro + lRef]
            if (((lv ushr 24) and 0xFF) > 0) for (x in 0..lRef) px[ro + x] = lv
            val rv = px[ro + rRef]
            if (((rv ushr 24) and 0xFF) > 0) for (x in rRef until w) px[ro + x] = rv
        }
        // 2) Taper upper airplane wingtips outward over 58px so wings end cleanly instead of chopped vertical cliffs!
        val wingY0 = (h * 0.44f).toInt(); val wingY1 = (h * 0.67f).toInt()
        var lwTop = -1; var lwBot = -1; var rwTop = -1; var rwBot = -1
        for (y in wingY0..wingY1) {
            if (((px[y * w + lRef] ushr 24) and 0xFF) >= 96) { if (lwTop == -1) lwTop = y; lwBot = y }
            if (((px[y * w + rRef] ushr 24) and 0xFF) >= 96) { if (rwTop == -1) rwTop = y; rwBot = y }
        }
        val spanExt = 58
        if (lwTop != -1 && lwBot >= lwTop) {
            val refCol = px[((lwTop + lwBot) / 2) * w + lRef]
            val cr = (refCol ushr 16) and 0xFF; val cg = (refCol ushr 8) and 0xFF; val cb = refCol and 0xFF
            val ca = (refCol ushr 24) and 0xFF
            val cy = 0.5f * (lwTop + lwBot + 1f); val halfH = 0.5f * (lwBot - lwTop + 1f)
            for (dx in 0..spanExt) {
                val x = lRef - dx
                if (x < 0) break
                val t = 1f - dx.toFloat() / spanExt.toFloat()
                val curHalf = max(0.8f, halfH * t)
                val curCy = cy + (1f - t) * 2.2f
                for (y in (lwTop - 2).coerceAtLeast(0)..(lwBot + 4).coerceAtMost(h - 1)) {
                    val cov = (curHalf + 0.5f - abs((y + 0.5f) - curCy)).coerceIn(0f, 1f)
                    if (cov > 0.02f) {
                        val aOut = (ca * cov).roundToInt().coerceIn(1, 255)
                        px[y * w + x] = (aOut shl 24) or (cr shl 16) or (cg shl 8) or cb
                    }
                }
            }
        }
        if (rwTop != -1 && rwBot >= rwTop) {
            val refCol = px[((rwTop + rwBot) / 2) * w + rRef]
            val cr = (refCol ushr 16) and 0xFF; val cg = (refCol ushr 8) and 0xFF; val cb = refCol and 0xFF
            val ca = (refCol ushr 24) and 0xFF
            val cy = 0.5f * (rwTop + rwBot + 1f); val halfH = 0.5f * (rwBot - rwTop + 1f)
            for (dx in 0..spanExt) {
                val x = rRef + dx
                if (x >= w) break
                val t = 1f - dx.toFloat() / spanExt.toFloat()
                val curHalf = max(0.8f, halfH * t)
                val curCy = cy + (1f - t) * 2.2f
                for (y in (rwTop - 2).coerceAtLeast(0)..(rwBot + 4).coerceAtMost(h - 1)) {
                    val cov = (curHalf + 0.5f - abs((y + 0.5f) - curCy)).coerceIn(0f, 1f)
                    if (cov > 0.02f) {
                        val aOut = (ca * cov).roundToInt().coerceIn(1, 255)
                        px[y * w + x] = (aOut shl 24) or (cr shl 16) or (cg shl 8) or cb
                    }
                }
            }
        }
        canvasBmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun renderMonochromeTile(
        monoAlpha432: FloatArray,
        bottomBleed: Boolean,
        glyphScale: Float,
        canvasW: Int,
        canvasH: Int,
        targetBox: Float,
        maxBox: Float,
        leftBleed: Boolean = false,
        topBleed: Boolean = false,
        rightBleed: Boolean = false,
    ): Bitmap {
        val effAlpha432 = if (canvasW != canvasH) unwrapTopBleedHeaderMono432(monoAlpha432) else monoAlpha432
        val effBottomBleed = if (effAlpha432 !== monoAlpha432) false else bottomBleed
        val effLeftBleed = if (effAlpha432 !== monoAlpha432) false else leftBleed
        val effRightBleed = if (effAlpha432 !== monoAlpha432) false else rightBleed
        val effTopBleed = if (effAlpha432 !== monoAlpha432) false else topBleed
        val alphaBmp432 = alphaArrayToBlackBitmap(effAlpha432, SIZE_432, SIZE_432)
        if (effTopBleed && !effBottomBleed && !effLeftBleed && !effRightBleed) {
            val res = renderTopBleedMonoTile(effAlpha432, alphaBmp432, canvasW, canvasH, glyphScale)
            alphaBmp432.recycle()
            return res
        }
        if (effLeftBleed && !effBottomBleed) {
            val res = renderLeftBleedMonoTile(effAlpha432, alphaBmp432, canvasW, canvasH, glyphScale)
            alphaBmp432.recycle()
            return res
        }
        if (effRightBleed && !effBottomBleed) {
            val res = renderRightBleedMonoTile(effAlpha432, alphaBmp432, canvasW, canvasH, glyphScale)
            alphaBmp432.recycle()
            return res
        }
        if (effBottomBleed) {
            val res = renderBottomBleedTile(effAlpha432, alphaBmp432, canvasW, canvasH, glyphScale)
            alphaBmp432.recycle()
            return res
        }

        var fullMinX = SIZE_432; var fullMaxX = -1; var fullMinY = SIZE_432; var fullMaxY = -1
        var coreMinX = SIZE_432; var coreMaxX = -1; var coreMinY = SIZE_432; var coreMaxY = -1
        for (y in 0 until SIZE_432) {
            val ro = y * SIZE_432
            for (x in 0 until SIZE_432) {
                val a = effAlpha432[ro + x]
                if (a >= 10f) {
                    if (x < fullMinX) fullMinX = x; if (x > fullMaxX) fullMaxX = x
                    if (y < fullMinY) fullMinY = y; if (y > fullMaxY) fullMaxY = y
                }
                if (a >= 115f) {
                    if (x < coreMinX) coreMinX = x; if (x > coreMaxX) coreMaxX = x
                    if (y < coreMinY) coreMinY = y; if (y > coreMaxY) coreMaxY = y
                }
            }
        }
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        if (fullMaxX < fullMinX) {
            alphaBmp432.recycle()
            return out
        }
        if (coreMaxX < coreMinX || coreMaxY < coreMinY) {
            coreMinX = fullMinX; coreMaxX = fullMaxX; coreMinY = fullMinY; coreMaxY = fullMaxY
        }

        val cw = fullMaxX - fullMinX + 1; val ch = fullMaxY - fullMinY + 1
        val coreW = coreMaxX - coreMinX + 1; val coreH = coreMaxY - coreMinY + 1
        var denseCnt = 0; var boxCnt = 0
        var coreMass = 0.0; var coreSumX = 0.0; var coreSumY = 0.0
        for (y in coreMinY..coreMaxY) {
            val ro = y * SIZE_432
            for (x in coreMinX..coreMaxX) {
                boxCnt++
                val a = effAlpha432[ro + x]
                if (a > 96f) {
                    denseCnt++
                    val ad = a.toDouble()
                    coreMass += ad
                    coreSumX += (x - coreMinX + 0.5) * ad
                    coreSumY += (y - coreMinY + 0.5) * ad
                }
            }
        }
        val density = denseCnt.toFloat() / max(1, boxCnt).toFloat()
        val aspect = min(coreW, coreH).toFloat() / max(1, max(coreW, coreH)).toFloat()
        val optFactor = when {
            coreW > coreH && aspect < 0.68f -> 1.0f + 0.22f * ((0.68f - aspect) / 0.32f).coerceIn(0f, 1f)
            density > 0.62f && aspect > 0.85f -> 0.93f
            density < 0.25f -> 1.08f
            else -> 1.0f
        }

        val solidMono = BooleanArray(TOTAL_432) { effAlpha432[it] >= 115f }
        val anchorMono = computeOpticalBodyAnchor(solidMono, SIZE_432, SIZE_432, fullMinX, fullMinY, coreMinX, coreMaxX, coreMinY, coreMaxY)
        val desiredMax = min(maxBox * max(1f, glyphScale), targetBox * optFactor * glyphScale)
        val marginM = min(canvasW, canvasH) * 0.055f
        val maxHalfMW = max(1f, max(anchorMono.cxInFull, cw - anchorMono.cxInFull))
        val maxHalfMH = max(1f, max(anchorMono.cyInFull, ch - anchorMono.cyInFull))
        val scale = min(desiredMax / anchorMono.effCoreSpan, min((canvasW * 0.5f - marginM) / maxHalfMW, (canvasH * 0.5f - marginM) / maxHalfMH))

        val srcSub = Bitmap.createBitmap(alphaBmp432, fullMinX, fullMinY, cw, ch)
        if (srcSub !== alphaBmp432) alphaBmp432.recycle()
        val dstW = cw * scale
        val dstH = ch * scale
        val pxLeft = canvasW * 0.5f - anchorMono.cxInFull * scale
        val pyTop = canvasH * 0.5f - anchorMono.cyInFull * scale
        drawLanczos2Premultiplied(srcSub, out, pxLeft, pyTop, dstW, dstH, clampEdge = false)
        srcSub.recycle()
        return out
    }

    private fun renderLeftBleedMonoTile(alpha432: FloatArray, bmp432: Bitmap, canvasW: Int, canvasH: Int, glyphScale: Float): Bitmap {
        if (canvasW == 240 && canvasH == 240) {
            // 240x240 monochrome.png has visible circle inside [25..215]; 1:1 from 432x432 docks cleanly to the circle rim!
            if (abs(glyphScale - 1.0f) < 0.03f) {
                return scaleLanczos2Premultiplied(bmp432, 240, 240, clampEdge = true)
            }
            val out240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
            val dstSz = 240f * glyphScale.coerceIn(0.68f, 1.35f)
            drawLanczos2Premultiplied(bmp432, out240, 0f, (240f - dstSz) * 0.5f, dstSz, dstSz, clampEdge = true)
            return out240
        }
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        var minX = SIZE_432; var maxX = -1; var minY = SIZE_432; var maxY = -1
        for (i in 0 until TOTAL_432) {
            if (alpha432[i] >= 12f) {
                val y = i / SIZE_432; val x = i % SIZE_432
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return out
        val cw = maxX - minX + 1; val ch = maxY - minY + 1
        val cropped = Bitmap.createBitmap(bmp432, 0, minY, maxX + 1, ch)
        fun recycleLeftCropped() {
            if (cropped !== bmp432) cropped.recycle()
        }
        val effCw = maxX + 1
        if (canvasW == 704 && canvasH == 704) {
            val nw = (530f * glyphScale.coerceIn(0.75f, 1.25f)).coerceIn(380f, 620f)
            val sc = nw / effCw.toFloat()
            val nh = max(1f, ch * sc)
            drawLanczos2Premultiplied(cropped, out, 0f, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
            recycleLeftCropped()
            return out
        }
        if (canvasW <= canvasH) {
            // 1x2 vertical capsule (240x820): dock flush to left wall x=0 at vertical center!
            val nw = (182f * glyphScale.coerceIn(0.75f, 1.25f)).coerceIn(132f, 208f)
            val sc = nw / effCw.toFloat()
            val nh = max(1f, ch * sc)
            drawLanczos2Premultiplied(cropped, out, 0f, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
            recycleLeftCropped()
            return out
        }
        // 2x1 horizontal capsule (820x240): only extrapolate thin piston shafts (#36 Steam); dock tall left-bleed logos (#05 斑马AI学) flush to x=0!
        var lMinY4 = SIZE_432; var lMaxY4 = -1
        for (yy in 0 until SIZE_432) {
            if ((0..52).any { xx -> alpha432[yy * SIZE_432 + xx] >= 48f }) {
                if (yy < lMinY4) lMinY4 = yy; if (yy > lMaxY4) lMaxY4 = yy
            }
        }
        val isThinShaftM = lMaxY4 >= lMinY4 && (lMaxY4 - lMinY4 + 1) <= (VP * 0.34f).toInt()
        if (isThinShaftM) {
            val nw = (188f * glyphScale.coerceIn(0.75f, 1.25f)).coerceIn(136f, 216f)
            val sc = nw / effCw.toFloat()
            val nh = max(1f, ch * sc)
            val left = (canvasW * 0.5f - nw * 0.56f).roundToInt().toFloat()
            val top = (canvasH - nh) * 0.5f
            drawLanczos2Premultiplied(cropped, out, left, top, nw, nh, clampEdge = false)
            recycleLeftCropped()
            extendLeftBleedShaftRay(out, left.roundToInt())
        } else {
            val innerLeftX = minX.coerceIn(0, 52)
            val tightCrop = Bitmap.createBitmap(bmp432, innerLeftX, minY, max(1, maxX - innerLeftX + 1), ch)
            if (cropped !== bmp432 && cropped !== tightCrop) cropped.recycle()
            var sc = (204f * glyphScale.coerceIn(0.75f, 1.25f)).coerceIn(152f, 228f) / ch.toFloat()
            if (tightCrop.width * sc > 224f) sc = 224f / tightCrop.width.toFloat()
            val nw = max(1f, tightCrop.width * sc); val nh = max(1f, ch * sc)
            val leftM = if (canvasW == 820 && canvasH == 240) 142f else 0f
            drawLanczos2Premultiplied(tightCrop, out, leftM, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
            if (tightCrop !== bmp432) tightCrop.recycle()
            if (leftM > 0f) {
                val spx = IntArray(canvasW * canvasH)
                out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                val refX = (leftM.roundToInt() + 1).coerceIn(0, canvasW - 1)
                for (yy in 0 until canvasH) {
                    val v = spx[yy * canvasW + refX]
                    if (v != 0) for (xx in 0..leftM.roundToInt()) spx[yy * canvasW + xx] = v
                }
                out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
            }
        }
        return out
    }

    private fun renderRightBleedMonoTile(alpha432: FloatArray, bmp432: Bitmap, canvasW: Int, canvasH: Int, glyphScale: Float): Bitmap {
        if (canvasW == 240 && canvasH == 240) {
            val scaled = scaleLanczos2Premultiplied(bmp432, 240, 240, clampEdge = true)
            val spx = IntArray(240 * 240)
            scaled.getPixels(spx, 0, 240, 0, 0, 240, 240)
            scaled.recycle()
            var maxXb = -1
            for (i in spx.indices) if (((spx[i] ushr 24) and 0xFF) >= 40 && (i % 240) > maxXb) maxXb = i % 240
            if (maxXb in 206..238) {
                val srcCol = (maxXb - 1).coerceAtLeast(0)
                for (y in 0 until 240) {
                    val v = spx[y * 240 + srcCol]
                    for (x in maxXb until 240) spx[y * 240 + x] = v
                }
            }
            return Bitmap.createBitmap(spx, 240, 240, Bitmap.Config.ARGB_8888)
        }
        if (canvasW == 704 && canvasH == 704 && abs(glyphScale - 1.0f) < 0.03f) {
            val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP)
            val res704 = scaleLanczos2Premultiplied(inner342, 704, 704, clampEdge = true)
            if (inner342 !== res704) inner342.recycle()
            return res704
        }
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        var minX = SIZE_432; var maxX = -1; var minY = SIZE_432; var maxY = -1
        for (i in 0 until TOTAL_432) {
            if (alpha432[i] >= 12f) {
                val y = i / SIZE_432; val x = i % SIZE_432
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return out
        val innerRightX = maxX.coerceIn(SIZE_432 - 53, SIZE_432 - 1)
        val cw = max(1, innerRightX - minX + 1); val ch = max(1, maxY - minY + 1)
        val cropped = Bitmap.createBitmap(bmp432, minX, minY, cw, ch)
        if (canvasW <= canvasH) {
            val nw = (188f * glyphScale.coerceIn(0.75f, 1.25f)).coerceIn(136f, 214f)
            val sc = nw / cw.toFloat()
            val nh = max(1f, ch * sc)
            drawLanczos2Premultiplied(cropped, out, canvasW - nw, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
        } else {
            var sc = (188f * glyphScale.coerceIn(0.75f, 1.25f)).coerceIn(140f, 224f) / ch.toFloat()
            if (cw * sc > 224f) sc = 224f / cw.toFloat()
            val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
            val rightEdgeM = if (canvasW == 820 && canvasH == 240) 678f else canvasW.toFloat()
            drawLanczos2Premultiplied(cropped, out, rightEdgeM - nw, (canvasH - nh) * 0.5f, nw, nh, clampEdge = true)
            if (rightEdgeM < canvasW) {
                val spx = IntArray(canvasW * canvasH)
                out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
                val refX = (rightEdgeM.roundToInt() - 2).coerceIn(0, canvasW - 1)
                for (yy in 0 until canvasH) {
                    val v = spx[yy * canvasW + refX]
                    if (v != 0) for (xx in (rightEdgeM.roundToInt() - 1) until canvasW) spx[yy * canvasW + xx] = v
                }
                out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
            }
        }
        if (cropped !== bmp432) cropped.recycle()
        return out
    }

    private fun renderBottomBleedTile(alpha432: FloatArray, bmp432: Bitmap, canvasW: Int, canvasH: Int, glyphScale: Float): Bitmap {
        if (canvasW == 240 && canvasH == 240) {
            if (abs(glyphScale - 1.0f) >= 0.03f) {
                val out240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                val dstSz = (240f * glyphScale.coerceIn(0.68f, 1.35f))
                val left = (240f - dstSz) / 2f
                val top = 240f - dstSz
                drawLanczos2Premultiplied(bmp432, out240, left, top, dstSz, dstSz, clampEdge = false)
                return out240
            }
            val scaled = scaleLanczos2Premultiplied(bmp432, 240, 240, clampEdge = true)
            val spx = IntArray(240 * 240)
            scaled.getPixels(spx, 0, 240, 0, 0, 240, 240)
            var minXb = 240; var maxXb = -1; var maxYb = -1
            for (i in spx.indices) {
                if (((spx[i] ushr 24) and 0xFF) >= 40) {
                    val y = i / 240; val x = i % 240
                    if (x < minXb) minXb = x; if (x > maxXb) maxXb = x
                    if (y > maxYb) maxYb = y
                }
            }
            if (maxYb in 206..238) {
                for (y in maxYb until 240) System.arraycopy(spx, (maxYb - 1) * 240, spx, y * 240, 240)
            }
            if (minXb in 20..29) {
                for (y in 0 until 240) {
                    val v = spx[y * 240 + minXb + 1]
                    for (x in 0..minXb) spx[y * 240 + x] = v
                }
            }
            if (maxXb in 210..220) {
                for (y in 0 until 240) {
                    val v = spx[y * 240 + maxXb - 1]
                    for (x in maxXb until 240) spx[y * 240 + x] = v
                }
            }
            scaled.recycle()
            return Bitmap.createBitmap(spx, 240, 240, Bitmap.Config.ARGB_8888)
        }

        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        var minX = SIZE_432; var maxX = -1; var minY = SIZE_432; var maxY = -1
        for (i in 0 until TOTAL_432) {
            if (alpha432[i] >= 12f) {
                val y = i / SIZE_432; val x = i % SIZE_432
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return out
        val cw = maxX - minX + 1; val ch = maxY - minY + 1
        val fullWidthBottom432 = minX <= 48 && maxX >= SIZE_432 - 49
        if (canvasW == 704 && canvasH == 704 && fullWidthBottom432 && abs(glyphScale - 1.0f) < 0.03f) {
            val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP)
            val res704 = scaleLanczos2Premultiplied(inner342, 704, 704, clampEdge = true)
            if (inner342 !== res704) inner342.recycle()
            return res704
        }
        if (canvasW == 820 && canvasH == 240 && fullWidthBottom432) {
            val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP)
            val ipx = IntArray(VP_N)
            inner342.getPixels(ipx, 0, VP, 0, 0, VP, VP)
            val isBook = isCleanHorizontalBottomBookSpan(ipx, VP, VP)
            val isWingCloud = !isBook && isWingAndCloudBottomSpan(ipx, VP, VP)
            val isHorizonScene = !isBook && !isWingCloud && isContinuousBottomHorizonSpan(ipx, VP, VP)
            if (isBook || isWingCloud || isHorizonScene) {
                val cxLeft = (canvasW - canvasH) / 2
                drawLanczos2Premultiplied(inner342, out, cxLeft.toFloat(), 0f, 240f, 240f, clampEdge = true)
                inner342.recycle()
                when {
                    isWingCloud -> extendWingAndCloudInPlace(out, cxLeft, cxLeft + 239)
                    isHorizonScene -> extendHorizonFoothillsInPlace(out, cxLeft, cxLeft + 239)
                    else -> extendHorizontalBookPagesInPlace(out, cxLeft, cxLeft + 239)
                }
                return out
            }
            inner342.recycle()
        }
        val targetW = if (canvasW == 240 && canvasH == 820 && fullWidthBottom432) {
            240f
        } else {
            when {
                canvasW == 240 && canvasH == 820 -> min(210f, cw * (240f / 432f) * 1.25f)
                canvasW == 820 && canvasH == 240 -> min(220f, cw * (240f / 432f) * 1.15f)
                else -> min(520f, cw * (704f / 432f) * 0.95f)
            } * glyphScale.coerceIn(0.75f, 1.25f)
        }
        val isLeftAndBottom432 = minX <= 51 && maxX <= SIZE_432 - 48 && maxY >= SIZE_432 - 52
        val cropStartX = if (isLeftAndBottom432) minX.coerceIn(0, 46) else minX
        val effCw = maxX - cropStartX + 1
        var sc = targetW / effCw.toFloat()
        val maxVisHM = if (canvasW == 240 && canvasH == 820) 536f * 0.74f else canvasH * 0.78f
        if (ch * sc > maxVisHM) sc = maxVisHM / ch.toFloat()
        val nw = max(1, (effCw * sc).roundToInt())
        val nh = max(1, (ch * sc).roundToInt())
        val cropped = Bitmap.createBitmap(bmp432, cropStartX, minY, effCw, ch)
        val scaled = Bitmap.createScaledBitmap(cropped, nw, nh, true)
        if (scaled !== cropped && cropped !== bmp432) cropped.recycle()
        val touchBottom = maxY >= SIZE_432 - 52
        val botAnchorM = if (canvasW == 240 && canvasH == 820) 678 else canvasH
        val topY = if (touchBottom) (botAnchorM - nh).toFloat() else ((canvasH - nh) / 2).toFloat()
        val leftX = if (isLeftAndBottom432) (if (canvasW == 820 && canvasH == 240) 142f else 0f) else ((canvasW - nw) / 2).toFloat()
        Canvas(out).drawBitmap(scaled, leftX, topY, Paint(Paint.FILTER_BITMAP_FLAG))
        if (scaled !== bmp432) scaled.recycle()
        if (touchBottom && botAnchorM < canvasH) {
            val spx = IntArray(canvasW * canvasH)
            out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
            val refY = (botAnchorM - 2).coerceIn(0, canvasH - 1)
            for (yy in (botAnchorM - 1) until canvasH) System.arraycopy(spx, refY * canvasW, spx, yy * canvasW, canvasW)
            out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
        }
        if (canvasW == 240 && canvasH == 820 && fullWidthBottom432 && topY >= 8f) {
            extendVerticalCrosshairUpwardInPlace(out, topY.roundToInt())
        }
        return out
    }

    private fun ryFromS(sIdx: Int, pw: Int): Int = sIdx / pw

    private fun isCleanHorizontalBottomBookSpan(px: IntArray, w: Int, h: Int): Boolean {
        val upperClearLimit = (h * 0.62f).toInt()
        val bookStartMin = (h * 0.64f).toInt()
        val bookStartMax = (h * 0.93f).toInt()
        for (xEdge in intArrayOf(2, w - 3)) {
            var firstOp = -1
            for (y in 0 until h) {
                val op = ((px[y * w + xEdge] ushr 24) and 0xFF) >= 96
                if (y < upperClearLimit && op) return false
                if (op && firstOp == -1) firstOp = y
                if (firstOp != -1 && y >= firstOp + 2 && !op && y < h - 2) return false
            }
            if (firstOp !in bookStartMin..bookStartMax) return false
        }
        return true
    }

    private fun extendHorizontalBookPagesInPlace(canvasBmp: Bitmap, leftJoinX: Int, rightJoinX: Int) {
        val w = canvasBmp.width; val h = canvasBmp.height
        val px = IntArray(w * h)
        canvasBmp.getPixels(px, 0, w, 0, 0, w, h)
        val lRef = (leftJoinX + 2).coerceIn(0, w - 1)
        val rRef = (rightJoinX - 2).coerceIn(0, w - 1)
        for (y in (h * 0.62f).toInt() until h) {
            val ro = y * w
            val lv = px[ro + lRef]
            if (((lv ushr 24) and 0xFF) > 0) {
                for (x in 0..lRef) px[ro + x] = lv
            }
            val rv = px[ro + rRef]
            if (((rv ushr 24) and 0xFF) > 0) {
                for (x in rRef until w) px[ro + x] = rv
            }
        }
        canvasBmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun renderTopBleedMonoTile(alpha432: FloatArray, bmp432: Bitmap, canvasW: Int, canvasH: Int, glyphScale: Float): Bitmap {
        if (canvasW == 240 && canvasH == 240) {
            val scaled = scaleLanczos2Premultiplied(bmp432, 240, 240, clampEdge = true)
            val spx = IntArray(240 * 240)
            scaled.getPixels(spx, 0, 240, 0, 0, 240, 240)
            scaled.recycle()
            var minYb = 240
            for (i in spx.indices) {
                if (((spx[i] ushr 24) and 0xFF) >= 40) {
                    val y = i / 240
                    if (y < minYb) minYb = y
                }
            }
            if (minYb in 18..31) {
                val srcRow = (minYb + 1).coerceAtMost(239)
                for (y in 0..minYb) System.arraycopy(spx, srcRow * 240, spx, y * 240, 240)
            }
            return Bitmap.createBitmap(spx, 240, 240, Bitmap.Config.ARGB_8888)
        }
        if (canvasW == 704 && canvasH == 704 && abs(glyphScale - 1.0f) < 0.03f) {
            val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP)
            val res704 = scaleLanczos2Premultiplied(inner342, 704, 704, clampEdge = true)
            if (inner342 !== res704) inner342.recycle()
            return res704
        }
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        var minX = SIZE_432; var maxX = -1; var minY = SIZE_432; var maxY = -1
        for (i in 0 until TOTAL_432) {
            if (alpha432[i] >= 12f) {
                val y = i / SIZE_432; val x = i % SIZE_432
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return out
        val cw = maxX - minX + 1; val ch = maxY - minY + 1
        val isVertPillM = canvasW < canvasH
        val targetW = (if (isVertPillM) min(158f, cw * (240f / 342f) * 0.92f) else min(210f, cw * (240f / 342f) * 1.08f)) *
            glyphScale.coerceIn(0.75f, 1.25f)
        var sc = targetW / cw.toFloat()
        if (ch * sc > canvasH * 0.80f) sc = (canvasH * 0.80f) / ch.toFloat()
        val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
        val cropped = Bitmap.createBitmap(bmp432, minX, minY, cw, ch)
        val topOffM = if (isVertPillM) 142f else 0f
        drawLanczos2Premultiplied(cropped, out, (canvasW - nw) * 0.5f, topOffM, nw, nh, clampEdge = true)
        if (cropped !== bmp432) cropped.recycle()
        if (topOffM > 0f) {
            val spx = IntArray(canvasW * canvasH)
            out.getPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
            val refY = (topOffM.roundToInt() + 1).coerceIn(0, canvasH - 1)
            for (yy in 0..topOffM.roundToInt()) System.arraycopy(spx, refY * canvasW, spx, yy * canvasW, canvasW)
            out.setPixels(spx, 0, canvasW, 0, 0, canvasW, canvasH)
        }
        return out
    }

    private fun renderDualCornerBleedSquareMono(alpha432: FloatArray, canvasSz: Int, inset190: Boolean): Bitmap {
        val bmp432 = alphaArrayToBlackBitmap(alpha432, SIZE_432, SIZE_432)
        if (inset190 && canvasSz == 240) {
            val scaled = scaleLanczos2Premultiplied(bmp432, 240, 240, clampEdge = true)
            bmp432.recycle()
            val spx = IntArray(240 * 240)
            scaled.getPixels(spx, 0, 240, 0, 0, 240, 240)
            scaled.recycle()
            // Extrapolate [25..215] edge bleeds across outer [0..24] and [215..239] margin of monochrome.png!
            for (y in 0 until 240) {
                if (((spx[y * 240 + 26] ushr 24) and 0xFF) >= 40) {
                    val v = spx[y * 240 + 26]
                    for (x in 0..25) spx[y * 240 + x] = v
                }
                if (((spx[y * 240 + 213] ushr 24) and 0xFF) >= 40) {
                    val v = spx[y * 240 + 213]
                    for (x in 214 until 240) spx[y * 240 + x] = v
                }
            }
            for (x in 0 until 240) {
                if (((spx[26 * 240 + x] ushr 24) and 0xFF) >= 40) {
                    val v = spx[26 * 240 + x]
                    for (y in 0..25) spx[y * 240 + x] = v
                }
                if (((spx[213 * 240 + x] ushr 24) and 0xFF) >= 40) {
                    val v = spx[213 * 240 + x]
                    for (y in 214 until 240) spx[y * 240 + x] = v
                }
            }
            return Bitmap.createBitmap(spx, 240, 240, Bitmap.Config.ARGB_8888)
        }
        val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP)
        bmp432.recycle()
        val res = scaleLanczos2Premultiplied(inner342, canvasSz, canvasSz, clampEdge = true)
        if (inner342 !== res) inner342.recycle()
        return res
    }

    private fun renderDualCornerBleedCapsuleColor(fg342: Bitmap, canvasW: Int, canvasH: Int, scaleMultiplier: Float): Bitmap {
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val px = IntArray(VP_N)
        fg342.getPixels(px, 0, VP, 0, 0, VP, VP)
        val bin = BooleanArray(VP_N) { ((px[it] ushr 24) and 0xFF) >= 24 }
        val (lbl, num, cnts) = labelComponents(dilate(bin, VP, VP, 3), VP, VP)
        val sc = (min(canvasW, canvasH).toFloat() / VP.toFloat()) *
            (if (canvasW > canvasH) 0.96f else 0.92f) * scaleMultiplier.coerceIn(0.80f, 1.18f)
        var intMinX = VP; var intMaxX = -1; var intMinY = VP; var intMaxY = -1
        val intPx = IntArray(VP_N)
        var hasInteriorLockup = false
        for (cid in 1..num) {
            if (cnts[cid] < 120) continue
            var cx0 = VP; var cx1 = -1; var cy0 = VP; var cy1 = -1
            for (i in 0 until VP_N) if (lbl[i] == cid && px[i] != 0) {
                val y = i / VP; val x = i % VP
                if (x < cx0) cx0 = x; if (x > cx1) cx1 = x
                if (y < cy0) cy0 = y; if (y > cy1) cy1 = y
            }
            if (cx1 < cx0) continue
            val isEdgeComp = cx0 <= 6 || cx1 >= VP - 7 || cy0 <= 6 || cy1 >= VP - 7
            if (!isEdgeComp) {
                hasInteriorLockup = true
                if (cx0 < intMinX) intMinX = cx0; if (cx1 > intMaxX) intMaxX = cx1
                if (cy0 < intMinY) intMinY = cy0; if (cy1 > intMaxY) intMaxY = cy1
                for (i in 0 until VP_N) if (lbl[i] == cid && px[i] != 0) intPx[i] = px[i]
                continue
            }
            val cw = cx1 - cx0 + 1; val ch = cy1 - cy0 + 1
            val subPx = IntArray(cw * ch)
            for (yy in 0 until ch) {
                for (xx in 0 until cw) {
                    val gi = (cy0 + yy) * VP + (cx0 + xx)
                    if (lbl[gi] == cid) subPx[yy * cw + xx] = px[gi]
                }
            }
            val compBmp = Bitmap.createBitmap(subPx, cw, ch, Bitmap.Config.ARGB_8888)
            val nw = max(1f, cw * sc); val nh = max(1f, ch * sc)
            val left = when {
                cx0 <= 6 -> 0f
                cx1 >= VP - 7 -> canvasW - nw
                else -> (canvasW - nw) * 0.5f
            }
            val top = when {
                cy1 >= VP - 7 -> canvasH - nh
                cy0 <= 6 -> 0f
                else -> (canvasH - nh) * 0.5f
            }
            drawLanczos2Premultiplied(compBmp, out, left, top, nw, nh, clampEdge = true)
            compBmp.recycle()
        }
        if (hasInteriorLockup && intMaxX >= intMinX) {
            val iw = intMaxX - intMinX + 1; val ih = intMaxY - intMinY + 1
            val subInt = IntArray(iw * ih)
            for (yy in 0 until ih) System.arraycopy(intPx, (intMinY + yy) * VP + intMinX, subInt, yy * iw, iw)
            val intBmp = Bitmap.createBitmap(subInt, iw, ih, Bitmap.Config.ARGB_8888)
            val nw = max(1f, iw * sc); val nh = max(1f, ih * sc)
            drawLanczos2Premultiplied(intBmp, out, (canvasW - nw) * 0.5f, (canvasH - nh) * 0.5f, nw, nh, clampEdge = false)
            intBmp.recycle()
        }
        return out
    }

    private fun renderDualCornerBleedCapsuleMono(alpha432: FloatArray, canvasW: Int, canvasH: Int, glyphScale: Float): Bitmap {
        val bmp432 = alphaArrayToBlackBitmap(alpha432, SIZE_432, SIZE_432)
        val inner342 = Bitmap.createBitmap(bmp432, 45, 45, VP, VP)
        bmp432.recycle()
        val res = renderDualCornerBleedCapsuleColor(inner342, canvasW, canvasH, glyphScale)
        inner342.recycle()
        return res
    }

    private fun adaptGlyphColorsForDark(
        glyph: Bitmap,
        brandColor: Int?,
        preferBrandTintOnWhite: Boolean,
        nativePlateIsDark: Boolean = false,
    ): Bitmap {
        val w = glyph.width; val h = glyph.height
        val pixels = IntArray(w * h)
        glyph.getPixels(pixels, 0, w, 0, 0, w, h)

        var visibleCount = 0; var whiteLikeCount = 0; var darkAchromaticCount = 0
        var chromaticCount = 0; var dimChromaticCount = 0; var vividAccentCount = 0

        for (y in 1 until (h - 1)) {
            val ro = y * w
            for (x in 1 until (w - 1)) {
                val idx = ro + x
                val c = pixels[idx]
                if (Color.alpha(c) < 180) continue
                if (Color.alpha(pixels[idx - 1]) < 130 || Color.alpha(pixels[idx + 1]) < 130 ||
                    Color.alpha(pixels[idx - w]) < 130 || Color.alpha(pixels[idx + w]) < 130
                ) continue
                visibleCount++
                val oklch = ColorMath.argbToOklch(c)
                if (oklch.c >= 0.048 && !(oklch.l < 0.44 && oklch.c < 0.095)) {
                    chromaticCount++
                    if (oklch.l < 0.48) dimChromaticCount++
                    if (oklch.c >= 0.105 && oklch.l >= 0.45) vividAccentCount++
                } else if (oklch.l > 0.85) {
                    whiteLikeCount++
                } else if (oklch.l < 0.52) {
                    // Include charcoal/dark-brown low-chroma glyphs (#01 KakaoTalk brown bubble, c001apk, PiliPlus) so they lift cleanly on dark #151517!
                    darkAchromaticCount++
                }
            }
        }
        if (visibleCount == 0) return glyph.copy(Bitmap.Config.ARGB_8888, false)

        val whiteRatio = whiteLikeCount.toFloat() / visibleCount
        val darkRatio = darkAchromaticCount.toFloat() / visibleCount
        val chromaticRatio = chromaticCount.toFloat() / visibleCount
        val hasMascotDarkFeatures = darkRatio >= 0.020f
        val hasIntentionalVividAccent = vividAccentCount >= max(8, (visibleCount * 0.022f).toInt())

        // Measure interior luminance percentiles (eroded by 2px so anti-aliased edge pixels never skew shading!)
        val visLums = ArrayList<Float>(visibleCount)
        val opMask = BooleanArray(w * h) { Color.alpha(pixels[it]) >= 180 }
        val er2Mask = erode(opMask, w, h, 2)
        for (i in pixels.indices) {
            if (er2Mask[i]) {
                val c = pixels[i]
                visLums.add(0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c))
            }
        }
        visLums.sort()
        val p05L = if (visLums.isNotEmpty()) visLums[(visLums.size * 0.05f).toInt()] else 128f
        val p50L = if (visLums.isNotEmpty()) visLums[(visLums.size * 0.50f).toInt()] else 128f
        val p95L = if (visLums.isNotEmpty()) visLums[(visLums.size * 0.95f).toInt().coerceAtMost(visLums.size - 1)] else 128f
        val p99L = if (visLums.isNotEmpty()) visLums[(visLums.size * 0.99f).toInt().coerceAtMost(visLums.size - 1)] else 128f

        // 1. Multi-tier overlapping light/pastel single-hue glyph on brand background (e.g. #30 PayPal: Back P 191, Front P 231, Overlap 255!):
        // Never overwrite multi-hue icons (#10 ALDI MOBILE) or pure-white dashed-ring logos (#45 Signal whiteRatio > 0.76f) with a ramp!
        if (!hasIntentionalVividAccent && whiteRatio < 0.76f && visLums.size >= 40 && p05L > 145f && p99L > 240f && (p99L - p05L) in 20f..115f && darkRatio < 0.04f && brandColor != null) {
            val brandOk = ColorMath.argbToOklch(brandColor)
            val baseC = brandOk.c.coerceIn(0.085, 0.145)
            val spanL = max(18f, p99L - p05L)
            for (i in pixels.indices) {
                val c = pixels[i]
                val a = Color.alpha(c)
                if (a == 0) continue
                val pxL = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                val t = ((pxL - p05L) / spanL).coerceIn(0f, 1f)
                val mappedOkL = 0.62 + 0.375 * t
                val mappedOkC = baseC * (1.0 - 0.92 * t * t)
                pixels[i] = ColorMath.oklchToArgb(ColorMath.Oklch(mappedOkL.coerceIn(0.58, 0.995), mappedOkC, brandOk.hRad), a)
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        val isWhiteWordmarkWithCompactAccent = !nativePlateIsDark && preferBrandTintOnWhite && brandColor != null &&
            hasIntentionalVividAccent && whiteRatio > 0.78f && chromaticRatio < 0.16f && !hasMascotDarkFeatures && p50L >= 236f
        if (isWhiteWordmarkWithCompactAccent) {
            // Tint white wordmark strokes to harmonized brand color while keeping intentional vivid accent dots (#46 淘宝 top-left yellow dot!) intact!
            val (topBrand, bottomBrand) = ColorMath.harmonizeBrandForDarkBg(brandColor)
            val tr = Color.red(topBrand).toFloat(); val tg = Color.green(topBrand).toFloat(); val tb = Color.blue(topBrand).toFloat()
            val br = Color.red(bottomBrand).toFloat(); val bg = Color.green(bottomBrand).toFloat(); val bb = Color.blue(bottomBrand).toFloat()
            for (i in pixels.indices) {
                val c = pixels[i]
                val a = Color.alpha(c)
                if (a == 0) continue
                val ok = ColorMath.argbToOklch(c)
                if (ok.c < 0.065) {
                    val yRatio = (i / w).toFloat() / max(1, h - 1).toFloat()
                    val gr = (tr + (br - tr) * yRatio).roundToInt().coerceIn(0, 255)
                    val gg = (tg + (bg - tg) * yRatio).roundToInt().coerceIn(0, 255)
                    val gb = (tb + (bb - tb) * yRatio).roundToInt().coerceIn(0, 255)
                    pixels[i] = Color.argb(a, gr, gg, gb)
                }
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        if ((!nativePlateIsDark && !hasIntentionalVividAccent && whiteRatio > 0.72f && chromaticRatio < 0.14f && !hasMascotDarkFeatures && ((p99L - p05L) < 24f || (whiteRatio > 0.80f && p50L >= 236f && (p95L - p05L) < 28f)) && (preferBrandTintOnWhite || brandColor == null)) ||
            (darkRatio > 0.70f && chromaticRatio < 0.15f && (p95L - p05L) <= 28f)
        ) {
            val effBrand = if (whiteRatio > 0.72f && !preferBrandTintOnWhite) null else brandColor
            val (topBrand, bottomBrand) = ColorMath.harmonizeBrandForDarkBg(effBrand)
            val tinted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(tinted)
            canvas.drawBitmap(glyph, 0f, 0f, null)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), topBrand, bottomBrand, Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            return tinted
        }

        if (chromaticRatio < 0.05f && whiteRatio >= 0.14f && darkRatio >= 0.18f) {
            // Option B (Pop-art / comic thick-black-framed hollow ring around central black symbol, e.g. #35 红果免费漫剧):
            // Keep POSITIVE visual polarity on Dark #151517: tint the white front play ring to vibrant brand color,
            // punch the inner black play symbol to transparent dark cutout, and render the outer 3D comic shadow rim as subtle dark-brand charcoal!
            if (brandColor != null && !nativePlateIsDark) {
                val nPx = w * h
                val visM = BooleanArray(nPx) { Color.alpha(pixels[it]) >= 160 }
                val extAdj = dilate(BooleanArray(nPx) { !visM[it] }, w, h, 2)
                val dkM = BooleanArray(nPx) {
                    if (!visM[it]) false else {
                        val c = pixels[it]
                        (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) < 90f
                    }
                }
                val (dkLbl, dkCnt, dkAreas) = labelComponents(dkM, w, h)
                val touchesExt = BooleanArray(dkCnt + 1)
                for (i in 0 until nPx) {
                    val lb = dkLbl[i]
                    if (lb > 0 && extAdj[i]) touchesExt[lb] = true
                }
                var outerDkArea = 0
                var maxInnerDkArea = 0
                for (cid in 1..dkCnt) {
                    if (touchesExt[cid]) outerDkArea += dkAreas[cid]
                    else if (dkAreas[cid] > maxInnerDkArea) maxInnerDkArea = dkAreas[cid]
                }
                // Require dkM to form a closed 360-degree outer frame enclosing >= 65% of the white pixels (红果 = true; #03 帮帮识字 open puppy ears = false!)
                val dkFilled = fillHoles(dkM, w, h)
                var wTotOptB = 0; var wEncOptB = 0
                for (i in 0 until nPx) if (visM[i] && !dkM[i]) {
                    wTotOptB++
                    if (dkFilled[i]) wEncOptB++
                }
                val closedBlackRing = wTotOptB >= 200 && wEncOptB >= wTotOptB * 0.65f
                if (closedBlackRing && outerDkArea >= (visibleCount * 0.15f).toInt() && maxInnerDkArea >= (visibleCount * 0.055f).toInt()) {
                    val wRingRaw = BooleanArray(nPx) {
                        if (!visM[it]) false else {
                            val c = pixels[it]
                            (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) >= 140f
                        }
                    }
                    val wRingFilled = fillHoles(wRingRaw, w, h)
                    val innerSymMask = BooleanArray(nPx) { wRingFilled[it] && !wRingRaw[it] }
                    val innerSymSm = levelSetSmoothAlpha(gaussianBlurFloat(FloatArray(nPx) { if (innerSymMask[it]) 1f else 0f }, w, h, r = 1, passes = 2), w, h)
                    val (topBrand, bottomBrand) = ColorMath.harmonizeBrandForDarkBg(brandColor)
                    val tr = Color.red(topBrand).toFloat(); val tg = Color.green(topBrand).toFloat(); val tb = Color.blue(topBrand).toFloat()
                    val br = Color.red(bottomBrand).toFloat(); val bg = Color.green(bottomBrand).toFloat(); val bb = Color.blue(bottomBrand).toFloat()
                    for (i in 0 until nPx) {
                        val c = pixels[i]
                        val a = Color.alpha(c)
                        if (a == 0) continue
                        val yRatio = (i / w).toFloat() / max(1, h - 1).toFloat()
                        val gradR = tr + (br - tr) * yRatio
                        val gradG = tg + (bg - tg) * yRatio
                        val gradB = tb + (bb - tb) * yRatio
                        val pxLum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                        val tWhite = ((pxLum - 48f) / 172f).coerceIn(0f, 1f)
                        val rimR = 26f + 0.18f * gradR
                        val rimG = 28f + 0.18f * gradG
                        val rimB = 32f + 0.18f * gradB
                        val outR = (rimR * (1f - tWhite) + gradR * tWhite).roundToInt().coerceIn(0, 255)
                        val outG = (rimG * (1f - tWhite) + gradG * tWhite).roundToInt().coerceIn(0, 255)
                        val outB = (rimB * (1f - tWhite) + gradB * tWhite).roundToInt().coerceIn(0, 255)
                        val outA = (a * (1f - innerSymSm[i])).roundToInt().coerceIn(0, 255)
                        pixels[i] = if (outA == 0) 0 else Color.argb(outA, outR, outG, outB)
                    }
                    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
                }
            }
            // If extracted from a vivid brand-colored plate (#04 Waze white+black cartoon ghost on sky-blue plate!),
            // tint the white body with the harmonized brand color while keeping dark eyes/outline crisp dark!
            if (brandColor != null && !nativePlateIsDark && whiteRatio >= 0.36f) {
                val (topBrand, bottomBrand) = ColorMath.harmonizeBrandForDarkBg(brandColor)
                val tr = Color.red(topBrand).toFloat(); val tg = Color.green(topBrand).toFloat(); val tb = Color.blue(topBrand).toFloat()
                val br = Color.red(bottomBrand).toFloat(); val bg = Color.green(bottomBrand).toFloat(); val bb = Color.blue(bottomBrand).toFloat()
                for (i in pixels.indices) {
                    val c = pixels[i]
                    val a = Color.alpha(c)
                    if (a == 0) continue
                    val yRatio = (i / w).toFloat() / max(1, h - 1).toFloat()
                    val gradR = tr + (br - tr) * yRatio
                    val gradG = tg + (bg - tg) * yRatio
                    val gradB = tb + (bb - tb) * yRatio
                    val pxLum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                    val tW = ((pxLum - 58f) / 165f).coerceIn(0f, 1f)
                    val dk = 34f
                    val outR = (dk * (1f - tW) + gradR * tW).roundToInt().coerceIn(0, 255)
                    val outG = (dk * (1f - tW) + gradG * tW).roundToInt().coerceIn(0, 255)
                    val outB = (dk * (1f - tW) + gradB * tW).roundToInt().coerceIn(0, 255)
                    pixels[i] = Color.argb(a, outR, outG, outB)
                }
                return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            }
            for (i in pixels.indices) {
                val c = pixels[i]
                val a = Color.alpha(c)
                if (a == 0) continue
                val ok = ColorMath.argbToOklch(c)
                val mappedL = 0.38 + ok.l * 0.56
                pixels[i] = ColorMath.oklchToArgb(ColorMath.Oklch(mappedL.coerceIn(0.36, 0.95), 0.014, 4.5), a)
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        liftStandaloneDarkInkComponents(pixels, w, h, brandColor)
        val brightVisRatio = if (visLums.isNotEmpty()) visLums.count { it > 145f }.toFloat() / visLums.size else 0f
        val boostDim = brightVisRatio < 0.16f && chromaticRatio > 0.45f && (dimChromaticCount.toFloat() / chromaticCount.coerceAtLeast(1)) > 0.60f
        for (i in pixels.indices) {
            if (Color.alpha(pixels[i]) > 0) {
                pixels[i] = ColorMath.harmonizeMultiColorPixel(pixels[i], boostDim)
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun liftStandaloneDarkInkComponents(pixels: IntArray, w: Int, h: Int, brandColor: Int?) {
        val n = w * h
        var visTot = 0; var pureWhiteVis = 0
        for (i in 0 until n step 2) {
            val c = pixels[i]
            if (Color.alpha(c) >= 160) {
                visTot++
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                if ((0.299f * r + 0.587f * g + 0.114f * b) > 218f && (maxOf(r, g, b) - minOf(r, g, b)) < 28) pureWhiteVis++
            }
        }
        val hasSubstantialWhiteBody = visTot > 0 && pureWhiteVis >= visTot * 0.12f

        // Segment genuinely dark ink (achromatic black OR dark maroon/crimson calligraphy like #25 搜狐视频 "关注流" ok.l < 0.46),
        // NEVER chromatic navy/forest shapes (#50 山姆会员商店 navy diamond hRad ~ 4.45)!
        val achromDark = BooleanArray(n) { i ->
            val c = pixels[i]
            if (Color.alpha(c) < 55) false else {
                val ok = ColorMath.argbToOklch(c)
                val isDarkMaroonInk = !hasSubstantialWhiteBody && ok.l < 0.47 && ok.c < 0.165 && (ok.hRad < 0.65 || ok.hRad > 5.80)
                (ok.c < 0.078 && ok.l < 0.54) || isDarkMaroonInk
            }
        }
        val (labels, num, counts) = labelComponents(achromDark, w, h)
        if (num == 0) return

        var chromCnt = 0
        for (i in 0 until n step 3) {
            val c = pixels[i]
            if (Color.alpha(c) >= 160 && !achromDark[i]) {
                val ok = ColorMath.argbToOklch(c)
                if (ok.c >= 0.09) chromCnt++
            }
        }

        val er4 = erode(achromDark, w, h, 4)
        val er4Cnt = IntArray(num + 1)
        val perimTot = IntArray(num + 1)
        val perimExt = IntArray(num + 1)
        val perimAdjOther = IntArray(num + 1)
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                val i = ro + x
                val cid = labels[i]
                if (cid == 0) continue
                if (er4[i]) er4Cnt[cid]++
                val isBorder = x == 0 || x == w - 1 || y == 0 || y == h - 1 ||
                    labels[i - 1] != cid || labels[i + 1] != cid || labels[i - w] != cid || labels[i + w] != cid
                if (isBorder) {
                    perimTot[cid]++
                    val adjTransp = (x > 0 && Color.alpha(pixels[i - 1]) < 48) ||
                        (x < w - 1 && Color.alpha(pixels[i + 1]) < 48) ||
                        (y > 0 && Color.alpha(pixels[i - w]) < 48) ||
                        (y < h - 1 && Color.alpha(pixels[i + w]) < 48)
                    if (adjTransp) perimExt[cid]++
                    val adjOther = (x > 0 && labels[i - 1] == 0 && Color.alpha(pixels[i - 1]) >= 150) ||
                        (x < w - 1 && labels[i + 1] == 0 && Color.alpha(pixels[i + 1]) >= 150) ||
                        (y > 0 && labels[i - w] == 0 && Color.alpha(pixels[i - w]) >= 150) ||
                        (y < h - 1 && labels[i + w] == 0 && Color.alpha(pixels[i + w]) >= 150)
                    if (adjOther) perimAdjOther[cid]++
                }
            }
        }

        val liftCid = BooleanArray(num + 1)
        val softSlateLiftCid = BooleanArray(num + 1)
        val cMinYDk = IntArray(num + 1) { h }
        val cMaxYDk = IntArray(num + 1) { -1 }
        for (i in 0 until n) {
            val cid = labels[i]
            if (cid > 0) {
                val y = i / w
                if (y < cMinYDk[cid]) cMinYDk[cid] = y
                if (y > cMaxYDk[cid]) cMaxYDk[cid] = y
            }
        }
        var totalLiftedArea = 0
        var anyLift = false
        for (cid in 1..num) {
            val cnt = counts[cid]
            if (cnt < 6) continue
            val extRatio = perimExt[cid].toFloat() / max(1, perimTot[cid]).toFloat()
            val adjOtherRatio = perimAdjOther[cid].toFloat() / max(1, perimTot[cid]).toFloat()
            val thickRatio = er4Cnt[cid].toFloat() / cnt.toFloat()
            // Never repaint shaded neck-hair / portrait shadow pockets welded onto opaque skin/hair (#50 小豆 shadow hair under right ear!)
            val isAttachedPortraitShadowHair = adjOtherRatio >= 0.22f && (cMaxYDk[cid] >= h - 4 || cMinYDk[cid] >= (h * 0.52f).toInt()) && cnt <= 3800
            if (!isAttachedPortraitShadowHair && (
                    (extRatio >= 0.65f && cnt <= 8500 && cMinYDk[cid] < (h * 0.45f).toInt()) ||
                        (!hasSubstantialWhiteBody && extRatio >= 0.30f) ||
                        (extRatio >= 0.34f && (thickRatio <= 0.28f || cnt <= 3800))
                    )
            ) {
                liftCid[cid] = true
                totalLiftedArea += cnt
                anyLift = true
            } else if (extRatio >= 0.38f && cnt > 3800 && cMinYDk[cid] >= (h * 0.45f).toInt()) {
                // Thick black base/vessel under a mascot (#08 i呷哺 black hotpot bowl!): lift to visible metallic slate on Dark #151517!
                softSlateLiftCid[cid] = true
                anyLift = true
            }
        }
        if (!anyLift) return

        val useBrandForSmallEyes = brandColor != null && totalLiftedArea in 1..1800 && chromCnt >= 800
        val (topBrand, _) = ColorMath.harmonizeBrandForDarkBg(brandColor)
        val targetR = if (useBrandForSmallEyes) Color.red(topBrand).toFloat() else 238f
        val targetG = if (useBrandForSmallEyes) Color.green(topBrand).toFloat() else 241f
        val targetB = if (useBrandForSmallEyes) Color.blue(topBrand).toFloat() else 246f

        val liftZone = dilate(BooleanArray(n) { liftCid[labels[it]] }, w, h, 1)
        val slateZone = dilate(BooleanArray(n) { softSlateLiftCid[labels[it]] }, w, h, 1)
        for (i in 0 until n) {
            if (!liftZone[i] && !slateZone[i]) continue
            val c = pixels[i]
            val a = Color.alpha(c)
            if (a == 0) continue
            val ok = ColorMath.argbToOklch(c)
            val allowMaroon = !hasSubstantialWhiteBody && ok.l < 0.49 && ok.c < 0.175 && (ok.hRad < 0.68 || ok.hRad > 5.75)
            if (ok.c >= 0.085 && !allowMaroon) continue
            val pxLum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
            if (slateZone[i] && !liftZone[i]) {
                val tSlate = (1f - ((pxLum - 28f) / 95f).coerceIn(0f, 1f))
                val sr = (Color.red(c) * (1f - tSlate) + 84f * tSlate).roundToInt().coerceIn(0, 255)
                val sg = (Color.green(c) * (1f - tSlate) + 88f * tSlate).roundToInt().coerceIn(0, 255)
                val sb = (Color.blue(c) * (1f - tSlate) + 96f * tSlate).roundToInt().coerceIn(0, 255)
                pixels[i] = Color.argb(a, sr, sg, sb)
                continue
            }
            val tInk = (1f - ((pxLum - 36f) / 165f).coerceIn(0f, 1f))
            val outR = (Color.red(c) * (1f - tInk) + targetR * tInk).roundToInt().coerceIn(0, 255)
            val outG = (Color.green(c) * (1f - tInk) + targetG * tInk).roundToInt().coerceIn(0, 255)
            val outB = (Color.blue(c) * (1f - tInk) + targetB * tInk).roundToInt().coerceIn(0, 255)
            pixels[i] = Color.argb(a, outR, outG, outB)
        }
    }

    private fun buildExtendedMapPlate(map342: Bitmap, dstW: Int, dstH: Int): Bitmap {
        if (dstW == dstH) return scaleLanczos2Premultiplied(map342, dstW, dstH, clampEdge = true)
        val out = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val scale = max(dstW.toFloat() / VP.toFloat(), dstH.toFloat() / VP.toFloat())
        val sw = (VP * scale).roundToInt().coerceAtLeast(dstW)
        val sh = (VP * scale).roundToInt().coerceAtLeast(dstH)
        val scaled = scaleLanczos2Premultiplied(map342, sw, sh, clampEdge = true)
        Canvas(out).drawBitmap(scaled, ((dstW - sw) / 2).toFloat(), ((dstH - sh) / 2).toFloat(), null)
        if (scaled !== map342) scaled.recycle()
        return out
    }

    private fun buildDayAndNightRoadMapBundle(
        px: IntArray,
        embMask: BooleanArray,
        tonalEmb: FloatArray,
    ): Triple<Bitmap, Bitmap, FloatArray> {
        val occ = dilate(embMask, VP, VP, 6)
        val dayPx = px.copyOf()
        // Reconstruct clean road-grid & map quadrants underneath the central navigation arrow via nearest horizontal/vertical unoccluded rays
        for (y in 0 until VP) {
            val ro = y * VP
            for (x in 0 until VP) {
                val idx = ro + x
                if (!occ[idx]) continue
                var lCol = 0; var lDist = 999
                for (xx in (x - 1) downTo 14) if (!occ[ro + xx]) { lCol = px[ro + xx]; lDist = x - xx; break }
                var rCol = 0; var rDist = 999
                for (xx in (x + 1) until (VP - 14)) if (!occ[ro + xx]) { rCol = px[ro + xx]; rDist = xx - x; break }
                var tCol = 0; var tDist = 999
                for (yy in (y - 1) downTo 14) if (!occ[yy * VP + x]) { tCol = px[yy * VP + x]; tDist = y - yy; break }
                var bCol = 0; var bDist = 999
                for (yy in (y + 1) until (VP - 14)) if (!occ[yy * VP + x]) { bCol = px[yy * VP + x]; bDist = yy - y; break }
                val hCol = if (lDist <= rDist && lCol != 0) lCol else if (rCol != 0) rCol else px[idx]
                val vCol = if (tDist <= bDist && tCol != 0) tCol else if (bCol != 0) bCol else px[idx]
                val hLum = 0.299f * Color.red(hCol) + 0.587f * Color.green(hCol) + 0.114f * Color.blue(hCol)
                val vLum = 0.299f * Color.red(vCol) + 0.587f * Color.green(vCol) + 0.114f * Color.blue(vCol)
                // White cross-roads stay continuous straight across the intersection!
                dayPx[idx] = if (hLum > 246f) hCol else if (vLum > 246f) vCol else if (min(lDist, rDist) <= min(tDist, bDist)) hCol else vCol
            }
        }
        // Clean outer squircle anti-aliased border by clamping inner [16..VP-17] outward to [0..VP-1]
        for (y in 0 until VP) {
            val sy = y.coerceIn(18, VP - 19)
            for (x in 0 until VP) {
                if (x !in 18..(VP - 19) || y !in 18..(VP - 19)) {
                    dayPx[y * VP + x] = dayPx[sy * VP + x.coerceIn(18, VP - 19)]
                }
            }
        }
        val nightPx = IntArray(VP_N)
        val mapMono = FloatArray(VP_N)
        for (i in 0 until VP_N) {
            val c = dayPx[i]
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val chr = maxOf(r, g, b) - minOf(r, g, b)
            when {
                lum > 246f && chr < 12 -> {
                    // Night cross-roads: subtle slate-gray road lines
                    nightPx[i] = Color.argb(255, 42, 48, 58)
                    mapMono[i] = 0f
                }
                g > r + 20 && g > b + 20 -> {
                    // Night park quadrant: deep emerald green
                    nightPx[i] = Color.argb(255, 21, 40, 33)
                    mapMono[i] = 28f
                }
                b > r + 24 && g > r + 10 -> {
                    // Night river/water quadrant: deep ocean navy
                    nightPx[i] = Color.argb(255, 19, 36, 52)
                    mapMono[i] = 34f
                }
                else -> {
                    // Night city blocks: dark charcoal slate
                    nightPx[i] = Color.argb(255, 26, 30, 37)
                    mapMono[i] = 20f
                }
            }
            if (tonalEmb[i] > 4f) {
                mapMono[i] = tonalEmb[i]
            }
        }
        val dayBmp = Bitmap.createBitmap(dayPx, VP, VP, Bitmap.Config.ARGB_8888)
        val nightBmp = Bitmap.createBitmap(nightPx, VP, VP, Bitmap.Config.ARGB_8888)
        return Triple(dayBmp, nightBmp, mapMono)
    }

    private fun harmonizeFullBleedIllustration(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]; val a = Color.alpha(c)
            if (a == 0) continue
            val ok = ColorMath.argbToOklch(c)
            val l = (ok.l * 0.94).coerceIn(0.06, 0.94)
            val ch = if (ok.c > 0.22) 0.22 + (ok.c - 0.22) * 0.4 else ok.c
            px[i] = ColorMath.oklchToArgb(ColorMath.Oklch(l, ch, ok.hRad), a)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun buildCleanGradientPlate(topColor: Int, botColor: Int, width: Int, height: Int): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val okTop = ColorMath.argbToOklch(topColor)
        val okBot = ColorMath.argbToOklch(botColor)
        val c0: Int; val c1: Int
        if (ColorMath.colorDistanceSq(topColor, botColor) < 120) {
            c0 = ColorMath.oklchToArgb(ColorMath.Oklch((okTop.l + 0.02).coerceIn(0.08, 0.99), okTop.c * 0.97, okTop.hRad))
            c1 = ColorMath.oklchToArgb(ColorMath.Oklch((okTop.l - 0.02).coerceIn(0.06, 0.97), okTop.c, okTop.hRad))
        } else {
            c0 = ColorMath.oklchToArgb(ColorMath.Oklch(okTop.l.coerceIn(0.08, 0.99), okTop.c, okTop.hRad))
            c1 = ColorMath.oklchToArgb(ColorMath.Oklch(okBot.l.coerceIn(0.06, 0.98), okBot.c, okBot.hRad))
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), c0, c1, Shader.TileMode.CLAMP)
        }
        Canvas(out).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return out
    }

    private fun maskRoundedSquircle(bmp: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = size * 0.225f
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bmp, 0f, 0f, paint)
        return out
    }

    // -----------------------------------------------------------------------
    // Clutter Pruners, Corner Badge Stripper & Harmonic Helpers
    // -----------------------------------------------------------------------

    private fun totalActiveCount(mask: BooleanArray): Int = mask.count { it }

    private fun deburrMaskPreserveCorners(mask: BooleanArray, w: Int, h: Int): BooleanArray {
        val (lbl, _, cnt) = labelComponents(mask, w, h)
        var cur = mask.copyOf()
        repeat(2) {
            val nxt = cur.copyOf()
            for (y in 1 until (h - 1)) {
                val ro = y * w
                for (x in 1 until (w - 1)) {
                    val i = ro + x
                    // Never erode tiny intentional tittle dots ('i'/'j' dots <= 24px!)
                    if (cur[i] && cnt[lbl[i]] in 1..24) continue
                    var n4 = 0; var n8 = 0
                    if (cur[i - 1]) n4++; if (cur[i + 1]) n4++
                    if (cur[i - w]) n4++; if (cur[i + w]) n4++
                    for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && cur[(y + dy) * w + (x + dx)]) n8++
                    // Shave 1px protruding hair-spurs (n4 <= 1 && n8 <= 2) & fill 1px pin-notches (n4 >= 3 && n8 >= 6)
                    if (cur[i] && n4 <= 1 && n8 <= 2) nxt[i] = false
                    else if (!cur[i] && n4 >= 3 && n8 >= 6) nxt[i] = true
                }
            }
            cur = nxt
        }
        return cur
    }

    private fun buildSubpixelPlateSilhouette(
        mask: BooleanArray,
        guard: BooleanArray,
        dist2: FloatArray,
        isWhitePlate: Boolean,
        hasBottomBleed: Boolean,
    ): FloatArray {
        val cleanMask = deburrMaskPreserveCorners(mask, VP, VP)
        val baseBlur = blurMask(cleanMask, VP, VP, 1)
        for (i in 0 until VP_N) if (!guard[i]) baseBlur[i] = 0f
        if (hasBottomBleed) {
            val phiBleed = gaussianBlurFloat(FloatArray(VP_N) { if (cleanMask[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
            val smBleed = levelSetSmoothAlpha(phiBleed, VP, VP, thresh = 0.50f, aaHalfWidth = 0.58f)
            for (i in 0 until VP_N) {
                if (!guard[i]) { smBleed[i] = 0f; continue }
                val y = i / VP; val x = i % VP
                if (cleanMask[i] && (y >= VP - 3 || x <= 2 || x >= VP - 3 || y <= 2)) smBleed[i] = 1f
            }
            return smBleed
        }

        val er2 = erode(cleanMask, VP, VP, 2)
        val intDists = ArrayList<Float>()
        for (i in 0 until VP_N step 2) if (er2[i]) intDists.add(dist2[i])
        val fgRef = if (intDists.size >= 30) medianFloat(intDists) else 0f
        if (fgRef < 28f) {
            // Pastel low-contrast emblems on white/light plates (#36 一甜相机!): use crisp SDF level-set smoothing instead of raw blurry box-blur!
            val phiLow = gaussianBlurFloat(FloatArray(VP_N) { if (cleanMask[it]) 1f else 0f }, VP, VP, r = 1, passes = 2)
            val smLow = levelSetSmoothAlpha(phiLow, VP, VP, thresh = 0.50f, aaHalfWidth = 0.58f)
            for (i in 0 until VP_N) if (!guard[i]) smLow[i] = 0f
            return smLow
        }

        val floorD = if (isWhitePlate) 10.5f else 13.5f
        val spanD = max(20f, 0.88f * fgRef - floorD)
        val linCov = FloatArray(VP_N) { i ->
            if (!guard[i]) 0f else ((dist2[i] - floorD) / spanD).coerceIn(0f, 1f)
        }
        val rawCov = FloatArray(VP_N)
        for (i in 0 until VP_N) {
            if (!guard[i]) continue
            rawCov[i] = if (er2[i]) 1f else (0.82f * linCov[i] + 0.18f * baseBlur[i])
        }
        val phi = gaussianBlurFloat(rawCov, VP, VP, r = 1, passes = 2)
        val smoothSil = levelSetSmoothAlpha(phi, VP, VP, thresh = 0.50f, aaHalfWidth = 0.62f)
        if (fgRef >= 48f) {
            // Preserve crisp geometric polygon/letter vertices on high-contrast simple icons where 2-pass blur rounds sharp corners,
            // while keeping level-set staircase smoothing along diagonals and curves where |linCov - phi| is small.
            for (i in 0 until VP_N) {
                if (!guard[i] || er2[i]) continue
                val lc = linCov[i]
                val diff = lc - phi[i]
                if (diff > 0.16f) {
                    smoothSil[i] = max(smoothSil[i], 0.72f * lc + 0.28f * smoothSil[i])
                } else if (diff < -0.16f) {
                    smoothSil[i] = min(smoothSil[i], 0.72f * lc + 0.28f * smoothSil[i])
                }
            }
        }

        // Preserve exact compass-round outer perimeter on slotted/striped circular emblems (#12 招商银行 6 right-side horizontal bars!):
        // Prevents Gaussian smoothing from eroding thin radial bar tips inward along the circular circumference!
        var mMinX = VP; var mMaxX = -1; var mMinY = VP; var mMaxY = -1
        for (i in 0 until VP_N) if (linCov[i] >= 0.5f) {
            val y = i / VP; val x = i % VP
            if (x < mMinX) mMinX = x; if (x > mMaxX) mMaxX = x
            if (y < mMinY) mMinY = y; if (y > mMaxY) mMaxY = y
        }
        val mw = mMaxX - mMinX + 1; val mh = mMaxY - mMinY + 1
        if (mw >= 110 && mh >= 110 && (mw.toFloat() / mh.toFloat()) in 0.96f..1.04f) {
            val ccx = (mMinX + mMaxX) * 0.5f; val ccy = (mMinY + mMaxY) * 0.5f
            val rNom = (mw + mh) * 0.25f
            val secMaxR = FloatArray(36)
            for (i in 0 until VP_N) {
                if (linCov[i] >= 0.5f) {
                    val dx = (i % VP) - ccx; val dy = (i / VP) - ccy
                    val r = sqrt(dx * dx + dy * dy)
                    val ang = ((kotlin.math.atan2(dy.toDouble(), dx.toDouble()) + PI) / (2.0 * PI) * 36.0).toInt().coerceIn(0, 35)
                    if (r > secMaxR[ang]) secMaxR[ang] = r
                }
            }
            val validSec = secMaxR.filter { it > rNom * 0.85f }
            if (validSec.size >= 24) {
                val rMed = medianFloat(validSec)
                val devs = validSec.map { abs(it - rMed) }
                if (medianFloat(devs) <= 1.5f) {
                    for (i in 0 until VP_N) {
                        if (!guard[i]) continue
                        val dx = (i % VP) - ccx; val dy = (i / VP) - ccy
                        val r = sqrt(dx * dx + dy * dy)
                        if (r in (rMed - 7f)..(rMed + 1.5f)) {
                            val circAlpha = ((rMed + 0.5f - r) / 1.05f).coerceIn(0f, 1f)
                            smoothSil[i] = min(circAlpha, max(smoothSil[i], linCov[i]))
                        } else if (r > rMed + 1.5f) {
                            smoothSil[i] = 0f
                        }
                    }
                }
            }
        }

        for (i in 0 until VP_N) if (!guard[i]) smoothSil[i] = 0f
        return smoothSil
    }

    private fun dilateH(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                var hit = false
                for (dx in -radius..radius) {
                    val nx = x + dx
                    if (nx in 0 until w && mask[ro + nx]) { hit = true; break }
                }
                out[ro + x] = hit
            }
        }
        return out
    }

    private fun pruneClutterComponents(
        mask: BooleanArray,
        w: Int,
        h: Int,
        preserveFineDots: Boolean = false,
        fromCleanFgLayer: Boolean = false,
    ): Pair<BooleanArray, List<String>> {
        val n = w * h
        val (labels, num, counts) = labelComponents(mask, w, h)
        if (num <= 1) return mask to emptyList()

        var totalArea = 0; var mainCid = 1; var yTop = h; var yBot = 0
        for (i in 0 until n) {
            if (mask[i]) {
                totalArea++
                val y = i / w
                if (y < yTop) yTop = y; if (y > yBot) yBot = y
            }
        }
        for (c in 2..num) if (counts[c] > counts[mainCid]) mainCid = c
        var maxArea = counts[mainCid]
        val spanH = max(1, yBot - yTop + 1)

        val cMinX = IntArray(num + 1) { w }; val cMaxX = IntArray(num + 1) { -1 }
        val cMinY = IntArray(num + 1) { h }; val cMaxY = IntArray(num + 1) { -1 }
        for (i in 0 until n) {
            val cid = labels[i]
            if (cid > 0) {
                val y = i / w; val x = i % w
                if (x < cMinX[cid]) cMinX[cid] = x; if (x > cMaxX[cid]) cMaxX[cid] = x
                if (y < cMinY[cid]) cMinY[cid] = y; if (y > cMaxY[cid]) cMaxY[cid] = y
            }
        }

        val isMainPart = BooleanArray(num + 1)
        var emblemArea = 0
        val forcedBannerCids = HashSet<Int>()

        // Detect when a full-width bottom promo banner inside <foreground> (e.g. OP13 #37 哔哩哔哩 "BLG夺冠" ribbon below "bilibili" letters!)
        // has larger area than any single letter of the upper brand wordmark!
        val mainSpanW0 = cMaxX[mainCid] - cMinX[mainCid] + 1
        if (cMinY[mainCid] >= h * 0.50f && mainSpanW0 >= w * 0.72f && cMaxY[mainCid] >= yBot - 5) {
            val bannerTopY = cMinY[mainCid] - 2
            var upArea = 0; var upMinX = w; var upMaxX = -1; var bestUpCid = 0
            for (cid in 1..num) {
                if (cid != mainCid && (cMaxY[cid] < bannerTopY || (cMinY[cid] < (h * 0.36f).toInt() && (cMinY[cid] + cMaxY[cid]) < h))) {
                    upArea += counts[cid]
                    if (cMinX[cid] < upMinX) upMinX = cMinX[cid]
                    if (cMaxX[cid] > upMaxX) upMaxX = cMaxX[cid]
                    if (bestUpCid == 0 || counts[cid] > counts[bestUpCid]) bestUpCid = cid
                }
            }
            if (bestUpCid > 0 && upArea >= max(800, (totalArea * 0.16f).toInt()) && (upMaxX - upMinX + 1) >= w * 0.34f) {
                val origBannerCid = mainCid
                mainCid = bestUpCid
                maxArea = counts[mainCid]
                forcedBannerCids.add(origBannerCid)
                for (cid in 1..num) {
                    if (cid != origBannerCid && cMinY[cid] >= bannerTopY) {
                        forcedBannerCids.add(cid)
                    }
                }
            }
        }

        if (emblemArea == 0) {
            // Group BOTH hollow outer emblems (e.g. #48 个人所得税 shield + "税") AND multi-character primary title rows
            // (e.g. 小蚕惠生活 "小" + "蚕", #15 孩子王 "K" + "W", #37 bilibili letters) AFTER masking out any forced bottom banner!
            val maskNoBanner = if (forcedBannerCids.isEmpty()) mask else BooleanArray(n) { mask[it] && !forcedBannerCids.contains(labels[it]) }
            val filledEnv = fillHoles(maskNoBanner, w, h)
            val (fLabels, fNum, fCounts) = labelComponents(filledEnv, w, h)
            val fMinX = IntArray(fNum + 1) { w }; val fMaxX = IntArray(fNum + 1) { -1 }
            val fMinY = IntArray(fNum + 1) { h }; val fMaxY = IntArray(fNum + 1) { -1 }
            for (i in 0 until n) {
                val fc = fLabels[i]
                if (fc > 0) {
                    val x = i % w; val y = i / w
                    if (x < fMinX[fc]) fMinX[fc] = x; if (x > fMaxX[fc]) fMaxX[fc] = x
                    if (y < fMinY[fc]) fMinY[fc] = y; if (y > fMaxY[fc]) fMaxY[fc] = y
                }
            }
            var fMainCid = 1
            for (fc in 2..fNum) if (fCounts[fc] > fCounts[fMainCid]) fMainCid = fc
            // Guard: if hole-filling inflated a bottom-edge full-width promo bowl (#09 必胜客 "百胜出品" 36556 > 36363!)
            // slightly past the real upper brand emblem, switch fMainCid to the upper emblem and force-strip the bottom bowl!
            if (!fromCleanFgLayer && fMinY[fMainCid] >= (h * 0.50f).toInt() && fMaxY[fMainCid] >= h - 6 &&
                (fMaxX[fMainCid] - fMinX[fMainCid] + 1) >= (w * 0.78f).toInt()
            ) {
                var bestUpperFc = 0
                for (fc in 1..fNum) {
                    if (fc != fMainCid && fMinY[fc] < (h * 0.36f).toInt() && fMaxY[fc] < (h * 0.78f).toInt() && fCounts[fc] >= 1500) {
                        if (bestUpperFc == 0 || fCounts[fc] > fCounts[bestUpperFc]) bestUpperFc = fc
                    }
                }
                if (bestUpperFc > 0) {
                    val bannerFc = fMainCid
                    fMainCid = bestUpperFc
                    for (i in 0 until n) if (fLabels[i] == bannerFc && labels[i] > 0) forcedBannerCids.add(labels[i])
                    var bestSubCid = 0
                    for (i in 0 until n) {
                        val lc = labels[i]
                        if (lc > 0 && fLabels[i] == fMainCid && (bestSubCid == 0 || counts[lc] > counts[bestSubCid])) bestSubCid = lc
                    }
                    if (bestSubCid > 0) {
                        mainCid = bestSubCid
                        maxArea = counts[mainCid]
                    }
                }
            }
            for (i in 0 until n) {
                val cid = labels[i]
                if (cid > 0 && fLabels[i] == fMainCid && !isMainPart[cid]) {
                    isMainPart[cid] = true
                    emblemArea += counts[cid]
                }
            }
            // Merge sibling primary characters standing in the same horizontal wordmark row (#05 卡游 "[KA]" + "YOU", #09 太平洋保险 "险", #15 孩子王 'K' + 'W'!)
            val primaryTopLimit = yTop + (0.64f * spanH).toInt()
            val mCh = max(1, cMaxY[mainCid] - cMinY[mainCid] + 1)
            for (cid in 1..num) {
                if (isMainPart[cid] || forcedBannerCids.contains(cid)) continue
                val ovY = min(cMaxY[mainCid], cMaxY[cid]) - max(cMinY[mainCid], cMinY[cid]) + 1
                val oCh = max(1, cMaxY[cid] - cMinY[cid] + 1)
                val sameRowOverlap = ovY >= min(mCh, oCh) * 0.58f && oCh >= mCh * 0.42f && counts[cid] >= maxArea * 0.028f
                val upperSibling = cMaxY[mainCid] <= primaryTopLimit && cMaxY[cid] <= primaryTopLimit && counts[cid] >= maxArea * 0.22f &&
                    (forcedBannerCids.isEmpty() || cMaxY[cid] <= cMaxY[mainCid] + max(10, (mCh * 0.18f).toInt()))
                if (sameRowOverlap || upperSibling) {
                    isMainPart[cid] = true
                    emblemArea += counts[cid]
                }
            }
            // Second-hop radical grouping: merge multi-stroke character radicals ("阝"+"佥" -> "险", "氵" dot -> "淘" in #07/#46!) sitting near the primary wordmark/glyph!
            var wbX0 = cMinX[mainCid]; var wbX1 = cMaxX[mainCid]
            var wbY0 = cMinY[mainCid]; var wbY1 = cMaxY[mainCid]
            for (cid in 1..num) if (isMainPart[cid]) {
                if (cMinX[cid] < wbX0) wbX0 = cMinX[cid]; if (cMaxX[cid] > wbX1) wbX1 = cMaxX[cid]
                if (cMinY[cid] < wbY0) wbY0 = cMinY[cid]; if (cMaxY[cid] > wbY1) wbY1 = cMaxY[cid]
            }
            run {
                val wideWordBand = (wbX1 - wbX0 + 1) >= (wbY1 - wbY0 + 1) * 1.45f
                var mergedMore = true
                while (mergedMore) {
                    mergedMore = false
                    for (cid in 1..num) {
                        if (isMainPart[cid] || forcedBannerCids.contains(cid) || counts[cid] < 12) continue
                        val inBand = cMinY[cid] >= wbY0 - (if (wideWordBand) 6 else 14) &&
                            cMaxY[cid] <= wbY1 + 8 &&
                            cMinX[cid] <= wbX1 + 32 && cMaxX[cid] >= wbX0 - 32 &&
                            cMinX[cid] > 18 && cMaxX[cid] < w - 19 && cMinY[cid] > 18
                        if (!inBand) continue
                        var adjMain = wideWordBand || (counts[cid] >= 25 && cMinX[cid] >= wbX0 - 4 && cMaxX[cid] <= wbX1 + 4 && cMinY[cid] >= wbY0 - 6 && cMaxY[cid] <= wbY1 + 4)
                        if (!adjMain) {
                            for (mCid in 1..num) if (isMainPart[mCid]) {
                                val dxM = max(0, max(cMinX[mCid] - cMaxX[cid], cMinX[cid] - cMaxX[mCid]))
                                val dyM = max(0, max(cMinY[mCid] - cMaxY[cid], cMinY[cid] - cMaxY[mCid]))
                                if (dxM <= 34 && dyM <= 28) { adjMain = true; break }
                            }
                        }
                        if (adjMain) {
                            isMainPart[cid] = true
                            emblemArea += counts[cid]
                            if (cMinX[cid] < wbX0) wbX0 = cMinX[cid]
                            if (cMaxX[cid] > wbX1) wbX1 = cMaxX[cid]
                            if (cMinY[cid] < wbY0) wbY0 = cMinY[cid]
                            mergedMore = true
                        }
                    }
                }
            }
            if (emblemArea == 0) {
                isMainPart[mainCid] = true
                emblemArea = maxArea
            }
        }
        var mainY0 = h; var mainY1 = -1; var mainX0 = w; var mainX1 = -1
        for (cid in 1..num) {
            if (isMainPart[cid]) {
                if (cMinY[cid] < mainY0) mainY0 = cMinY[cid]
                if (cMaxY[cid] > mainY1) mainY1 = cMaxY[cid]
                if (cMinX[cid] < mainX0) mainX0 = cMinX[cid]
                if (cMaxX[cid] > mainX1) mainX1 = cMaxX[cid]
            }
        }

        val mainH = max(1, mainY1 - mainY0 + 1)
        val mainW = max(1, mainX1 - mainX0 + 1)
        var sigYTop = mainY0
        for (cid in 1..num) if (counts[cid] >= maxArea * 0.04f && cMinY[cid] < sigYTop) sigYTop = cMinY[cid]
        val hasUpperAux = sigYTop < mainY0 - max(6, (0.06f * mainH).toInt())

        // Detect 45-degree corner diagonal ribbons (#41 微医 top-right "用户版", "极速版", "VIP" corner triangles!)
        val cornerRibbonCids = HashSet<Int>()
        if (!fromCleanFgLayer) {
            for (cid in 1..num) {
                if (counts[cid] < 200) continue
                val isTopRightCornerRibbon = cMinY[cid] <= 8 && cMaxX[cid] >= w - 9 &&
                    cMinX[cid] >= (w * 0.48f).toInt() && cMaxY[cid] <= (h * 0.52f).toInt()
                val isTopLeftCornerRibbon = cMinY[cid] <= 8 && cMinX[cid] <= 8 &&
                    cMaxX[cid] <= (w * 0.52f).toInt() && cMaxY[cid] <= (h * 0.52f).toInt()
                if (isTopRightCornerRibbon || isTopLeftCornerRibbon) {
                    // Verify genuine 45° diagonal sash geometry (inner-facing 1/3 sub-quadrant is empty, e.g. #41 微医 "用户版" = 0px!),
                    // NEVER a solid circular brand coin/speech-bubble (#04 京东金融 copper coin bubble pointing inward)!
                    val cwR = max(1, cMaxX[cid] - cMinX[cid] + 1)
                    val chR = max(1, cMaxY[cid] - cMinY[cid] + 1)
                    var innerCornerHits = 0
                    val ix0 = if (isTopRightCornerRibbon) cMinX[cid] else (cMaxX[cid] - cwR / 3)
                    val ix1 = if (isTopRightCornerRibbon) (cMinX[cid] + cwR / 3) else cMaxX[cid]
                    val iy0 = cMaxY[cid] - chR / 3
                    val iy1 = cMaxY[cid]
                    for (yy in iy0.coerceIn(0, h - 1)..iy1.coerceIn(0, h - 1)) {
                        for (xx in ix0.coerceIn(0, w - 1)..ix1.coerceIn(0, w - 1)) {
                            if (labels[yy * w + xx] == cid) innerCornerHits++
                        }
                    }
                    val maxDiagInnerHits = max(6, (cwR / 3) * (chR / 3) / 14)
                    if (innerCornerHits <= maxDiagInnerHits) {
                        var remCentralArea = 0
                        for (other in 1..num) {
                            if (other == cid) continue
                            val inSameCorner = if (isTopRightCornerRibbon) {
                                cMinX[other] >= cMinX[cid] - 2 && cMaxY[other] <= cMaxY[cid] + 2
                            } else {
                                cMaxX[other] <= cMaxX[cid] + 2 && cMaxY[other] <= cMaxY[cid] + 2
                            }
                            if (!inSameCorner) remCentralArea += counts[other]
                        }
                        if (remCentralArea >= counts[cid] * 1.35f) {
                            cornerRibbonCids.add(cid)
                            isMainPart[cid] = false
                            for (other in 1..num) {
                                val marginIn = if (counts[other] < counts[cid] * 0.16f) 16 else 2
                                val insideCorner = if (isTopRightCornerRibbon) {
                                    cMinX[other] >= cMinX[cid] - marginIn && cMaxY[other] <= cMaxY[cid] + marginIn
                                } else {
                                    cMaxX[other] <= cMaxX[cid] + marginIn && cMaxY[other] <= cMaxY[cid] + marginIn
                                }
                                if (insideCorner) {
                                    cornerRibbonCids.add(other)
                                    isMainPart[other] = false
                                }
                            }
                        }
                    }
                }
            }
        }

        // Also detect disconnected full-width bottom promo bowls/ribbons (#09 必胜客 "百胜出品" concave red bowl!)
        // while preserving organic asymmetric hole-free cloud/horizon foregrounds (#22 飞常准 rolling white cloud sea!)
        val organicCloudHorizonCids = HashSet<Int>()
        if (forcedBannerCids.isEmpty() && !fromCleanFgLayer) {
            for (cid in 1..num) {
                if (isMainPart[cid]) continue
                val cwB = cMaxX[cid] - cMinX[cid] + 1
                val chB = cMaxY[cid] - cMinY[cid] + 1
                val isFullWidthBannerOrDivider = cMinY[cid] >= (h * 0.52f).toInt() && counts[cid] < emblemArea * 1.25f && (
                    (cMaxY[cid] >= h - 6 && cwB >= (w * 0.78f).toInt() && cwB > 2.1f * chB) ||
                        (cMinX[cid] <= 16 && cMaxX[cid] >= w - 17 && cwB >= (w * 0.82f).toInt() && cwB > 2.8f * chB)
                    )
                if (isFullWidthBannerOrDivider) {
                    val cidMask = BooleanArray(n) { labels[it] == cid }
                    val cidFilled = fillHoles(cidMask, w, h)
                    var enclosedHoles = 0
                    for (idx in 0 until n) {
                        if (cidFilled[idx] && !cidMask[idx]) {
                            val xx = idx % w; val yy = idx / w
                            if (xx in 4 until (w - 4) && yy in (cMinY[cid] + 2) until (h - 3)) enclosedHoles++
                        }
                    }
                    var lTopSum = 0f; var lTopCnt = 0; var rTopSum = 0f; var rTopCnt = 0
                    val midXB = w / 2
                    for (xx in (w * 0.12f).toInt()..(w * 0.88f).toInt()) {
                        var ty = -1
                        for (yy in cMinY[cid]..cMaxY[cid]) {
                            if (cidMask[yy * w + xx]) { ty = yy; break }
                        }
                        if (ty >= 0) {
                            if (xx < midXB) { lTopSum += ty; lTopCnt++ } else { rTopSum += ty; rTopCnt++ }
                        }
                    }
                    val topAsym = if (lTopCnt >= 8 && rTopCnt >= 8) abs(lTopSum / lTopCnt - rTopSum / rTopCnt) else 0f
                    val isOrganicCloudHorizon = enclosedHoles < 25 && topAsym > h * 0.035f
                    if (isOrganicCloudHorizon) {
                        organicCloudHorizonCids.add(cid)
                    } else {
                        forcedBannerCids.add(cid)
                        val innerCutY = cMinY[cid] + (chB * 0.20f).toInt()
                        for (subCid in 1..num) {
                            if (!isMainPart[subCid] && cMinY[subCid] >= innerCutY) forcedBannerCids.add(subCid)
                        }
                    }
                }
            }
        }
        val botSubtitleCids = HashSet<Int>()
        // Never strip bilingual English brand lockups under wide horizontal wordmarks (#45 云闪付 "UnionPay"),
        // only detached centered slogans/promo-dates under emblems (#37 转转, #48 个人所得税, #55 支付宝 "AI", #15 孩子王 "1218")!
        var forcedBannerArea = 0
        for (fc in forcedBannerCids) forcedBannerArea += counts[fc]
        val nonBannerTotal = max(1, totalArea - forcedBannerArea)
        if (emblemArea >= nonBannerTotal * 0.42f && !hasUpperAux && mainW <= mainH * 2.45f) {
            var bannerFloorY = h
            for (fc in forcedBannerCids) if (cMinY[fc] < bannerFloorY) bannerFloorY = cMinY[fc]
            val effSpanH = max(1, min(yBot, bannerFloorY - 1) - yTop + 1)
            var botAreaSum = 0
            val candCids = ArrayList<Int>()
            val cutStartY = max(mainY1 + 2, yTop + (0.56f * effSpanH).toInt())
            var botBandMinY = h; var botBandMaxY = 0
            var botBandMinX = w; var botBandMaxX = -1
            val minSubMeasureArea = if (forcedBannerCids.isEmpty()) max(120, (maxArea * 0.002f).toInt()) else min(540, (maxArea * 0.065f).toInt())
            for (cid in 1..num) {
                if (isMainPart[cid] || cornerRibbonCids.contains(cid) || forcedBannerCids.contains(cid)) continue
                // Ignore small peripheral confetti streamers (< 540px when a bottom banner is present, e.g. #15 孩子王 streamers 346px/464px)
                // while measuring full multi-letter wordmark width when no bottom banner exists (#24 美柚 "MeetYou" 'u'=480px)!
                if (cMinY[cid] >= cutStartY && cMaxY[cid] < bannerFloorY && counts[cid] < emblemArea * 0.36f && (cMaxY[cid] - cMinY[cid] + 1) < mainH * 0.56f) {
                    candCids.add(cid)
                    botAreaSum += counts[cid]
                    if (counts[cid] >= minSubMeasureArea) {
                        if (cMinY[cid] < botBandMinY) botBandMinY = cMinY[cid]
                        if (cMaxY[cid] > botBandMaxY) botBandMaxY = cMaxY[cid]
                        if (cMinX[cid] < botBandMinX) botBandMinX = cMinX[cid]
                        if (cMaxX[cid] > botBandMaxX) botBandMaxX = cMaxX[cid]
                    }
                }
            }
            val botGap = if (botBandMaxX >= botBandMinX) botBandMinY - mainY1 else 0
            val botSpanW = max(0, botBandMaxX - botBandMinX + 1)
            val mainCenterX = 0.5f * (mainX0 + mainX1)
            val botCenterX = 0.5f * (botBandMinX + botBandMaxX)
            var otherReachesBotBand = false
            for (cid in 1..num) {
                if (!isMainPart[cid] && !candCids.contains(cid) && !forcedBannerCids.contains(cid) && !cornerRibbonCids.contains(cid) &&
                    counts[cid] >= 80 && cMaxY[cid] >= botBandMinY + 2
                ) {
                    otherReachesBotBand = true; break
                }
            }
            val wideWordmarkGuard = mainW <= mainH * 1.85f || (botSpanW < mainW * 0.78f && botGap >= 10)
            // Protect permanent multi-letter English brand lockups under high-mounted emblems when NO bottom banner exists
            // (#24 美柚 "MeetYou": 6 letter components, mainY0=11 <= 0.08*h, botSpanW=242 >= 0.70*mainW!),
            // while still stripping narrow promo dates (#15 孩子王 "1218": mainY0=53 > 0.12*h, botSpanW=144 = 0.62*mainW)!
            val significantBotCount = candCids.count { counts[it] >= max(45, (maxArea * 0.002f).toInt()) }
            val isHighMountedBrandLockup = forcedBannerCids.isEmpty() && mainY0 <= (h * 0.105f).toInt() &&
                significantBotCount >= 2 && botSpanW >= (mainW * 0.60f).toInt()
            val isHorizontallyCentered = !isHighMountedBrandLockup && botBandMaxX >= botBandMinX &&
                wideWordmarkGuard && abs(botCenterX - mainCenterX) <= mainW * 0.18f && !otherReachesBotBand
            // Protect tight brand wordmarks (#66 NeriPlayer) and off-center icon parts (#43 Google Lens bottom-right green dot!),
            // while stripping detached centered promo tags (#55 支付宝 "AI", #37 转转 "不止手机", #15 孩子王 "1218")!
            // When NO bottom promo banner exists (forcedBannerCids.isEmpty()), protect permanent two-line brand lockups & lower logo strokes
            // (#47 得间小说 "小说", #49 学而思网校, #52 无他相机 zigzag wave, #24 美柚 "MeetYou"!) unless sitting in the extreme bottom 19% footer margin!
            val isDetachedSubtitle = if (fromCleanFgLayer) {
                isHorizontallyCentered && botGap >= max(10, (0.12f * mainH).toInt()) && botBandMinY >= (h * 0.84f).toInt() && botSpanW < mainW * 0.55f
            } else if (forcedBannerCids.isEmpty()) {
                val isRimSpanningPromoFooter = mainX0 <= 14 && mainX1 >= w - 15 && botGap >= 9 &&
                    botBandMinY >= (h * 0.72f).toInt() && botSpanW <= mainW * 0.60f
                val isExtremeBottomPromoPill = botGap >= 4 && botBandMinY >= (h * 0.86f).toInt() &&
                    (botBandMaxY - botBandMinY + 1) <= (h * 0.12f).toInt()
                isHorizontallyCentered && (
                    isRimSpanningPromoFooter || isExtremeBottomPromoPill || (
                        botGap >= max(12, (0.15f * mainH).toInt()) &&
                            botBandMinY >= (h * 0.85f).toInt() && (botBandMaxY - botBandMinY + 1) <= (h * 0.11f).toInt()
                        )
                    )
            } else {
                isHorizontallyCentered && botGap >= max(7, (0.065f * mainH).toInt())
            }
            val maxBotRatio = if ((botBandMaxY >= h - 8 && botGap >= 14) || (botGap >= 12 && botSpanW < mainW * 0.78f)) 0.65f else 0.44f
            if (candCids.isNotEmpty() && isDetachedSubtitle && botAreaSum < emblemArea * 0.56f && (botBandMaxY - botBandMinY + 1) < mainH * maxBotRatio) {
                botSubtitleCids.addAll(candCids)
            }
        }

        var strippedBannerMinY = h + 1
        for (cid in 1..num) {
            if (isMainPart[cid] || organicCloudHorizonCids.contains(cid) || counts[cid] < 20) continue
            val cw = cMaxX[cid] - cMinX[cid] + 1; val ch = cMaxY[cid] - cMinY[cid] + 1
            val isHorizontallyCenteredBar = abs((cMinX[cid] + cMaxX[cid]) - w) <= (w * 0.18f).toInt()
            var isSolidLogoUnderline = false
            if (isHorizontallyCenteredBar && cw in (w * 0.66f).toInt()..(w * 0.76f).toInt() && cMaxY[cid] < h - 22) {
                val cidM = BooleanArray(n) { labels[it] == cid }
                val barHoles = fillHoles(cidM, w, h).count { it } - counts[cid]
                if (barHoles < 6) isSolidLogoUnderline = true
            }
            val isDetachedBar = !isSolidLogoUnderline && isHorizontallyCenteredBar && cw >= (w * 0.66f).toInt() && (
                (counts[cid] < maxArea * 0.62f && cMinY[cid] > yTop + 0.66f * spanH && cw > 2.5f * ch &&
                    (!fromCleanFgLayer || cMaxY[cid] >= yBot - 6)) ||
                    (!fromCleanFgLayer && cMinY[cid] >= max(mainY1 + 6, (h * 0.60f).toInt()) &&
                        cMaxY[cid] >= h - 8 && cw > 2.1f * ch && counts[cid] < emblemArea * 0.98f)
                )
            if (isDetachedBar && cMinY[cid] < strippedBannerMinY) strippedBannerMinY = cMinY[cid]
        }

        val mainTouchesOuterRim = mainX0 <= 22 || mainX1 >= w - 23 || mainY0 <= 22 || mainY1 >= h - 23
        val cSumX = DoubleArray(num + 1); val cSumY = DoubleArray(num + 1)
        for (i in 0 until n) {
            val cid = labels[i]
            if (cid > 0) { cSumX[cid] += (i % w).toDouble(); cSumY[cid] += (i / w).toDouble() }
        }
        // Preserve coherent geometric dot-matrix / constellation rings (#31 iFAST GB concentric dotted globe arcs!)
        // while NEVER preserving peripheral comic halftone dots around a giant solid central emblem (#35 红果免费漫剧 maxArea > 20,000)!
        val inDotConstellation = BooleanArray(num + 1)
        if (maxArea < 14000 && num >= 22) {
            val dotCandMask = BooleanArray(n) { idx ->
                val cid = labels[idx]
                cid > 0 && !forcedBannerCids.contains(cid) && !cornerRibbonCids.contains(cid) &&
                    counts[cid] in 2..160 && cMinX[cid] > 14 && cMaxX[cid] < w - 15 && cMinY[cid] > 14 && cMaxY[cid] < h - 15
            }
            val dotBridged = dilate(dotCandMask, w, h, 7)
            val (dbLbl, dbNum, dbCnt) = labelComponents(dotBridged, w, h)
            if (dbNum >= 1) {
                val dbDotMembers = IntArray(dbNum + 1)
                val seenPair = HashSet<Long>()
                for (i in 0 until n) {
                    val cid = labels[i]
                    val dbc = dbLbl[i]
                    if (cid > 0 && dbc > 0 && dotCandMask[i]) {
                        val key = (dbc.toLong() shl 32) or cid.toLong()
                        if (seenPair.add(key)) dbDotMembers[dbc]++
                    }
                }
                val validConstellation = BooleanArray(dbNum + 1) { dbc ->
                    dbc > 0 && dbDotMembers[dbc] >= 18 && dbCnt[dbc] >= 2400
                }
                if (validConstellation.any { it }) {
                    for (i in 0 until n) {
                        val cid = labels[i]
                        val dbc = dbLbl[i]
                        if (cid > 0 && dbc > 0 && validConstellation[dbc] && dotCandMask[i]) {
                            inDotConstellation[cid] = true
                        }
                    }
                }
            }
        }

        val keep = BooleanArray(num + 1)
        val tags = ArrayList<String>()
        val minSpeck = if (fromCleanFgLayer) 2 else if (preserveFineDots) 3 else max(10, (totalArea * 0.0010f).toInt())
        for (cid in 1..num) {
            if (inDotConstellation[cid]) {
                keep[cid] = true
                continue
            }
            val area = counts[cid]
            if (area < minSpeck) {
                // Never drop lowercase 'i'/'j' tittle dots (#20 中国联通 "China unicom"!) sitting 1..16px directly above a character stem!
                var isTittleDot = false
                val dw = cMaxX[cid] - cMinX[cid] + 1; val dh = cMaxY[cid] - cMinY[cid] + 1
                if (area >= 3 && dw <= 12 && dh <= 12 && !cornerRibbonCids.contains(cid) && !forcedBannerCids.contains(cid)) {
                    val dcx = 0.5f * (cMinX[cid] + cMaxX[cid])
                    for (other in 1..num) {
                        if (other == cid || counts[other] < max(22, minSpeck * 2) || forcedBannerCids.contains(other) || cornerRibbonCids.contains(other)) continue
                        val gapY = cMinY[other] - cMaxY[cid]
                        val ow = max(8, cMaxX[other] - cMinX[other] + 1)
                        if (gapY in 1..16 && dcx >= cMinX[other] - 4f && dcx <= cMaxX[other] + 4f && ow <= h * 0.25f) {
                            isTittleDot = true; break
                        }
                    }
                }
                if (!isTittleDot) continue
            }
            if (cornerRibbonCids.contains(cid)) { tags.add("边角促销角标"); continue }
            if (forcedBannerCids.contains(cid)) { tags.add("底部促销横幅"); continue }
            if (botSubtitleCids.contains(cid)) { tags.add("底部副标文字"); continue }
            if (!isMainPart[cid] && cMinY[cid] >= strippedBannerMinY - 2) {
                tags.add("分离式底部横幅"); continue
            }
            val outsideMainBox = cMaxX[cid] < mainX0 - 4 || cMinX[cid] > mainX1 + 4 ||
                cMinY[cid] > mainY1 + 4 || cMaxY[cid] < mainY0 - 4
            // Strip disconnected ultra-sparse outer squircle/frame border wires wrapping around the central emblem (#6 DITO legacy squircle rim!)
            val cwCid = max(1, cMaxX[cid] - cMinX[cid] + 1)
            val chCid = max(1, cMaxY[cid] - cMinY[cid] + 1)
            val cidFill = area.toFloat() / (cwCid * chCid).toFloat()
            val touchesOuterRim = cMinX[cid] <= 16 || cMaxX[cid] >= w - 17 || cMinY[cid] <= 16 || cMaxY[cid] >= h - 17
            if (!isMainPart[cid] && cid != mainCid && cidFill < 0.095f &&
                (cwCid > mainW * 1.05f || chCid > mainH * 1.05f) &&
                area < maxArea * (if (touchesOuterRim) 0.58f else 0.25f)
            ) {
                continue
            }
            if (!fromCleanFgLayer && !isMainPart[cid] && cid != mainCid && touchesOuterRim && outsideMainBox &&
                area < maxArea * 0.08f && (cidFill < 0.30f || cwCid <= 8 || chCid <= 8)
            ) {
                continue
            }
            // Strip stray squircle corner bevels / highlight arcs (#20 网易云音乐 glossy rim, #23 钉钉 45-deg corner arcs) when main emblem sits cleanly inside!
            if (!fromCleanFgLayer && !isMainPart[cid] && cid != mainCid && !mainTouchesOuterRim && area < maxArea * 0.14f) {
                val mcx = (cSumX[cid] / area).toFloat() - w * 0.5f
                val mcy = (cSumY[cid] / area).toFloat() - h * 0.5f
                val rDist = sqrt(mcx * mcx + mcy * mcy)
                var nearInteriorGlyph = false
                if (!touchesOuterRim) {
                    for (other in 1..num) {
                        if (other != cid && counts[other] >= max(120, (maxArea * 0.025f).toInt()) &&
                            !forcedBannerCids.contains(other) && !botSubtitleCids.contains(other) &&
                            cMinX[other] > 16 && cMaxX[other] < w - 17 && cMinY[other] > 16 && cMaxY[other] < h - 17
                        ) {
                            val dxG = max(0, max(cMinX[other] - cMaxX[cid], cMinX[cid] - cMaxX[other]))
                            val dyG = max(0, max(cMinY[other] - cMaxY[cid], cMinY[cid] - cMaxY[other]))
                            if (dxG <= 34 && dyG <= 30) { nearInteriorGlyph = true; break }
                        }
                    }
                }
                if ((touchesOuterRim && rDist > min(w, h) * 0.35f) || (!nearInteriorGlyph && rDist > min(w, h) * 0.42f && area < maxArea * 0.04f)) continue
                val inTrueOuterCorner = cMinX[cid] <= (w * 0.13f).toInt() || cMaxX[cid] >= w - 1 - (w * 0.13f).toInt() || cMinY[cid] <= (h * 0.08f).toInt()
                val isExtremeCornerTag = inTrueOuterCorner && !nearInteriorGlyph && cMaxY[cid] < min(mainY0 + 6, (h * 0.30f).toInt()) &&
                    (cMaxX[cid] < (w * 0.32f).toInt() || cMinX[cid] > (w * 0.68f).toInt()) && rDist > min(w, h) * 0.36f
                if (isExtremeCornerTag && area < maxArea * 0.12f) {
                    tags.add("边角促销角标"); continue
                }
            }
            if (!fromCleanFgLayer && !preserveFineDots && cid != mainCid && outsideMainBox && area < min(42, (maxArea * 0.0025f).toInt())) {
                // Keep small punctuation/stems if adjacent within 8px to any larger kept glyph (e.g. 'i' dot, 'r', 'l')
                var nearSibling = false
                for (other in 1..num) {
                    if (other != cid && counts[other] >= 65 && !botSubtitleCids.contains(other)) {
                        val dx = max(0, max(cMinX[other] - cMaxX[cid], cMinX[cid] - cMaxX[other]))
                        val dy = max(0, max(cMinY[other] - cMaxY[cid], cMinY[cid] - cMaxY[other]))
                        if (dx <= 14 && dy <= 18) { nearSibling = true; break }
                    }
                }
                if (!nearSibling) continue
            }
            keep[cid] = true
        }
        if (!keep.any { it }) keep[mainCid] = true
        return BooleanArray(n) { keep[labels[it]] } to tags.distinct()
    }

    private fun stripProtrudingCircleCornerBadge(mask: BooleanArray, px: IntArray, isBotPortrait: Boolean): BooleanArray {
        val totalArea = mask.count { it }
        if (isBotPortrait || totalArea < 1200) return mask
        var curMask = mask

        val (lbl, num, counts) = labelComponents(curMask, VP, VP)
        if (num >= 2) {
            var mainCid = 1
            for (c in 2..num) if (counts[c] > counts[mainCid]) mainCid = c
            val mainArea = counts[mainCid]
            if (mainArea >= totalArea * 0.72f) {
                var mx0 = VP; var mx1 = -1; var my0 = VP; var my1 = -1
                for (i in 0 until VP_N) if (lbl[i] == mainCid) {
                    val y = i / VP; val x = i % VP
                    if (x < mx0) mx0 = x; if (x > mx1) mx1 = x
                    if (y < my0) my0 = y; if (y > my1) my1 = y
                }
                val mw = max(1, mx1 - mx0 + 1); val mh = max(1, my1 - my0 + 1)
                if ((mw.toFloat() / mh.toFloat()) in 0.86f..1.16f) {
                    val mcx = 0.5f * (mx0 + mx1); val mcy = 0.5f * (my0 + my1)
                    val mRad = 0.5f * max(mw, mh)
                    val cornerCids = HashSet<Int>()
                    val cornerQuads = HashSet<Int>()
                    for (cid in 1..num) {
                        if (cid == mainCid || counts[cid] >= mainArea * 0.12f) continue
                        var sx = 0.0; var sy = 0.0; var rMax = 0f
                        for (i in 0 until VP_N) if (lbl[i] == cid) {
                            val y = i / VP; val x = i % VP
                            sx += x; sy += y
                            val r = sqrt((x - mcx) * (x - mcx) + (y - mcy) * (y - mcy))
                            if (r > rMax) rMax = r
                        }
                        val ccx = (sx / counts[cid]).toFloat(); val ccy = (sy / counts[cid]).toFloat()
                        if (abs(ccx - mcx) > 0.28f * mw && abs(ccy - mcy) > 0.28f * mh && rMax > 1.01f * mRad) {
                            cornerCids.add(cid)
                            cornerQuads.add((if (ccx > mcx) 1 else 0) + (if (ccy > mcy) 2 else 0))
                        }
                    }
                    if (cornerCids.isNotEmpty() && cornerQuads.size == 1) {
                        curMask = BooleanArray(VP_N) { curMask[it] && !cornerCids.contains(lbl[it]) }
                    }
                }
            }
        }

        // Fit true concentric circle center & radius from the DOMINANT emblem color (so an attached contrasting corner badge
        // like #42 中国农业银行's lime-green ribbon never pulls cx/cy off-center or slices the opposite side of the ring!)
        val cBox0 = (VP * 0.22f).toInt(); val cBox1 = (VP * 0.78f).toInt()
        val domRs = ArrayList<Float>(); val domGs = ArrayList<Float>(); val domBs = ArrayList<Float>()
        for (y in cBox0..cBox1 step 2) {
            val ro = y * VP
            for (x in cBox0..cBox1 step 2) {
                if (curMask[ro + x]) {
                    val c = px[ro + x]
                    domRs.add(Color.red(c).toFloat()); domGs.add(Color.green(c).toFloat()); domBs.add(Color.blue(c).toFloat())
                }
            }
        }
        if (domRs.size < 80) return curMask
        val domR = medianFloat(domRs); val domG = medianFloat(domGs); val domB = medianFloat(domBs)
        val domMask = BooleanArray(VP_N) { i ->
            if (!curMask[i]) false
            else {
                val c = px[i]
                pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), domR, domG, domB) < 44f
            }
        }
        val domFilled = fillHoles(domMask, VP, VP)
        val rowSpan = IntArray(VP)
        val rowMinX = IntArray(VP) { VP }
        val rowMaxX = IntArray(VP) { -1 }
        var maxSpan = 0
        for (y in 0 until VP) {
            val ro = y * VP
            for (x in 0 until VP) {
                if (domFilled[ro + x]) {
                    if (x < rowMinX[y]) rowMinX[y] = x
                    if (x > rowMaxX[y]) rowMaxX[y] = x
                }
            }
            if (rowMaxX[y] >= rowMinX[y]) {
                rowSpan[y] = rowMaxX[y] - rowMinX[y] + 1
                if (rowSpan[y] > maxSpan) maxSpan = rowSpan[y]
            }
        }
        if (maxSpan < 72) return curMask
        val eqYs = ArrayList<Float>()
        for (y in 0 until VP) if (rowSpan[y] >= maxSpan - 2) eqYs.add(y.toFloat())
        val cx: Float; val cy: Float; val rMed: Float
        if (eqYs.isNotEmpty()) {
            cy = medianFloat(eqYs)
            val eqY = cy.roundToInt().coerceIn(0, VP - 1)
            cx = 0.5f * (rowMinX[eqY] + rowMaxX[eqY])
            rMed = 0.5f * (rowMaxX[eqY] - rowMinX[eqY])
        } else {
            val core = erode(domFilled, VP, VP, 8)
            val cxs = ArrayList<Float>(); val cys = ArrayList<Float>()
            for (i in 0 until VP_N) if (core[i]) { cys.add((i / VP).toFloat()); cxs.add((i % VP).toFloat()) }
            if (cxs.size < 200) return curMask
            cx = medianFloat(cxs); cy = medianFloat(cys)
            val er2t = erode(domFilled, VP, VP, 2)
            val rp = ArrayList<Float>()
            for (i in 0 until VP_N) if (domFilled[i] && !er2t[i]) {
                val y = i / VP; val x = i % VP
                rp.add(sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)))
            }
            if (rp.size < 60) return curMask
            rMed = medianFloat(rp)
        }
        if (rMed < 36f) return curMask

        val domEr2 = erode(domFilled, VP, VP, 2)
        val rPerim = ArrayList<Float>()
        for (i in 0 until VP_N) if (domFilled[i] && !domEr2[i]) {
            val y = i / VP; val x = i % VP
            rPerim.add(sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)))
        }
        if (rPerim.size < 60) return curMask
        val onCircle = rPerim.count { it in (0.93f * rMed)..(1.05f * rMed) }.toFloat() / rPerim.size.toFloat()
        if (onCircle < 0.68f) return curMask

        var outCnt = 0; var curCnt = 0
        val outRs = ArrayList<Float>(); val outGs = ArrayList<Float>(); val outBs = ArrayList<Float>()
        val outQuads = HashSet<Int>()
        for (i in 0 until VP_N) if (curMask[i]) {
            curCnt++
            val y = i / VP; val x = i % VP
            if (sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)) > 1.04f * rMed) {
                outCnt++
                val c = px[i]
                outRs.add(Color.red(c).toFloat()); outGs.add(Color.green(c).toFloat()); outBs.add(Color.blue(c).toFloat())
                outQuads.add((if (x > cx) 1 else 0) + (if (y > cy) 2 else 0))
            }
        }
        val outRatio = outCnt.toFloat() / max(1, curCnt).toFloat()
        if (outRatio in 0.002f..0.12f && outRs.isNotEmpty() && outQuads.size == 1) {
            val prR = medianFloat(outRs); val prG = medianFloat(outGs); val prB = medianFloat(outBs)
            val dProtrude = pdist(prR, prG, prB, domR, domG, domB)
            // Protect central foreground symbols extending from inside the disc (#52 QQ音乐 green note inside r < 0.62*rMed)
            var deepMatchCnt = 0
            for (i in 0 until VP_N step 2) if (curMask[i]) {
                val y = i / VP; val x = i % VP
                if (sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)) < 0.62f * rMed) {
                    val c = px[i]
                    if (pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), prR, prG, prB) < 34f) deepMatchCnt++
                }
            }
            val isCentralSymbolTip = dProtrude >= 48f && deepMatchCnt >= 25
            if (!isCentralSymbolTip) {
                val qSingle = outQuads.first()
                val lim = 1.02f * rMed
                val removedBadge = BooleanArray(VP_N)
                val stripped = BooleanArray(VP_N)
                for (i in 0 until VP_N) {
                    if (!curMask[i]) continue
                    val y = i / VP; val x = i % VP
                    val r = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                    val inCornerQ = ((if (x > cx) 1 else 0) + (if (y > cy) 2 else 0)) == qSingle
                    val isBadge = (r > lim) ||
                        (inCornerQ && r > 0.80f * rMed && dProtrude > 38f &&
                            pdist(Color.red(px[i]).toFloat(), Color.green(px[i]).toFloat(), Color.blue(px[i]).toFloat(), domR, domG, domB) >= 36f)
                    if (isBadge) {
                        removedBadge[i] = true
                    } else {
                        stripped[i] = true
                    }
                }
                // Symmetrically restore the outer circular ring arc occluded by the removed corner badge (#42 中国农业银行)!
                val repairZone = dilate(removedBadge, VP, VP, 4)
                var symCheck = 0; var symHit = 0
                for (y in 0 until VP step 2) {
                    for (x in 0 until VP step 2) {
                        val i = y * VP + x
                        if (repairZone[i]) continue
                        val r = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                        if (r in (0.85f * rMed)..(1.01f * rMed)) {
                            val mx = (2f * cx - x).roundToInt()
                            if (mx in 0 until VP && !repairZone[y * VP + mx]) {
                                symCheck++
                                if (stripped[i] == stripped[y * VP + mx]) symHit++
                            }
                        }
                    }
                }
                if (symCheck >= 20 && symHit >= symCheck * 0.80f) {
                    val srcPxCopy = px.copyOf()
                    for (i in 0 until VP_N) {
                        if (!repairZone[i]) continue
                        val y = i / VP; val x = i % VP
                        val r = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                        if (r in (0.84f * rMed)..(1.04f * rMed)) {
                            val mx = (2f * cx - x).roundToInt().coerceIn(0, VP - 1)
                            stripped[i] = stripped[y * VP + mx]
                            px[i] = srcPxCopy[y * VP + mx]
                        }
                    }
                }
                return stripped
            }
        }
        return curMask
    }

    private fun fitHarmonic2DBackground(
        px: IntArray,
        validPlate: BooleanArray,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        skipBottomCenter: Boolean,
    ): HarmonicBg {
        val gSize = 24
        val gridR = FloatArray(gSize * gSize); val gridG = FloatArray(gSize * gSize); val gridB = FloatArray(gSize * gSize)
        val fixed = BooleanArray(gSize * gSize)
        val fixedR = ArrayList<Float>(); val fixedG = ArrayList<Float>(); val fixedB = ArrayList<Float>()
        val topRs = ArrayList<Float>(); val topGs = ArrayList<Float>(); val topBs = ArrayList<Float>()
        val botRs = ArrayList<Float>(); val botGs = ArrayList<Float>(); val botBs = ArrayList<Float>()

        val hpw = max(1, x1 - x0 + 1); val hph = max(1, y1 - y0 + 1)
        for (gy in 0 until gSize) {
            val pyA = y0 + (hph * gy) / gSize
            val pyB = max(pyA + 1, y0 + (hph * (gy + 1)) / gSize).coerceAtMost(VP)
            for (gx in 0 until gSize) {
                if (gy != 0 && gy != gSize - 1 && gx != 0 && gx != gSize - 1) continue
                if (skipBottomCenter && gy == gSize - 1 && gx in 2..(gSize - 3)) continue
                val pxA = x0 + (hpw * gx) / gSize
                val pxB = max(pxA + 1, x0 + (hpw * (gx + 1)) / gSize).coerceAtMost(VP)
                val rs = ArrayList<Float>(); val gs = ArrayList<Float>(); val bs = ArrayList<Float>()
                for (py in pyA until pyB) {
                    for (pxx in pxA until pxB) {
                        val idx = py * VP + pxx
                        if (validPlate[idx]) {
                            val c = px[idx]
                            rs.add(Color.red(c).toFloat()); gs.add(Color.green(c).toFloat()); bs.add(Color.blue(c).toFloat())
                        }
                    }
                }
                if (rs.size >= 3) {
                    val mr = medianFloat(rs); val mg = medianFloat(gs); val mb = medianFloat(bs)
                    val gi = gy * gSize + gx
                    gridR[gi] = mr; gridG[gi] = mg; gridB[gi] = mb
                    fixed[gi] = true
                    fixedR.add(mr); fixedG.add(mg); fixedB.add(mb)
                    if (gy <= 4) { topRs.add(mr); topGs.add(mg); topBs.add(mb) }
                    val validBotSample = if (skipBottomCenter) (gy in (gSize - 8) until (gSize - 1) && (gx == 0 || gx == gSize - 1)) else (gy >= gSize - 5)
                    if (validBotSample) { botRs.add(mr); botGs.add(mg); botBs.add(mb) }
                }
            }
        }

        var defR = if (fixedR.isNotEmpty()) medianFloat(fixedR) else 245f
        var defG = if (fixedG.isNotEmpty()) medianFloat(fixedG) else 246f
        var defB = if (fixedB.isNotEmpty()) medianFloat(fixedB) else 248f

        // When >= 54% of outer perimeter samples belong to one coherent colored/gradient plate (#04 京东金融 golden plate with white dog bleed,
        // #08 语雀 green plate with white bird bleed, #27 七猫小说 yellow plate with black '7'-bar touching sides!),
        // unpin strongly contrasting foreground bleed cells along the perimeter so HarmonicBg never smears foreground color into the plate!
        if (fixedR.size >= 16) {
            // Also check if two opposite corner zones (TL [gx<=5,gy<=4] & BR [gx>=18,gy>=19], or TR & BL) agree on one colored plate
            // (#04 京东金融: TL & BR are both golden-tan while BL is white Joy and TR is red coin -> total inliers ~44% >= 35%!)
            fun cornerMed(gxRange: IntRange, gyRange: IntRange): FloatArray? {
                val cr = ArrayList<Float>(); val cg = ArrayList<Float>(); val cb = ArrayList<Float>()
                for (gy in gyRange) for (gx in gxRange) {
                    val gi = gy * gSize + gx
                    if (fixed[gi]) { cr.add(gridR[gi]); cg.add(gridG[gi]); cb.add(gridB[gi]) }
                }
                return if (cr.size >= 3) floatArrayOf(medianFloat(cr), medianFloat(cg), medianFloat(cb)) else null
            }
            val cTLp = cornerMed(0..5, 0..4)
            val cBRp = cornerMed(18..23, 19..23)
            val oppCornerAgree = cTLp != null && cBRp != null && pdist(cTLp[0], cTLp[1], cTLp[2], cBRp[0], cBRp[1], cBRp[2]) < 42f
            if (oppCornerAgree) {
                defR = 0.5f * (cTLp[0] + cBRp[0])
                defG = 0.5f * (cTLp[1] + cBRp[1])
                defB = 0.5f * (cTLp[2] + cBRp[2])
            }
            val defChr = maxOf(defR, defG, defB) - minOf(defR, defG, defB)
            var inliers = 0
            for (k in fixedR.indices) {
                if (pdist(fixedR[k], fixedG[k], fixedB[k], defR, defG, defB) < 46f) inliers++
            }
            val minInlierFrac = if (oppCornerAgree) 0.34f else 0.54f
            if (defChr > 32f && inliers >= (fixedR.size * minInlierFrac).toInt()) {
                val cleanFR = ArrayList<Float>(); val cleanFG = ArrayList<Float>(); val cleanFB = ArrayList<Float>()
                topRs.clear(); topGs.clear(); topBs.clear()
                botRs.clear(); botGs.clear(); botBs.clear()
                for (gy in 0 until gSize) {
                    for (gx in 0 until gSize) {
                        val gi = gy * gSize + gx
                        if (!fixed[gi]) continue
                        if (pdist(gridR[gi], gridG[gi], gridB[gi], defR, defG, defB) > (if (oppCornerAgree) 30f else 56f)) {
                            fixed[gi] = false
                        } else {
                            cleanFR.add(gridR[gi]); cleanFG.add(gridG[gi]); cleanFB.add(gridB[gi])
                            if (gy <= 4) { topRs.add(gridR[gi]); topGs.add(gridG[gi]); topBs.add(gridB[gi]) }
                            if (gy >= gSize - 8) { botRs.add(gridR[gi]); botGs.add(gridG[gi]); botBs.add(gridB[gi]) }
                        }
                    }
                }
                if (cleanFR.size >= 8) {
                    fixedR.clear(); fixedR.addAll(cleanFR)
                    fixedG.clear(); fixedG.addAll(cleanFG)
                    fixedB.clear(); fixedB.addAll(cleanFB)
                    defR = medianFloat(fixedR); defG = medianFloat(fixedG); defB = medianFloat(fixedB)
                }
            }
        }

        val medCol = Color.rgb(defR.roundToInt().coerceIn(0, 255), defG.roundToInt().coerceIn(0, 255), defB.roundToInt().coerceIn(0, 255))
        val topCol = if (topRs.isNotEmpty()) Color.rgb(medianFloat(topRs).roundToInt().coerceIn(0, 255), medianFloat(topGs).roundToInt().coerceIn(0, 255), medianFloat(topBs).roundToInt().coerceIn(0, 255)) else medCol
        val botCol = if (botRs.isNotEmpty()) Color.rgb(medianFloat(botRs).roundToInt().coerceIn(0, 255), medianFloat(botGs).roundToInt().coerceIn(0, 255), medianFloat(botBs).roundToInt().coerceIn(0, 255)) else topCol

        if (fixedR.size < 8) {
            return HarmonicBg(FloatArray(VP_N) { defR }, FloatArray(VP_N) { defG }, FloatArray(VP_N) { defB }, floatArrayOf(defR), floatArrayOf(defG), floatArrayOf(defB), topCol, botCol, medCol)
        }

        for (gi in 0 until gSize * gSize) if (!fixed[gi]) { gridR[gi] = defR; gridG[gi] = defG; gridB[gi] = defB }
        val nxtR = FloatArray(gSize * gSize); val nxtG = FloatArray(gSize * gSize); val nxtB = FloatArray(gSize * gSize)
        repeat(90) {
            for (gy in 0 until gSize) {
                val up = max(0, gy - 1) * gSize; val dn = min(gSize - 1, gy + 1) * gSize; val row = gy * gSize
                for (gx in 0 until gSize) {
                    val gi = row + gx
                    if (fixed[gi]) { nxtR[gi] = gridR[gi]; nxtG[gi] = gridG[gi]; nxtB[gi] = gridB[gi] }
                    else {
                        val lf = row + max(0, gx - 1); val rt = row + min(gSize - 1, gx + 1)
                        nxtR[gi] = 0.25f * (gridR[up + gx] + gridR[dn + gx] + gridR[lf] + gridR[rt])
                        nxtG[gi] = 0.25f * (gridG[up + gx] + gridG[dn + gx] + gridG[lf] + gridG[rt])
                        nxtB[gi] = 0.25f * (gridB[up + gx] + gridB[dn + gx] + gridB[lf] + gridB[rt])
                    }
                }
            }
            System.arraycopy(nxtR, 0, gridR, 0, gSize * gSize); System.arraycopy(nxtG, 0, gridG, 0, gSize * gSize); System.arraycopy(nxtB, 0, gridB, 0, gSize * gSize)
        }

        val outR = FloatArray(VP_N) { defR }; val outG = FloatArray(VP_N) { defG }; val outB = FloatArray(VP_N) { defB }
        val spanW = max(1, x1 - x0); val spanH = max(1, y1 - y0)
        for (y in y0..y1) {
            val fy = ((y - y0).toFloat() / spanH.toFloat()) * (gSize - 1)
            val gy0 = fy.toInt().coerceIn(0, gSize - 1); val gy1 = min(gSize - 1, gy0 + 1); val wy = fy - gy0
            for (x in x0..x1) {
                val fx = ((x - x0).toFloat() / spanW.toFloat()) * (gSize - 1)
                val gx0 = fx.toInt().coerceIn(0, gSize - 1); val gx1 = min(gSize - 1, gx0 + 1); val wx = fx - gx0
                val i00 = gy0 * gSize + gx0; val i01 = gy0 * gSize + gx1; val i10 = gy1 * gSize + gx0; val i11 = gy1 * gSize + gx1
                val idx = y * VP + x
                outR[idx] = (gridR[i00] * (1f - wx) + gridR[i01] * wx) * (1f - wy) + (gridR[i10] * (1f - wx) + gridR[i11] * wx) * wy
                outG[idx] = (gridG[i00] * (1f - wx) + gridG[i01] * wx) * (1f - wy) + (gridG[i10] * (1f - wx) + gridG[i11] * wx) * wy
                outB[idx] = (gridB[i00] * (1f - wx) + gridB[i01] * wx) * (1f - wy) + (gridB[i10] * (1f - wx) + gridB[i11] * wx) * wy
            }
        }
        return HarmonicBg(outR, outG, outB, fixedR.toFloatArray(), fixedG.toFloatArray(), fixedB.toFloatArray(), topCol, botCol, medCol)
    }

    private fun isFullBleedMultiEdgeIllustration(px: IntArray, valid: BooleanArray, minX: Int, minY: Int, maxX: Int, maxY: Int): Boolean {
        val pw = maxX - minX + 1; val ph = maxY - minY + 1
        if (pw < 100 || ph < 100) return false
        fun edgeStepMean(horizontal: Boolean, fixedCoord: Int): Float {
            val steps = ArrayList<Float>()
            var prev = -1
            val start = if (horizontal) minX + 12 else minY + 12
            val end = if (horizontal) maxX - 12 else maxY - 12
            for (t in start..end step 3) {
                val idx = if (horizontal) fixedCoord * VP + t else t * VP + fixedCoord
                if (valid[idx]) {
                    val c = px[idx]
                    if (prev != -1) steps.add(pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), Color.red(prev).toFloat(), Color.green(prev).toFloat(), Color.blue(prev).toFloat()))
                    prev = c
                }
            }
            return if (steps.size >= 8) steps.average().toFloat() else 0f
        }
        val eTop = edgeStepMean(true, (minY + 6).coerceAtMost(VP - 1))
        val eBot = edgeStepMean(true, (maxY - 6).coerceAtLeast(0))
        val eLeft = edgeStepMean(false, (minX + 6).coerceAtMost(VP - 1))
        val eRight = edgeStepMean(false, (maxX - 6).coerceAtLeast(0))
        var busyEdges = 0
        if (eTop > 18f) busyEdges++; if (eBot > 18f) busyEdges++; if (eLeft > 18f) busyEdges++; if (eRight > 18f) busyEdges++
        if (busyEdges < 3 || eTop <= 15f) return false

        // Reject 2-color graphic halftone dot / stripe pattern plates (#61 红果免费漫剧 yellow pop-art dots on mint-cyan plate!):
        // True full-bleed CG scenes have rich multi-hue continuous gradients, whereas halftone plates have >=45% of border pixels
        // matching 1..2 flat palette colors!
        val bCols = ArrayList<Int>()
        for (t in (minX + 12)..(maxX - 12) step 2) {
            val i1 = (minY + 6).coerceAtMost(VP - 1) * VP + t
            val i2 = (maxY - 6).coerceAtLeast(0) * VP + t
            if (valid[i1]) bCols.add(px[i1])
            if (valid[i2]) bCols.add(px[i2])
        }
        for (t in (minY + 12)..(maxY - 12) step 2) {
            val i1 = t * VP + (minX + 6).coerceAtMost(VP - 1)
            val i2 = t * VP + (maxX - 6).coerceAtLeast(0)
            if (valid[i1]) bCols.add(px[i1])
            if (valid[i2]) bCols.add(px[i2])
        }
        if (bCols.size >= 40) {
            val mr = medianFloat(bCols.map { Color.red(it).toFloat() })
            val mg = medianFloat(bCols.map { Color.green(it).toFloat() })
            val mb = medianFloat(bCols.map { Color.blue(it).toFloat() })
            val rem = ArrayList<Int>()
            var c1Match = 0
            for (c in bCols) {
                if (pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), mr, mg, mb) < 48f) c1Match++
                else rem.add(c)
            }
            var c2Match = 0
            if (rem.isNotEmpty()) {
                val r2 = medianFloat(rem.map { Color.red(it).toFloat() })
                val g2 = medianFloat(rem.map { Color.green(it).toFloat() })
                val b2 = medianFloat(rem.map { Color.blue(it).toFloat() })
                for (c in rem) {
                    if (pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), r2, g2, b2) < 48f) c2Match++
                }
            }
            if ((c1Match >= bCols.size * 0.32f) && ((c1Match + c2Match) >= bCols.size * 0.78f)) {
                return false
            }
        }
        return true
    }

    private data class AdaptiveBgSummary(val hasBg: Boolean, val topColor: Int, val botColor: Int, val medColor: Int, val hadPromoBanner: Boolean)

    private fun analyzeAdaptiveBackground(bg432: Bitmap?, full432: Bitmap?, fgPx432: IntArray, stripPromo: Boolean): AdaptiveBgSummary {
        val srcBmp = bg432 ?: full432 ?: return AdaptiveBgSummary(false, Color.rgb(248, 249, 252), Color.rgb(242, 244, 248), Color.rgb(245, 246, 250), false)
        val vp342 = Bitmap.createBitmap(srcBmp, 45, 45, VP, VP)
        val px = IntArray(VP_N)
        vp342.getPixels(px, 0, VP, 0, 0, VP, VP)
        vp342.recycle()

        val topRs = ArrayList<Float>(); val topGs = ArrayList<Float>(); val topBs = ArrayList<Float>()
        val botRs = ArrayList<Float>(); val botGs = ArrayList<Float>(); val botBs = ArrayList<Float>()
        for (y in 8..44 step 2) {
            for (x in 16 until (VP - 16) step 6) {
                val fgA = if (bg432 == null) ((fgPx432[(45 + y) * SIZE_432 + (45 + x)] ushr 24) and 0xFF) else 0
                val c = px[y * VP + x]
                if (fgA < 20 && Color.alpha(c) >= 200) {
                    topRs.add(Color.red(c).toFloat()); topGs.add(Color.green(c).toFloat()); topBs.add(Color.blue(c).toFloat())
                }
            }
        }
        for (y in (VP - 44) until (VP - 8) step 2) {
            for (x in 16 until (VP - 16) step 6) {
                val fgA = if (bg432 == null) ((fgPx432[(45 + y) * SIZE_432 + (45 + x)] ushr 24) and 0xFF) else 0
                val c = px[y * VP + x]
                if (fgA < 20 && Color.alpha(c) >= 200) {
                    botRs.add(Color.red(c).toFloat()); botGs.add(Color.green(c).toFloat()); botBs.add(Color.blue(c).toFloat())
                }
            }
        }
        if (topRs.size < 8) return AdaptiveBgSummary(false, Color.rgb(248, 249, 252), Color.rgb(242, 244, 248), Color.rgb(245, 246, 250), false)
        var tr = medianFloat(topRs); var tg = medianFloat(topGs); var tb = medianFloat(topBs)
        var br = if (botRs.isNotEmpty()) medianFloat(botRs) else tr
        var bg = if (botGs.isNotEmpty()) medianFloat(botGs) else tg
        var bb = if (botBs.isNotEmpty()) medianFloat(botBs) else tb

        // If <background> has a dark outer bezel around a bright central circle behind a dark <foreground> (e.g. Animeko "あ"),
        // use the bright central circle color so ART+ keeps crisp contrast!
        if (0.299f * tr + 0.587f * tg + 0.114f * tb < 90f) {
            val cRs = ArrayList<Float>(); val cGs = ArrayList<Float>(); val cBs = ArrayList<Float>()
            for (y in 105..237 step 4) {
                for (x in 105..237 step 4) {
                    val fgA = ((fgPx432[(45 + y) * SIZE_432 + (45 + x)] ushr 24) and 0xFF)
                    val c = px[y * VP + x]
                    if (fgA < 25 && Color.alpha(c) >= 200) {
                        cRs.add(Color.red(c).toFloat()); cGs.add(Color.green(c).toFloat()); cBs.add(Color.blue(c).toFloat())
                    }
                }
            }
            if (cRs.size >= 16) {
                val mr = medianFloat(cRs); val mg = medianFloat(cGs); val mb = medianFloat(cBs)
                if (0.299f * mr + 0.587f * mg + 0.114f * mb > 145f) {
                    tr = mr; tg = mg; tb = mb; br = mr; bg = mg; bb = mb
                }
            }
        }

        val topCol = Color.rgb(tr.roundToInt().coerceIn(0, 255), tg.roundToInt().coerceIn(0, 255), tb.roundToInt().coerceIn(0, 255))
        val hadPromo = stripPromo && pdist(tr, tg, tb, br, bg, bb) > 95f
        val botCol = if (hadPromo) topCol else Color.rgb(br.roundToInt().coerceIn(0, 255), bg.roundToInt().coerceIn(0, 255), bb.roundToInt().coerceIn(0, 255))
        return AdaptiveBgSummary(true, topCol, botCol, topCol, hadPromo)
    }

    private fun bgHasCentralEmblemRing(bg432: Bitmap): Boolean {
        val vp = Bitmap.createBitmap(bg432, 45, 45, VP, VP)
        val px = IntArray(VP_N)
        vp.getPixels(px, 0, VP, 0, 0, VP, VP)
        vp.recycle()

        fun patchMed(y0: Int, y1: Int, x0: Int, x1: Int): FloatArray {
            val rs = ArrayList<Float>(); val gs = ArrayList<Float>(); val bs = ArrayList<Float>()
            for (y in y0..y1 step 2) {
                for (x in x0..x1 step 2) {
                    val c = px[y * VP + x]
                    if (Color.alpha(c) < 200) return floatArrayOf(-1f, -1f, -1f)
                    rs.add(Color.red(c).toFloat()); gs.add(Color.green(c).toFloat()); bs.add(Color.blue(c).toFloat())
                }
            }
            return if (rs.size >= 8) floatArrayOf(medianFloat(rs), medianFloat(gs), medianFloat(bs)) else floatArrayOf(-1f, -1f, -1f)
        }
        val c1 = patchMed(8, 28, 8, 28)
        val c2 = patchMed(8, 28, VP - 29, VP - 9)
        val c3 = patchMed(VP - 29, VP - 9, 8, 28)
        val c4 = patchMed(VP - 29, VP - 9, VP - 29, VP - 9)
        val corners = listOf(c1, c2, c3, c4)
        if (corners.any { it[0] < 0f }) return false
        for (i in 0 until 4) {
            for (j in i + 1 until 4) {
                if (pdist(corners[i][0], corners[i][1], corners[i][2], corners[j][0], corners[j][1], corners[j][2]) > 22f) return false
            }
        }
        val rimR = 0.25f * (c1[0] + c2[0] + c3[0] + c4[0])
        val rimG = 0.25f * (c1[1] + c2[1] + c3[1] + c4[1])
        val rimB = 0.25f * (c1[2] + c2[2] + c3[2] + c4[2])

        var outerTot = 0; var outerDiff = 0
        var midTot = 0; var midDiff = 0
        val center = VP * 0.5f
        for (y in 8 until (VP - 8) step 3) {
            for (x in 8 until (VP - 8) step 3) {
                val r = sqrt((x - center) * (x - center) + (y - center) * (y - center))
                val c = px[y * VP + x]
                val d = pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), rimR, rimG, rimB)
                if (r > 150f) {
                    outerTot++; if (d > 36f) outerDiff++
                } else if (r in 42f..125f) {
                    midTot++; if (d > 48f) midDiff++
                }
            }
        }
        if (outerTot < 20 || midTot < 40) return false
        return (outerDiff.toFloat() / outerTot) < 0.03f && (midDiff.toFloat() / midTot) > 0.18f
    }

    private fun buildDehaloedRgba(
        px: IntArray,
        coreMask: BooleanArray,
        guard: BooleanArray,
        softSil: FloatArray,
        bgR: FloatArray,
        bgG: FloatArray,
        bgB: FloatArray,
    ): Bitmap {
        val er4 = erode(coreMask, VP, VP, 4)
        val er2 = erode(coreMask, VP, VP, 2)
        val er1 = erode(coreMask, VP, VP, 1)

        // Check if this is a single-hue vivid emblem on a pure white/near-white plate (e.g. #24 SIMHub blue 'S' w/ soft blue drop shadow):
        // Unmix pale translucent shadow pockets (lum > 186) directly into translucent brand RGB so zero opaque white putty appears on Dark Mode!
        var domVivR = -1f; var domVivG = -1f; var domVivB = -1f
        val vRs = ArrayList<Float>(); val vGs = ArrayList<Float>(); val vBs = ArrayList<Float>()
        var whitePlateSamples = 0; var totalSamples = 0; var darkEyeSamples = 0
        for (i in 0 until VP_N step 3) {
            if (!er2[i]) continue
            totalSamples++
            val bChr = maxOf(bgR[i], bgG[i], bgB[i]) - minOf(bgR[i], bgG[i], bgB[i])
            if (0.299f * bgR[i] + 0.587f * bgG[i] + 0.114f * bgB[i] > 234f && bChr < 12f) whitePlateSamples++
            val c = px[i]
            val pr = Color.red(c).toFloat(); val pg = Color.green(c).toFloat(); val pb = Color.blue(c).toFloat()
            if (0.299f * pr + 0.587f * pg + 0.114f * pb < 68f) darkEyeSamples++
            if (maxOf(pr, pg, pb) - minOf(pr, pg, pb) >= 85f) {
                vRs.add(pr); vGs.add(pg); vBs.add(pb)
            }
        }
        // Never unmix 3D pastel mascots with dark eyes (#09 盒马 ice-blue hippo snout!) as flat vector drop-shadows!
        if (totalSamples > 30 && darkEyeSamples < 8 && whitePlateSamples > totalSamples * 0.85f && vRs.size >= 40) {
            val mr = medianFloat(vRs); val mg = medianFloat(vGs); val mb = medianFloat(vBs)
            var coherent = 0
            for (k in vRs.indices) if (pdist(vRs[k], vGs[k], vBs[k], mr, mg, mb) < 42f) coherent++
            if (coherent >= vRs.size * 0.72f) {
                domVivR = mr; domVivG = mg; domVivB = mb
            }
        }
        // Protect seams adjacent to pure achromatic white interior symbols (e.g. #6 DITO pure white "KAYA DITO" chr < 9 inside red bubble)
        val interiorWhite = if (domVivR >= 0f) {
            val iw = BooleanArray(VP_N)
            for (i in 0 until VP_N) {
                if (er1[i]) {
                    val c = px[i]
                    val r0 = Color.red(c); val g0 = Color.green(c); val b0 = Color.blue(c)
                    if (0.299f * r0 + 0.587f * g0 + 0.114f * b0 > 245f && (maxOf(r0, g0, b0) - minOf(r0, g0, b0)) < 9) iw[i] = true
                }
            }
            dilate(iw, VP, VP, 3)
        } else BooleanArray(0)

        val out = IntArray(VP_N)
        for (i in 0 until VP_N) {
            if (!guard[i]) continue
            val aFloat = softSil[i].coerceIn(0f, 1f)
            if (aFloat < 0.04f) continue
            val c = px[i]
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            val br = bgR[i]; val bg = bgG[i]; val bb = bgB[i]
            val bLum = 0.299f * br + 0.587f * bg + 0.114f * bb

            // Smooth continuous unmixing ONLY on low-chroma pale shadow/stroke pixels (pChr < 60, pLum > 188) on white plates (#24 SIMHub),
            // leaving vivid light-gradient arms of the main glyph (e.g. SIMHub's top sky-blue 'S' arm with pChr ~ 98!) 100% opaque & untouched!
            if (domVivR >= 0f && !interiorWhite[i]) {
                val pLum = 0.299f * r + 0.587f * g + 0.114f * b
                val pChr = maxOf(r, g, b) - minOf(r, g, b)
                val wShadow = ((pLum - 186f) / 14f).coerceIn(0f, 1f) * ((62f - pChr) / 16f).coerceIn(0f, 1f)
                if (wShadow > 0.01f) {
                    val vx = domVivR - br; val vy = domVivG - bg; val vz = domVivB - bb
                    val normSq = vx * vx + vy * vy + vz * vz + 1e-5f
                    val tCov = (((r - br) * vx + (g - bg) * vy + (b - bb) * vz) / normSq).coerceIn(0f, 1f)
                    val dLine = pdist(r, g, b, br + tCov * vx, bg + tCov * vy, bb + tCov * vz)
                    val wCol = ((26f - dLine) / 9f).coerceIn(0f, 1f)
                    val blendW = wShadow * wCol
                    if (blendW > 0.02f) {
                        val y = i / VP; val x = i % VP
                        var locGrad = 0f
                        if (x in 2 until (VP - 2) && y in 2 until (VP - 2)) {
                            val cu = px[i - 2 * VP]; val cd = px[i + 2 * VP]
                            locGrad = pdist(Color.red(cd).toFloat(), Color.green(cd).toFloat(), Color.blue(cd).toFloat(), Color.red(cu).toFloat(), Color.green(cu).toFloat(), Color.blue(cu).toFloat())
                        }
                        val lineBoost = ((locGrad - 10f) / 10f).coerceIn(0f, 1f)
                        val targetCov = tCov + lineBoost * (max(tCov * 1.85f, 0.68f) - tCov)
                        val effA = ((1f - blendW) + blendW * targetCov.coerceIn(0f, 1f)) * aFloat
                        if (effA >= 0.03f) {
                            val outR = ((1f - blendW) * r + blendW * domVivR).roundToInt().coerceIn(0, 255)
                            val outG = ((1f - blendW) * g + blendW * domVivG).roundToInt().coerceIn(0, 255)
                            val outB = ((1f - blendW) * b + blendW * domVivB).roundToInt().coerceIn(0, 255)
                            out[i] = Color.argb((effA * 255f).roundToInt().coerceIn(1, 255), outR, outG, outB)
                        }
                        continue
                    }
                }
            }

            // Analytical collinear foreground-to-plate unmixing across the 4px outer rim:
            // Eliminates 100% of white/pastel anti-aliased edge lines (#6 DITO, #17 NekokoLPA, #22 QQ, #49 小豆, 文析助手, 坚果云) on #151515 dark mode!
            val srcLum = 0.299f * r + 0.587f * g + 0.114f * b
            val darkerThanPlate = bLum > 140f && srcLum < bLum - 10f
            if (!er4[i] && bLum > 125f) {
                val y = i / VP; val x = i % VP
                var bestFR = -1f; var bestFG = -1f; var bestFB = -1f
                var bestTCov = 1f; var bestDLine = 999f; var bestScore = 999f; var bestDFB = 0f
                val refMask = if (er2[i]) er2 else er1
                for (dy in -5..5) {
                    val ny = y + dy
                    if (ny !in 0 until VP) continue
                    for (dx in -5..5) {
                        val nx = x + dx
                        if (nx !in 0 until VP) continue
                        val ni = ny * VP + nx
                        if (!refMask[ni] && !er4[ni]) continue
                        val ic = px[ni]
                        val fr = Color.red(ic).toFloat(); val fg = Color.green(ic).toFloat(); val fb = Color.blue(ic).toFloat()
                        val dFB = pdist(fr, fg, fb, br, bg, bb)
                        if (dFB < 28f) continue
                        val fLum = 0.299f * fr + 0.587f * fg + 0.114f * fb
                        if (darkerThanPlate && fLum > srcLum + 14f) continue
                        val vx = fr - br; val vy = fg - bg; val vz = fb - bb
                        val normSq = vx * vx + vy * vy + vz * vz + 1e-5f
                        val tCov = ((r - br) * vx + (g - bg) * vy + (b - bb) * vz) / normSq
                        if (darkerThanPlate && tCov < 0.02f) continue
                        val tClamp = tCov.coerceIn(0f, 1.05f)
                        val dLine = pdist(r, g, b, br + tClamp * vx, bg + tClamp * vy, bb + tClamp * vz)
                        val er4Bonus = if (er4[ni] && dLine < 18f) -1.5f else 0f
                        val score = dLine + 0.85f * sqrt((dx * dx + dy * dy).toFloat()) + er4Bonus
                        if (score < bestScore) {
                            bestScore = score; bestDLine = dLine; bestTCov = tCov; bestDFB = dFB
                            bestFR = fr; bestFG = fg; bestFB = fb
                        }
                    }
                }
                if (bestFR >= 0f && bestDLine < 26f && bestDFB > 28f) {
                    val fLum = 0.299f * bestFR + 0.587f * bestFG + 0.114f * bestFB
                    if (fLum < bLum - 24f || bestDFB > 60f) {
                        val aUnmix = ((bestTCov - 0.05f) / 0.90f).coerceIn(0f, 1f)
                        val finalA = min(aFloat, aUnmix)
                        if (finalA >= 0.04f) {
                            out[i] = Color.argb(
                                (finalA * 255f).roundToInt().coerceIn(1, 255),
                                bestFR.roundToInt().coerceIn(0, 255),
                                bestFG.roundToInt().coerceIn(0, 255),
                                bestFB.roundToInt().coerceIn(0, 255),
                            )
                        }
                        continue
                    }
                }
            }

            val ur: Int; val ug: Int; val ub: Int
            if (aFloat < 0.94f) {
                val invA = 1f - aFloat
                val minDenom = if (darkerThanPlate) 0.20f else 0.42f
                val denom = aFloat.coerceAtLeast(minDenom)
                var rr = ((r - invA * br) / denom).roundToInt().coerceIn(0, 255)
                var gg = ((g - invA * bg) / denom).roundToInt().coerceIn(0, 255)
                var bb2 = ((b - invA * bb) / denom).roundToInt().coerceIn(0, 255)
                if (srcLum > 145f && bLum in 145f..235f && srcLum >= bLum - 6f) {
                    rr = max(rr, r.toInt() - 10); gg = max(gg, g.toInt() - 10); bb2 = max(bb2, b.toInt() - 10)
                }
                ur = rr; ug = gg; ub = bb2
            } else {
                ur = r.toInt(); ug = g.toInt(); ub = b.toInt()
            }
            out[i] = Color.argb((aFloat * 255f).roundToInt().coerceIn(1, 255), ur, ug, ub)
        }
        return Bitmap.createBitmap(out, VP, VP, Bitmap.Config.ARGB_8888)
    }

    private fun embed342Into432(src342: FloatArray): FloatArray {
        val out = FloatArray(TOTAL_432)
        for (y in 0 until VP) System.arraycopy(src342, y * VP, out, (VP_OFF + y) * SIZE_432 + VP_OFF, VP)
        return out
    }

    private fun vibrantOrNull(c: Int): Int? {
        val ok = ColorMath.argbToOklch(c)
        return if (ok.c >= 0.042 && ok.l in 0.15..0.93) c else null
    }

    private fun extractVibrantFromPixels(px: IntArray, mask: BooleanArray? = null): Int? {
        var bestCol: Int? = null; var bestScore = 0.0
        for (i in px.indices step 3) {
            if (mask != null && !mask[i]) continue
            val c = px[i]
            if (((c ushr 24) and 0xFF) < 180) continue
            val ok = ColorMath.argbToOklch(c)
            if (ok.c >= 0.055 && ok.l in 0.20..0.90) {
                val score = ok.c * (1.0 - abs(ok.l - 0.60) * 0.6)
                if (score > bestScore) { bestScore = score; bestCol = c }
            }
        }
        return bestCol
    }

    private fun pdist(r1: Float, g1: Float, b1: Float, r2: Float, g2: Float, b2: Float): Float {
        val dr = r1 - r2; val dg = g1 - g2; val db = b1 - b2
        return sqrt(0.33f * dr * dr + 0.42f * dg * dg + 0.25f * db * db)
    }

    private fun alphaArrayToBlackBitmap(alpha: FloatArray, w: Int, h: Int): Bitmap {
        val px = IntArray(w * h)
        for (i in px.indices) {
            val a = alpha[i].roundToInt().coerceIn(0, 255)
            if (a > 0) px[i] = a shl 24
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun labelComponents(mask: BooleanArray, w: Int, h: Int): Triple<IntArray, Int, IntArray> {
        val n = w * h; val labels = IntArray(n); val counts = ArrayList<Int>().apply { add(0) }; val q = IntArray(n)
        var cid = 0
        for (i in 0 until n) {
            if (mask[i] && labels[i] == 0) {
                cid++; var head = 0; var tail = 0
                q[tail++] = i; labels[i] = cid; var cnt = 0
                while (head < tail) {
                    val cur = q[head++]; cnt++
                    val cy = cur / w; val cx = cur % w
                    if (cx > 0 && mask[cur - 1] && labels[cur - 1] == 0) { labels[cur - 1] = cid; q[tail++] = cur - 1 }
                    if (cx + 1 < w && mask[cur + 1] && labels[cur + 1] == 0) { labels[cur + 1] = cid; q[tail++] = cur + 1 }
                    if (cy > 0 && mask[cur - w] && labels[cur - w] == 0) { labels[cur - w] = cid; q[tail++] = cur - w }
                    if (cy + 1 < h && mask[cur + w] && labels[cur + w] == 0) { labels[cur + w] = cid; q[tail++] = cur + w }
                }
                counts.add(cnt)
            }
        }
        return Triple(labels, cid, counts.toIntArray())
    }

    private fun floodFromSeeds(passable: BooleanArray, seeds: BooleanArray, w: Int, h: Int): BooleanArray {
        val n = w * h; val vis = BooleanArray(n); val q = IntArray(n)
        var head = 0; var tail = 0
        for (i in 0 until n) if (seeds[i] && passable[i]) { vis[i] = true; q[tail++] = i }
        while (head < tail) {
            val cur = q[head++]; val cy = cur / w; val cx = cur % w
            if (cx > 0 && passable[cur - 1] && !vis[cur - 1]) { vis[cur - 1] = true; q[tail++] = cur - 1 }
            if (cx + 1 < w && passable[cur + 1] && !vis[cur + 1]) { vis[cur + 1] = true; q[tail++] = cur + 1 }
            if (cy > 0 && passable[cur - w] && !vis[cur - w]) { vis[cur - w] = true; q[tail++] = cur - w }
            if (cy + 1 < h && passable[cur + w] && !vis[cur + w]) { vis[cur + w] = true; q[tail++] = cur + w }
        }
        return vis
    }

    private fun fillHoles(mask: BooleanArray, w: Int, h: Int): BooleanArray {
        val n = w * h; val inv = BooleanArray(n) { !mask[it] }
        val seeds = BooleanArray(n) { i -> val y = i / w; val x = i % w; y == 0 || y == h - 1 || x == 0 || x == w - 1 }
        val ext = floodFromSeeds(inv, seeds, w, h)
        return BooleanArray(n) { !ext[it] }
    }

    private fun erode(mask: BooleanArray, w: Int, h: Int, iterations: Int): BooleanArray {
        var cur = mask.copyOf(); var nxt = BooleanArray(w * h)
        repeat(iterations) {
            for (y in 0 until h) {
                val ro = y * w
                for (x in 0 until w) {
                    val i = ro + x
                    nxt[i] = cur[i] && (x > 0 && cur[i - 1]) && (x + 1 < w && cur[i + 1]) && (y > 0 && cur[i - w]) && (y + 1 < h && cur[i + w])
                }
            }
            val t = cur; cur = nxt; nxt = t
        }
        return cur
    }

    private fun dilate(mask: BooleanArray, w: Int, h: Int, iterations: Int): BooleanArray {
        var cur = mask.copyOf(); var nxt = BooleanArray(w * h)
        repeat(iterations) {
            for (y in 0 until h) {
                val ro = y * w
                for (x in 0 until w) {
                    val i = ro + x
                    nxt[i] = cur[i] || (x > 0 && cur[i - 1]) || (x + 1 < w && cur[i + 1]) || (y > 0 && cur[i - w]) || (y + 1 < h && cur[i + w])
                }
            }
            val t = cur; cur = nxt; nxt = t
        }
        return cur
    }

    private fun blurMask(mask: BooleanArray, w: Int, h: Int, r: Int): FloatArray {
        val f = FloatArray(w * h) { if (mask[it]) 1f else 0f }
        return boxBlurFloat(boxBlurFloat(f, w, h, r), w, h, r)
    }

    private fun gaussianBlurFloat(src: FloatArray, w: Int, h: Int, r: Int, passes: Int = 3): FloatArray {
        var cur = src.copyOf()
        repeat(passes) { cur = boxBlurFloat(cur, w, h, r) }
        return cur
    }

    private fun maxFilterFloat(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r <= 0) return src.copyOf()
        val tmp = FloatArray(w * h); val out = FloatArray(w * h)
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                var mx = 0f
                val k0 = (x - r).coerceAtLeast(0); val k1 = (x + r).coerceAtMost(w - 1)
                for (kx in k0..k1) { val v = src[ro + kx]; if (v > mx) mx = v }
                tmp[ro + x] = mx
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var mx = 0f
                val k0 = (y - r).coerceAtLeast(0); val k1 = (y + r).coerceAtMost(h - 1)
                for (ky in k0..k1) { val v = tmp[ky * w + x]; if (v > mx) mx = v }
                out[y * w + x] = mx
            }
        }
        return out
    }

    /**
     * Analytical Signed-Distance Level-Set anti-aliasing: converts a smooth scalar field into a 1px Bezier-smooth
     * anti-aliased edge with zero pixel-staircase burrs and zero radial blur!
     */
    private fun levelSetSmoothAlpha(
        field: FloatArray,
        w: Int,
        h: Int,
        thresh: Float = 0.50f,
        aaHalfWidth: Float = 0.65f,
    ): FloatArray {
        val out = FloatArray(w * h)
        val invSpan = 1f / max(0.15f, 2f * aaHalfWidth)
        for (y in 0 until h) {
            val ro = y * w
            val yu = max(0, y - 1) * w; val yd = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val xl = max(0, x - 1); val xr = min(w - 1, x + 1)
                val gx = 0.5f * (field[ro + xr] - field[ro + xl])
                val gy = 0.5f * (field[yd + x] - field[yu + x])
                val grad = max(0.040f, sqrt(gx * gx + gy * gy))
                val sdf = (field[ro + x] - thresh) / grad
                val t = ((sdf + aaHalfWidth) * invSpan).coerceIn(0f, 1f)
                out[ro + x] = t * t * (3f - 2f * t)
            }
        }
        return out
    }

    private fun catmullRom(v0: Float, v1: Float, v2: Float, v3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * ((2f * v1) + (-v0 + v2) * t + (2f * v0 - 5f * v1 + 4f * v2 - v3) * t2 + (-v0 + 3f * v1 - 3f * v2 + v3) * t3)
    }

    private fun bicubicUpsampleFloat(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int): FloatArray {
        val tmp = FloatArray(sh * dw)
        for (y in 0 until sh) {
            val ro = y * sw
            val tro = y * dw
            for (dx in 0 until dw) {
                val fx = ((dx + 0.5f) / dw.toFloat()) * sw.toFloat() - 0.5f
                val ix = floor(fx).toInt()
                val tx = fx - ix
                val v0 = src[ro + (ix - 1).coerceIn(0, sw - 1)]
                val v1 = src[ro + ix.coerceIn(0, sw - 1)]
                val v2 = src[ro + (ix + 1).coerceIn(0, sw - 1)]
                val v3 = src[ro + (ix + 2).coerceIn(0, sw - 1)]
                tmp[tro + dx] = catmullRom(v0, v1, v2, v3, tx).coerceIn(0f, 1f)
            }
        }
        val out = FloatArray(dw * dh)
        for (dy in 0 until dh) {
            val fy = ((dy + 0.5f) / dh.toFloat()) * sh.toFloat() - 0.5f
            val iy = floor(fy).toInt()
            val ty = fy - iy
            val r0 = (iy - 1).coerceIn(0, sh - 1) * dw
            val r1 = iy.coerceIn(0, sh - 1) * dw
            val r2 = (iy + 1).coerceIn(0, sh - 1) * dw
            val r3 = (iy + 2).coerceIn(0, sh - 1) * dw
            val dro = dy * dw
            for (dx in 0 until dw) {
                out[dro + dx] = catmullRom(tmp[r0 + dx], tmp[r1 + dx], tmp[r2 + dx], tmp[r3 + dx], ty).coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun boxBlurFloat(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r <= 0) return src.copyOf()
        val tmp = FloatArray(w * h); val out = FloatArray(w * h); val div = 2 * r + 1
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                var s = 0f; for (k in -r..r) s += src[ro + (x + k).coerceIn(0, w - 1)]
                tmp[ro + x] = s / div
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var s = 0f; for (k in -r..r) s += tmp[(y + k).coerceIn(0, h - 1) * w + x]
                out[y * w + x] = s / div
            }
        }
        return out
    }

    private fun medianFloat(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[m] else 0.5f * (sorted[m - 1] + sorted[m])
    }

    private fun stdFloat(values: List<Float>): Float {
        if (values.size < 2) return 0f
        var sum = 0.0; for (v in values) sum += v
        val mean = sum / values.size
        var sq = 0.0; for (v in values) { val d = v - mean; sq += d * d }
        return sqrt(sq / values.size).toFloat()
    }

    private fun buildCleanOrSplitPlate(
        topCol: Int,
        botCol: Int,
        rightTopCol: Int?,
        rightBotCol: Int?,
        w: Int,
        h: Int,
        splitHorizontal: Boolean = false,
    ): Bitmap {
        if (rightTopCol == null || rightBotCol == null) {
            return buildCleanGradientPlate(topCol, botCol, w, h)
        }
        val out = IntArray(w * h)
        if (splitHorizontal) {
            val splitY = h / 2
            for (y in 0 until h) {
                val col = if (y < splitY) (0xFF shl 24) or (topCol and 0x00FFFFFF) else (0xFF shl 24) or (rightTopCol and 0x00FFFFFF)
                val ro = y * w
                for (x in 0 until w) out[ro + x] = col
            }
            return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }
        val splitX = w / 2
        val ltR = Color.red(topCol).toFloat(); val ltG = Color.green(topCol).toFloat(); val ltB = Color.blue(topCol).toFloat()
        val lbR = Color.red(botCol).toFloat(); val lbG = Color.green(botCol).toFloat(); val lbB = Color.blue(botCol).toFloat()
        val rtR = Color.red(rightTopCol).toFloat(); val rtG = Color.green(rightTopCol).toFloat(); val rtB = Color.blue(rightTopCol).toFloat()
        val rbR = Color.red(rightBotCol).toFloat(); val rbG = Color.green(rightBotCol).toFloat(); val rbB = Color.blue(rightBotCol).toFloat()
        for (y in 0 until h) {
            val t = y.toFloat() / max(1, h - 1).toFloat()
            val cLeft = Color.argb(255, (ltR + (lbR - ltR) * t).roundToInt().coerceIn(0, 255), (ltG + (lbG - ltG) * t).roundToInt().coerceIn(0, 255), (ltB + (lbB - ltB) * t).roundToInt().coerceIn(0, 255))
            val cRight = Color.argb(255, (rtR + (rbR - rtR) * t).roundToInt().coerceIn(0, 255), (rtG + (rbG - rtG) * t).roundToInt().coerceIn(0, 255), (rtB + (rbB - rtB) * t).roundToInt().coerceIn(0, 255))
            val ro = y * w
            for (x in 0 until splitX) out[ro + x] = cLeft
            for (x in splitX until w) out[ro + x] = cRight
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Reconstructs dual top-bookmark + wide circular bottom-dome white-card icons (#03 番茄小说):
     * Eliminates iOS squircle corner white fringes in 1x1/2x2 and analytically completes the circular dome flanks in 2x1 capsules!
     */
    private fun tryReconstructBookmarkAndCircularDome(
        px: IntArray,
        validPlate: BooleanArray,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): AiAnalysis? {
        // 1. Check top-bleeding bookmark ribbon inside y=[minY..0.28*VP] and clean white horizontal gap in [0.27..0.34]*VP
        var bmCnt = 0; var bmMinX = VP; var bmMaxX = -1; var bmMaxY = -1
        for (y in minY..(VP * 0.28f).toInt().coerceAtMost(maxY)) {
            val ro = y * VP
            for (x in minX..maxX) {
                if (!validPlate[ro + x]) continue
                val c = px[ro + x]
                val lum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                val chr = maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c))
                if (chr > 80 && lum < 225f) {
                    bmCnt++
                    if (x < bmMinX) bmMinX = x; if (x > bmMaxX) bmMaxX = x
                    if (y > bmMaxY) bmMaxY = y
                }
            }
        }
        if (bmCnt < 300 || bmMaxX - bmMinX !in 18..110 || bmMaxY > (VP * 0.29f).toInt()) return null
        // Verify top contact & clean white gap below bookmark
        var topContact = 0
        for (x in bmMinX..bmMaxX) {
            val c = px[(minY + 2).coerceAtMost(VP - 1) * VP + x]
            if (maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c)) > 80) topContact++
        }
        if (topContact < 10) return null
        var gapVivid = 0
        for (y in (bmMaxY + 4)..(bmMaxY + 18).coerceAtMost(VP - 1)) {
            for (x in (minX + 12)..(maxX - 12)) {
                val c = px[y * VP + x]
                if (maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c)) > 55) gapVivid++
            }
        }
        if (gapVivid > 12) return null

        // 2. Fit circle (x - cx)^2 + (y - cy)^2 = R^2 to upper boundary of bottom dome across x in [36..VP-37]
        val xsFit = ArrayList<Double>(); val ysFit = ArrayList<Double>()
        val domeSearchStart = (bmMaxY + 16).coerceAtLeast((VP * 0.30f).toInt())
        for (x in 36..(VP - 37) step 3) {
            for (y in domeSearchStart..maxY) {
                if (!validPlate[y * VP + x]) continue
                val c = px[y * VP + x]
                val chr = maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c))
                if (chr > 85) {
                    xsFit.add(x.toDouble()); ysFit.add(y.toDouble())
                    break
                }
            }
        }
        if (xsFit.size < 45) return null

        // Solve 3x3 normal equations for [2*x, 2*y, 1] * [cx, cy, c0]^T = x^2 + y^2
        val ata = Array(3) { DoubleArray(4) }
        for (k in xsFit.indices) {
            val x = xsFit[k]; val y = ysFit[k]
            val row = doubleArrayOf(2.0 * x, 2.0 * y, 1.0)
            val rhs = x * x + y * y
            for (r in 0..2) {
                for (c in 0..2) ata[r][c] += row[r] * row[c]
                ata[r][3] += row[r] * rhs
            }
        }
        for (p in 0..2) {
            var best = p
            for (r in (p + 1)..2) if (abs(ata[r][p]) > abs(ata[best][p])) best = r
            val tmp = ata[p]; ata[p] = ata[best]; ata[best] = tmp
            val piv = ata[p][p]
            if (abs(piv) < 1e-8) return null
            for (c in p..3) ata[p][c] /= piv
            for (r in 0..2) if (r != p) {
                val f = ata[r][p]
                for (c in p..3) ata[r][c] -= f * ata[p][c]
            }
        }
        val cx = ata[0][3].toFloat()
        val cy = ata[1][3].toFloat()
        val rSq = (ata[2][3] + cx * cx + cy * cy).toFloat()
        if (rSq <= 10000f) return null
        val rad = sqrt(rSq)
        if (rad !in 145f..360f || cx !in (VP * 0.35f)..(VP * 0.65f)) return null
        var errSum = 0f
        for (k in xsFit.indices) {
            val dx = xsFit[k].toFloat() - cx; val dy = ysFit[k].toFloat() - cy
            errSum += abs(sqrt(dx * dx + dy * dy) - rad)
        }
        if (errSum / xsFit.size > 3.8f) return null

        // Sample authentic top & bottom dome colors
        val domeTopY = (cy - rad + 22f).roundToInt().coerceIn(domeSearchStart, VP - 20)
        val cTopDome = px[domeTopY * VP + VP / 2]
        val cBotDome = px[(VP - 22) * VP + VP / 2]
        val tr = Color.red(cTopDome).toFloat(); val tg = Color.green(cTopDome).toFloat(); val tb = Color.blue(cTopDome).toFloat()
        val br = Color.red(cBotDome).toFloat(); val bg = Color.green(cBotDome).toFloat(); val bb = Color.blue(cBotDome).toFloat()

        // Extract smooth bookmark silhouette (extending minY..minY+2 to y=0) + interior white seed cutouts
        val bmRaw = FloatArray(VP_N)
        val seedRaw = FloatArray(VP_N)
        for (y in 0 until VP) {
            val effY = if (y < minY + 2) (minY + 2).coerceAtMost(VP - 1) else y
            val ro = y * VP; val ero = effY * VP
            for (x in 0 until VP) {
                if (y <= bmMaxY + 3 && x in (bmMinX - 3).coerceAtLeast(0)..(bmMaxX + 3).coerceAtMost(VP - 1)) {
                    val c = px[ero + x]
                    val dW = pdist(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat(), 253f, 253f, 254f)
                    bmRaw[ro + x] = ((dW - 28f) / 42f).coerceIn(0f, 1f)
                }
                val dx = x - cx; val dy = y - cy
                if (y >= domeSearchStart && validPlate[ro + x] && (dx * dx + dy * dy) < (rad - 12f) * (rad - 12f)) {
                    val c = px[ro + x]
                    val lum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                    val chr = maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c))
                    if (lum > 215f && chr < 48) {
                        seedRaw[ro + x] = ((lum - 205f) / 36f).coerceIn(0f, 1f)
                    }
                }
            }
        }
        val bmSmooth = levelSetSmoothAlpha(gaussianBlurFloat(bmRaw, VP, VP, r = 1, passes = 1), VP, VP, thresh = 0.45f, aaHalfWidth = 0.55f)
        val seedSmooth = levelSetSmoothAlpha(gaussianBlurFloat(seedRaw, VP, VP, r = 1, passes = 2), VP, VP, thresh = 0.46f, aaHalfWidth = 0.58f)

        val outRgba = IntArray(VP_N)
        val outMono = FloatArray(VP_N)
        val domeTopEdge = cy - rad
        for (y in 0 until VP) {
            val tGrad = ((y - domeTopEdge) / max(1f, VP - domeTopEdge)).coerceIn(0f, 1f)
            val cr = (tr + (br - tr) * tGrad).roundToInt().coerceIn(0, 255)
            val cg = (tg + (bg - tg) * tGrad).roundToInt().coerceIn(0, 255)
            val cb = (tb + (bb - tb) * tGrad).roundToInt().coerceIn(0, 255)
            val ro = y * VP
            for (x in 0 until VP) {
                val i = ro + x
                val dx = x - cx; val dy = y - cy
                val covDome = ((rad + 0.5f - sqrt(dx * dx + dy * dy))).coerceIn(0f, 1f) * (1f - seedSmooth[i])
                val covBm = bmSmooth[i]
                val cov = max(covDome, covBm)
                if (cov <= 0.008f) continue
                val aInt = (cov * 255f).roundToInt().coerceIn(1, 255)
                if (covBm >= covDome && y <= bmMaxY + 4) {
                    outRgba[i] = Color.argb(aInt, tr.roundToInt().coerceIn(0, 255), tg.roundToInt().coerceIn(0, 255), tb.roundToInt().coerceIn(0, 255))
                    outMono[i] = cov * 255f
                } else {
                    outRgba[i] = Color.argb(aInt, cr, cg, cb)
                    outMono[i] = cov * 220f
                }
            }
        }
        val fgBmp = Bitmap.createBitmap(outRgba, VP, VP, Bitmap.Config.ARGB_8888)
        val params = floatArrayOf(cx, cy, rad, tr, tg, tb, br, bg, bb, (bmMaxY + 4).toFloat())
        return AiAnalysis(
            fgRgba342 = fgBmp,
            monoAlpha432 = embed342Into432(outMono),
            plateTopColor = Color.rgb(251, 252, 254),
            plateBotColor = Color.rgb(246, 248, 251),
            brandColorOrNull = Color.rgb(tr.roundToInt().coerceIn(0, 255), tg.roundToInt().coerceIn(0, 255), tb.roundToInt().coerceIn(0, 255)),
            bottomBleed = true,
            isFullBleedIllustration = false,
            glyphScale = 1.0f,
            strategy = "bookmark_and_circular_dome",
            detectedClutterTags = emptyList(),
            darkOverrideFg342 = fgBmp.copy(Bitmap.Config.ARGB_8888, false),
            domeParams = params,
        )
    }

    private fun renderBookmarkAndDomeCapsuleColor(fg342: Bitmap, params: FloatArray, canvasW: Int, canvasH: Int): Bitmap {
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val cx = params[0]; val cy = params[1]; val rad = params[2]
        val tr = params[3]; val tg = params[4]; val tb = params[5]
        val br = params[6]; val bg = params[7]; val bb = params[8]
        val bmCutH = params[9].roundToInt().coerceIn(12, VP / 2)

        val sc = 240f / VP.toFloat()
        // 1. Draw bookmark anchored flush to top y=0!
        val bmCrop = Bitmap.createBitmap(fg342, 0, 0, VP, bmCutH)
        val dwBm = VP * sc; val dhBm = bmCutH * sc
        drawLanczos2Premultiplied(bmCrop, out, (canvasW - dwBm) * 0.5f, 0f, dwBm, dhBm, clampEdge = true)
        if (bmCrop !== fg342) bmCrop.recycle()

        // 2. Analytically evaluate smooth circular dome + scaled seed holes anchored at bottom y=canvasH!
        val srcPx = IntArray(VP_N)
        fg342.getPixels(srcPx, 0, VP, 0, 0, VP, VP)
        val outPx = IntArray(canvasW * canvasH)
        out.getPixels(outPx, 0, canvasW, 0, 0, canvasW, canvasH)

        val cxCap = canvasW * 0.5f + (cx - VP * 0.5f) * sc
        val cyCap = canvasH.toFloat() + (cy - VP.toFloat()) * sc
        val rCap = rad * sc
        val domeTopCap = cyCap - rCap
        val yStart = max(0, floor(domeTopCap - 2f).toInt())

        for (dy in yStart until canvasH) {
            val tGrad = ((dy - domeTopCap) / max(1f, canvasH - domeTopCap)).coerceIn(0f, 1f)
            val cr = (tr + (br - tr) * tGrad).roundToInt().coerceIn(0, 255)
            val cg = (tg + (bg - tg) * tGrad).roundToInt().coerceIn(0, 255)
            val cb = (tb + (bb - tb) * tGrad).roundToInt().coerceIn(0, 255)
            val sy = VP.toFloat() - (canvasH.toFloat() - dy) / sc
            val ro = dy * canvasW
            for (dx in 0 until canvasW) {
                val ddx = dx - cxCap; val ddy = dy - cyCap
                var cov = (rCap + 0.5f - sqrt(ddx * ddx + ddy * ddy)).coerceIn(0f, 1f)
                if (cov <= 0.008f) continue
                // Sample seed hole transparency inside interior of source 342x342 dome
                val sx = VP * 0.5f + (dx - canvasW * 0.5f) / sc
                if (sx in 16f..(VP - 17f) && sy in (bmCutH + 8f)..(VP - 6f)) {
                    val ix = sx.roundToInt().coerceIn(0, VP - 1)
                    val iy = sy.roundToInt().coerceIn(0, VP - 1)
                    val sdx = ix - cx; val sdy = iy - cy
                    if (sdx * sdx + sdy * sdy < (rad - 8f) * (rad - 8f)) {
                        val srcA = ((srcPx[iy * VP + ix] ushr 24) and 0xFF) / 255f
                        cov = min(cov, srcA)
                    }
                }
                val aInt = (cov * 255f).roundToInt().coerceIn(0, 255)
                if (aInt > ((outPx[ro + dx] ushr 24) and 0xFF)) {
                    outPx[ro + dx] = Color.argb(aInt, cr, cg, cb)
                }
            }
        }
        out.setPixels(outPx, 0, canvasW, 0, 0, canvasW, canvasH)
        return out
    }

    private fun renderBookmarkAndDomeCapsuleMono(fg342: Bitmap, params: FloatArray, canvasW: Int, canvasH: Int): Bitmap {
        val colorCap = renderBookmarkAndDomeCapsuleColor(fg342, params, canvasW, canvasH)
        val n = canvasW * canvasH
        val px = IntArray(n)
        colorCap.getPixels(px, 0, canvasW, 0, 0, canvasW, canvasH)
        colorCap.recycle()
        val bmLim = (params[9] * (240f / VP.toFloat())).roundToInt() + 2
        for (i in 0 until n) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) { px[i] = 0; continue }
            val tier = if ((i / canvasW) <= bmLim) 1.0f else 0.86f
            px[i] = Color.argb((a * tier).roundToInt().coerceIn(1, 255), 0, 0, 0)
        }
        return Bitmap.createBitmap(px, canvasW, canvasH, Bitmap.Config.ARGB_8888)
    }

    private fun renderBookmarkAndDomeSquareMono(fg342: Bitmap, params: FloatArray, canvasSize: Int, insetViewport: Boolean): Bitmap {
        val out = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val cx = params[0]; val cy = params[1]; val rad = params[2]
        val bmCutH = params[9].roundToInt().coerceIn(12, VP / 2)

        // For 240x240 ColorOS monochrome.png, [25..215] (190x190) is the visible circle; for 704x704 2x2, [0..704] is visible!
        val vpOff = if (insetViewport) 25f else 0f
        val vpSpan = if (insetViewport) 190f else canvasSize.toFloat()
        val sc = vpSpan / VP.toFloat()

        val bmCrop = Bitmap.createBitmap(fg342, 0, 0, VP, bmCutH)
        val dwBm = VP * sc; val dhBm = bmCutH * sc
        drawLanczos2Premultiplied(bmCrop, out, vpOff, vpOff, dwBm, dhBm, clampEdge = true)
        if (bmCrop !== fg342) bmCrop.recycle()

        val srcPx = IntArray(VP_N)
        fg342.getPixels(srcPx, 0, VP, 0, 0, VP, VP)
        val outPx = IntArray(canvasSize * canvasSize)
        out.getPixels(outPx, 0, canvasSize, 0, 0, canvasSize, canvasSize)

        // Extend top bookmark upward across [0..25] when insetViewport=true so circle top has zero seam
        if (insetViewport) {
            val refRow = 26.coerceAtMost(canvasSize - 1)
            for (y in 0 until refRow) System.arraycopy(outPx, refRow * canvasSize, outPx, y * canvasSize, canvasSize)
        }

        val cxOut = vpOff + cx * sc
        val cyOut = vpOff + cy * sc
        val rOut = rad * sc
        val bmLimY = (vpOff + bmCutH * sc).roundToInt() + 2

        for (dy in 0 until canvasSize) {
            val sy = (dy - vpOff) / sc
            val ro = dy * canvasSize
            for (dx in 0 until canvasSize) {
                val curA = (outPx[ro + dx] ushr 24) and 0xFF
                if (curA > 0 && dy <= bmLimY) {
                    outPx[ro + dx] = Color.argb(curA, 0, 0, 0)
                    continue
                }
                val ddx = dx - cxOut; val ddy = dy - cyOut
                var cov = (rOut + 0.5f - sqrt(ddx * ddx + ddy * ddy)).coerceIn(0f, 1f)
                if (cov <= 0.008f) continue
                val sx = (dx - vpOff) / sc
                if (sx in 14f..(VP - 15f) && sy in (bmCutH + 8f)..(VP - 6f)) {
                    val ix = sx.roundToInt().coerceIn(0, VP - 1)
                    val iy = sy.roundToInt().coerceIn(0, VP - 1)
                    val sdx = ix - cx; val sdy = iy - cy
                    if (sdx * sdx + sdy * sdy < (rad - 8f) * (rad - 8f)) {
                        val srcA = ((srcPx[iy * VP + ix] ushr 24) and 0xFF) / 255f
                        cov = min(cov, srcA)
                    }
                }
                val aInt = (cov * 220f).roundToInt().coerceIn(0, 255)
                if (aInt > curA) outPx[ro + dx] = Color.argb(aInt, 0, 0, 0)
            }
        }
        out.setPixels(outPx, 0, canvasSize, 0, 0, canvasSize, canvasSize)
        return out
    }

    /**
     * Places a split-plate emblem (#18 流利说) with splitX locked strictly to canvasW / 2 so the foreground color split
     * never drifts off the background's vertical split line, while centering vertically!
     */
    private fun renderSplitPlateAlignedColor(
        fg342: Bitmap,
        splitX: Float,
        canvasW: Int,
        canvasH: Int,
        scaleRatio: Float,
    ): Bitmap {
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val px = IntArray(VP_N)
        fg342.getPixels(px, 0, VP, 0, 0, VP, VP)
        var minX = VP; var maxX = -1; var minY = VP; var maxY = -1
        for (i in 0 until VP_N) {
            if (((px[i] ushr 24) and 0xFF) >= 20) {
                val x = i % VP; val y = i / VP
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return out
        val halfSpanX = max(splitX - minX, maxX - splitX).coerceAtLeast(1f)
        val spanY = (maxY - minY + 1).toFloat().coerceAtLeast(1f)
        val centerY = (minY + maxY) * 0.5f
        val boxRef = min(canvasW, canvasH) * scaleRatio.coerceIn(0.45f, 0.86f)
        val sc = min(boxRef / max(2f * halfSpanX, spanY), min((canvasW * 0.44f) / halfSpanX, (canvasH * 0.44f) / (spanY * 0.5f)))
        val dw = VP * sc; val dh = VP * sc
        val left = canvasW * 0.5f - splitX * sc
        val top = canvasH * 0.5f - centerY * sc
        drawLanczos2Premultiplied(fg342, out, left, top, dw, dh, clampEdge = false)
        return out
    }

    private fun renderSplitPlateAlignedMono(
        fg342: Bitmap,
        splitX: Float,
        canvasW: Int,
        canvasH: Int,
        monoScale: Float,
        inset190: Boolean,
    ): Bitmap {
        val effRatio = (if (inset190) 0.50f else 0.62f) * monoScale.coerceIn(0.75f, 1.25f)
        val aligned = renderSplitPlateAlignedColor(fg342, splitX, canvasW, canvasH, effRatio)
        val n = canvasW * canvasH
        val px = IntArray(n)
        aligned.getPixels(px, 0, canvasW, 0, 0, canvasW, canvasH)
        aligned.recycle()
        val halfW = canvasW / 2
        for (i in 0 until n) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) { px[i] = 0; continue }
            val tier = if ((i % canvasW) < halfW) 1.0f else 0.72f
            px[i] = Color.argb((a * tier).roundToInt().coerceIn(1, 255), 0, 0, 0)
        }
        return Bitmap.createBitmap(px, canvasW, canvasH, Bitmap.Config.ARGB_8888)
    }

    private fun renderHorizSplitPlateAlignedColor(
        fg342: Bitmap,
        splitY: Float,
        canvasW: Int,
        canvasH: Int,
        scaleRatio: Float,
    ): Bitmap {
        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val px = IntArray(VP_N)
        fg342.getPixels(px, 0, VP, 0, 0, VP, VP)
        var minX = VP; var maxX = -1; var minY = VP; var maxY = -1
        for (i in 0 until VP_N) {
            if (((px[i] ushr 24) and 0xFF) >= 20) {
                val x = i % VP; val y = i / VP
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return out
        val spanX = (maxX - minX + 1).toFloat().coerceAtLeast(1f)
        val halfSpanY = max(splitY - minY, maxY - splitY).coerceAtLeast(1f)
        val centerX = (minX + maxX) * 0.5f
        val boxRef = min(canvasW, canvasH) * scaleRatio.coerceIn(0.45f, 0.86f)
        val sc = min(boxRef / max(spanX, 2f * halfSpanY), min((canvasW * 0.44f) / (spanX * 0.5f), (canvasH * 0.44f) / halfSpanY))
        val dw = VP * sc; val dh = VP * sc
        val left = canvasW * 0.5f - centerX * sc
        val top = canvasH * 0.5f - splitY * sc
        drawLanczos2Premultiplied(fg342, out, left, top, dw, dh, clampEdge = false)
        return out
    }

    private fun renderHorizSplitPlateAlignedMono(
        fg342: Bitmap,
        splitY: Float,
        canvasW: Int,
        canvasH: Int,
        monoScale: Float,
        inset190: Boolean,
    ): Bitmap {
        val effRatio = (if (inset190) 0.50f else 0.62f) * monoScale.coerceIn(0.75f, 1.25f)
        val aligned = renderHorizSplitPlateAlignedColor(fg342, splitY, canvasW, canvasH, effRatio)
        val n = canvasW * canvasH
        val px = IntArray(n)
        aligned.getPixels(px, 0, canvasW, 0, 0, canvasW, canvasH)
        aligned.recycle()
        val halfH = canvasH / 2
        for (i in 0 until n) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) { px[i] = 0; continue }
            val tier = if ((i / canvasW) < halfH) 1.0f else 0.76f
            px[i] = Color.argb((a * tier).roundToInt().coerceIn(1, 255), 0, 0, 0)
        }
        return Bitmap.createBitmap(px, canvasW, canvasH, Bitmap.Config.ARGB_8888)
    }

    private fun cleanAdaptiveForegroundShadowsAndHalos(px: IntArray): Boolean {
        val coreMask = BooleanArray(VP_N)
        val opLums = ArrayList<Float>(1024)
        var coreCount = 0
        for (i in 0 until VP_N) {
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a >= 190) {
                coreMask[i] = true
                coreCount++
                if ((coreCount and 1) == 1) {
                    opLums.add(0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c))
                }
            }
        }
        if (opLums.size < 25 || coreCount > (VP_N * 0.72f).toInt()) return false

        val medOpLum = medianFloat(opLums)
        val coreNear1 = dilate(coreMask, VP, VP, 1)
        val coreNear2 = dilate(coreNear1, VP, VP, 1)

        // 1. Strip baked Material / Image Asset Studio cast, drop & ambient shadows outside the 1px AA ring
        if (medOpLum > 175f) {
            val darkShadowCeil = medOpLum - 52f
            val ambientCeil = medOpLum - 14f
            for (i in 0 until VP_N) {
                if (coreNear1[i]) continue
                val c = px[i]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue
                val l = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                if ((a <= 116 && l < darkShadowCeil) ||
                    (a <= 140 && l < 64f) ||
                    (a <= 68 && l < ambientCeil)
                ) {
                    px[i] = 0
                }
            }
        } else {
            val darkCastCeil = min(56f, medOpLum - 34f)
            if (darkCastCeil > 8f) {
                for (i in 0 until VP_N) {
                    if (coreNear1[i]) continue
                    val c = px[i]
                    val a = (c ushr 24) and 0xFF
                    if (a in 1..96) {
                        val l = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
                        if (l < darkCastCeil) px[i] = 0
                    }
                }
            }
        }

        // 2. Mathematically unmix dark contact-shadow contamination & sloppy white-plate rim halos inside the 1-2px AA ring
        for (i in 0 until VP_N) {
            if (coreMask[i] || !coreNear2[i]) continue
            val c = px[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue

            val y = i / VP
            val x = i % VP
            var bestDistSq = 99
            var nearC = 0
            var minCoreLum = 999f
            var maxCoreLum = -1f
            for (dy in -2..2) {
                val ny = y + dy
                if (ny !in 0 until VP) continue
                val ro = ny * VP
                for (dx in -2..2) {
                    val nx = x + dx
                    if (nx !in 0 until VP) continue
                    val ni = ro + nx
                    if (!coreMask[ni]) continue
                    val cc = px[ni]
                    val cl = 0.299f * Color.red(cc) + 0.587f * Color.green(cc) + 0.114f * Color.blue(cc)
                    if (cl < minCoreLum) minCoreLum = cl
                    if (cl > maxCoreLum) maxCoreLum = cl
                    val dsq = dx * dx + dy * dy
                    if (dsq < bestDistSq) {
                        bestDistSq = dsq
                        nearC = cc
                    }
                }
            }
            if (bestDistSq > 8) continue

            val nearR = Color.red(nearC)
            val nearG = Color.green(nearC)
            val nearB = Color.blue(nearC)
            val nearLum = 0.299f * nearR + 0.587f * nearG + 0.114f * nearB
            val pxLum = 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)

            if (minCoreLum >= 175f && pxLum < nearLum - 18f) {
                if (!coreNear1[i]) {
                    px[i] = 0
                } else {
                    val shadowFloor = min(pxLum, 36f)
                    val cov = ((a / 255f) * ((pxLum - shadowFloor) / max(24f, nearLum - shadowFloor))).coerceIn(0f, a / 255f)
                    val cleanA = (cov * 255f).roundToInt()
                    px[i] = if (cleanA >= 10) Color.argb(cleanA, nearR, nearG, nearB) else 0
                }
            } else if (maxCoreLum <= 192f && pxLum > nearLum + 22f) {
                val tFg = ((255f - pxLum) / max(24f, 255f - nearLum)).coerceIn(0f, 1f)
                if (!coreNear1[i] && tFg < 0.35f) {
                    px[i] = 0
                } else {
                    val cleanA = (a * tFg).roundToInt()
                    px[i] = if (cleanA >= 10) Color.argb(cleanA, nearR, nearG, nearB) else 0
                }
            }
        }
        return medOpLum > 175f
    }

    private fun pruneLowAlphaDetachedFgWisps(mask: BooleanArray, px: IntArray): BooleanArray {
        val (lbl, num, counts) = labelComponents(mask, VP, VP)
        if (num <= 1) return mask
        val maxAlpha = IntArray(num + 1)
        var mainCid = 1
        for (c in 2..num) {
            if (counts[c] > counts[mainCid]) mainCid = c
        }
        for (i in 0 until VP_N) {
            val cid = lbl[i]
            if (cid > 0) {
                val a = (px[i] ushr 24) and 0xFF
                if (a > maxAlpha[cid]) maxAlpha[cid] = a
            }
        }
        if (maxAlpha[mainCid] < 190) return mask
        val maxWispArea = (counts[mainCid] * 0.35f).toInt()
        val drop = BooleanArray(num + 1)
        var anyDropped = false
        for (cid in 1..num) {
            if (cid != mainCid && maxAlpha[cid] < 108 && counts[cid] <= maxWispArea) {
                drop[cid] = true
                anyDropped = true
            }
        }
        if (!anyDropped) return mask
        val out = BooleanArray(VP_N)
        for (i in 0 until VP_N) {
            val cid = lbl[i]
            if (cid > 0) {
                if (drop[cid]) {
                    px[i] = 0
                } else {
                    out[i] = true
                }
            }
        }
        return out
    }

    private fun interp1D(x: Float, xs: FloatArray, ys: FloatArray): Float {
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()
        for (i in 0 until xs.size - 1) {
            if (x in xs[i]..xs[i + 1]) {
                val t = (x - xs[i]) / max(1e-5f, xs[i + 1] - xs[i])
                return ys[i] + (ys[i + 1] - ys[i]) * t
            }
        }
        return ys.last()
    }
}
