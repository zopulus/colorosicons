package io.github.zopulus.cosicons.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.util.TypedValue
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
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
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

@Immutable
data class InstalledPackStatus(
    val isInstalled: Boolean = true,
    val useMonet: Boolean = false,
    val cornerPreset: IconPackCornerPreset? = null,
    val packages: Set<String> = emptySet(),
    val darkPackages: Set<String> = emptySet(),
    val artPlusPackages: Set<String> = emptySet(),
    val monetPackages: Set<String> = emptySet(),
    val versionCode: Long = 0L,
    val isListedBySystem: Boolean? = null,
) {
    fun adaptedPackagesFor(mode: IconTargetMode): Set<String> = when (mode) {
        IconTargetMode.DARK -> if (!useMonet) darkPackages else emptySet()
        IconTargetMode.ART_PLUS -> if (!useMonet) artPlusPackages else emptySet()
        IconTargetMode.MONET -> if (useMonet) monetPackages else emptySet()
    }
}

data class NormalPackImportSummary(
    val appCount: Int,
    val restoredUseMonet: Boolean? = null,
    val restoredCornerPreset: IconPackCornerPreset? = null,
    val importedDarkOrArt: Boolean = false,
    val importedMonet: Boolean = false,
)

internal data class AppFilterItemEntry(
    val component: String,
    val drawableName: String,
    val modesTag: String = "",
    val isCalendarPrefix: Boolean = false,
)

/**
 * Self-contained Icon Pack engine allowing **this APK itself (`io.github.zopulus.cosicons`)**
 * to serve directly as a native ColorOS 17 (`OplusIconPackManager` / `OplusIconPackUtil`) and
 * standard Android (`ADW` / `Nova` / `Go`) icon pack without installing any separate companion app.
 *
 * Supports automatic system Light / Dark mode switching (`CONFIG_UI_MODE` `0x0200`):
 * - When `useMonet == false`: Light mode displays staged `ART+` icons (`drawable-nodpi`), Dark mode
 *   displays staged `暗色` icons (`drawable-night-nodpi`), and apps staged in only one mode display
 *   their unhooked original app icon in the opposite mode so neither style leaks into the wrong mode.
 * - When `useMonet == true`: Light & Dark modes dynamically switch between Light Monet and Dark Monet.
 */
object CompanionIconPackBuilder {

    private const val ICON_SIZE_PX = 240
    private const val ZIPALIGN_EXTRA_HEADER_ID = 0xD935
    // Must be >= 1980-01-02 in all timezones so OpenJDK/ART ZipEntry.setTime() uses pure 32-bit DOS time
    // instead of injecting a 9-byte 0x5455 Extended Timestamp extra header that shifts 16KB .so alignment.
    private const val DOS_SAFE_TIMESTAMP_MS = 347_155_200_000L // 1981-01-01T00:00:00Z
    private const val DYNAMIC_DRAWABLE_PREFIX = "ic_pack_u"
    private const val GLOBAL_SHAPE_MASK_DRAWABLE = "ic_pack_umask"
    private const val GLOBAL_SHAPE_SCALE_FACTOR = "1.04"
    private const val DYNAMIC_LIGHT_PATH_PREFIX = "res/drawable-nodpi/ic_pack_u"
    private const val DYNAMIC_NIGHT_PATH_PREFIX = "res/drawable-night-nodpi/ic_pack_u"
    private const val SELF_PLACEHOLDER_DRAWABLE = "ic_pack_self"
    private const val ANDROID_ATTR_VERSION_CODE = 0x0101021b
    private const val SPEC_PUBLIC_UI_MODE = 0x40000200 // SPEC_PUBLIC (0x40000000) | ActivityInfo.CONFIG_UI_MODE (0x0200)

    private val DYNAMIC_CALENDAR_PACKAGES = setOf(
        "com.coloros.calendar",
        "com.oplus.calendar",
        "com.oneplus.calendar",
        "com.android.calendar",
        "com.google.android.calendar",
    )

    fun isDynamicCalendarPackage(pkg: String): Boolean =
        DYNAMIC_CALENDAR_PACKAGES.contains(pkg.lowercase(Locale.US))

    private fun packStageRoot(context: Context): File =
        File(context.filesDir, "iconpack_stage").apply { mkdirs() }

    private fun modeDir(context: Context, mode: IconTargetMode): File =
        File(packStageRoot(context), mode.name.lowercase()).apply { mkdirs() }

