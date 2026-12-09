package io.github.zopulus.cosicons.core

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class AiRedrawBackend(val title: String) {
    LOCAL("本地 AI"),
    CLOUD("云端 AI"),
}

data class LocalAiExtensionState(
    val isReady: Boolean = false,
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = LocalAiRedrawEngine.EXPECTED_TOTAL_BYTES,
    val statusText: String = "",
    val installedBytes: Long = 0L,
    val errorMessage: String? = null,
)

/**
 * On-device Local AI Icon Refinement Engine combining:
 * - Scheme B: Downloadable Multilingual CLIPSeg (`northlight-ai/clipseg-multilingual-rd64-onnx`,
 *   INT8 quantized `text_model_quantized.onnx` + `vision_decoder_quantized.onnx`, Apache-2.0)
 *   for Chinese/English open-vocabulary positive/negative prompt semantic segmentation.
 * - Scheme A: Deterministic geometric, badge-stripping, Monet discrete tonal tiering, hollow/invert,
 *   stroke weight, and plate color reconstruction algorithms.
 */
object LocalAiRedrawEngine {

    private const val EXT_DIR_NAME = "local_ai_clipseg"
    private const val READY_MARKER = "manifest_ready_v1.json"

    private data class RemoteSpec(
        val fileName: String,
        val remotePath: String,
        val expectedBytes: Long,
        val minValidBytes: Long,
        val displayLabel: String,
    )

    private val EXTENSION_FILES = listOf(
        RemoteSpec(
            fileName = "vocab.json",
            remotePath = "vocab.json",
            expectedBytes = 1_059_962L,
            minValidBytes = 900_000L,
            displayLabel = "多语言词表 (1/4)",
        ),
        RemoteSpec(
            fileName = "merges.txt",
            remotePath = "merges.txt",
            expectedBytes = 524_619L,
            minValidBytes = 450_000L,
            displayLabel = "分词规则 (2/4)",
        ),
        RemoteSpec(
            fileName = "text_model_quantized.onnx",
            remotePath = "onnx/text_model_quantized.onnx",
            expectedBytes = 64_683_207L,
            minValidBytes = 60_000_000L,
            displayLabel = "多语言文本编码器 (3/4)",
        ),
        RemoteSpec(
            fileName = "vision_decoder_quantized.onnx",
            remotePath = "onnx/vision_decoder_quantized.onnx",
            expectedBytes = 79_264_418L,
            minValidBytes = 75_000_000L,
            displayLabel = "视觉条件分割解码器 (4/4)",
        ),
    )

    val EXPECTED_TOTAL_BYTES: Long = EXTENSION_FILES.sumOf { it.expectedBytes }

    private val MIRROR_BASES = listOf(
        "https://hf-mirror.com/northlight-ai/clipseg-multilingual-rd64-onnx/resolve/main",
        "https://huggingface.co/northlight-ai/clipseg-multilingual-rd64-onnx/resolve/main",
    )

    private val downloadClient: OkHttpClient by lazy {
        CloudAiRedrawEngine.newDownloadClient()
    }

    private val extensionMutex = Mutex()
    private var ortEnv: OrtEnvironment? = null
    private var textSession: OrtSession? = null
    private var visionSession: OrtSession? = null
    private var tokenizer: ClipBpeTokenizer? = null

    private fun closeRuntimeLocked() {
        runCatching { textSession?.close() }
        runCatching { visionSession?.close() }
        textSession = null
        visionSession = null
        tokenizer = null
    }

    /**
     * Releases ~160+ MB of ONNX Runtime sessions (`text_model` + `vision_decoder`) and BPE tables
     * when idle or when the hosting ViewModel is cleared, without blocking or racing active inference.
     */
    fun releaseRuntime() {
        if (extensionMutex.tryLock()) {
            try {
                closeRuntimeLocked()
            } finally {
                extensionMutex.unlock()
            }
        }
    }

    private fun extensionDir(context: Context): File =
        File(context.applicationContext.filesDir, EXT_DIR_NAME)

    fun inspectState(context: Context): LocalAiExtensionState {
        val dir = extensionDir(context)
        val marker = File(dir, READY_MARKER)
        val allValid = marker.isFile && EXTENSION_FILES.all { spec ->
            val f = File(dir, spec.fileName)
            f.isFile && f.length() >= spec.minValidBytes
        }
        val bytesOnDisk = if (dir.isDirectory) {
            dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        } else {
            0L
        }
        return LocalAiExtensionState(
            isReady = allValid,
            isDownloading = false,
            progress = if (allValid) 1f else (bytesOnDisk.toFloat() / EXPECTED_TOTAL_BYTES.toFloat()).coerceIn(0f, 0.99f),
            downloadedBytes = if (allValid) bytesOnDisk else bytesOnDisk.coerceAtMost(EXPECTED_TOTAL_BYTES),
            totalBytes = EXPECTED_TOTAL_BYTES,
            installedBytes = if (allValid) bytesOnDisk else 0L,
        )
    }

    suspend fun deleteExtension(context: Context) = extensionMutex.withLock {
        closeRuntimeLocked()
        extensionDir(context).deleteRecursively()
        Unit
    }

    suspend fun downloadExtension(
        context: Context,
        onProgress: (downloadedBytes: Long, totalBytes: Long, stepLabel: String) -> Unit,
    ): LocalAiExtensionState = withContext(Dispatchers.IO) {
        extensionMutex.withLock { installExtension(context, onProgress) }
    }

    private suspend fun installExtension(
        context: Context,
        onProgress: (Long, Long, String) -> Unit,
    ): LocalAiExtensionState {
        val dir = extensionDir(context)
        if (!dir.exists()) dir.mkdirs()
        val marker = File(dir, READY_MARKER)
        if (marker.exists()) marker.delete()

        var completedPrefixBytes = 0L
        for (spec in EXTENSION_FILES) {
            coroutineContext.ensureActive()
            val finalFile = File(dir, spec.fileName)
            if (finalFile.isFile && finalFile.length() >= spec.minValidBytes) {
                completedPrefixBytes += finalFile.length()
                onProgress(completedPrefixBytes, EXPECTED_TOTAL_BYTES, spec.displayLabel)
                continue
            }
            val partFile = File(dir, "${spec.fileName}.part")
            downloadSingleFileWithFallback(
                spec = spec,
                partFile = partFile,
                finalFile = finalFile,
                completedBeforeFile = completedPrefixBytes,
                onProgress = onProgress,
            )
            completedPrefixBytes += finalFile.length()
        }

        val markerJson = JSONObject().apply {
            put("model", "northlight-ai/clipseg-multilingual-rd64-onnx")
            put("installedAt", System.currentTimeMillis())
        }
        marker.writeText(markerJson.toString(), Charsets.UTF_8)
        return inspectState(context)
    }

