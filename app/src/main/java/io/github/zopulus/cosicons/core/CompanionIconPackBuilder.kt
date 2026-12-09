package io.github.zopulus.cosicons.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.PathParser
import com.android.apksig.ApkSigner
import com.android.apksig.KeyConfig
import io.github.zopulus.cosicons.R
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

enum class WorkMode(val title: String) {
    NORMAL("普通模式"),
    ROOT("ROOT 模式"),
}

/**
 * Exact three-tier corner curvature presets from ColorOS 17 `UXDesign` (`UxInteractView.g1` 3-stop
 * `圆角` slider) and `oplus-framework-res.apk` (`150×150` reference viewport):
 * - Stop 0: `icon_mask_theme_rectangle` (`0x0c0400cf`, default G2 rounded rectangle)
 * - Stop 1: `icon_mask_shape_hyperelliptical` (`0x0c040243`, `0x0124` hyperellipse)
 * - Stop 2: `icon_mask_shape_circle` (`0x0c0400d4`, `75/150` circle)
 */
enum class IconPackCornerPreset(
    val title: String,
    val svgPath150: String,
) {
    ROUNDED_RECT(
        title = "圆角矩形",
        svgPath150 = "M0,53.33C0,34.66 0,25.33 3.63,18.2C6.83,11.93 11.93,6.83 18.2,3.63C25.33,0 34.66,0 53.33,0H96.67C115.33,0 124.67,0 131.8,3.63C138.07,6.83 143.17,11.93 146.37,18.2C150,25.33 150,34.66 150,53.33V96.67C150,115.33 150,124.67 146.37,131.8C143.17,138.07 138.07,143.17 131.8,146.37C124.67,150 115.33,150 96.67,150H53.33C34.66,150 25.33,150 18.2,146.37C11.93,143.17 6.83,138.07 3.63,131.8C0,124.67 0,115.33 0,96.67V53.33Z",
    ),
    HYPERELLIPSE(
        title = "超椭圆",
        svgPath150 = "M16.9922 17.2613C31.4509 2.80251 51.2376 0.260743 74.9999 0.260742C99.9342 0.260741 119.097 3.4022 133.008 17.2621C146.894 31.0978 150 50.6589 150 75.2607C150 99.8625 146.687 119.598 133.008 133.278C119.328 146.957 98.4299 150.261 74.9999 150.261C51.57 150.261 31.8435 148.129 16.9922 133.278C2.14088 118.426 0 97.8511 0 75.2607C0 52.6702 2.53342 31.72 16.9922 17.2613Z",
    ),
    CIRCLE(
        title = "圆形",
        svgPath150 = "M75,0 C116.421356,0 150,33.5786438 150,75 C150,116.421356 116.421356,150 75,150 C33.5786438,150 0,116.421356 0,75 C0,33.5786438 33.5786438,0 75,0 Z",
    );

    fun createScaledMaskPath(targetSizePx: Float): Path {
        val raw = runCatching { PathParser.createPathFromPathData(svgPath150) }.getOrNull()
            ?: Path().apply { addOval(0f, 0f, 150f, 150f, Path.Direction.CW) }
        val bounds = RectF()
        raw.computeBounds(bounds, true)
        val out = Path()
        val matrix = Matrix()
        if (bounds.width() > 1f && bounds.height() > 1f) {
            matrix.postTranslate(-bounds.left, -bounds.top)
            matrix.postScale(targetSizePx / bounds.width(), targetSizePx / bounds.height())
        } else {
            matrix.setScale(targetSizePx / 150f, targetSizePx / 150f)
        }
        raw.transform(matrix, out)
        return out
    }

    companion object {
        fun fromStoredName(raw: String?): IconPackCornerPreset = when (raw) {
            "ROUNDED_RECT", "SQUIRCLE", "SQUARE" -> ROUNDED_RECT
            "HYPERELLIPSE" -> HYPERELLIPSE
            "CIRCLE" -> CIRCLE
            else -> ROUNDED_RECT
        }
    }
}

enum class IconPackStyle(
    val title: String,
    val summary: String,
    val appFilterTag: String,
) {
    DARK(
        title = "暗色图标",
        summary = "使用暗色风格图标",
        appFilterTag = "DARK",
    ),
    ART_PLUS(
        title = "ART+ 图标",
        summary = "使用 ART+ 风格图标",
        appFilterTag = "ART_PLUS",
    ),
    MONET(
        title = "莫奈取色",
        summary = "随系统壁纸动态取色",
        appFilterTag = "MONET",
    );

    val isMonet: Boolean get() = this == MONET

    val targetMode: IconTargetMode
        get() = when (this) {
            DARK -> IconTargetMode.DARK
            ART_PLUS -> IconTargetMode.ART_PLUS
            MONET -> IconTargetMode.MONET
        }

    companion object {
        fun fromTargetMode(mode: IconTargetMode): IconPackStyle = when (mode) {
            IconTargetMode.DARK -> DARK
            IconTargetMode.ART_PLUS -> ART_PLUS
            IconTargetMode.MONET -> MONET
        }

        fun fromStoredName(raw: String?, legacyUseMonet: Boolean = false): IconPackStyle = when (raw) {
            "MONET" -> MONET
            "ART_PLUS", "ART_ONLY" -> ART_PLUS
            "DARK", "DARK_ONLY", "DAY_NIGHT" -> DARK
            else -> if (legacyUseMonet) MONET else DARK
        }
    }
}

@Immutable
data class InstalledPackStatus(
    val packStyle: IconPackStyle = IconPackStyle.DARK,
    val cornerPreset: IconPackCornerPreset? = null,
    val packages: Set<String> = emptySet(),
    val darkPackages: Set<String> = emptySet(),
    val artPlusPackages: Set<String> = emptySet(),
    val monetPackages: Set<String> = emptySet(),
) {
    fun adaptedPackagesFor(mode: IconTargetMode): Set<String> = when (mode) {
        IconTargetMode.DARK -> if (packStyle == IconPackStyle.DARK) darkPackages else emptySet()
        IconTargetMode.ART_PLUS -> if (packStyle == IconPackStyle.ART_PLUS) artPlusPackages else emptySet()
        IconTargetMode.MONET -> if (packStyle == IconPackStyle.MONET) monetPackages else emptySet()
    }
}

data class NormalPackImportSummary(
    val appCount: Int,
    val restoredPackStyle: IconPackStyle? = null,
    val restoredCornerPreset: IconPackCornerPreset? = null,
    val importedDark: Boolean = false,
    val importedArt: Boolean = false,
    val importedMonet: Boolean = false,
    val legacyDisallowMonet: Boolean = false,
) {
    fun resolveEffectivePackStyle(currentStyle: IconPackStyle): IconPackStyle {
        restoredPackStyle?.let { return it }
        val currentAllowed = !(legacyDisallowMonet && currentStyle == IconPackStyle.MONET)
        val currentImported = currentAllowed && when (currentStyle) {
            IconPackStyle.DARK -> importedDark
            IconPackStyle.ART_PLUS -> importedArt
            IconPackStyle.MONET -> importedMonet
        }
        return when {
            currentImported -> currentStyle
            importedDark -> IconPackStyle.DARK
            importedArt -> IconPackStyle.ART_PLUS
            importedMonet -> IconPackStyle.MONET
            else -> currentStyle
        }
    }
}

internal data class AppFilterItemEntry(
    val component: String,
    val drawableName: String,
    val modesTag: String = "",
)

/**
 * Standalone Companion Icon Pack engine generating a lightweight, code-less (`android:hasCode="false"`)
 * companion icon pack APK ([COMPANION_PACK_PACKAGE]) directly on-device and signing it with a
 * device-local RSA-2048 keypair (`filesDir/companion_pack_signer`), ensuring the main app's
 * release signing private key is never embedded in the distributed APK.
 *
 * Supports three independent styles ([IconPackStyle.DARK], [IconPackStyle.ART_PLUS], [IconPackStyle.MONET])
 * plus global shape masking ([IconPackCornerPreset]).
 */
object CompanionIconPackBuilder {

    const val COMPANION_PACK_PACKAGE = "io.github.zopulus.cosicons.pack"
    private const val COMPANION_PACK_LABEL = "ColorOS 图标工坊"
    private const val COMPANION_APK_FILE_NAME = "CosIcons_CompanionPack.apk"
    private const val APPFILTER_ENTRY_PATH = "res/xml/appfilter.xml"
    private const val PACK_LOGO_DRAWABLE = "ic_pack_logo"
    private const val RES_ID_PACK_LOGO = 0x7f010000
    private const val RES_ID_APPFILTER_XML = 0x7f020000

    private const val ICON_SIZE_PX = 240

    @Volatile
    internal var testLastApkUpdateMsOverride: Long? = null
    internal val testPackDirScanCount = java.util.concurrent.atomic.AtomicInteger(0)
    private val signerLock = Any()
    private const val ZIPALIGN_EXTRA_HEADER_ID = 0xD935
    // Must be >= 1980-01-02 in all timezones so OpenJDK/ART ZipEntry.setTime() uses pure 32-bit DOS time
    // instead of injecting a 9-byte 0x5455 Extended Timestamp extra header that shifts alignment.
    private const val DOS_SAFE_TIMESTAMP_MS = 347_155_200_000L // 1981-01-01T00:00:00Z
    private const val DYNAMIC_DRAWABLE_PREFIX = "ic_pack_u"
    private const val GLOBAL_SHAPE_MASK_DRAWABLE = "ic_pack_umask"
    private const val GLOBAL_SHAPE_SCALE_FACTOR = "1.04"
    private const val SELF_PLACEHOLDER_DRAWABLE = "ic_pack_self"
    private const val SPEC_PUBLIC = 0x40000000
    private const val SPEC_PUBLIC_UI_MODE = 0x40000200 // SPEC_PUBLIC (0x40000000) | ActivityInfo.CONFIG_UI_MODE (0x0200)

    private fun packStageRoot(context: Context): File =
        File(context.filesDir, "iconpack_stage").apply { mkdirs() }

    private fun installedBaselineRoot(context: Context): File =
        File(context.filesDir, "iconpack_installed_baseline")

    private fun packSignerDir(context: Context): File =
        File(context.filesDir, "companion_pack_signer").apply { mkdirs() }

    fun isCompanionPackInstalled(context: Context): Boolean =
        runCatching {
            context.packageManager.getPackageInfo(COMPANION_PACK_PACKAGE, 0)
            true
        }.getOrDefault(false)

    private fun resolveLastApkUpdateMs(context: Context): Long =
        testLastApkUpdateMsOverride ?: runCatching {
            context.packageManager.getPackageInfo(COMPANION_PACK_PACKAGE, 0).lastUpdateTime
        }.getOrDefault(0L)

    private fun resolveNextCompanionVersionCode(context: Context): Int {
        val cur = runCatching {
            context.packageManager.getPackageInfo(COMPANION_PACK_PACKAGE, 0).longVersionCode.toInt()
        }.getOrDefault(0)
        return (cur + 1).coerceAtLeast(1)
    }

    private fun modeDir(context: Context, mode: IconTargetMode): File =
        File(packStageRoot(context), mode.name.lowercase()).apply { mkdirs() }