    fun scanPackStage(context: Context): StagedByMode {
        fun scanMode(mode: IconTargetMode): Set<String> {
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
        val lastApkUpdateMs = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)

        fun scanPendingFor(mode: IconTargetMode): Set<String> {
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
                darkCustomArtwork = props.getProperty("dark_custom")?.toBooleanStrictOrNull() == true,
                artCustomArtwork = props.getProperty("art_custom")?.toBooleanStrictOrNull() == true,
                monetCustomArtwork = props.getProperty("monet_custom")?.toBooleanStrictOrNull() == true,
            )
        }.getOrDefault(StagedPkgMeta())
    }

    fun savePackStageMeta(
        context: Context,
        pkg: String,
        mode: IconTargetMode,
        safeRatio: Float?,
        brandTintWhite: Boolean?,
        customArtwork: Boolean = false,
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
                props.setProperty("dark_custom", customArtwork.toString())
            }
            IconTargetMode.ART_PLUS -> {
                if (safeRatio != null) props.setProperty("art_ratio", safeRatio.toString())
                props.setProperty("art_custom", customArtwork.toString())
            }
            IconTargetMode.MONET -> {
                if (safeRatio != null) props.setProperty("monet_ratio", safeRatio.toString())
                props.setProperty("monet_custom", customArtwork.toString())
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

    fun removePackStagedPackages(
        context: Context,
        packages: Collection<String>,
        mode: IconTargetMode? = null,
    ) {
        val modes = if (mode != null) listOf(mode) else IconTargetMode.entries
        for (m in modes) {
            val d = File(packStageRoot(context), m.name.lowercase())
            if (!d.isDirectory) continue
            for (pkg in packages) {
                File(d, "$pkg.png").delete()
            }
        }
    }

    fun clearPackStage(context: Context, mode: IconTargetMode? = null) {
        if (mode == null) {
            packStageRoot(context).deleteRecursively()
            packStageRoot(context).mkdirs()
        } else {
            val d = modeDir(context, mode)
            d.deleteRecursively()
            d.mkdirs()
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

    /**
     * Renders the target app's true unhooked original icon at 240x240 directly from its APK resources
     * (via [PureIconScanner.extractRawLayers]), so apps staged in only one mode (e.g. ART+ only or Dark only)
     * cleanly display their original app icon when the system switches to the other mode.
     */
    private fun renderUnhookedOriginalAppIcon240(context: Context, pkg: String): Bitmap {
        PureIconScanner.extractRawLayers(context, pkg)?.let { layers ->
            val p = layers.preview240
            val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            if (!layers.isAdaptive) {
                // Match ColorOS OplusIconPackDelegate default white plate (#FFFBFBFB) if legacy icon has transparent corners
                val cAlpha = (p.getPixel(0, 0) ushr 24) and 0xFF
                if (cAlpha < 240) {
                    canvas.drawColor(0xFFFBFBFB.toInt())
                }
            }
            val src = if (p.width == ICON_SIZE_PX && p.height == ICON_SIZE_PX) p
            else Bitmap.createScaledBitmap(p, ICON_SIZE_PX, ICON_SIZE_PX, true)
            canvas.drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            if (src !== p) src.recycle()
            layers.recycleAll()
            return out
        }
        val fallback = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        Canvas(fallback).drawColor(0xFFFBFBFB.toInt())
        return fallback
    }

    private fun writePng(bmp: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).buffered().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    /**
     * Queries ColorOS `OplusPackageManager.getIconPackList()` via reflection to verify whether
     * `system_server` currently lists this app in the desktop icon pack picker.
     */
    fun queryColorOsIconPackListMembership(context: Context): Boolean? = runCatching {
        val cls = Class.forName("android.content.pm.OplusPackageManager")
        val instance = cls.getConstructor(Context::class.java).newInstance(context)
        val method = cls.getDeclaredMethod("getIconPackList").apply { isAccessible = true }
        val list = method.invoke(instance) as? List<*> ?: return@runCatching null
        list.any { item ->
            (item as? android.content.pm.ApplicationInfo)?.packageName == context.packageName
        }
    }.getOrNull()

    /**
     * Reads the active icon pack state baked directly into **this application's own `@xml/appfilter`**.
     */
    fun queryInstalledPackStatus(context: Context): InstalledPackStatus {
        val pm = context.packageManager
        val verCode = runCatching { pm.getPackageInfo(context.packageName, 0).longVersionCode }.getOrDefault(0L)
        val listed = queryColorOsIconPackListMembership(context)
        return runCatching {
            val allPkgs = HashSet<String>()
            val darkPkgs = HashSet<String>()
            val artPkgs = HashSet<String>()
            val monetPkgs = HashSet<String>()
            var useMonet = false
            var detectedCorner: IconPackCornerPreset? = null
            context.resources.getXml(R.xml.appfilter).use { parser ->
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "resources" -> {
                                val styleAttr = parser.getAttributeValue(null, "cosicons_style")
                                    ?: parser.getAttributeValue(null, "cosicons_mode")
                                useMonet = styleAttr == "MONET"
                                if (styleAttr != "INITIAL") {
                                    parser.getAttributeValue(null, "cosicons_corner")?.let { c ->
                                        detectedCorner = IconPackCornerPreset.fromStoredName(c)
                                    }
                                }
                            }
                            "item", "calendar" -> {
                                val isCal = parser.name == "calendar"
                                val refName = if (isCal) {
                                    parser.getAttributeValue(null, "prefix").orEmpty()
                                } else {
                                    parser.getAttributeValue(null, "drawable").orEmpty()
                                }
                                val comp = parser.getAttributeValue(null, "component").orEmpty()
                                val modesAttr = parser.getAttributeValue(null, "modes").orEmpty()
                                if (refName.isNotEmpty() &&
                                    refName != SELF_PLACEHOLDER_DRAWABLE &&
                                    comp.startsWith("ComponentInfo{") && comp.endsWith("}")
                                ) {
                                    val inner = comp.substring(14, comp.length - 1)
                                    val pkg = inner.substringBefore('/')
                                    if (RootDeployer.isUserIconPackage(pkg, context.packageName)) {
                                        allPkgs.add(pkg)
                                        if (modesAttr.isEmpty()) {
                                            if (useMonet) monetPkgs.add(pkg) else {
                                                darkPkgs.add(pkg)
                                                artPkgs.add(pkg)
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
                isInstalled = true,
                useMonet = useMonet,
                cornerPreset = detectedCorner,
                packages = allPkgs,
                darkPackages = darkPkgs,
                artPlusPackages = artPkgs,
                monetPackages = monetPkgs,
                versionCode = verCode,
                isListedBySystem = listed,
            )
        }.getOrElse {
            InstalledPackStatus(
                isInstalled = true,
                versionCode = verCode,
                isListedBySystem = listed,
            )
        }
    }

    /**
     * Builds a self-updating APK of **this application itself (`io.github.zopulus.cosicons`)**
     * with automatic Day/Night (`drawable-nodpi` + `drawable-night-nodpi`) configuration switching:
     * - When [useMonet] is `true`: packs staged Monet icons with Light Monet for day and Dark Monet for night.
     * - When [useMonet] is `false`: packs staged ART+ icons for day (`notnight`) and Dark icons for night,
     *   using the unhooked original app icon whenever only one of the two modes was staged for an app.
     */
    fun buildSignedIconPackApk(
        context: Context,
        useMonet: Boolean,
        cornerPreset: IconPackCornerPreset,
        overrideStyleTag: String? = null,
        hydrateMissingFromInstalled: Boolean = true,
    ): Result<File> = runCatching {
        val sourceApk = File(context.applicationInfo.sourceDir)
        require(sourceApk.isFile) { "无法读取当前应用安装包路径" }

        if (hydrateMissingFromInstalled && overrideStyleTag != "INITIAL") {
            val installed = queryInstalledPackStatus(context)
            if (installed.packages.isNotEmpty() && installed.useMonet == useMonet) {
                val stagedNow = scanPackStage(context)
                val missing = if (useMonet) {
                    installed.monetPackages - stagedNow.monet
                } else {
                    (installed.darkPackages - stagedNow.dark) + (installed.artPlusPackages - stagedNow.artPlus)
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

        val appFilterEntryPath = TypedValue().let { tv ->
            context.resources.getValue(R.xml.appfilter, tv, true)
            tv.string?.toString()?.takeIf { it.isNotBlank() } ?: "res/xml/appfilter.xml"
        }
        val selfDrawableEntryPath = runCatching {
            TypedValue().let { tv ->
                context.resources.getValue(R.drawable.ic_pack_self, tv, true)
                tv.string?.toString()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()

        val pm = context.packageManager
        val drawableNames = ArrayList<String>()
        val lightPaths = ArrayList<String>()
        val lightPayloads = ArrayList<ByteArray>()
        val nightPaths = ArrayList<String>()
        val nightPayloads = ArrayList<ByteArray>()
        val appFilterItems = ArrayList<AppFilterItemEntry>()

        val maskPath240 = cornerPreset.createScaledMaskPath(ICON_SIZE_PX.toFloat())
        val selfLightLogoBytes = renderPackLogoPngBytes(context, maskPath240, nightMode = false)
        val selfNightLogoBytes = renderPackLogoPngBytes(context, maskPath240, nightMode = true)
        val selfComp = ComponentName(context.packageName, "${context.packageName}.MainActivity").flattenToString()

        // Global shape mask for unadapted desktop icons when Hyperellipse or Circle is selected
        val globalMaskName: String? = if (cornerPreset != IconPackCornerPreset.ROUNDED_RECT) {
            val maskBytes = buildInverseShapeMaskPngBytes(cornerPreset, sizePx = 200)
            drawableNames.add(GLOBAL_SHAPE_MASK_DRAWABLE)
            lightPaths.add("res/drawable-nodpi/$GLOBAL_SHAPE_MASK_DRAWABLE.png")
            lightPayloads.add(maskBytes)
            nightPaths.add("res/drawable-night-nodpi/$GLOBAL_SHAPE_MASK_DRAWABLE.png")
            nightPayloads.add(maskBytes)
            GLOBAL_SHAPE_MASK_DRAWABLE
        } else {
            null
        }

        fun appendAppLauncherComponents(
            pkg: String,
            resName: String,
            modesTag: String,
            isCalendarPrefix: Boolean = false,
        ) {
            val launchIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg)
            val activities = runCatching { pm.queryIntentActivities(launchIntent, 0) }.getOrNull().orEmpty()
            if (activities.isNotEmpty()) {
                val emitted = HashSet<String>()
                for (ri in activities) {
                    val actName = ri.activityInfo?.name ?: continue
                    val compStr = ComponentName(pkg, actName).flattenToString()
                    if (emitted.add(compStr)) {
                        appFilterItems.add(AppFilterItemEntry("ComponentInfo{$compStr}", resName, modesTag, isCalendarPrefix))
                    }
                }
            } else {
                appFilterItems.add(AppFilterItemEntry("ComponentInfo{$pkg}", resName, modesTag, isCalendarPrefix))
            }
        }

        var adaptedIndex = 0
        var calendarIndex = 0
        if (useMonet) {
            val lightBgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_accent1_100) }.getOrDefault(0xFFE2ECF5.toInt())
            val lightFgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_accent1_700) }.getOrDefault(0xFF3E546D.toInt())
            val darkBgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_neutral1_800) }.getOrDefault(0xFF262D35.toInt())
            val darkFgColor = runCatching { ContextCompat.getColor(context, android.R.color.system_accent1_200) }.getOrDefault(0xFFB8CFE8.toInt())

            val monetFiles = modeDir(context, IconTargetMode.MONET).listFiles()
                ?.filter { it.isFile && it.extension == "png" }
                ?.sortedBy { it.nameWithoutExtension }
                .orEmpty()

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
                val meta = if (isDynamicCalendarPackage(pkg)) loadPackStageMeta(context, pkg) else null
                if (meta != null && !meta.monetCustomArtwork) {
                    calendarIndex += 1
                    val calPrefix = String.format("%scal%02d_", DYNAMIC_DRAWABLE_PREFIX, calendarIndex)
                    val savedRatio = meta.monetRatio ?: 0.72f
                    val scale = (savedRatio / 0.72f).coerceIn(0.70f, 1.25f)
                    for (day in 1..31) {
                        val alphaBmp = renderDynamicCalendarMonetAlpha240(day, scale)
                        val (lb, nb) = try {
                            val lightBmp = bakeMonetVariant240(alphaBmp, lightBgColor, lightFgColor)
                            val darkBmp = bakeMonetVariant240(alphaBmp, darkBgColor, darkFgColor)
                            val lBytes = try { maskBitmapToPngBytes(lightBmp, maskPath240) } finally { lightBmp.recycle() }
                            val nBytes = try { maskBitmapToPngBytes(darkBmp, maskPath240) } finally { darkBmp.recycle() }
                            lBytes to nBytes
                        } finally {
                            alphaBmp.recycle()
                        }
                        val dayResName = "$calPrefix$day"
                        drawableNames.add(dayResName)
                        lightPaths.add("res/drawable-nodpi/$dayResName.png")
                        lightPayloads.add(lb)
                        nightPaths.add("res/drawable-night-nodpi/$dayResName.png")
                        nightPayloads.add(nb)
                    }
                    val todayDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH).coerceIn(1, 31)
                    appendAppLauncherComponents(pkg, calPrefix, "MONET", isCalendarPrefix = true)
                    appendAppLauncherComponents(pkg, "$calPrefix$todayDay", "MONET", isCalendarPrefix = false)
                    return@forEach
                }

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
            val artMap = modeDir(context, IconTargetMode.ART_PLUS).listFiles()
                ?.filter { it.isFile && it.extension == "png" }
                ?.associateBy { it.nameWithoutExtension }
                .orEmpty()
            val darkMap = modeDir(context, IconTargetMode.DARK).listFiles()
                ?.filter { it.isFile && it.extension == "png" }
                ?.associateBy { it.nameWithoutExtension }
                .orEmpty()
            val allPkgs = (artMap.keys + darkMap.keys).toSortedSet()

            if (!allPkgs.contains(context.packageName)) {
                val selfDynamicName = "${DYNAMIC_DRAWABLE_PREFIX}self"
                drawableNames.add(selfDynamicName)
                lightPaths.add("res/drawable-nodpi/$selfDynamicName.png")
                lightPayloads.add(selfLightLogoBytes)
                nightPaths.add("res/drawable-night-nodpi/$selfDynamicName.png")
                nightPayloads.add(selfNightLogoBytes)
                appFilterItems.add(AppFilterItemEntry("ComponentInfo{$selfComp}", selfDynamicName))
            }

            for (pkg in allPkgs) {
                val artFile = artMap[pkg]
                val darkFile = darkMap[pkg]
                val calMeta = if (isDynamicCalendarPackage(pkg) && (artFile != null || darkFile != null)) {
                    loadPackStageMeta(context, pkg)
                } else {
                    null
                }
                if (calMeta != null && !calMeta.artCustomArtwork && !calMeta.darkCustomArtwork) {
                    val hasArt = artFile != null
                    val hasDark = darkFile != null
                    val modesTag = when {
                        hasArt && hasDark -> "DARK,ART_PLUS"
                        hasDark -> "DARK"
                        else -> "ART_PLUS"
                    }
                    val lightScale = ((calMeta.artRatio ?: 0.72f) / 0.72f).coerceIn(0.70f, 1.25f)
                    val darkScale = ((calMeta.darkRatio ?: 0.72f) / 0.72f).coerceIn(0.70f, 1.25f)
                    calendarIndex += 1
                    val calPrefix = String.format("%scal%02d_", DYNAMIC_DRAWABLE_PREFIX, calendarIndex)
                    for (day in 1..31) {
                        val lightCalBmp = renderDynamicCalendarColor240(day, nightMode = false, scale = lightScale)
                        val nightCalBmp = if (hasDark) {
                            renderDynamicCalendarColor240(day, nightMode = true, scale = darkScale)
                        } else {
                            renderDynamicCalendarColor240(day, nightMode = false, scale = lightScale)
                        }
                        val lb = try { maskBitmapToPngBytes(lightCalBmp, maskPath240) } finally { lightCalBmp.recycle() }
                        val nb = try { maskBitmapToPngBytes(nightCalBmp, maskPath240) } finally { nightCalBmp.recycle() }
                        val dayResName = "$calPrefix$day"
                        drawableNames.add(dayResName)
                        lightPaths.add("res/drawable-nodpi/$dayResName.png")
                        lightPayloads.add(lb)
                        nightPaths.add("res/drawable-night-nodpi/$dayResName.png")
                        nightPayloads.add(nb)
                    }
                    val todayDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH).coerceIn(1, 31)
                    appendAppLauncherComponents(pkg, calPrefix, modesTag, isCalendarPrefix = true)
                    appendAppLauncherComponents(pkg, "$calPrefix$todayDay", modesTag, isCalendarPrefix = false)
                    continue
                }

                val artBmp = artFile?.let { SafeBitmaps.decodeFile(it, maxEdge = 1024) }
                val darkBmp = darkFile?.let { SafeBitmaps.decodeFile(it, maxEdge = 1024) }
                if (artBmp == null && darkBmp == null) continue

                var origBmp: Bitmap? = null
                fun getOrLoadOrig(): Bitmap {
                    origBmp?.let { return it }
                    return renderUnhookedOriginalAppIcon240(context, pkg).also { origBmp = it }
                }

                val (lightBytes, nightBytes) = try {
                    val effectiveLightBmp = artBmp ?: getOrLoadOrig()
                    val effectiveNightBmp = darkBmp ?: getOrLoadOrig()
                    maskBitmapToPngBytes(effectiveLightBmp, maskPath240) to
                        maskBitmapToPngBytes(effectiveNightBmp, maskPath240)
                } finally {
                    artBmp?.recycle()
                    darkBmp?.recycle()
                    origBmp?.recycle()
                }

                val modesTag = when {
                    artBmp != null && darkBmp != null -> "DARK,ART_PLUS"
                    darkBmp != null -> "DARK"
                    else -> "ART_PLUS"
                }
                adaptedIndex += 1
                val resName = String.format("%s%04d", DYNAMIC_DRAWABLE_PREFIX, adaptedIndex)
                drawableNames.add(resName)
                lightPaths.add("res/drawable-nodpi/$resName.png")
                lightPayloads.add(lightBytes)
                nightPaths.add("res/drawable-night-nodpi/$resName.png")
                nightPayloads.add(nightBytes)
                appendAppLauncherComponents(pkg, resName, modesTag)
            }
        }

        if (drawableNames.isEmpty()) {
            val anchorName = "${DYNAMIC_DRAWABLE_PREFIX}0000"
            drawableNames.add(anchorName)
            lightPaths.add("res/drawable-nodpi/$anchorName.png")
            lightPayloads.add(selfLightLogoBytes)
            nightPaths.add("res/drawable-night-nodpi/$anchorName.png")
            nightPayloads.add(selfNightLogoBytes)
        }

        val signerPk8 = context.assets.open("self_signer.pk8").use { it.readBytes() }
        val signerDer = context.assets.open("self_signer.der").use { it.readBytes() }

        val outDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
        val unsignedApk = File(outDir, "unsigned_self_pack.apk")
        val signedApk = File(outDir, "CosIcons_SelfIconPack.apk")
        unsignedApk.delete()
        signedApk.delete()

        patchApkFile(
            sourceApk = sourceApk,
            unsignedOutApk = unsignedApk,
            appFilterEntryPath = appFilterEntryPath,
            selfDrawableEntryPath = selfDrawableEntryPath,
            selfDrawablePngBytes = selfLightLogoBytes,
            useMonet = useMonet,
            cornerPreset = cornerPreset,
            overrideStyleTag = overrideStyleTag,
            globalMaskDrawable = globalMaskName,
            newDrawableNames = drawableNames,
            newLightPaths = lightPaths,
            newLightPayloads = lightPayloads,
            newNightPaths = nightPaths,
            newNightPayloads = nightPayloads,
            appFilterItems = appFilterItems,
        )

        signApkV1V2V3(unsignedApk, signedApk, signerPk8, signerDer)
        unsignedApk.delete()

        context.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("pending_self_pack_toast", true)
            .apply()

        signedApk
    }

    internal fun patchApkFile(
        sourceApk: File,
        unsignedOutApk: File,
        appFilterEntryPath: String,
        selfDrawableEntryPath: String?,
        selfDrawablePngBytes: ByteArray?,
        useMonet: Boolean,
        cornerPreset: IconPackCornerPreset,
        overrideStyleTag: String? = null,
        globalMaskDrawable: String? = null,
        newDrawableNames: List<String>,
        newLightPaths: List<String>,
        newLightPayloads: List<ByteArray>,
        newNightPaths: List<String>,
        newNightPayloads: List<ByteArray>,
        appFilterItems: List<AppFilterItemEntry>,
    ) {
        val styleName = overrideStyleTag ?: if (useMonet) "MONET" else "DAY_NIGHT"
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

        ZipFile(sourceApk).use { zf ->
            val origArscEntry = zf.getEntry("resources.arsc")
                ?: error("sourceDir missing resources.arsc")
            val origArscBytes = zf.getInputStream(origArscEntry).use { it.readBytes() }
            val patchedArscBytes = patchResourcesArscWithPackDrawables(
                origArscBytes = origArscBytes,
                newDrawableNames = newDrawableNames,
                newLightPaths = newLightPaths,
                newNightPaths = newNightPaths,
            )

            val origManifestEntry = zf.getEntry("AndroidManifest.xml")
                ?: error("sourceDir missing AndroidManifest.xml")
            val origManifestBytes = zf.getInputStream(origManifestEntry).use { it.readBytes() }
            val patchedManifestBytes = bumpBinaryManifestVersionCode(origManifestBytes)

            FileOutputStream(unsignedOutApk).use { fos ->
                val counting = CountingOutputStream(fos)
                ZipOutputStream(counting).use { zos ->
                    // 1. 4-byte aligned STORED resources.arsc
                    putStoredAlignedBytes(zos, counting, "resources.arsc", patchedArscBytes, alignment = 4)
                    // 2. Updated AndroidManifest.xml (+1 versionCode for cache invalidation)
                    putDeflatedBytes(zos, "AndroidManifest.xml", patchedManifestBytes)
                    // 3. Binary AXML @xml/appfilter (read by ColorOS OplusIconPackManager & UXDesign)
                    putDeflatedBytes(zos, appFilterEntryPath, appFilterAxmlBytes)
                    // 4. Plain UTF-8 assets/appfilter.xml (read by OplusIconPackUtil & third-party launchers)
                    putDeflatedBytes(zos, "assets/appfilter.xml", appFilterUtf8Bytes)
                    // 5. Optional updated self placeholder icon PNG
                    if (selfDrawableEntryPath != null && selfDrawablePngBytes != null) {
                        putStoredAlignedBytes(zos, counting, selfDrawableEntryPath, selfDrawablePngBytes, alignment = 4)
                    }

                    // 6. Copy all remaining entries from sourceApk preserving 16KB .so alignment & META-INF/services
                    val entries = zf.entries()
                    val copyBuf = ByteArray(65_536)
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val name = e.name
                        if (shouldSkipSourceZipEntry(name, appFilterEntryPath, selfDrawableEntryPath)) continue

                        if (e.method == ZipEntry.STORED) {
                            val align = if (name.endsWith(".so")) 16384 else 4
                            zf.getInputStream(e).use { input ->
                                putStoredAlignedStream(
                                    zos = zos,
                                    counting = counting,
                                    name = name,
                                    size = e.size,
                                    crc = e.crc,
                                    input = input,
                                    alignment = align,
                                    buffer = copyBuf,
                                )
                            }
                        } else {
                            val rawBytes = zf.getInputStream(e).use { it.readBytes() }
                            putDeflatedBytes(zos, name, rawBytes)
                        }
                    }

                    // 7. Append newly generated STORED 4-byte aligned Day (nodpi) & Night (night-nodpi) drawables
                    for (i in newLightPaths.indices) {
                        putStoredAlignedBytes(
                            zos = zos,
                            counting = counting,
                            name = newLightPaths[i],
                            data = newLightPayloads[i],
                            alignment = 4,
                        )
                    }
                    for (i in newNightPaths.indices) {
                        putStoredAlignedBytes(
                            zos = zos,
                            counting = counting,
                            name = newNightPaths[i],
                            data = newNightPayloads[i],
                            alignment = 4,
                        )
                    }
                }
            }
        }
    }

    private fun isDynamicPackDrawablePath(path: String): Boolean =
        path.startsWith(DYNAMIC_LIGHT_PATH_PREFIX) || path.startsWith(DYNAMIC_NIGHT_PATH_PREFIX)

    private fun shouldSkipSourceZipEntry(
        name: String,
        appFilterEntryPath: String,
        selfDrawableEntryPath: String?,
    ): Boolean {
        if (name == "resources.arsc" ||
            name == "AndroidManifest.xml" ||
            name == appFilterEntryPath ||
            name == "assets/appfilter.xml"
        ) return true
        if (selfDrawableEntryPath != null && name == selfDrawableEntryPath) return true
        if (isDynamicPackDrawablePath(name)) return true
        if (name.startsWith("META-INF/")) {
            if (name == "META-INF/MANIFEST.MF" ||
                name.endsWith(".SF") ||
                name.endsWith(".RSA") ||
                name.endsWith(".DSA") ||
                name.endsWith(".EC") ||
                name.startsWith("META-INF/com/android/build/")
            ) return true
        }
        return false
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
            .putBoolean("pending_self_pack_toast", true)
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

    internal fun maskBitmapToPngBytes(src: Bitmap, preset: IconPackCornerPreset): ByteArray =
        maskBitmapToPngBytes(src, preset.createScaledMaskPath(ICON_SIZE_PX.toFloat()))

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

    internal fun renderDynamicCalendarColor240(
        dayOfMonth: Int,
        nightMode: Boolean,
        scale: Float = 1f,
    ): Bitmap {
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (nightMode) {
            UnifiedIconComposer.drawOfficialDarkPlate(canvas, ICON_SIZE_PX, ICON_SIZE_PX)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    ICON_SIZE_PX.toFloat(),
                    0xFFFFFFFF.toInt(),
                    0xFFF4F6F9.toInt(),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat(), bgPaint)
        }

        canvas.save()
        if (kotlin.math.abs(scale - 1f) > 0.005f) {
            canvas.scale(scale, scale, 120f, 120f)
        }

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (nightMode) 0xFFFF5A5F.toInt() else 0xFFFF4D4F.toInt()
        }
        canvas.drawRoundRect(RectF(84f, 49f, 156f, 62f), 6.5f, 6.5f, headerPaint)

        val dayStr = dayOfMonth.coerceIn(1, 31).toString()
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = if (nightMode) 0xFFF2F3F5.toInt() else 0xFF1C1E22.toInt()
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textSize = if (dayStr.length == 1) 104f else 92f
            letterSpacing = if (dayStr.length > 1) -0.03f else 0f
        }
        val bounds = Rect()
        numPaint.getTextBounds(dayStr, 0, dayStr.length, bounds)
        val x = 120f - bounds.exactCenterX()
        val y = 139f - bounds.exactCenterY()
        canvas.drawText(dayStr, x, y, numPaint)
        canvas.restore()
        return out
    }

    internal fun renderDynamicCalendarMonetAlpha240(
        dayOfMonth: Int,
        scale: Float = 1f,
    ): Bitmap {
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.save()
        if (kotlin.math.abs(scale - 1f) > 0.005f) {
            canvas.scale(scale, scale, 120f, 120f)
        }

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xA8000000.toInt()
        }
        canvas.drawRoundRect(RectF(84f, 49f, 156f, 62f), 6.5f, 6.5f, headerPaint)

        val dayStr = dayOfMonth.coerceIn(1, 31).toString()
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = 0xFF000000.toInt()
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textSize = if (dayStr.length == 1) 104f else 92f
            letterSpacing = if (dayStr.length > 1) -0.03f else 0f
        }
        val bounds = Rect()
        numPaint.getTextBounds(dayStr, 0, dayStr.length, bounds)
        val x = 120f - bounds.exactCenterX()
        val y = 139f - bounds.exactCenterY()
        canvas.drawText(dayStr, x, y, numPaint)
        canvas.restore()
        return out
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
            if (item.isCalendarPrefix) {
                sb.append("    <calendar component=\"").append(escapeXml(item.component))
                    .append("\" prefix=\"").append(escapeXml(item.drawableName)).append("\"")
            } else {
                sb.append("    <item component=\"").append(escapeXml(item.component))
                    .append("\" drawable=\"").append(escapeXml(item.drawableName)).append("\"")
            }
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
        val hasCalendarItems = items.any { it.isCalendarPrefix }
        val idxItem = intern("item")
        val idxCalendar = if (hasCalendarItems) intern("calendar") else -1
        val idxComponentAttr = intern("component")
        val idxDrawableAttr = intern("drawable")
        val idxPrefixAttr = if (hasCalendarItems) intern("prefix") else -1
        val idxModesAttr = intern("modes")
        val idxStyleVal = intern(styleName)
        val idxCornerVal = intern(cornerName)

        data class EncodedFilterNode(
            val compIdx: Int,
            val drawOrPrefixIdx: Int,
            val modesIdx: Int,
            val isCalendar: Boolean,
        )

        val encodedItems = items.map { entry ->
            val cIdx = intern(entry.component)
            val dIdx = intern(entry.drawableName)
            val mIdx = if (entry.modesTag.isNotEmpty()) intern(entry.modesTag) else -1
            EncodedFilterNode(cIdx, dIdx, mIdx, entry.isCalendarPrefix)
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
            val tagIdx = if (node.isCalendar) idxCalendar else idxItem
            val refAttrIdx = if (node.isCalendar) idxPrefixAttr else idxDrawableAttr
            val itemAttrs = if (node.modesIdx >= 0) {
                listOf(idxComponentAttr to node.compIdx, refAttrIdx to node.drawOrPrefixIdx, idxModesAttr to node.modesIdx)
            } else {
                listOf(idxComponentAttr to node.compIdx, refAttrIdx to node.drawOrPrefixIdx)
            }
            writeAxmlStartElement(
                out = nodesBaos,
                lineNo = line,
                nameIdx = tagIdx,
                attrs = itemAttrs,
            )
            writeAxmlEndElement(out = nodesBaos, lineNo = line, nameIdx = tagIdx)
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

    internal fun bumpBinaryManifestVersionCode(manifestBytes: ByteArray): ByteArray {
        val copy = manifestBytes.copyOf()
        val buf = ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN)
        if (copy.size < 16 || (buf.getShort(0).toInt() and 0xFFFF) != 0x0003) return copy

        var pos = (buf.getShort(2).toInt() and 0xFFFF)
        var versionCodeAttrStringIdx = -1
        while (pos + 8 <= copy.size) {
            val type = buf.getShort(pos).toInt() and 0xFFFF
            val hdrSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize <= 0 || pos + chunkSize > copy.size) break

            if (type == 0x0180) { // RES_XML_RESOURCE_MAP_TYPE
                val count = (chunkSize - hdrSize) / 4
                for (i in 0 until count) {
                    if (buf.getInt(pos + hdrSize + i * 4) == ANDROID_ATTR_VERSION_CODE) {
                        versionCodeAttrStringIdx = i
                        break
                    }
                }
            } else if (type == 0x0102 && versionCodeAttrStringIdx >= 0) { // First START_ELEMENT = <manifest>
                val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                for (a in 0 until attrCount) {
                    val aOff = pos + 16 + attrStart + a * attrSize
                    if (aOff + 20 > copy.size) break
                    val aNameIdx = buf.getInt(aOff + 4)
                    val dataType = copy[aOff + 15].toInt() and 0xFF
                    if (aNameIdx == versionCodeAttrStringIdx && dataType == 0x10) {
                        val curVer = buf.getInt(aOff + 16)
                        buf.putInt(aOff + 16, (curVer + 1).coerceAtLeast(1))
                        return copy
                    }
                }
                break
            }
            pos += chunkSize
        }
        return copy
    }

    // -----------------------------------------------------------------------
    // Lossless ID-Preserving resources.arsc Dynamic Drawable Appender
    // -----------------------------------------------------------------------

    internal fun patchResourcesArscWithPackDrawables(
        origArscBytes: ByteArray,
        newDrawableNames: List<String>,
        newLightPaths: List<String>,
        newNightPaths: List<String>,
    ): ByteArray {
        require(newDrawableNames.size == newLightPaths.size && newDrawableNames.size == newNightPaths.size)
        val buf = ByteBuffer.wrap(origArscBytes).order(ByteOrder.LITTLE_ENDIAN)
        check((buf.getShort(0).toInt() and 0xFFFF) == 0x0002) { "Invalid resources.arsc header" }
        val tableHdrSize = buf.getShort(2).toInt() and 0xFFFF
        val pkgCount = buf.getInt(8)

        // 1. Decode Global String Pool (chunk at tableHdrSize)
        val globalPoolOffset = tableHdrSize
        check((buf.getShort(globalPoolOffset).toInt() and 0xFFFF) == 0x0001) { "Missing global string pool" }
        val globalPoolSize = buf.getInt(globalPoolOffset + 4)
        val globalStrings = decodeResStringPool(origArscBytes, globalPoolOffset).toMutableList()
        while (globalStrings.isNotEmpty() && isDynamicPackDrawablePath(globalStrings.last())) {
            globalStrings.removeAt(globalStrings.lastIndex)
        }
        val firstLightGlobalIdx = globalStrings.size
        globalStrings.addAll(newLightPaths)
        val firstNightGlobalIdx = globalStrings.size
        globalStrings.addAll(newNightPaths)
        val rebuiltGlobalPool = buildUtf16StringPoolChunk(globalStrings)

        // 2. Patch ResTable_package (0x0200)
        val pkgOffset = globalPoolOffset + globalPoolSize
        check((buf.getShort(pkgOffset).toInt() and 0xFFFF) == 0x0200) { "Missing ResTable_package" }
        val pkgHdrSize = buf.getShort(pkgOffset + 2).toInt() and 0xFFFF
        val pkgOrigSize = buf.getInt(pkgOffset + 4)
        val trailingBytesAfterPkg = origArscBytes.copyOfRange(pkgOffset + pkgOrigSize, origArscBytes.size)

        val typeStringsRel = buf.getInt(pkgOffset + 268)
        val keyStringsRel = buf.getInt(pkgOffset + 276)
        val typeStringsAbs = pkgOffset + typeStringsRel
        val typeStringsSize = buf.getInt(typeStringsAbs + 4)
        val typeStringsRaw = origArscBytes.copyOfRange(typeStringsAbs, typeStringsAbs + typeStringsSize)
        val typeNames = decodeResStringPool(origArscBytes, typeStringsAbs)
        val drawableTypeId = typeNames.indexOf("drawable") + 1
        check(drawableTypeId > 0) { "Package missing drawable resource type" }

        val keyStringsAbs = pkgOffset + keyStringsRel
        val keyStringsSize = buf.getInt(keyStringsAbs + 4)
        val keyStrings = decodeResStringPool(origArscBytes, keyStringsAbs).toMutableList()
        while (keyStrings.isNotEmpty() && keyStrings.last().startsWith(DYNAMIC_DRAWABLE_PREFIX)) {
            keyStrings.removeAt(keyStrings.lastIndex)
        }
        val firstNewKeyIdx = keyStrings.size
        keyStrings.addAll(newDrawableNames)
        val rebuiltKeyPool = buildUtf16StringPoolChunk(keyStrings)

        // 3. Scan subchunks after keyStrings to determine baseDrawableEntryCount (idempotent across re-patches)
        val subStartAbs = keyStringsAbs + keyStringsSize
        val pkgEndAbs = pkgOffset + pkgOrigSize
        var baseDrawableEntries = -1
        var scanPos = subStartAbs
        while (scanPos + 8 <= pkgEndAbs) {
            val st = buf.getShort(scanPos).toInt() and 0xFFFF
            val sh = buf.getShort(scanPos + 2).toInt() and 0xFFFF
            val sc = buf.getInt(scanPos + 4)
            if (sc <= 0 || scanPos + sc > pkgEndAbs) break
            val tid = origArscBytes[scanPos + 8].toInt() and 0xFF
            if (tid == drawableTypeId) {
                if (st == 0x0202 && baseDrawableEntries < 0) {
                    baseDrawableEntries = buf.getInt(scanPos + 12)
                } else if (st == 0x0201 && isInjectedPackDrawableTypeChunk(buf, scanPos, sh, firstNewKeyIdx)) {
                    val entryCount = buf.getInt(scanPos + 12)
                    for (i in 0 until entryCount) {
                        if (buf.getInt(scanPos + sh + i * 4) != -1) {
                            baseDrawableEntries = i
                            break
                        }
                    }
                }
            }
            scanPos += sc
        }
        check(baseDrawableEntries >= 0) { "Missing drawable typeSpec" }

        // 4. Rebuild subchunks with exact baseDrawableEntries + newDrawableNames.size
        val nNew = newDrawableNames.size
        val targetDrawableEntries = baseDrawableEntries + nNew
        val subChunksOut = ByteArrayOutputStream(pkgOrigSize + nNew * 72 + 512)

        var lastNonInjectedDrawableChunkPos = -1
        scanPos = subStartAbs
        while (scanPos + 8 <= pkgEndAbs) {
            val st = buf.getShort(scanPos).toInt() and 0xFFFF
            val sh = buf.getShort(scanPos + 2).toInt() and 0xFFFF
            val sc = buf.getInt(scanPos + 4)
            if (sc <= 0 || scanPos + sc > pkgEndAbs) break
            val tid = origArscBytes[scanPos + 8].toInt() and 0xFF
            if (tid == drawableTypeId && !(st == 0x0201 && isInjectedPackDrawableTypeChunk(buf, scanPos, sh, firstNewKeyIdx))) {
                lastNonInjectedDrawableChunkPos = scanPos
            }
            scanPos += sc
        }

        scanPos = subStartAbs
        while (scanPos + 8 <= pkgEndAbs) {
            val st = buf.getShort(scanPos).toInt() and 0xFFFF
            val sh = buf.getShort(scanPos + 2).toInt() and 0xFFFF
            val sc = buf.getInt(scanPos + 4)
            if (sc <= 0 || scanPos + sc > pkgEndAbs) break
            val tid = origArscBytes[scanPos + 8].toInt() and 0xFF

            if (tid == drawableTypeId && st == 0x0202) {
                // Resize ResTable_typeSpec to targetDrawableEntries with SPEC_PUBLIC | CONFIG_UI_MODE
                val newSpecSize = sh + targetDrawableEntries * 4
                val specBuf = ByteBuffer.allocate(newSpecSize).order(ByteOrder.LITTLE_ENDIAN)
                specBuf.put(origArscBytes, scanPos, sh)
                specBuf.putInt(4, newSpecSize)
                specBuf.putInt(12, targetDrawableEntries)
                for (i in 0 until baseDrawableEntries) {
                    specBuf.putInt(buf.getInt(scanPos + sh + i * 4))
                }
                repeat(nNew) { specBuf.putInt(SPEC_PUBLIC_UI_MODE) }
                subChunksOut.write(specBuf.array())
            } else if (tid == drawableTypeId && st == 0x0201) {
                if (!isInjectedPackDrawableTypeChunk(buf, scanPos, sh, firstNewKeyIdx)) {
                    val origEntriesStart = buf.getInt(scanPos + 16)
                    val payloadBytesLen = sc - origEntriesStart
                    val newEntriesStart = sh + targetDrawableEntries * 4
                    val newTypeSize = newEntriesStart + payloadBytesLen
                    val typeBuf = ByteBuffer.allocate(newTypeSize).order(ByteOrder.LITTLE_ENDIAN)
                    typeBuf.put(origArscBytes, scanPos, sh)
                    typeBuf.putInt(4, newTypeSize)
                    typeBuf.putInt(12, targetDrawableEntries)
                    typeBuf.putInt(16, newEntriesStart)
                    for (i in 0 until baseDrawableEntries) {
                        typeBuf.putInt(buf.getInt(scanPos + sh + i * 4))
                    }
                    repeat(nNew) { typeBuf.putInt(-1) }
                    typeBuf.put(origArscBytes, scanPos + origEntriesStart, payloadBytesLen)
                    subChunksOut.write(typeBuf.array())
                }
            } else {
                subChunksOut.write(origArscBytes, scanPos, sc)
            }

            if (scanPos == lastNonInjectedDrawableChunkPos && nNew > 0) {
                // Default / Light mode chunk (drawable-nodpi)
                subChunksOut.write(
                    buildInjectedDrawableTypeChunk(
                        drawableTypeId = drawableTypeId,
                        baseEntries = baseDrawableEntries,
                        nNew = nNew,
                        firstNewKeyIdx = firstNewKeyIdx,
                        firstGlobalIdx = firstLightGlobalIdx,
                        isNight = false,
                    ),
                )
                // Dark mode chunk (drawable-night-nodpi)
                subChunksOut.write(
                    buildInjectedDrawableTypeChunk(
                        drawableTypeId = drawableTypeId,
                        baseEntries = baseDrawableEntries,
                        nNew = nNew,
                        firstNewKeyIdx = firstNewKeyIdx,
                        firstGlobalIdx = firstNightGlobalIdx,
                        isNight = true,
                    ),
                )
            }
            scanPos += sc
        }

        val subChunksBytes = subChunksOut.toByteArray()
        val newPkgSize = pkgHdrSize + typeStringsRaw.size + rebuiltKeyPool.size + subChunksBytes.size
        val pkgBuf = ByteBuffer.allocate(newPkgSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(origArscBytes, pkgOffset, pkgHdrSize)
            putInt(4, newPkgSize)
            putInt(268, pkgHdrSize)                           // typeStrings offset
            putInt(276, pkgHdrSize + typeStringsRaw.size)     // keyStrings offset
            putInt(280, keyStrings.size)                      // lastPublicKey
            position(pkgHdrSize)
            put(typeStringsRaw)
            put(rebuiltKeyPool)
            put(subChunksBytes)
        }.array()

        val newTableSize = tableHdrSize + rebuiltGlobalPool.size + pkgBuf.size + trailingBytesAfterPkg.size
        return ByteBuffer.allocate(newTableSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0002)
            putShort(tableHdrSize.toShort())
            putInt(newTableSize)
            putInt(pkgCount)
            if (tableHdrSize > 12) {
                put(origArscBytes, 12, tableHdrSize - 12)
            }
            put(rebuiltGlobalPool)
            put(pkgBuf)
            put(trailingBytesAfterPkg)
        }.array()
    }

    private fun isInjectedPackDrawableTypeChunk(
        buf: ByteBuffer,
        chunkPos: Int,
        hdrSize: Int,
        firstNewKeyIdx: Int,
    ): Boolean {
        val flags = buf.get(chunkPos + 9).toInt() and 0xFF
        if ((flags and 0x01) != 0) return false // not sparse
        val entryCount = buf.getInt(chunkPos + 12)
        val entriesStart = buf.getInt(chunkPos + 16)
        var sawValidEntry = false
        for (i in 0 until entryCount) {
            val relOff = buf.getInt(chunkPos + hdrSize + i * 4)
            if (relOff == -1) continue
            sawValidEntry = true
            val entryAbs = chunkPos + entriesStart + relOff
            val keyIdx = buf.getInt(entryAbs + 4)
            if (keyIdx < firstNewKeyIdx) return false
        }
        return sawValidEntry
    }

    private fun buildInjectedDrawableTypeChunk(
        drawableTypeId: Int,
        baseEntries: Int,
        nNew: Int,
        firstNewKeyIdx: Int,
        firstGlobalIdx: Int,
        isNight: Boolean,
    ): ByteArray {
        val totalEntries = baseEntries + nNew
        val configSize = 64
        val hdrSize = 20 + configSize // 84 bytes
        val entriesStart = hdrSize + 4 * totalEntries
        val chunkSize = entriesStart + 16 * nNew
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
            for (i in 0 until nNew) putInt(i * 16)
            for (i in 0 until nNew) {
                putShort(8)
                putShort(0x0004) // FLAG_PUBLIC
                putInt(firstNewKeyIdx + i)
                putShort(8)
                put(0)
                put(0x03)        // TYPE_STRING
                putInt(firstGlobalIdx + i)
            }
        }.array()
    }

    internal fun decodeResStringPool(data: ByteArray, poolOffset: Int): List<String> {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val hdrSize = buf.getShort(poolOffset + 2).toInt() and 0xFFFF
        val stringCount = buf.getInt(poolOffset + 8)
        val flags = buf.getInt(poolOffset + 16)
        val stringsStart = buf.getInt(poolOffset + 20)
        val isUtf8 = (flags and 0x0100) != 0

        val out = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val strOff = buf.getInt(poolOffset + hdrSize + i * 4)
            var p = poolOffset + stringsStart + strOff
            if (isUtf8) {
                val c0 = data[p].toInt() and 0xFF
                p += if ((c0 and 0x80) != 0) 2 else 1
                val b0 = data[p].toInt() and 0xFF
                val u8Len: Int
                if ((b0 and 0x80) != 0) {
                    val b1 = data[p + 1].toInt() and 0xFF
                    u8Len = ((b0 and 0x7F) shl 8) or b1
                    p += 2
                } else {
                    u8Len = b0
                    p += 1
                }
                out.add(String(data, p, u8Len, Charsets.UTF_8))
            } else {
                val c0 = buf.getShort(p).toInt() and 0xFFFF
                val u16Len: Int
                if ((c0 and 0x8000) != 0) {
                    val c1 = buf.getShort(p + 2).toInt() and 0xFFFF
                    u16Len = ((c0 and 0x7FFF) shl 16) or c1
                    p += 4
                } else {
                    u16Len = c0
                    p += 2
                }
                out.add(String(data, p, u16Len * 2, Charsets.UTF_16LE))
            }
        }
        return out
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

    private fun putStoredAlignedStream(
        zos: ZipOutputStream,
        counting: CountingOutputStream,
        name: String,
        size: Long,
        crc: Long,
        input: InputStream,
        alignment: Int,
        buffer: ByteArray,
    ) {
        val nameLen = name.toByteArray(Charsets.UTF_8).size
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            this.size = size
            this.compressedSize = size
            this.crc = crc
            time = DOS_SAFE_TIMESTAMP_MS
        }
        val unalignedPos = counting.bytesWritten + 30L + nameLen.toLong()
        entry.extra = buildAlignmentExtra(unalignedPos, alignment)
        zos.putNextEntry(entry)
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            zos.write(buffer, 0, n)
        }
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
            .setMinSdkVersion(33)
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

        val effectiveCorner = installed.cornerPreset ?: fallbackCornerPreset
        val stagedAfter = scanPackStage(context)
        val hasAnyActive = if (installed.useMonet) {
            stagedAfter.monet.isNotEmpty()
        } else {
            stagedAfter.dark.isNotEmpty() || stagedAfter.artPlus.isNotEmpty()
        }

        if (!hasAnyActive && effectiveCorner == IconPackCornerPreset.ROUNDED_RECT) {
            buildSignedIconPackApk(
                context = context,
                useMonet = false,
                cornerPreset = IconPackCornerPreset.ROUNDED_RECT,
                overrideStyleTag = "INITIAL",
                hydrateMissingFromInstalled = false,
            ).getOrThrow()
        } else {
            buildSignedIconPackApk(
                context = context,
                useMonet = installed.useMonet,
                cornerPreset = effectiveCorner,
                hydrateMissingFromInstalled = false,
            ).getOrThrow()
        }
    }

    fun buildInitialCleanPackApk(
        context: Context,
        clearStage: Boolean = true,
    ): Result<File> {
        if (clearStage) {
            clearPackStage(context, mode = null)
        }
        return buildSignedIconPackApk(
            context = context,
            useMonet = false,
            cornerPreset = IconPackCornerPreset.ROUNDED_RECT,
            overrideStyleTag = "INITIAL",
            hydrateMissingFromInstalled = false,
        )
    }

    // -----------------------------------------------------------------------
    // Normal Mode Backup Generation & Cross-Mode Import (Normal <-> ROOT)
    // -----------------------------------------------------------------------

    fun backupNormalPackData(
        context: Context,
        useMonet: Boolean,
        cornerPreset: IconPackCornerPreset,
    ): Result<FolderBackupItem> {
        return runCatching {
            val selfPkg = context.packageName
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
                    use_monet=$useMonet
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
            val pkgToDrawable = HashMap<String, String>()
            val todayDay = Calendar.getInstance().get(Calendar.DAY_OF_MONTH).coerceIn(1, 31)
            context.resources.getXml(R.xml.appfilter).use { parser ->
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && (parser.name == "item" || parser.name == "calendar")) {
                        val isCal = parser.name == "calendar"
                        val drawableName = if (isCal) {
                            val pfx = parser.getAttributeValue(null, "prefix").orEmpty()
                            if (pfx.isNotEmpty()) "$pfx$todayDay" else ""
                        } else {
                            parser.getAttributeValue(null, "drawable").orEmpty()
                        }
                        val comp = parser.getAttributeValue(null, "component").orEmpty()
                        if (drawableName.isNotEmpty() &&
                            drawableName != SELF_PLACEHOLDER_DRAWABLE &&
                            comp.startsWith("ComponentInfo{") && comp.endsWith("}")
                        ) {
                            val pkg = comp.substring(14, comp.length - 1).substringBefore('/')
                            if (targetPkgs.contains(pkg) && !pkgToDrawable.containsKey(pkg)) {
                                pkgToDrawable[pkg] = drawableName
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
            if (pkgToDrawable.isEmpty()) return
            val baseCfg = context.resources.configuration
            val lightCtx = context.createConfigurationContext(
                Configuration(baseCfg).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
                },
            )
            val nightCtx = context.createConfigurationContext(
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

            val lastApkUpdateMs = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            }.getOrDefault(0L)

            fun writeRecoveredPng(bmp: Bitmap, outFile: File) {
                writePng(bmp, outFile)
                if (lastApkUpdateMs > 0L) {
                    runCatching { outFile.setLastModified(lastApkUpdateMs) }
                }
            }

            for ((pkg, drawableName) in pkgToDrawable) {
                val resId = context.resources.getIdentifier(drawableName, "drawable", context.packageName)
                if (resId == 0) continue
                if (installed.useMonet) {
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
        val stageRoot = packStageRoot(context)
        val rootUxTemp = File(context.cacheDir, "pack_import_ux_temp").apply {
            deleteRecursively()
            mkdirs()
        }
        var restoredUseMonet: Boolean? = null
        var restoredCorner: IconPackCornerPreset? = null
        val importedPkgs = HashSet<String>()
        var importedDarkOrArt = false
        var importedMonet = false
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
                            restoredUseMonet = props.getProperty("use_monet")?.toBooleanStrictOrNull()
                            props.getProperty("corner_preset")?.let { c ->
                                restoredCorner = IconPackCornerPreset.fromStoredName(c)
                            }
                        } else {
                            val segs = normName.split('/').filter { it.isNotEmpty() && it != ".." }
                            if (segs.size >= 3 && segs[0] == "iconpack_stage") {
                                val sub = segs[1]
                                val leaf = segs.last()
                                if ((sub == "dark" || sub == "art_plus" || sub == "monet") && leaf.endsWith(".png")) {
                                    val pkg = leaf.removeSuffix(".png")
                                    if (pkg.contains('.') && pkg != selfPkg && pkg != "io.github.zopulus.colorosmonet") {
                                        val dst = File(File(stageRoot, sub).apply { mkdirs() }, leaf)
                                        FileOutputStream(dst).use { zis.copyTo(it) }
                                        importedPkgs.add(pkg)
                                        if (sub == "monet") importedMonet = true else importedDarkOrArt = true
                                    }
                                } else if (sub == "_meta" && leaf.endsWith(".properties")) {
                                    val dst = File(File(stageRoot, "_meta").apply { mkdirs() }, leaf)
                                    FileOutputStream(dst).use { zis.copyTo(it) }
                                }
                            } else if (segs.size >= 2 && normName.endsWith(".png")) {
                                val pngName = segs.last()
                                val pkg = segs[segs.size - 2]
                                if (rootAllowedNames.contains(pngName) && pkg.contains('.') &&
                                    pkg != "uxicons" && pkg != selfPkg && pkg != "io.github.zopulus.colorosmonet"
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

            // Convert ROOT backup / module entries (uxicons/<pkg>/*.png) into Normal Mode iconpack_stage
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            rootUxTemp.listFiles()?.filter { it.isDirectory }?.forEach { pdir ->
                val pkg = pdir.name
                val nsdFile = File(pdir, "nsd.png")
                val recNightFile = File(pdir, "rec_night.png")
                if (recNightFile.isFile || nsdFile.isFile) {
                    val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    if (recNightFile.isFile) {
                        UnifiedIconComposer.drawOfficialDarkPlate(canvas, ICON_SIZE_PX, ICON_SIZE_PX)
                        SafeBitmaps.decodeFile(recNightFile, maxEdge = 1024)?.let { b ->
                            canvas.drawBitmap(b, null, RectF(0f, 0f, 240f, 240f), paint)
                            b.recycle()
                        }
                    } else {
                        SafeBitmaps.decodeFile(nsdFile, maxEdge = 1024)?.let { b ->
                            canvas.drawBitmap(b, null, RectF(0f, 0f, 240f, 240f), paint)
                            b.recycle()
                        }
                    }
                    writePng(out, File(modeDir(context, IconTargetMode.DARK), "$pkg.png"))
                    out.recycle()
                    importedPkgs.add(pkg)
                    importedDarkOrArt = true
                }

                val recFgFile = File(pdir, "recfg.png")
                if (recFgFile.isFile) {
                    val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    val recBgFile = File(pdir, "recbg.png")
                    if (recBgFile.isFile) {
                        SafeBitmaps.decodeFile(recBgFile, maxEdge = 1024)?.let { bg ->
                            canvas.drawBitmap(bg, null, RectF(0f, 0f, 240f, 240f), paint)
                            bg.recycle()
                        }
                    } else {
                        canvas.drawColor(0xFFFBFBFB.toInt())
                    }
                    SafeBitmaps.decodeFile(recFgFile, maxEdge = 1024)?.let { fg ->
                        canvas.drawBitmap(fg, null, RectF(0f, 0f, 240f, 240f), paint)
                        fg.recycle()
                    }
                    writePng(out, File(modeDir(context, IconTargetMode.ART_PLUS), "$pkg.png"))
                    out.recycle()
                    importedPkgs.add(pkg)
                    importedDarkOrArt = true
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
            return NormalPackImportSummary(
                appCount = importedPkgs.size,
                restoredUseMonet = restoredUseMonet,
                restoredCornerPreset = restoredCorner,
                importedDarkOrArt = importedDarkOrArt,
                importedMonet = importedMonet,
            )
        } finally {
            rootUxTemp.deleteRecursively()
        }
    }
}
