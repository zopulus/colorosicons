package io.github.zopulus.cosicons.core

import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Xml
import androidx.compose.runtime.Immutable
import io.github.zopulus.cosicons.R
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ShellResult(
    val code: Int,
    val stdout: String,
    val stderr: String,
)

data class UxExistingState(
    val uxMonoPackages: Set<String> = emptySet(),
    val uxDarkPackages: Set<String> = emptySet(),
    val uxArtPlusPackages: Set<String> = emptySet(),
    val officialMonoPackages: Set<String> = emptySet(),
    val officialDarkPackages: Set<String> = emptySet(),
    val officialArtPlusPackages: Set<String> = emptySet(),
    val restorableDark: Set<String> = emptySet(),
    val restorableArtPlus: Set<String> = emptySet(),
    val restorableMonet: Set<String> = emptySet(),
    val restorableAll: Set<String> = emptySet(),
)

@Immutable
data class ManagedByMode(
    val dark: Set<String> = emptySet(),
    val artPlus: Set<String> = emptySet(),
    val monet: Set<String> = emptySet(),
) {
    val allPackages: Set<String> = when {
        dark.isEmpty() && artPlus.isEmpty() && monet.isEmpty() -> emptySet()
        else -> LinkedHashSet<String>(dark.size + artPlus.size + monet.size).apply {
            addAll(dark)
            addAll(artPlus)
            addAll(monet)
        }
    }

    fun forMode(mode: IconTargetMode): Set<String> = when (mode) {
        IconTargetMode.DARK -> dark
        IconTargetMode.ART_PLUS -> artPlus
        IconTargetMode.MONET -> monet
    }
}

data class StagedPkgMeta(
    val darkRatio: Float? = null,
    val darkTintWhite: Boolean? = null,
    val artRatio: Float? = null,
    val monetRatio: Float? = null,
) {
    fun ratioFor(mode: IconTargetMode): Float? = when (mode) {
        IconTargetMode.DARK -> darkRatio
        IconTargetMode.ART_PLUS -> artRatio
        IconTargetMode.MONET -> monetRatio
    }
}

@Immutable
data class StagedByMode(
    val dark: Set<String> = emptySet(),
    val artPlus: Set<String> = emptySet(),
    val monet: Set<String> = emptySet(),
) {
    val allPackages: Set<String> = when {
        dark.isEmpty() && artPlus.isEmpty() && monet.isEmpty() -> emptySet()
        else -> LinkedHashSet<String>(dark.size + artPlus.size + monet.size).apply {
            addAll(dark)
            addAll(artPlus)
            addAll(monet)
        }
    }

    fun forMode(mode: IconTargetMode): Set<String> = when (mode) {
        IconTargetMode.DARK -> dark
        IconTargetMode.ART_PLUS -> artPlus
        IconTargetMode.MONET -> monet
    }

    fun modesForPackage(pkg: String): List<IconTargetMode> = buildList {
        if (dark.contains(pkg)) add(IconTargetMode.DARK)
        if (artPlus.contains(pkg)) add(IconTargetMode.ART_PLUS)
        if (monet.contains(pkg)) add(IconTargetMode.MONET)
    }

    fun summaryForPackage(pkg: String): String =
        modesForPackage(pkg).joinToString(" · ") { it.shortTitle }
}

@Immutable
data class FolderBackupItem(
    val fileName: String,
    val displayTime: String,
    val appCount: Int,
    val sourceMode: WorkMode = WorkMode.ROOT,
)

data class BackupArchiveInspection(
    val sourceMode: WorkMode,
    val displayTime: String?,
    val appCount: Int,
)

object RootDeployer {

    private val shellReaders = Executors.newCachedThreadPool { task ->
        Thread(task, "CosIcons-shell-reader").apply { isDaemon = true }
    }

    @Volatile
    internal var testSuExecutor: ((String) -> ShellResult)? = null

    @Volatile
    internal var testUxRootOverride: String? = null

    @Volatile
    internal var testDownloadsDirOverride: File? = null

    fun execSu(script: String): ShellResult {
        testSuExecutor?.let { return it(script) }
        val startedMarker = "COSICONS_SHELL_READY"
        fun execute(vararg command: String): Pair<ShellResult, Boolean> {
            val process = ProcessBuilder(*command).start()
            try {
                val stdout = shellReaders.submit(Callable { process.inputStream.bufferedReader().use { it.readText() } })
                val stderr = shellReaders.submit(Callable { process.errorStream.bufferedReader().use { it.readText() } })
                try {
                    process.outputStream.bufferedWriter().use { writer ->
                        writer.write("echo $startedMarker >&2\n")
                        writer.write(script)
                        writer.write("\nexit\n")
                    }
                } catch (brokenPipe: java.io.IOException) {
                    if (process.isAlive) process.waitFor()
                    if (process.exitValue() == 0) throw brokenPipe
                }
                val code = process.waitFor()
                val errors = stderr.get()
                val started = errors.lineSequence().any { it.trim() == startedMarker }
                val cleanErrors = errors.lineSequence().filterNot { it.trim() == startedMarker }.joinToString("\n")
                return ShellResult(code, stdout.get(), cleanErrors) to started
            } finally {
                process.destroy()
            }
        }
        return try {
            val (first, started) = execute("su", "-M")
            val result = if (first.code != 0 && !started) execute("su").first else first
            if (result.code != 0) AppDiagnosticLogger.warn("SuShell", "su exited with code=" + result.code)
            result
        } catch (error: Exception) {
            if (error is InterruptedException) Thread.currentThread().interrupt()
            ShellResult(-1, "", error.message ?: "su failed")
        }
    }

    fun checkRootAccess(): Boolean {
        val res = execSu("id")
        return res.code == 0 && res.stdout.contains("uid=0")
    }

    @Volatile
    private var cachedUxRoot: String? = null

    private const val DEFAULT_UXMORPH_CDN_HOST = "https://icon-auto.allawnfs.com"
    private const val REGISTRY_CACHE_TTL_MS = 5 * 60 * 1000L

    private data class UxMorphCloudEntry(
        val path: String,
        val md5: String,
    )

    private data class CachedCloudMeta(
        val loadedAtMs: Long,
        val cdnHost: String,
        val cloudEntries: Map<String, UxMorphCloudEntry>,
        val iconDbPublished: Set<String>,
    )

    private data class OfficialUxRegistry(
        val uxDesignUid: Int?,
        val cdnHost: String,
        val romPresetDirs: Map<String, File>,
        val cloudEntries: Map<String, UxMorphCloudEntry>,
        val iconDbPublished: Set<String>,
        val installedPackages: Set<String>,
    ) {
        fun isFirstPartySystemApp(context: Context, pkg: String): Boolean {
            val appInfo = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
            return PureIconScanner.isOppoOfficialApp(pkg, appInfo)
        }

        fun isOfficialPackage(context: Context, pkg: String): Boolean {
            if (romPresetDirs.containsKey(pkg) || cloudEntries.containsKey(pkg) || iconDbPublished.contains(pkg)) {
                return true
            }
            return isFirstPartySystemApp(context, pkg)
        }

        fun isUntouchedOfficialFile(pkg: String, fileName: String, fileUid: Int, fileSize: Long): Boolean {
            if (uxDesignUid != null && fileUid == uxDesignUid) return true
            if (fileUid == 0) {
                val romFile = romPresetDirs[pkg]?.let { File(it, fileName) }
                if (romFile != null && romFile.isFile && romFile.length() == fileSize) {
                    return true
                }
            }
            return false
        }
    }

    @Volatile
    private var cachedCloudMeta: CachedCloudMeta? = null
    private val cloudMetaLock = Any()

