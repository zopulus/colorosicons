package io.github.zopulus.cosicons.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import androidx.compose.runtime.Immutable
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max

@Immutable
data class AppIconEntry(
    val packageName: String,
    val label: String,
    val hasNativeMonochrome: Boolean,
    val hasBuiltInDark: Boolean,
    val hasOfficialMonochrome: Boolean,
    val hasOfficialDark: Boolean,
    val hasOfficialArtPlus: Boolean,
    val hasUxMonochrome: Boolean,
    val hasUxDark: Boolean,
    val hasUxArtPlus: Boolean,
    val isOfficialSystemApp: Boolean = false,
) {
    fun hasOfficialFor(mode: IconTargetMode): Boolean = when (mode) {
        IconTargetMode.DARK -> hasOfficialDark
        IconTargetMode.ART_PLUS -> hasOfficialArtPlus
        IconTargetMode.MONET -> hasOfficialMonochrome
    }

    fun hasUxFor(mode: IconTargetMode): Boolean = when (mode) {
        IconTargetMode.DARK -> hasUxDark
        IconTargetMode.ART_PLUS -> hasUxArtPlus
        IconTargetMode.MONET -> hasUxMonochrome
    }
}

data class RawIconLayers(
    val fg432: Bitmap?,
    val bg432: Bitmap? = null,
    val full432: Bitmap?,
    val legacy432: Bitmap?,
    val romRecNight240: Bitmap? = null,
    val romNsd240: Bitmap? = null,
    val romRecFg240: Bitmap? = null,
    val romRecBg240: Bitmap? = null,
    val romMonochrome240: Bitmap? = null,
    val nativeDark240: Bitmap? = null,
    val nativeMonochrome240: Bitmap? = null,
    val preview240: Bitmap,
) {
    fun recycleNonPreviewLayers() {
        fg432?.let { if (!it.isRecycled) it.recycle() }
        bg432?.let { if (!it.isRecycled) it.recycle() }
        full432?.let { if (!it.isRecycled) it.recycle() }
        legacy432?.let { if (!it.isRecycled) it.recycle() }
        romRecNight240?.let { if (!it.isRecycled) it.recycle() }
        romNsd240?.let { if (!it.isRecycled) it.recycle() }
        romRecFg240?.let { if (!it.isRecycled) it.recycle() }
        romRecBg240?.let { if (!it.isRecycled) it.recycle() }
        romMonochrome240?.let { if (!it.isRecycled) it.recycle() }
        nativeDark240?.let { if (!it.isRecycled) it.recycle() }
        nativeMonochrome240?.let { if (!it.isRecycled) it.recycle() }
    }

    fun recycleAll() {
        recycleNonPreviewLayers()
        if (!preview240.isRecycled) preview240.recycle()
    }
}

object PureIconScanner {

    const val PKG_PHONE_MANAGER_SHELL = "com.oplus.phonemanagerlite"
    const val PKG_PHONE_MANAGER_TARGET = "com.coloros.phonemanager"

    private const val LAUNCHER_PKG = "com.android.launcher"
    private const val CANVAS_SIZE = 432 // 108dp @ xxxhdpi (4x)
    private const val CAPS_CACHE_FILE = "apk_icon_caps_v2.tsv"
    private const val SNAPSHOT_CACHE_FILE = "apps_snapshot_v7.tsv"
    private const val LEGACY_SNAPSHOT_V6_FILE = "apps_snapshot_v6.tsv"
    private const val LEGACY_SNAPSHOT_V5_FILE = "apps_snapshot_v5.tsv"
    private const val LEGACY_SNAPSHOT_V4_FILE = "apps_snapshot_v4.tsv"
    private val MAJOR_VERSION_REGEX = Regex("""(\d+)""")

    private data class CachedApkCaps(
        val lastUpdateTime: Long,
        val versionCode: Long,
        val localeTag: String,
        val activityName: String,
        val label: String,
        val hasNativeMonochrome: Boolean,
        val hasBuiltInDark: Boolean,
    )

    private val capsMemCache = ConcurrentHashMap<String, CachedApkCaps>()
    @Volatile
    private var capsDiskLoaded = false
    @Volatile
    private var legacySnapshotsCleaned = false

    private data class LauncherHiddenRules(
        val packages: Set<String>,
        val components: Set<ComponentName>,
    )

    private val FALLBACK_LAUNCHER_HIDDEN_PACKAGES = setOf(
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.oplus.screenrecorder",
        "com.coloros.flashnote",
        "com.adobe.flashplayer",
        "com.oppo.keyboard",
        "com.oppo.video",
    )

    private val FALLBACK_LAUNCHER_HIDDEN_COMPONENTS = setOf(
        ComponentName(
            "com.google.android.googlequicksearchbox",
            "com.google.android.googlequicksearchbox.VoiceSearchActivity",
        ),
    )

    @Volatile
    private var cachedLauncherHiddenRules: LauncherHiddenRules? = null

