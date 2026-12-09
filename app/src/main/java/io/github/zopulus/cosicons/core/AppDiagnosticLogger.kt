package io.github.zopulus.cosicons.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Lightweight, rolling, zero-UI-blocking diagnostic & crash logger with strict secret redaction.
 *
 * - Keeps at most two rolling files (`diag_current.log` + `diag_prev.log`, <= 256 KB total).
 * - Automatically masks all registered API keys, Bearer tokens, URL query keys, and sk-/AIza tokens.
 * - Captures uncaught fatal exceptions synchronously before delegating to the system crash handler.
 */
object AppDiagnosticLogger {

    private const val LOG_DIR_NAME = "diagnostics"
    private const val CURRENT_LOG_FILE = "diag_current.log"
    private const val PREV_LOG_FILE = "diag_prev.log"
    private const val MAX_SINGLE_FILE_BYTES = 128 * 1024L

    private val fileLock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "CosIcons-DiagLogger").apply { isDaemon = true }
    }
    private val dynamicSecrets = CopyOnWriteArraySet<String>()

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var crashHandlerInstalled = false

    private val SK_KEY_REGEX = Regex("""\bsk-[A-Za-z0-9_\-]{8,}""")
    private val AIZA_KEY_REGEX = Regex("""\bAIza[A-Za-z0-9_\-]{10,}""")
    private val BEARER_REGEX = Regex("""(?i)(\bBearer\s+)[A-Za-z0-9._\-+/=:~]{8,}""")
    private val QUERY_KEY_REGEX = Regex("""(?i)([?&](?:key|api_key|apikey|token|access_token)=)[^&\s"']+""")
    private val JSON_KEY_REGEX = Regex("""(?i)("(?:apiKey|api_key|authorization|x-api-key)"\s*:\s*")[^"]+(")""")

    fun install(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (crashHandlerInstalled) return
        synchronized(this) {
            if (crashHandlerInstalled) return
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    writeEntrySync(
                        context = appCtx,
                        level = "CRASH",
                        tag = "UncaughtException",
                        message = "Thread=${thread.name}: ${throwable.javaClass.name}: ${throwable.message.orEmpty()}",
                        throwable = throwable,
                    )
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            crashHandlerInstalled = true
        }
    }

    fun registerSecrets(secrets: Iterable<String>) {
        for (raw in secrets) {
            val trimmed = raw.trim()
            if (trimmed.length >= 6) {
                dynamicSecrets.add(trimmed)
            }
        }
    }

    fun redact(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = raw
        val snapshot = dynamicSecrets.toList().sortedByDescending { it.length }
        for (secret in snapshot) {
            if (secret.length >= 6 && out.contains(secret)) {
                out = out.replace(secret, "***")
            }
        }
        out = out.replace(SK_KEY_REGEX, "sk-***")
        out = out.replace(AIZA_KEY_REGEX, "AIza***")
        out = out.replace(BEARER_REGEX, "$1***")
        out = out.replace(QUERY_KEY_REGEX, "$1***")
        out = out.replace(JSON_KEY_REGEX, "$1***$2")
        return out
    }

    fun info(tag: String, message: String) {
        enqueue("INFO", tag, message, null)
    }

    fun warn(tag: String, message: String, throwable: Throwable? = null) {
        enqueue("WARN", tag, message, throwable)
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        enqueue("ERROR", tag, message, throwable)
    }

    private fun enqueue(level: String, tag: String, message: String, throwable: Throwable?) {
        val ctx = appContextRef ?: return
        val timestamp = formatTimestamp(System.currentTimeMillis())
        runCatching {
            ioExecutor.execute {
                writeEntrySync(
                    context = ctx,
                    level = level,
                    tag = tag,
                    message = message,
                    throwable = throwable,
                    explicitTimestamp = timestamp,
                )
            }
        }
    }

    private fun logDir(context: Context): File =
        File(context.filesDir, LOG_DIR_NAME).apply { mkdirs() }

    private fun formatTimestamp(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(ms))

    private fun writeEntrySync(
        context: Context,
        level: String,
        tag: String,
        message: String,
        throwable: Throwable?,
        explicitTimestamp: String? = null,
    ) {
        val ts = explicitTimestamp ?: formatTimestamp(System.currentTimeMillis())
        val sb = StringBuilder(256)
        sb.append(ts)
            .append(" [").append(level).append("] ")
            .append(tag).append(": ")
            .append(redact(message.trim()))
            .append('\n')
        if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val traceLines = redact(sw.toString()).lineSequence().take(36)
            for (line in traceLines) {
                if (line.isNotBlank()) {
                    sb.append("  ").append(line).append('\n')
                }
            }
        }
        val bytes = sb.toString().toByteArray(Charsets.UTF_8)
        synchronized(fileLock) {
            runCatching {
                val dir = logDir(context)
                val curFile = File(dir, CURRENT_LOG_FILE)
                val prevFile = File(dir, PREV_LOG_FILE)
                if (curFile.isFile && curFile.length() + bytes.size > MAX_SINGLE_FILE_BYTES) {
                    if (prevFile.exists()) prevFile.delete()
                    curFile.renameTo(prevFile)
                }
                FileOutputStream(File(dir, CURRENT_LOG_FILE), true).use { fos ->
                    fos.write(bytes)
                }
            }
        }
    }

    fun readRawLogs(context: Context): String {
        synchronized(fileLock) {
            val dir = File(context.filesDir, LOG_DIR_NAME)
            if (!dir.isDirectory) return ""
            val prev = File(dir, PREV_LOG_FILE).takeIf { it.isFile }?.let {
                runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("")
            }.orEmpty()
            val cur = File(dir, CURRENT_LOG_FILE).takeIf { it.isFile }?.let {
                runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("")
            }.orEmpty()
            return redact((prev + cur).trim())
        }
    }

    fun clearLogs(context: Context) {
        synchronized(fileLock) {
            val dir = File(context.filesDir, LOG_DIR_NAME)
            File(dir, PREV_LOG_FILE).delete()
            File(dir, CURRENT_LOG_FILE).delete()
        }
    }

    fun countErrorAndCrashLines(rawLogs: String): Int {
        if (rawLogs.isBlank()) return 0
        return rawLogs.lineSequence().count { line ->
            line.contains(" [ERROR] ") || line.contains(" [CRASH] ")
        }
    }

    fun resolveColorOsDisplayVersion(): String {
        val ver = sequenceOf(
            PureIconScanner.readSystemProp("ro.build.version.oplusrom.display"),
            PureIconScanner.readSystemProp("ro.build.version.oplusrom"),
            PureIconScanner.readSystemProp("ro.build.version.opporom"),
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        return ver.ifBlank { "未知" }
    }

    fun buildEnvironmentHeader(
        context: Context,
        workMode: WorkMode,
        hasRoot: Boolean,
        packStatus: InstalledPackStatus,
    ): String {
        val verCode = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        }.getOrDefault(0L)
        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        val cosVer = resolveColorOsDisplayVersion()
        val modeDetail = if (workMode == WorkMode.ROOT) {
            "ROOT 模式 (hasRoot=$hasRoot)"
        } else {
            val style = packStatus.packStyle.title
            val corner = packStatus.cornerPreset?.title ?: "默认"
            "普通模式 (生效=${packStatus.packages.size}项, 风格=$style, 圆角=$corner)"
        }
        return buildString {
            appendLine("=== ColorOS 图标工坊 诊断信息 ===")
            appendLine("导出时间: $nowStr")
            appendLine("应用版本: ${AppUpdateChecker.APP_VERSION_DISPLAY} ($verCode)")
            appendLine("设备型号: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("系统版本: Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("ColorOS : $cosVer")
            appendLine("工作模式: $modeDetail")
            append("================================")
        }
    }

    fun buildFullReport(
        context: Context,
        workMode: WorkMode,
        hasRoot: Boolean,
        packStatus: InstalledPackStatus,
        rawLogs: String = readRawLogs(context),
    ): String {
        val header = buildEnvironmentHeader(context, workMode, hasRoot, packStatus)
        val body = rawLogs.ifBlank { "（当前暂无错误或运行日志记录）" }
        val sysCrashSection = if (workMode == WorkMode.ROOT && hasRoot) {
            val summary = redact(RootDeployer.collectSystemLauncherCrashSummary(context.packageName)).trim()
            if (summary.isNotEmpty()) {
                "\n\n=== 系统桌面关联崩溃摘要 (Root 只读过滤) ===\n$summary"
            } else {
                ""
            }
        } else {
            ""
        }
        return "$header\n\n$body$sysCrashSection\n"
    }

    fun buildGitHubFeedbackUrl(
        context: Context,
        workMode: WorkMode,
        hasRoot: Boolean,
        packStatus: InstalledPackStatus,
    ): String {
        val rawLogs = readRawLogs(context)
        val recentAlerts = rawLogs.lineSequence()
            .filter { !it.startsWith("  ") && (it.contains("[ERROR]") || it.contains("[CRASH]") || it.contains("[WARN]")) }
            .toList()
            .takeLast(12)
            .joinToString("\n")
        val envHeader = buildEnvironmentHeader(context, workMode, hasRoot, packStatus)
        val issueBody = buildString {
            appendLine("### 问题描述")
            appendLine("（请在此简要描述遇到的问题或异常现象）")
            appendLine()
            appendLine("### 复现步骤")
            appendLine("1. ")
            appendLine("2. ")
            appendLine()
            appendLine("### 环境信息")
            appendLine("```text")
            appendLine(envHeader)
            appendLine("```")
            if (recentAlerts.isNotBlank()) {
                appendLine()
                appendLine("### 最近异常摘要（已自动脱敏）")
                appendLine("```text")
                appendLine(recentAlerts.take(1800))
                appendLine("```")
            }
        }
        return "${AppUpdateChecker.GITHUB_REPO_URL}/issues/new?body=${Uri.encode(issueBody)}"
    }

    fun saveReportToDownloads(
        context: Context,
        reportText: String,
    ): Result<String> = runCatching {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "CosIcons_Diagnostic_$stamp.txt"
        val bytes = reportText.toByteArray(Charsets.UTF_8)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法创建下载文件")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("无法写入下载文件流")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath}/$fileName"
    }

    fun buildShareReportIntent(
        context: Context,
        reportText: String,
    ): Result<Intent> = runCatching {
        val shareDir = File(context.cacheDir, "shared_logs").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(shareDir, "CosIcons_Diagnostic_$stamp.txt")
        file.writeText(reportText, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "ColorOS 图标工坊 诊断日志")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, "分享诊断日志").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