    private fun isSafeUxDirName(name: String): Boolean =
        name.isNotEmpty() &&
            name != "." &&
            name != ".." &&
            name.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }

    internal fun isUserIconPackage(pkg: String, selfPkg: String): Boolean =
        isSafeUxDirName(pkg) && pkg != "com.android.launcher" && !isCosIconsSelfPackage(pkg, selfPkg)

    internal fun resolveUxTargetPkg(context: Context, pkg: String): String =
        PureIconScanner.resolveUxIconTargetPackage(context.packageManager, pkg)

    internal fun isSafeActivityPrefix(name: String): Boolean =
        name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '$' }

    @Volatile
    private var cachedRomPresetDirs: Map<String, File>? = null

    private fun scanRomPresetUxDirs(): Map<String, File> {
        cachedRomPresetDirs?.let { return it }
        val result = LinkedHashMap<String, File>()
        val roots = listOf(
            File("/system/media/theme/uxicons/hdpi"),
            File("/product/media/theme/uxicons/hdpi"),
            File("/my_stock/media/theme/uxicons/hdpi"),
            File("/my_product/media/theme/uxicons/hdpi"),
        )
        for (root in roots) {
            if (!root.isDirectory) continue
            root.listFiles()?.forEach { dir ->
                if (dir.isDirectory && !dir.name.startsWith("icons-") && isSafeUxDirName(dir.name)) {
                    result[dir.name] = dir
                }
            }
        }
        cachedRomPresetDirs = result
        return result
    }

    internal fun findRomPresetUxDir(pkg: String): File? = scanRomPresetUxDirs()[pkg]

    /**
     * Discovers ColorOS official icon modes (`officialDark`, `officialArtPlus`, `officialMono`)
     * with **zero `su` / Root calls** by inspecting world-readable ROM preset folders
     * (`/my_product/media/theme/uxicons/hdpi` & `/my_stock/media/theme/uxicons/hdpi`),
     * local pre-overwrite backups, and any previously cached `official_ux_modes_v1.tsv`.
     */
    fun scanOfficialModesWithoutRoot(context: Context): UxExistingState {
        val selfPkg = context.packageName
        val romPresets = scanRomPresetUxDirs()
        val modesCache = loadOfficialModesCache(context)
        val backupRoot = File(context.filesDir, "original_backups")

        val uxMono = HashSet<String>()
        val uxDark = HashSet<String>()
        val uxArt = HashSet<String>()
        val officialMono = HashSet<String>()
        val officialDark = HashSet<String>()
        val officialArt = HashSet<String>()

        for ((pkg, dir) in romPresets) {
            if (isCosIconsSelfPackage(pkg, selfPkg)) continue
            val appInfo = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
            val isFirstParty = PureIconScanner.isOppoOfficialApp(pkg, appInfo)
            dir.listFiles()?.forEach { rf ->
                if (rf.isFile) {
                    val fn = rf.name
                    if (isModeMarkerFile(fn, IconTargetMode.DARK)) {
                        officialDark.add(pkg)
                        if (isFirstParty) uxDark.add(pkg)
                    }
                    if (isModeMarkerFile(fn, IconTargetMode.ART_PLUS)) {
                        officialArt.add(pkg)
                        if (isFirstParty) uxArt.add(pkg)
                    }
                    if (isModeMarkerFile(fn, IconTargetMode.MONET)) {
                        officialMono.add(pkg)
                        if (isFirstParty) uxMono.add(pkg)
                    }
                }
            }
        }

        if (backupRoot.isDirectory) {
            backupRoot.listFiles()?.forEach { pkgBkDir ->
                val pkg = pkgBkDir.name
                if (pkgBkDir.isDirectory &&
                    isSafeUxDirName(pkg) &&
                    !isCosIconsSelfPackage(pkg, selfPkg) &&
                    !File(pkgBkDir, ".was_absent").exists()
                ) {
                    pkgBkDir.listFiles()?.forEach { bf ->
                        if (bf.isFile) {
                            val fn = bf.name
                            if (isModeMarkerFile(fn, IconTargetMode.DARK)) officialDark.add(pkg)
                            if (isModeMarkerFile(fn, IconTargetMode.ART_PLUS)) officialArt.add(pkg)
                            if (isModeMarkerFile(fn, IconTargetMode.MONET)) officialMono.add(pkg)
                        }
                    }
                }
            }
        }

        for ((pkg, rawMask) in modesCache) {
            if (isCosIconsSelfPackage(pkg, selfPkg)) continue
            val appInfo = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
            val isFirstParty = PureIconScanner.isOppoOfficialApp(pkg, appInfo)
            if ((rawMask and MODE_BIT_DARK) != 0) {
                officialDark.add(pkg)
                if (isFirstParty) uxDark.add(pkg)
            }
            if ((rawMask and MODE_BIT_ART) != 0) {
                officialArt.add(pkg)
                if (isFirstParty) uxArt.add(pkg)
            }
            if ((rawMask and MODE_BIT_MONET) != 0) {
                officialMono.add(pkg)
                if (isFirstParty) uxMono.add(pkg)
            }
        }

        if (resolveUxTargetPkg(context, PureIconScanner.PKG_PHONE_MANAGER_SHELL) == PureIconScanner.PKG_PHONE_MANAGER_TARGET) {
            val src = PureIconScanner.PKG_PHONE_MANAGER_TARGET
            val dst = PureIconScanner.PKG_PHONE_MANAGER_SHELL
            if (officialMono.contains(src)) officialMono.add(dst)
            if (officialDark.contains(src)) officialDark.add(dst)
            if (officialArt.contains(src)) officialArt.add(dst)
            if (uxMono.contains(src)) uxMono.add(dst)
            if (uxDark.contains(src)) uxDark.add(dst)
            if (uxArt.contains(src)) uxArt.add(dst)
        }

        return UxExistingState(
            uxMonoPackages = uxMono,
            uxDarkPackages = uxDark,
            uxArtPlusPackages = uxArt,
            officialMonoPackages = officialMono,
            officialDarkPackages = officialDark,
            officialArtPlusPackages = officialArt,
        )
    }

    private fun parseUxMorphHostFromPrefsXml(xmlFile: File): String? {
        if (!xmlFile.isFile) return null
        return runCatching {
            xmlFile.inputStream().use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG &&
                        parser.name == "string" &&
                        parser.getAttributeValue(null, "name") == "artifact_response_body"
                    ) {
                        val body = parser.nextText().trim()
                        if (body.isNotEmpty()) {
                            val host = JSONObject(body)
                                .optJSONObject("data")
                                ?.optJSONObject("fileHost")
                                ?.optString("auto")
                                ?.trim()
                                ?.trimEnd('/')
                            if (!host.isNullOrEmpty() && host.startsWith("http")) {
                                return@runCatching host
                            }
                        }
                    }
                    event = parser.next()
                }
                null
            }
        }.getOrNull()
    }

    private fun loadOfficialRegistry(context: Context, forceRefresh: Boolean = false): OfficialUxRegistry {
        val pm = context.packageManager
        val uxDesignUid = runCatching { pm.getApplicationInfo("com.oplus.uxdesign", 0).uid }.getOrNull()
        val installedPkgs = runCatching {
            pm.getInstalledApplications(0).mapTo(HashSet()) { it.packageName }
        }.getOrDefault(emptySet())
        val romPresets = scanRomPresetUxDirs()

        val now = System.currentTimeMillis()
        val existing = cachedCloudMeta
        val meta = if (!forceRefresh && existing != null && now - existing.loadedAtMs < REGISTRY_CACHE_TTL_MS) {
            existing
        } else {
            synchronized(cloudMetaLock) {
                val recheck = cachedCloudMeta
                if (!forceRefresh && recheck != null && now - recheck.loadedAtMs < REGISTRY_CACHE_TTL_MS) {
                    recheck
                } else {
                    val metaDir = File(context.cacheDir, "official_uxdesign_meta").apply {
                        deleteRecursively()
                        mkdirs()
                    }
                    val copyScript = """
                        UXD=/data/data/com.oplus.uxdesign
                        if [ -d "${'$'}UXD/databases" ]; then
                          cp -f "${'$'}UXD/databases/UxMorph.db"* "${metaDir.absolutePath}/" 2>/dev/null || true
                          cp -f "${'$'}UXD/databases/icon.db"* "${metaDir.absolutePath}/" 2>/dev/null || true
                        fi
                        if [ -f "${'$'}UXD/shared_prefs/UxMorph.xml" ]; then
                          cp -f "${'$'}UXD/shared_prefs/UxMorph.xml" "${metaDir.absolutePath}/UxMorph.xml" 2>/dev/null || true
                        fi
                        chmod 0666 "${metaDir.absolutePath}"/* 2>/dev/null || true
                        echo META_COPIED
                    """.trimIndent()
                    execSu(copyScript)

                    val cdnHost = parseUxMorphHostFromPrefsXml(File(metaDir, "UxMorph.xml"))
                        ?: DEFAULT_UXMORPH_CDN_HOST

                    val cloudMap = HashMap<String, UxMorphCloudEntry>(1400)
                    val morphDbFile = File(metaDir, "UxMorph.db")
                    if (morphDbFile.isFile && morphDbFile.length() > 0L) {
                        runCatching {
                            SQLiteDatabase.openDatabase(
                                morphDbFile.absolutePath,
                                null,
                                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                            ).use { db ->
                                db.rawQuery("SELECT packageName, artifactInfo FROM ux_morph", null).use { cur ->
                                    while (cur.moveToNext()) {
                                        val pkg = cur.getString(0)?.trim().orEmpty()
                                        val rawJson = cur.getString(1)?.trim().orEmpty()
                                        if (pkg.isEmpty() || rawJson.isEmpty() || !isSafeUxDirName(pkg)) continue
                                        val fi = JSONObject(rawJson).optJSONObject("fileInfo") ?: continue
                                        val p = fi.optString("path").trim()
                                        val m = fi.optString("md5").trim().lowercase(Locale.US)
                                        if (p.isNotEmpty()) {
                                            cloudMap[pkg] = UxMorphCloudEntry(
                                                path = if (p.startsWith("/")) p else "/$p",
                                                md5 = m,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val publishedSet = HashSet<String>(160)
                    val iconDbFile = File(metaDir, "icon.db")
                    if (iconDbFile.isFile && iconDbFile.length() > 0L) {
                        runCatching {
                            SQLiteDatabase.openDatabase(
                                iconDbFile.absolutePath,
                                null,
                                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                            ).use { db ->
                                db.rawQuery(
                                    "SELECT package_name FROM icon WHERE status != 0 OR aid_status = 'published'",
                                    null,
                                ).use { cur ->
                                    while (cur.moveToNext()) {
                                        val pkg = cur.getString(0)?.trim().orEmpty()
                                        if (isSafeUxDirName(pkg)) publishedSet.add(pkg)
                                    }
                                }
                            }
                        }
                    }

                    metaDir.deleteRecursively()
                    CachedCloudMeta(
                        loadedAtMs = System.currentTimeMillis(),
                        cdnHost = cdnHost,
                        cloudEntries = cloudMap,
                        iconDbPublished = publishedSet,
                    ).also { cachedCloudMeta = it }
                }
            }
        }

        return OfficialUxRegistry(
            uxDesignUid = uxDesignUid,
            cdnHost = meta.cdnHost,
            romPresetDirs = romPresets,
            cloudEntries = meta.cloudEntries,
            iconDbPublished = meta.iconDbPublished,
            installedPackages = installedPkgs,
        )
    }

    fun detectUxRoot(): String {
        testUxRootOverride?.let { return it }
        cachedUxRoot?.let { return it }
        val res = execSu("if [ -d /data/oplus/uxicons ]; then echo /data/oplus/uxicons; elif [ -d /data/oppo/uxicons ]; then echo /data/oppo/uxicons; else echo /data/oplus/uxicons; fi")
        val resolved = res.stdout.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("/data/") }
            ?: "/data/oplus/uxicons"
        if (res.code == 0) {
            cachedUxRoot = resolved
        }
        return resolved
    }

    private data class ScannedUxFileMeta(
        val fileName: String,
        val uid: Int,
        val size: Long,
    )

    private data class RawUxScanSnapshot(
        val dirUids: Map<String, Int>,
        val filesByPkg: Map<String, List<ScannedUxFileMeta>>,
    )

    private fun scanRawUxSnapshot(): RawUxScanSnapshot? {
        val overrideUx = testUxRootOverride
        val sh = if (overrideUx != null) {
            """
                UX="$overrideUx"
                if [ -d "${'$'}UX" ]; then
                  find "${'$'}UX" -mindepth 1 -maxdepth 1 -type d -exec stat -c "D|%u|%n" {} + 2>/dev/null
                  find "${'$'}UX" -mindepth 2 -maxdepth 2 \( -name "*monochrome.png" -o -name "*rec_night.png" -o -name "*nsd.png" -o -name "*recfg.png" \) -exec stat -c "F|%u|%s|%n" {} + 2>/dev/null
                fi
            """.trimIndent()
        } else {
            """
                UX=/data/oplus/uxicons
                [ -d "${'$'}UX" ] || UX=/data/oppo/uxicons
                if [ -d "${'$'}UX" ]; then
                  find "${'$'}UX" -mindepth 1 -maxdepth 1 -type d -exec stat -c "D|%u|%n" {} + 2>/dev/null
                  find "${'$'}UX" -mindepth 2 -maxdepth 2 \( -name "*monochrome.png" -o -name "*rec_night.png" -o -name "*nsd.png" -o -name "*recfg.png" \) -exec stat -c "F|%u|%s|%n" {} + 2>/dev/null
                fi
            """.trimIndent()
        }
        val res = execSu(sh)
        if (res.code != 0) return null
        val dirUids = HashMap<String, Int>(256)
        val filesByPkg = HashMap<String, MutableList<ScannedUxFileMeta>>(256)
        for (rawLine in res.stdout.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("D|")) {
                val p1 = line.indexOf('|', 2)
                if (p1 <= 2) continue
                val uid = line.substring(2, p1).toIntOrNull() ?: -1
                val path = line.substring(p1 + 1)
                val pkg = path.substringAfterLast('/')
                if (isSafeUxDirName(pkg)) {
                    dirUids[pkg] = uid
                }
            } else if (line.startsWith("F|")) {
                val p1 = line.indexOf('|', 2)
                if (p1 <= 2) continue
                val p2 = line.indexOf('|', p1 + 1)
                if (p2 <= p1 + 1) continue
                val uid = line.substring(2, p1).toIntOrNull() ?: -1
                val size = line.substring(p1 + 1, p2).toLongOrNull() ?: -1L
                val path = line.substring(p2 + 1)
                val slashIdx = path.lastIndexOf('/')
                if (slashIdx <= 0) continue
                val fn = path.substring(slashIdx + 1)
                val parentPath = path.substring(0, slashIdx)
                val pkg = parentPath.substringAfterLast('/')
                if (isSafeUxDirName(pkg) && fn.isNotEmpty()) {
                    filesByPkg.getOrPut(pkg) { ArrayList(4) }.add(ScannedUxFileMeta(fn, uid, size))
                }
            }
        }
        return RawUxScanSnapshot(dirUids = dirUids, filesByPkg = filesByPkg)
    }

    private fun isModeMarkerFile(fn: String, mode: IconTargetMode): Boolean = when (mode) {
        IconTargetMode.MONET -> fn == "monochrome.png" || fn.endsWith("_monochrome.png")
        IconTargetMode.DARK -> fn == "rec_night.png" || fn.endsWith("_rec_night.png") || fn == "nsd.png" || fn.endsWith("_nsd.png")
        IconTargetMode.ART_PLUS -> fn == "recfg.png" || fn.endsWith("_recfg.png")
    }

    private const val OFFICIAL_MODES_CACHE_FILE = "official_ux_modes_v1.tsv"
    private const val SELF_UX_SYNC_MARKER = ".self_ux_dark_v4"
    private const val MODE_BIT_DARK = 1
    private const val MODE_BIT_ART = 2
    private const val MODE_BIT_MONET = 4
    private const val MODE_BIT_AUTHORITATIVE = 8
    private const val MODE_BITS_ALL = MODE_BIT_DARK or MODE_BIT_ART or MODE_BIT_MONET

    private fun modeBitFor(mode: IconTargetMode): Int = when (mode) {
        IconTargetMode.DARK -> MODE_BIT_DARK
        IconTargetMode.ART_PLUS -> MODE_BIT_ART
        IconTargetMode.MONET -> MODE_BIT_MONET
    }

    private fun isCosIconsSelfPackage(pkg: String, selfPkg: String): Boolean =
        pkg == selfPkg || pkg == CompanionIconPackBuilder.COMPANION_PACK_PACKAGE

    private fun loadOfficialModesCache(context: Context): HashMap<String, Int> {
        val map = HashMap<String, Int>(256)
        val file = File(context.filesDir, OFFICIAL_MODES_CACHE_FILE)
        if (!file.isFile) return map
        runCatching {
            file.forEachLine(Charsets.UTF_8) { line ->
                val tab = line.indexOf('\t')
                if (tab > 0) {
                    val pkg = line.substring(0, tab)
                    val mask = line.substring(tab + 1).trim().toIntOrNull() ?: 0
                    if (pkg.isNotEmpty() && mask != 0) map[pkg] = mask
                }
            }
        }
        return map
    }

    private fun saveOfficialModesCache(context: Context, map: Map<String, Int>) {
        runCatching {
            val sb = StringBuilder(map.size * 36)
            for ((pkg, mask) in map) {
                if (mask != 0) {
                    sb.append(pkg).append('\t').append(mask).append('\n')
                }
            }
            File(context.filesDir, OFFICIAL_MODES_CACHE_FILE).writeText(sb.toString(), Charsets.UTF_8)
        }
    }

    /**
     * Syncs CosIcons's own transparent night foreground (`rec_night*.png`) into
     * `/data/oplus/uxicons/io.github.zopulus.cosicons/` in ROOT mode so ColorOS Launcher composites
     * its native `#383838 -> #151515` dark plate identically to all other dark icons (avoiding APK
     * adaptive `0.84f` DarkModeFilter dimming and light-UI white fallback).
     *
     * Intentionally omits (and cleans up any stale) `monochrome*.png` so ColorOS Launcher uses the
     * APK's native `<monochrome>` vector directly without double viewport magnification, and maps
     * ColorOS's `[25..215]` (`190/240`) visible adaptive viewport 1:1 across 1×1 (`240×240`),
     * 1×2 (`240×820`), 2×1 (`820×240`), and 2×2 (`704×704`).
     */
    @Synchronized
    fun ensureSelfUxIcons(context: Context) {
        val selfPkg = context.packageName
        val expectedStamp = runCatching {
            "4_${context.packageManager.getPackageInfo(selfPkg, 0).longVersionCode}"
        }.getOrDefault("4")
        val uxRoot = detectUxRoot()
        val marker = File(context.filesDir, SELF_UX_SYNC_MARKER)
        if (marker.isFile && runCatching { marker.readText(Charsets.UTF_8).trim() }.getOrNull() == expectedStamp) {
            val check = execSu("if [ -f \"$uxRoot/$selfPkg/rec_night.png\" ] && [ -f \"$uxRoot/$selfPkg/nsd.png\" ] && [ ! -f \"$uxRoot/$selfPkg/monochrome.png\" ]; then echo OK; fi")
            if (check.code == 0 && check.stdout.contains("OK")) return
        }
        runCatching {
            val stageDir = File(context.cacheDir, "self_ux_stage").apply {
                deleteRecursively()
                mkdirs()
            }
            val nightCfg = Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            }
            val nightCtx = context.createConfigurationContext(nightCfg)
            val nightFg = nightCtx.getDrawable(R.drawable.ic_launcher_foreground) ?: return

            // ColorOS visible viewport inside 240x240 adaptive drawable is [25..215] (190x190 -> inset = 25/190).
            fun writeNightTile(canvasW: Int, canvasH: Int, faceSize: Int, outFile: File, bgColor: Int? = null) {
                val bmp = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
                val inset = Math.round(faceSize * (25f / 190f))
                val left = (canvasW - faceSize) / 2 - inset
                val top = (canvasH - faceSize) / 2 - inset
                val span = faceSize + inset * 2
                val c = Canvas(bmp)
                if (bgColor != null) {
                    c.drawColor(bgColor)
                }
                nightFg.mutate().apply {
                    setBounds(left, top, left + span, top + span)
                    draw(c)
                }
                FileOutputStream(outFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
                bmp.recycle()
            }

            writeNightTile(240, 240, 240, File(stageDir, "nsd.png"), bgColor = 0xFF0F0F0F.toInt())
            writeNightTile(240, 240, 240, File(stageDir, "rec_night.png"))
            writeNightTile(704, 704, 704, File(stageDir, "rec_night_2x2.png"))
            writeNightTile(240, 820, 240, File(stageDir, "rec_night_1x2.png"))
            writeNightTile(820, 240, 240, File(stageDir, "rec_night_2x1.png"))

            val uxOwner = runCatching {
                context.packageManager.getApplicationInfo("com.oplus.uxdesign", 0).uid
            }.getOrNull() ?: 1000
            val sh = """
                set -e
                had_mono=0
                if [ -f "$uxRoot/$selfPkg/monochrome.png" ]; then had_mono=1; fi
                mkdir -p "$uxRoot/$selfPkg"
                chmod -R 0777 "$uxRoot/$selfPkg" 2>/dev/null || true
                rm -f "$uxRoot/$selfPkg"/*.png 2>/dev/null || true
                cp -f "${stageDir.absolutePath}"/*.png "$uxRoot/$selfPkg/"
                chown $uxOwner:$uxOwner "$uxRoot/$selfPkg" "$uxRoot/$selfPkg"/*.png 2>/dev/null || true
                chmod 0777 "$uxRoot/$selfPkg"
                chmod 0666 "$uxRoot/$selfPkg"/*.png
                restorecon -RF "$uxRoot/$selfPkg" 2>/dev/null || restorecon -R "$uxRoot/$selfPkg" 2>/dev/null || true
                if [ "${'$'}had_mono" = "1" ]; then
                  am force-stop com.android.launcher 2>/dev/null || true
                  rm -f /data/user_de/0/com.android.launcher/databases/app_icons.db* /data/data/com.android.launcher/databases/app_icons.db* 2>/dev/null || true
                  am force-stop com.android.launcher 2>/dev/null || true
                fi
                echo SELF_UX_OK
            """.trimIndent()
            val res = execSu(sh)
            stageDir.deleteRecursively()
            if (res.code == 0 && res.stdout.contains("SELF_UX_OK")) {
                File(context.filesDir, ".self_ux_dark_v3").delete()
                marker.writeText(expectedStamp, Charsets.UTF_8)
            }
        }
    }

    private fun probeCloudZipModesMask(reg: OfficialUxRegistry, pkg: String): Int {
        val entry = reg.cloudEntries[pkg] ?: return 0
        val url = reg.cdnHost + entry.path
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "okhttp/4.12.0")
                .get()
                .build()
            officialHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use 0
                val bytes = resp.body?.bytes() ?: return@use 0
                if (entry.md5.isNotEmpty() && !md5Hex(bytes).equals(entry.md5, ignoreCase = true)) {
                    return@use 0
                }
                var mask = 0
                ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                    var ze = zis.nextEntry
                    while (ze != null) {
                        val fn = ze.name.replace('\\', '/').substringAfterLast('/')
                        if (!ze.isDirectory && isSafePngFileName(fn)) {
                            if (isModeMarkerFile(fn, IconTargetMode.DARK)) mask = mask or MODE_BIT_DARK
                            if (isModeMarkerFile(fn, IconTargetMode.ART_PLUS)) mask = mask or MODE_BIT_ART
                            if (isModeMarkerFile(fn, IconTargetMode.MONET)) mask = mask or MODE_BIT_MONET
                        }
                        zis.closeEntry()
                        ze = zis.nextEntry
                    }
                }
                mask
            }
        }.getOrDefault(0)
    }

    fun scanUxIconStates(
        context: Context,
        managed: ManagedByMode = ManagedByMode(),
    ): UxExistingState {
        val snap = scanRawUxSnapshot() ?: return UxExistingState()

        val selfPkg = context.packageName
        val reg = loadOfficialRegistry(context, forceRefresh = false)
        val backupRoot = File(context.filesDir, "original_backups")
        val modesCache = loadOfficialModesCache(context)
        var modesCacheDirty = false

        val uxMono = HashSet<String>()
        val uxDark = HashSet<String>()
        val uxArt = HashSet<String>()
        val officialMono = HashSet<String>()
        val officialDark = HashSet<String>()
        val officialArt = HashSet<String>()

        // Pre-identify modified/missing cloud-official packages lacking authoritative mode cache
        // so any required CDN zip probes run in parallel (<150ms once, then cached permanently).
        val unprobedCloudPkgs = ArrayList<String>()
        for ((pkg, _) in snap.dirUids) {
            if (isCosIconsSelfPackage(pkg, selfPkg) || !reg.installedPackages.contains(pkg)) continue
            if (!reg.cloudEntries.containsKey(pkg) || reg.isFirstPartySystemApp(context, pkg)) continue
            val cachedEntry = modesCache[pkg] ?: 0
            if ((cachedEntry and MODE_BIT_AUTHORITATIVE) != 0) continue
            val files = snap.filesByPkg[pkg].orEmpty()
            val allUntouched = files.isNotEmpty() &&
                files.all { reg.isUntouchedOfficialFile(pkg, it.fileName, it.uid, it.size) }
            if (!allUntouched) {
                unprobedCloudPkgs.add(pkg)
            }
        }
        for (pkg in reg.iconDbPublished) {
            if (!isCosIconsSelfPackage(pkg, selfPkg) &&
                reg.installedPackages.contains(pkg) &&
                !snap.dirUids.containsKey(pkg) &&
                reg.cloudEntries.containsKey(pkg) &&
                !reg.isFirstPartySystemApp(context, pkg) &&
                ((modesCache[pkg] ?: 0) and MODE_BIT_AUTHORITATIVE) == 0
            ) {
                unprobedCloudPkgs.add(pkg)
            }
        }
        val probedCloudMasks = ConcurrentHashMap<String, Int>()
        if (unprobedCloudPkgs.isNotEmpty()) {
            val pool = Executors.newFixedThreadPool(unprobedCloudPkgs.size.coerceIn(1, 6))
            try {
                pool.invokeAll(
                    unprobedCloudPkgs.distinct().map { pkg ->
                        Callable {
                            val m = probeCloudZipModesMask(reg, pkg)
                            if (m != 0) probedCloudMasks[pkg] = m
                        }
                    },
                )
            } finally {
                pool.shutdownNow()
            }
        }

        fun resolveOfficialModesMask(pkg: String, files: List<ScannedUxFileMeta>): Int {
            var mask = 0
            // 1. Authoritative ROM preset directory (/my_product or /my_stock)
            reg.romPresetDirs[pkg]?.listFiles()?.forEach { rf ->
                if (rf.isFile) {
                    val fn = rf.name
                    if (isModeMarkerFile(fn, IconTargetMode.DARK)) mask = mask or MODE_BIT_DARK
                    if (isModeMarkerFile(fn, IconTargetMode.ART_PLUS)) mask = mask or MODE_BIT_ART
                    if (isModeMarkerFile(fn, IconTargetMode.MONET)) mask = mask or MODE_BIT_MONET
                }
            }
            // 2. Untouched official files currently in /data/oplus/uxicons/<pkg>/
            var hasModifiedOrMissing = files.isEmpty()
            for (f in files) {
                if (reg.isUntouchedOfficialFile(pkg, f.fileName, f.uid, f.size)) {
                    if (isModeMarkerFile(f.fileName, IconTargetMode.DARK)) mask = mask or MODE_BIT_DARK
                    if (isModeMarkerFile(f.fileName, IconTargetMode.ART_PLUS)) mask = mask or MODE_BIT_ART
                    if (isModeMarkerFile(f.fileName, IconTargetMode.MONET)) mask = mask or MODE_BIT_MONET
                } else {
                    hasModifiedOrMissing = true
                }
            }
            if (!hasModifiedOrMissing && mask != 0) {
                val stamped = mask or MODE_BIT_AUTHORITATIVE
                if (modesCache[pkg] != stamped) {
                    modesCache[pkg] = stamped
                    modesCacheDirty = true
                }
                return mask
            }
            // 3. Previously observed official modes cache
            val cachedRaw = modesCache[pkg] ?: 0
            val cachedModes = cachedRaw and MODE_BITS_ALL
            var isAuthoritative = (cachedRaw and MODE_BIT_AUTHORITATIVE) != 0 ||
                (mask != 0 && !reg.cloudEntries.containsKey(pkg))
            if (cachedModes != 0) {
                mask = mask or cachedModes
            }
            // 4. Pre-overwrite snapshot in original_backups/<pkg>/
            val pkgBkDir = File(backupRoot, pkg)
            if (pkgBkDir.isDirectory && !File(pkgBkDir, ".was_absent").exists()) {
                pkgBkDir.listFiles()?.forEach { bf ->
                    if (bf.isFile) {
                        val fn = bf.name
                        if (isModeMarkerFile(fn, IconTargetMode.DARK)) mask = mask or MODE_BIT_DARK
                        if (isModeMarkerFile(fn, IconTargetMode.ART_PLUS)) mask = mask or MODE_BIT_ART
                        if (isModeMarkerFile(fn, IconTargetMode.MONET)) mask = mask or MODE_BIT_MONET
                    }
                }
            }
            // 5. Parallel-probed UxMorph.db cloud zip result (ensures partially overridden cloud apps keep all official modes)
            val probed = probedCloudMasks[pkg] ?: 0
            if (probed != 0) {
                mask = mask or probed
                isAuthoritative = true
            }
            if (mask != 0) {
                val nextCacheVal = if (isAuthoritative) (mask or MODE_BIT_AUTHORITATIVE) else mask
                if (cachedRaw != nextCacheVal) {
                    modesCache[pkg] = nextCacheVal
                    modesCacheDirty = true
                }
            }
            return mask
        }

        fun isStillManagedOnDisk(pkg: String, mode: IconTargetMode): Boolean {
            val diskPkg = resolveUxTargetPkg(context, pkg)
            if (!snap.dirUids.containsKey(diskPkg)) return false
            val files = snap.filesByPkg[diskPkg].orEmpty()
            val modeFiles = files.filter { isModeMarkerFile(it.fileName, mode) }
            if (modeFiles.isEmpty()) return false
            if (reg.installedPackages.contains(diskPkg) &&
                reg.isOfficialPackage(context, diskPkg) &&
                modeFiles.all { f -> reg.isUntouchedOfficialFile(diskPkg, f.fileName, f.uid, f.size) }
            ) {
                return false
            }
            return true
        }
        val activeManaged = ManagedByMode(
            dark = managed.dark.filterTo(LinkedHashSet()) { isStillManagedOnDisk(it, IconTargetMode.DARK) },
            artPlus = managed.artPlus.filterTo(LinkedHashSet()) { isStillManagedOnDisk(it, IconTargetMode.ART_PLUS) },
            monet = managed.monet.filterTo(LinkedHashSet()) { isStillManagedOnDisk(it, IconTargetMode.MONET) },
        )
        if (activeManaged != managed) {
            saveManagedByMode(context, activeManaged)
        }
        val activeDiskDark = activeManaged.dark.mapTo(HashSet()) { resolveUxTargetPkg(context, it) }
        val activeDiskArt = activeManaged.artPlus.mapTo(HashSet()) { resolveUxTargetPkg(context, it) }
        val activeDiskMonet = activeManaged.monet.mapTo(HashSet()) { resolveUxTargetPkg(context, it) }
        val activeDiskAll = HashSet<String>(activeDiskDark.size + activeDiskArt.size + activeDiskMonet.size).apply {
            addAll(activeDiskDark)
            addAll(activeDiskArt)
            addAll(activeDiskMonet)
        }
        fun activeDiskForMode(mode: IconTargetMode): Set<String> = when (mode) {
            IconTargetMode.DARK -> activeDiskDark
            IconTargetMode.ART_PLUS -> activeDiskArt
            IconTargetMode.MONET -> activeDiskMonet
        }

        val restDark = LinkedHashSet<String>(activeManaged.dark)
        val restArt = LinkedHashSet<String>(activeManaged.artPlus)
        val restMonet = LinkedHashSet<String>(activeManaged.monet)
        val restAll = LinkedHashSet<String>(activeManaged.allPackages)

        for ((pkg, dirUid) in snap.dirUids) {
            if (isCosIconsSelfPackage(pkg, selfPkg)) continue
            val isUntouchedUxDesignDir = reg.uxDesignUid != null && dirUid == reg.uxDesignUid && !activeDiskAll.contains(pkg)
            val isInstalledOfficial = reg.installedPackages.contains(pkg) &&
                (reg.isOfficialPackage(context, pkg) || isUntouchedUxDesignDir)
            val files = snap.filesByPkg[pkg].orEmpty()

            if (reg.installedPackages.contains(pkg)) {
                if (files.any { isModeMarkerFile(it.fileName, IconTargetMode.DARK) }) uxDark.add(pkg)
                if (files.any { isModeMarkerFile(it.fileName, IconTargetMode.ART_PLUS) }) uxArt.add(pkg)
                if (files.any { isModeMarkerFile(it.fileName, IconTargetMode.MONET) }) uxMono.add(pkg)
            }

            if (!isInstalledOfficial) {
                if (isUntouchedUxDesignDir) {
                    continue
                }
                restAll.add(pkg)
                if (files.any { isModeMarkerFile(it.fileName, IconTargetMode.DARK) }) restDark.add(pkg)
                if (files.any { isModeMarkerFile(it.fileName, IconTargetMode.ART_PLUS) }) restArt.add(pkg)
                if (files.any { isModeMarkerFile(it.fileName, IconTargetMode.MONET) }) restMonet.add(pkg)
            } else {
                val isFirstParty = reg.isFirstPartySystemApp(context, pkg)
                val officialMask = resolveOfficialModesMask(pkg, files)
                if ((officialMask and MODE_BIT_DARK) != 0) {
                    officialDark.add(pkg)
                    if (isFirstParty) uxDark.add(pkg)
                }
                if ((officialMask and MODE_BIT_ART) != 0) {
                    officialArt.add(pkg)
                    if (isFirstParty) uxArt.add(pkg)
                }
                if ((officialMask and MODE_BIT_MONET) != 0) {
                    officialMono.add(pkg)
                    if (isFirstParty) uxMono.add(pkg)
                }
                if (isFirstParty && !activeDiskAll.contains(pkg)) {
                    continue
                }
                for (mode in IconTargetMode.entries) {
                    val modeFiles = files.filter { isModeMarkerFile(it.fileName, mode) }
                    val missingOfficialModeFile = !isFirstParty && (officialMask and modeBitFor(mode)) != 0 && modeFiles.isEmpty()
                    val modified = activeDiskForMode(mode).contains(pkg) ||
                        missingOfficialModeFile ||
                        modeFiles.any { f -> !reg.isUntouchedOfficialFile(pkg, f.fileName, f.uid, f.size) }
                    if (modified) {
                        when (mode) {
                            IconTargetMode.DARK -> restDark.add(pkg)
                            IconTargetMode.ART_PLUS -> restArt.add(pkg)
                            IconTargetMode.MONET -> restMonet.add(pkg)
                        }
                        restAll.add(pkg)
                    }
                }
            }
        }

        // Installed official packages without a /data/oplus/uxicons/<pkg> directory:
        // - First-party ROM preset apps naturally reside in /my_product or /my_stock without needing a /data copy
        // - Third-party official apps whose /data/oplus/uxicons/<pkg> directory was deleted are marked restorable
        val missingOfficialCandidates = HashSet<String>(reg.romPresetDirs.size + reg.iconDbPublished.size).apply {
            addAll(reg.romPresetDirs.keys)
            addAll(reg.iconDbPublished)
        }
        for (pkg in missingOfficialCandidates) {
            if (!isCosIconsSelfPackage(pkg, selfPkg) &&
                reg.installedPackages.contains(pkg) &&
                !snap.dirUids.containsKey(pkg)
            ) {
                val isFirstParty = reg.isFirstPartySystemApp(context, pkg)
                val officialMask = resolveOfficialModesMask(pkg, emptyList())
                if ((officialMask and MODE_BIT_DARK) != 0) {
                    officialDark.add(pkg)
                    if (isFirstParty) uxDark.add(pkg) else restDark.add(pkg)
                }
                if ((officialMask and MODE_BIT_ART) != 0) {
                    officialArt.add(pkg)
                    if (isFirstParty) uxArt.add(pkg) else restArt.add(pkg)
                }
                if ((officialMask and MODE_BIT_MONET) != 0) {
                    officialMono.add(pkg)
                    if (isFirstParty) uxMono.add(pkg) else restMonet.add(pkg)
                }
                if (!isFirstParty && officialMask != 0) {
                    restAll.add(pkg)
                }
            }
        }

        if (modesCacheDirty) {
            saveOfficialModesCache(context, modesCache)
        }

        if (reg.installedPackages.contains(PureIconScanner.PKG_PHONE_MANAGER_SHELL) &&
            reg.installedPackages.contains(PureIconScanner.PKG_PHONE_MANAGER_TARGET)
        ) {
            val src = PureIconScanner.PKG_PHONE_MANAGER_TARGET
            val dst = PureIconScanner.PKG_PHONE_MANAGER_SHELL
            if (uxMono.contains(src)) uxMono.add(dst)
            if (uxDark.contains(src)) uxDark.add(dst)
            if (uxArt.contains(src)) uxArt.add(dst)
            if (officialMono.contains(src)) officialMono.add(dst)
            if (officialDark.contains(src)) officialDark.add(dst)
            if (officialArt.contains(src)) officialArt.add(dst)
            if (PureIconScanner.isPhoneManagerTargetHiddenBehindShell(context.packageManager)) {
                if (restDark.remove(src)) restDark.add(dst)
                if (restArt.remove(src)) restArt.add(dst)
                if (restMonet.remove(src)) restMonet.add(dst)
                if (restAll.remove(src)) restAll.add(dst)
            } else {
                if (restDark.contains(src)) restDark.add(dst)
                if (restArt.contains(src)) restArt.add(dst)
                if (restMonet.contains(src)) restMonet.add(dst)
                if (restAll.contains(src)) restAll.add(dst)
            }
        }

        return UxExistingState(
            uxMonoPackages = uxMono,
            uxDarkPackages = uxDark,
            uxArtPlusPackages = uxArt,
            officialMonoPackages = officialMono,
            officialDarkPackages = officialDark,
            officialArtPlusPackages = officialArt,
            restorableDark = restDark,
            restorableArtPlus = restArt,
            restorableMonet = restMonet,
            restorableAll = restAll,
        )
    }

    private fun readSetFile(file: File): Set<String> {
        if (!file.isFile) return emptySet()
        return file.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    private fun writeSetFile(file: File, set: Set<String>) {
        file.writeText(set.sorted().joinToString("\n"))
    }

    fun getManagedByMode(context: Context): ManagedByMode {
        return ManagedByMode(
            dark = readSetFile(File(context.filesDir, "managed_dark.txt")).filterTo(LinkedHashSet()) { isUserIconPackage(it, context.packageName) },
            artPlus = readSetFile(File(context.filesDir, "managed_art.txt")).filterTo(LinkedHashSet()) { isUserIconPackage(it, context.packageName) },
            monet = readSetFile(File(context.filesDir, "managed_monet.txt")).filterTo(LinkedHashSet()) { isUserIconPackage(it, context.packageName) },
        )
    }

    internal fun saveManagedByMode(context: Context, m: ManagedByMode) {
        writeSetFile(File(context.filesDir, "managed_dark.txt"), m.dark)
        writeSetFile(File(context.filesDir, "managed_art.txt"), m.artPlus)
        writeSetFile(File(context.filesDir, "managed_monet.txt"), m.monet)
    }

    /**
     * Stops `com.android.launcher` before unlinking `app_icons.db*` (never hot-unlinking live
     * mmap'd WAL/SHM files under a running Launcher process), with zero sleep gap before `rm -f`
     * so `SystemUI` (`TouchInteractionService`) cannot reopen `app_icons.db` mid-unlink.
     */
    private fun StringBuilder.appendLauncherIconCacheReset(indent: String = "") {
        append(indent).append("am force-stop com.android.launcher 2>/dev/null || true\n")
        append(indent).append("rm -f /data/user_de/0/com.android.launcher/databases/app_icons.db* /data/data/com.android.launcher/databases/app_icons.db* 2>/dev/null || true\n")
        append(indent).append("am force-stop com.android.launcher 2>/dev/null || true\n")
    }

    fun refreshColorOsLauncher(): Boolean {
        val sh = buildString {
            appendLauncherIconCacheReset()
            append("echo REFRESH_OK\n")
        }
        val res = execSu(sh)
        return res.code == 0 && res.stdout.contains("REFRESH_OK")
    }

    private fun modeGlobList(mode: IconTargetMode): String = when (mode) {
        IconTargetMode.DARK -> "nsd.png rec_night.png rec_night_1x2.png rec_night_2x1.png rec_night_2x2.png"
        IconTargetMode.ART_PLUS -> "recfg.png recfg_1x2.png recfg_2x1.png recfg_2x2.png recbg.png recbg_1x2.png recbg_2x1.png recbg_2x2.png"
        IconTargetMode.MONET -> "monochrome.png monochrome_1x2.png monochrome_2x1.png monochrome_2x2.png"
    }

    fun hasDeployedModeOnDevice(context: Context, pkg: String, mode: IconTargetMode): Boolean {
        val diskPkg = resolveUxTargetPkg(context, pkg)
        if (!isSafeUxDirName(diskPkg)) return false
        val uxRoot = detectUxRoot()
        val marker = when (mode) {
            IconTargetMode.DARK -> "rec_night.png"
            IconTargetMode.ART_PLUS -> "recfg.png"
            IconTargetMode.MONET -> "monochrome.png"
        }
        val res = execSu("if [ -f \"$uxRoot/$diskPkg/$marker\" ]; then echo YES; fi")
        return res.code == 0 && res.stdout.contains("YES")
    }

    fun pullExistingModeFilesFromDevice(context: Context, pkg: String, mode: IconTargetMode, dstDir: File): Boolean {
        val diskPkg = resolveUxTargetPkg(context, pkg)
        if (!isSafeUxDirName(diskPkg)) return false
        val uxRoot = detectUxRoot()
        val names = modeGlobList(mode).split(' ')
        if (!dstDir.exists()) dstDir.mkdirs()
        val copyCmds = names.joinToString("\n") { fn ->
            "if [ -f \"$uxRoot/$diskPkg/$fn\" ]; then cp -f \"$uxRoot/$diskPkg/$fn\" \"${File(dstDir, fn).absolutePath}\" 2>/dev/null || true; fi"
        }
        val res = execSu("$copyCmds\nchmod 0666 \"${dstDir.absolutePath}\"/*.png 2>/dev/null || true\necho PULL_DONE")
        val marker = when (mode) {
            IconTargetMode.DARK -> "rec_night.png"
            IconTargetMode.ART_PLUS -> "recfg.png"
            IconTargetMode.MONET -> "monochrome.png"
        }
        return res.code == 0 && File(dstDir, marker).isFile
    }

    private fun StringBuilder.appendCopyPng(source: File, destination: String) {
        append("cp -f '${source.absolutePath}' '$destination'\n")
        append("chown system:system '$destination' 2>/dev/null || true\n")
        append("chmod 0666 '$destination'\n")
    }

    private fun StringBuilder.appendFinalizeManagedPkgDir(dirPath: String, dirMode: String) {
        append("chown system:system \"$dirPath\" 2>/dev/null || true\n")
        append("chmod $dirMode \"$dirPath\"\n")
        append("restorecon -RF \"$dirPath\" 2>/dev/null || restorecon -R \"$dirPath\" 2>/dev/null || true\n")
    }

    private fun StringBuilder.appendFirstTimeOriginalBackupIfNeeded(
        uxRoot: String,
        diskPkg: String,
        backupRoot: File,
        emittedBackupDiskPkgs: MutableSet<String>,
    ) {
        val pkgBackupDir = File(backupRoot, diskPkg)
        val markerFile = File(pkgBackupDir, ".backed_up")
        if (!markerFile.exists() && emittedBackupDiskPkgs.add(diskPkg)) {
            pkgBackupDir.mkdirs()
            append("if [ ! -f \"${markerFile.absolutePath}\" ]; then\n")
            append("  if [ -d \"$uxRoot/$diskPkg\" ]; then\n")
            append("    for original in \"$uxRoot/$diskPkg\"/*.png; do [ -f \"\$original\" ] || continue; cp -f \"\$original\" \"${pkgBackupDir.absolutePath}/\" || exit 1; done\n")
            append("  else\n")
            append("    touch \"${pkgBackupDir.absolutePath}/.was_absent\"\n")
            append("  fi\n")
            append("  touch \"${markerFile.absolutePath}\"\n")
            append("fi\n")
        }
    }

    @Synchronized
    fun deployModePackages(
        context: Context,
        generatedUxDir: File,
        packages: Collection<String>,
        modes: Set<IconTargetMode>,
        refreshLauncher: Boolean = true,
        onlyFileNames: Set<String>? = null,
    ): Result<Int> {
        if (packages.isEmpty() || modes.isEmpty()) return Result.success(0)
        val uxRoot = detectUxRoot()
        val backupRoot = File(context.filesDir, "original_backups").apply { mkdirs() }
        val curManaged = getManagedByMode(context)
        val mDark = curManaged.dark.toMutableSet()
        val mArt = curManaged.artPlus.toMutableSet()
        val mMonet = curManaged.monet.toMutableSet()

        val dirMode = "0777"
        val modeNames = modes.flatMap { modeGlobList(it).split(' ') }.toSet()
        val allowedNames = onlyFileNames?.intersect(modeNames) ?: modeNames

        val sb = StringBuilder()
        sb.append("set -e\n")
        sb.append("mkdir -p \"$uxRoot\"\n")

        var count = 0
        val emittedBackupDiskPkgs = HashSet<String>()
        for (pkg in packages) {
            if (!isUserIconPackage(pkg, context.packageName)) continue
            val diskPkg = resolveUxTargetPkg(context, pkg)
            if (!isSafeUxDirName(diskPkg)) continue
            val srcDir = File(generatedUxDir, pkg)
            val pngs = srcDir.listFiles()?.filter { it.extension == "png" && allowedNames.contains(it.name) }.orEmpty()
            if (pngs.isEmpty()) continue
            count++

            sb.appendFirstTimeOriginalBackupIfNeeded(uxRoot, diskPkg, backupRoot, emittedBackupDiskPkgs)

            sb.append("mkdir -p \"$uxRoot/$diskPkg\"\n")
            val actPrefixes = PureIconScanner.getCustomIconActivityPrefixes(context, pkg)
            for (fn in pngs.map { it.name }) {
                sb.append("rm -f \"$uxRoot/$diskPkg/\"*\"_$fn\" 2>/dev/null || true\n")
            }
            for (png in pngs) {
                sb.appendCopyPng(png, "$uxRoot/$diskPkg/${png.name}")
                for (prefix in actPrefixes) {
                    sb.appendCopyPng(png, "$uxRoot/$diskPkg/${prefix}${png.name}")
                }
            }
            sb.appendFinalizeManagedPkgDir("$uxRoot/$diskPkg", dirMode)

            if (pngs.any { isModeMarkerFile(it.name, IconTargetMode.DARK) }) mDark.add(pkg)
            if (pngs.any { isModeMarkerFile(it.name, IconTargetMode.ART_PLUS) }) mArt.add(pkg)
            if (pngs.any { isModeMarkerFile(it.name, IconTargetMode.MONET) }) mMonet.add(pkg)
        }

        if (count == 0) return Result.success(0)

        if (refreshLauncher) {
            sb.appendLauncherIconCacheReset()
        }
        sb.append("echo DEPLOY_OK\n")

        val res = execSu(sb.toString())
        return if (res.code == 0 && res.stdout.contains("DEPLOY_OK")) {
            saveManagedByMode(context, ManagedByMode(mDark, mArt, mMonet))
            Result.success(count)
        } else {
            Result.failure(RuntimeException(res.stderr.ifBlank { res.stdout }))
        }
    }

    /**
     * Ensures already-managed packages using `<activity-alias>` custom launcher icons
     * (e.g. `org.frknkrc44.hma_oss.MainActivityLauncherAlt3_`) have their `<activityName>_*.png`
     * files mirrored in `/data/oplus/uxicons/<pkg>/`. Runs zero `su` commands when no managed
     * package uses custom-icon launcher aliases.
     */
    @Synchronized
    fun syncManagedActivityAliasPrefixes(
        context: Context,
        managed: ManagedByMode,
    ) {
        val allManaged = managed.allPackages
        if (allManaged.isEmpty()) return
        val aliasEntries = ArrayList<Triple<String, List<String>, List<String>>>()
        for (pkg in allManaged) {
            if (!isUserIconPackage(pkg, context.packageName)) continue
            val diskPkg = resolveUxTargetPkg(context, pkg)
            if (!isSafeUxDirName(diskPkg)) continue
            val prefixes = PureIconScanner.getCustomIconActivityPrefixes(context, pkg)
            if (prefixes.isEmpty()) continue
            val fns = buildList {
                if (managed.dark.contains(pkg)) addAll(modeGlobList(IconTargetMode.DARK).split(' '))
                if (managed.artPlus.contains(pkg)) addAll(modeGlobList(IconTargetMode.ART_PLUS).split(' '))
                if (managed.monet.contains(pkg)) addAll(modeGlobList(IconTargetMode.MONET).split(' '))
            }
            if (fns.isNotEmpty()) {
                aliasEntries.add(Triple(diskPkg, prefixes, fns))
            }
        }
        if (aliasEntries.isEmpty()) return

        val uxRoot = detectUxRoot()
        val sb = StringBuilder()
        sb.append("changed=0\n")
        for ((pkg, prefixes, fns) in aliasEntries) {
            sb.append("if [ -d \"$uxRoot/$pkg\" ]; then\n")
            sb.append("  pkg_dirty=0\n")
            for (fn in fns) {
                for (prefix in prefixes) {
                    sb.append("  if [ -f \"$uxRoot/$pkg/$fn\" ] && [ ! -f '$uxRoot/$pkg/${prefix}$fn' ]; then\n")
                    sb.append("    cp -p \"$uxRoot/$pkg/$fn\" '$uxRoot/$pkg/${prefix}$fn' && { pkg_dirty=1; changed=1; }\n")
                    sb.append("  fi\n")
                }
            }
            sb.append("  if [ \"${'$'}pkg_dirty\" = \"1\" ]; then\n")
            sb.append("    restorecon -RF \"$uxRoot/$pkg\" 2>/dev/null || restorecon -R \"$uxRoot/$pkg\" 2>/dev/null || true\n")
            sb.append("  fi\n")
            sb.append("fi\n")
        }
        sb.append("if [ \"${'$'}changed\" = \"1\" ]; then\n")
        sb.appendLauncherIconCacheReset("  ")
        sb.append("fi\n")
        execSu(sb.toString())
    }

    private val officialHttpClient by lazy { CloudAiRedrawEngine.newShortTimeoutClient() }

    private fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    private fun isSafePngFileName(name: String): Boolean =
        name.isNotEmpty() &&
            !name.startsWith("._") &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains("..") &&
            !name.contains('"') &&
            !name.contains('\'') &&
            !name.contains('`') &&
            !name.contains('\n') &&
            name.lowercase(Locale.US).endsWith(".png")

    private fun matchesModeFileName(fileName: String, allowedModeFiles: Set<String>): Boolean =
        allowedModeFiles.contains(fileName) || allowedModeFiles.any {
            val suffix = "_$it"
            fileName.endsWith(suffix) && isSafeActivityPrefix(fileName.removeSuffix(suffix))
        }

    /**
     * Stages official ColorOS PNGs for [pkg] into [outStageDir].
     * Returns `true` when official sources (Cloud archive if applicable + ROM preset) were
     * authoritatively inspected, or `false` if a required Cloud archive could not be fetched offline.
     */
    private fun stageOfficialPackageFiles(
        context: Context,
        pkg: String,
        reg: OfficialUxRegistry,
        mode: IconTargetMode?,
        allowedModeFiles: Set<String>,
        backupRoot: File,
        outStageDir: File,
    ): Boolean {
        val isFirstParty = reg.isFirstPartySystemApp(context, pkg)
        val cloudEntry = reg.cloudEntries[pkg]

        // First-party system apps without a UxMorph cloud override load their factory defaults
        // directly from /my_product (/my_stock) ROM presets, live dynamic Calendar/Clock drawables,
        // or APK resources whenever /data/oplus/uxicons/<pkg> has no override files.
        if (isFirstParty && cloudEntry == null) {
            val backup = File(backupRoot, pkg)
            if (File(backup, ".backed_up").isFile && !File(backup, ".was_absent").isFile) {
                val saved = backup.listFiles()?.filter {
                    it.isFile && isSafePngFileName(it.name) && (mode == null || matchesModeFileName(it.name, allowedModeFiles))
                }.orEmpty()
                if (saved.isNotEmpty()) {
                    outStageDir.mkdirs()
                    for (png in saved) png.copyTo(File(outStageDir, png.name), overwrite = true)
                }
            }
            return true
        }

        // 1. Primary: Official OPPO UXDesign Cloud Archive (MD5-verified)
        var cloudVerified = false
        if (cloudEntry != null) {
            val url = reg.cdnHost + cloudEntry.path
            for (attempt in 0..1) {
                val ok = runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "okhttp/4.12.0")
                        .get()
                        .build()
                    officialHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use false
                        val bytes = resp.body?.bytes() ?: return@use false
                        if (cloudEntry.md5.isNotEmpty() && !md5Hex(bytes).equals(cloudEntry.md5, ignoreCase = true)) {
                            return@use false
                        }
                        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                val entryPath = entry.name.replace('\\', '/')
                                if (!entry.isDirectory && !entryPath.contains("__MACOSX")) {
                                    val baseName = entryPath.substringAfterLast('/')
                                    if (isSafePngFileName(baseName) && (mode == null || matchesModeFileName(baseName, allowedModeFiles))) {
                                        val entryBytes = zis.readBytes()
                                        if (!outStageDir.exists()) outStageDir.mkdirs()
                                        val dst = File(outStageDir, baseName)
                                        if (!dst.isFile || entryBytes.size > dst.length()) {
                                            dst.writeBytes(entryBytes)
                                        }
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                        true
                    }
                }.getOrDefault(false)
                if (!ok) outStageDir.deleteRecursively()
                if (ok) {
                    cloudVerified = true
                    break
                }
            }
        }

        // 2. Secondary: Read-only ROM preset (/my_product or /my_stock /media/theme/uxicons/hdpi/<pkg>)
        val romDir = reg.romPresetDirs[pkg]
        val romFiles = romDir?.listFiles()
        if (romFiles != null) {
            romFiles.forEach { src ->
                if (!src.isFile || !isSafePngFileName(src.name)) return@forEach
                if (mode != null && !matchesModeFileName(src.name, allowedModeFiles)) return@forEach
                if (!outStageDir.exists()) outStageDir.mkdirs()
                val dst = File(outStageDir, src.name)
                if (!dst.isFile) {
                    src.copyTo(dst, overwrite = false)
                }
            }
        }

        if (cloudVerified || (cloudEntry == null && romFiles != null)) return true

        // A ROM subset alone cannot establish which files were supplied by an unavailable CDN.
        // A completed local backup is a complete pre-deployment baseline for this package.
        val backup = File(backupRoot, pkg)
        val saved = backup.listFiles()?.filter {
            it.isFile && isSafePngFileName(it.name) && (mode == null || matchesModeFileName(it.name, allowedModeFiles))
        }.orEmpty()
        if (!File(backup, ".backed_up").isFile || saved.isEmpty()) return false
        outStageDir.deleteRecursively()
        outStageDir.mkdirs()
        for (png in saved) png.copyTo(File(outStageDir, png.name))
        return true
    }

    /**
     * Purges all non-official third-party icon files/directories from `/data/oplus/uxicons` and
     * restores any modified or missing official ColorOS icons (`UxMorph.db` + `/my_product` presets)
     * back to their untouched default state.
     */
    @Synchronized
    fun restoreToOfficialDefaults(
        context: Context,
        mode: IconTargetMode?,
        refreshLauncher: Boolean = true,
        packages: Set<String>? = null,
    ): Result<Int> {
        val selfPkg = context.packageName
        val filterPkgs: Set<String>? = packages?.flatMapTo(LinkedHashSet()) { p ->
            if (!isUserIconPackage(p, selfPkg)) emptyList()
            else listOf(p, resolveUxTargetPkg(context, p)).distinct()
        }
        if (filterPkgs != null && filterPkgs.isEmpty()) return Result.success(0)

        val uxRoot = detectUxRoot()
        val reg = loadOfficialRegistry(context, forceRefresh = true)
        val snap = scanRawUxSnapshot()
            ?: return Result.failure(RuntimeException("无法读取系统扩展图标目录"))

        val backupRoot = File(context.filesDir, "original_backups")
        val genRoot = File(context.filesDir, "generated_uxicons")
        val curManaged = getManagedByMode(context)
        val curDiskDark = curManaged.dark.mapTo(HashSet()) { resolveUxTargetPkg(context, it) }
        val curDiskArt = curManaged.artPlus.mapTo(HashSet()) { resolveUxTargetPkg(context, it) }
        val curDiskMonet = curManaged.monet.mapTo(HashSet()) { resolveUxTargetPkg(context, it) }
        val curDiskAll = HashSet<String>(curDiskDark.size + curDiskArt.size + curDiskMonet.size).apply {
            addAll(curDiskDark)
            addAll(curDiskArt)
            addAll(curDiskMonet)
        }
        fun curDiskForMode(tm: IconTargetMode): Set<String> = when (tm) {
            IconTargetMode.DARK -> curDiskDark
            IconTargetMode.ART_PLUS -> curDiskArt
            IconTargetMode.MONET -> curDiskMonet
        }
        val mDark = curManaged.dark.toMutableSet()
        val mArt = curManaged.artPlus.toMutableSet()
        val mMonet = curManaged.monet.toMutableSet()

        val targetModes = if (mode == null) IconTargetMode.entries.toSet() else setOf(mode)
        val targetModeFiles = targetModes.flatMap { modeGlobList(it).split(' ') }.toSet()

        val nonOfficialToClean = LinkedHashSet<String>()
        val officialToRestore = LinkedHashSet<String>()

        val rawCandidates = LinkedHashSet<String>(snap.dirUids.size + curDiskAll.size + 32).apply {
            addAll(snap.dirUids.keys)
            if (mode == null) {
                addAll(curDiskAll)
            } else {
                addAll(curDiskForMode(mode))
            }
        }
        val candidatePkgs = if (filterPkgs != null) {
            rawCandidates.filterTo(LinkedHashSet()) { it in filterPkgs }
        } else {
            rawCandidates
        }

        val cachedOfficialModes = loadOfficialModesCache(context)
        for (pkg in candidatePkgs) {
            if (!isSafeUxDirName(pkg)) continue
            if (isCosIconsSelfPackage(pkg, selfPkg)) continue
            val isUntouchedUxDesignDir = reg.uxDesignUid != null && snap.dirUids[pkg] == reg.uxDesignUid && !curDiskAll.contains(pkg)
            val isInstalledOfficial = reg.installedPackages.contains(pkg) &&
                (reg.isOfficialPackage(context, pkg) || isUntouchedUxDesignDir)
            val files = snap.filesByPkg[pkg].orEmpty()

            if (!isInstalledOfficial) {
                if (isUntouchedUxDesignDir) {
                    continue
                }
                if (mode == null) {
                    nonOfficialToClean.add(pkg)
                } else if (curDiskForMode(mode).contains(pkg) || files.any { isModeMarkerFile(it.fileName, mode) }) {
                    nonOfficialToClean.add(pkg)
                }
            } else {
                val isFirstParty = reg.isFirstPartySystemApp(context, pkg)
                if (isFirstParty && !curDiskAll.contains(pkg)) {
                    continue
                }
                var knownOfficialMask = (cachedOfficialModes[pkg] ?: 0) and MODE_BITS_ALL
                reg.romPresetDirs[pkg]?.listFiles()?.forEach { rf ->
                    if (rf.isFile) {
                        if (isModeMarkerFile(rf.name, IconTargetMode.DARK)) knownOfficialMask = knownOfficialMask or MODE_BIT_DARK
                        if (isModeMarkerFile(rf.name, IconTargetMode.ART_PLUS)) knownOfficialMask = knownOfficialMask or MODE_BIT_ART
                        if (isModeMarkerFile(rf.name, IconTargetMode.MONET)) knownOfficialMask = knownOfficialMask or MODE_BIT_MONET
                    }
                }
                val modified = targetModes.any { tm ->
                    val modeFiles = files.filter { isModeMarkerFile(it.fileName, tm) }
                    val missingOfficialMode = !isFirstParty && (knownOfficialMask and modeBitFor(tm)) != 0 && modeFiles.isEmpty()
                    curDiskForMode(tm).contains(pkg) ||
                        missingOfficialMode ||
                        modeFiles.any { f -> !reg.isUntouchedOfficialFile(pkg, f.fileName, f.uid, f.size) }
                }
                if (modified) {
                    officialToRestore.add(pkg)
                }
            }
        }

        val missingOfficialCandidates = HashSet<String>(reg.romPresetDirs.size + reg.iconDbPublished.size).apply {
            addAll(reg.romPresetDirs.keys)
            addAll(reg.iconDbPublished)
        }
        for (pkg in missingOfficialCandidates) {
            if (filterPkgs != null && pkg !in filterPkgs) continue
            if (!isCosIconsSelfPackage(pkg, selfPkg) &&
                reg.installedPackages.contains(pkg) &&
                !snap.dirUids.containsKey(pkg) &&
                !reg.isFirstPartySystemApp(context, pkg)
            ) {
                officialToRestore.add(pkg)
            }
        }

        val totalAffected = nonOfficialToClean.size + officialToRestore.size
        if (totalAffected == 0) return Result.success(0)

        val stageRoot = File(context.cacheDir, "official_restore_stage").apply {
            deleteRecursively()
            mkdirs()
        }

        return try {
            val authoritativeOfficialPkgs = ConcurrentHashMap.newKeySet<String>()
            if (officialToRestore.isNotEmpty()) {
                val poolSize = officialToRestore.size.coerceIn(1, 8)
                val pool = Executors.newFixedThreadPool(poolSize)
                try {
                    val tasks = officialToRestore.map { pkg ->
                        Callable {
                            val authOk = stageOfficialPackageFiles(
                                context = context,
                                pkg = pkg,
                                reg = reg,
                                mode = mode,
                                allowedModeFiles = targetModeFiles,
                                backupRoot = backupRoot,
                                outStageDir = File(stageRoot, pkg),
                            )
                            if (authOk) authoritativeOfficialPkgs.add(pkg)
                        }
                    }
                    pool.invokeAll(tasks).forEach { it.get() }
                } finally {
                    pool.shutdownNow()
                }
            }

            val unresolved = officialToRestore.filter { pkg ->
                pkg !in authoritativeOfficialPkgs
            }
            if (unresolved.isNotEmpty()) {
                return Result.failure(IllegalStateException("缺少可用的官方图标或本地备份：" + unresolved.joinToString()))
            }

            val uxOwner = reg.uxDesignUid ?: 1000
            val sb = StringBuilder("set -e\n")

            // 1. Delete non-official packages / target-mode files
            if (mode == null) {
                for (pkg in nonOfficialToClean) {
                    mDark.remove(pkg)
                    mArt.remove(pkg)
                    mMonet.remove(pkg)
                }
                for (batch in nonOfficialToClean.chunked(50)) {
                    val paths = batch.joinToString(" ") { "\"$uxRoot/$it\"" }
                    sb.append("rm -rf $paths\n")
                }
            } else {
                for (pkg in nonOfficialToClean) {
                    when (mode) {
                        IconTargetMode.DARK -> mDark.remove(pkg)
                        IconTargetMode.ART_PLUS -> mArt.remove(pkg)
                        IconTargetMode.MONET -> mMonet.remove(pkg)
                    }
                    sb.append("if [ -d \"$uxRoot/$pkg\" ]; then\n")
                    for (fn in targetModeFiles) {
                        sb.append("  rm -f \"$uxRoot/$pkg/$fn\" \"$uxRoot/$pkg/\"*\"_$fn\"\n")
                    }
                    sb.append("  if ! ls \"$uxRoot/$pkg\"/*.png >/dev/null 2>&1; then\n")
                    sb.append("    rmdir \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                    sb.append("  fi\n")
                    sb.append("fi\n")
                }
            }

            // 2. Restore modified or missing official packages
            for (pkg in officialToRestore) {
                val associatedPkgs = if (pkg == PureIconScanner.PKG_PHONE_MANAGER_TARGET) {
                    listOf(pkg, PureIconScanner.PKG_PHONE_MANAGER_SHELL)
                } else {
                    listOf(pkg)
                }
                for (ap in associatedPkgs) {
                    if (targetModes.contains(IconTargetMode.DARK)) mDark.remove(ap)
                    if (targetModes.contains(IconTargetMode.ART_PLUS)) mArt.remove(ap)
                    if (targetModes.contains(IconTargetMode.MONET)) mMonet.remove(ap)
                }
                val stillManagedAny = associatedPkgs.any { it in mDark || it in mArt || it in mMonet }

                val stagedPngs = File(stageRoot, pkg)
                    .listFiles()
                    ?.filter { it.isFile && isSafePngFileName(it.name) }
                    .orEmpty()

                if (stagedPngs.isNotEmpty()) {
                    sb.append("mkdir -p \"$uxRoot/$pkg\"\n")
                    if (mode == null) {
                        sb.append("rm -f \"$uxRoot/$pkg\"/*.png 2>/dev/null || true\n")
                    } else {
                        for (fn in targetModeFiles) {
                            sb.append("rm -f \"$uxRoot/$pkg/$fn\" \"$uxRoot/$pkg/\"*\"_$fn\"\n")
                        }
                    }
                    for (png in stagedPngs) {
                        val dstPath = "$uxRoot/$pkg/${png.name}"
                        sb.append("cp -f '${png.absolutePath}' '$dstPath'\n")
                        sb.append("chown $uxOwner:$uxOwner '$dstPath' 2>/dev/null || true\n")
                        sb.append("chmod 0666 '$dstPath' 2>/dev/null || true\n")
                    }
                    if (!stillManagedAny) {
                        sb.append("chown $uxOwner:$uxOwner \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                        sb.append("chmod 0777 \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                    }
                    sb.append("restorecon -RF \"$uxRoot/$pkg\" 2>/dev/null || restorecon -R \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                } else if (authoritativeOfficialPkgs.contains(pkg)) {
                    // Verified that OPPO ships no official assets for [mode] on [pkg] (e.g. a 3rd-party
                    // module added monochrome.png to an official dark/art-only app), or CosIcons managed it:
                    // remove the non-official target-mode files cleanly.
                    sb.append("if [ -d \"$uxRoot/$pkg\" ]; then\n")
                    if (mode == null) {
                        sb.append("  rm -f \"$uxRoot/$pkg\"/*.png 2>/dev/null || true\n")
                    } else {
                        for (fn in targetModeFiles) {
                            sb.append("  rm -f \"$uxRoot/$pkg/$fn\" \"$uxRoot/$pkg/\"*\"_$fn\"\n")
                        }
                    }
                    sb.append("  if ! ls \"$uxRoot/$pkg\"/*.png >/dev/null 2>&1; then\n")
                    sb.append("    rmdir \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                    sb.append("  else\n")
                    if (!stillManagedAny) {
                        sb.append("    chown $uxOwner:$uxOwner \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                        sb.append("    chmod 0777 \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                    }
                    sb.append("    restorecon -RF \"$uxRoot/$pkg\" 2>/dev/null || true\n")
                    sb.append("  fi\n")
                    sb.append("fi\n")
                }
            }

            if (refreshLauncher) {
                sb.appendLauncherIconCacheReset()
            }
            sb.append("echo RESTORE_OK\n")

            val res = execSu(sb.toString())
            if (res.code == 0 && res.stdout.contains("RESTORE_OK")) {
                for (pkg in nonOfficialToClean + officialToRestore) {
                    val genCandidates = if (pkg == PureIconScanner.PKG_PHONE_MANAGER_TARGET) {
                        listOf(pkg, PureIconScanner.PKG_PHONE_MANAGER_SHELL)
                    } else {
                        listOf(pkg)
                    }
                    for (gp in genCandidates) {
                        val generated = File(genRoot, gp)
                        if (mode == null) {
                            generated.deleteRecursively()
                        } else {
                            generated.listFiles()?.filter { it.isFile && matchesModeFileName(it.name, targetModeFiles) }
                                ?.forEach { it.delete() }
                            generated.delete() // Only removes an empty directory.
                        }
                    }
                    val anyStillManaged = genCandidates.any { it in mDark || it in mArt || it in mMonet }
                    if (!anyStillManaged) {
                        File(backupRoot, pkg).deleteRecursively()
                    }
                }
                saveManagedByMode(context, ManagedByMode(mDark, mArt, mMonet))
                ensureSelfUxIcons(context)
                Result.success(totalAffected)
            } else {
                Result.failure(RuntimeException(res.stderr.ifBlank { res.stdout }))
            }
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            stageRoot.deleteRecursively()
        }
    }

    fun moduleStageRoot(context: Context): File =
        File(context.filesDir, "module_stage").apply { mkdirs() }

    fun scanModuleStage(context: Context): StagedByMode {
        val root = moduleStageRoot(context)
        val dark = HashSet<String>()
        val art = HashSet<String>()
        val monet = HashSet<String>()
        root.listFiles()?.forEach { dir ->
            if (!dir.isDirectory) return@forEach
            val pkg = dir.name
            if (!isUserIconPackage(pkg, context.packageName)) return@forEach
            if (File(dir, "rec_night.png").isFile || File(dir, "nsd.png").isFile) dark.add(pkg)
            if (File(dir, "recfg.png").isFile) art.add(pkg)
            if (File(dir, "monochrome.png").isFile) monet.add(pkg)
        }
        return StagedByMode(dark = dark, artPlus = art, monet = monet)
    }

    fun loadStagedMeta(context: Context, pkg: String): StagedPkgMeta {
        val metaFile = File(File(moduleStageRoot(context), pkg), "meta.properties")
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

    fun saveStagedMeta(
        context: Context,
        pkg: String,
        mode: IconTargetMode,
        safeRatio: Float,
        brandTintWhite: Boolean? = null,
    ) {
        val pkgDir = File(moduleStageRoot(context), pkg).apply { mkdirs() }
        val metaFile = File(pkgDir, "meta.properties")
        val props = Properties()
        if (metaFile.isFile) {
            runCatching { metaFile.inputStream().use { props.load(it) } }
        }
        when (mode) {
            IconTargetMode.DARK -> {
                props.setProperty("dark_ratio", safeRatio.toString())
                if (brandTintWhite != null) {
                    props.setProperty("dark_tint_white", brandTintWhite.toString())
                }
            }
            IconTargetMode.ART_PLUS -> props.setProperty("art_ratio", safeRatio.toString())
            IconTargetMode.MONET -> props.setProperty("monet_ratio", safeRatio.toString())
        }
        runCatching {
            FileOutputStream(metaFile).use { props.store(it, null) }
        }
    }

    fun removeStagedPackages(
        context: Context,
        packages: Collection<String>,
    ) {
        val root = moduleStageRoot(context)
        for (pkg in packages) {
            val pkgDir = File(root, pkg)
            if (pkgDir.isDirectory) {
                pkgDir.deleteRecursively()
            }
        }
    }

    fun clearAllStaged(context: Context) {
        val root = moduleStageRoot(context)
        root.deleteRecursively()
        root.mkdirs()
    }

    fun exportStagedModuleZip(
        context: Context,
        packages: Collection<String>? = null,
    ): Result<String> {
        return runCatching {
            val root = moduleStageRoot(context)
            val candidateDirs = if (packages != null) {
                packages.filter { isUserIconPackage(it, context.packageName) }.map { File(root, it) }
            } else {
                root.listFiles()?.toList().orEmpty()
            }
            val pkgDirs = candidateDirs
                .filter { isUserIconPackage(it.name, context.packageName) && it.isDirectory && it.listFiles()?.any { f -> f.extension == "png" } == true }
                .sortedBy { it.name }
            require(pkgDirs.isNotEmpty()) { "待打包列表为空，请先在预览或多选中点击「加入模块」" }
            buildAndSaveModuleZip(context, pkgDirs)
        }
    }

    fun exportIconModuleZip(
        context: Context,
        generatedUxDir: File,
        packages: Collection<String>,
    ): Result<String> {
        return runCatching {
            val stageFallbackDir = File(context.cacheDir, "ux_export_fallback").apply {
                deleteRecursively()
                mkdirs()
            }
            val uxRoot = detectUxRoot()
            val selectedPackages = packages.filter { isUserIconPackage(it, context.packageName) }
            val missingFromGen = selectedPackages.filter { pkg ->
                val d = File(generatedUxDir, pkg)
                !d.isDirectory || d.listFiles()?.none { it.extension == "png" } != false
            }
            if (missingFromGen.isNotEmpty()) {
                val pullSb = StringBuilder()
                for (pkg in missingFromGen) {
                    val diskPkg = resolveUxTargetPkg(context, pkg)
                    val dst = File(stageFallbackDir, pkg).apply { mkdirs() }
                    pullSb.append("if [ -d \"$uxRoot/$diskPkg\" ]; then cp -f \"$uxRoot/$diskPkg\"/*.png \"${dst.absolutePath}/\" 2>/dev/null || true; fi\n")
                }
                pullSb.append("chmod -R 0777 \"${stageFallbackDir.absolutePath}\" 2>/dev/null || true\n")
                execSu(pullSb.toString())
            }

            val pkgDirs = selectedPackages.mapNotNull { pkg ->
                val genD = File(generatedUxDir, pkg)
                val fbD = File(stageFallbackDir, pkg)
                when {
                    genD.isDirectory && genD.listFiles()?.any { it.extension == "png" } == true -> genD
                    fbD.isDirectory && fbD.listFiles()?.any { it.extension == "png" } == true -> fbD
                    else -> null
                }
            }
            try {
                require(pkgDirs.isNotEmpty()) { "暂无已生成的图标可导出，请先选择或生成图标。" }
                buildAndSaveModuleZip(context, pkgDirs)
            } finally {
                stageFallbackDir.deleteRecursively()
            }
        }
    }

    private fun buildAndSaveModuleZip(
        context: Context,
        pkgDirs: List<File>,
    ): String {
        val now = Date()
        val dateCode = SimpleDateFormat("yyyyMMdd", Locale.US).format(now)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
        val fileName = "ColorOS_UXIcons_Studio_$stamp.zip"
        val tmpZip = File(context.cacheDir, fileName)
        val dirMode = "0777"
        val fileMode = "0666"

        val pm = context.packageManager
        // Deduplicate source directories mapping to the same disk uxicons target package (e.g.
        // com.oplus.phonemanagerlite -> com.coloros.phonemanager) with an explicit, deterministic
        // priority rule independent of input order:
        //   1. UI canonical launcher package (normalizeUiLauncherPackage(pm, diskPkg), e.g. shell pkg)
        //   2. Exact disk target package (diskPkg)
        //   3. Lexicographical package name
        val groupedByDiskPkg = LinkedHashMap<String, MutableList<File>>()
        for (pdir in pkgDirs) {
            val diskPkg = resolveUxTargetPkg(context, pdir.name)
            if (!isSafeUxDirName(diskPkg)) continue
            groupedByDiskPkg.getOrPut(diskPkg) { ArrayList(2) }.add(pdir)
        }
        val resolvedFilesByDiskPkg = LinkedHashMap<String, LinkedHashMap<String, File>>(groupedByDiskPkg.size)
        for ((diskPkg, candidates) in groupedByDiskPkg.entries.sortedBy { it.key }) {
            val uiCanonical = PureIconScanner.normalizeUiLauncherPackage(pm, diskPkg)
            val orderedDirs = candidates.sortedWith(
                compareBy<File> { dir ->
                    when (dir.name) {
                        uiCanonical -> if (uiCanonical != diskPkg) 0 else 1
                        diskPkg -> 1
                        else -> 2
                    }
                }.thenBy { it.name },
            )
            val fileMap = LinkedHashMap<String, File>()
            for (pdir in orderedDirs) {
                val pkg = pdir.name
                val pngFiles = pdir.listFiles()?.filter { it.isFile && it.extension == "png" }?.sortedBy { it.name }.orEmpty()
                val actPrefixes = PureIconScanner.getCustomIconActivityPrefixes(context, pkg)
                for (png in pngFiles) {
                    fileMap.putIfAbsent(png.name, png)
                    if (allowedUxPngNames.contains(png.name)) {
                        for (prefix in actPrefixes) {
                            fileMap.putIfAbsent("$prefix${png.name}", png)
                        }
                    }
                }
            }
            if (fileMap.isNotEmpty()) {
                resolvedFilesByDiskPkg[diskPkg] = fileMap
            }
        }
        require(resolvedFilesByDiskPkg.isNotEmpty()) { "暂无有效的图标文件可打包" }

        var darkCount = 0
        var artCount = 0
        var monetCount = 0
        for (fileMap in resolvedFilesByDiskPkg.values) {
            if (fileMap.containsKey("rec_night.png") || fileMap.containsKey("nsd.png")) darkCount++
            if (fileMap.containsKey("recfg.png") || fileMap.containsKey("recbg.png")) artCount++
            if (fileMap.containsKey("monochrome.png")) monetCount++
        }

        val moduleProp = """
            id=coloros_uxicons_studio
            name=ColorOS图标工坊
            version=v1.0
            versionCode=$dateCode
            author=zopulus&ColorOS Icons Workshop
            description=此模块由ColorOS图标工坊自动生成，已打包${darkCount}个暗色图标${artCount}个ART+图标${monetCount}个莫奈图标。
        """.trimIndent() + "\n"

        val updateBinary = """
            #!/sbin/sh
            TMPDIR=/dev/tmp
            rm -rf ${'$'}TMPDIR; mkdir -p ${'$'}TMPDIR
            chcon u:object_r:system_file:s0 ${'$'}TMPDIR 2>/dev/null
            export OUTFD=${'$'}2 ZIPFILE="${'$'}3"
            MODPATH=/data/adb/modules_update/coloros_uxicons_studio
            rm -rf "${'$'}MODPATH"; mkdir -p "${'$'}MODPATH"
            unzip -o "${'$'}ZIPFILE" -x 'META-INF/*' -d "${'$'}MODPATH" >&2
            MODPATH="${'$'}MODPATH" sh "${'$'}MODPATH/customize.sh" >&2
            exit 0
        """.trimIndent() + "\n"

        val customizeSh = """
            #!/system/bin/sh
            ui_print "- Installing ColorOS图标工坊 (${resolvedFilesByDiskPkg.size} apps)..."
            if [ -d /data/oplus/uxicons ]; then UX_ROOT="/data/oplus/uxicons"; else UX_ROOT="/data/oppo/uxicons"; mkdir -p "${'$'}UX_ROOT"; fi
            mkdir -p "${'$'}MODPATH/backup"
            : > "${'$'}MODPATH/installed_pkgs.list"
            for pkg_dir in "${'$'}MODPATH/uxicons"/*; do
              [ -d "${'$'}pkg_dir" ] || continue
              pkg=${'$'}(basename "${'$'}pkg_dir")
              target="${'$'}UX_ROOT/${'$'}pkg"
              if [ -d "${'$'}target" ]; then
                chmod -R 0777 "${'$'}target" 2>/dev/null || true
                mkdir -p "${'$'}MODPATH/backup/${'$'}pkg"
                cp -af "${'$'}target"/*.png "${'$'}MODPATH/backup/${'$'}pkg/" 2>/dev/null || true
              else
                mkdir -p "${'$'}target"
              fi
              cp -f "${'$'}pkg_dir"/*.png "${'$'}target/"
              chown -R system:system "${'$'}target" 2>/dev/null || true
              chmod $dirMode "${'$'}target"
              chmod $fileMode "${'$'}target"/*.png
              restorecon -RF "${'$'}target" 2>/dev/null || true
              echo "PKG:${'$'}pkg" >> "${'$'}MODPATH/installed_pkgs.list"
            done
            am force-stop com.android.launcher 2>/dev/null || true
            rm -f /data/user_de/0/com.android.launcher/databases/app_icons.db* /data/data/com.android.launcher/databases/app_icons.db* 2>/dev/null || true
            am force-stop com.android.launcher 2>/dev/null || true
            ui_print "- Done! ColorOS Launcher icon cache refreshed."
        """.trimIndent() + "\n"

        val serviceSh = """
            #!/system/bin/sh
            MODDIR=${'$'}{0%/*}
            until [ "${'$'}(getprop sys.boot_completed)" = "1" ]; do sleep 3; done
            sleep 5
            if [ -d /data/oplus/uxicons ]; then UX_ROOT="/data/oplus/uxicons"; else UX_ROOT="/data/oppo/uxicons"; fi
            changed=0
            for pkg_dir in "${'$'}MODDIR/uxicons"/*; do
              [ -d "${'$'}pkg_dir" ] || continue
              pkg=${'$'}(basename "${'$'}pkg_dir")
              target="${'$'}UX_ROOT/${'$'}pkg"
              if [ ! -f "${'$'}target/monochrome.png" ] && [ ! -f "${'$'}target/rec_night.png" ] && [ ! -f "${'$'}target/recfg.png" ]; then
                mkdir -p "${'$'}target"
                cp -f "${'$'}pkg_dir"/*.png "${'$'}target/"
                chown -R system:system "${'$'}target" 2>/dev/null || true
                chmod $dirMode "${'$'}target"
                chmod $fileMode "${'$'}target"/*.png
                restorecon -RF "${'$'}target" 2>/dev/null || true
                changed=1
              fi
            done
            if [ "${'$'}changed" = "1" ]; then
              am force-stop com.android.launcher 2>/dev/null || true
              rm -f /data/user_de/0/com.android.launcher/databases/app_icons.db* /data/data/com.android.launcher/databases/app_icons.db* 2>/dev/null || true
              am force-stop com.android.launcher 2>/dev/null || true
            fi
        """.trimIndent() + "\n"

        val uninstallSh = """
            #!/system/bin/sh
            MODDIR=${'$'}{0%/*}
            if [ -d /data/oplus/uxicons ]; then UX_ROOT="/data/oplus/uxicons"; else UX_ROOT="/data/oppo/uxicons"; fi
            if [ -f "${'$'}MODDIR/installed_pkgs.list" ]; then
              grep '^PKG:' "${'$'}MODDIR/installed_pkgs.list" | cut -d: -f2 | while read -r pkg; do
                target="${'$'}UX_ROOT/${'$'}pkg"
                if [ -d "${'$'}target" ]; then
                  chmod -R 0777 "${'$'}target" 2>/dev/null || true
                  rm -f "${'$'}target"/*monochrome*.png "${'$'}target"/*rec_night*.png "${'$'}target"/*nsd.png "${'$'}target"/*recfg*.png "${'$'}target"/*recbg*.png
                  if [ -d "${'$'}MODDIR/backup/${'$'}pkg" ] && ls "${'$'}MODDIR/backup/${'$'}pkg"/*.png >/dev/null 2>&1; then
                    cp -af "${'$'}MODDIR/backup/${'$'}pkg"/*.png "${'$'}target/"
                    restorecon -RF "${'$'}target" 2>/dev/null || true
                  else
                    rmdir "${'$'}target" 2>/dev/null || true
                  fi
                fi
              done
            fi
            am force-stop com.android.launcher 2>/dev/null || true
            rm -f /data/user_de/0/com.android.launcher/databases/app_icons.db* /data/data/com.android.launcher/databases/app_icons.db* 2>/dev/null || true
            am force-stop com.android.launcher 2>/dev/null || true
        """.trimIndent() + "\n"

        ZipOutputStream(FileOutputStream(tmpZip)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            putText("META-INF/com/google/android/update-binary", updateBinary)
            putText("META-INF/com/google/android/updater-script", "#MAGISK\n")
            putText("module.prop", moduleProp)
            putText("customize.sh", customizeSh)
            putText("service.sh", serviceSh)
            putText("uninstall.sh", uninstallSh)

            val writtenZipPaths = HashSet<String>()
            for ((diskPkg, fileMap) in resolvedFilesByDiskPkg) {
                for ((entryFileName, srcPng) in fileMap) {
                    val zipPath = "uxicons/$diskPkg/$entryFileName"
                    if (writtenZipPaths.add(zipPath)) {
                        zos.putNextEntry(ZipEntry(zipPath))
                        srcPng.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
        }

        val overrideDl = testDownloadsDirOverride
        if (overrideDl != null) {
            overrideDl.mkdirs()
            val dst = File(overrideDl, fileName)
            tmpZip.copyTo(dst, overwrite = true)
            tmpZip.delete()
            return dst.absolutePath
        }
        val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val displayPath = "${dlDir.absolutePath}/$fileName"
        saveZipFileToDownloads(context, tmpZip, fileName, displayPath)
        tmpZip.delete()
        return displayPath
    }

    internal fun saveZipFileToDownloads(
        context: Context,
        srcZip: File,
        fileName: String,
        displayPath: String,
        allowSuFallback: Boolean = true,
    ) {
        val resolver = context.contentResolver
        var insertedUri: Uri? = null
        val savedViaMediaStore = runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert returned null")
            insertedUri = uri
            resolver.openOutputStream(uri)?.use { out ->
                srcZip.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("MediaStore outputStream null")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        }.onFailure {
            insertedUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
        }.getOrDefault(false)

        if (!savedViaMediaStore && allowSuFallback) {
            val cpRes = execSu("cp -f \"${srcZip.absolutePath}\" \"$displayPath\" && chmod 0666 \"$displayPath\" && echo EXPORT_OK")
            if (!cpRes.stdout.contains("EXPORT_OK")) {
                throw RuntimeException(cpRes.stderr.ifBlank { "无法写入 Download 目录" })
            }
        }
    }

    // -----------------------------------------------------------------------
    // Unified Snapshot Backup & Cross-Mode Inspection / Restore
    // -----------------------------------------------------------------------

    internal fun folderBackupsDir(context: Context): File =
        File(context.filesDir, "folder_backups").apply { mkdirs() }

    private val allowedUxPngNames: Set<String> by lazy {
        IconTargetMode.entries.flatMap { modeGlobList(it).split(' ') }.toSet()
    }

    fun inspectBackupUri(context: Context, uri: Uri): Result<BackupArchiveInspection> {
        return runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw RuntimeException("无法打开所选备份文件")
            stream.use { inspectBackupZipStream(it, context.packageName) }
        }
    }

    private fun inspectBackupZipStream(inputStream: InputStream, selfPkg: String): BackupArchiveInspection {
        var explicitMode: WorkMode? = null
        var displayTime: String? = null
        var metaCount = 0
        var hasNormalEntries = false
        var hasRootEntries = false
        val pkgs = HashSet<String>()

        ZipInputStream(inputStream.buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normName = entry.name.replace('\\', '/').trimStart('/')
                    if (normName == "backup_meta.properties") {
                        val props = Properties()
                        props.load(zis)
                        explicitMode = when (props.getProperty("source_mode")?.trim()?.uppercase(Locale.US)) {
                            "NORMAL" -> WorkMode.NORMAL
                            "ROOT" -> WorkMode.ROOT
                            else -> null
                        }
                        displayTime = props.getProperty("display_time")
                        metaCount = props.getProperty("app_count")?.toIntOrNull() ?: 0
                    } else if (normName.endsWith(".png")) {
                        val segs = normName.split('/').filter { it.isNotEmpty() && it != ".." }
                        if (segs.size >= 3 && segs[0] == "iconpack_stage" &&
                            (segs[1] == "dark" || segs[1] == "art_plus" || segs[1] == "monet")
                        ) {
                            val pkg = segs.last().removeSuffix(".png")
                            if (pkg.contains('.') && isUserIconPackage(pkg, selfPkg)) {
                                hasNormalEntries = true
                                pkgs.add(pkg)
                            }
                        } else if (segs.size >= 2) {
                            val pngName = segs.last()
                            val pkg = segs[segs.size - 2]
                            if (matchesModeFileName(pngName, allowedUxPngNames) && pkg.contains('.') &&
                                pkg != "uxicons" && isUserIconPackage(pkg, selfPkg)
                            ) {
                                hasRootEntries = true
                                pkgs.add(pkg)
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val resolvedMode = explicitMode ?: when {
            hasNormalEntries && !hasRootEntries -> WorkMode.NORMAL
            else -> WorkMode.ROOT
        }
        val finalCount = if (pkgs.isNotEmpty()) pkgs.size else metaCount
        require(finalCount > 0) { "所选压缩包不是有效的图标备份文件" }
        return BackupArchiveInspection(
            sourceMode = resolvedMode,
            displayTime = displayTime,
            appCount = finalCount,
        )
    }

    fun listFolderBackups(context: Context): List<FolderBackupItem> {
        val selfPkg = context.packageName
        val dir = folderBackupsDir(context)
        val zipFiles = dir.listFiles()?.filter { it.isFile && it.extension == "zip" }.orEmpty()
            .sortedByDescending { it.lastModified() }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return zipFiles.mapNotNull { file ->
            runCatching {
                ZipFile(file).use { zf ->
                    val metaEntry = zf.getEntry("backup_meta.properties")
                    var timeStr = fmt.format(Date(file.lastModified()))
                    var count = 0
                    var explicitMode: WorkMode? = null
                    if (metaEntry != null) {
                        val props = Properties()
                        zf.getInputStream(metaEntry).use { props.load(it) }
                        timeStr = props.getProperty("display_time") ?: timeStr
                        count = props.getProperty("app_count")?.toIntOrNull() ?: 0
                        explicitMode = when (props.getProperty("source_mode")?.trim()?.uppercase(Locale.US)) {
                            "NORMAL" -> WorkMode.NORMAL
                            "ROOT" -> WorkMode.ROOT
                            else -> null
                        }
                    }
                    if (explicitMode != null && count > 0) {
                        return@use FolderBackupItem(
                            fileName = file.name,
                            displayTime = timeStr,
                            appCount = count,
                            sourceMode = explicitMode,
                        )
                    }
                    var hasNormalEntries = false
                    var hasRootEntries = false
                    val pkgs = HashSet<String>()
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (!e.isDirectory && e.name.endsWith(".png")) {
                            val segs = e.name.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                            if (segs.size >= 3 && segs[0] == "iconpack_stage" &&
                                (segs[1] == "dark" || segs[1] == "art_plus" || segs[1] == "monet")
                            ) {
                                val pkg = segs.last().removeSuffix(".png")
                                if (pkg.contains('.') && isUserIconPackage(pkg, selfPkg)) {
                                    hasNormalEntries = true
                                    pkgs.add(pkg)
                                }
                            } else if (segs.size >= 2) {
                                val pngName = segs.last()
                                val pkg = segs[segs.size - 2]
                                if (matchesModeFileName(pngName, allowedUxPngNames) && pkg.contains('.') &&
                                    pkg != "uxicons" && isUserIconPackage(pkg, selfPkg)
                                ) {
                                    hasRootEntries = true
                                    pkgs.add(pkg)
                                }
                            }
                        }
                    }
                    if (count <= 0) count = pkgs.size
                    val mode = explicitMode ?: when {
                        hasNormalEntries && !hasRootEntries -> WorkMode.NORMAL
                        else -> WorkMode.ROOT
                    }
                    if (count <= 0) null else FolderBackupItem(
                        fileName = file.name,
                        displayTime = timeStr,
                        appCount = count,
                        sourceMode = mode,
                    )
                }
            }.getOrNull()
        }
    }

    fun deleteFolderBackup(context: Context, fileName: String) {
        val safeName = File(fileName).name
        File(folderBackupsDir(context), safeName).delete()
    }

    fun backupUxIconsFolder(context: Context): Result<FolderBackupItem> {
        return runCatching {
            val selfPkg = context.packageName
            val uxRoot = detectUxRoot()
            val stageDir = File(context.cacheDir, "ux_folder_backup_stage").apply {
                deleteRecursively()
                mkdirs()
            }
            val pullScript = """
                if [ -d "$uxRoot" ]; then
                  for d in "$uxRoot"/*; do
                    [ -d "${'$'}d" ] || continue
                    pkg=${'$'}(basename "${'$'}d")
                    if [ "${'$'}pkg" = "$selfPkg" ] || [ "${'$'}pkg" = "${CompanionIconPackBuilder.COMPANION_PACK_PACKAGE}" ]; then continue; fi
                    if ls "${'$'}d"/*.png >/dev/null 2>&1; then
                      mkdir -p "${stageDir.absolutePath}/${'$'}pkg"
                      cp -f "${'$'}d"/*.png "${stageDir.absolutePath}/${'$'}pkg/" 2>/dev/null || true
                    fi
                  done
                  chmod -R 0777 "${stageDir.absolutePath}" 2>/dev/null || true
                fi
                echo BACKUP_PULL_DONE
            """.trimIndent()
            val pullRes = execSu(pullScript)
            if (!pullRes.stdout.contains("BACKUP_PULL_DONE")) {
                stageDir.deleteRecursively()
                throw RuntimeException("读取系统图标目录失败，请确认已授予 Root 权限")
            }

            val pkgDirs = stageDir.listFiles()
                ?.filter { it.isDirectory && it.listFiles()?.any { f -> f.extension == "png" } == true }
                ?.sortedBy { it.name }
                .orEmpty()

            if (pkgDirs.isEmpty()) {
                // Also support backing up staged ROOT module icons when /data/oplus/uxicons is empty
                val modStage = moduleStageRoot(context)
                modStage.listFiles()?.forEach { sDir ->
                    if (isUserIconPackage(sDir.name, selfPkg) && sDir.isDirectory && sDir.listFiles()?.any { it.extension == "png" } == true) {
                        val dst = File(stageDir, sDir.name).apply { mkdirs() }
                        sDir.listFiles()?.filter { it.extension == "png" }?.forEach { png ->
                            png.copyTo(File(dst, png.name), overwrite = true)
                        }
                    }
                }
            }

            val finalPkgDirs = stageDir.listFiles()
                ?.filter { it.isDirectory && it.listFiles()?.any { f -> f.extension == "png" } == true }
                ?.sortedBy { it.name }
                .orEmpty()

            if (finalPkgDirs.isEmpty()) {
                stageDir.deleteRecursively()
                throw RuntimeException("当前系统图标目录为空，暂无可备份的图标")
            }

            val now = Date()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
            val displayTime = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(now)
            val fileName = "CosIcons_RootBackup_$stamp.zip"
            val dstFile = File(folderBackupsDir(context), fileName)

            val metaProps = """
                source_mode=ROOT
                display_time=$displayTime
                app_count=${finalPkgDirs.size}
            """.trimIndent() + "\n"

            try {
                ZipOutputStream(FileOutputStream(dstFile)).use { zos ->
                    zos.putNextEntry(ZipEntry("backup_meta.properties"))
                    zos.write(metaProps.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    for (pdir in finalPkgDirs) {
                        pdir.listFiles()?.filter { it.extension == "png" }?.sortedBy { it.name }?.forEach { png ->
                            zos.putNextEntry(ZipEntry("uxicons/${pdir.name}/${png.name}"))
                            png.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            } finally {
                stageDir.deleteRecursively()
            }

            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            runCatching {
                saveZipFileToDownloads(context, dstFile, fileName, "${dlDir.absolutePath}/$fileName")
            }

            FolderBackupItem(
                fileName = fileName,
                displayTime = displayTime,
                appCount = finalPkgDirs.size,
                sourceMode = WorkMode.ROOT,
            )
        }
    }

    fun restoreUxIconsFromLocalBackup(
        context: Context,
        fileName: String,
    ): Result<Int> {
        return runCatching {
            val file = File(folderBackupsDir(context), File(fileName).name)
            require(file.isFile) { "备份文件不存在" }
            file.inputStream().use { restoreUxIconsFromZipStream(context, it) }
        }
    }

    fun restoreUxIconsFromUri(
        context: Context,
        uri: Uri,
    ): Result<Int> {
        return runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw RuntimeException("无法打开所选备份文件")
            stream.use { restoreUxIconsFromZipStream(context, it) }
        }
    }

    @Synchronized
    internal fun restoreUxIconsFromZipStream(
        context: Context,
        inputStream: InputStream,
    ): Int {
        val selfPkg = context.packageName
        val allowedNames = allowedUxPngNames
        val stageDir = File(context.cacheDir, "ux_folder_restore_stage").apply {
            deleteRecursively()
            mkdirs()
        }
        val normalImportStage = File(context.cacheDir, "ux_normal_to_root_stage").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            ZipInputStream(inputStream.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".png")) {
                        val segs = entry.name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != ".." }
                        if (segs.size >= 3 && segs[0] == "iconpack_stage" &&
                            (segs[1] == "dark" || segs[1] == "art_plus" || segs[1] == "monet")
                        ) {
                            val modeSub = segs[1]
                            val pngFile = segs.last()
                            val pkg = pngFile.removeSuffix(".png")
                            if (pkg.contains('.') && isUserIconPackage(pkg, selfPkg)) {
                                val subDir = File(normalImportStage, modeSub).apply { mkdirs() }
                                FileOutputStream(File(subDir, pngFile)).use { out ->
                                    zis.copyTo(out)
                                }
                            }
                        } else if (segs.size >= 2) {
                            // Supports both "uxicons/<pkg>/<file>.png" and "<pkg>/<file>.png"
                            val pngName = segs.last()
                            val pkg = segs[segs.size - 2]
                            val isAllowed = matchesModeFileName(pngName, allowedNames)
                            if (isAllowed && pkg.contains('.') && pkg != "uxicons" && isUserIconPackage(pkg, selfPkg)) {
                                val pkgDir = File(stageDir, pkg).apply { mkdirs() }
                                FileOutputStream(File(pkgDir, pngName)).use { out ->
                                    zis.copyTo(out)
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            // Convert Normal Mode backup entries (iconpack_stage/{dark,art_plus,monet}/<pkg>.png) into uxicons/<pkg>/*.png
            convertNormalBackupEntriesToUxStage(normalImportStage, stageDir)

            val pkgDirs = stageDir.listFiles()
                ?.filter { it.isDirectory && it.listFiles()?.any { f -> f.extension == "png" } == true }
                .orEmpty()
            require(pkgDirs.isNotEmpty()) { "压缩包内未找到有效的 ColorOS 图标文件" }

            val uxRoot = detectUxRoot()
            val backupRoot = File(context.filesDir, "original_backups").apply { mkdirs() }
            val curManaged = getManagedByMode(context)
            val mDark = curManaged.dark.toMutableSet()
            val mArt = curManaged.artPlus.toMutableSet()
            val mMonet = curManaged.monet.toMutableSet()

            val dirMode = "0777"

            val sb = StringBuilder()
            sb.append("set -e\n")
            sb.append("mkdir -p \"$uxRoot\"\n")

            val pm = context.packageManager
            val restoredUiPkgs = LinkedHashSet<String>()
            val emittedBackupDiskPkgs = HashSet<String>()
            for (pdir in pkgDirs) {
                val rawPkg = pdir.name
                if (!isUserIconPackage(rawPkg, selfPkg)) continue
                val uiPkg = PureIconScanner.normalizeUiLauncherPackage(pm, rawPkg)
                val diskPkg = resolveUxTargetPkg(context, uiPkg)
                if (!isSafeUxDirName(diskPkg)) continue
                val pngs = pdir.listFiles()?.filter { it.extension == "png" }.orEmpty()
                if (pngs.isEmpty()) continue
                restoredUiPkgs.add(uiPkg)

                sb.appendFirstTimeOriginalBackupIfNeeded(uxRoot, diskPkg, backupRoot, emittedBackupDiskPkgs)

                sb.append("mkdir -p \"$uxRoot/$diskPkg\"\n")
                val actPrefixes = PureIconScanner.getCustomIconActivityPrefixes(context, uiPkg)
                val presentNames = pngs.mapTo(HashSet()) { it.name }
                for (png in pngs) {
                    sb.appendCopyPng(png, "$uxRoot/$diskPkg/${png.name}")
                    if (allowedNames.contains(png.name)) {
                        for (prefix in actPrefixes) {
                            val aliased = "$prefix${png.name}"
                            if (!presentNames.contains(aliased)) {
                                sb.appendCopyPng(png, "$uxRoot/$diskPkg/$aliased")
                            }
                        }
                    }
                }
                sb.appendFinalizeManagedPkgDir("$uxRoot/$diskPkg", dirMode)

                val names = pngs.mapTo(HashSet()) { it.name }
                if (names.any { isModeMarkerFile(it, IconTargetMode.DARK) }) mDark.add(uiPkg)
                if (names.any { isModeMarkerFile(it, IconTargetMode.ART_PLUS) }) mArt.add(uiPkg)
                if (names.any { isModeMarkerFile(it, IconTargetMode.MONET) }) mMonet.add(uiPkg)
            }
            require(restoredUiPkgs.isNotEmpty()) { "压缩包内未找到有效的 ColorOS 图标文件" }

            sb.appendLauncherIconCacheReset()
            sb.append("echo FOLDER_RESTORE_OK\n")

            val res = execSu(sb.toString())
            if (res.code != 0 || !res.stdout.contains("FOLDER_RESTORE_OK")) {
                throw RuntimeException(res.stderr.ifBlank { "写入系统图标目录失败，请检查 Root 权限" })
            }
            saveManagedByMode(context, ManagedByMode(mDark, mArt, mMonet))
            ensureSelfUxIcons(context)
            return restoredUiPkgs.size
        } finally {
            stageDir.deleteRecursively()
            normalImportStage.deleteRecursively()
        }
    }

    private fun convertNormalBackupEntriesToUxStage(normalStage: File, uxStage: File) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        fun writePng(bmp: Bitmap, dst: File) {
            dst.parentFile?.mkdirs()
            FileOutputStream(dst).buffered().use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }

        fun gradientPlate(topColor: Int, botColor: Int, w: Int, h: Int): Bitmap {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, h.toFloat(), topColor, botColor, Shader.TileMode.CLAMP)
            }
            Canvas(out).drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            return out
        }

        // 1. Dark Mode (240x240 nsd -> nsd.png, rec_night*.png)
        File(normalStage, "dark").listFiles()?.filter { it.extension == "png" }?.forEach { png ->
            val pkg = png.nameWithoutExtension
            val dstDir = File(uxStage, pkg).apply { mkdirs() }
            if (File(dstDir, "nsd.png").isFile) return@forEach
            val raw = SafeBitmaps.decodeFile(png, maxEdge = 1024) ?: return@forEach
            val bmp240 = if (raw.width == 240 && raw.height == 240) raw else Bitmap.createScaledBitmap(raw, 240, 240, true)
            writePng(bmp240, File(dstDir, "nsd.png"))
            writePng(bmp240, File(dstDir, "rec_night.png"))
            Bitmap.createScaledBitmap(bmp240, 704, 704, true).also {
                writePng(it, File(dstDir, "rec_night_2x2.png"))
                if (it !== bmp240) it.recycle()
            }
            Bitmap.createBitmap(820, 240, Bitmap.Config.ARGB_8888).also { c ->
                val topEdge = bmp240.getPixel(120, 4) or (0xFF shl 24)
                val botEdge = bmp240.getPixel(120, 235) or (0xFF shl 24)
                val bg820x240 = gradientPlate(topEdge, botEdge, 820, 240)
                Canvas(c).apply {
                    drawBitmap(bg820x240, 0f, 0f, null)
                    drawBitmap(bmp240, 290f, 0f, paint)
                }
                bg820x240.recycle()
                writePng(c, File(dstDir, "rec_night_2x1.png"))
                c.recycle()
            }
            Bitmap.createBitmap(240, 820, Bitmap.Config.ARGB_8888).also { c ->
                val topEdge = bmp240.getPixel(120, 4) or (0xFF shl 24)
                val botEdge = bmp240.getPixel(120, 235) or (0xFF shl 24)
                val fillPaint = Paint()
                Canvas(c).apply {
                    fillPaint.color = topEdge
                    drawRect(0f, 0f, 240f, 292f, fillPaint)
                    fillPaint.color = botEdge
                    drawRect(0f, 528f, 240f, 820f, fillPaint)
                    drawBitmap(bmp240, 0f, 290f, paint)
                }
                writePng(c, File(dstDir, "rec_night_1x2.png"))
                c.recycle()
            }
            if (bmp240 !== raw) bmp240.recycle()
            raw.recycle()
        }

        // 2. ART+ Mode (240x240 artPreview -> recbg*.png + recfg*.png)
        File(normalStage, "art_plus").listFiles()?.filter { it.extension == "png" }?.forEach { png ->
            val pkg = png.nameWithoutExtension
            val dstDir = File(uxStage, pkg).apply { mkdirs() }
            if (File(dstDir, "recfg.png").isFile) return@forEach
            val raw = SafeBitmaps.decodeFile(png, maxEdge = 1024) ?: return@forEach
            val bmp240 = if (raw.width == 240 && raw.height == 240) raw else Bitmap.createScaledBitmap(raw, 240, 240, true)
            val topC = bmp240.getPixel(120, 8) or (0xFF shl 24)
            val botC = bmp240.getPixel(120, 231) or (0xFF shl 24)

            gradientPlate(topC, botC, 240, 240).also { writePng(it, File(dstDir, "recbg.png")); it.recycle() }
            gradientPlate(topC, botC, 704, 704).also { writePng(it, File(dstDir, "recbg_2x2.png")); it.recycle() }
            gradientPlate(topC, botC, 820, 240).also { writePng(it, File(dstDir, "recbg_2x1.png")); it.recycle() }
            gradientPlate(topC, botC, 240, 820).also { writePng(it, File(dstDir, "recbg_1x2.png")); it.recycle() }

            writePng(bmp240, File(dstDir, "recfg.png"))
            Bitmap.createScaledBitmap(bmp240, 704, 704, true).also {
                writePng(it, File(dstDir, "recfg_2x2.png"))
                if (it !== bmp240) it.recycle()
            }
            Bitmap.createBitmap(820, 240, Bitmap.Config.ARGB_8888).also { c ->
                Canvas(c).drawBitmap(bmp240, 290f, 0f, paint)
                writePng(c, File(dstDir, "recfg_2x1.png"))
                c.recycle()
            }
            Bitmap.createBitmap(240, 820, Bitmap.Config.ARGB_8888).also { c ->
                Canvas(c).drawBitmap(bmp240, 0f, 290f, paint)
                writePng(c, File(dstDir, "recfg_1x2.png"))
                c.recycle()
            }
            if (bmp240 !== raw) bmp240.recycle()
            raw.recycle()
        }

        // 3. Monet Mode (240x240 viewport mask -> 240x240 monochrome.png with 190x190 safe viewport)
        File(normalStage, "monet").listFiles()?.filter { it.extension == "png" }?.forEach { png ->
            val pkg = png.nameWithoutExtension
            val dstDir = File(uxStage, pkg).apply { mkdirs() }
            if (File(dstDir, "monochrome.png").isFile) return@forEach
            val raw = SafeBitmaps.decodeFile(png, maxEdge = 1024) ?: return@forEach
            val mask240 = CompanionIconPackBuilder.extractMonetAlphaMask240(raw)
            val vp190 = Bitmap.createScaledBitmap(mask240, 190, 190, true)
            Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also { m240 ->
                Canvas(m240).drawBitmap(vp190, 25f, 25f, paint)
                writePng(m240, File(dstDir, "monochrome.png"))
                m240.recycle()
            }
            Bitmap.createScaledBitmap(mask240, 558, 558, true).also { vp558 ->
                Bitmap.createBitmap(704, 704, Bitmap.Config.ARGB_8888).also { m704 ->
                    Canvas(m704).drawBitmap(vp558, 73f, 73f, paint)
                    writePng(m704, File(dstDir, "monochrome_2x2.png"))
                    m704.recycle()
                }
                vp558.recycle()
            }
            Bitmap.createBitmap(820, 240, Bitmap.Config.ARGB_8888).also { m2x1 ->
                Canvas(m2x1).drawBitmap(vp190, 315f, 25f, paint)
                writePng(m2x1, File(dstDir, "monochrome_2x1.png"))
                m2x1.recycle()
            }
            Bitmap.createBitmap(240, 820, Bitmap.Config.ARGB_8888).also { m1x2 ->
                Canvas(m1x2).drawBitmap(vp190, 25f, 315f, paint)
                writePng(m1x2, File(dstDir, "monochrome_1x2.png"))
                m1x2.recycle()
            }
            vp190.recycle()
            if (mask240 !== raw) mask240.recycle()
            raw.recycle()
        }
    }

    /**
     * Collects recent system crash stack traces strictly scoped to ColorOS Launcher
     * (`com.android.launcher`), UXIcons loader (`OplusUXIcon` / `uxicons`), and this app ([selfPkg])
     * from `logcat -b crash` and `/data/system/dropbox` when Root is granted.
     * Unrelated third-party app crashes are discarded locally before returning.
     */
    fun collectSystemLauncherCrashSummary(selfPkg: String): String = runCatching {
        val sh = """
            export PATH=/system/bin:/system_ext/bin:/product/bin:/vendor/bin:${'$'}PATH
            echo "===SECTION:LOGCAT_CRASH==="
            /system/bin/logcat -b crash -d -t 800 2>/dev/null || logcat -b crash -d 2>/dev/null || true
            echo "===SECTION:DROPBOX==="
            if [ -d /data/system/dropbox ]; then
              for f in ${'$'}(ls -1t /data/system/dropbox/*crash* /data/system/dropbox/*TOMBSTONE* 2>/dev/null | head -n 18); do
                [ -f "${'$'}f" ] || continue
                echo ">>>DROPBOX_FILE:${'$'}f"
                case "${'$'}f" in
                  *.gz) (gzip -dc "${'$'}f" 2>/dev/null || toybox gzip -dc "${'$'}f" 2>/dev/null) | head -n 90 ;;
                  *) head -n 90 "${'$'}f" 2>/dev/null ;;
                esac
              done
            fi
        """.trimIndent()
        val res = execSu(sh)
        if (res.stdout.isBlank()) return@runCatching ""

        val keywords = listOf(
            "com.android.launcher",
            "OplusUXIcon",
            "uxicons",
            "com.oplus.uxdesign",
            selfPkg,
        )
        fun matchesTarget(text: String): Boolean =
            keywords.any { kw -> text.contains(kw, ignoreCase = true) }

        val dropboxMarker = "===SECTION:DROPBOX==="
        val logcatMarker = "===SECTION:LOGCAT_CRASH==="
        val dropIdx = res.stdout.indexOf(dropboxMarker)
        val rawLogcat = if (dropIdx >= 0) {
            res.stdout.substring(0, dropIdx).removePrefix(logcatMarker)
        } else {
            res.stdout.removePrefix(logcatMarker)
        }
        val rawDropbox = if (dropIdx >= 0) {
            res.stdout.substring(dropIdx + dropboxMarker.length)
        } else {
            ""
        }

        val logcatBlocks = ArrayList<String>()
        val curBlock = StringBuilder()
        for (line in rawLogcat.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("--------- beginning of")) continue
            if ((trimmed.contains("FATAL EXCEPTION") || trimmed.contains("*** *** ***")) && curBlock.isNotEmpty()) {
                val blockStr = curBlock.toString()
                if (matchesTarget(blockStr)) logcatBlocks.add(blockStr.trimEnd())
                curBlock.setLength(0)
            }
            curBlock.appendLine(line)
        }
        if (curBlock.isNotEmpty()) {
            val blockStr = curBlock.toString()
            if (matchesTarget(blockStr)) logcatBlocks.add(blockStr.trimEnd())
        }

        val dropboxBlocks = ArrayList<String>()
        if (rawDropbox.isNotBlank()) {
            for (chunk in rawDropbox.split(">>>DROPBOX_FILE:")) {
                val clean = chunk.trim()
                if (clean.isEmpty()) continue
                if (matchesTarget(clean)) {
                    val capped = clean.lineSequence().take(75).joinToString("\n")
                    dropboxBlocks.add(">>> /data/system/dropbox/${capped.substringAfter("/data/system/dropbox/")}")
                }
            }
        }

        val keptLogcat = logcatBlocks.takeLast(4).map { blk ->
            blk.lineSequence().take(75).joinToString("\n")
        }
        val keptDropbox = dropboxBlocks.take(5)
        if (keptLogcat.isEmpty() && keptDropbox.isEmpty()) {
            "（系统 crash 缓冲区与 dropbox 中暂未检索到 com.android.launcher 相关崩溃堆栈）"
        } else {
            buildString {
                if (keptLogcat.isNotEmpty()) {
                    appendLine("[logcat -b crash]")
                    appendLine(keptLogcat.joinToString("\n---\n"))
                }
                if (keptDropbox.isNotEmpty()) {
                    if (isNotEmpty()) appendLine()
                    appendLine("[/data/system/dropbox]")
                    appendLine(keptDropbox.joinToString("\n---\n"))
                }
            }.trim().take(18_000)
        }
    }.getOrDefault("")
}