    /**
     * Mirrors ColorOS `com.android.launcher3.OplusAppFilter.initDefaultHiddenApps`:
     * reads `R.array.hide_app_packagename`, `R.array.force_exluded_packages`,
     * `R.array.hide_components`, and `R.array.filtered_components` directly from
     * `com.android.launcher` (with static fallback) so system-hidden entries such as
     * AOSP `DocumentsUI` (`com.android.documentsui`) do not pollute the app list.
     */
    private fun resolveLauncherHiddenRules(pm: PackageManager): LauncherHiddenRules {
        cachedLauncherHiddenRules?.let { return it }
        val pkgs = LinkedHashSet<String>(FALLBACK_LAUNCHER_HIDDEN_PACKAGES)
        val comps = LinkedHashSet<ComponentName>(FALLBACK_LAUNCHER_HIDDEN_COMPONENTS)
        val launcherRes = runCatching { pm.getResourcesForApplication(LAUNCHER_PKG) }.getOrNull()
        if (launcherRes != null) {
            val pkgArrayNames = arrayOf(
                "hide_app_packagename",
                "force_exluded_packages",
                "force_excluded_packages",
            )
            for (arrName in pkgArrayNames) {
                val id = runCatching { launcherRes.getIdentifier(arrName, "array", LAUNCHER_PKG) }.getOrDefault(0)
                if (id != 0) {
                    runCatching { launcherRes.getStringArray(id) }.getOrNull()?.forEach { raw ->
                        val trimmed = raw.trim()
                        if (trimmed.isNotEmpty()) pkgs.add(trimmed)
                    }
                }
            }
            val compArrayNames = arrayOf(
                "hide_components",
                "filtered_components",
            )
            for (arrName in compArrayNames) {
                val id = runCatching { launcherRes.getIdentifier(arrName, "array", LAUNCHER_PKG) }.getOrDefault(0)
                if (id != 0) {
                    runCatching { launcherRes.getStringArray(id) }.getOrNull()?.forEach { raw ->
                        val trimmed = raw.trim()
                        val slash = trimmed.indexOf('/')
                        if (slash > 0 && slash < trimmed.lastIndex) {
                            val cPkg = trimmed.substring(0, slash).trim()
                            val cCls = trimmed.substring(slash + 1).trim()
                            if (cPkg.isNotEmpty() && cCls.isNotEmpty()) {
                                comps.add(ComponentName(cPkg, cCls))
                            }
                        }
                    }
                }
            }
        }
        return LauncherHiddenRules(pkgs, comps).also {
            if (launcherRes != null) {
                cachedLauncherHiddenRules = it
            }
        }
    }

    private val OPPO_OFFICIAL_PREFIXES = listOf(
        "com.oplus.",
        "andes.oplus.",
        "com.opluskgd.",
        "com.coloros.",
        "com.heytap.",
        "com.finshell.",
        "com.oneplus.",
        "net.oneplus.",
        "cn.oneplus.",
        "com.oppo.",
        "com.opos.",
        "com.nearme.",
        "com.realme.",
        "com.realmestore.",
        "com.realmecomm.",
        "com.redteamobile.",
    )

    private val COLOROS_BUILTIN_ROM_PACKAGES = setOf(
        "com.android.bluetooth",
        "com.android.contacts",
        "com.android.mms",
        "com.android.settings",
        "com.android.documentsui",
        "com.android.launcher",
        "com.android.incallui",
        "com.android.phone",
        "com.android.stk",
        "com.android.calendar",
        "com.android.deskclock",
        "com.android.soundrecorder",
        "com.android.calculator2",
        "com.android.fileexplorer",
        "com.android.browser",
        "com.android.email",
        "com.android.fmradio",
        "com.caf.fmradio",
    )

    /**
     * Identifies OPPO / OnePlus / Realme / ColorOS official first-party & ROM system apps
     * (including user-uninstallable ColorOS preloads in /data/app such as 日历, 计算器, 翻译, 钱包, 手机管家, 文档,
     * as well as preinstalled ROM system Dialer/Contacts on Global/EX01 ColorOS),
     * while preserving third-party apps (such as com.android.bankabc 中国农业银行, Chrome, Play Store, etc.).
     */
    fun isOppoOfficialApp(pkg: String, appInfo: ApplicationInfo?): Boolean {
        val low = pkg.lowercase()
        if (OPPO_OFFICIAL_PREFIXES.any { low.startsWith(it) } || low.contains(".oplus.") || low.contains(".coloros.")) {
            return true
        }
        if (COLOROS_BUILTIN_ROM_PACKAGES.contains(low)) {
            return true
        }
        if (appInfo != null) {
            if ((low == "com.google.android.dialer" || low == "com.google.android.contacts") &&
                (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                RootDeployer.findRomPresetUxDir(low) != null
            ) {
                return true
            }
            val src = appInfo.sourceDir.orEmpty()
            val isGoogle = low.startsWith("com.google.") || low == "com.android.vending" || low.startsWith("com.android.chrome")
            if (!isGoogle) {
                if (src.startsWith("/my_product/") || src.startsWith("/my_stock/") ||
                    src.startsWith("/my_heytap/") || src.startsWith("/my_bigball/") || src.startsWith("/odm/")
                ) {
                    return true
                }
                val flags = appInfo.flags
                val isSys = (flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                if (isSys && (src.startsWith("/system") || src.startsWith("/product") || src.startsWith("/vendor"))) {
                    return true
                }
            }
        }
        return false
    }

    private val assetManagerCtor by lazy {
        runCatching {
            AssetManager::class.java.getDeclaredConstructor().apply { isAccessible = true }
        }.getOrNull()
    }

    private val addAssetPathMethod by lazy {
        runCatching {
            AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java).apply {
                isAccessible = true
            }
        }.getOrNull()
    }

    internal fun readSystemProp(key: String): String {
        val reflected = runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.trim().orEmpty()
        }.getOrDefault("")
        if (reflected.isNotEmpty()) return reflected
        return runCatching {
            val proc = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
            try {
                val out = proc.inputStream.bufferedReader().use { it.readText().trim() }
                proc.waitFor()
                out
            } finally {
                proc.destroy()
            }
        }.getOrDefault("")
    }