    private suspend fun downloadSingleFileWithFallback(
        spec: RemoteSpec,
        partFile: File,
        finalFile: File,
        completedBeforeFile: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long, stepLabel: String) -> Unit,
    ) {
        var lastError: Throwable? = null
        for (mirror in MIRROR_BASES) {
            coroutineContext.ensureActive()
            try {
                val existingBytes = if (partFile.isFile) partFile.length() else 0L
                if (existingBytes >= spec.minValidBytes && existingBytes == spec.expectedBytes) {
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    onProgress(
                        (completedBeforeFile + finalFile.length()).coerceAtMost(EXPECTED_TOTAL_BYTES),
                        EXPECTED_TOTAL_BYTES,
                        spec.displayLabel,
                    )
                    return
                }
                val url = "$mirror/${spec.remotePath}"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "CosIcons-Android/1.2")
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                val jobContext = coroutineContext
                downloadClient.newCall(reqBuilder.build()).readCancellable { resp ->
                    val code = resp.code
                    if (code == 416) {
                        partFile.delete()
                        throw IOException("Range 分片偏移失效，正在重试")
                    }
                    if (code !in 200..299) {
                        throw IOException("HTTP $code")
                    }
                    val appendMode = code == 206 && existingBytes > 0L
                    if (code == 206) {
                        val range = resp.header("Content-Range").orEmpty()
                        if (!range.startsWith("bytes $existingBytes-")) {
                            partFile.delete()
                            throw IOException("镜像返回的分片偏移不匹配")
                        }
                    }
                    var currentFileBytes = if (appendMode) existingBytes else 0L
                    val body = resp.body ?: throw IOException("响应体为空")

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, appendMode).use { output ->
                            val buf = ByteArray(32 * 1024)
                            var lastEmitMs = 0L
                            while (true) {
                                jobContext.ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                currentFileBytes += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 80L) {
                                    lastEmitMs = now
                                    onProgress(
                                        (completedBeforeFile + currentFileBytes).coerceAtMost(EXPECTED_TOTAL_BYTES),
                                        EXPECTED_TOTAL_BYTES,
                                        spec.displayLabel,
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (!partFile.isFile || partFile.length() < spec.minValidBytes) {
                    throw IOException("下载文件不完整 (${partFile.length()} bytes)")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(
                    (completedBeforeFile + finalFile.length()).coerceAtMost(EXPECTED_TOTAL_BYTES),
                    EXPECTED_TOTAL_BYTES,
                    spec.displayLabel,
                )
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                lastError = e
            }
        }
        throw IllegalStateException("下载「${spec.displayLabel}」失败：${lastError?.message ?: "网络异常"}")
    }

    // =========================================================================
    // Scheme A: Deterministic Chinese/English Intent Parser & Parameter State
    // =========================================================================

    private data class LocalRedrawIntent(
        val positiveTarget: String,
        val negativeTargets: List<String>,
        val stripBottomBanner: Boolean,
        val stripTopText: Boolean,
        val keepUpperWordmarkOnly: Boolean,
        val stripCornerMask: Int, // bit 0=TL, 1=TR, 2=BL, 3=BR
        val stripOuterRim: Boolean,
        val keepFullPlate: Boolean,
        val scaleDelta: Float,
        val explicitRatio: Float?,
        val dockBottom: Boolean,
        val dockLeft: Boolean,
        val dockRight: Boolean,
        val forcePureWhiteFg: Boolean,
        val preserveOriginalColor: Boolean,
        val tintFgWithBrandColor: Boolean,
        val customPlateColors: Pair<Int, Int>?,
        val monetSingleTier: Boolean,
        val monetThreeTier: Boolean,
        val monetInvertHollow: Boolean,
        val strokeDeltaPx: Int,
        val stripBurrsAndRemnants: Boolean,
        val appliedSummaryTags: List<String>,
    )

    private val PERCENT_REGEX = Regex("""(\d{2,3})\s*%""")
    private val HEX_COLOR_REGEX = Regex("""#([0-9a-fA-F]{6})\b""")
    private val KEEP_CLAUSE_REGEX = Regex("""(?:只保留|仅保留|只留|保留|提取|抠出)([^，,。；;\s]{1,14})""")
    private val REMOVE_CLAUSE_REGEX = Regex("""(?:去掉|去除|剥离|删掉|删除|不要|抹掉|清除)([^，,。；;\s]{1,14})""")
    private val BA_REMOVE_REGEX = Regex("""(?:把|将)([^，,。；;\s]{1,18}?)(?:去掉|去除|剥离|删掉|删除|抹掉|清除|清掉)""")
    private val OBJ_FRONT_REMOVE_REGEX = Regex("""([^，,。；;\s把将请帮我再并和及]{1,16}?)(?:去掉|去除|剥离|删掉|删除|抹掉|清除|清掉)""")

    private fun parseLocalIntent(
        history: List<AiHistoryTurn>,
        latestInstruction: String,
        mode: IconTargetMode,
    ): LocalRedrawIntent {
        val allUserTurns = (history.filter { it.isUser }.map { it.text } + latestInstruction)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val combined = allUserTurns.joinToString(" ， ")
        val lower = combined.lowercase()

        val summaryTags = LinkedHashSet<String>()
        var positiveTarget = ""
        val negativeTargets = LinkedHashSet<String>()

        var stripBottomBanner = false
        var stripTopText = false
        var keepUpperWordmarkOnly = false
        var cornerMask = 0
        var stripOuterRim = false
        var keepFullPlate = false
        var scaleDelta = 0f
        var explicitRatio: Float? = null
        var dockBottom = false
        var dockLeft = false
        var dockRight = false
        var forcePureWhiteFg = false
        var preserveOriginalColor = false
        var tintFgWithBrandColor = false
        var customPlateColors: Pair<Int, Int>? = null
        var monetSingleTier = false
        var monetThreeTier = false
        var monetInvertHollow = false
        var strokeDeltaPx = 0
        var stripBurrsAndRemnants = false

        for (turn in allUserTurns) {
            val tl = turn.lowercase()
            KEEP_CLAUSE_REGEX.findAll(turn).forEach { m ->
                val obj = m.groupValues[1].trim()
                if (obj.isNotEmpty() && !obj.contains("原色") && !obj.contains("横幅") && !obj.contains("背景")) {
                    positiveTarget = obj
                }
            }
            BA_REMOVE_REGEX.findAll(turn).forEach { m ->
                val obj = m.groupValues[1].trim()
                if (obj.isNotEmpty()) negativeTargets.add(obj)
            }
            OBJ_FRONT_REMOVE_REGEX.findAll(turn).forEach { m ->
                val obj = m.groupValues[1].trim()
                if (obj.isNotEmpty() && !obj.startsWith("不要") && !obj.contains("保留")) {
                    negativeTargets.add(obj)
                }
            }
            REMOVE_CLAUSE_REGEX.findAll(turn).forEach { m ->
                val obj = m.groupValues[1].trim()
                if (obj.isNotEmpty()) {
                    negativeTargets.add(obj)
                }
            }

            if (tl.contains("毛刺") || tl.contains("杂边") || tl.contains("杂色") ||
                tl.contains("噪点") || tl.contains("残余") || tl.contains("残留") ||
                tl.contains("白线") || tl.contains("底部多余") || tl.contains("文字底部") ||
                (tl.contains("下面的") && (tl.contains("去掉") || tl.contains("删") || tl.contains("除") || tl.contains("不要"))) ||
                (tl.contains("底部的") && (tl.contains("去掉") || tl.contains("删") || tl.contains("除") || tl.contains("不要")))
            ) {
                stripBurrsAndRemnants = true
                summaryTags.add("清除边缘毛刺与下部残余")
            }

            if (tl.contains("横幅") || tl.contains("牛皮癣") || tl.contains("底部文字") || tl.contains("促销")) {
                if (tl.contains("保留横幅") || tl.contains("保留底部")) {
                    stripBottomBanner = false
                } else {
                    stripBottomBanner = true
                    summaryTags.add("剥离底部横幅")
                }
            }
            val isOnlyKeep = tl.contains("只保留") || tl.contains("仅保留") || tl.contains("只留") || tl.contains("仅留")
            if ((isOnlyKeep && (tl.contains("顶部文字") || tl.contains("上方文字") || tl.contains("主字标") || tl.contains("文字"))) ||
                tl.contains("去掉吉祥物") || tl.contains("去掉兔子")
            ) {
                keepUpperWordmarkOnly = true
                stripTopText = false
                dockBottom = false
                dockLeft = false
                dockRight = false
                summaryTags.add("仅保留上部主字标")
            } else if (tl.contains("顶部文字") || tl.contains("上方文字") || tl.contains("顶部标题")) {
                stripTopText = true
                summaryTags.add("清理顶部副标")
            }
            if (tl.contains("右下角") || (tl.contains("角标") && !tl.contains("左上") && !tl.contains("右上") && !tl.contains("左下"))) {
                cornerMask = cornerMask or (1 shl 3)
                summaryTags.add("剥离右下角标")
            }
            if (tl.contains("右上角")) {
                cornerMask = cornerMask or (1 shl 1)
                summaryTags.add("剥离右上角标")
            }
            if (tl.contains("左上角")) {
                cornerMask = cornerMask or (1 shl 0)
                summaryTags.add("剥离左上角标")
            }
            if (tl.contains("左下角")) {
                cornerMask = cornerMask or (1 shl 2)
                summaryTags.add("剥离左下角标")
            }
            if (tl.contains("外框") || tl.contains("边框") || tl.contains("白边") || tl.contains("描边")) {
                if (tl.contains("保留外框") || tl.contains("保留边框")) {
                    stripOuterRim = false
                    summaryTags.remove("净化外圈边线")
                } else {
                    stripOuterRim = true
                    summaryTags.add("净化外圈边线")
                }
            }
            if (tl.contains("保留完整背景") || tl.contains("保留原背景") || tl.contains("不抠图")) {
                keepFullPlate = true
                summaryTags.add("保留完整原图底板")
            } else if (tl.contains("去掉背景") || tl.contains("去除背景") || tl.contains("透明背景") || tl.contains("抠图") || tl.contains("抠出主体")) {
                keepFullPlate = false
                summaryTags.remove("保留完整原图底板")
            }

            PERCENT_REGEX.find(tl)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { pct ->
                if (pct in 45..115 && (tl.contains("安全区") || tl.contains("比例"))) {
                    explicitRatio = (pct / 100f).coerceIn(0.50f, 1.10f)
                    summaryTags.add("主体比例 ${pct}%")
                } else if (pct in 3..60 && (tl.contains("放大") || tl.contains("调大"))) {
                    scaleDelta += pct / 100f
                    summaryTags.add("放大 ${pct}%")
                } else if (pct in 3..50 && (tl.contains("缩小") || tl.contains("调小"))) {
                    scaleDelta -= pct / 100f
                    summaryTags.add("缩小 ${pct}%")
                } else if (pct in 45..115) {
                    explicitRatio = (pct / 100f).coerceIn(0.50f, 1.10f)
                    summaryTags.add("主体比例 ${pct}%")
                }
            }
            if ((tl.contains("放大") || tl.contains("调大") || tl.contains("大一点") || tl.contains("更大")) && !PERCENT_REGEX.containsMatchIn(tl)) {
                scaleDelta += 0.10f
                summaryTags.add("主体适度放大")
            }
            if ((tl.contains("缩小") || tl.contains("调小") || tl.contains("小一点") || tl.contains("留白更多")) && !PERCENT_REGEX.containsMatchIn(tl)) {
                scaleDelta -= 0.10f
                summaryTags.add("增加呼吸留白")
            }
            if (tl.contains("贴底") || tl.contains("底部对齐") || tl.contains("沉底")) {
                dockBottom = true
                dockLeft = false
                dockRight = false
                summaryTags.add("底部贴边对齐")
            }
            if (tl.contains("贴左") || tl.contains("靠左") || tl.contains("左对齐")) {
                dockLeft = true
                dockRight = false
                dockBottom = false
                summaryTags.add("左侧贴边对齐")
            }
            if (tl.contains("贴右") || tl.contains("靠右") || tl.contains("右对齐")) {
                dockRight = true
                dockLeft = false
                dockBottom = false
                summaryTags.add("右侧贴边对齐")
            }
            if (tl.contains("居中") || tl.contains("中心对齐")) {
                dockBottom = false
                dockLeft = false
                dockRight = false
                summaryTags.add("光学居中")
            }

            val mentionsBgAsSourceColor =
                tl.contains("用背景色") || tl.contains("用背景颜色") ||
                    tl.contains("用原背景色") || tl.contains("用原背景颜色") ||
                    tl.contains("换成背景色") || tl.contains("换成背景颜色") ||
                    tl.contains("改成背景色") || tl.contains("改成背景颜色") ||
                    tl.contains("使用背景色") || tl.contains("使用背景颜色") ||
                    tl.contains("用品牌色") || tl.contains("换成品牌色") ||
                    tl.contains("改成品牌色") || tl.contains("主体品牌色") ||
                    tl.contains("前景品牌色") || tl.contains("主体用主色")
            if (mentionsBgAsSourceColor) {
                tintFgWithBrandColor = true
                forcePureWhiteFg = false
                preserveOriginalColor = false
                summaryTags.add("主体着色为原背景品牌色")
            } else if (tl.contains("纯白前景") || tl.contains("纯白主体") || tl.contains("白色主体") || tl.contains("转纯白") || tl.contains("变白")) {
                forcePureWhiteFg = true
                preserveOriginalColor = false
                tintFgWithBrandColor = false
                summaryTags.add("纯白高对比前景")
            } else if (tl.contains("保留原色") || tl.contains("原始颜色") || tl.contains("保留品牌原色") || tl.contains("不改色")) {
                preserveOriginalColor = true
                forcePureWhiteFg = false
                tintFgWithBrandColor = false
                summaryTags.add("保留原始色彩")
            }

            HEX_COLOR_REGEX.find(turn)?.groupValues?.getOrNull(1)?.let { hex ->
                val c = Color.parseColor("#$hex")
                val bot = blendColor(c, Color.BLACK, 0.08f)
                customPlateColors = c to bot
                summaryTags.add("自定义底板 #$hex")
            }
            when {
                tl.contains("浅色底板") || tl.contains("白色底板") || tl.contains("白底") -> {
                    customPlateColors = Color.rgb(250, 251, 253) to Color.rgb(241, 244, 249)
                    summaryTags.add("柔和浅色底板")
                }
                tl.contains("深色底板") || tl.contains("黑色底板") || tl.contains("暗底板") || tl.contains("黑底") -> {
                    customPlateColors = Color.rgb(28, 30, 34) to Color.rgb(18, 19, 22)
                    summaryTags.add("深邃暗色底板")
                }
                tl.contains("蓝色底板") || tl.contains("蓝底") -> {
                    customPlateColors = Color.rgb(46, 124, 246) to Color.rgb(28, 96, 222)
                    summaryTags.add("品牌蓝渐变底板")
                }
                tl.contains("红色底板") || tl.contains("红底") -> {
                    customPlateColors = Color.rgb(240, 68, 68) to Color.rgb(210, 42, 48)
                    summaryTags.add("绯红渐变底板")
                }
                tl.contains("绿色底板") || tl.contains("绿底") -> {
                    customPlateColors = Color.rgb(34, 184, 112) to Color.rgb(20, 152, 90)
                    summaryTags.add("翠绿渐变底板")
                }
                tl.contains("橙色底板") || tl.contains("橙底") -> {
                    customPlateColors = Color.rgb(255, 138, 43) to Color.rgb(236, 98, 24)
                    summaryTags.add("活力橙渐变底板")
                }
                tl.contains("紫色底板") || tl.contains("紫底") -> {
                    customPlateColors = Color.rgb(132, 88, 245) to Color.rgb(102, 58, 218)
                    summaryTags.add("雅致紫渐变底板")
                }
            }

            if (tl.contains("单层") || tl.contains("单色") || tl.contains("一阶") || tl.contains("纯剪影") || tl.contains("高对比剪影")) {
                monetSingleTier = true
                monetThreeTier = false
                summaryTags.add("单层纯剪影量化")
            } else if (tl.contains("三层") || tl.contains("三阶")) {
                monetSingleTier = false
                monetThreeTier = true
                summaryTags.add("三层离散透明度")
            } else if (tl.contains("双层") || tl.contains("二阶") || tl.contains("多阶") || tl.contains("离散透明")) {
                monetSingleTier = false
                monetThreeTier = false
                summaryTags.add("双层离散透明度")
            }
            if (tl.contains("不镂空") || tl.contains("取消镂空") || tl.contains("取消反色") || tl.contains("不反色") || tl.contains("实心")) {
                monetInvertHollow = false
                summaryTags.remove("内部细节镂空反色")
            } else if (tl.contains("镂空") || tl.contains("反色") || tl.contains("反转")) {
                monetInvertHollow = true
                summaryTags.add("内部细节镂空反色")
            }
            if (tl.contains("加粗") || tl.contains("粗一点")) {
                strokeDeltaPx = (strokeDeltaPx + 2).coerceIn(-2, 4)
                summaryTags.add("加粗轮廓线条")
            } else if (tl.contains("变细") || tl.contains("细一点") || tl.contains("瘦身")) {
                strokeDeltaPx = (strokeDeltaPx - 1).coerceIn(-2, 4)
                summaryTags.add("精修细化轮廓")
            }
        }

        if (positiveTarget.isNotBlank()) {
            summaryTags.add("聚焦「$positiveTarget」")
        }
        val hasRemovalVerb = lower.contains("去掉") || lower.contains("去除") || lower.contains("删掉") ||
            lower.contains("删除") || lower.contains("清除") || lower.contains("抹掉") || lower.contains("不要")
        val effectivePos = positiveTarget.ifBlank {
            if (lower.contains("文字") && !stripBottomBanner && !stripTopText && !stripBurrsAndRemnants && !hasRemovalVerb) {
                "brand text wordmark logo 品牌文字标志"
            } else {
                "main central app icon symbol logo 核心图标主体图形"
            }
        }

        if (summaryTags.isEmpty()) {
            when (mode) {
                IconTargetMode.DARK -> summaryTags.add("端侧显著性分割与暗底明度适配")
                IconTargetMode.ART_PLUS -> summaryTags.add("端侧主体提取与品牌渐变底板重构")
                IconTargetMode.MONET -> summaryTags.add("端侧主体提取与离散透明度单色分层")
            }
        }

        return LocalRedrawIntent(
            positiveTarget = effectivePos,
            negativeTargets = negativeTargets.take(3),
            stripBottomBanner = stripBottomBanner,
            stripTopText = stripTopText,
            keepUpperWordmarkOnly = keepUpperWordmarkOnly,
            stripCornerMask = cornerMask,
            stripOuterRim = stripOuterRim,
            keepFullPlate = keepFullPlate,
            scaleDelta = scaleDelta.coerceIn(-0.32f, 0.38f),
            explicitRatio = explicitRatio,
            dockBottom = dockBottom,
            dockLeft = dockLeft,
            dockRight = dockRight,
            forcePureWhiteFg = forcePureWhiteFg,
            preserveOriginalColor = preserveOriginalColor,
            tintFgWithBrandColor = tintFgWithBrandColor,
            customPlateColors = customPlateColors,
            monetSingleTier = monetSingleTier,
            monetThreeTier = monetThreeTier,
            monetInvertHollow = monetInvertHollow,
            strokeDeltaPx = strokeDeltaPx,
            stripBurrsAndRemnants = stripBurrsAndRemnants,
            appliedSummaryTags = summaryTags.toList(),
        )
    }

    // =========================================================================
    // Scheme B: On-Device Multilingual CLIPSeg Inference + High-Res Composer
    // =========================================================================

    suspend fun chatRedrawLocal(
        context: Context,
        composer: UnifiedIconComposer,
        packageName: String,
        originalPreview: Bitmap?,
        targetMode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        currentAttachments: List<CloudChatAttachment> = emptyList(),
        styleConfig: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
    ): CloudRedrawResult = withContext(Dispatchers.Default) {
        val state = inspectState(context)
        require(state.isReady) { "本地 AI 拓展尚未下载，请先前往「本地 AI 拓展」页面下载" }

        val intent = parseLocalIntent(history, userInstruction, targetMode)

        // 1. Extract high-resolution icon source (preferring current or most recent historical uploaded image)
        val activeImageAtt = currentAttachments.lastOrNull { it.isImage && it.hasBinaryPayload() }
            ?: history.asReversed().firstNotNullOfOrNull { turn ->
                turn.attachments.lastOrNull { it.isImage && it.hasBinaryPayload() }
            }
        val attachedBmp = activeImageAtt?.let { att ->
            runCatching {
                val pf = att.payloadFile
                if (pf != null && pf.isFile && pf.length() > 0L) {
                    SafeBitmaps.decodeFile(pf, maxEdge = 1536)
                } else {
                    att.resolveRawBytes()?.let { SafeBitmaps.decodeByteArray(it, maxEdge = 1536) }
                }
            }.getOrNull()
        }

        val rawLayers = if (attachedBmp == null) {
            withContext(Dispatchers.IO) { PureIconScanner.extractRawLayers(context, packageName) }
        } else {
            null
        }

        var ownedPlate: Bitmap? = null
        try {
            val baseRatio = when (targetMode) {
                IconTargetMode.DARK -> styleConfig.darkSafeRatio
                IconTargetMode.ART_PLUS -> styleConfig.artSafeRatio
                IconTargetMode.MONET -> styleConfig.monetSafeRatio
            }
            val effectiveRatio = (intent.explicitRatio ?: (baseRatio + intent.scaleDelta)).coerceIn(0.50f, 1.10f)
            val effectiveStyle = when (targetMode) {
                IconTargetMode.DARK -> styleConfig.copy(
                    darkSafeRatio = effectiveRatio,
                    tintPureWhiteForegroundWithBrand = when {
                        intent.tintFgWithBrandColor -> true
                        intent.forcePureWhiteFg || intent.preserveOriginalColor -> false
                        else -> styleConfig.tintPureWhiteForegroundWithBrand
                    },
                )
                IconTargetMode.ART_PLUS -> styleConfig.copy(artSafeRatio = effectiveRatio)
                IconTargetMode.MONET -> styleConfig.copy(monetSafeRatio = effectiveRatio)
            }

            // Source 342x342 plate for CLIPSeg 352x352 semantic conditioning
            val srcPlate342: Bitmap = when {
                attachedBmp != null -> Bitmap.createScaledBitmap(attachedBmp, 342, 342, true)
                rawLayers?.full432 != null -> Bitmap.createBitmap(rawLayers.full432, 45, 45, 342, 342)
                rawLayers?.legacy432 != null -> Bitmap.createScaledBitmap(rawLayers.legacy432, 342, 342, true)
                rawLayers?.preview240 != null -> Bitmap.createScaledBitmap(rawLayers.preview240, 342, 342, true)
                originalPreview != null && !originalPreview.isRecycled -> Bitmap.createScaledBitmap(originalPreview, 342, 342, true)
                else -> Bitmap.createBitmap(342, 342, Bitmap.Config.ARGB_8888)
            }

            // Run Multilingual CLIPSeg (Positive - 0.72 * Negative differential probability map)
            if (srcPlate342 !== originalPreview && srcPlate342 !== attachedBmp &&
                srcPlate342 !== rawLayers?.legacy432 && srcPlate342 !== rawLayers?.preview240) {
                ownedPlate = srcPlate342
            }
            val clipProb342 = extensionMutex.withLock {
                coroutineContext.ensureActive()
                predictClipSegDifferential342(
                    context = context,
                    plate342 = srcPlate342,
                    positivePrompt = intent.positiveTarget,
                    negativePrompts = intent.negativeTargets,
                )
            }
            coroutineContext.ensureActive()

            // Prepare baseline deterministic high-res icon layers via UnifiedIconComposer
            val baselinePrepared = if (rawLayers != null) {
                composer.prepareLayers(rawLayers, targetMode = targetMode)
            } else {
                val syntheticPreview = Bitmap.createScaledBitmap(srcPlate342, 240, 240, true)
                val synthLayers = RawIconLayers(
                    fg432 = null,
                    bg432 = null,
                    full432 = null,
                    legacy432 = Bitmap.createScaledBitmap(srcPlate342, 432, 432, true),
                    preview240 = syntheticPreview,
                )
                try {
                    composer.prepareLayers(synthLayers, targetMode = targetMode)
                } finally {
                    synthLayers.legacy432?.recycle()
                    syntheticPreview.recycle()
                }
            }

            try {
                // Fuse Engine v4.0 baseline crisp foreground & discrete Monet mask with CLIPSeg semantic mask + Scheme A spatial/color/tonal rules
                val refinedFg704 = buildRefinedForeground704(
                    srcPlate342 = srcPlate342,
                    baseFg342 = baselinePrepared.fgRgba342,
                    baseMono432 = baselinePrepared.monoAlpha432,
                    clipProb342 = clipProb342,
                    plateTopColor = baselinePrepared.plateTopColor,
                    plateBotColor = baselinePrepared.plateBotColor,
                    brandColor = baselinePrepared.brandColorOrNull,
                    intent = intent,
                    targetMode = targetMode,
                    tintPureWhiteWithBrand = effectiveStyle.tintPureWhiteForegroundWithBrand,
                )

                val customArtBg704: Bitmap? = if (targetMode == IconTargetMode.ART_PLUS) {
                    val (topC, botC) = intent.customPlateColors
                        ?: if (intent.tintFgWithBrandColor) {
                            Color.rgb(250, 251, 253) to Color.rgb(241, 244, 249)
                        } else {
                            baselinePrepared.plateTopColor to baselinePrepared.plateBotColor
                        }
                    buildGradientPlate(topC, botC, 704, 704)
                } else {
                    null
                }

                val updatedBundle = composer.composeFromCloudRedraw(
                    aiBitmap = refinedFg704,
                    alreadyTransparentForeground = true,
                    targetMode = targetMode,
                    baseBundle = null,
                    config = effectiveStyle,
                    artBgBitmap = customArtBg704,
                    includeLargeTiles = includeLargeTiles,
                )

                val summaryNote = "已通过本地分割模型与几何算法完成处理：${intent.appliedSummaryTags.joinToString(" · ")}"
                CloudRedrawResult(
                    bundle = updatedBundle,
                    rawBitmap = refinedFg704,
                    transparentForeground = true,
                    replyText = summaryNote,
                    rawModelOutput = summaryNote,
                    artBgBitmap = customArtBg704,
                )
            } finally {
                baselinePrepared.recycle(includePlates = true)
            }
        } finally {
            ownedPlate?.recycle()
            attachedBmp?.let { if (!it.isRecycled) it.recycle() }
            rawLayers?.recycleAll()
        }
    }

    private fun buildRefinedForeground704(
        srcPlate342: Bitmap,
        baseFg342: Bitmap,
        baseMono432: FloatArray,
        clipProb342: FloatArray,
        plateTopColor: Int,
        plateBotColor: Int,
        brandColor: Int?,
        intent: LocalRedrawIntent,
        targetMode: IconTargetMode,
        tintPureWhiteWithBrand: Boolean = true,
    ): Bitmap {
        val vp = 342
        val n = vp * vp
        val srcPx = IntArray(n)
        val baseFgPx = IntArray(n)
        srcPlate342.getPixels(srcPx, 0, vp, 0, 0, vp, vp)
        baseFg342.getPixels(baseFgPx, 0, vp, 0, 0, vp, vp)

        val outAlpha = FloatArray(n)
        val outRgb = IntArray(n)

        if (intent.keepFullPlate) {
            for (i in 0 until n) {
                val c = srcPx[i]
                outAlpha[i] = ((c ushr 24) and 0xFF).toFloat()
                outRgb[i] = c and 0x00FFFFFF
            }
        } else {
            // Compute CLIPSeg dynamic statistics & 3%..97% plausible-subset guard
            var maxProb = 0f
            for (v in clipProb342) if (v > maxProb) maxProb = v
            val hasExplicitSemanticFilter = (intent.negativeTargets.isNotEmpty() ||
                !intent.positiveTarget.contains("核心图标主体图形")) && !intent.keepUpperWordmarkOnly
            var origActive = 0
            var clipKeptActive = 0
            if (hasExplicitSemanticFilter && maxProb > 0.15f) {
                for (i in 0 until n) {
                    if (((baseFgPx[i] ushr 24) and 0xFF) >= 24) {
                        origActive++
                        if ((clipProb342[i] / maxProb) >= 0.38f) clipKeptActive++
                    }
                }
            }
            val applyClipGate = hasExplicitSemanticFilter && maxProb > 0.15f && origActive > 60 &&
                clipKeptActive in max(20, (origActive * 0.03f).toInt())..(origActive * 0.97f).toInt()

            for (i in 0 until n) {
                val baseC = baseFgPx[i]
                val baseA = ((baseC ushr 24) and 0xFF).toFloat()
                val prob = if (maxProb > 0.08f) (clipProb342[i] / maxProb).coerceIn(0f, 1f) else 1f

                var a = if (applyClipGate) {
                    // Smooth Hermite gating onto Engine v4.0 crisp silhouette contours
                    val w = ((prob - 0.30f) / 0.22f).coerceIn(0f, 1f)
                    val gate = w * w * (3f - 2f * w)
                    if (baseA > 8f) {
                        baseA * gate
                    } else if (prob > 0.72f) {
                        val sc = srcPx[i]
                        val distTop = colorDist(sc, plateTopColor)
                        val distBot = colorDist(sc, plateBotColor)
                        if (min(distTop, distBot) > 32f) {
                            ((prob - 0.66f) / 0.22f).coerceIn(0f, 1f) * 255f
                        } else {
                            0f
                        }
                    } else {
                        0f
                    }
                } else {
                    if (baseA > 4f) baseA else 0f
                }

                val y = i / vp
                val x = i % vp
                if (intent.stripBottomBanner && y >= (vp * 0.72f).toInt()) a = 0f
                if (intent.stripTopText && y <= (vp * 0.20f).toInt()) a = 0f
                if ((intent.stripCornerMask and 1) != 0 && (x + y) <= 148) a = 0f
                if ((intent.stripCornerMask and 2) != 0 && ((vp - 1 - x) + y) <= 148) a = 0f
                if ((intent.stripCornerMask and 4) != 0 && (x + (vp - 1 - y)) <= 148) a = 0f
                if ((intent.stripCornerMask and 8) != 0 && ((vp - 1 - x) + (vp - 1 - y)) <= 148) a = 0f
                if (intent.stripOuterRim && (x < 14 || x >= vp - 14 || y < 14 || y >= vp - 14)) a = 0f

                outAlpha[i] = a.coerceIn(0f, 255f)
                outRgb[i] = (if (baseA > 8f) baseC else srcPx[i]) and 0x00FFFFFF
            }

            // Deterministic row-density valley isolator for "只保留顶部文字 / 去掉吉祥物"
            if (intent.keepUpperWordmarkOnly) {
                val rowCnt = IntArray(vp)
                var minActY = vp; var maxActY = -1
                for (y in 0 until vp) {
                    var rc = 0
                    for (x in 0 until vp) {
                        if (outAlpha[y * vp + x] >= 96f) {
                            rc++
                            if (y < minActY) minActY = y
                            if (y > maxActY) maxActY = y
                        }
                    }
                    rowCnt[y] = rc
                }
                if (maxActY > minActY + 40) {
                    var peakRow = 0
                    val upperLim = min(vp - 1, minActY + ((maxActY - minActY) * 0.52f).toInt())
                    for (y in minActY..upperLim) if (rowCnt[y] > peakRow) peakRow = rowCnt[y]
                    var cutY = -1
                    var seenPeak = false
                    val searchEnd = (minActY + ((maxActY - minActY) * 0.68f).toInt()).coerceAtMost(vp - 2)
                    for (y in minActY..searchEnd) {
                        if (rowCnt[y] >= max(24, (peakRow * 0.35f).toInt())) seenPeak = true
                        else if (seenPeak && rowCnt[y] <= max(4, (peakRow * 0.12f).toInt()) && rowCnt[y + 1] <= max(4, (peakRow * 0.12f).toInt())) {
                            cutY = y; break
                        }
                    }
                    if (cutY < 0 && peakRow >= 36) {
                        val vStart = (minActY + ((maxActY - minActY) * 0.22f).toInt()).coerceAtMost(vp - 2)
                        val vEnd = (minActY + ((maxActY - minActY) * 0.62f).toInt()).coerceAtMost(vp - 2)
                        var minValley = Int.MAX_VALUE; var bestVy = -1
                        for (y in vStart..vEnd) {
                            val sm = (rowCnt[y - 1] + 2 * rowCnt[y] + rowCnt[y + 1]) / 4
                            if (sm < minValley) { minValley = sm; bestVy = y }
                        }
                        if (bestVy > 0 && minValley <= (peakRow * 0.50f).toInt()) cutY = bestVy
                    }
                    if (cutY in (minActY + 16) until (maxActY - 12)) {
                        for (y in cutY until vp) {
                            val fade = if (y == cutY) 0.35f else 0f
                            for (x in 0 until vp) outAlpha[y * vp + x] *= fade
                        }
                    }
                }
            }

            if (intent.stripBurrsAndRemnants) {
                pruneDetachedLowerRemnantsAndBurrs(outAlpha, vp)
            }

            // Fallback to pure baseline if aggressive negative prompt emptied the canvas
            val nonZeroCount = outAlpha.count { it >= 24f }
            if (nonZeroCount < 60) {
                for (i in 0 until n) {
                    val baseC = baseFgPx[i]
                    outAlpha[i] = ((baseC ushr 24) and 0xFF).toFloat()
                    outRgb[i] = baseC and 0x00FFFFFF
                }
            }
        }

        // Optional morphological stroke weight adjustment (加粗 / 变细)
        val morphedAlpha = when {
            intent.strokeDeltaPx > 0 -> morphRadiusAlpha(outAlpha, vp, vp, intent.strokeDeltaPx, dilate = true)
            intent.strokeDeltaPx < 0 -> morphRadiusAlpha(outAlpha, vp, vp, -intent.strokeDeltaPx, dilate = false)
            else -> outAlpha
        }

        // Mode-specific deterministic tonal / color synthesis at 342x342
        val finalPx342 = IntArray(n)
        when (targetMode) {
            IconTargetMode.MONET -> {
                for (i in 0 until n) {
                    val a = morphedAlpha[i]
                    if (a < 4f) continue
                    val y = i / vp; val x = i % vp
                    val sil = (a / 255f).coerceIn(0f, 1f)
                    val baseM = if (baseMono432.size == 432 * 432) baseMono432[(45 + y) * 432 + (45 + x)] else a
                    val normBase = (baseM / max(0.10f, (((baseFgPx[i] ushr 24) and 0xFF) / 255f).coerceAtLeast(sil))).coerceIn(0f, 255f)
                    val outTone = when {
                        intent.monetInvertHollow -> {
                            val inv = if (normBase > 200f) 0f else (255f - normBase * 0.65f).coerceIn(115f, 255f)
                            inv * sil
                        }
                        intent.monetSingleTier -> 255f * sil
                        intent.monetThreeTier -> {
                            val rgb = outRgb[i]
                            val l = 0.299f * ((rgb shr 16) and 0xFF) + 0.587f * ((rgb shr 8) and 0xFF) + 0.114f * (rgb and 0xFF)
                            val t3 = when {
                                l >= 205f -> 255f
                                l >= 135f -> 182f
                                else -> 112f
                            }
                            t3 * sil
                        }
                        else -> max(baseM * sil, if (normBase >= 42f) normBase * sil else 0f)
                    }
                    val outA = outTone.roundToInt().coerceIn(0, 255)
                    if (outA > 0) {
                        finalPx342[i] = Color.argb(outA, 0, 0, 0)
                    }
                }
                if (finalPx342.count { ((it ushr 24) and 0xFF) >= 24 } < 24) {
                    for (i in 0 until n) {
                        val fallbackA = morphedAlpha[i].roundToInt().coerceIn(0, 255)
                        if (fallbackA > 0) {
                            finalPx342[i] = Color.argb(fallbackA, 0, 0, 0)
                        }
                    }
                }
            }

            IconTargetMode.DARK -> {
                var actY0 = vp
                var actY1 = 0
                var opCnt = 0
                var whiteLikeCnt = 0
                var darkFeatCnt = 0
                for (i in 0 until n) {
                    val a = morphedAlpha[i]
                    if (a >= 12f) {
                        val y = i / vp
                        if (y < actY0) actY0 = y
                        if (y > actY1) actY1 = y
                    }
                    if (a >= 180f) {
                        opCnt++
                        val ok = ColorMath.argbToOklch((0xFF shl 24) or outRgb[i])
                        if (ok.l >= 0.85 && ok.c < 0.055) whiteLikeCnt++
                        else if (ok.l < 0.48 && ok.c < 0.08) darkFeatCnt++
                    }
                }
                val resolvedBrand = brandColor
                    ?: plateTopColor.takeIf { ColorMath.argbToOklch(it).c >= 0.04 }
                    ?: plateBotColor.takeIf { ColorMath.argbToOklch(it).c >= 0.04 }
                val autoBrandTintWhite = tintPureWhiteWithBrand &&
                    !intent.forcePureWhiteFg &&
                    !intent.preserveOriginalColor &&
                    resolvedBrand != null &&
                    opCnt >= 30 &&
                    whiteLikeCnt >= opCnt * 0.80f &&
                    darkFeatCnt <= opCnt * 0.02f
                val useBrandGradient = intent.tintFgWithBrandColor || autoBrandTintWhite
                val (topBrand, botBrand) = ColorMath.harmonizeBrandForDarkBg(resolvedBrand ?: plateTopColor)
                val ySpan = max(1, actY1 - actY0).toFloat()

                for (i in 0 until n) {
                    val a = morphedAlpha[i].roundToInt().coerceIn(0, 255)
                    if (a == 0) continue
                    if (useBrandGradient) {
                        val t = (((i / vp) - actY0).toFloat() / ySpan).coerceIn(0f, 1f)
                        val c = blendColor(topBrand, botBrand, t)
                        finalPx342[i] = (a shl 24) or (c and 0x00FFFFFF)
                    } else if (intent.forcePureWhiteFg) {
                        finalPx342[i] = Color.argb(a, 246, 248, 252)
                    } else if (intent.preserveOriginalColor) {
                        val rgb = outRgb[i]
                        finalPx342[i] = (a shl 24) or rgb
                    } else {
                        val origArgb = (a shl 24) or outRgb[i]
                        val ok = ColorMath.argbToOklch(origArgb)
                        finalPx342[i] = if (ok.l < 0.36 && ok.c < 0.06) {
                            // Lift near-black strokes cleanly so they never vanish on #151515 dark plate
                            val liftColor = resolvedBrand?.let { ColorMath.harmonizeBrandForDarkBg(it).first } ?: Color.rgb(238, 242, 248)
                            (a shl 24) or (liftColor and 0x00FFFFFF)
                        } else {
                            ColorMath.harmonizeMultiColorPixel(origArgb, boostDimChromatic = true)
                        }
                    }
                }
            }

            IconTargetMode.ART_PLUS -> {
                var actY0 = vp
                var actY1 = 0
                if (intent.tintFgWithBrandColor) {
                    for (i in 0 until n) {
                        if (morphedAlpha[i] >= 12f) {
                            val y = i / vp
                            if (y < actY0) actY0 = y
                            if (y > actY1) actY1 = y
                        }
                    }
                }
                val artBrandTop = brandColor ?: plateTopColor
                val artBrandBot = if (brandColor != null) blendColor(brandColor, Color.BLACK, 0.08f) else plateBotColor
                val ySpan = max(1, actY1 - actY0).toFloat()

                for (i in 0 until n) {
                    val a = morphedAlpha[i].roundToInt().coerceIn(0, 255)
                    if (a == 0) continue
                    if (intent.tintFgWithBrandColor) {
                        val t = (((i / vp) - actY0).toFloat() / ySpan).coerceIn(0f, 1f)
                        val c = blendColor(artBrandTop, artBrandBot, t)
                        finalPx342[i] = (a shl 24) or (c and 0x00FFFFFF)
                    } else if (intent.forcePureWhiteFg) {
                        finalPx342[i] = Color.argb(a, 255, 255, 255)
                    } else {
                        finalPx342[i] = (a shl 24) or outRgb[i]
                    }
                }
            }
        }

        // Crop bounding box & place onto 704x704 master canvas (centered or bottom-docked per intent)
        val fg342 = Bitmap.createBitmap(finalPx342, vp, vp, Bitmap.Config.ARGB_8888)
        var minX = vp; var maxX = -1; var minY = vp; var maxY = -1
        for (i in 0 until n) {
            if (((finalPx342[i] ushr 24) and 0xFF) >= 16) {
                val x = i % vp; val y = i / vp
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < minX || maxY < minY) return Bitmap.createScaledBitmap(fg342, 704, 704, true).also { if (it !== fg342) fg342.recycle() }

        val out704 = Bitmap.createBitmap(704, 704, Bitmap.Config.ARGB_8888)
        if (intent.keepFullPlate) {
            UnifiedIconComposer.drawLanczos2Premultiplied(fg342, out704, 0f, 0f, 704f, 704f, clampEdge = true)
            fg342.recycle()
            return out704
        }

        val cw = (maxX - minX + 1).coerceAtLeast(1)
        val ch = (maxY - minY + 1).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(fg342, minX, minY, cw, ch)
        if (cropped !== fg342) fg342.recycle()

        val targetSpan = if (targetMode == IconTargetMode.MONET) 468f else 450f
        val sc = targetSpan / max(cw, ch).toFloat()
        val dw = (cw * sc).coerceAtLeast(1f)
        val dh = (ch * sc).coerceAtLeast(1f)
        val dstLeft = when {
            intent.dockLeft -> 0f
            intent.dockRight -> 704f - dw
            else -> (704f - dw) * 0.5f
        }
        val dstTop = if (intent.dockBottom) 704f - dh else (704f - dh) * 0.5f
        val clampSide = intent.dockLeft || intent.dockRight || intent.dockBottom
        UnifiedIconComposer.drawLanczos2Premultiplied(cropped, out704, dstLeft, dstTop, dw, dh, clampEdge = clampSide)
        cropped.recycle()
        return out704
    }

    private fun morphRadiusAlpha(src: FloatArray, w: Int, h: Int, radius: Int, dilate: Boolean): FloatArray {
        if (radius <= 0) return src
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val ro = y * w
            for (x in 0 until w) {
                var best = if (dilate) 0f else 255f
                val x0 = (x - radius).coerceAtLeast(0)
                val x1 = (x + radius).coerceAtMost(w - 1)
                for (kx in x0..x1) {
                    val v = src[ro + kx]
                    if (dilate) {
                        if (v > best) best = v
                    } else {
                        if (v < best) best = v
                    }
                }
                tmp[ro + x] = best
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var best = if (dilate) 0f else 255f
                val y0 = (y - radius).coerceAtLeast(0)
                val y1 = (y + radius).coerceAtMost(h - 1)
                for (ky in y0..y1) {
                    val v = tmp[ky * w + x]
                    if (dilate) {
                        if (v > best) best = v
                    } else {
                        if (v < best) best = v
                    }
                }
                out[y * w + x] = best
            }
        }
        return out
    }

    private fun buildGradientPlate(topColor: Int, botColor: Int, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                topColor or 0xFF000000.toInt(),
                botColor or 0xFF000000.toInt(),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        Canvas(out).drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return out
    }

    private fun blendColor(c1: Int, c2: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val r = (Color.red(c1) * (1f - t) + Color.red(c2) * t).roundToInt().coerceIn(0, 255)
        val g = (Color.green(c1) * (1f - t) + Color.green(c2) * t).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * (1f - t) + Color.blue(c2) * t).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun colorDist(c1: Int, c2: Int): Float {
        val dr = (Color.red(c1) - Color.red(c2)).toFloat()
        val dg = (Color.green(c1) - Color.green(c2)).toFloat()
        val db = (Color.blue(c1) - Color.blue(c2)).toFloat()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    // =========================================================================
    // ONNX Runtime Session & CLIPSeg 352x352 Conditional Execution
    // =========================================================================

    private fun ensureRuntimeLoaded(context: Context): Triple<OrtEnvironment, Pair<OrtSession, OrtSession>, ClipBpeTokenizer> {
        val existingEnv = ortEnv
        val existingText = textSession
        val existingVis = visionSession
        val existingTok = tokenizer
        if (existingEnv != null && existingText != null && existingVis != null && existingTok != null) {
            return Triple(existingEnv, existingText to existingVis, existingTok)
        }

        val dir = extensionDir(context)
        val vocabFile = File(dir, "vocab.json")
        val mergesFile = File(dir, "merges.txt")
        val textModelFile = File(dir, "text_model_quantized.onnx")
        val visModelFile = File(dir, "vision_decoder_quantized.onnx")

        val loadedTok = ClipBpeTokenizer.load(vocabFile, mergesFile)
        val env = OrtEnvironment.getEnvironment()
        // Standard ARM64 NEON CPU EP (never XNNPACK on Oryon / Snapdragon 8 Elite)
        val (tSess, vSess) = OrtSession.SessionOptions().use { opts ->
            opts.setIntraOpNumThreads(4)
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            val text = env.createSession(textModelFile.absolutePath, opts)
            try {
                text to env.createSession(visModelFile.absolutePath, opts)
            } catch (error: Throwable) {
                text.close()
                throw error
            }
        }

        ortEnv = env
        textSession = tSess
        visionSession = vSess
        tokenizer = loadedTok
        return Triple(env, tSess to vSess, loadedTok)
    }

    private fun predictClipSegDifferential342(
        context: Context,
        plate342: Bitmap,
        positivePrompt: String,
        negativePrompts: List<String>,
    ): FloatArray {
        val (env, sessions, tok) = ensureRuntimeLoaded(context)
        val (tSess, vSess) = sessions

        val modelSz = 352
        val plane = modelSz * modelSz
        // Composite transparent corners over neutral light gray before ImageNet normalization
        val rgb352 = Bitmap.createBitmap(modelSz, modelSz, Bitmap.Config.ARGB_8888)
        Canvas(rgb352).apply {
            drawColor(Color.rgb(245, 246, 248))
            val scaled = Bitmap.createScaledBitmap(plate342, modelSz, modelSz, true)
            drawBitmap(scaled, 0f, 0f, null)
            if (scaled !== plate342) scaled.recycle()
        }
        val px = IntArray(plane)
        rgb352.getPixels(px, 0, modelSz, 0, 0, modelSz, modelSz)
        rgb352.recycle()

        val pixelBuf = FloatBuffer.allocate(3 * plane)
        for (i in 0 until plane) {
            val c = px[i]
            val r = ((c shr 16) and 0xFF) / 255.0f
            val g = ((c shr 8) and 0xFF) / 255.0f
            val b = (c and 0xFF) / 255.0f
            pixelBuf.put(i, (r - 0.485f) / 0.229f)
            pixelBuf.put(plane + i, (g - 0.456f) / 0.224f)
            pixelBuf.put(2 * plane + i, (b - 0.406f) / 0.225f)
        }
        pixelBuf.rewind()

        fun encodePromptCond(prompt: String): FloatArray {
            val (ids, mask) = tok.encode(prompt, maxLength = 128)
            val idName = tSess.inputNames.firstOrNull { it.contains("id", ignoreCase = true) } ?: tSess.inputNames.first()
            val maskName = tSess.inputNames.firstOrNull { it.contains("mask", ignoreCase = true) }
            val idType = (tSess.inputInfo[idName]?.info as? TensorInfo)?.type ?: OnnxJavaType.INT64
            val seqShape = longArrayOf(1L, ids.size.toLong())

            val idTensor = if (idType == OnnxJavaType.INT32) {
                OnnxTensor.createTensor(env, IntBuffer.wrap(ids), seqShape)
            } else {
                OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(ids.size) { ids[it].toLong() }), seqShape)
            }
            val maskTensor = maskName?.let { mName ->
                val mType = (tSess.inputInfo[mName]?.info as? TensorInfo)?.type ?: OnnxJavaType.INT64
                if (mType == OnnxJavaType.INT32) {
                    OnnxTensor.createTensor(env, IntBuffer.wrap(mask), seqShape)
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(mask.size) { mask[it].toLong() }), seqShape)
                }
            }

            try {
                val inputs = LinkedHashMap<String, OnnxTensor>().apply {
                    put(idName, idTensor)
                    if (maskName != null && maskTensor != null) put(maskName, maskTensor)
                }
                tSess.run(inputs).use { res ->
                    val outTensor = res.get(0) as OnnxTensor
                    val fb = outTensor.floatBuffer
                    fb.rewind()
                    val cond = FloatArray(fb.remaining())
                    fb.get(cond)
                    return cond
                }
            } finally {
                idTensor.close()
                maskTensor?.close()
            }
        }

        val pixName = vSess.inputNames.firstOrNull { it.contains("pixel", ignoreCase = true) } ?: vSess.inputNames.first()
        val condName = vSess.inputNames.firstOrNull { it.contains("cond", ignoreCase = true) }
            ?: vSess.inputNames.last()

        return OnnxTensor.createTensor(env, pixelBuf, longArrayOf(1L, 3L, modelSz.toLong(), modelSz.toLong())).use { pixTensor ->
            fun runVisionProb352(cond: FloatArray): FloatArray {
                OnnxTensor.createTensor(env, FloatBuffer.wrap(cond), longArrayOf(1L, cond.size.toLong())).use { condTensor ->
                    vSess.run(mapOf(pixName to pixTensor, condName to condTensor)).use { res ->
                        val outTensor = res.get(0) as OnnxTensor
                        val fb = outTensor.floatBuffer
                        fb.rewind()
                        val probs = FloatArray(plane)
                        fb.get(probs, 0, min(plane, fb.remaining()))
                        for (idx in 0 until plane) {
                            val x = probs[idx].coerceIn(-20f, 20f)
                            probs[idx] = 1.0f / (1.0f + exp(-x))
                        }
                        return probs
                    }
                }
            }

            val posMap352 = runVisionProb352(encodePromptCond(positivePrompt))
            if (negativePrompts.isNotEmpty()) {
                for (neg in negativePrompts) {
                    val negMap352 = runVisionProb352(encodePromptCond(neg))
                    for (i in 0 until plane) {
                        posMap352[i] = (posMap352[i] - 0.72f * negMap352[i]).coerceIn(0f, 1f)
                    }
                }
            }

            // Bilinear resample 352x352 -> 342x342
            val target = 342
            val out = FloatArray(target * target)
            val scale = (modelSz - 1).toFloat() / (target - 1).toFloat()
            for (y in 0 until target) {
                val sy = y * scale
                val y0 = sy.toInt().coerceIn(0, modelSz - 1)
                val y1 = min(modelSz - 1, y0 + 1)
                val wy = sy - y0
                for (x in 0 until target) {
                    val sx = x * scale
                    val x0 = sx.toInt().coerceIn(0, modelSz - 1)
                    val x1 = min(modelSz - 1, x0 + 1)
                    val wx = sx - x0
                    val top = posMap352[y0 * modelSz + x0] * (1f - wx) + posMap352[y0 * modelSz + x1] * wx
                    val bot = posMap352[y1 * modelSz + x0] * (1f - wx) + posMap352[y1 * modelSz + x1] * wx
                    out[y * target + x] = top * (1f - wy) + bot * wy
                }
            }
            out
        }
    }

    // =========================================================================
    // Pure Kotlin Multilingual CLIP Byte-Level BPE Tokenizer
    // =========================================================================

    private class ClipBpeTokenizer private constructor(
        private val vocab: Map<String, Int>,
        private val bpeRanks: Map<Pair<String, String>, Int>,
    ) {
        companion object {
            private const val BOS_ID = 49406
            private const val EOS_ID = 49407
            private val TOKEN_REGEX = Regex("""'s|'t|'re|'ve|'m|'ll|'d|\p{L}+|\p{N}|[^\s\p{L}\p{N}]+""")
            private val WHITESPACE_REGEX = Regex("""\s+""")

            private val BYTE_ENCODER: CharArray by lazy {
                val bs = ArrayList<Int>(256)
                for (b in '!'.code..'~'.code) bs.add(b)
                for (b in 0xA1..0xAC) bs.add(b)
                for (b in 0xAE..0xFF) bs.add(b)
                val cs = ArrayList<Int>(bs)
                var extra = 0
                for (b in 0..255) {
                    if (!bs.contains(b)) {
                        bs.add(b)
                        cs.add(256 + extra)
                        extra++
                    }
                }
                val table = CharArray(256)
                for (i in 0 until 256) {
                    table[bs[i]] = cs[i].toChar()
                }
                table
            }

            fun load(vocabFile: File, mergesFile: File): ClipBpeTokenizer {
                val vocabJson = JSONObject(vocabFile.readText(Charsets.UTF_8))
                val vocabMap = HashMap<String, Int>(vocabJson.length() * 4 / 3 + 16)
                val keys = vocabJson.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    vocabMap[k] = vocabJson.optInt(k, EOS_ID)
                }

                val ranks = HashMap<Pair<String, String>, Int>(65536)
                var rankIdx = 0
                mergesFile.useLines(Charsets.UTF_8) { lines ->
                    for (rawLine in lines) {
                        val line = rawLine.trim()
                        if (line.isEmpty() || line.startsWith("#version")) continue
                        val sp = line.indexOf(' ')
                        if (sp <= 0 || sp >= line.length - 1) continue
                        val first = line.substring(0, sp)
                        val second = line.substring(sp + 1)
                        ranks[first to second] = rankIdx++
                    }
                }
                return ClipBpeTokenizer(vocabMap, ranks)
            }
        }

        fun encode(rawText: String, maxLength: Int = 128): Pair<IntArray, IntArray> {
            val nfc = Normalizer.normalize(rawText, Normalizer.Form.NFC)
            val normalized = WHITESPACE_REGEX.replace(nfc, " ").trim().lowercase()
            val tokenIds = ArrayList<Int>(maxLength)
            tokenIds.add(BOS_ID)

            if (normalized.isNotEmpty()) {
                for (match in TOKEN_REGEX.findAll(normalized)) {
                    val piece = match.value
                    if (piece.isEmpty()) continue
                    val utf8 = piece.toByteArray(Charsets.UTF_8)
                    if (utf8.isEmpty()) continue
                    val mapped = Array(utf8.size) { idx ->
                        val ch = BYTE_ENCODER[utf8[idx].toInt() and 0xFF].toString()
                        if (idx == utf8.lastIndex) "$ch</w>" else ch
                    }
                    for (sub in applyBpe(mapped)) {
                        if (tokenIds.size >= maxLength - 1) break
                        tokenIds.add(vocab[sub] ?: EOS_ID)
                    }
                    if (tokenIds.size >= maxLength - 1) break
                }
            }
            tokenIds.add(EOS_ID)

            val validCount = tokenIds.size.coerceAtMost(maxLength)
            val ids = IntArray(maxLength) { idx -> if (idx < validCount) tokenIds[idx] else EOS_ID }
            val mask = IntArray(maxLength) { idx -> if (idx < validCount) 1 else 0 }
            return ids to mask
        }

        private fun applyBpe(initialWord: Array<String>): List<String> {
            if (initialWord.size <= 1) return initialWord.toList()
            var word = initialWord.toList()
            while (word.size > 1) {
                var bestRank = Int.MAX_VALUE
                var bestPair: Pair<String, String>? = null
                for (i in 0 until word.size - 1) {
                    val p = word[i] to word[i + 1]
                    val r = bpeRanks[p]
                    if (r != null && r < bestRank) {
                        bestRank = r
                        bestPair = p
                    }
                }
                val (first, second) = bestPair ?: break
                val next = ArrayList<String>(word.size)
                var i = 0
                while (i < word.size) {
                    if (i < word.size - 1 && word[i] == first && word[i + 1] == second) {
                        next.add(first + second)
                        i += 2
                    } else {
                        next.add(word[i])
                        i += 1
                    }
                }
                word = next
            }
            return word
        }
    }

    private fun pruneDetachedLowerRemnantsAndBurrs(alpha: FloatArray, vp: Int) {
        val n = vp * vp
        val visited = BooleanArray(n)
        val queue = IntArray(n)
        data class Comp(
            val pixels: IntArray,
            val minY: Int,
            val maxY: Int,
            val spanH: Int,
            val cy: Float,
        )
        val comps = ArrayList<Comp>()
        for (i in 0 until n) {
            if (visited[i] || alpha[i] < 20f) continue
            visited[i] = true
            var head = 0
            var tail = 0
            queue[tail++] = i
            var minY = vp
            var maxY = 0
            var sumY = 0L
            while (head < tail) {
                val cur = queue[head++]
                val cy = cur / vp
                val cx = cur % vp
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy
                sumY += cy
                for (dy in -1..1) {
                    val ny = cy + dy
                    if (ny !in 0 until vp) continue
                    val rowOff = ny * vp
                    for (dx in -1..1) {
                        val nx = cx + dx
                        if (nx !in 0 until vp) continue
                        val ni = rowOff + nx
                        if (!visited[ni] && alpha[ni] >= 20f) {
                            visited[ni] = true
                            queue[tail++] = ni
                        }
                    }
                }
            }
            val pts = queue.copyOfRange(0, tail)
            comps.add(
                Comp(
                    pixels = pts,
                    minY = minY,
                    maxY = maxY,
                    spanH = maxY - minY + 1,
                    cy = sumY.toFloat() / tail.toFloat(),
                ),
            )
        }
        if (comps.size <= 1) return
        val largestArea = comps.maxOf { it.pixels.size }
        val mainComps = comps.filter { it.pixels.size >= (largestArea * 0.22f).toInt().coerceAtLeast(80) }
        val mainMaxY = mainComps.maxOfOrNull { it.maxY } ?: return
        val mainCy = mainComps.map { it.cy }.average().toFloat()
        for (c in comps) {
            val area = c.pixels.size
            val isTinyBurr = area <= 42 || (area < (largestArea * 0.04f).toInt() && c.spanH <= 8)
            val isLowerRemnant = area < (largestArea * 0.20f).toInt() &&
                (c.minY >= mainMaxY - 6 || (c.cy > mainCy + 28f && c.spanH <= 38))
            if (isTinyBurr || isLowerRemnant) {
                for (idx in c.pixels) {
                    val y = idx / vp
                    val x = idx % vp
                    for (dy in -1..1) {
                        val ny = y + dy
                        if (ny !in 0 until vp) continue
                        for (dx in -1..1) {
                            val nx = x + dx
                            if (nx !in 0 until vp) continue
                            val ni = ny * vp + nx
                            if (dx == 0 && dy == 0) alpha[ni] = 0f
                            else if (alpha[ni] < 96f) alpha[ni] = 0f
                        }
                    }
                }
            }
        }
    }
}