    fun scanPackStage(context: Context): StagedByMode {
        fun scanMode(mode: IconTargetMode): Set<String> {
            testPackDirScanCount.incrementAndGet()
            val dir = File(packStageRoot(context), mode.name.lowercase())
            if (!dir.isDirectory) return emptySet()
            val out = HashSet<String>()
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.extension == "png") {
                    out.add(f.nameWithoutExtension)
                }
            }
            return out
        }
        return StagedByMode(
            dark = scanMode(IconTargetMode.DARK),
            artPlus = scanMode(IconTargetMode.ART_PLUS),
            monet = scanMode(IconTargetMode.MONET),
        )
    }

    /**
     * Returns packages in [packStageRoot] that were newly added or modified AFTER the currently
     * installed APK's [android.content.pm.PackageInfo.lastUpdateTime], or are not yet present in
     * [installed] for that mode.
     */
    fun scanPendingPackStage(
        context: Context,
        installed: InstalledPackStatus = queryInstalledPackStatus(context),
    ): StagedByMode {
        val lastApkUpdateMs = resolveLastApkUpdateMs(context)

        fun scanPendingFor(mode: IconTargetMode): Set<String> {
            testPackDirScanCount.incrementAndGet()
            val dir = File(packStageRoot(context), mode.name.lowercase())
            if (!dir.isDirectory) return emptySet()
            val installedForMode = installed.adaptedPackagesFor(mode)
            val out = HashSet<String>()
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.extension == "png") {
                    val pkg = f.nameWithoutExtension
                    val modifiedAfterInstall = lastApkUpdateMs > 0L && f.lastModified() > lastApkUpdateMs
                    if (!installedForMode.contains(pkg) || modifiedAfterInstall) {
                        out.add(pkg)
                    }
                }
            }
            return out
        }

        return StagedByMode(
            dark = scanPendingFor(IconTargetMode.DARK),
            artPlus = scanPendingFor(IconTargetMode.ART_PLUS),
            monet = scanPendingFor(IconTargetMode.MONET),
        )
    }

    fun loadPackStageMeta(context: Context, pkg: String): StagedPkgMeta {
        val metaFile = File(File(packStageRoot(context), "_meta"), "$pkg.properties")
        if (!metaFile.isFile) return StagedPkgMeta()
        return runCatching {
            val props = Properties()
            metaFile.inputStream().use { props.load(it) }
            StagedPkgMeta(
                darkRatio = props.getProperty("dark_ratio")?.toFloatOrNull(),
                darkTintWhite = props.getProperty("dark_tint_white")?.toBooleanStrictOrNull(),
                artRatio = props.getProperty("art_ratio")?.toFloatOrNull(),
                monetRatio = props.getProperty("monet_ratio")?.toFloatOrNull(),
            )
        }.getOrDefault(StagedPkgMeta())
    }

    fun savePackStageMeta(
        context: Context,
        pkg: String,
        mode: IconTargetMode,
        safeRatio: Float?,
        brandTintWhite: Boolean?,
    ) {
        val dir = File(packStageRoot(context), "_meta").apply { mkdirs() }
        val metaFile = File(dir, "$pkg.properties")
        val props = Properties()
        if (metaFile.isFile) {
            runCatching { metaFile.inputStream().use { props.load(it) } }
        }
        when (mode) {
            IconTargetMode.DARK -> {
                if (safeRatio != null) props.setProperty("dark_ratio", safeRatio.toString())
                if (brandTintWhite != null) {
                    props.setProperty("dark_tint_white", brandTintWhite.toString())
                }
            }
            IconTargetMode.ART_PLUS -> {
                if (safeRatio != null) props.setProperty("art_ratio", safeRatio.toString())
            }
            IconTargetMode.MONET -> {
                if (safeRatio != null) props.setProperty("monet_ratio", safeRatio.toString())
            }
        }
        runCatching {
            FileOutputStream(metaFile).use { props.store(it, null) }
        }
    }

    fun saveBundleToPackStage(
        context: Context,
        pkg: String,
        bundle: GeneratedStudioBundle,
        mode: IconTargetMode,
    ) {
        val targetFile = File(modeDir(context, mode), "$pkg.png")
        val lastApkUpdateMs = resolveLastApkUpdateMs(context)
        if (targetFile.isFile && lastApkUpdateMs > 0L && targetFile.lastModified() <= lastApkUpdateMs) {
            val baseDir = File(installedBaselineRoot(context), mode.name.lowercase()).apply { mkdirs() }
            val baseFile = File(baseDir, "$pkg.png")
            if (!baseFile.isFile || baseFile.lastModified() < targetFile.lastModified()) {
                runCatching {
                    targetFile.copyTo(baseFile, overwrite = true)
                    baseFile.setLastModified(targetFile.lastModified())
                }
            }
        }
        when (mode) {
            IconTargetMode.DARK -> writePng(bundle.darkPack240, targetFile)
            IconTargetMode.ART_PLUS -> writePng(bundle.artPreview240, targetFile)
            IconTargetMode.MONET -> {
                // Store 240x240 transparent monochrome alpha mask so both Light and Dark Monet
                // variants are rendered dynamically when building the icon pack.
                val monoMask240 = if (bundle.monoViewport190.width == ICON_SIZE_PX && bundle.monoViewport190.height == ICON_SIZE_PX) {
                    bundle.monoViewport190
                } else {
                    Bitmap.createScaledBitmap(bundle.monoViewport190, ICON_SIZE_PX, ICON_SIZE_PX, true)
                }
                try {
                    writePng(monoMask240, targetFile)
                } finally {
                    if (monoMask240 !== bundle.monoViewport190) monoMask240.recycle()
                }
            }
        }
    }

    private fun stripMetaKeysForMode(metaFile: File, mode: IconTargetMode) {
        if (!metaFile.isFile) return
        runCatching {
            val props = Properties()
            metaFile.inputStream().use { props.load(it) }
            when (mode) {
                IconTargetMode.DARK -> {
                    props.remove("dark_ratio")
                    props.remove("dark_tint_white")
                    props.remove("dark_custom")
                }
                IconTargetMode.ART_PLUS -> {
                    props.remove("art_ratio")
                    props.remove("art_custom")
                }
                IconTargetMode.MONET -> {
                    props.remove("monet_ratio")
                    props.remove("monet_custom")
                }
            }
            if (props.isEmpty) {
                metaFile.delete()
            } else {
                FileOutputStream(metaFile).use { props.store(it, null) }
            }
        }
    }

    fun removePackStagedPackages(
        context: Context,
        packages: Collection<String>,
        mode: IconTargetMode? = null,
    ) {
        val stageRoot = packStageRoot(context)
        val metaDir = File(stageRoot, "_meta")
        val modes = if (mode != null) listOf(mode) else IconTargetMode.entries
        for (m in modes) {
            val d = File(stageRoot, m.name.lowercase())
            if (!d.isDirectory) continue
            for (pkg in packages) {
                File(d, "$pkg.png").delete()
            }
        }
        if (metaDir.isDirectory) {
            for (pkg in packages) {
                val mf = File(metaDir, "$pkg.properties")
                if (mode == null) {
                    mf.delete()
                } else {
                    stripMetaKeysForMode(mf, mode)
                }
            }
        }
    }

    fun clearPackStage(context: Context, mode: IconTargetMode? = null) {
        if (mode == null) {
            packStageRoot(context).deleteRecursively()
            packStageRoot(context).mkdirs()
            installedBaselineRoot(context).deleteRecursively()
        } else {
            val d = modeDir(context, mode)
            d.deleteRecursively()
            d.mkdirs()
            File(installedBaselineRoot(context), mode.name.lowercase()).deleteRecursively()
            File(packStageRoot(context), "_meta").listFiles()
                ?.filter { it.isFile && it.extension == "properties" }
                ?.forEach { stripMetaKeysForMode(it, mode) }
        }
    }

    /**
     * Discards pending (uninstalled or modified-after-install) changes in [mode] (or across all modes
     * when [mode] is `null`), deleting uninstalled staged entries while restoring already-installed
     * modified entries back to their installed baseline without touching other styles' staging.
     */
    fun discardPendingPackChanges(
        context: Context,
        installed: InstalledPackStatus = queryInstalledPackStatus(context),
        mode: IconTargetMode? = null,
    ) {
        val pending = scanPendingPackStage(context, installed)
        val lastApkUpdateMs = resolveLastApkUpdateMs(context)
        val modes = if (mode != null) listOf(mode) else IconTargetMode.entries
        for (m in modes) {
            val pendingForM = pending.forMode(m)
            if (pendingForM.isEmpty()) continue
            val installedForM = installed.adaptedPackagesFor(m)
            val uninstalledToRemove = pendingForM - installedForM
            if (uninstalledToRemove.isNotEmpty()) {
                removePackStagedPackages(context, uninstalledToRemove, m)
            }
            val modifiedInstalled = pendingForM.intersect(installedForM)
            if (modifiedInstalled.isNotEmpty()) {
                val baseDir = File(installedBaselineRoot(context), m.name.lowercase())
                val stageDir = modeDir(context, m)
                val needApkHydration = HashSet<String>()
                for (pkg in modifiedInstalled) {
                    val baseFile = File(baseDir, "$pkg.png")
                    val stageFile = File(stageDir, "$pkg.png")
                    if (baseFile.isFile && baseFile.length() > 0L &&
                        (lastApkUpdateMs <= 0L || baseFile.lastModified() <= lastApkUpdateMs)
                    ) {
                        baseFile.copyTo(stageFile, overwrite = true)
                        if (lastApkUpdateMs > 0L) {
                            runCatching { stageFile.setLastModified(lastApkUpdateMs) }
                        }
                        baseFile.delete()
                    } else {
                        stageFile.delete()
                        stripMetaKeysForMode(File(File(packStageRoot(context), "_meta"), "$pkg.properties"), m)
                        needApkHydration.add(pkg)
                    }
                }
                if (needApkHydration.isNotEmpty()) {
                    recoverInstalledApkDrawablesToTemp(
                        context = context,
                        installed = installed,
                        targetPkgs = needApkHydration,
                        fallbackDir = packStageRoot(context),
                        outAllPkgs = HashSet(),
                    )
                }
            }
        }
    }

    internal fun extractMonetAlphaMask240(rawMonetBmp: Bitmap): Bitmap {
        val scaledSrc = if (rawMonetBmp.width == ICON_SIZE_PX && rawMonetBmp.height == ICON_SIZE_PX) {
            rawMonetBmp
        } else {
            Bitmap.createScaledBitmap(rawMonetBmp, ICON_SIZE_PX, ICON_SIZE_PX, true)
        }
        val w = scaledSrc.width
        val h = scaledSrc.height
        val cornerAlphaMin = minOf(
            (scaledSrc.getPixel(0, 0) ushr 24) and 0xFF,
            (scaledSrc.getPixel(w - 1, 0) ushr 24) and 0xFF,
            (scaledSrc.getPixel(0, h - 1) ushr 24) and 0xFF,
            (scaledSrc.getPixel(w - 1, h - 1) ushr 24) and 0xFF,
        )
        if (cornerAlphaMin < 250) {
            return scaledSrc
        }
        // Legacy compatibility: extract clean alpha mask from previously baked opaque Monet PNG
        val px = IntArray(w * h)
        scaledSrc.getPixels(px, 0, w, 0, 0, w, h)
        val c0 = px[0]
        val bgR = (c0 ushr 16) and 0xFF
        val bgG = (c0 ushr 8) and 0xFF
        val bgB = c0 and 0xFF
        var maxDist = 1f
        val dists = FloatArray(px.size)
        for (i in px.indices) {
            val p = px[i]
            val dr = ((p ushr 16) and 0xFF) - bgR
            val dg = ((p ushr 8) and 0xFF) - bgG
            val db = (p and 0xFF) - bgB
            val d = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
            dists[i] = d
            if (d > maxDist) maxDist = d
        }
        for (i in px.indices) {
            val a = ((dists[i] / maxDist) * 255f).roundToInt().coerceIn(0, 255)
            px[i] = (a shl 24) or 0x00FFFFFF
        }
        if (scaledSrc !== rawMonetBmp) scaledSrc.recycle()
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun bakeMonetVariant240(
        alphaMaskBmp: Bitmap,
        bgColor: Int,
        fgColor: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bgColor)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(alphaMaskBmp, 0f, 0f, paint)
        return out
    }

    private fun writePng(bmp: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).buffered().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    /**
     * Reads the active icon pack state from the installed standalone companion package
     * ([COMPANION_PACK_PACKAGE]). Returns an empty [InstalledPackStatus] when not installed.
     */
    fun queryInstalledPackStatus(context: Context): InstalledPackStatus {
        val pm = context.packageManager
        return runCatching {
            val packRes = pm.getResourcesForApplication(COMPANION_PACK_PACKAGE)
            val appFilterId = packRes.getIdentifier("appfilter", "xml", COMPANION_PACK_PACKAGE)
            if (appFilterId == 0) return InstalledPackStatus()
            val hidePhoneMgrTarget = PureIconScanner.isPhoneManagerTargetHiddenBehindShell(pm)
            val allPkgs = HashSet<String>()
            val darkPkgs = HashSet<String>()
            val artPkgs = HashSet<String>()
            val monetPkgs = HashSet<String>()
            var detectedStyle = IconPackStyle.DARK
            var detectedCorner: IconPackCornerPreset? = null
            packRes.getXml(appFilterId).use { parser ->
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "resources" -> {
                                val styleAttr = parser.getAttributeValue(null, "cosicons_style")
                                    ?: parser.getAttributeValue(null, "cosicons_mode")
                                detectedStyle = if (styleAttr == "INITIAL") {
                                    IconPackStyle.DARK
                                } else {
                                    IconPackStyle.fromStoredName(styleAttr)
                                }
                                if (styleAttr != "INITIAL") {
                                    parser.getAttributeValue(null, "cosicons_corner")?.let { c ->
                                        detectedCorner = IconPackCornerPreset.fromStoredName(c)
                                    }
                                }
                            }
                            "item" -> {
                                val refName = parser.getAttributeValue(null, "drawable").orEmpty()
                                val comp = parser.getAttributeValue(null, "component").orEmpty()
                                val modesAttr = parser.getAttributeValue(null, "modes").orEmpty()
                                if (refName.isNotEmpty() &&
                                    refName != SELF_PLACEHOLDER_DRAWABLE &&
                                    comp.startsWith("ComponentInfo{") && comp.endsWith("}")
                                ) {
                                    val inner = comp.substring(14, comp.length - 1)
                                    val rawPkg = inner.substringBefore('/')
                                    val pkg = if (hidePhoneMgrTarget && rawPkg == PureIconScanner.PKG_PHONE_MANAGER_TARGET) {
                                        PureIconScanner.PKG_PHONE_MANAGER_SHELL
                                    } else {
                                        rawPkg
                                    }
                                    if (RootDeployer.isUserIconPackage(pkg, context.packageName)) {
                                        allPkgs.add(pkg)
                                        if (modesAttr.isEmpty()) {
                                            when (detectedStyle) {
                                                IconPackStyle.MONET -> monetPkgs.add(pkg)
                                                IconPackStyle.DARK -> darkPkgs.add(pkg)
                                                IconPackStyle.ART_PLUS -> artPkgs.add(pkg)
                                            }
                                        } else {
                                            if (modesAttr.contains("DARK")) darkPkgs.add(pkg)
                                            if (modesAttr.contains("ART_PLUS")) artPkgs.add(pkg)
                                            if (modesAttr.contains("MONET")) monetPkgs.add(pkg)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
            InstalledPackStatus(
                packStyle = detectedStyle,
                cornerPreset = detectedCorner,
                packages = allPkgs,
                darkPackages = darkPkgs,
                artPlusPackages = artPkgs,
                monetPackages = monetPkgs,
            )
        }.getOrElse {
            InstalledPackStatus()
        }
    }

    /**
     * Builds a signed standalone companion icon pack APK ([COMPANION_PACK_PACKAGE])
     * for the chosen Normal Mode [IconPackStyle] (`DARK`, `ART_PLUS`, or `MONET`) and [cornerPreset].
     */
    fun buildSignedIconPackApk(
        context: Context,
        packStyle: IconPackStyle,
        cornerPreset: IconPackCornerPreset,
        overrideStyleTag: String? = null,
        hydrateMissingFromInstalled: Boolean = true,
    ): Result<File> = runCatching {
        val useMonet = packStyle.isMonet

        if (hydrateMissingFromInstalled && overrideStyleTag != "INITIAL") {
            val installed = queryInstalledPackStatus(context)
            if (installed.packages.isNotEmpty() && installed.packStyle == packStyle) {
                val stagedNow = scanPackStage(context)
                val missing = when (packStyle) {
                    IconPackStyle.MONET -> installed.monetPackages - stagedNow.monet
                    IconPackStyle.DARK -> installed.darkPackages - stagedNow.dark
                    IconPackStyle.ART_PLUS -> installed.artPlusPackages - stagedNow.artPlus
                }
                if (missing.isNotEmpty()) {
                    recoverInstalledApkDrawablesToTemp(
                        context = context,
                        installed = installed,
                        targetPkgs = missing,
                        fallbackDir = packStageRoot(context),
                        outAllPkgs = HashSet(),
                    )
                }
            }
        }

        val pm = context.packageManager
        val drawableNames = ArrayList<String>()
        val lightPaths = ArrayList<String>()
        val lightPayloads = ArrayList<ByteArray>()
        val nightPaths = ArrayList<String?>()
        val nightPayloads = ArrayList<ByteArray?>()
        val appFilterItems = ArrayList<AppFilterItemEntry>()

        val maskPath240 = cornerPreset.createScaledMaskPath(ICON_SIZE_PX.toFloat())
        val selfLogoBytes = renderPackLogoPngBytes(
            context = context,
            maskPath240 = maskPath240,
            nightMode = packStyle == IconPackStyle.DARK,
        )
        val selfComp = ComponentName(context.packageName, "${context.packageName}.MainActivity").flattenToString()

        // Entry 0 (0x7f010000): @drawable/ic_pack_logo referenced by AndroidManifest.xml
        drawableNames.add(PACK_LOGO_DRAWABLE)
        lightPaths.add("res/drawable-nodpi/$PACK_LOGO_DRAWABLE.png")
        lightPayloads.add(selfLogoBytes)
        nightPaths.add(null)
        nightPayloads.add(null)

        // Global shape mask for unadapted desktop icons when Hyperellipse or Circle is selected
        val globalMaskName: String? = if (cornerPreset != IconPackCornerPreset.ROUNDED_RECT) {
            val maskBytes = buildInverseShapeMaskPngBytes(cornerPreset, sizePx = 200)
            drawableNames.add(GLOBAL_SHAPE_MASK_DRAWABLE)
            lightPaths.add("res/drawable-nodpi/$GLOBAL_SHAPE_MASK_DRAWABLE.png")
            lightPayloads.add(maskBytes)
            nightPaths.add(null)
            nightPayloads.add(null)
            GLOBAL_SHAPE_MASK_DRAWABLE
        } else {
            null
        }

        fun appendAppLauncherComponents(
            pkg: String,
            resName: String,
            modesTag: String,
        ) {
            val launchIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg)
            val activities = runCatching { pm.queryIntentActivities(launchIntent, 0) }.getOrNull().orEmpty()
            if (activities.isNotEmpty()) {
                val emitted = HashSet<String>()
                val uxTargetPkg = PureIconScanner.resolveUxIconTargetPackage(pm, pkg)
                for (ri in activities) {
                    val actName = ri.activityInfo?.name ?: continue
                    val compStr = ComponentName(pkg, actName).flattenToString()
                    if (emitted.add(compStr)) {
                        appFilterItems.add(AppFilterItemEntry("ComponentInfo{$compStr}", resName, modesTag))
                    }
                    if (uxTargetPkg != pkg) {
                        val mappedAct = PureIconScanner.resolvePhoneManagerAliasActivityName(actName)
                        val aliasCompStr = ComponentName(uxTargetPkg, mappedAct).flattenToString()
                        if (emitted.add(aliasCompStr)) {
                            appFilterItems.add(AppFilterItemEntry("ComponentInfo{$aliasCompStr}", resName, modesTag))
                        }
                    }
                }
            } else {
                appFilterItems.add(AppFilterItemEntry("ComponentInfo{$pkg}", resName, modesTag))
            }
        }

        val isInitialClean = overrideStyleTag == "INITIAL"
        var adaptedIndex = 0
        if (useMonet) {
            val lightBgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_accent1_100) }.getOrDefault(0xFFE2ECF5.toInt())
            val lightFgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_accent1_700) }.getOrDefault(0xFF3E546D.toInt())
            val darkBgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_neutral1_800) }.getOrDefault(0xFF262D35.toInt())
            val darkFgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_accent1_200) }.getOrDefault(0xFFB8CFE8.toInt())

            val monetFiles = if (isInitialClean) {
                emptyList()
            } else {
                modeDir(context, IconTargetMode.MONET).listFiles()
                    ?.filter { it.isFile && it.extension == "png" }
                    ?.sortedBy { it.nameWithoutExtension }
                    .orEmpty()
            }

            if (monetFiles.none { it.nameWithoutExtension == context.packageName }) {
                val (selfMonetLight, selfMonetNight) = renderSelfMonetPackLogoPair(
                    context = context,
                    maskPath240 = maskPath240,
                    lightBgColor = lightBgColor,
                    lightFgColor = lightFgColor,
                    darkBgColor = darkBgColor,
                    darkFgColor = darkFgColor,
                )
                val selfDynamicName = "${DYNAMIC_DRAWABLE_PREFIX}self"
                drawableNames.add(selfDynamicName)
                lightPaths.add("res/drawable-nodpi/$selfDynamicName.png")
                lightPayloads.add(selfMonetLight)
                nightPaths.add("res/drawable-night-nodpi/$selfDynamicName.png")
                nightPayloads.add(selfMonetNight)
                appFilterItems.add(AppFilterItemEntry("ComponentInfo{$selfComp}", selfDynamicName))
            }

            monetFiles.forEach { file ->
                val pkg = file.nameWithoutExtension
                val rawBmp = SafeBitmaps.decodeFile(file, maxEdge = 1024) ?: return@forEach
                val (lightBytes, nightBytes) = try {
                    val alphaMaskBmp = extractMonetAlphaMask240(rawBmp)
                    try {
                        val lightBmp = bakeMonetVariant240(alphaMaskBmp, lightBgColor, lightFgColor)
                        val darkBmp = bakeMonetVariant240(alphaMaskBmp, darkBgColor, darkFgColor)
                        val lb = try { maskBitmapToPngBytes(lightBmp, maskPath240) } finally { lightBmp.recycle() }
                        val nb = try { maskBitmapToPngBytes(darkBmp, maskPath240) } finally { darkBmp.recycle() }
                        lb to nb
                    } finally {
                        if (alphaMaskBmp !== rawBmp) alphaMaskBmp.recycle()
                    }
                } finally {
                    rawBmp.recycle()
                }
                adaptedIndex += 1
                val resName = String.format("%s%04d", DYNAMIC_DRAWABLE_PREFIX, adaptedIndex)
                drawableNames.add(resName)
                lightPaths.add("res/drawable-nodpi/$resName.png")
                lightPayloads.add(lightBytes)
                nightPaths.add("res/drawable-night-nodpi/$resName.png")
                nightPayloads.add(nightBytes)
                appendAppLauncherComponents(pkg, resName, "MONET")
            }
        } else {
            val isDarkStyle = packStyle == IconPackStyle.DARK
            val targetMode = if (isDarkStyle) IconTargetMode.DARK else IconTargetMode.ART_PLUS
            val modesTag = if (isDarkStyle) "DARK" else "ART_PLUS"
            val stageMap = if (isInitialClean) {
                emptyMap()
            } else {
                modeDir(context, targetMode).listFiles()
                    ?.filter { it.isFile && it.extension == "png" }
                    ?.associateBy { it.nameWithoutExtension }
                    .orEmpty()
            }
            val allPkgs = stageMap.keys.toSortedSet()

            if (!allPkgs.contains(context.packageName)) {
                val selfDynamicName = "${DYNAMIC_DRAWABLE_PREFIX}self"
                drawableNames.add(selfDynamicName)
                lightPaths.add("res/drawable-nodpi/$selfDynamicName.png")
                lightPayloads.add(selfLogoBytes)
                nightPaths.add(null)
                nightPayloads.add(null)
                appFilterItems.add(AppFilterItemEntry("ComponentInfo{$selfComp}", selfDynamicName))
            }

            for (pkg in allPkgs) {
                val stageFile = stageMap[pkg] ?: continue
                val stagedBmp = SafeBitmaps.decodeFile(stageFile, maxEdge = 1024) ?: continue
                val iconBytes = try {
                    maskBitmapToPngBytes(stagedBmp, maskPath240)
                } finally {
                    stagedBmp.recycle()
                }

                adaptedIndex += 1
                val resName = String.format("%s%04d", DYNAMIC_DRAWABLE_PREFIX, adaptedIndex)
                drawableNames.add(resName)
                lightPaths.add("res/drawable-nodpi/$resName.png")
                lightPayloads.add(iconBytes)
                nightPaths.add(null)
                nightPayloads.add(null)
                appendAppLauncherComponents(pkg, resName, modesTag)
            }
        }

        if (drawableNames.isEmpty()) {
            val anchorName = "${DYNAMIC_DRAWABLE_PREFIX}0000"
            drawableNames.add(anchorName)
            lightPaths.add("res/drawable-nodpi/$anchorName.png")
            lightPayloads.add(selfLogoBytes)
            nightPaths.add(null)
            nightPayloads.add(null)
        }

        val (signerPk8, signerDer) = getOrCreateLocalPackSigner(context)
        val targetVersionCode = resolveNextCompanionVersionCode(context)

        val outDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
        val unsignedApk = File(outDir, "unsigned_companion_pack.apk")
        val signedApk = File(outDir, COMPANION_APK_FILE_NAME)
        unsignedApk.delete()
        signedApk.delete()

        writeStandaloneCompanionApk(
            unsignedOutApk = unsignedApk,
            versionCode = targetVersionCode,
            packStyle = packStyle,
            cornerPreset = cornerPreset,
            overrideStyleTag = overrideStyleTag,
            globalMaskDrawable = globalMaskName,
            drawableNames = drawableNames,
            lightPaths = lightPaths,
            lightPayloads = lightPayloads,
            nightPaths = nightPaths,
            nightPayloads = nightPayloads,
            appFilterItems = appFilterItems,
        )

        signApkV1V2V3(unsignedApk, signedApk, signerPk8, signerDer)
        unsignedApk.delete()

        signedApk
    }

    internal fun writeStandaloneCompanionApk(
        unsignedOutApk: File,
        versionCode: Int,
        packStyle: IconPackStyle,
        cornerPreset: IconPackCornerPreset,
        overrideStyleTag: String? = null,
        globalMaskDrawable: String? = null,
        drawableNames: List<String>,
        lightPaths: List<String>,
        lightPayloads: List<ByteArray>,
        nightPaths: List<String?>,
        nightPayloads: List<ByteArray?>,
        appFilterItems: List<AppFilterItemEntry>,
    ) {
        val styleName = overrideStyleTag ?: packStyle.appFilterTag
        val appFilterAxmlBytes = buildBinaryAppFilterXml(
            styleName = styleName,
            cornerName = cornerPreset.name,
            globalMaskDrawable = globalMaskDrawable,
            items = appFilterItems,
        )
        val appFilterUtf8Bytes = buildPlainUtf8AppFilterXml(
            styleName = styleName,
            cornerName = cornerPreset.name,
            globalMaskDrawable = globalMaskDrawable,
            items = appFilterItems,
        )
        val arscBytes = buildCompanionResourcesArsc(
            drawableNames = drawableNames,
            lightPaths = lightPaths,
            nightPaths = nightPaths,
            appFilterEntryPath = APPFILTER_ENTRY_PATH,
        )
        val manifestBytes = buildCompanionManifestAxml(versionCode = versionCode)

        FileOutputStream(unsignedOutApk).use { fos ->
            val counting = CountingOutputStream(fos)
            ZipOutputStream(counting).use { zos ->
                // 1. 4-byte aligned STORED resources.arsc (mandatory on Android 11+)
                putStoredAlignedBytes(zos, counting, "resources.arsc", arscBytes, alignment = 4)
                // 2. Binary AXML AndroidManifest.xml (io.github.zopulus.cosicons.pack, hasCode=false)
                putDeflatedBytes(zos, "AndroidManifest.xml", manifestBytes)
                // 3. Binary AXML @xml/appfilter (read by ColorOS OplusIconPackManager & UXDesign)
                putDeflatedBytes(zos, APPFILTER_ENTRY_PATH, appFilterAxmlBytes)
                // 4. Plain UTF-8 assets/appfilter.xml (read by OplusIconPackUtil & third-party launchers)
                putDeflatedBytes(zos, "assets/appfilter.xml", appFilterUtf8Bytes)
                // 5. STORED 4-byte aligned Day (nodpi) & optional Night (night-nodpi) drawables
                for (i in lightPaths.indices) {
                    putStoredAlignedBytes(
                        zos = zos,
                        counting = counting,
                        name = lightPaths[i],
                        data = lightPayloads[i],
                        alignment = 4,
                    )
                }
                for (i in nightPaths.indices) {
                    val nightPath = nightPaths[i] ?: continue
                    val nightData = nightPayloads[i] ?: continue
                    putStoredAlignedBytes(
                        zos = zos,
                        counting = counting,
                        name = nightPath,
                        data = nightData,
                        alignment = 4,
                    )
                }
            }
        }
    }

    fun hasInstalledPackSignatureMismatch(context: Context): Boolean {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            pm.getPackageInfo(COMPANION_PACK_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return false
        val signingInfo = pkgInfo.signingInfo ?: return false
        val installedSigners = (if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }) ?: return false
        if (installedSigners.isEmpty()) return false
        val localDer = runCatching { getOrCreateLocalPackSigner(context).second }.getOrNull() ?: return false
        return installedSigners.none { it.toByteArray().contentEquals(localDer) }
    }

    fun launchUninstallCompanionPack(context: Context) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$COMPANION_PACK_PACKAGE")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openUnknownSourcesPermissionSettings(context: Context) {
        runCatching {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File) {
        context.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE)
            .edit()
            .putLong("pending_pack_install_toast_at_ms", System.currentTimeMillis())
            .apply()
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    /**
     * Opens ColorOS / OnePlus desktop icon style picker if exposed by the ROM.
     */
    fun openColorOsIconStyleSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent("com.oplus.uxdesign.icon.ACTION_LAUNCH_SETTINGS"),
            Intent().setClassName("com.oplus.uxdesign", "com.oplus.uxdesign.icon.UxIconStyleActivity"),
            Intent("com.oplus.uxdesign.personal.ICON_STYLE_SETTINGS"),
            Intent().setClassName("com.oplus.uxdesign", "com.oplus.uxdesign.personal.IconStyleActivity"),
            Intent().setClassName("com.android.launcher", "com.android.launcher.IconStyleActivity"),
            Intent("oppo.intent.action.ICON_STYLE_SETTINGS"),
            Intent("com.oneplus.launcher.ICON_PACK_SETTINGS"),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = context.packageManager.resolveActivity(intent, 0)
            if (resolved != null) {
                if (runCatching { context.startActivity(intent) }.isSuccess) return true
            }
        }
        return false
    }

    fun renderSelfAppIconBitmap(
        context: Context,
        nightMode: Boolean,
        sizePx: Int = ICON_SIZE_PX,
    ): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        // ColorOS visible viewport inside 240x240 adaptive drawable is [25..215] (190x190 -> inset = 25/190).
        val inset = (sizePx * (25f / 190f)).roundToInt()
        val cfg = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (nightMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        val themedCtx = context.createConfigurationContext(cfg)
        if (nightMode) {
            // Exact ColorOS 17 official dark icon plate (#383838 -> #151515)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    sizePx.toFloat(),
                    0xFF383838.toInt(),
                    0xFF151515.toInt(),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), bgPaint)
        } else {
            themedCtx.getDrawable(R.drawable.ic_launcher_background)?.mutate()?.apply {
                setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
                draw(canvas)
            } ?: canvas.drawColor(Color.WHITE)
        }
        themedCtx.getDrawable(R.drawable.ic_launcher_foreground)?.mutate()?.apply {
            setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
            draw(canvas)
        }
        return out
    }

    private fun renderPackLogoPngBytes(
        context: Context,
        maskPath240: Path,
        nightMode: Boolean,
    ): ByteArray {
        val raw = runCatching {
            renderSelfAppIconBitmap(context, nightMode = nightMode, sizePx = ICON_SIZE_PX)
        }.getOrElse {
            Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawColor(if (nightMode) 0xFF262626.toInt() else Color.parseColor("#2B6BFF"))
            }
        }
        return try {
            maskBitmapToPngBytes(raw, maskPath240)
        } finally {
            raw.recycle()
        }
    }

    private fun renderSelfMonetPackLogoPair(
        context: Context,
        maskPath240: Path,
        lightBgColor: Int,
        lightFgColor: Int,
        darkBgColor: Int,
        darkFgColor: Int,
    ): Pair<ByteArray, ByteArray> {
        val monoDrawable = context.getDrawable(R.drawable.ic_launcher_monochrome)
            ?: return renderPackLogoPngBytes(context, maskPath240, false) to
                renderPackLogoPngBytes(context, maskPath240, true)
        val alphaBmp = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        // Match ColorOS MaterialStyle [25..215] (190/240) visible monochrome viewport 1:1.
        val inset = (ICON_SIZE_PX * (25f / 190f)).roundToInt()
        monoDrawable.mutate().apply {
            setBounds(-inset, -inset, ICON_SIZE_PX + inset, ICON_SIZE_PX + inset)
            draw(Canvas(alphaBmp))
        }
        return try {
            val lightBmp = bakeMonetVariant240(alphaBmp, lightBgColor, lightFgColor)
            val darkBmp = bakeMonetVariant240(alphaBmp, darkBgColor, darkFgColor)
            val lb = try { maskBitmapToPngBytes(lightBmp, maskPath240) } finally { lightBmp.recycle() }
            val nb = try { maskBitmapToPngBytes(darkBmp, maskPath240) } finally { darkBmp.recycle() }
            lb to nb
        } finally {
            alphaBmp.recycle()
        }
    }

    private fun maskBitmapToPngBytes(src: Bitmap, maskPath240: Path): ByteArray {
        val scaled = if (src.width == ICON_SIZE_PX && src.height == ICON_SIZE_PX) {
            src
        } else {
            Bitmap.createScaledBitmap(src, ICON_SIZE_PX, ICON_SIZE_PX, true)
        }
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        canvas.drawPath(maskPath240, paint)
        if (scaled !== src) scaled.recycle()

        val baos = ByteArrayOutputStream(12_288)
        out.compress(Bitmap.CompressFormat.PNG, 100, baos)
        out.recycle()
        return baos.toByteArray()
    }

    /**
     * Generates a 200×200 `PorterDuff.Mode.DST_OUT` inverse alpha mask for `OplusIconPackUtil`:
     * inside [preset]'s contour is `alpha = 0` (preserving the unadapted app icon), and outside
     * the contour is `alpha = 255` (erasing the corners so all unadapted desktop icons adopt
     * Hyperellipse or Circle uniformly alongside adapted icons).
     */
    internal fun buildInverseShapeMaskPngBytes(
        preset: IconPackCornerPreset,
        sizePx: Int = 200,
    ): ByteArray {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        val shapePath = preset.createScaledMaskPath(sizePx.toFloat())
        val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        canvas.drawPath(shapePath, clearPaint)
        val baos = ByteArrayOutputStream(8_192)
        out.compress(Bitmap.CompressFormat.PNG, 100, baos)
        out.recycle()
        return baos.toByteArray()
    }

    private fun buildPlainUtf8AppFilterXml(
        styleName: String,
        cornerName: String,
        globalMaskDrawable: String?,
        items: List<AppFilterItemEntry>,
    ): ByteArray {
        val sb = StringBuilder(items.size * 144 + 256)
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        sb.append("<resources cosicons_style=\"").append(escapeXml(styleName))
            .append("\" cosicons_corner=\"").append(escapeXml(cornerName)).append("\">\n")
        if (globalMaskDrawable != null) {
            sb.append("    <iconmask img1=\"").append(escapeXml(globalMaskDrawable)).append("\" />\n")
            sb.append("    <scale factor=\"").append(GLOBAL_SHAPE_SCALE_FACTOR).append("\" />\n")
        }
        for (item in items) {
            sb.append("    <item component=\"").append(escapeXml(item.component))
                .append("\" drawable=\"").append(escapeXml(item.drawableName)).append("\"")
            if (item.modesTag.isNotEmpty()) {
                sb.append(" modes=\"").append(escapeXml(item.modesTag)).append("\"")
            }
            sb.append(" />\n")
        }
        sb.append("</resources>\n")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    // -----------------------------------------------------------------------
    // Binary AXML Builder & Manifest versionCode Bumper
    // -----------------------------------------------------------------------

    internal fun buildBinaryAppFilterXml(
        styleName: String,
        cornerName: String,
        globalMaskDrawable: String?,
        items: List<AppFilterItemEntry>,
    ): ByteArray {
        val poolIndex = LinkedHashMap<String, Int>(items.size * 2 + 24)
        fun intern(s: String): Int = poolIndex.getOrPut(s) { poolIndex.size }

        val idxResources = intern("resources")
        val idxStyleAttr = intern("cosicons_style")
        val idxCornerAttr = intern("cosicons_corner")
        val idxIconMaskTag = if (globalMaskDrawable != null) intern("iconmask") else -1
        val idxImg1Attr = if (globalMaskDrawable != null) intern("img1") else -1
        val idxMaskVal = if (globalMaskDrawable != null) intern(globalMaskDrawable) else -1
        val idxScaleTag = if (globalMaskDrawable != null) intern("scale") else -1
        val idxFactorAttr = if (globalMaskDrawable != null) intern("factor") else -1
        val idxFactorVal = if (globalMaskDrawable != null) intern(GLOBAL_SHAPE_SCALE_FACTOR) else -1
        val idxItem = intern("item")
        val idxComponentAttr = intern("component")
        val idxDrawableAttr = intern("drawable")
        val idxModesAttr = intern("modes")
        val idxStyleVal = intern(styleName)
        val idxCornerVal = intern(cornerName)

        data class EncodedFilterNode(
            val compIdx: Int,
            val drawIdx: Int,
            val modesIdx: Int,
        )

        val encodedItems = items.map { entry ->
            val cIdx = intern(entry.component)
            val dIdx = intern(entry.drawableName)
            val mIdx = if (entry.modesTag.isNotEmpty()) intern(entry.modesTag) else -1
            EncodedFilterNode(cIdx, dIdx, mIdx)
        }
        val stringPoolBytes = buildUtf16StringPoolChunk(poolIndex.keys.toList())

        val nodesBaos = ByteArrayOutputStream(encodedItems.size * 120 + 256)
        var lineCursor = 2
        writeAxmlStartElement(
            out = nodesBaos,
            lineNo = lineCursor++,
            nameIdx = idxResources,
            attrs = listOf(idxStyleAttr to idxStyleVal, idxCornerAttr to idxCornerVal),
        )
        if (globalMaskDrawable != null) {
            val maskLine = lineCursor++
            writeAxmlStartElement(
                out = nodesBaos,
                lineNo = maskLine,
                nameIdx = idxIconMaskTag,
                attrs = listOf(idxImg1Attr to idxMaskVal),
            )
            writeAxmlEndElement(out = nodesBaos, lineNo = maskLine, nameIdx = idxIconMaskTag)

            val scaleLine = lineCursor++
            writeAxmlStartElement(
                out = nodesBaos,
                lineNo = scaleLine,
                nameIdx = idxScaleTag,
                attrs = listOf(idxFactorAttr to idxFactorVal),
            )
            writeAxmlEndElement(out = nodesBaos, lineNo = scaleLine, nameIdx = idxScaleTag)
        }
        encodedItems.forEach { node ->
            val line = lineCursor++
            val itemAttrs = if (node.modesIdx >= 0) {
                listOf(idxComponentAttr to node.compIdx, idxDrawableAttr to node.drawIdx, idxModesAttr to node.modesIdx)
            } else {
                listOf(idxComponentAttr to node.compIdx, idxDrawableAttr to node.drawIdx)
            }
            writeAxmlStartElement(
                out = nodesBaos,
                lineNo = line,
                nameIdx = idxItem,
                attrs = itemAttrs,
            )
            writeAxmlEndElement(out = nodesBaos, lineNo = line, nameIdx = idxItem)
        }
        writeAxmlEndElement(out = nodesBaos, lineNo = lineCursor, nameIdx = idxResources)
        val nodesBytes = nodesBaos.toByteArray()

        val totalSize = 8 + stringPoolBytes.size + nodesBytes.size
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0003) // RES_XML_TYPE
            putShort(8)
            putInt(totalSize)
            put(stringPoolBytes)
            put(nodesBytes)
        }.array()
    }

    private fun writeAxmlStartElement(
        out: ByteArrayOutputStream,
        lineNo: Int,
        nameIdx: Int,
        attrs: List<Pair<Int, Int>>,
    ) {
        val chunkSize = 36 + 20 * attrs.size
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0102) // RES_XML_START_ELEMENT_TYPE
        buf.putShort(16)
        buf.putInt(chunkSize)
        buf.putInt(lineNo)
        buf.putInt(-1)       // comment
        buf.putInt(-1)       // ns
        buf.putInt(nameIdx)
        buf.putShort(20)     // attributeStart
        buf.putShort(20)     // attributeSize
        buf.putShort(attrs.size.toShort())
        buf.putShort(0)      // idIndex
        buf.putShort(0)      // classIndex
        buf.putShort(0)      // styleIndex
        for ((aName, aVal) in attrs) {
            buf.putInt(-1)   // ns
            buf.putInt(aName)
            buf.putInt(aVal) // rawValue
            buf.putShort(8)  // Res_value.size
            buf.put(0)       // Res_value.res0
            buf.put(0x03)    // TYPE_STRING
            buf.putInt(aVal) // Res_value.data
        }
        out.write(buf.array())
    }

    private fun writeAxmlEndElement(
        out: ByteArrayOutputStream,
        lineNo: Int,
        nameIdx: Int,
    ) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0103) // RES_XML_END_ELEMENT_TYPE
        buf.putShort(16)
        buf.putInt(24)
        buf.putInt(lineNo)
        buf.putInt(-1)
        buf.putInt(-1)
        buf.putInt(nameIdx)
        out.write(buf.array())
    }

    private data class TypedAxmlAttr(
        val nsIdx: Int,
        val nameIdx: Int,
        val rawStrIdx: Int,
        val dataType: Int,
        val data: Int,
    )

    private fun writeTypedAxmlStartElement(
        out: ByteArrayOutputStream,
        lineNo: Int,
        nameIdx: Int,
        attrs: List<TypedAxmlAttr>,
    ) {
        val chunkSize = 36 + 20 * attrs.size
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0102) // RES_XML_START_ELEMENT_TYPE
        buf.putShort(16)
        buf.putInt(chunkSize)
        buf.putInt(lineNo)
        buf.putInt(-1)       // comment
        buf.putInt(-1)       // ns
        buf.putInt(nameIdx)
        buf.putShort(20)     // attributeStart
        buf.putShort(20)     // attributeSize
        buf.putShort(attrs.size.toShort())
        buf.putShort(0)      // idIndex
        buf.putShort(0)      // classIndex
        buf.putShort(0)      // styleIndex
        for (a in attrs) {
            buf.putInt(a.nsIdx)
            buf.putInt(a.nameIdx)
            buf.putInt(a.rawStrIdx)
            buf.putShort(8)
            buf.put(0)
            buf.put(a.dataType.toByte())
            buf.putInt(a.data)
        }
        out.write(buf.array())
    }

    private fun writeAxmlNamespaceChunk(
        out: ByteArrayOutputStream,
        isStart: Boolean,
        lineNo: Int,
        prefixIdx: Int,
        uriIdx: Int,
    ) {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort((if (isStart) 0x0100 else 0x0101).toShort())
        buf.putShort(16)
        buf.putInt(24)
        buf.putInt(lineNo)
        buf.putInt(-1)
        buf.putInt(prefixIdx)
        buf.putInt(uriIdx)
        out.write(buf.array())
    }

    /**
     * Builds a complete binary `AndroidManifest.xml` (AXML) for the code-less standalone
     * companion icon pack ([COMPANION_PACK_PACKAGE]) with ColorOS / ADW / Nova / Go icon-pack
     * discovery `<intent-filter>`s and `<meta-data android:name="com.novalauncher.THEME" android:resource="@xml/appfilter" />`
     * (without `CATEGORY_LAUNCHER`, so no duplicate desktop launcher icon is added).
     */
    internal fun buildCompanionManifestAxml(versionCode: Int): ByteArray {
        // Indices 0..10 map 1:1 to RES_XML_RESOURCE_MAP_TYPE in strictly ascending resource ID order:
        val attrResMap = intArrayOf(
            0x01010001, // [0] label
            0x01010002, // [1] icon
            0x01010003, // [2] name
            0x0101000c, // [3] hasCode
            0x01010010, // [4] exported
            0x01010025, // [5] resource
            0x0101020c, // [6] minSdkVersion
            0x0101021b, // [7] versionCode
            0x0101021c, // [8] versionName
            0x01010270, // [9] targetSdkVersion
            0x0101052c, // [10] roundIcon
        )
        val strings = ArrayList<String>(36)
        strings.addAll(
            listOf(
                "label",
                "icon",
                "name",
                "hasCode",
                "exported",
                "resource",
                "minSdkVersion",
                "versionCode",
                "versionName",
                "targetSdkVersion",
                "roundIcon",
            ),
        )
        fun addStr(s: String): Int {
            val existing = strings.indexOf(s)
            if (existing >= 0 && existing >= attrResMap.size) return existing
            strings.add(s)
            return strings.lastIndex
        }

        val idxAndroidPrefix = addStr("android")
        val idxAndroidUri = addStr("http://schemas.android.com/apk/res/android")
        val idxAttrPackage = addStr("package")
        val idxTagManifest = addStr("manifest")
        val idxTagUsesSdk = addStr("uses-sdk")
        val idxTagApplication = addStr("application")
        val idxTagActivity = addStr("activity")
        val idxTagIntentFilter = addStr("intent-filter")
        val idxTagAction = addStr("action")
        val idxTagCategory = addStr("category")
        val idxTagMetaData = addStr("meta-data")

        val idxValPkg = addStr(COMPANION_PACK_PACKAGE)
        val idxValVerName = addStr(AppUpdateChecker.APP_VERSION_DISPLAY)
        val idxValLabel = addStr(COMPANION_PACK_LABEL)
        val idxValActivityCls = addStr("android.app.Activity")
        val idxValAdwThemes = addStr("org.adw.launcher.THEMES")
        val idxValCatDefault = addStr("android.intent.category.DEFAULT")
        val idxValNovaTheme = addStr("com.novalauncher.THEME")
        val idxValCatNovaPicker = addStr("com.novalauncher.category.CUSTOM_ICON_PICKER")
        val idxValGoTheme = addStr("com.gau.go.launcherex.theme")

        val stringPoolBytes = buildUtf16StringPoolChunk(strings)
        val resMapSize = 8 + attrResMap.size * 4
        val resMapBytes = ByteBuffer.allocate(resMapSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0180) // RES_XML_RESOURCE_MAP_TYPE
            putShort(8)
            putInt(resMapSize)
            for (rid in attrResMap) putInt(rid)
        }.array()

        fun strAttr(ns: Int, nameIdx: Int, strIdx: Int) =
            TypedAxmlAttr(ns, nameIdx, strIdx, 0x03, strIdx)
        fun intAttr(ns: Int, nameIdx: Int, value: Int) =
            TypedAxmlAttr(ns, nameIdx, -1, 0x10, value)
        fun boolAttr(ns: Int, nameIdx: Int, value: Boolean) =
            TypedAxmlAttr(ns, nameIdx, -1, 0x12, if (value) -1 else 0)
        fun refAttr(ns: Int, nameIdx: Int, resId: Int) =
            TypedAxmlAttr(ns, nameIdx, -1, 0x01, resId)

        val nodes = ByteArrayOutputStream(1536)
        var line = 2
        writeAxmlNamespaceChunk(nodes, isStart = true, lineNo = line, prefixIdx = idxAndroidPrefix, uriIdx = idxAndroidUri)

        val lineManifest = line++
        writeTypedAxmlStartElement(
            out = nodes,
            lineNo = lineManifest,
            nameIdx = idxTagManifest,
            attrs = listOf(
                intAttr(idxAndroidUri, 7, versionCode),
                strAttr(idxAndroidUri, 8, idxValVerName),
                strAttr(-1, idxAttrPackage, idxValPkg),
            ),
        )

        val lineSdk = line++
        writeTypedAxmlStartElement(
            out = nodes,
            lineNo = lineSdk,
            nameIdx = idxTagUsesSdk,
            attrs = listOf(
                intAttr(idxAndroidUri, 6, 33),
                intAttr(idxAndroidUri, 9, 36),
            ),
        )
        writeAxmlEndElement(nodes, lineSdk, idxTagUsesSdk)

        val lineApp = line++
        writeTypedAxmlStartElement(
            out = nodes,
            lineNo = lineApp,
            nameIdx = idxTagApplication,
            attrs = listOf(
                strAttr(idxAndroidUri, 0, idxValLabel),
                refAttr(idxAndroidUri, 1, RES_ID_PACK_LOGO),
                boolAttr(idxAndroidUri, 3, false),
                refAttr(idxAndroidUri, 10, RES_ID_PACK_LOGO),
            ),
        )

        val lineAct = line++
        writeTypedAxmlStartElement(
            out = nodes,
            lineNo = lineAct,
            nameIdx = idxTagActivity,
            attrs = listOf(
                strAttr(idxAndroidUri, 0, idxValLabel),
                refAttr(idxAndroidUri, 1, RES_ID_PACK_LOGO),
                strAttr(idxAndroidUri, 2, idxValActivityCls),
                boolAttr(idxAndroidUri, 4, true),
            ),
        )

        fun emitIntentFilter(actionIdx: Int, categoryIndices: List<Int>) {
            val lIf = line++
            writeTypedAxmlStartElement(nodes, lIf, idxTagIntentFilter, emptyList())
            val lAct = line++
            writeTypedAxmlStartElement(nodes, lAct, idxTagAction, listOf(strAttr(idxAndroidUri, 2, actionIdx)))
            writeAxmlEndElement(nodes, lAct, idxTagAction)
            for (cIdx in categoryIndices) {
                val lCat = line++
                writeTypedAxmlStartElement(nodes, lCat, idxTagCategory, listOf(strAttr(idxAndroidUri, 2, cIdx)))
                writeAxmlEndElement(nodes, lCat, idxTagCategory)
            }
            writeAxmlEndElement(nodes, lIf, idxTagIntentFilter)
        }

        emitIntentFilter(idxValAdwThemes, listOf(idxValCatDefault))
        emitIntentFilter(idxValNovaTheme, listOf(idxValCatNovaPicker, idxValCatDefault))
        emitIntentFilter(idxValGoTheme, listOf(idxValCatDefault))
        writeAxmlEndElement(nodes, lineAct, idxTagActivity)

        val lineMeta = line++
        writeTypedAxmlStartElement(
            out = nodes,
            lineNo = lineMeta,
            nameIdx = idxTagMetaData,
            attrs = listOf(
                strAttr(idxAndroidUri, 2, idxValNovaTheme),
                refAttr(idxAndroidUri, 5, RES_ID_APPFILTER_XML),
            ),
        )
        writeAxmlEndElement(nodes, lineMeta, idxTagMetaData)

        writeAxmlEndElement(nodes, lineApp, idxTagApplication)
        writeAxmlEndElement(nodes, lineManifest, idxTagManifest)
        writeAxmlNamespaceChunk(nodes, isStart = false, lineNo = line, prefixIdx = idxAndroidPrefix, uriIdx = idxAndroidUri)

        val nodesBytes = nodes.toByteArray()
        val totalSize = 8 + stringPoolBytes.size + resMapBytes.size + nodesBytes.size
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0003) // RES_XML_TYPE
            putShort(8)
            putInt(totalSize)
            put(stringPoolBytes)
            put(resMapBytes)
            put(nodesBytes)
        }.array()
    }

    // -----------------------------------------------------------------------
    // Standalone resources.arsc Builder (0x7f01xxxx drawables + 0x7f020000 @xml/appfilter)
    // -----------------------------------------------------------------------

    internal fun buildCompanionResourcesArsc(
        drawableNames: List<String>,
        lightPaths: List<String>,
        nightPaths: List<String?>,
        appFilterEntryPath: String,
    ): ByteArray {
        require(drawableNames.size == lightPaths.size && drawableNames.size == nightPaths.size)
        val nDrawables = drawableNames.size
        val globalStrings = ArrayList<String>(nDrawables * 2 + 2)
        val lightGlobalIndices = IntArray(nDrawables)
        for (i in 0 until nDrawables) {
            lightGlobalIndices[i] = globalStrings.size
            globalStrings.add(lightPaths[i])
        }
        val nightGlobalIndices = IntArray(nDrawables) { -1 }
        var hasAnyNightDrawable = false
        for (i in 0 until nDrawables) {
            val np = nightPaths[i]
            if (np != null) {
                nightGlobalIndices[i] = globalStrings.size
                globalStrings.add(np)
                hasAnyNightDrawable = true
            }
        }
        val appFilterGlobalIdx = globalStrings.size
        globalStrings.add(appFilterEntryPath)
        val globalPoolBytes = buildUtf16StringPoolChunk(globalStrings)

        val typeStringsBytes = buildUtf16StringPoolChunk(listOf("drawable", "xml"))
        val keyStrings = ArrayList<String>(nDrawables + 1).apply {
            addAll(drawableNames)
            add("appfilter")
        }
        val appFilterKeyIdx = nDrawables
        val keyStringsBytes = buildUtf16StringPoolChunk(keyStrings)

        val subChunksOut = ByteArrayOutputStream(nDrawables * 72 + 512)
        // Type 1: drawable (0x7f010000 ..)
        val drawableSpecSize = 16 + nDrawables * 4
        subChunksOut.write(
            ByteBuffer.allocate(drawableSpecSize).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(0x0202) // RES_TABLE_TYPE_SPEC_TYPE
                putShort(16)
                putInt(drawableSpecSize)
                put(1)           // typeId = 1 (drawable)
                put(0)
                putShort(0)
                putInt(nDrawables)
                for (i in 0 until nDrawables) {
                    putInt(if (nightGlobalIndices[i] >= 0) SPEC_PUBLIC_UI_MODE else SPEC_PUBLIC)
                }
            }.array(),
        )
        subChunksOut.write(
            buildInjectedDrawableTypeChunk(
                drawableTypeId = 1,
                baseEntries = 0,
                nNew = nDrawables,
                firstNewKeyIdx = 0,
                globalIndices = lightGlobalIndices,
                isNight = false,
            ),
        )
        if (hasAnyNightDrawable) {
            subChunksOut.write(
                buildInjectedDrawableTypeChunk(
                    drawableTypeId = 1,
                    baseEntries = 0,
                    nNew = nDrawables,
                    firstNewKeyIdx = 0,
                    globalIndices = nightGlobalIndices,
                    isNight = true,
                ),
            )
        }

        // Type 2: xml (0x7f020000 = @xml/appfilter)
        subChunksOut.write(
            ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(0x0202) // RES_TABLE_TYPE_SPEC_TYPE
                putShort(16)
                putInt(20)
                put(2)           // typeId = 2 (xml)
                put(0)
                putShort(0)
                putInt(1)
                putInt(SPEC_PUBLIC)
            }.array(),
        )
        subChunksOut.write(
            ByteBuffer.allocate(104).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(0x0201) // RES_TABLE_TYPE_TYPE
                putShort(84)     // 20 + 64-byte ResTable_config
                putInt(104)      // 84 + 4 + 16
                put(2)           // typeId = 2 (xml)
                put(0)
                putShort(0)
                putInt(1)        // entryCount = 1
                putInt(88)       // entriesStart = 84 + 4
                val cfgPos = position()
                putInt(64)       // ResTable_config.size = 64 (all-zero default config)
                position(cfgPos + 64)
                putInt(0)        // offset[0] = 0
                putShort(8)
                putShort(0x0004) // FLAG_PUBLIC
                putInt(appFilterKeyIdx)
                putShort(8)
                put(0)
                put(0x03)        // TYPE_STRING
                putInt(appFilterGlobalIdx)
            }.array(),
        )

        val subChunksBytes = subChunksOut.toByteArray()
        val pkgHdrSize = 288
        val pkgSize = pkgHdrSize + typeStringsBytes.size + keyStringsBytes.size + subChunksBytes.size
        val pkgBytes = ByteBuffer.allocate(pkgSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0200) // RES_TABLE_PACKAGE_TYPE
            putShort(pkgHdrSize.toShort())
            putInt(pkgSize)
            putInt(0x7f)     // packageId = 0x7f
            val nameUtf16 = COMPANION_PACK_PACKAGE.toByteArray(Charsets.UTF_16LE)
            put(nameUtf16, 0, minOf(nameUtf16.size, 254))
            position(268)
            putInt(pkgHdrSize)                        // typeStrings offset
            putInt(2)                                 // lastPublicType
            putInt(pkgHdrSize + typeStringsBytes.size) // keyStrings offset
            putInt(keyStrings.size)                   // lastPublicKey
            putInt(0)                                 // typeIdOffset
            put(typeStringsBytes)
            put(keyStringsBytes)
            put(subChunksBytes)
        }.array()

        val tableSize = 12 + globalPoolBytes.size + pkgBytes.size
        return ByteBuffer.allocate(tableSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0002) // RES_TABLE_TYPE
            putShort(12)
            putInt(tableSize)
            putInt(1)        // packageCount = 1
            put(globalPoolBytes)
            put(pkgBytes)
        }.array()
    }

    private fun buildInjectedDrawableTypeChunk(
        drawableTypeId: Int,
        baseEntries: Int,
        nNew: Int,
        firstNewKeyIdx: Int,
        globalIndices: IntArray,
        isNight: Boolean,
    ): ByteArray {
        val totalEntries = baseEntries + nNew
        val presentCount = globalIndices.count { it >= 0 }
        val configSize = 64
        val hdrSize = 20 + configSize // 84 bytes
        val entriesStart = hdrSize + 4 * totalEntries
        val chunkSize = entriesStart + 16 * presentCount
        return ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0201) // RES_TABLE_TYPE_TYPE
            putShort(hdrSize.toShort())
            putInt(chunkSize)
            put(drawableTypeId.toByte())
            put(0)           // flags = 0 (dense)
            putShort(0)
            putInt(totalEntries)
            putInt(entriesStart)
            val cfgStart = position()
            putInt(configSize)
            putInt(0)        // imsi
            putInt(0)        // locale
            put(0); put(0)   // orientation, touchscreen
            putShort(0xFFFF.toShort()) // density = DENSITY_NONE (nodpi)
            put(0); put(0); put(0); put(0) // keyboard, navigation, inputFlags, inputPad0
            putShort(0); putShort(0)       // screenWidth, screenHeight
            putShort((if (isNight) 8 else 4).toShort()) // sdkVersion = 8 for night uiMode, 4 for nodpi
            putShort(0)                    // minorVersion
            put(0)                         // screenLayout
            put((if (isNight) 0x20 else 0x00).toByte()) // uiMode: 0x20 = UI_MODE_NIGHT_YES
            putShort(0)                    // smallestScreenWidthDp
            position(cfgStart + configSize)
            repeat(baseEntries) { putInt(-1) }
            var written = 0
            for (i in 0 until nNew) {
                if (globalIndices[i] >= 0) {
                    putInt(written * 16)
                    written++
                } else {
                    putInt(-1)
                }
            }
            for (i in 0 until nNew) {
                val gIdx = globalIndices[i]
                if (gIdx < 0) continue
                putShort(8)
                putShort(0x0004) // FLAG_PUBLIC
                putInt(firstNewKeyIdx + i)
                putShort(8)
                put(0)
                put(0x03)        // TYPE_STRING
                putInt(gIdx)
            }
        }.array()
    }

    private fun buildUtf16StringPoolChunk(strings: List<String>): ByteArray {
        val count = strings.size
        val encodedStrings = ArrayList<ByteArray>(count)
        val offsets = IntArray(count)
        var currentOffset = 0
        for (i in 0 until count) {
            offsets[i] = currentOffset
            val s = strings[i]
            val utf16 = s.toByteArray(Charsets.UTF_16LE)
            val u16Len = s.length
            val entry = if (u16Len < 0x8000) {
                ByteBuffer.allocate(2 + utf16.size + 2).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putShort(u16Len.toShort())
                    put(utf16)
                    putShort(0)
                }.array()
            } else {
                ByteBuffer.allocate(4 + utf16.size + 2).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putShort((0x8000 or (u16Len ushr 16)).toShort())
                    putShort((u16Len and 0xFFFF).toShort())
                    put(utf16)
                    putShort(0)
                }.array()
            }
            encodedStrings.add(entry)
            currentOffset += entry.size
        }
        val stringsStart = 28 + count * 4
        val unpaddedTotal = stringsStart + currentOffset
        val pad = (4 - (unpaddedTotal % 4)) % 4
        val totalSize = unpaddedTotal + pad

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0001) // RES_STRING_POOL_TYPE
        buf.putShort(28)     // headerSize
        buf.putInt(totalSize)
        buf.putInt(count)    // stringCount
        buf.putInt(0)        // styleCount
        buf.putInt(0)        // flags (0 = UTF-16LE)
        buf.putInt(stringsStart)
        buf.putInt(0)        // stylesStart
        for (off in offsets) buf.putInt(off)
        for (bytes in encodedStrings) buf.put(bytes)
        repeat(pad) { buf.put(0) }
        return buf.array()
    }

    // -----------------------------------------------------------------------
    // Aligned ZIP Writer & V1+V2+V3 APK Signer
    // -----------------------------------------------------------------------

    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten += 1L
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            bytesWritten += len.toLong()
        }
    }

    private fun buildAlignmentExtra(unalignedDataPos: Long, alignment: Int): ByteArray {
        val alignL = alignment.toLong()
        // Android 0xD935 (ANDROID_COMMON_PAGE_ALIGNMENT_EXTRA_DATA_FIELD_HEADER_ID) layout:
        //   uint16 header_id = 0xD935
        //   uint16 data_size = 2 + padZeroLen
        //   uint16 alignment = alignment (4 or 16384)
        //   uint8[padZeroLen] zero_padding
        val afterHdrMod = (unalignedDataPos + 6L) % alignL
        val padZeroLen = ((alignL - afterHdrMod) % alignL).toInt()
        return ByteBuffer.allocate(6 + padZeroLen).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(ZIPALIGN_EXTRA_HEADER_ID.toShort())
            putShort((2 + padZeroLen).toShort())
            putShort(alignment.toShort())
            repeat(padZeroLen) { put(0) }
        }.array()
    }

    private fun putStoredAlignedBytes(
        zos: ZipOutputStream,
        counting: CountingOutputStream,
        name: String,
        data: ByteArray,
        alignment: Int,
    ) {
        val crc = CRC32().apply { update(data) }.value
        val nameLen = name.toByteArray(Charsets.UTF_8).size
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            compressedSize = data.size.toLong()
            this.crc = crc
            time = DOS_SAFE_TIMESTAMP_MS
        }
        val unalignedPos = counting.bytesWritten + 30L + nameLen.toLong()
        entry.extra = buildAlignmentExtra(unalignedPos, alignment)
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun putDeflatedBytes(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.DEFLATED
            time = DOS_SAFE_TIMESTAMP_MS
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    // -----------------------------------------------------------------------
    // Device-Local RSA-2048 Keypair & Self-Signed X.509 Signer (Zero Embedded Private Key)
    // -----------------------------------------------------------------------

    internal fun getOrCreateLocalPackSigner(context: Context): Pair<ByteArray, ByteArray> = synchronized(signerLock) {
        val dir = packSignerDir(context)
        val pk8File = File(dir, "signer.pk8")
        val derFile = File(dir, "signer.der")
        if (pk8File.isFile && derFile.isFile) {
            val validExisting = runCatching {
                val pk8 = pk8File.readBytes()
                val der = derFile.readBytes()
                validateSignerKeyPair(pk8, der)
                pk8 to der
            }.getOrNull()
            if (validExisting != null) return validExisting
        }
        val generated = generateLocalRsa2048PackSigner()
        val tmpPk8 = File(dir, "signer.pk8.tmp")
        val tmpDer = File(dir, "signer.der.tmp")
        tmpPk8.writeBytes(generated.first)
        tmpDer.writeBytes(generated.second)
        if (pk8File.exists()) pk8File.delete()
        if (derFile.exists()) derFile.delete()
        check(tmpPk8.renameTo(pk8File)) { "保存本地图标包签名密钥失败" }
        check(tmpDer.renameTo(derFile)) { "保存本地图标包签名证书失败" }
        generated
    }

    private fun validateSignerKeyPair(pk8Bytes: ByteArray, derCertBytes: ByteArray) {
        val priv = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pk8Bytes))
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(derCertBytes.inputStream()) as X509Certificate
        cert.verify(cert.publicKey)
        val probe = "cosicons-pack-signer-verify".toByteArray(Charsets.UTF_8)
        val sig = Signature.getInstance("SHA256withRSA").run {
            initSign(priv)
            update(probe)
            sign()
        }
        val verified = Signature.getInstance("SHA256withRSA").run {
            initVerify(cert.publicKey)
            update(probe)
            verify(sig)
        }
        check(verified) { "本地图标包签名密钥与证书不匹配" }
    }

    internal fun generateLocalRsa2048PackSigner(): Pair<ByteArray, ByteArray> {
        val rng = SecureRandom()
        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, rng) }
        val kp = kpg.generateKeyPair()
        val pub = kp.public as RSAPublicKey
        val pk8Bytes = kp.private.encoded

        fun derWrap(tag: Int, content: ByteArray): ByteArray {
            val len = content.size
            val out = ByteArrayOutputStream(len + 6)
            out.write(tag)
            when {
                len < 0x80 -> out.write(len)
                len <= 0xFF -> {
                    out.write(0x81)
                    out.write(len)
                }
                len <= 0xFFFF -> {
                    out.write(0x82)
                    out.write((len ushr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
                else -> {
                    out.write(0x83)
                    out.write((len ushr 16) and 0xFF)
                    out.write((len ushr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
            }
            out.write(content)
            return out.toByteArray()
        }

        fun derSeq(vararg items: ByteArray): ByteArray {
            val b = ByteArrayOutputStream()
            for (it in items) b.write(it)
            return derWrap(0x30, b.toByteArray())
        }

        // AlgorithmIdentifier: sha256WithRSAEncryption (1.2.840.113549.1.1.11) + NULL
        val sha256WithRsaOid = byteArrayOf(
            0x06, 0x09,
            0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
            0x05, 0x00,
        )
        val algId = derWrap(0x30, sha256WithRsaOid)

        val versionExplicitV3 = derWrap(0xA0, byteArrayOf(0x02, 0x01, 0x02))
        val serialRaw = ByteArray(8).also { rng.nextBytes(it) }
        serialRaw[0] = ((serialRaw[0].toInt() and 0x7F) or 0x01).toByte()
        val serialInt = derWrap(0x02, serialRaw)

        // RDN CN=CosIcons Companion Pack (OID 2.5.4.3 = 55 04 03)
        val cnOid = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)
        val cnVal = derWrap(0x0C, "CosIcons Companion Pack".toByteArray(Charsets.UTF_8))
        val dnName = derSeq(derWrap(0x31, derSeq(cnOid, cnVal)))

        val notBefore = derWrap(0x17, "250101000000Z".toByteArray(Charsets.US_ASCII))
        val notAfter = derWrap(0x18, "20550101000000Z".toByteArray(Charsets.US_ASCII))
        val validity = derSeq(notBefore, notAfter)

        val spki = pub.encoded
        val tbsCert = derSeq(versionExplicitV3, serialInt, algId, dnName, validity, dnName, spki)

        val signatureBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(kp.private, rng)
            update(tbsCert)
            sign()
        }
        val sigBitStringPayload = ByteArray(signatureBytes.size + 1).also {
            it[0] = 0
            System.arraycopy(signatureBytes, 0, it, 1, signatureBytes.size)
        }
        val derCertBytes = derSeq(tbsCert, algId, derWrap(0x03, sigBitStringPayload))
        validateSignerKeyPair(pk8Bytes, derCertBytes)
        return pk8Bytes to derCertBytes
    }

    internal fun signApkV1V2V3(
        inputApk: File,
        outputApk: File,
        pk8Bytes: ByteArray,
        derCertBytes: ByteArray,
    ) {
        val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pk8Bytes))
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(derCertBytes.inputStream()) as X509Certificate
        val signerConfig = ApkSigner.SignerConfig.Builder(
            "CERT",
            KeyConfig.Jca(privateKey),
            listOf(cert),
        ).build()

        ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(inputApk)
            .setOutputApk(outputApk)
            .setMinSdkVersion(24)
            .setV1SigningEnabled(false)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .build()
            .sign()
    }

    // -----------------------------------------------------------------------
    // Installed Icon Pack Per-App Deletion & One-Tap Initial Reset
    // -----------------------------------------------------------------------

    fun removeInstalledPackagesAndRebuildApk(
        context: Context,
        packagesToRemove: Set<String>,
        fallbackCornerPreset: IconPackCornerPreset,
        targetMode: IconTargetMode? = null,
        preferredPackStyle: IconPackStyle? = null,
    ): Result<File> = runCatching {
        val installed = queryInstalledPackStatus(context)

        // Ensure any remaining installed drawables (including other modes of packagesToRemove when
        // targetMode != null) are hydrated in packStageRoot even if staging was cleared earlier.
        val stagedBefore = scanPackStage(context)
        val keepDark = if (targetMode == null || targetMode == IconTargetMode.DARK) {
            installed.darkPackages - packagesToRemove
        } else {
            installed.darkPackages
        }
        val keepArt = if (targetMode == null || targetMode == IconTargetMode.ART_PLUS) {
            installed.artPlusPackages - packagesToRemove
        } else {
            installed.artPlusPackages
        }
        val keepMonet = if (targetMode == null || targetMode == IconTargetMode.MONET) {
            installed.monetPackages - packagesToRemove
        } else {
            installed.monetPackages
        }
        val missingRemaining = (keepDark - stagedBefore.dark) +
            (keepArt - stagedBefore.artPlus) +
            (keepMonet - stagedBefore.monet)
        if (missingRemaining.isNotEmpty()) {
            val outDummy = HashSet<String>()
            recoverInstalledApkDrawablesToTemp(context, installed, missingRemaining, packStageRoot(context), outDummy)
        }

        // Delete target packages for targetMode only (or across all modes when targetMode == null)
        removePackStagedPackages(context, packagesToRemove, mode = targetMode)

        val effectiveStyle = preferredPackStyle ?: installed.packStyle
        val effectiveCorner = fallbackCornerPreset
        val stagedAfter = scanPackStage(context)
        val hasAnyActive = stagedAfter.forMode(effectiveStyle.targetMode).isNotEmpty()
        val hasAnyStagedAnyMode = stagedAfter.allPackages.isNotEmpty()

        if (!hasAnyActive && !hasAnyStagedAnyMode && effectiveCorner == IconPackCornerPreset.ROUNDED_RECT) {
            buildSignedIconPackApk(
                context = context,
                packStyle = IconPackStyle.DARK,
                cornerPreset = IconPackCornerPreset.ROUNDED_RECT,
                overrideStyleTag = "INITIAL",
                hydrateMissingFromInstalled = false,
            ).getOrThrow()
        } else {
            buildSignedIconPackApk(
                context = context,
                packStyle = effectiveStyle,
                cornerPreset = effectiveCorner,
                hydrateMissingFromInstalled = false,
            ).getOrThrow()
        }
    }

    // -----------------------------------------------------------------------
    // Normal Mode Backup Generation & Cross-Mode Import (Normal <-> ROOT)
    // -----------------------------------------------------------------------

    fun backupNormalPackData(
        context: Context,
        packStyle: IconPackStyle,
        cornerPreset: IconPackCornerPreset,
    ): Result<FolderBackupItem> {
        return runCatching {
            val stageRoot = packStageRoot(context)
            val fallbackDir = File(context.cacheDir, "pack_backup_apk_fallback").apply {
                deleteRecursively()
                mkdirs()
            }

            try {
                val staged = scanPackStage(context)
                val allPkgs = HashSet<String>(staged.allPackages)

                // Also recover any packages baked into the currently installed APK if staging was cleared
                val installed = queryInstalledPackStatus(context)
                val missingInstalled = (installed.darkPackages - staged.dark) +
                    (installed.artPlusPackages - staged.artPlus) + (installed.monetPackages - staged.monet)
                if (missingInstalled.isNotEmpty()) {
                    recoverInstalledApkDrawablesToTemp(context, installed, missingInstalled, fallbackDir, allPkgs)
                }

                require(allPkgs.isNotEmpty()) { "当前暂无已暂存或已生效的图标包数据可备份" }

                val now = Date()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
                val displayTime = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(now)
                val fileName = "CosIcons_PackBackup_$stamp.zip"
                val dstFile = File(RootDeployer.folderBackupsDir(context), fileName)

                val metaProps = """
                    source_mode=NORMAL
                    display_time=$displayTime
                    app_count=${allPkgs.size}
                    pack_style=${packStyle.name}
                    use_monet=${packStyle.isMonet}
                    corner_preset=${cornerPreset.name}
                """.trimIndent() + "\n"

                ZipOutputStream(FileOutputStream(dstFile)).use { zos ->
                    zos.putNextEntry(ZipEntry("backup_meta.properties"))
                    zos.write(metaProps.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    for (sub in listOf("dark", "art_plus", "monet")) {
                        val writtenNames = HashSet<String>()
                        File(stageRoot, sub).listFiles()?.filter { it.isFile && it.extension == "png" }
                            ?.sortedBy { it.name }
                            ?.forEach { png ->
                                writtenNames.add(png.name)
                                zos.putNextEntry(ZipEntry("iconpack_stage/$sub/${png.name}"))
                                png.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        File(fallbackDir, sub).listFiles()?.filter { it.isFile && it.extension == "png" && !writtenNames.contains(it.name) }
                            ?.sortedBy { it.name }
                            ?.forEach { png ->
                                zos.putNextEntry(ZipEntry("iconpack_stage/$sub/${png.name}"))
                                png.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                    }

                    File(stageRoot, "_meta").listFiles()?.filter { it.isFile && it.extension == "properties" }
                        ?.sortedBy { it.name }
                        ?.forEach { propFile ->
                            zos.putNextEntry(ZipEntry("iconpack_stage/_meta/${propFile.name}"))
                            propFile.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }

                    val signerDir = packSignerDir(context)
                    for (fn in listOf("signer.pk8", "signer.der")) {
                        val sf = File(signerDir, fn)
                        if (sf.isFile) {
                            zos.putNextEntry(ZipEntry("companion_pack_signer/$fn"))
                            sf.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }

                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                runCatching {
                    RootDeployer.saveZipFileToDownloads(
                        context = context,
                        srcZip = dstFile,
                        fileName = fileName,
                        displayPath = "${dlDir.absolutePath}/$fileName",
                        allowSuFallback = false,
                    )
                }

                FolderBackupItem(
                    fileName = fileName,
                    displayTime = displayTime,
                    appCount = allPkgs.size,
                    sourceMode = WorkMode.NORMAL,
                )
            } finally {
                fallbackDir.deleteRecursively()
            }
        }
    }

    private fun recoverInstalledApkDrawablesToTemp(
        context: Context,
        installed: InstalledPackStatus,
        targetPkgs: Set<String>,
        fallbackDir: File,
        outAllPkgs: MutableSet<String>,
    ) {
        runCatching {
            val pm = context.packageManager
            val packCtx = context.createPackageContext(COMPANION_PACK_PACKAGE, 0)
            val appFilterId = packCtx.resources.getIdentifier("appfilter", "xml", COMPANION_PACK_PACKAGE)
            if (appFilterId == 0) return
            val hidePhoneMgrTarget = PureIconScanner.isPhoneManagerTargetHiddenBehindShell(pm)
            val pkgToDrawable = HashMap<String, String>()
            packCtx.resources.getXml(appFilterId).use { parser ->
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                        val drawableName = parser.getAttributeValue(null, "drawable").orEmpty()
                        val comp = parser.getAttributeValue(null, "component").orEmpty()
                        if (drawableName.isNotEmpty() &&
                            drawableName != SELF_PLACEHOLDER_DRAWABLE &&
                            comp.startsWith("ComponentInfo{") && comp.endsWith("}")
                        ) {
                            val rawPkg = comp.substring(14, comp.length - 1).substringBefore('/')
                            val pkg = if (hidePhoneMgrTarget && rawPkg == PureIconScanner.PKG_PHONE_MANAGER_TARGET) {
                                PureIconScanner.PKG_PHONE_MANAGER_SHELL
                            } else {
                                rawPkg
                            }
                            if (targetPkgs.contains(pkg) && !pkgToDrawable.containsKey(pkg)) {
                                pkgToDrawable[pkg] = drawableName
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
            if (pkgToDrawable.isEmpty()) return
            val baseCfg = packCtx.resources.configuration
            val lightCtx = packCtx.createConfigurationContext(
                Configuration(baseCfg).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
                },
            )
            val nightCtx = packCtx.createConfigurationContext(
                Configuration(baseCfg).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                },
            )

            fun renderRes240(resCtx: Context, resId: Int): Bitmap? {
                val d = runCatching { resCtx.resources.getDrawable(resId, null) }.getOrNull() ?: return null
                val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                d.setBounds(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
                d.draw(c)
                return out
            }

            val lastApkUpdateMs = resolveLastApkUpdateMs(context)

            fun writeRecoveredPng(bmp: Bitmap, outFile: File) {
                writePng(bmp, outFile)
                if (lastApkUpdateMs > 0L) {
                    runCatching { outFile.setLastModified(lastApkUpdateMs) }
                }
            }

            for ((pkg, drawableName) in pkgToDrawable) {
                val resId = packCtx.resources.getIdentifier(drawableName, "drawable", COMPANION_PACK_PACKAGE)
                if (resId == 0) continue
                if (installed.packStyle.isMonet) {
                    if (File(fallbackDir, "monet/$pkg.png").isFile) continue
                    renderRes240(lightCtx, resId)?.let { raw ->
                        val mask = extractMonetAlphaMask240(raw)
                        writeRecoveredPng(mask, File(File(fallbackDir, "monet"), "$pkg.png"))
                        if (mask !== raw) mask.recycle()
                        raw.recycle()
                        outAllPkgs.add(pkg)
                    }
                } else {
                    if (pkg in installed.artPlusPackages && !File(fallbackDir, "art_plus/$pkg.png").isFile) {
                        renderRes240(lightCtx, resId)?.let { artBmp ->
                            writeRecoveredPng(artBmp, File(File(fallbackDir, "art_plus"), "$pkg.png"))
                            artBmp.recycle()
                            outAllPkgs.add(pkg)
                        }
                    }
                    if (pkg in installed.darkPackages && !File(fallbackDir, "dark/$pkg.png").isFile) {
                        renderRes240(nightCtx, resId)?.let { darkBmp ->
                            writeRecoveredPng(darkBmp, File(File(fallbackDir, "dark"), "$pkg.png"))
                            darkBmp.recycle()
                            outAllPkgs.add(pkg)
                        }
                    }
                }
            }
        }
    }

    fun importLocalBackupIntoPackStage(context: Context, fileName: String): Result<NormalPackImportSummary> {
        return runCatching {
            val file = File(RootDeployer.folderBackupsDir(context), File(fileName).name)
            require(file.isFile) { "备份文件不存在" }
            file.inputStream().use { importBackupStreamIntoPackStage(context, it) }
        }
    }

    fun importUriBackupIntoPackStage(context: Context, uri: Uri): Result<NormalPackImportSummary> {
        return runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw RuntimeException("无法打开所选备份文件")
            stream.use { importBackupStreamIntoPackStage(context, it) }
        }
    }

    private fun importBackupStreamIntoPackStage(
        context: Context,
        inputStream: InputStream,
    ): NormalPackImportSummary {
        val selfPkg = context.packageName
        val hidePhoneMgrTarget = PureIconScanner.isPhoneManagerTargetHiddenBehindShell(context.packageManager)
        fun normalizePkg(rawPkg: String): String =
            if (hidePhoneMgrTarget && rawPkg == PureIconScanner.PKG_PHONE_MANAGER_TARGET) {
                PureIconScanner.PKG_PHONE_MANAGER_SHELL
            } else {
                rawPkg
            }
        val stageRoot = packStageRoot(context)
        val rootUxTemp = File(context.cacheDir, "pack_import_ux_temp").apply {
            deleteRecursively()
            mkdirs()
        }
        var rawMetaPackStyle: String? = null
        var legacyMetaUseMonet: Boolean? = null
        var restoredCorner: IconPackCornerPreset? = null
        val importedPkgs = HashSet<String>()
        var importedDark = false
        var importedArt = false
        var importedMonet = false
        var restoredSignerPk8: ByteArray? = null
        var restoredSignerDer: ByteArray? = null
        val rootAllowedNames = setOf("nsd.png", "rec_night.png", "recfg.png", "recbg.png", "monochrome.png")

        try {
            ZipInputStream(inputStream.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normName = entry.name.replace('\\', '/').trimStart('/')
                        if (normName == "backup_meta.properties") {
                            val props = Properties()
                            props.load(zis)
                            legacyMetaUseMonet = props.getProperty("use_monet")?.toBooleanStrictOrNull()
                            rawMetaPackStyle = props.getProperty("pack_style")?.takeIf { it.isNotBlank() }
                            props.getProperty("corner_preset")?.let { c ->
                                restoredCorner = IconPackCornerPreset.fromStoredName(c)
                            }
                        } else if (normName == "companion_pack_signer/signer.pk8") {
                            restoredSignerPk8 = zis.readBytes()
                        } else if (normName == "companion_pack_signer/signer.der") {
                            restoredSignerDer = zis.readBytes()
                        } else {
                            val segs = normName.split('/').filter { it.isNotEmpty() && it != ".." }
                            if (segs.size >= 3 && segs[0] == "iconpack_stage") {
                                val sub = segs[1]
                                val leaf = segs.last()
                                if ((sub == "dark" || sub == "art_plus" || sub == "monet") && leaf.endsWith(".png")) {
                                    val pkg = normalizePkg(leaf.removeSuffix(".png"))
                                    if (pkg.contains('.') && RootDeployer.isUserIconPackage(pkg, selfPkg)) {
                                        val dst = File(File(stageRoot, sub).apply { mkdirs() }, "$pkg.png")
                                        FileOutputStream(dst).use { zis.copyTo(it) }
                                        importedPkgs.add(pkg)
                                        when (sub) {
                                            "monet" -> importedMonet = true
                                            "dark" -> importedDark = true
                                            "art_plus" -> importedArt = true
                                        }
                                    }
                                } else if (sub == "_meta" && leaf.endsWith(".properties")) {
                                    val pkg = normalizePkg(leaf.removeSuffix(".properties"))
                                    if (pkg.contains('.') && RootDeployer.isUserIconPackage(pkg, selfPkg)) {
                                        val dst = File(File(stageRoot, "_meta").apply { mkdirs() }, "$pkg.properties")
                                        FileOutputStream(dst).use { zis.copyTo(it) }
                                    }
                                }
                            } else if (segs.size >= 2 && normName.endsWith(".png")) {
                                val pngName = segs.last()
                                val pkg = normalizePkg(segs[segs.size - 2])
                                if (rootAllowedNames.contains(pngName) && pkg.contains('.') &&
                                    pkg != "uxicons" && RootDeployer.isUserIconPackage(pkg, selfPkg)
                                ) {
                                    val pkgDir = File(rootUxTemp, pkg).apply { mkdirs() }
                                    FileOutputStream(File(pkgDir, pngName)).use { zis.copyTo(it) }
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val pk8 = restoredSignerPk8
            val der = restoredSignerDer
            if (pk8 != null && der != null) {
                runCatching {
                    validateSignerKeyPair(pk8, der)
                    synchronized(signerLock) {
                        val dir = packSignerDir(context)
                        File(dir, "signer.pk8").writeBytes(pk8)
                        File(dir, "signer.der").writeBytes(der)
                    }
                }
            }

            // Convert ROOT backup / module entries (uxicons/<pkg>/*.png) into Normal Mode iconpack_stage
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            rootUxTemp.listFiles()?.filter { it.isDirectory }?.forEach { pdir ->
                val pkg = pdir.name
                val nsdFile = File(pdir, "nsd.png")
                val recNightFile = File(pdir, "rec_night.png")
                if (recNightFile.isFile || nsdFile.isFile) {
                    val recNightBmp = if (recNightFile.isFile) SafeBitmaps.decodeFile(recNightFile, maxEdge = 1024) else null
                    val nsdBmp = if (recNightBmp == null && nsdFile.isFile) SafeBitmaps.decodeFile(nsdFile, maxEdge = 1024) else null
                    val srcDarkBmp = recNightBmp ?: nsdBmp
                    if (srcDarkBmp != null) {
                        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(out)
                        if (recNightBmp != null) {
                            UnifiedIconComposer.drawOfficialDarkPlate(canvas, ICON_SIZE_PX, ICON_SIZE_PX)
                        }
                        canvas.drawBitmap(srcDarkBmp, null, RectF(0f, 0f, 240f, 240f), paint)
                        srcDarkBmp.recycle()
                        writePng(out, File(modeDir(context, IconTargetMode.DARK), "$pkg.png"))
                        out.recycle()
                        importedPkgs.add(pkg)
                        importedDark = true
                    }
                }

                val recFgFile = File(pdir, "recfg.png")
                if (recFgFile.isFile) {
                    SafeBitmaps.decodeFile(recFgFile, maxEdge = 1024)?.let { fg ->
                        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(out)
                        val recBgFile = File(pdir, "recbg.png")
                        val bg = if (recBgFile.isFile) SafeBitmaps.decodeFile(recBgFile, maxEdge = 1024) else null
                        if (bg != null) {
                            canvas.drawBitmap(bg, null, RectF(0f, 0f, 240f, 240f), paint)
                            bg.recycle()
                        } else {
                            canvas.drawColor(0xFFFBFBFB.toInt())
                        }
                        canvas.drawBitmap(fg, null, RectF(0f, 0f, 240f, 240f), paint)
                        fg.recycle()
                        writePng(out, File(modeDir(context, IconTargetMode.ART_PLUS), "$pkg.png"))
                        out.recycle()
                        importedPkgs.add(pkg)
                        importedArt = true
                    }
                }

                val monoFile = File(pdir, "monochrome.png")
                if (monoFile.isFile) {
                    SafeBitmaps.decodeFile(monoFile, maxEdge = 1024)?.let { rawMono ->
                        val w = rawMono.width
                        val h = rawMono.height
                        val insetX = (w * 25f / 240f).roundToInt().coerceIn(0, w / 4)
                        val insetY = (h * 25f / 240f).roundToInt().coerceIn(0, h / 4)
                        val cropW = (w - insetX * 2).coerceAtLeast(1)
                        val cropH = (h - insetY * 2).coerceAtLeast(1)
                        val cropped = Bitmap.createBitmap(rawMono, insetX, insetY, cropW, cropH)
                        val mask240 = Bitmap.createScaledBitmap(cropped, ICON_SIZE_PX, ICON_SIZE_PX, true)
                        writePng(mask240, File(modeDir(context, IconTargetMode.MONET), "$pkg.png"))
                        if (mask240 !== cropped) mask240.recycle()
                        if (cropped !== rawMono) cropped.recycle()
                        rawMono.recycle()
                        importedPkgs.add(pkg)
                        importedMonet = true
                    }
                }
            }

            require(importedPkgs.isNotEmpty()) { "备份文件内未找到有效的图标数据" }
            val candidateStyle: IconPackStyle? = when {
                rawMetaPackStyle != null -> IconPackStyle.fromStoredName(rawMetaPackStyle, legacyMetaUseMonet == true)
                legacyMetaUseMonet == true -> IconPackStyle.MONET
                legacyMetaUseMonet == false -> when {
                    importedArt && !importedDark -> IconPackStyle.ART_PLUS
                    importedDark && !importedArt -> IconPackStyle.DARK
                    else -> null
                }
                else -> null
            }
            val restoredPackStyle = candidateStyle?.takeIf { st ->
                when (st) {
                    IconPackStyle.DARK -> importedDark
                    IconPackStyle.ART_PLUS -> importedArt
                    IconPackStyle.MONET -> importedMonet
                }
            }
            val legacyDisallowMonet = rawMetaPackStyle == null && legacyMetaUseMonet == false
            return NormalPackImportSummary(
                appCount = importedPkgs.size,
                restoredPackStyle = restoredPackStyle,
                restoredCornerPreset = restoredCorner,
                importedDark = importedDark,
                importedArt = importedArt,
                importedMonet = importedMonet,
                legacyDisallowMonet = legacyDisallowMonet,
            )
        } finally {
            rootUxTemp.deleteRecursively()
        }
    }
}