    val colorOsMajorVersion: Int by lazy {
        val rawVer = sequenceOf(
            readSystemProp("ro.build.version.oplusrom"),
            readSystemProp("ro.build.version.opporom"),
            readSystemProp("ro.build.version.oplusrom.display"),
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        MAJOR_VERSION_REGEX.find(rawVer)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    val isSupportedRootColorOs: Boolean
        get() = colorOsMajorVersion >= 15

    private class PureResourcesHandle(
        val res: Resources,
        private val am: AssetManager,
    ) : AutoCloseable {
        override fun close() {
            runCatching { am.close() }
        }
    }

    @Suppress("DEPRECATION")
    private fun openPureResources(appInfo: ApplicationInfo, nightMode: Boolean = false): PureResourcesHandle? {
        var am: AssetManager? = null
        return try {
            val ctor = assetManagerCtor ?: return null
            val addAssetPath = addAssetPathMethod ?: return null
            val createdAm = ctor.newInstance()
            am = createdAm

            addAssetPath.invoke(createdAm, "/system/framework/framework-res.apk")
            appInfo.sourceDir?.let { addAssetPath.invoke(createdAm, it) }
            appInfo.splitSourceDirs?.forEach { split ->
                if (split != null) addAssetPath.invoke(createdAm, split)
            }

            val dm = DisplayMetrics().apply {
                setToDefaults()
                density = 4.0f
                densityDpi = DisplayMetrics.DENSITY_XXXHIGH
                scaledDensity = 4.0f
                widthPixels = 1440
                heightPixels = 3200
            }
            val cfg = Configuration().apply {
                setToDefaults()
                densityDpi = DisplayMetrics.DENSITY_XXXHIGH
                uiMode = if (nightMode) {
                    Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_YES
                } else {
                    Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_NO
                }
            }
            PureResourcesHandle(Resources(createdAm, dm, cfg), createdAm)
        } catch (_: Throwable) {
            runCatching { am?.close() }
            null
        }
    }

    private fun ensureCapsLoadedFromDisk(context: Context) {
        if (capsDiskLoaded) return
        synchronized(capsMemCache) {
            if (capsDiskLoaded) return
            runCatching {
                val file = File(context.filesDir, CAPS_CACHE_FILE)
                if (file.isFile) {
                    file.forEachLine(Charsets.UTF_8) { line ->
                        val parts = line.split('\t')
                        if (parts.size >= 8) {
                            val pkg = parts[0]
                            val upd = parts[1].toLongOrNull() ?: return@forEachLine
                            val ver = parts[2].toLongOrNull() ?: return@forEachLine
                            val loc = parts[3]
                            val act = parts[4]
                            val lbl = parts[5]
                            val mono = parts[6] == "1"
                            val dark = parts[7] == "1"
                            if (pkg.isNotEmpty() && lbl.isNotEmpty()) {
                                capsMemCache[pkg] = CachedApkCaps(upd, ver, loc, act, lbl, mono, dark)
                            }
                        }
                    }
                }
            }
            capsDiskLoaded = true
        }
    }

    private fun persistCapsToDisk(context: Context, validPackages: Set<String>? = null) {
        runCatching {
            if (validPackages != null) {
                capsMemCache.keys.retainAll(validPackages)
            }
            val sb = StringBuilder(capsMemCache.size * 80)
            for ((pkg, c) in capsMemCache) {
                sb.append(pkg.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    .append(c.lastUpdateTime).append('\t')
                    .append(c.versionCode).append('\t')
                    .append(c.localeTag).append('\t')
                    .append(c.activityName.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    .append(c.label.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    .append(if (c.hasNativeMonochrome) '1' else '0').append('\t')
                    .append(if (c.hasBuiltInDark) '1' else '0').append('\n')
            }
            File(context.filesDir, CAPS_CACHE_FILE).writeText(sb.toString(), Charsets.UTF_8)
        }
    }

    fun loadCachedAppSnapshot(context: Context): List<AppIconEntry> {
        val file = File(context.filesDir, SNAPSHOT_CACHE_FILE)
        if (!file.isFile) return emptyList()
        return runCatching {
            val hiddenPkgs = resolveLauncherHiddenRules(context.packageManager).packages
            val out = ArrayList<AppIconEntry>(128)
            file.forEachLine(Charsets.UTF_8) { line ->
                val p = line.split('\t')
                if (p.size >= 11 &&
                    RootDeployer.isUserIconPackage(p[0], context.packageName) &&
                    !hiddenPkgs.contains(p[0])
                ) {
                    out.add(
                        AppIconEntry(
                            packageName = p[0],
                            label = p[1],
                            hasNativeMonochrome = p[2] == "1",
                            hasBuiltInDark = p[3] == "1",
                            hasOfficialMonochrome = p[4] == "1",
                            hasOfficialDark = p[5] == "1",
                            hasOfficialArtPlus = p[6] == "1",
                            hasUxMonochrome = p[7] == "1",
                            hasUxDark = p[8] == "1",
                            hasUxArtPlus = p[9] == "1",
                            isOfficialSystemApp = p[10] == "1",
                        ),
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun persistAppSnapshot(context: Context, entries: List<AppIconEntry>) {
        runCatching {
            if (!legacySnapshotsCleaned) {
                File(context.filesDir, LEGACY_SNAPSHOT_V4_FILE).delete()
                File(context.filesDir, LEGACY_SNAPSHOT_V5_FILE).delete()
                File(context.filesDir, LEGACY_SNAPSHOT_V6_FILE).delete()
                legacySnapshotsCleaned = true
            }
            val sb = StringBuilder(entries.size * 80)
            for (e in entries) {
                sb.append(e.packageName).append('\t')
                    .append(e.label.replace('\t', ' ').replace('\n', ' ')).append('\t')
                    .append(if (e.hasNativeMonochrome) '1' else '0').append('\t')
                    .append(if (e.hasBuiltInDark) '1' else '0').append('\t')
                    .append(if (e.hasOfficialMonochrome) '1' else '0').append('\t')
                    .append(if (e.hasOfficialDark) '1' else '0').append('\t')
                    .append(if (e.hasOfficialArtPlus) '1' else '0').append('\t')
                    .append(if (e.hasUxMonochrome) '1' else '0').append('\t')
                    .append(if (e.hasUxDark) '1' else '0').append('\t')
                    .append(if (e.hasUxArtPlus) '1' else '0').append('\t')
                    .append(if (e.isOfficialSystemApp) '1' else '0').append('\n')
            }
            File(context.filesDir, SNAPSHOT_CACHE_FILE).writeText(sb.toString(), Charsets.UTF_8)
        }
    }

    /**
     * Inspects APK-intrinsic monochrome & `-night` icon capabilities in a single pass while
     * deterministically closing temporary [AssetManager] instances so no APK file descriptors leak.
     */
    private fun inspectUncachedApkCapabilities(
        pm: PackageManager,
        ai: ActivityInfo,
    ): Pair<Boolean, Boolean> {
        val appInfo = ai.applicationInfo
        val iconRes = if (ai.iconResource != 0) ai.iconResource else (appInfo?.icon ?: 0)
        if (iconRes != 0 && appInfo != null) {
            openPureResources(appInfo, nightMode = false)?.use { dayHandle ->
                val dayFull = runCatching {
                    dayHandle.res.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XXXHIGH, null)
                }.getOrNull()
                val hasMono = if (dayFull is AdaptiveIconDrawable) {
                    val monoD = runCatching { dayFull.monochrome }.getOrNull()
                    monoD != null && isGenuineTransparentMonochrome(monoD)
                } else {
                    false
                }

                val hasDark = runCatching {
                    val daySmall = dayHandle.res.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XHIGH, null)
                        ?: return@runCatching false
                    openPureResources(appInfo, nightMode = true)?.use { nightHandle ->
                        val nightSmall = nightHandle.res.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XHIGH, null)
                            ?: return@use false
                        val sz = 40
                        val dayBmp = renderDrawable(daySmall, sz)
                        val nightBmp = renderDrawable(nightSmall, sz)
                        val p1 = IntArray(sz * sz)
                        val p2 = IntArray(sz * sz)
                        dayBmp.getPixels(p1, 0, sz, 0, 0, sz, sz)
                        nightBmp.getPixels(p2, 0, sz, 0, 0, sz, sz)
                        dayBmp.recycle()
                        nightBmp.recycle()
                        var diffPixels = 0
                        var dayRingLumSum = 0.0
                        var nightRingLumSum = 0.0
                        var ringOpaqueCnt = 0
                        for (y in 0 until sz) {
                            val ro = y * sz
                            val inVpY = y in 5..34
                            for (x in 0 until sz) {
                                val idx = ro + x
                                val c1 = p1[idx]
                                val c2 = p2[idx]
                                if (c1 != c2) {
                                    val dr = abs(((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF))
                                    val dg = abs(((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF))
                                    val db = abs((c1 and 0xFF) - (c2 and 0xFF))
                                    if (dr + dg + db > 24) diffPixels++
                                }
                                if (inVpY && x in 5..34 && (x <= 8 || x >= 31 || y <= 8 || y >= 31)) {
                                    val a1 = (c1 ushr 24) and 0xFF
                                    val a2 = (c2 ushr 24) and 0xFF
                                    if (a1 >= 180 && a2 >= 180) {
                                        val r1 = (c1 ushr 16) and 0xFF; val g1 = (c1 ushr 8) and 0xFF; val b1 = c1 and 0xFF
                                        val r2 = (c2 ushr 16) and 0xFF; val g2 = (c2 ushr 8) and 0xFF; val b2 = c2 and 0xFF
                                        dayRingLumSum += 0.2126 * r1 + 0.7152 * g1 + 0.0722 * b1
                                        nightRingLumSum += 0.2126 * r2 + 0.7152 * g2 + 0.0722 * b2
                                        ringOpaqueCnt++
                                    }
                                }
                            }
                        }
                        if (diffPixels <= (sz * sz) / 20 || ringOpaqueCnt < 24) {
                            false
                        } else {
                            val dayLum = dayRingLumSum / ringOpaqueCnt
                            val nightLum = nightRingLumSum / ringOpaqueCnt
                            // Require a genuinely dark night-mode outer plate so Material You `-night`
                            // light pastel accents (e.g. LSPosed #E1F5FE / system_accent1_100) are not misclassified.
                            nightLum <= 68.0 && (dayLum - nightLum) >= 32.0
                        }
                    } ?: false
                }.getOrDefault(false)

                return hasMono to hasDark
            }
        }

        val fallback = runCatching { ai.loadIcon(pm) }.getOrNull()
        val hasMono = if (fallback is AdaptiveIconDrawable) {
            val monoD = runCatching { fallback.monochrome }.getOrNull()
            monoD != null && isGenuineTransparentMonochrome(monoD)
        } else {
            false
        }
        return hasMono to false
    }

    /**
     * Mirrors ColorOS `android.app.OplusUXIconLoadHelper.resolveIconPackageAlias`:
     * on ColorOS CN ROMs, the desktop launcher shell for 手机管家 is `com.oplus.phonemanagerlite`,
     * while `OplusUXIconLoadHelper` redirects its `uxicons` and icon resource lookup to
     * `com.coloros.phonemanager` whenever `com.coloros.phonemanager` is installed.
     */
    fun resolveUxIconTargetPackage(pm: PackageManager, pkg: String): String {
        if (pkg == PKG_PHONE_MANAGER_SHELL) {
            val targetInstalled = runCatching { pm.getApplicationInfo(PKG_PHONE_MANAGER_TARGET, 0) }.isSuccess
            if (targetInstalled) return PKG_PHONE_MANAGER_TARGET
        }
        return pkg
    }

    fun isPhoneManagerTargetHiddenBehindShell(pm: PackageManager): Boolean {
        val targetIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(PKG_PHONE_MANAGER_TARGET)
        val targetHasLauncher = runCatching { pm.queryIntentActivities(targetIntent, 0).isNotEmpty() }.getOrDefault(false)
        if (targetHasLauncher) return false
        val shellIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(PKG_PHONE_MANAGER_SHELL)
        return runCatching { pm.queryIntentActivities(shellIntent, 0).isNotEmpty() }.getOrDefault(false)
    }

    /**
     * Maps disk/uxicons alias package `com.coloros.phonemanager` back to the visible launcher
     * package `com.oplus.phonemanagerlite` on ColorOS CN ROMs where only the shell exposes a
     * `CATEGORY_LAUNCHER` entry.
     */
    fun normalizeUiLauncherPackage(pm: PackageManager, rawPkg: String): String {
        if (rawPkg == PKG_PHONE_MANAGER_TARGET && isPhoneManagerTargetHiddenBehindShell(pm)) {
            return PKG_PHONE_MANAGER_SHELL
        }
        return rawPkg
    }

    fun resolvePhoneManagerAliasActivityName(actName: String): String = when {
        actName == PKG_PHONE_MANAGER_SHELL -> PKG_PHONE_MANAGER_TARGET
        actName.startsWith("$PKG_PHONE_MANAGER_SHELL.") ->
            PKG_PHONE_MANAGER_TARGET + actName.substring(PKG_PHONE_MANAGER_SHELL.length)
        else -> actName
    }

    private fun resolveAliasedActivityInfo(pm: PackageManager, ai: ActivityInfo): ActivityInfo {
        if (ai.packageName != PKG_PHONE_MANAGER_SHELL) return ai
        val rawName = ai.name.orEmpty()
        if (rawName.isNotEmpty()) {
            val mappedName = resolvePhoneManagerAliasActivityName(rawName)
            val mappedAi = runCatching {
                pm.getActivityInfo(ComponentName(PKG_PHONE_MANAGER_TARGET, mappedName), 0)
            }.getOrNull()
            if (mappedAi != null && hasValidLauncherIcon(mappedAi)) {
                return mappedAi
            }
        }
        val targetAppInfo = runCatching { pm.getApplicationInfo(PKG_PHONE_MANAGER_TARGET, 0) }.getOrNull()
        if (targetAppInfo != null && targetAppInfo.icon != 0) {
            return ActivityInfo(ai).apply {
                packageName = PKG_PHONE_MANAGER_TARGET
                applicationInfo = targetAppInfo
                icon = 0
            }
        }
        return ai
    }

    private fun buildAppIconEntry(
        pm: PackageManager,
        pkg: String,
        ri: ResolveInfo,
        uxState: UxExistingState,
        localeTag: String,
    ): Pair<AppIconEntry, Boolean> {
        val ai = ri.activityInfo
        val uxPkg = resolveUxIconTargetPackage(pm, pkg)
        val effectiveAi = resolveAliasedActivityInfo(pm, ai)
        val actName = ai?.name.orEmpty()
        val actStamp = if (uxPkg != pkg) "$actName@$uxPkg" else actName
        val pkgInfo = runCatching { pm.getPackageInfo(uxPkg, 0) }.getOrNull()
            ?: runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
        val updateTime = pkgInfo?.lastUpdateTime ?: -1L
        val verCode = pkgInfo?.longVersionCode ?: -1L

        val hasOffMono = uxState.officialMonoPackages.contains(pkg) || uxState.officialMonoPackages.contains(uxPkg)
        val hasOffDark = uxState.officialDarkPackages.contains(pkg) || uxState.officialDarkPackages.contains(uxPkg)
        val hasOffArt = uxState.officialArtPlusPackages.contains(pkg) || uxState.officialArtPlusPackages.contains(uxPkg)
        val hasUxMono = uxState.uxMonoPackages.contains(pkg) || uxState.uxMonoPackages.contains(uxPkg)
        val hasUxDark = uxState.uxDarkPackages.contains(pkg) || uxState.uxDarkPackages.contains(uxPkg)
        val hasUxArt = uxState.uxArtPlusPackages.contains(pkg) || uxState.uxArtPlusPackages.contains(uxPkg)
        val isOfficialSys = isOppoOfficialApp(pkg, ai?.applicationInfo) ||
            (uxPkg != pkg && isOppoOfficialApp(uxPkg, effectiveAi.applicationInfo))

        val cached = capsMemCache[pkg]
        if (cached != null &&
            updateTime > 0L &&
            cached.lastUpdateTime == updateTime &&
            cached.versionCode == verCode &&
            cached.localeTag == localeTag &&
            cached.activityName == actStamp
        ) {
            return AppIconEntry(
                packageName = pkg,
                label = cached.label,
                hasNativeMonochrome = cached.hasNativeMonochrome,
                hasBuiltInDark = cached.hasBuiltInDark,
                hasOfficialMonochrome = hasOffMono,
                hasOfficialDark = hasOffDark,
                hasOfficialArtPlus = hasOffArt,
                hasUxMonochrome = hasUxMono,
                hasUxDark = hasUxDark,
                hasUxArtPlus = hasUxArt,
                isOfficialSystemApp = isOfficialSys,
            ) to false
        }

        val label = runCatching { ri.loadLabel(pm).toString().trim() }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching { ai.applicationInfo?.let { pm.getApplicationLabel(it).toString().trim() } }.getOrNull()
            ?: pkg

        val (hasNativeMono, hasNativeDark) = inspectUncachedApkCapabilities(pm, effectiveAi)
        if (updateTime > 0L) {
            capsMemCache[pkg] = CachedApkCaps(
                lastUpdateTime = updateTime,
                versionCode = verCode,
                localeTag = localeTag,
                activityName = actStamp,
                label = label,
                hasNativeMonochrome = hasNativeMono,
                hasBuiltInDark = hasNativeDark,
            )
        }

        return AppIconEntry(
            packageName = pkg,
            label = label,
            hasNativeMonochrome = hasNativeMono,
            hasBuiltInDark = hasNativeDark,
            hasOfficialMonochrome = hasOffMono,
            hasOfficialDark = hasOffDark,
            hasOfficialArtPlus = hasOffArt,
            hasUxMonochrome = hasUxMono,
            hasUxDark = hasUxDark,
            hasUxArtPlus = hasUxArt,
            isOfficialSystemApp = isOfficialSys,
        ) to true
    }

    /**
     * Returns `<activityName>_` prefixes required by ColorOS `OplusUXIconLoaderImpl.loadUxIcon`
     * whenever an active launcher `<activity>` or `<activity-alias>` defines its own `android:icon`
     * distinct from `applicationInfo.icon` (e.g. `org.frknkrc44.hma_oss.MainActivityLauncherAlt3_`).
     */
    fun getCustomIconActivityPrefixes(context: Context, pkg: String): List<String> {
        if (pkg == "com.android.contacts") return listOf("dialer_")
        return runCatching {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg)
            val resolved = pm.queryIntentActivities(intent, 0)
            if (resolved.isEmpty()) return@runCatching emptyList()
            val uxPkg = resolveUxIconTargetPackage(pm, pkg)
            val out = LinkedHashSet<String>(resolved.size * 2)
            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                val effectiveAi = resolveAliasedActivityInfo(pm, ai)
                val appIcon = effectiveAi.applicationInfo?.icon ?: 0
                val actIcon = effectiveAi.icon
                val actName = ai.name?.trim().orEmpty()
                if (actIcon != 0 && actIcon != appIcon && RootDeployer.isSafeActivityPrefix(actName)) {
                    out.add("${actName}_")
                    if (uxPkg != pkg) {
                        val mappedAct = resolvePhoneManagerAliasActivityName(actName)
                        if (RootDeployer.isSafeActivityPrefix(mappedAct)) {
                            out.add("${mappedAct}_")
                        }
                    }
                }
            }
            out.toList()
        }.getOrDefault(emptyList())
    }

    private fun hasValidLauncherIcon(ai: ActivityInfo?): Boolean {
        if (ai == null) return false
        val iconRes = if (ai.iconResource != 0) ai.iconResource else (ai.applicationInfo?.icon ?: 0)
        return iconRes != 0
    }

    fun scanLauncherApps(
        context: Context,
        uxState: UxExistingState,
    ): List<AppIconEntry> {
        ensureCapsLoadedFromDisk(context)
        val pm = context.packageManager
        val hiddenRules = resolveLauncherHiddenRules(pm)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())

        val byPkg = LinkedHashMap<String, ResolveInfo>(resolved.size)
        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == context.packageName ||
                pkg == CompanionIconPackBuilder.COMPANION_PACK_PACKAGE ||
                pkg == LAUNCHER_PKG ||
                hiddenRules.packages.contains(pkg)
            ) continue
            val actName = ai.name.orEmpty()
            if (actName.isNotEmpty() && hiddenRules.components.contains(ComponentName(pkg, actName))) continue
            if (!hasValidLauncherIcon(ai)) continue
            if (!byPkg.containsKey(pkg)) {
                byPkg[pkg] = ri
            }
        }

        val localeTag = Locale.getDefault().toLanguageTag()
        var cacheMutated = capsMemCache.size != byPkg.size
        val entries = ArrayList<AppIconEntry>(byPkg.size)
        for ((pkg, ri) in byPkg) {
            val built = runCatching { buildAppIconEntry(pm, pkg, ri, uxState, localeTag) }.getOrNull() ?: continue
            if (built.second) cacheMutated = true
            entries.add(built.first)
        }
        val sorted = entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        if (cacheMutated) {
            persistCapsToDisk(context, byPkg.keys)
        }
        persistAppSnapshot(context, sorted)
        return sorted
    }

    fun extractPreview240(context: Context, packageName: String): Bitmap? =
        extractLayers(context, packageName, keepLayers = false)?.preview240

    fun extractRawLayers(context: Context, packageName: String): RawIconLayers? =
        extractLayers(context, packageName, keepLayers = true)

    private fun extractLayers(context: Context, packageName: String, keepLayers: Boolean): RawIconLayers? {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(packageName)
        val ri = runCatching { pm.queryIntentActivities(intent, 0).firstOrNull() }.getOrNull() ?: return null
        val rawAi = ri.activityInfo ?: return null
        val uxPkg = resolveUxIconTargetPackage(pm, packageName)
        val ai = resolveAliasedActivityInfo(pm, rawAi)
        val appInfo = ai.applicationInfo
        val iconRes = if (ai.iconResource != 0) ai.iconResource else (appInfo?.icon ?: 0)

        val pureHandle = if (iconRes != 0 && appInfo != null) {
            openPureResources(appInfo, nightMode = false)
        } else {
            null
        }
        var romRecNight240: Bitmap? = null
        var romNsd240: Bitmap? = null
        var romRecFg240: Bitmap? = null
        var romRecBg240: Bitmap? = null
        var romMonochrome240: Bitmap? = null
        var nativeDark240: Bitmap? = null
        var nativeMonochrome240: Bitmap? = null
        return try {
            val raw: Drawable = pureHandle?.let { h ->
                runCatching { h.res.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XXXHIGH, null) }.getOrNull()
            } ?: if (iconRes != 0 && appInfo != null) {
                runCatching {
                    pm.getResourcesForApplication(appInfo)
                        .getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XXXHIGH, null)
                }.getOrNull() ?: runCatching { ai.loadIcon(pm) }.getOrNull()
            } else {
                runCatching { ai.loadIcon(pm) }.getOrNull()
            } ?: return null

            val inRootMode = context.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE)
                .getString("work_mode", WorkMode.NORMAL.name) == WorkMode.ROOT.name
            val useOfficialNativePassthrough = keepLayers && !inRootMode

            if (useOfficialNativePassthrough) {
                ensureCapsLoadedFromDisk(context)
                val romDir = RootDeployer.findRomPresetUxDir(packageName)
                    ?: if (uxPkg != packageName) RootDeployer.findRomPresetUxDir(uxPkg) else null
                if (romDir != null && romDir.isDirectory) {
                    val prefixes = getCustomIconActivityPrefixes(context, packageName)
                    romRecNight240 = findRomPresetPng(romDir, "rec_night.png", prefixes)?.let(::decodeScaled240)
                    if (romRecNight240 == null) {
                        romNsd240 = findRomPresetPng(romDir, "nsd.png", prefixes)?.let(::decodeScaled240)
                    }
                    romRecFg240 = findRomPresetPng(romDir, "recfg.png", prefixes)?.let(::decodeScaled240)
                    romRecBg240 = findRomPresetPng(romDir, "recbg.png", prefixes)?.let(::decodeScaled240)
                    findRomPresetPng(romDir, "monochrome.png", prefixes)?.let(::decodeScaled240)?.let { rawMono ->
                        romMonochrome240 = normalizeAlphaToPureBlack240(rawMono)
                        if (romMonochrome240 !== rawMono) rawMono.recycle()
                    }
                }
                if (romMonochrome240 == null && raw is AdaptiveIconDrawable) {
                    val cachedCaps = capsMemCache[packageName]
                    if (cachedCaps == null || cachedCaps.hasNativeMonochrome) {
                        val monoD = runCatching { raw.monochrome }.getOrNull()
                        if (monoD != null && (cachedCaps?.hasNativeMonochrome == true || isGenuineTransparentMonochrome(monoD))) {
                            val rendered = renderDrawable(monoD, 240)
                            nativeMonochrome240 = normalizeAlphaToPureBlack240(rendered)
                            if (nativeMonochrome240 !== rendered) rendered.recycle()
                        }
                    }
                }
                if (romRecNight240 == null && romNsd240 == null && iconRes != 0 && appInfo != null) {
                    val cachedCaps = capsMemCache[packageName]
                    val hasNativeDark = cachedCaps?.hasBuiltInDark ?: inspectUncachedApkCapabilities(pm, ai).second
                    if (hasNativeDark) {
                        nativeDark240 = extractNativeNightIcon240(appInfo, iconRes)
                    }
                }
            }

            if (raw is AdaptiveIconDrawable) {
                val fgDrawable = raw.foreground
                val bgDrawable = raw.background

                val flags = appInfo?.flags ?: 0
                val isSys = (flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (!keepLayers && !(inRootMode && isSys)) {
                    val preview = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                    val pc = Canvas(preview)
                    val vpScale = 240f / 342f
                    pc.scale(vpScale, vpScale)
                    pc.translate(-45f, -45f)
                    SafeBitmaps.drawDrawable(pc, bgDrawable, 0, 0, CANVAS_SIZE, CANVAS_SIZE)
                    SafeBitmaps.drawDrawable(pc, fgDrawable, 0, 0, CANVAS_SIZE, CANVAS_SIZE)
                    return RawIconLayers(
                        fg432 = null,
                        bg432 = null,
                        full432 = null,
                        legacy432 = null,
                        preview240 = preview,
                    )
                }

                val fgBmp = fgDrawable?.let { renderDrawable(it, CANVAS_SIZE) }
                val bgBmp = if (keepLayers) bgDrawable?.let { renderDrawable(it, CANVAS_SIZE) } else null
                val fullBmp = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
                val c = Canvas(fullBmp)
                SafeBitmaps.drawDrawable(c, bgDrawable, 0, 0, CANVAS_SIZE, CANVAS_SIZE)
                SafeBitmaps.drawDrawable(c, fgDrawable, 0, 0, CANVAS_SIZE, CANVAS_SIZE)
                // ColorOS visible viewport ~[45:387] out of 432
                val cropped = Bitmap.createBitmap(fullBmp, 45, 45, 342, 342)
                var preview = Bitmap.createScaledBitmap(cropped, 240, 240, true)
                if (cropped !== preview && cropped !== fullBmp) cropped.recycle()

                if (inRootMode && isSys && fgBmp != null) {
                    val borrowedPair = romRecFg240?.let { it to romRecBg240 }
                    val ownedPair = if (borrowedPair == null) loadRomPresetUxRecPair(context, uxPkg) else null
                    val recPair = borrowedPair ?: ownedPair
                    if (recPair != null) {
                        val (recFg240, recBg240) = recPair
                        if (recBg240 != null && recBg240.width >= 16 && recBg240.height >= 16) {
                            val apkAsp = bitmapOpaqueAspect(fgBmp)
                            val uxAsp = bitmapOpaqueAspect(recFg240)
                            if (apkAsp > 0f && uxAsp > 0f && abs(apkAsp - uxAsp) > 0.16f) {
                                val comp240 = Bitmap.createBitmap(recBg240.width, recBg240.height, Bitmap.Config.ARGB_8888)
                                val cc = Canvas(comp240)
                                cc.drawBitmap(recBg240, 0f, 0f, null)
                                val sFg = if (recFg240.width == comp240.width && recFg240.height == comp240.height) recFg240
                                else Bitmap.createScaledBitmap(recFg240, comp240.width, comp240.height, true)
                                cc.drawBitmap(sFg, 0f, 0f, null)
                                if (sFg !== recFg240) sFg.recycle()
                                val x0 = ((comp240.width * 25) / 240).coerceIn(0, comp240.width - 1)
                                val y0 = ((comp240.height * 25) / 240).coerceIn(0, comp240.height - 1)
                                val wCrop = ((comp240.width * 190) / 240).coerceIn(1, comp240.width - x0)
                                val hCrop = ((comp240.height * 190) / 240).coerceIn(1, comp240.height - y0)
                                val vpCrop = Bitmap.createBitmap(comp240, x0, y0, wCrop, hCrop)
                                if (comp240 !== vpCrop) comp240.recycle()
                                preview.recycle()
                                preview = Bitmap.createScaledBitmap(vpCrop, 240, 240, true)
                                if (vpCrop !== preview) vpCrop.recycle()
                            }
                        }
                        if (ownedPair != null) {
                            ownedPair.first.recycle()
                            ownedPair.second?.recycle()
                        }
                    }
                }

                if (!keepLayers) {
                    fgBmp?.recycle()
                    fullBmp.recycle()
                }
                RawIconLayers(
                    fg432 = if (keepLayers) fgBmp else null,
                    bg432 = bgBmp,
                    full432 = if (keepLayers) fullBmp else null,
                    legacy432 = null,
                    romRecNight240 = romRecNight240,
                    romNsd240 = romNsd240,
                    romRecFg240 = romRecFg240,
                    romRecBg240 = romRecBg240,
                    romMonochrome240 = romMonochrome240,
                    nativeDark240 = nativeDark240,
                    nativeMonochrome240 = nativeMonochrome240,
                    preview240 = preview,
                )
            } else {
                val legBmp = if (keepLayers) renderDrawable(raw, CANVAS_SIZE) else null
                val preview = if (legBmp != null) Bitmap.createScaledBitmap(legBmp, 240, 240, true) else renderDrawable(raw, 240)
                RawIconLayers(
                    fg432 = null,
                    bg432 = null,
                    full432 = null,
                    legacy432 = legBmp,
                    romRecNight240 = romRecNight240,
                    romNsd240 = romNsd240,
                    romRecFg240 = romRecFg240,
                    romRecBg240 = romRecBg240,
                    romMonochrome240 = romMonochrome240,
                    nativeDark240 = nativeDark240,
                    nativeMonochrome240 = nativeMonochrome240,
                    preview240 = preview,
                )
            }
        } catch (_: OutOfMemoryError) {
            System.gc()
            listOfNotNull(romRecNight240, romNsd240, romRecFg240, romRecBg240, romMonochrome240, nativeDark240, nativeMonochrome240)
                .forEach { if (!it.isRecycled) it.recycle() }
            null
        } catch (_: Throwable) {
            listOfNotNull(romRecNight240, romNsd240, romRecFg240, romRecBg240, romMonochrome240, nativeDark240, nativeMonochrome240)
                .forEach { if (!it.isRecycled) it.recycle() }
            null
        } finally {
            pureHandle?.close()
        }
    }

    private fun findRomPresetPng(romDir: File, baseName: String, prefixes: List<String>): File? {
        for (p in prefixes) {
            File(romDir, "$p$baseName").takeIf { it.isFile }?.let { return it }
        }
        File(romDir, baseName).takeIf { it.isFile }?.let { return it }
        return romDir.listFiles()?.firstOrNull { f ->
            f.isFile &&
                f.name.endsWith("_$baseName") &&
                !f.name.contains("_1x2") &&
                !f.name.contains("_2x1") &&
                !f.name.contains("_2x2")
        }
    }

    private fun decodeScaled240(file: File): Bitmap? {
        val raw = SafeBitmaps.decodeFile(file, maxEdge = 1024) ?: return null
        if (raw.width == 240 && raw.height == 240) return raw
        val scaled = Bitmap.createScaledBitmap(raw, 240, 240, true)
        if (scaled !== raw) raw.recycle()
        return SafeBitmaps.ensureSoftwareArgb(scaled, recycleInputIfConverted = true)
    }

    private fun normalizeAlphaToPureBlack240(src: Bitmap): Bitmap {
        val sw = SafeBitmaps.ensureSoftwareArgb(src, recycleInputIfConverted = false)
        val scaled = if (sw.width == 240 && sw.height == 240) sw else Bitmap.createScaledBitmap(sw, 240, 240, true)
        val px = IntArray(240 * 240)
        scaled.getPixels(px, 0, 240, 0, 0, 240, 240)
        if (scaled !== sw && scaled !== src) scaled.recycle()
        if (sw !== src) sw.recycle()
        for (i in px.indices) {
            px[i] = px[i] and -0x1000000
        }
        return Bitmap.createBitmap(px, 240, 240, Bitmap.Config.ARGB_8888)
    }

    private fun extractNativeNightIcon240(appInfo: ApplicationInfo, iconRes: Int): Bitmap? {
        return runCatching {
            openPureResources(appInfo, nightMode = true)?.use { nightHandle ->
                val nightDrawable = runCatching {
                    nightHandle.res.getDrawableForDensity(iconRes, DisplayMetrics.DENSITY_XXXHIGH, null)
                }.getOrNull() ?: return@use null
                if (nightDrawable is AdaptiveIconDrawable) {
                    val fullBmp = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
                    val c = Canvas(fullBmp)
                    SafeBitmaps.drawDrawable(c, nightDrawable.background, 0, 0, CANVAS_SIZE, CANVAS_SIZE)
                    SafeBitmaps.drawDrawable(c, nightDrawable.foreground, 0, 0, CANVAS_SIZE, CANVAS_SIZE)
                    val cropped = Bitmap.createBitmap(fullBmp, 45, 45, 342, 342)
                    if (cropped !== fullBmp) fullBmp.recycle()
                    val out240 = Bitmap.createScaledBitmap(cropped, 240, 240, true)
                    if (cropped !== out240) cropped.recycle()
                    out240
                } else {
                    val out240 = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                    val c = Canvas(out240)
                    UnifiedIconComposer.drawOfficialDarkPlate(c, 240, 240)
                    SafeBitmaps.drawDrawable(c, nightDrawable, 0, 0, 240, 240)
                    out240
                }
            }
        }.getOrNull()
    }

    private fun isGenuineTransparentMonochrome(d: Drawable): Boolean {
        return try {
            val sz = 96
            val bmp = renderDrawable(d, sz)
            val px = IntArray(sz * sz)
            bmp.getPixels(px, 0, sz, 0, 0, sz, sz)
            bmp.recycle()
            var vpCnt = 0
            var opaqueCnt = 0
            for (y in 12 until 84) {
                val ro = y * sz
                for (x in 12 until 84) {
                    vpCnt++
                    if (((px[ro + x] ushr 24) and 0xFF) > 128) opaqueCnt++
                }
            }
            val ratio = opaqueCnt.toFloat() / max(1, vpCnt).toFloat()
            ratio in 0.008f..0.64f
        } catch (_: Throwable) {
            false
        }
    }

    private fun renderDrawable(d: Drawable, size: Int): Bitmap =
        SafeBitmaps.renderDrawable(d, size)

    private fun bitmapOpaqueAspect(bmp: Bitmap): Float {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var maxX = -1; var minY = h; var maxY = -1; var cnt = 0
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                if (((px[ro + x] ushr 24) and 0xFF) > 128) {
                    cnt++
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
            }
        }
        if (cnt < 80 || maxX < minX) return -1f
        return (maxX - minX + 1).toFloat() / max(1, maxY - minY + 1).toFloat()
    }

    private fun loadRomPresetUxRecPair(
        context: Context,
        pkg: String,
    ): Pair<Bitmap, Bitmap?>? {
        return try {
            val romDir = RootDeployer.findRomPresetUxDir(pkg) ?: return null
            if (!romDir.isDirectory) return null
            val prefixes = getCustomIconActivityPrefixes(context, pkg)
            val fg = findRomPresetPng(romDir, "recfg.png", prefixes)?.let { SafeBitmaps.decodeFile(it, maxEdge = 1024) }
                ?: return null
            val bg = findRomPresetPng(romDir, "recbg.png", prefixes)?.let { SafeBitmaps.decodeFile(it, maxEdge = 1024) }
            fg to bg
        } catch (_: Throwable) {
            null
        }
    }
}
