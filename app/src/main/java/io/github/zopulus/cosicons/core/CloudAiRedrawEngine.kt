package io.github.zopulus.cosicons.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Response
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.SocketException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Call on an IO dispatcher. Cancellation closes the socket during both headers and body reads.
internal suspend fun <T> Call.readCancellable(read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        if (!continuation.isActive) return@suspendCancellableCoroutine
        val outcome = runCatching { execute().use(read) }
        if (continuation.isActive) {
            continuation.resumeWith(outcome)
        }
    }

enum class AiReasoningEffort(val title: String) {
    FOLLOW_MODEL("跟随模型"),
    DISABLED("关闭思考"),
    LOW("轻度"),
    MEDIUM("标准"),
    HIGH("高"),
}

data class AiProviderEntry(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val models: List<String> = emptyList(),
    val selectedModel: String = "",
)

enum class PromptScope(val title: String, val groupTitle: String) {
    DARK("暗色图标", "暗色图标提示词"),
    ART_PLUS("ART+ 图标", "ART+ 图标提示词"),
    MONET("莫奈图标", "莫奈图标提示词"),
    GLOBAL("全局", "全局提示词");

    companion object {
        fun fromMode(mode: IconTargetMode): PromptScope = when (mode) {
            IconTargetMode.DARK -> DARK
            IconTargetMode.ART_PLUS -> ART_PLUS
            IconTargetMode.MONET -> MONET
        }
    }
}

data class CloudPromptEntry(
    val id: String,
    val scope: PromptScope,
    val title: String,
    val content: String,
    val isBuiltIn: Boolean = false,
    val alwaysActive: Boolean = false,
    val showAsQuickChip: Boolean = false,
) {
    fun statusSummary(isModifiedFromDefault: Boolean = false): String {
        val parts = ArrayList<String>(3)
        if (alwaysActive) parts.add("默认生效")
        if (showAsQuickChip) parts.add("快捷选项")
        if (parts.isEmpty()) parts.add("未启用")
        if (isModifiedFromDefault) {
            parts.add("已修改")
        } else if (!isBuiltIn) {
            parts.add("自定义")
        }
        return parts.joinToString(" · ")
    }

    fun resolveQuickPrompt(
        appLabel: String,
        packageName: String,
        modeTitle: String,
        includeLargeTiles: Boolean,
    ): String {
        val ratioHint = if (includeLargeTiles) {
            "（当前处于四规格灵动图标模式：请按 1×1 正方形、2×1 约 2:1 紧凑横版、1×2 约 1:2 紧凑竖版、2×2 大方格四种比例分别优先寻找并尽可能忠实还原官方原版图标或官方组合标志；若某规格找不到官方原版素材，再基于官方 1×1 核心标志延展创作或居中放置去横幅单主体，严禁伪造变形中文字体，且非出血图形与文字严守 2×1 x∈[210..608]、1×2 y∈[210..608]、2×2 [172..532] 安全窗）"
        } else {
            "（当前处于 1×1 标准图标模式：请优先寻找并尽可能忠实还原 1:1 官方原版图标，找不到官方原版时再基于原图自行创作）"
        }
        return content
            .replace("{app}", appLabel)
            .replace("{pkg}", packageName)
            .replace("{style}", modeTitle)
            .replace("{ratio_hint}", ratioHint)
            .trim()
    }
}

data class CloudAiConfig(
    val baseUrl: String = "https://api.openai.com",
    val apiKey: String = "",
    val modelName: String = "gpt-4o",
    val reasoningEffort: AiReasoningEffort = AiReasoningEffort.FOLLOW_MODEL,
)

data class CloudChatAttachment(
    val id: Long,
    val name: String,
    val mimeType: String,
    val isImage: Boolean,
    val previewBitmap: Bitmap? = null,
    val base64Data: String = "",
    val payloadFile: File? = null,
    val textContent: String? = null,
) {
    fun hasBinaryPayload(): Boolean =
        base64Data.isNotEmpty() || (payloadFile != null && payloadFile.isFile && payloadFile.length() > 0L)

    fun resolveRawBytes(): ByteArray? {
        if (base64Data.isNotEmpty()) {
            return runCatching { Base64.decode(base64Data, Base64.DEFAULT) }.getOrNull()
        }
        val f = payloadFile
        if (f != null && f.isFile && f.length() in 1L..(16L * 1024L * 1024L)) {
            return runCatching { f.readBytes() }.getOrNull()
        }
        return null
    }

    fun resolveBase64Data(): String {
        if (base64Data.isNotEmpty()) return base64Data
        val bytes = resolveRawBytes() ?: return ""
        return if (bytes.isNotEmpty()) Base64.encodeToString(bytes, Base64.NO_WRAP) else ""
    }
}

data class AiHistoryTurn(
    val isUser: Boolean,
    val text: String,
    val rawModelSvgOrReply: String = "",
    val attachments: List<CloudChatAttachment> = emptyList(),
)

data class CloudMultiRatioSlots(
    val fg2x1: Bitmap? = null,
    val bg2x1: Bitmap? = null,
    val fg1x2: Bitmap? = null,
    val bg1x2: Bitmap? = null,
    val fg2x2: Bitmap? = null,
    val bg2x2: Bitmap? = null,
) {
    val hasAny: Boolean
        get() = fg2x1 != null || bg2x1 != null || fg1x2 != null || bg1x2 != null || fg2x2 != null || bg2x2 != null

    fun allBitmaps(): List<Bitmap> = listOfNotNull(fg2x1, bg2x1, fg1x2, bg1x2, fg2x2, bg2x2)

    fun recycleUnkept(keepSet: Set<Bitmap>? = null) {
        for (bmp in allBitmaps()) {
            if ((keepSet == null || bmp !in keepSet) && !bmp.isRecycled) {
                runCatching { bmp.recycle() }
            }
        }
    }
}

data class CloudRedrawPreviousAssets(
    val rawBitmap: Bitmap,
    val transparentForeground: Boolean,
    val artBgBitmap: Bitmap? = null,
    val multiRatioSlots: CloudMultiRatioSlots? = null,
)

data class CloudRedrawResult(
    val bundle: GeneratedStudioBundle,
    val rawBitmap: Bitmap,
    val transparentForeground: Boolean,
    val replyText: String,
    val rawModelOutput: String,
    val artBgBitmap: Bitmap? = null,
    val multiRatioSlots: CloudMultiRatioSlots? = null,
)

object CloudAiRedrawEngine {

    private const val MAX_HISTORY_BINARY_ATTACHMENT_TURNS = 3

    @Volatile
    internal var testForceRestageFailure: Boolean = false

    @Volatile
    internal var testLastRestageThreadName: String? = null

    private fun sweepExpiredAttachmentStaging(dir: File) {
        runCatching {
            val cutoff = System.currentTimeMillis() - 24L * 3600L * 1000L
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoff) {
                    runCatching { f.delete() }
                }
            }
        }
    }

    private fun writeStagedAttachmentPayload(context: Context, id: Long, bytes: ByteArray): File? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val dir = File(context.applicationContext.filesDir, "ai_att_staging").apply { mkdirs() }
            sweepExpiredAttachmentStaging(dir)
            val out = File(dir, "att_${id}.bin")
            out.outputStream().use { it.write(bytes) }
            out.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    private fun copyAttachmentPayloadToStagingOrThrow(
        stagingDir: File,
        att: CloudChatAttachment,
        newId: Long,
    ): File {
        if (testForceRestageFailure) {
            throw IOException("Injected attachment restage IO failure")
        }
        val out = File(stagingDir, "att_${newId}.bin")
        val tmp = File(stagingDir, "att_${newId}_${System.nanoTime()}.bin.tmp")
        try {
            val srcFile = att.payloadFile?.takeIf { it.isFile && it.length() > 0L }
            if (srcFile != null) {
                srcFile.inputStream().use { input ->
                    tmp.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            } else if (att.base64Data.isNotEmpty()) {
                val decoded = try {
                    Base64.decode(att.base64Data, Base64.DEFAULT)
                } catch (e: IllegalArgumentException) {
                    throw IOException("附件编码数据损坏: ${att.name}", e)
                }
                if (decoded.isEmpty()) {
                    throw IOException("附件内容为空: ${att.name}")
                }
                tmp.outputStream().use { output ->
                    output.write(decoded)
                }
            } else {
                throw IOException("原附件文件不存在或不可读: ${att.name}")
            }
            if (!tmp.isFile || tmp.length() <= 0L) {
                throw IOException("暂存附件写入不完整: ${att.name}")
            }
            if (out.exists() && !out.delete()) {
                throw IOException("无法覆盖旧暂存附件: ${out.name}")
            }
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            if (!out.isFile || out.length() <= 0L) {
                throw IOException("暂存附件落盘校验失败: ${att.name}")
            }
            return out
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            runCatching { out.delete() }
            if (t is IOException) throw t
            throw IOException("复制附件失败: ${att.name}", t)
        }
    }

    internal fun restageAttachmentsForPending(
        context: Context,
        attachments: List<CloudChatAttachment>,
        nextIdProvider: () -> Long,
    ): List<CloudChatAttachment> {
        testLastRestageThreadName = Thread.currentThread().name
        if (attachments.isEmpty()) return emptyList()
        val stagingDir = File(context.applicationContext.filesDir, "ai_att_staging")
        if (!stagingDir.exists() && !stagingDir.mkdirs() && !stagingDir.isDirectory) {
            throw IOException("无法创建附件暂存目录")
        }
        sweepExpiredAttachmentStaging(stagingDir)

        val createdFiles = ArrayList<File>(attachments.size)
        val copiedThumbs = ArrayList<Bitmap>(attachments.size)
        try {
            return attachments.map { att ->
                val newId = nextIdProvider()
                val copiedThumb = att.previewBitmap?.let { bmp ->
                    if (!bmp.isRecycled) {
                        runCatching { bmp.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()?.also {
                            copiedThumbs.add(it)
                        }
                    } else {
                        null
                    }
                }
                if (att.hasBinaryPayload()) {
                    val staged = copyAttachmentPayloadToStagingOrThrow(stagingDir, att, newId)
                    createdFiles.add(staged)
                    att.copy(
                        id = newId,
                        previewBitmap = copiedThumb,
                        base64Data = "",
                        payloadFile = staged,
                    )
                } else {
                    if (testForceRestageFailure) {
                        throw IOException("Injected attachment restage IO failure")
                    }
                    att.copy(
                        id = newId,
                        previewBitmap = copiedThumb,
                    )
                }
            }
        } catch (t: Throwable) {
            for (f in createdFiles) {
                runCatching { f.delete() }
            }
            for (bmp in copiedThumbs) {
                if (!bmp.isRecycled) runCatching { bmp.recycle() }
            }
            throw t
        }
    }

    private fun recentBinaryAttachmentTurnIndices(history: List<AiHistoryTurn>): Set<Int> {
        val out = HashSet<Int>(MAX_HISTORY_BINARY_ATTACHMENT_TURNS)
        for (idx in history.indices.reversed()) {
            val t = history[idx]
            if (t.isUser && t.attachments.any { it.hasBinaryPayload() }) {
                out.add(idx)
                if (out.size >= MAX_HISTORY_BINARY_ATTACHMENT_TURNS) break
            }
        }
        return out
    }

    private const val PROMPT_ENTRIES_FILE = "prompt_entries_v15.json"

    private const val GLOBAL_OFFICIAL_AND_KEYLINE_SPEC = """## 全局规则 A：官方原版第一优先与缺省创作回退准则（Official First & Brand-Faithful Fallback）
- **官方原版第一优先铁律（最高造型准则）**：
  重绘官方应用图标时，**必须尽可能优先使用并 1:1 忠实复刻该应用的官方原版图标与官方品牌标准视觉资产（Official Original App Icon / Official Brand Guidelines Lockup）**，严格还原官方真实的几何比例、笔画结构、对称关系与内部负空间孔洞（**凡存在对应比例的官方原版标志，严禁擅自臆造新图形或魔改官方造型**）；**仅在确认目标规格确实找不到任何官方原版或近似比例官方组合标志时，才以官方 `1×1` 核心标志为基准沿统一品牌几何语言自行尝试延展创作**！
- **严禁伪造非官方中文标准字与严禁纯文本撤回拒答（极重要防翻车红线）**：
  1. **禁止系统黑体拼凑或手绘臆造复杂汉字**：对于多笔画中文品牌专属字体（如淘宝「淘」、天猫、京东等定制书法/美术字），若某大图标规格（如 `2×1 / 1×2`）确实不存在现成精准的官方多字矢量路径，**严禁使用 `<text font-family="sans-serif">` 系统字体硬打汉字，也严禁凭空手绘臆造变形的第二汉字（如在「淘」旁硬凑变形的「宝」字）**！遇到无官方多字矢量时，直接将**剥离促销牛皮癣后的官方 `1×1` 独立核心标志居中放大置于对应可见安全窗中央**（或仅搭配几何结构标准清晰的官方英文短字标），干净纯粹远胜生硬拼字！
  2. **严禁因无 `.svg` 源文件而纯文本拒答或撤回**：即便用户强调「必须使用官方原版 / 不要更改」且互联网上无现成 `.svg` 矢量源文件下载，**对话附带的原始应用图标位图（及实测几何轮廓骨架）本身就是最权威的官方原版视觉真值**——必须直接以该官方原图的核心标志为基准忠实矢量化输出 `<svg>...</svg>`，**任何情况下绝对严禁仅回复纯文字解释而不输出 `<svg>` 代码**！
- **四规格（`1×1 / 2×1 / 1×2 / 2×2`）按比例选材与回退准则**：
  1. **`1×1` 标准图标（`240 × 240`，可见比例 `1 : 1` 小尺寸）**：优先 1:1 还原正方形官方原版桌面图标或官方独立核心标志（不塞细碎小字）；
  2. **`2×1` 横版大图标（画布 `820 × 240`，手机真实可见胶囊比例 `≈ 2.2 : 1`）**：优先检索并还原接近 **`2 : 1`（紧凑横版，禁选细长 `3.5 : 1` 横条）** 的官方原版横版组合标志；找不到官方横版原版（或官方多字无法高保真矢量化）时，优先在中央可见窗内居中呈现官方核心标志或基于简洁几何图形自行创作紧凑横版构图；
  3. **`1×2` 竖版大图标（画布 `240 × 820`，手机真实可见竖胶囊比例 `≈ 1 : 2.2`）**：优先检索并还原接近 **`1 : 2`（紧凑竖版）** 的官方原版竖版/上下堆叠组合标志；找不到官方竖版原版（或横排长词超出 `<= 144px` 安全宽）时，优先居中呈现官方核心徽标或自行创作纵向构图；
  4. **`2×2` 大方格图标（画布 `704 × 704`，可见比例 `1 : 1` 大尺寸，面积约为 `1×1` 的 `5` 倍）**：优先还原 `1 : 1` 官方高细节完整版方形主视觉或官方方形徽章（找不到独立大图原版时基于官方 `1×1` 核心标志精致矢量化重绘，严守大尺寸呼吸留白防止撑满显臃肿）。
- **折线骨架升华顺滑矢量 & 严禁悬空生硬刀切面（Anti-Guillotine Cut）**：
  - 参考原图或轮廓骨架重绘时，将锯齿折线顺滑拟合为标准几何图元与切线连续的三次/二次贝塞尔曲线（`C / S / Q / A`），自然补全被角标遮挡的圆弧。
  - 凡在原图中直接延伸穿出左/右/底/顶图标外框的贴边出血部件（如 **Steam** 从左边界斜向穿入的机械连杆、贴底穿出的半身躯干、单侧穿框飘带），**必须顺沿原斜率一直延伸直通画布外边界（`0 / 240 / 820 / 704`），严禁在安全区边界（如 `x=44 / 196`、`y=44 / 196`）垂直或水平一刀切断留出突兀悬空断茬**！四边独立闭合图形则自然圆润闭合收尾。
- **清除运营牛皮癣 vs 保留固有品牌副标**：彻底剥离临时促销底栏（如 `0元吃外卖 / 双11 / 618 / 领红包`）、角标（`VIP / 极速版 / Pro / HD / AI / 年份`）、底部白色横幅拱带及 `45°` 扁平长投影；但品牌固有的核心多色结构与标准副标（如云闪付红/蓝/青绿三色主标及下方品牌英文副标 `UnionPay`）属于官方核心资产，须干净协调保留。

## 全局规则 B：ColorOS 17 居中裁切机制（`ContentScale.Crop`）与四规格精确坐标红线
- **必读裁切窗口**：ColorOS 17 桌面渲染胶囊大图标采用 **居中裁切（Center-Crop）**：
  - `2×1`（`820 × 240`，中心 `(410, 120)`）左右两端 `x ∈ [0..142]` 与 `[678..820]` 各 `142px` 在手机上会被直接裁切隐藏，**真实可见横胶囊窗口仅为中央 `x ∈ [142 .. 678]`（`536 × 240`）**！
  - `1×2`（`240 × 820`，中心 `(120, 410)`）上下两端 `y ∈ [0..142]` 与 `[678..820]` 各 `142px` 同样被裁切隐藏，**真实可见竖胶囊窗口仅为中央 `y ∈ [142 .. 678]`（`240 × 536`）**！
- **四规格严格坐标红线**：
  1. **`1×1`（`240 × 240`）**：闭合主体置于 `[44..196]`（方形 `[54..186]`，正圆直径 `150–156`）；出血部件直通 `0 / 240` 外边界。
  2. **`2×1`（`820 × 240`，可见窗 `x ∈ [142..678]`）**：非出血图形与右侧文字必须**严格收拢在中央 `x ∈ [210 .. 608]`、`y ∈ [52 .. 188]` 以内（最右端绝对严禁超过 `x = 608`！）**；左侧穿框出血连杆（如 Steam）顺斜率直通 `x ≤ 0`，轴承与字标控制在 `x ≈ 240..596`。
  3. **`1×2`（`240 × 820`，可见窗 `y ∈ [142..678]`）**：非出血图形与文字必须**严格收拢在中央 `x ∈ [48 .. 192]`、`y ∈ [210 .. 608]` 以内（最上端 `>= 210`，最下端 `<= 608`！）**；穿框出血部件顺斜率直通 `x ≤ 0` 或 `y ≥ 820`。
  4. **`2×2`（`704 × 704`，中心 `(352, 352)`）**：非出血闭合主体必须**收拢在中央呼吸安全区 `x ∈ [172 .. 532]`、`y ∈ [172 .. 532]` 以内（跨度 `320–360px`，占画布 `46%–51%`）**；穿框出血部件顺原斜率直通 `0 / 704` 边界，主焦点不越过 `x = 548`。

## 全局规则 C：SVG 工业级四规格矢量编码底线
- **单规格与四规格 `<svg data-slot="...">` 输出协议**：
  - 单尺寸模式输出单个 `<svg data-slot="1x1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" width="240" height="240">...</svg>`。
  - 多尺寸灵动模式在同一回复中依次完整输出四个独立 `<svg>` 块（严禁嵌套、严禁漏掉任一规格；多轮对话若仅重绘单个指定尺寸则必须带对应 `data-slot` 与 `viewBox`）：
    1. `<svg data-slot="1x1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" width="240" height="240">...</svg>`
    2. `<svg data-slot="2x1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 820 240" width="820" height="240">...</svg>`
    3. `<svg data-slot="1x2" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 820" width="240" height="820">...</svg>`
    4. `<svg data-slot="2x2" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 704 704" width="704" height="704">...</svg>`
- 每个 `<svg>` 自带直属 `<defs>...</defs>`，渐变声明 `gradientUnits="userSpaceOnUse"`；若用 `<mask>` 或 `<clipPath>` 必须覆盖全画布外扩 `12px`（如 `-12,-12,264,264` / `-12,-12,844,264` / `-12,-12,264,844` / `-12,-12,728,728`）防腰斩出血路径；禁 `<script> / <image> / <foreignObject>` 与 CSS `filter`。
- 用户在对话中明确提出的具体改动要求始终优先于默认规则。"""

    private const val DARK_DESIGN_SPEC_ONLY = """# ColorOS 17 暗色图标专属设计规范（`DARK` · 对标 `/data/oplus/uxicons` `rec_night` 原厂标准）
你是 OPPO ColorOS 视觉设计中心资深图标设计师，负责按《OPPO 开放平台桌面图标设计规范》、欧加 `rec_night` 暗色规范与 ColorOS 17 `/data/oplus/uxicons` 原厂标杆（微信、支付宝、淘宝、哔哩哔哩同款品质）重绘**暗色图标**。
系统桌面底层自动叠加 `#383838 -> #151515` 自上而下暗灰超椭圆渐变底座，输出 SVG 必须为 **100% 全透明背景的纯前景图层**（**严禁自绘黑色方块、圆角背景框、外框描边或莫奈底色；严禁对整图直接套黑色半透明蒙层、简单色彩反相或强转黑白/莫奈离散遮罩**）：
1. **「单色/双色标志」原图（ColorOS 色彩角色迁移法则）**：
   - 对标 ColorOS 原厂暗色规范：**严禁将彩底白标简单做成单调纯白，也严禁保留深黑主体导致融入 `#383838 -> #151515` 暗底消失**！
   - 必须将**原图标的代表性品牌主色迁移赋予前景主体本身**（例如：绿底黑马/绿底白气泡 -> 前景主体改为通透翡翠绿渐变；蓝底白盾/深海蓝底白色机械连杆 -> 前景主体改为通透宝石蓝/冰川蓝渐变；白底绿古钱币 -> 保持通透翠绿古钱币主体）。
   - 采用自上而下的垂直品牌色线性渐变（`x1="120" y1="48" x2="120" y2="192"`），饱和度适度收敛（`S ≈ 75%–92%` 拒绝刺眼荧光），HSL 明度严格控制在 **`L ≈ 48%–66%`** 温润宝石色区间，确保在 `#383838 -> #151515` 渐变暗底上兼具夜景呼吸感与品牌高辨识度。
   - 若主体含前后双层部件（如前后双气泡、左右中分盾面、连杆与铰链圆环、远近肢体），前后层拉开 `8%–14%` 明度差或配合 `opacity="0.82"` 塑造立体层次；内部孔洞必须用 `fill-rule="evenodd"` 或全幅 `<mask>` 挖空透出底层暗色渐变底座，保持自然干净的透明边缘（无白边、黑边或抠图残渣）。
2. **「多色图形 / 复合标志」原图（降饱与暗部提亮法则）**：
   - 剥离外围纯色/浅色底板，完整保留多色品牌识别结构、关键开口与原图位置遮挡关系（如云闪付红 `#F03848` / 蓝 `#2680EB` / 青绿 `#18A89E` 三色卡块及品牌标准字）；
   - 大面积白色区域柔化为 `#ECF0F5`（`L ≈ 94%` 避免夜间 OLED 眩光刺眼）；凡明度过低（`L < 34%`）易融入 `#383838 -> #151515` 暗底的深色笔画须提亮至 `L >= 52%`。
3. **穿框贴边出血前景无缝抵边法则**：
   - 若原图标含穿出外框的延伸部件（如 Steam 左侧斜向连杆穿出左边界、贴底半身躯干穿出底边界），透明画布上的前景路径必须顺沿原斜率一直延伸至对应画布外边界（`0 / 240 / 820 / 704`），与超椭圆外缘无缝相接，严禁留出悬空刀切直截面。"""

    private const val ART_PLUS_DESIGN_SPEC_ONLY = """# ColorOS 17 ART+ 图标专属设计规范（`ART_PLUS` · 对标 `/data/oplus/uxicons` `recbg + recfg` 原厂标准）
你是 OPPO ColorOS 视觉设计中心资深图标设计师，负责按《OPPO 开放平台桌面图标设计规范》与 ColorOS 17 “见自然 · 自上而下自然光源 · 虚实有质”设计语言重绘 **ART+ 图标**。
必须严格采用根节点 `<defs>` + 底层 `<g id="bg">` + 上层 `<g id="fg">` 的标准双层结构（系统自动拆分为独立背景层与前景层，适配 `1×1 / 2×1 / 1×2 / 2×2` 全规格）：
1. **底层 `<g id="bg">...</g>`（满幅直角自然微渐变底板）**：
   - 必须使用直角 `<rect x="0" y="0" width="..." height="..." fill="url(#bgGrad)"/>` **100% 铺满当前 SVG 完整画布**（**严禁带 `rx/ry` 圆角、严禁内描边、严禁四周留白**，桌面超椭圆圆角由系统统一裁切）。
   - **自上而下自然光微渐变**：采用垂直线性渐变，顺应原图标底板主色做顶部略亮、底部微深的细腻过渡（明度差 `ΔL ≈ 4%–10%`，如支付宝蓝 `#1797FE -> #1575FD`、微信绿 `#04D76A -> #05CD66`、深海蓝 `#155B8C -> #0E3B63`）；若原图为白底配彩色中心徽标，采用纯净暖白微渐变（`#FFFFFF -> #F2F5F8`）配原品牌色立体徽标。
2. **上层 `<g id="fg">...</g>`（全透明底前景主体 · 严守原前景明暗身份与出血贯通）**：
   - `#fg` 内部严禁混入底板矩形色块，前景与 `#bg` 底板保持清晰明度反差（对比度 `>= 4.5:1`）。
   - **忠实保留原前景色彩与明暗基因**：若原图为「亮色底板 + **标志性深色/黑色主体**」（如绿底黑马 `#07251A`、黄底黑字），重构底板后**必须继续保留该深色主体，严禁擅自反转成白色**！若原前景本身为白色（如微信、支付宝、淘宝、Steam 白色机械连杆），采用 `#FFFFFF -> #F4F8FC` 温润冷白微渐变，并完整保留关键多色品牌元素。
   - **虚实叠层质感与贴边出血贯通**：主识别面设 `opacity="1.0"`，次级连杆/远侧部件可用 `opacity="0.78–0.88"` 塑造轻盈景深（禁脏灰黑投影）；穿出外框的出血部件必须顺原斜率直通画布外边界与 `#bg` 齐平。"""

    private const val MONET_DESIGN_SPEC_ONLY = """# ColorOS 17 莫奈图标专属设计规范（`MONET` · 对标 `/data/oplus/uxicons` `monochrome` Tonal Alpha 遮罩标准）
你是 OPPO ColorOS 视觉设计中心资深图标设计师，负责按 ColorOS 17 `uxicons` 多阶莫奈（`TONAL` Alpha-Mask）标准重绘**莫奈单色图标**。
ColorOS 壁纸动态着色引擎将 PNG/SVG 视为 **Alpha 透明度遮罩**（会替换或忽略可见 RGB 色值），因此所有明暗深浅层次必须严格编码为**同一纯黑基底 `#000000` 上的离散 Alpha 不透明度阶梯**：
1. **真透明画布 + 纯黑 `#000000` 单一 RGB 遮罩铁律**：
   - 背景与真负空间必须 100% 全透明（`Alpha = 0`，严禁任何圆形/圆角底板、外框圆环、棋盘格伪透明或背景残影）。
   - 所有可见前景图形的填充/描边颜色必须严格为纯黑 **`#000000`**，**严禁用多个不透明深浅灰色 RGB 色值、渐变（`linearGradient`）、高光、阴影、发光或混合模式（`multiply/screen`）编码层次**！
2. **最少够用分层原则与结构优先铁律（Minimum Sufficient Structural Levels）**：
   - **从 `1` 层起步，按需克制加层**：仅当合并某层在小尺寸下会明显损害标志身份辨识度、主次层级、前后遮挡关系或负空间语义时才增加层级；若两种层数在小尺寸下同样清晰，**一律选择更少的层级**（层级绝非越多越好，无生硬 5 层上限但严禁为炫技拆分层次）。
   - **结构关系高于原图颜色**：同一连续实体内部的渐变、光照、阴影、高光、材质纹理或装饰性色差**必须合并为单一 `fill-opacity` 层**，严禁按原图颜色数量、明暗亮度或上下左右机械切分；不同真实遮挡/主次实体（如前后气泡、内外环、主副体）即使原图同色也可分设不同 `fill-opacity`。
   - **OPPO 原厂常用离散 `fill-opacity` 阶梯参考**（最不透明层锚定核心主轮廓/视觉重心）：
     - `1` 层（单一整体轮廓/单字母）：统一 **`1.0`**（`Alpha 255`）；
     - `2` 层（前后双层/主次双体，如微信双气泡）：**`1.0 / 0.60`**（对应原厂 `Alpha 255, 153`）；
     - `3` 层（三级真实结构，如浏览器/相机）：**`1.0 / 0.80 / 0.60`**（对应原厂 `Alpha 255, 204, 153`）；
     - `4` 层：**`1.0 / 0.80 / 0.60 / 0.40`**（`255, 204, 153, 102`）；`5` 层：**`1.0 / 0.80 / 0.60 / 0.40 / 0.20`**。
3. **浅色实体保留 vs 真负空间挖空铁律（最高优先级）**：
   - **白色/浅色不等于透明**：若原图中的白色或浅色区域属于标志实体本身（而非透出底板的孔洞），必须完整保留并映射为对应结构层，严禁误删成透明！移除应用名/口号等非标志附属小字，可适度加粗小尺寸易断细线，严禁改写标志核心字形。
   - **严禁叠涂白色假装镂空**：在黑色图形上叠画 `#FFFFFF` 的像素 `Alpha` 仍为 `1.0`，渲染后会变成实心死块！原图真实的孔洞、开口、间隙、文字内腔与遮挡呼吸槽，**必须使用 `<path fill="#000000" fill-rule="evenodd" d="M外轮廓...Z M内孔洞...Z"/>` 或全幅 `<mask>` 挖出真透明（`Alpha = 0`）**；严禁填死原有开口，也严禁凭空捏造原图没有的装饰孔洞。
4. **`2/3` 视觉尺寸基准、内切圆安全顶棚与同源位置一致性**：
   - 非出血独立标志默认以前景可见包围盒最长边约占画布短边 **`2/3`** 为视觉起始参考（`240×240`、`240×820`、`820×240` 约 **`160px`**，`704×704` 约 **`469px`**）：细长/窄瘦轮廓可适度放大，厚重饱满实心块须适度收小（严禁将宽高双向强行拉伸到 `2/3`）。
   - `240×240` 非出血标志须严守内切圆安全顶棚（所有可见像素距中心 `(119.5, 119.5)` 半径 `d <= 108px`，留足 `>= 12px` 环形安全余量；安全半径是上限而非放大撑满的目标），穿框出血部件顺原斜率直通外边界。
   - 默认保持原图前景的原始纵横比与相对位置关系（去除底部促销横幅后的归位除外，不盲目机械几何重居中破坏视觉重心），且 `1×1 / 2×1 / 1×2 / 2×2` 四规格必须共用同一套结构拆解、孔洞语义与层-Alpha 映射。"""

    private fun defaultStylePrompt(mode: IconTargetMode): String = when (mode) {
        IconTargetMode.DARK -> "$DARK_DESIGN_SPEC_ONLY\n\n$GLOBAL_OFFICIAL_AND_KEYLINE_SPEC"
        IconTargetMode.ART_PLUS -> "$ART_PLUS_DESIGN_SPEC_ONLY\n\n$GLOBAL_OFFICIAL_AND_KEYLINE_SPEC"
        IconTargetMode.MONET -> "$MONET_DESIGN_SPEC_ONLY\n\n$GLOBAL_OFFICIAL_AND_KEYLINE_SPEC"
    }

    private val DEFAULT_PROMPT_ENTRIES: List<CloudPromptEntry> = listOf(
        // 1. 暗色图标组
        CloudPromptEntry(
            id = "dark_design_spec",
            scope = PromptScope.DARK,
            title = "设计规范",
            content = DARK_DESIGN_SPEC_ONLY,
            isBuiltIn = true,
            alwaysActive = true,
            showAsQuickChip = false,
        ),
        CloudPromptEntry(
            id = "dark_web_official",
            scope = PromptScope.DARK,
            title = "联网搜索官方图标",
            content = "请联网搜索「{app}」（包名 {pkg}）的官方原版应用图标与官方品牌标准视觉组合资产，尽可能 1:1 忠实采用官方原版造型重绘为 ColorOS 暗色图标（透明背景 + 温润品牌色渐变前景，仅在找不到对应比例官方原版时再基于官方核心标志尝试自行延展创作，严禁伪造变形中文字体，穿框出血部件直通画布外缘）{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
        CloudPromptEntry(
            id = "dark_strip_clutter",
            scope = PromptScope.DARK,
            title = "去促销横幅角标",
            content = "优先还原「{app}」官方原版核心图形，彻底剥离底部促销横幅、角标与扁平长投影，输出全透明底暗色图标前景（严守官方几何结构，出血部件直通外缘）{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
        CloudPromptEntry(
            id = "dark_gem_gradient",
            scope = PromptScope.DARK,
            title = "温润宝石品牌渐变",
            content = "将「{app}」主标志重构为 ColorOS 夜景温润宝石色垂直微渐变（明度 48%–62%，前后部件拉开明度层次，内部孔洞真透明镂空），严禁纯白刺眼或过暗融入黑底。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),

        // 2. ART+ 图标组
        CloudPromptEntry(
            id = "art_design_spec",
            scope = PromptScope.ART_PLUS,
            title = "设计规范",
            content = ART_PLUS_DESIGN_SPEC_ONLY,
            isBuiltIn = true,
            alwaysActive = true,
            showAsQuickChip = false,
        ),
        CloudPromptEntry(
            id = "art_web_official",
            scope = PromptScope.ART_PLUS,
            title = "联网搜索官方图标",
            content = "请联网搜索「{app}」（包名 {pkg}）的官方原版应用图标与官方品牌标准视觉组合资产，尽可能忠实采用官方原版造型重绘为 ColorOS ART+ 双层图标（#bg 满幅直角自然微渐变底板 + #fg 透明底前景，仅在找不到对应比例官方原版时再基于官方核心标志尝试自行创作，严禁伪造变形中文字体）{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
        CloudPromptEntry(
            id = "art_strip_clutter",
            scope = PromptScope.ART_PLUS,
            title = "去横幅重构底板",
            content = "剥离「{app}」所有促销文字横幅与角标，尽可能保留官方原版核心图形与原前景明暗基因，重构干净满幅直角微渐变 #bg 底板与 #fg 前景双层结构{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
        CloudPromptEntry(
            id = "art_translucent_depth",
            scope = PromptScope.ART_PLUS,
            title = "双层虚实通透质感",
            content = "按 ColorOS 17 见自然设计语言重绘「{app}」ART+ 图标：自上而下自然光微渐变满幅 #bg 底板，搭配主次虚实半透明叠层 #fg 前景。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),

        // 3. 莫奈图标组
        CloudPromptEntry(
            id = "monet_design_spec",
            scope = PromptScope.MONET,
            title = "设计规范",
            content = MONET_DESIGN_SPEC_ONLY,
            isBuiltIn = true,
            alwaysActive = true,
            showAsQuickChip = false,
        ),
        CloudPromptEntry(
            id = "monet_web_official",
            scope = PromptScope.MONET,
            title = "联网搜索官方图标",
            content = "请联网搜索「{app}」（包名 {pkg}）的官方原版应用图标与品牌矢量标志，以官方原图为唯一造型权威重绘为 ColorOS 莫奈多阶遮罩图标（全透明背景 Alpha=0 + 纯黑 #000000 按真实结构选用最少够用的离散 fill-opacity 层级 + evenodd 真透明负空间挖空，保留浅色标志实体，主体最长边参考约 2/3 画布短边并严守内切圆安全余量）{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
        CloudPromptEntry(
            id = "monet_clean_silhouette",
            scope = PromptScope.MONET,
            title = "纯净单层高对比剪影",
            content = "优先还原「{app}」官方原版核心标志，剥离背景底板、装饰阴影与促销角标，合并非结构性色差为纯净统一的 fill-opacity=1.0 纯黑单层剪影，原图真实孔洞与开口用 evenodd 真透明挖空{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
        CloudPromptEntry(
            id = "monet_layered_hollow",
            scope = PromptScope.MONET,
            title = "多阶结构分层与真镂空",
            content = "按真实前后遮挡与主次结构重绘「{app}」莫奈 Tonal 遮罩图标：选用最少够用的离散阶梯（双层 1.0/0.60，三层 1.0/0.80/0.60），合并同一实体内渐变高光，真实孔洞采用 fill-rule=\"evenodd\" 挖出真透明（Alpha=0）。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),

        // 4. 全局提示词组（三种风格共用，排在三组风格下方）
        CloudPromptEntry(
            id = "global_official_and_viewport",
            scope = PromptScope.GLOBAL,
            title = "官方原版优先与多尺寸视口规范",
            content = GLOBAL_OFFICIAL_AND_KEYLINE_SPEC,
            isBuiltIn = true,
            alwaysActive = true,
            showAsQuickChip = false,
        ),
        CloudPromptEntry(
            id = "global_web_brand_guidelines",
            scope = PromptScope.GLOBAL,
            title = "遵循互联网官方品牌规范",
            content = "请联网检索「{app}」（{pkg}）在各大应用商店与品牌视觉规范中的官方原版图标设计，严格遵循官方原版造型与构图比例生成当前「{style}」（找不到官方原版的部分再沿同品牌几何语言自行延展创作）{ratio_hint}。",
            isBuiltIn = true,
            alwaysActive = false,
            showAsQuickChip = true,
        ),
    )

    private val DEFAULT_PROMPT_BY_ID: Map<String, CloudPromptEntry> =
        DEFAULT_PROMPT_ENTRIES.associateBy { it.id }

    fun defaultPromptEntries(): List<CloudPromptEntry> = DEFAULT_PROMPT_ENTRIES

    fun isBuiltInPromptModified(entry: CloudPromptEntry): Boolean {
        if (!entry.isBuiltIn) return false
        val def = DEFAULT_PROMPT_BY_ID[entry.id] ?: return false
        return entry.title.trim() != def.title.trim() ||
            entry.content.trim() != def.content.trim() ||
            entry.alwaysActive != def.alwaysActive ||
            entry.showAsQuickChip != def.showAsQuickChip
    }

    private val promptLock = Any()
    @Volatile
    private var cachedPromptEntries: List<CloudPromptEntry>? = null

    fun loadPromptEntries(context: Context): List<CloudPromptEntry> {
        cachedPromptEntries?.let { return it }
        synchronized(promptLock) {
            cachedPromptEntries?.let { return it }
            val defaults = DEFAULT_PROMPT_ENTRIES
            val f = File(context.filesDir, PROMPT_ENTRIES_FILE)
            if (!f.isFile) {
                cachedPromptEntries = defaults
                return defaults
            }
            return runCatching {
                val arr = JSONArray(f.readText(Charsets.UTF_8))
                val savedById = LinkedHashMap<String, CloudPromptEntry>()
                val customList = ArrayList<CloudPromptEntry>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optCleanString("id").trim()
                    if (id.isEmpty()) continue
                    val scopeName = obj.optCleanString("scope", PromptScope.GLOBAL.name)
                    val scope = runCatching { PromptScope.valueOf(scopeName) }.getOrDefault(PromptScope.GLOBAL)
                    val builtInDef = DEFAULT_PROMPT_BY_ID[id]
                    val rawAlwaysActive = obj.optBoolean("alwaysActive", builtInDef?.alwaysActive ?: false)
                    val rawShowQuick = obj.optBoolean("showAsQuickChip", builtInDef?.showAsQuickChip ?: false)
                    val entry = CloudPromptEntry(
                        id = id,
                        scope = builtInDef?.scope ?: scope,
                        title = obj.optCleanString("title", builtInDef?.title.orEmpty()).trim().ifEmpty { builtInDef?.title ?: "自定义提示词" },
                        content = obj.optCleanString("content", builtInDef?.content.orEmpty()).trim(),
                        isBuiltIn = builtInDef != null,
                        alwaysActive = rawAlwaysActive,
                        showAsQuickChip = if (rawAlwaysActive) false else rawShowQuick,
                    )
                    if (builtInDef != null) {
                        savedById[id] = entry
                    } else if (entry.content.isNotEmpty()) {
                        customList.add(entry)
                    }
                }
                val merged = ArrayList<CloudPromptEntry>(defaults.size + customList.size)
                for (sc in PromptScope.entries) {
                    defaults.filter { it.scope == sc }.forEach { def ->
                        merged.add(savedById[def.id] ?: def)
                    }
                    customList.filter { it.scope == sc }.forEach { custom ->
                        merged.add(custom)
                    }
                }
                merged.also { cachedPromptEntries = it }
            }.getOrElse {
                cachedPromptEntries = defaults
                defaults
            }
        }
    }

    private fun persistPromptEntriesLocked(context: Context, entries: List<CloudPromptEntry>) {
        cachedPromptEntries = entries
        val hasDiff = entries.size != DEFAULT_PROMPT_ENTRIES.size || hasAnyPromptCustomization(entries)
        val f = File(context.filesDir, PROMPT_ENTRIES_FILE)
        val tmp = File(context.filesDir, "$PROMPT_ENTRIES_FILE.tmp")
        if (!hasDiff) {
            tmp.delete()
            f.delete()
            return
        }
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("scope", e.scope.name)
                    put("title", e.title.trim())
                    put("content", e.content.trim())
                    put("isBuiltIn", e.isBuiltIn)
                    put("alwaysActive", e.alwaysActive)
                    put("showAsQuickChip", e.showAsQuickChip)
                },
            )
        }
        try {
            tmp.writeText(arr.toString(2), Charsets.UTF_8)
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
            }
        } finally {
            tmp.delete()
        }
    }

    fun upsertPromptEntry(context: Context, entry: CloudPromptEntry): List<CloudPromptEntry> = synchronized(promptLock) {
        val normalized = if (entry.alwaysActive && entry.showAsQuickChip) {
            entry.copy(showAsQuickChip = false)
        } else {
            entry
        }
        val current = loadPromptEntries(context).toMutableList()
        val idx = current.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) {
            current[idx] = normalized
        } else {
            val lastInScope = current.indexOfLast { it.scope == normalized.scope }
            if (lastInScope >= 0) {
                current.add(lastInScope + 1, normalized)
            } else {
                current.add(normalized)
            }
        }
        val snapshot = current.toList()
        persistPromptEntriesLocked(context, snapshot)
        snapshot
    }

    fun deleteCustomPromptEntry(context: Context, entryId: String): List<CloudPromptEntry> = synchronized(promptLock) {
        val updated = loadPromptEntries(context).filterNot { !it.isBuiltIn && it.id == entryId }
        persistPromptEntriesLocked(context, updated)
        updated
    }

    fun resetBuiltInPromptEntry(context: Context, entryId: String): List<CloudPromptEntry> = synchronized(promptLock) {
        val def = DEFAULT_PROMPT_BY_ID[entryId] ?: return@synchronized loadPromptEntries(context)
        upsertPromptEntry(context, def)
    }

    fun hasAnyPromptCustomization(entries: List<CloudPromptEntry>): Boolean =
        entries.any { !it.isBuiltIn || isBuiltInPromptModified(it) }

    fun loadStylePromptMarkdown(context: Context, mode: IconTargetMode): String {
        val targetScope = PromptScope.fromMode(mode)
        val entries = loadPromptEntries(context)
        val activeStyleBlocks = entries
            .filter { it.scope == targetScope && it.alwaysActive && it.content.isNotBlank() }
            .map { it.content.replace("{style}", mode.title).trim() }
        val activeGlobalBlocks = entries
            .filter { it.scope == PromptScope.GLOBAL && it.alwaysActive && it.content.isNotBlank() }
            .map { it.content.replace("{style}", mode.title).trim() }
        val combined = (activeStyleBlocks + activeGlobalBlocks).joinToString("\n\n").trim()
        return combined.ifBlank { defaultStylePrompt(mode) }
    }

    fun resetAllStylePrompts(context: Context): List<CloudPromptEntry> = synchronized(promptLock) {
        cachedPromptEntries = DEFAULT_PROMPT_ENTRIES
        File(context.filesDir, PROMPT_ENTRIES_FILE).delete()
        File(context.filesDir, "$PROMPT_ENTRIES_FILE.tmp").delete()
        DEFAULT_PROMPT_ENTRIES
    }

    private fun JSONObject.optCleanString(key: String, fallback: String = ""): String =
        if (isNull(key)) fallback else optString(key, fallback)

    private val confirmedTextOnlyModels: MutableSet<String> =
        java.util.concurrent.ConcurrentHashMap.newKeySet()

    private val sharedConnectionPool = ConnectionPool(4, 18, TimeUnit.SECONDS)

    private val httpClient = OkHttpClient.Builder()
        .connectionPool(sharedConnectionPool)
        .pingInterval(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Shares [httpClient]'s underlying [okhttp3.Dispatcher] thread pool and [sharedConnectionPool]
     * with tighter probe timeouts for lightweight GitHub / metadata requests.
     */
    internal fun newShortTimeoutClient(): OkHttpClient = httpClient.newBuilder()
        .pingInterval(0, TimeUnit.MILLISECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    internal fun newDownloadClient(): OkHttpClient = httpClient.newBuilder()
        .pingInterval(0, TimeUnit.MILLISECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val GROUP_BG_REGEX = Regex("""<g\b[^>]*\bid\s*=\s*["']bg["']""", RegexOption.IGNORE_CASE)
    private val GROUP_FG_REGEX = Regex("""<g\b[^>]*\bid\s*=\s*["']fg["']""", RegexOption.IGNORE_CASE)
    private val GROUP_BG_TAG_REGEX = Regex("""<g\b[^>]*\bid\s*=\s*["']bg["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val GROUP_FG_TAG_REGEX = Regex("""<g\b[^>]*\bid\s*=\s*["']fg["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val DISPLAY_ATTR_REGEX = Regex("""\s*\bdisplay\s*=\s*["'][^"']*["']""", RegexOption.IGNORE_CASE)
    private val BG_RECT_REGEX = Regex(
        """<rect\b[^>]*(?:width\s*=\s*["'](?:240|704|820|100%)["'][^>]*height\s*=\s*["'](?:240|704|820|100%)["']|height\s*=\s*["'](?:240|704|820|100%)["'][^>]*width\s*=\s*["'](?:240|704|820|100%)["'])[^>]*(?:/>|>\s*</rect>)""",
        RegexOption.IGNORE_CASE,
    )
    private val DATA_SLOT_ATTR_REGEX = Regex("""\b(?:data-slot|id)\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val VIEWBOX_ATTR_REGEX = Regex("""\bviewBox\s*=\s*["']\s*([-\d.]+)[,\s]+([-\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)\s*["']""", RegexOption.IGNORE_CASE)
    private val WIDTH_ATTR_REGEX = Regex("""\bwidth\s*=\s*["']\s*([\d.]+)""", RegexOption.IGNORE_CASE)
    private val HEIGHT_ATTR_REGEX = Regex("""\bheight\s*=\s*["']\s*([\d.]+)""", RegexOption.IGNORE_CASE)
    private val SVG_OPEN_TAG_REGEX = Regex("""<svg\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SVG_TAG_REGEX = Regex(
        """<!--[\s\S]*?-->|<!\[CDATA\[[\s\S]*?]]>|</?svg(?=[\s/>])(?:[^>"']|"[^"]*"|'[^']*')*>""",
        RegexOption.IGNORE_CASE,
    )
    private val SVG_PRIMITIVE_REGEX = Regex("""<(?:path|rect|circle|ellipse|polygon|polyline|line|use|text)\b""", RegexOption.IGNORE_CASE)
    private val SVG_DEFS_REGEX = Regex("""<defs[\s\S]*?</defs>""", RegexOption.IGNORE_CASE)
    private val SCRIPT_TAG_REGEX = Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE)
    private val THINK_BLOCK_REGEX = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
    private val CODE_FENCE_OPEN_REGEX = Regex("""```[a-zA-Z]*""")

    // Dedicated HTTP/1.1 fallback client used automatically when proxies/relays reset HTTP/2 or pooled sockets
    private val http1FallbackClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .retryOnConnectionFailure(true)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun isTransientAbortError(t: Throwable): Boolean {
        if (t is SocketException || t is EOFException) return true
        val msg = t.message?.lowercase().orEmpty()
        return msg.contains("connection abort") ||
            msg.contains("connection reset") ||
            msg.contains("stream was reset") ||
            msg.contains("unexpected end of stream") ||
            msg.contains("broken pipe")
    }

    private suspend fun <R> executeHttpWithRetry(
        request: Request,
        consume: (Response) -> R,
    ): R {
        try {
            return httpClient.newCall(request).readCancellable(consume)
        } catch (firstErr: IOException) {
            if (!isTransientAbortError(firstErr)) throw firstErr
            val delays = longArrayOf(700L, 1500L)
            var lastErr: IOException = firstErr
            for (waitMs in delays) {
                delay(waitMs)
                try {
                    val freshReq = request.newBuilder().header("Connection", "close").build()
                    return http1FallbackClient.newCall(freshReq).readCancellable(consume)
                } catch (retryErr: IOException) {
                    lastErr = retryErr
                    if (!isTransientAbortError(retryErr)) throw retryErr
                }
            }
            throw lastErr
        }
    }

    private suspend fun executeHttpString(request: Request): Pair<Int, String> =
        executeHttpWithRetry(request) { resp ->
            resp.code to resp.body?.string().orEmpty()
        }

    private suspend fun executeHttpBytes(request: Request): Pair<Int, ByteArray> {
        return try {
            httpClient.newCall(request).readCancellable { resp ->
                resp.code to (resp.body?.bytes() ?: ByteArray(0))
            }
        } catch (e: IOException) {
            if (!isTransientAbortError(e)) throw e
            delay(500L)
            val freshReq = request.newBuilder().header("Connection", "close").build()
            http1FallbackClient.newCall(freshReq).readCancellable { resp ->
                resp.code to (resp.body?.bytes() ?: ByteArray(0))
            }
        }
    }

    private enum class EndpointKind {
        OPENAI_CHAT,
        OPENAI_RESPONSES,
        OPENAI_IMAGES,
        GEMINI_NATIVE,
        ANTHROPIC_MESSAGES,
    }

    private data class ResolvedEndpoint(
        val kind: EndpointKind,
        val primaryUrl: String,
        val fallbackImageGenUrl: String? = null,
        val modelsUrl: String,
        val effectiveModel: String,
    )

    private val VERSION_SUFFIX_REGEX = Regex("""/(v\d+(?:alpha|beta\d*)?|openai)$""", RegexOption.IGNORE_CASE)
    private val GEMINI_MODEL_IN_URL_REGEX = Regex("""/models/([^/:?]+)(?::[a-zA-Z]+)?$""", RegexOption.IGNORE_CASE)

    private fun ensureHttpScheme(raw: String): String {
        val t = raw.trim()
        if (t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)) {
            return t
        }
        val lower = t.lowercase()
        val isLocal = lower.startsWith("localhost") ||
            lower.startsWith("127.") ||
            lower.startsWith("10.") ||
            lower.startsWith("192.168.")
        return if (isLocal) "http://$t" else "https://$t"
    }

    private fun appendQueryParam(url: String, key: String, value: String): String {
        val encodedVal = Uri.encode(value)
        val qIdx = url.indexOf('?')
        if (qIdx >= 0) {
            val existingQuery = url.substring(qIdx + 1)
            val alreadyHasKey = existingQuery.split('&').any {
                it.substringBefore('=').equals(key, ignoreCase = true)
            }
            if (alreadyHasKey) return url
            return if (existingQuery.isEmpty() || url.endsWith('?') || url.endsWith('&')) {
                "$url$key=$encodedVal"
            } else {
                "$url&$key=$encodedVal"
            }
        }
        return "$url?$key=$encodedVal"
    }

    private fun withOptionalQuery(pathUrl: String, rawQuery: String): String {
        return if (rawQuery.isNotEmpty()) "$pathUrl?$rawQuery" else pathUrl
    }

    private fun isDedicatedImageModelName(model: String): Boolean {
        val m = model.trim().lowercase()
        return m.startsWith("gpt-image") ||
            m.startsWith("dall-e") ||
            m.startsWith("flux") ||
            m.startsWith("stable-diffusion") ||
            m.startsWith("sdxl") ||
            m.startsWith("kolors") ||
            m.startsWith("cogview")
    }

    private fun resolveEndpoint(rawBaseUrl: String, rawModelName: String, apiKey: String): ResolvedEndpoint {
        val rawTrimmed = rawBaseUrl.trim()
        val forceExact = rawTrimmed.endsWith("#")
        val normalizedInput = ensureHttpScheme(if (forceExact) rawTrimmed.dropLast(1).trim() else rawTrimmed)

        val qIdx = normalizedInput.indexOf('?')
        val pathUrl = (if (qIdx >= 0) normalizedInput.substring(0, qIdx) else normalizedInput).trimEnd('/')
        val rawQuery = if (qIdx >= 0) normalizedInput.substring(qIdx + 1).trim() else ""
        val lowerPath = pathUrl.lowercase()
        val trimmedModel = rawModelName.trim()

        // 1. Google Gemini Native (generateContent / v1beta)
        val isGeminiNative = !lowerPath.contains("/openai") &&
            !lowerPath.endsWith("/chat/completions") &&
            !lowerPath.endsWith("/responses") &&
            !lowerPath.endsWith("/messages") && (
                lowerPath.contains(":generatecontent") ||
                    lowerPath.contains(":streamgeneratecontent") ||
                    lowerPath.contains("/v1beta/models") ||
                    lowerPath.endsWith("/v1beta") ||
                    lowerPath.endsWith("/v1alpha") ||
                    lowerPath.contains("generativelanguage.googleapis.com")
                )

        if (isGeminiNative) {
            val urlEmbeddedModel = GEMINI_MODEL_IN_URL_REGEX.find(pathUrl)
                ?.groupValues
                ?.getOrNull(1)
                ?.takeIf { it.isNotBlank() && it != "{model}" }
            val cleanModel = when {
                trimmedModel.isBlank() -> urlEmbeddedModel.orEmpty()
                urlEmbeddedModel != null && trimmedModel == "gpt-4o" && !urlEmbeddedModel.equals("gpt-4o", ignoreCase = true) ->
                    urlEmbeddedModel
                else -> trimmedModel.removePrefix("models/")
            }

            val genPath = when {
                forceExact -> pathUrl
                lowerPath.contains(":generatecontent") || lowerPath.contains(":streamgeneratecontent") -> {
                    val actionNormalized = pathUrl.replace(
                        Regex(""":streamGenerateContent$""", RegexOption.IGNORE_CASE),
                        ":generateContent",
                    )
                    when {
                        actionNormalized.contains("{model}") ->
                            actionNormalized.replace("{model}", cleanModel)
                        cleanModel.isNotEmpty() && GEMINI_MODEL_IN_URL_REGEX.containsMatchIn(actionNormalized) ->
                            actionNormalized.replace(GEMINI_MODEL_IN_URL_REGEX, "/models/$cleanModel:generateContent")
                        else -> actionNormalized
                    }
                }
                GEMINI_MODEL_IN_URL_REGEX.containsMatchIn(pathUrl) -> {
                    val targetModel = cleanModel.ifEmpty { urlEmbeddedModel.orEmpty() }
                    pathUrl.replace(GEMINI_MODEL_IN_URL_REGEX, "/models/$targetModel:generateContent")
                }
                lowerPath.endsWith("/models") -> "$pathUrl/$cleanModel:generateContent"
                lowerPath.endsWith("/v1beta") || lowerPath.endsWith("/v1alpha") ->
                    "$pathUrl/models/$cleanModel:generateContent"
                else -> "$pathUrl/v1beta/models/$cleanModel:generateContent"
            }

            val modelsBasePath = when {
                lowerPath.contains("/models/") -> pathUrl.substringBefore("/models/") + "/models"
                lowerPath.endsWith("/models") -> pathUrl
                lowerPath.endsWith("/v1beta") || lowerPath.endsWith("/v1alpha") -> "$pathUrl/models"
                else -> "$pathUrl/v1beta/models"
            }

            val genWithQuery = appendQueryParam(withOptionalQuery(genPath, rawQuery), "key", apiKey)
            val modelsWithPage = appendQueryParam(withOptionalQuery(modelsBasePath, rawQuery), "pageSize", "200")
            val modelsWithKey = appendQueryParam(modelsWithPage, "key", apiKey)
            return ResolvedEndpoint(
                kind = EndpointKind.GEMINI_NATIVE,
                primaryUrl = genWithQuery,
                modelsUrl = modelsWithKey,
                effectiveModel = cleanModel,
            )
        }

        // 2. OpenAI Images (/images/edits, /images/generations, /images)
        val explicitImagesEdits = lowerPath.endsWith("/images/edits")
        val explicitImagesGen = lowerPath.endsWith("/images/generations")
        val explicitImagesRoot = lowerPath.endsWith("/images")
        if (explicitImagesEdits || explicitImagesGen || explicitImagesRoot) {
            val baseBeforeImages = when {
                explicitImagesEdits -> pathUrl.dropLast("/images/edits".length)
                explicitImagesGen -> pathUrl.dropLast("/images/generations".length)
                else -> pathUrl.dropLast("/images".length)
            }
            val primaryImgPath = when {
                forceExact -> pathUrl
                explicitImagesGen -> pathUrl
                explicitImagesEdits -> pathUrl
                else -> "$pathUrl/edits"
            }
            val fallbackGenPath = if (explicitImagesGen || forceExact) {
                null
            } else {
                "$baseBeforeImages/images/generations"
            }
            return ResolvedEndpoint(
                kind = EndpointKind.OPENAI_IMAGES,
                primaryUrl = withOptionalQuery(primaryImgPath, rawQuery),
                fallbackImageGenUrl = fallbackGenPath?.let { withOptionalQuery(it, rawQuery) },
                modelsUrl = withOptionalQuery("$baseBeforeImages/models", rawQuery),
                effectiveModel = trimmedModel,
            )
        }

        // 3. Anthropic Messages (/v1/messages or api.anthropic.com)
        val isAnthropic = lowerPath.endsWith("/messages") ||
            (lowerPath.contains("api.anthropic.com") && !lowerPath.endsWith("/chat/completions"))
        if (isAnthropic) {
            val msgPath = when {
                forceExact || lowerPath.endsWith("/messages") -> pathUrl
                lowerPath.endsWith("/v1") -> "$pathUrl/messages"
                else -> "$pathUrl/v1/messages"
            }
            val v1Base = msgPath.removeSuffix("/messages")
            return ResolvedEndpoint(
                kind = EndpointKind.ANTHROPIC_MESSAGES,
                primaryUrl = withOptionalQuery(msgPath, rawQuery),
                modelsUrl = withOptionalQuery("$v1Base/models", rawQuery),
                effectiveModel = trimmedModel,
            )
        }

        // 4. OpenAI Responses (/v1/responses)
        if (lowerPath.endsWith("/responses")) {
            val v1Base = pathUrl.dropLast("/responses".length)
            return ResolvedEndpoint(
                kind = EndpointKind.OPENAI_RESPONSES,
                primaryUrl = withOptionalQuery(pathUrl, rawQuery),
                modelsUrl = withOptionalQuery("$v1Base/models", rawQuery),
                effectiveModel = trimmedModel,
            )
        }

        // 5. Explicit Chat Completions or Force-Exact Custom Endpoint
        if (forceExact || lowerPath.endsWith("/chat/completions") || lowerPath.endsWith("/completions")) {
            val modelsPath = when {
                lowerPath.endsWith("/chat/completions") -> pathUrl.dropLast("/chat/completions".length) + "/models"
                lowerPath.endsWith("/completions") -> pathUrl.dropLast("/completions".length) + "/models"
                else -> "${pathUrl.substringBeforeLast('/', pathUrl)}/models"
            }
            return ResolvedEndpoint(
                kind = EndpointKind.OPENAI_CHAT,
                primaryUrl = withOptionalQuery(pathUrl, rawQuery),
                modelsUrl = withOptionalQuery(modelsPath, rawQuery),
                effectiveModel = trimmedModel,
            )
        }

        // 6. Host or version prefix (e.g. https://api.openai.com or https://.../v1)
        val apiVersionBase = if (VERSION_SUFFIX_REGEX.containsMatchIn(pathUrl)) {
            pathUrl
        } else {
            "$pathUrl/v1"
        }
        if (isDedicatedImageModelName(trimmedModel)) {
            return ResolvedEndpoint(
                kind = EndpointKind.OPENAI_IMAGES,
                primaryUrl = withOptionalQuery("$apiVersionBase/images/edits", rawQuery),
                fallbackImageGenUrl = withOptionalQuery("$apiVersionBase/images/generations", rawQuery),
                modelsUrl = withOptionalQuery("$apiVersionBase/models", rawQuery),
                effectiveModel = trimmedModel,
            )
        }
        return ResolvedEndpoint(
            kind = EndpointKind.OPENAI_CHAT,
            primaryUrl = withOptionalQuery("$apiVersionBase/chat/completions", rawQuery),
            modelsUrl = withOptionalQuery("$apiVersionBase/models", rawQuery),
            effectiveModel = trimmedModel,
        )
    }

    suspend fun fetchAvailableModels(cfg: CloudAiConfig): List<String> = withContext(Dispatchers.IO) {
        val base = cfg.baseUrl.trim()
        val key = cfg.apiKey.trim()
        require(base.isNotEmpty()) { "请先填写接口地址" }
        require(key.isNotEmpty()) { "请先填写 API Key" }

        val resolved = resolveEndpoint(base, cfg.modelName, key)
        if (resolved.kind == EndpointKind.GEMINI_NATIVE) {
            val req = Request.Builder()
                .url(resolved.modelsUrl)
                .header("x-goog-api-key", key)
                .get()
                .build()
            val (code, body) = executeHttpString(req)
            if (code !in 200..299) {
                throw IllegalStateException("获取模型失败 (HTTP $code): ${extractApiErrorMsg(body)}")
            }
            val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val rawName = obj.optCleanString("name").removePrefix("models/").trim()
                if (rawName.isEmpty()) continue
                val methods = obj.optJSONArray("supportedGenerationMethods")
                val supportsGenerate = if (methods == null) {
                    true
                } else {
                    (0 until methods.length()).any { idx ->
                        val m = if (methods.isNull(idx)) "" else methods.optString(idx, "")
                        m.contains("generateContent", ignoreCase = true) || m.contains("predict", ignoreCase = true)
                    }
                }
                if (supportsGenerate) list.add(rawName)
            }
            require(list.isNotEmpty()) { "接口未返回可用模型列表" }
            list.distinct().sortedWith(
                compareByDescending<String> { it.startsWith("gemini-2.5") || it.startsWith("gemini-3") }
                    .thenByDescending { it.startsWith("gemini-2.0") }
                    .thenBy { it },
            )
        } else {
            val reqBuilder = Request.Builder()
                .url(resolved.modelsUrl)
                .header("Authorization", "Bearer $key")
                .header("api-key", key)
                .get()
            if (resolved.kind == EndpointKind.ANTHROPIC_MESSAGES) {
                reqBuilder.header("x-api-key", key)
                reqBuilder.header("anthropic-version", "2023-06-01")
            }
            val (code, body) = executeHttpString(reqBuilder.build())
            if (code !in 200..299) {
                throw IllegalStateException("获取模型失败 (HTTP $code): ${extractApiErrorMsg(body)}")
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: JSONArray()
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                val id = when (item) {
                    is JSONObject -> item.optCleanString("id").ifEmpty { item.optCleanString("name") }
                    is String -> item
                    else -> ""
                }.trim()
                if (id.isNotEmpty()) list.add(id)
            }
            require(list.isNotEmpty()) { "接口未返回任何模型" }
            list.distinct().sorted()
        }
    }

    suspend fun testConnection(cfg: CloudAiConfig): String = withContext(Dispatchers.IO) {
        val base = cfg.baseUrl.trim()
        val key = cfg.apiKey.trim()
        require(base.isNotEmpty()) { "请先填写接口地址" }
        require(key.isNotEmpty()) { "请先填写 API Key" }

        val resolved = resolveEndpoint(base, cfg.modelName, key)
        val model = resolved.effectiveModel
        require(model.isNotEmpty()) { "请先填写或获取模型名称" }

        val t0 = SystemClock.elapsedRealtime()
        when (resolved.kind) {
            EndpointKind.GEMINI_NATIVE -> {
                val payload = JSONObject().apply {
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put("parts", JSONArray().put(JSONObject().put("text", "ping"))),
                        ),
                    )
                    put("generationConfig", JSONObject().put("maxOutputTokens", 8))
                }
                val req = Request.Builder()
                    .url(resolved.primaryUrl)
                    .header("x-goog-api-key", key)
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                val (code, respText) = executeHttpString(req)
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code：${extractApiErrorMsg(respText)}")
                }
            }

            EndpointKind.OPENAI_CHAT -> {
                val isDeepSeek = model.lowercase().contains("deepseek")
                fun buildProbe(includeMaxTokens: Boolean, disableThinking: Boolean): Request {
                    val body = JSONObject().apply {
                        put("model", model)
                        put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
                        if (includeMaxTokens) put("max_tokens", 8)
                        if (disableThinking) put("thinking", JSONObject().put("type", "disabled"))
                    }
                    return Request.Builder()
                        .url(resolved.primaryUrl)
                        .header("Authorization", "Bearer $key")
                        .header("api-key", key)
                        .header("Content-Type", "application/json")
                        .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                }
                var (code, respText) = executeHttpString(buildProbe(includeMaxTokens = true, disableThinking = isDeepSeek))
                if (code !in 200..299 && isDeepSeek) {
                    val retry = executeHttpString(buildProbe(includeMaxTokens = true, disableThinking = false))
                    code = retry.first
                    respText = retry.second
                }
                if (code !in 200..299 && respText.contains("max_tokens", ignoreCase = true)) {
                    val retry = executeHttpString(buildProbe(includeMaxTokens = false, disableThinking = false))
                    code = retry.first
                    respText = retry.second
                }
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code：${extractApiErrorMsg(respText)}")
                }
            }

            EndpointKind.OPENAI_RESPONSES -> {
                val body = JSONObject().apply {
                    put("model", model)
                    put("input", "ping")
                    put("max_output_tokens", 16)
                }
                val req = Request.Builder()
                    .url(resolved.primaryUrl)
                    .header("Authorization", "Bearer $key")
                    .header("api-key", key)
                    .header("Content-Type", "application/json")
                    .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                val (code, respText) = executeHttpString(req)
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code：${extractApiErrorMsg(respText)}")
                }
            }

            EndpointKind.ANTHROPIC_MESSAGES -> {
                val body = JSONObject().apply {
                    put("model", model)
                    put("max_tokens", 16)
                    put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
                }
                val req = Request.Builder()
                    .url(resolved.primaryUrl)
                    .header("x-api-key", key)
                    .header("Authorization", "Bearer $key")
                    .header("anthropic-version", "2023-06-01")
                    .header("Content-Type", "application/json")
                    .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                val (code, respText) = executeHttpString(req)
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code：${extractApiErrorMsg(respText)}")
                }
            }

            EndpointKind.OPENAI_IMAGES -> {
                val models = fetchAvailableModels(cfg)
                if (models.isNotEmpty() && models.none { it.equals(model, ignoreCase = true) }) {
                    val elapsed = SystemClock.elapsedRealtime() - t0
                    return@withContext "接口已连通（${elapsed}ms），但列表未检索到 $model"
                }
            }
        }
        val elapsed = SystemClock.elapsedRealtime() - t0
        "连接可用（${elapsed}ms）"
    }

    private fun extractApiErrorMsg(raw: String): String {
        return runCatching {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optCleanString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optCleanString("message").takeIf { it.isNotBlank() }
        }.getOrNull()?.take(140) ?: raw.take(140).ifBlank { "未知错误" }
    }

    suspend fun loadAttachmentFromUri(
        context: Context,
        uri: Uri,
        id: Long,
    ): CloudChatAttachment = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        var displayName = "attachment"
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx)?.takeIf { it.isNotBlank() } ?: displayName
                    }
                }
            }
        }
        val rawMime = runCatching { cr.getType(uri)?.lowercase() }.getOrNull().orEmpty()
        val lowerName = displayName.lowercase()
        val lowerPath = uri.lastPathSegment?.lowercase().orEmpty()
        val isSvgHint = rawMime.contains("svg") ||
            lowerName.endsWith(".svg") ||
            lowerName.endsWith(".svgz") ||
            lowerPath.endsWith(".svg") ||
            lowerPath.endsWith(".svgz")
        val isPdfHint = rawMime == "application/pdf" ||
            lowerName.endsWith(".pdf") ||
            lowerPath.endsWith(".pdf")
        val isRasterImage = !isSvgHint && !isPdfHint && (
            rawMime.startsWith("image/") ||
                lowerName.endsWith(".png") ||
                lowerName.endsWith(".jpg") ||
                lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".webp") ||
                lowerName.endsWith(".heic") ||
                lowerName.endsWith(".heif") ||
                lowerName.endsWith(".avif") ||
                lowerName.endsWith(".gif") ||
                lowerName.endsWith(".bmp") ||
                lowerName.endsWith(".ico") ||
                lowerName.endsWith(".dng") ||
                lowerName.endsWith(".tif") ||
                lowerName.endsWith(".tiff")
            )

        fun buildRasterAttachment(normalized: Bitmap): CloudChatAttachment {
            val thumbEdge = 160
            val thumbSc = minOf(1f, thumbEdge.toFloat() / maxOf(1, maxOf(normalized.width, normalized.height)))
            val thumb = Bitmap.createScaledBitmap(
                normalized,
                (normalized.width * thumbSc).toInt().coerceAtLeast(1),
                (normalized.height * thumbSc).toInt().coerceAtLeast(1),
                true,
            )
            val pngBytes = bitmapToPngBytes(normalized)
            if (normalized !== thumb) normalized.recycle()
            val staged = writeStagedAttachmentPayload(context, id, pngBytes)
            return CloudChatAttachment(
                id = id,
                name = displayName,
                mimeType = "image/png",
                isImage = true,
                previewBitmap = thumb,
                base64Data = if (staged == null) Base64.encodeToString(pngBytes, Base64.NO_WRAP) else "",
                payloadFile = staged,
            )
        }

        suspend fun buildSvgAttachment(fullSvgText: String): CloudChatAttachment {
            val rendered = runCatching { renderExternalSvgToBitmap(context, fullSvgText, 512) }
                .getOrElse { currentCoroutineContext().ensureActive(); null }
            val pngBytes = rendered?.let { bitmapToPngBytes(it) }
            val staged = pngBytes?.let { writeStagedAttachmentPayload(context, id, it) }
            val fallbackB64 = if (pngBytes != null && staged == null) Base64.encodeToString(pngBytes, Base64.NO_WRAP) else ""
            val hasRenderedImg = staged != null || fallbackB64.isNotEmpty()
            val preview = rendered?.let { bmp ->
                val thumbEdge = 160
                val longest = maxOf(bmp.width, bmp.height)
                if (longest > thumbEdge) {
                    val sc = thumbEdge.toFloat() / longest.toFloat()
                    Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * sc).toInt().coerceAtLeast(1),
                        (bmp.height * sc).toInt().coerceAtLeast(1),
                        true,
                    ).also { if (it !== bmp) bmp.recycle() }
                } else {
                    bmp
                }
            }
            return CloudChatAttachment(
                id = id,
                name = displayName,
                mimeType = if (hasRenderedImg) "image/png" else "image/svg+xml",
                isImage = hasRenderedImg,
                previewBitmap = preview,
                base64Data = fallbackB64,
                payloadFile = staged,
                textContent = fullSvgText.take(32_000),
            )
        }

        if (isRasterImage) {
            val normalized = SafeBitmaps.decodeUri(context, uri, maxEdge = 1024)
                ?: if (!SafeBitmaps.canOpenUri(context, uri)) {
                    throw IllegalArgumentException("无法读取所选图片，若在云相册或网盘中请先下载到本地")
                } else {
                    throw IllegalArgumentException("无法解析所选图片")
                }
            return@withContext buildRasterAttachment(normalized)
        }

        val rawBytes = SafeBitmaps.openUriInputStream(cr, uri)?.use { input ->
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val r = input.read(chunk)
                if (r < 0) break
                if (r == 0) continue
                total += r
                if (total > 6 * 1024 * 1024) {
                    throw IllegalArgumentException("附件文件不能超过 6MB")
                }
                buf.write(chunk, 0, r)
            }
            buf.toByteArray()
        } ?: throw IllegalArgumentException("无法读取所选文件，若在云端请先下载到本地")

        if (isSvgHint) {
            val fullSvgText = SafeBitmaps.extractSvgText(rawBytes) ?: rawBytes.toString(Charsets.UTF_8)
            return@withContext buildSvgAttachment(fullSvgText)
        }

        val isPdf = isPdfHint || (
            rawBytes.size >= 5 &&
                rawBytes[0] == '%'.code.toByte() &&
                rawBytes[1] == 'P'.code.toByte() &&
                rawBytes[2] == 'D'.code.toByte() &&
                rawBytes[3] == 'F'.code.toByte() &&
                rawBytes[4] == '-'.code.toByte()
            )
        if (isPdf) {
            val staged = writeStagedAttachmentPayload(context, id, rawBytes)
            return@withContext CloudChatAttachment(
                id = id,
                name = displayName,
                mimeType = "application/pdf",
                isImage = false,
                base64Data = if (staged == null) Base64.encodeToString(rawBytes, Base64.NO_WRAP) else "",
                payloadFile = staged,
                textContent = "[已上传 PDF 参考文件: $displayName (${rawBytes.size / 1024} KB)]",
            )
        }

        SafeBitmaps.extractSvgText(rawBytes)?.let { fullSvgText ->
            return@withContext buildSvgAttachment(fullSvgText)
        }

        // Treat as text / XML / JSON / Markdown / vector reference file, or rescue unlabeled binary images
        val textSlice = rawBytes.copyOfRange(0, minOf(rawBytes.size, 32_768)).toString(Charsets.UTF_8)
        val printableRatio = if (textSlice.isEmpty()) 1f else {
            textSlice.count { it == '\n' || it == '\r' || it == '\t' || it.code >= 32 }.toFloat() / textSlice.length
        }
        if (printableRatio < 0.85f) {
            SafeBitmaps.decodeByteArray(rawBytes, maxEdge = 1024)?.let { decoded ->
                return@withContext buildRasterAttachment(decoded)
            }
        }
        val resolvedText = if (printableRatio >= 0.85f) {
            textSlice.take(24_000)
        } else {
            "[已附加二进制文件: $displayName, 类型: ${rawMime.ifEmpty { "application/octet-stream" }}, 大小: ${rawBytes.size} 字节]"
        }
        CloudChatAttachment(
            id = id,
            name = displayName,
            mimeType = rawMime.ifEmpty { "text/plain" },
            isImage = false,
            textContent = resolvedText,
        )
    }

    private fun buildTextWithFileAttachments(baseText: String, attachments: List<CloudChatAttachment>): String {
        val textFiles = attachments.filter { !it.textContent.isNullOrBlank() }
        if (textFiles.isEmpty()) return baseText
        val sb = StringBuilder(baseText)
        for (att in textFiles) {
            sb.append("\n\n【用户上传参考文件：").append(att.name).append("】\n```\n")
            sb.append(att.textContent!!.trim())
            sb.append("\n```")
        }
        return sb.toString()
    }

    suspend fun chatRedrawForMode(
        context: Context,
        composer: UnifiedIconComposer,
        appLabel: String,
        packageName: String,
        originalPreview: Bitmap?,
        latestPreviewOrNull: Bitmap?,
        targetMode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        currentAttachments: List<CloudChatAttachment> = emptyList(),
        aiConfig: CloudAiConfig,
        styleConfig: StudioStyleConfig,
        includeLargeTiles: Boolean = false,
        previousAssets: CloudRedrawPreviousAssets? = null,
    ): CloudRedrawResult = withContext(Dispatchers.IO) {
        require(aiConfig.apiKey.isNotBlank()) { "请先在「设置 - 云端 AI 服务」中填写 API Key" }
        require(aiConfig.baseUrl.isNotBlank()) { "请先填写接口地址" }
        val resolved = resolveEndpoint(aiConfig.baseUrl, aiConfig.modelName, aiConfig.apiKey.trim())
        require(resolved.effectiveModel.isNotBlank()) { "请先填写模型名称" }

        val skillMd = loadStylePromptMarkdown(context, targetMode)
        val effectiveUserPrompt = userInstruction.trim().ifEmpty {
            "请为「$appLabel」重绘干净清晰的${targetMode.title}。"
        }
        var tempLoadedPreview: Bitmap? = null
        val safeOrigPreview = if (originalPreview != null && !originalPreview.isRecycled) {
            originalPreview
        } else {
            val layers = PureIconScanner.extractRawLayers(context, packageName)
            layers?.recycleNonPreviewLayers()
            (layers?.preview240 ?: Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)).also {
                tempLoadedPreview = it
            }
        }
        try {
            val origBytes = bitmapToPngBytes(safeOrigPreview)
            val bleedHint = detectOriginalEdgeBleedHint(safeOrigPreview)
            val colorHint = buildList {
                extractDominantHexHint(safeOrigPreview).takeIf { it.isNotBlank() }?.let { add(it) }
                bleedHint.takeIf { it.isNotBlank() }?.let { add(it) }
            }.joinToString("\n")
            val lazyContourHint by lazy(LazyThreadSafetyMode.NONE) {
                extractSvgContourReference(safeOrigPreview)
            }
            val origBase64 = Base64.encodeToString(origBytes, Base64.NO_WRAP)

            val svgMissingRetryPrompt = if (includeLargeTiles) {
                "系统纠错：你刚才仅输出了纯文字说明而未包含 `<svg>...</svg>` 代码！请勿因缺少现成 `.svg` 源文件而撤回或拒答——对话附带的原始应用图标位图就是最权威的官方原版真值！请立即按要求输出完整可渲染的 `<svg data-slot=\"1x1\" viewBox=\"0 0 240 240\" ...>`、`<svg data-slot=\"2x1\" viewBox=\"0 0 820 240\" ...>`、`<svg data-slot=\"1x2\" viewBox=\"0 0 240 820\" ...>`、`<svg data-slot=\"2x2\" viewBox=\"0 0 704 704\" ...>` 矢量代码块（若无官方横/竖排多字矢量，直接将官方单字/单图形核心标志居中放置，严禁伪造变形汉字）！"
            } else {
                "系统纠错：你刚才仅输出了纯文字说明而未包含 `<svg>...</svg>` 代码！请直接以对话附带的原始应用图标位图为官方原版基准，立即输出完整可渲染的 `<svg data-slot=\"1x1\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 240 240\" width=\"240\" height=\"240\">...</svg>` 矢量代码块！"
            }

            when (resolved.kind) {
                EndpointKind.OPENAI_CHAT -> {
                    var rawResp = callOpenAiChatSvg(
                        endpointUrl = resolved.primaryUrl,
                        apiKey = aiConfig.apiKey.trim(),
                        modelName = resolved.effectiveModel,
                        reasoningEffort = aiConfig.reasoningEffort,
                        skillMd = skillMd,
                        appLabel = appLabel,
                        packageName = packageName,
                        mode = targetMode,
                        history = history,
                        userInstruction = effectiveUserPrompt,
                        currentAttachments = currentAttachments,
                        origBase64Png = origBase64,
                        colorHint = colorHint,
                        contourHintProvider = { lazyContourHint },
                        includeLargeTiles = includeLargeTiles,
                    )
                    if (!hasRenderableSvgOrImage(rawResp)) {
                        val retryHistory = history +
                            AiHistoryTurn(true, effectiveUserPrompt, attachments = currentAttachments) +
                            AiHistoryTurn(false, "", rawResp)
                        rawResp = callOpenAiChatSvg(
                            endpointUrl = resolved.primaryUrl,
                            apiKey = aiConfig.apiKey.trim(),
                            modelName = resolved.effectiveModel,
                            reasoningEffort = aiConfig.reasoningEffort,
                            skillMd = skillMd,
                            appLabel = appLabel,
                            packageName = packageName,
                            mode = targetMode,
                            history = retryHistory,
                            userInstruction = svgMissingRetryPrompt,
                            currentAttachments = emptyList(),
                            origBase64Png = origBase64,
                            colorHint = colorHint,
                            contourHintProvider = { lazyContourHint },
                            includeLargeTiles = includeLargeTiles,
                        )
                    }
                    parseSvgOrInlineImageResult(
                        context = context,
                        composer = composer,
                        rawResp = rawResp,
                        targetMode = targetMode,
                        styleConfig = styleConfig,
                        includeLargeTiles = includeLargeTiles,
                        previousAssets = previousAssets,
                    )
                }

                EndpointKind.OPENAI_RESPONSES -> {
                    var (rawResp, inlineBmp) = callOpenAiResponsesApi(
                        endpointUrl = resolved.primaryUrl,
                        apiKey = aiConfig.apiKey.trim(),
                        modelName = resolved.effectiveModel,
                        reasoningEffort = aiConfig.reasoningEffort,
                        skillMd = skillMd,
                        appLabel = appLabel,
                        packageName = packageName,
                        mode = targetMode,
                        history = history,
                        userInstruction = effectiveUserPrompt,
                        currentAttachments = currentAttachments,
                        origBase64Png = origBase64,
                        colorHint = colorHint,
                        contourHintProvider = { lazyContourHint },
                        includeLargeTiles = includeLargeTiles,
                    )
                    if (inlineBmp == null && !hasRenderableSvgOrImage(rawResp)) {
                        val retryHistory = history +
                            AiHistoryTurn(true, effectiveUserPrompt, attachments = currentAttachments) +
                            AiHistoryTurn(false, "", rawResp)
                        val retried = callOpenAiResponsesApi(
                            endpointUrl = resolved.primaryUrl,
                            apiKey = aiConfig.apiKey.trim(),
                            modelName = resolved.effectiveModel,
                            reasoningEffort = aiConfig.reasoningEffort,
                            skillMd = skillMd,
                            appLabel = appLabel,
                            packageName = packageName,
                            mode = targetMode,
                            history = retryHistory,
                            userInstruction = svgMissingRetryPrompt,
                            currentAttachments = emptyList(),
                            origBase64Png = origBase64,
                            colorHint = colorHint,
                            contourHintProvider = { lazyContourHint },
                            includeLargeTiles = includeLargeTiles,
                        )
                        rawResp = retried.first
                        inlineBmp = retried.second
                    }
                    if (inlineBmp != null) {
                        val updated = try {
                            composer.composeFromCloudRedraw(
                                aiBitmap = inlineBmp,
                                alreadyTransparentForeground = false,
                                targetMode = targetMode,
                                baseBundle = null,
                                config = styleConfig,
                                includeLargeTiles = includeLargeTiles,
                            )
                        } catch (t: Throwable) {
                            inlineBmp.recycle()
                            throw t
                        }
                        val note = cleanModelReplyNote(rawResp, "已按要求生成${targetMode.title}")
                        CloudRedrawResult(updated, inlineBmp, false, note, note)
                    } else {
                        parseSvgOrInlineImageResult(
                            context = context,
                            composer = composer,
                            rawResp = rawResp,
                            targetMode = targetMode,
                            styleConfig = styleConfig,
                            includeLargeTiles = includeLargeTiles,
                            previousAssets = previousAssets,
                        )
                    }
                }

                EndpointKind.ANTHROPIC_MESSAGES -> {
                    var rawResp = callAnthropicMessagesSvg(
                        endpointUrl = resolved.primaryUrl,
                        apiKey = aiConfig.apiKey.trim(),
                        modelName = resolved.effectiveModel,
                        skillMd = skillMd,
                        appLabel = appLabel,
                        packageName = packageName,
                        mode = targetMode,
                        history = history,
                        userInstruction = effectiveUserPrompt,
                        currentAttachments = currentAttachments,
                        origBase64Png = origBase64,
                        colorHint = colorHint,
                        includeLargeTiles = includeLargeTiles,
                    )
                    if (!hasRenderableSvgOrImage(rawResp)) {
                        val retryHistory = history +
                            AiHistoryTurn(true, effectiveUserPrompt, attachments = currentAttachments) +
                            AiHistoryTurn(false, "", rawResp)
                        rawResp = callAnthropicMessagesSvg(
                            endpointUrl = resolved.primaryUrl,
                            apiKey = aiConfig.apiKey.trim(),
                            modelName = resolved.effectiveModel,
                            skillMd = skillMd,
                            appLabel = appLabel,
                            packageName = packageName,
                            mode = targetMode,
                            history = retryHistory,
                            userInstruction = svgMissingRetryPrompt,
                            currentAttachments = emptyList(),
                            origBase64Png = origBase64,
                            colorHint = colorHint,
                            includeLargeTiles = includeLargeTiles,
                        )
                    }
                    parseSvgOrInlineImageResult(
                        context = context,
                        composer = composer,
                        rawResp = rawResp,
                        targetMode = targetMode,
                        styleConfig = styleConfig,
                        includeLargeTiles = includeLargeTiles,
                        previousAssets = previousAssets,
                    )
                }

                EndpointKind.OPENAI_IMAGES -> {
                    val userImgBytes = currentAttachments.firstOrNull { it.isImage && it.hasBinaryPayload() }
                        ?.resolveRawBytes()
                    val refBytes = userImgBytes ?: if (latestPreviewOrNull != null && !latestPreviewOrNull.isRecycled && history.isNotEmpty()) {
                        bitmapToPngBytes(latestPreviewOrNull)
                    } else {
                        origBytes
                    }
                    val bmp = callOpenAiImagesApi(
                        primaryUrl = resolved.primaryUrl,
                        fallbackGenUrl = resolved.fallbackImageGenUrl,
                        apiKey = aiConfig.apiKey.trim(),
                        modelName = resolved.effectiveModel,
                        skillMd = skillMd,
                        appLabel = appLabel,
                        packageName = packageName,
                        mode = targetMode,
                        history = history,
                        userInstruction = buildTextWithFileAttachments(effectiveUserPrompt, currentAttachments),
                        pngBytes = refBytes,
                        colorHint = colorHint,
                    )
                    val updated = try {
                        composer.composeFromCloudRedraw(
                            aiBitmap = bmp,
                            alreadyTransparentForeground = false,
                            targetMode = targetMode,
                            baseBundle = null,
                            config = styleConfig,
                            includeLargeTiles = includeLargeTiles,
                        )
                    } catch (t: Throwable) {
                        bmp.recycle()
                        throw t
                    }
                    CloudRedrawResult(updated, bmp, false, "已按要求生成${targetMode.title}", "")
                }

                EndpointKind.GEMINI_NATIVE -> {
                    callGeminiChatApi(
                        context = context,
                        composer = composer,
                        endpointUrl = resolved.primaryUrl,
                        apiKey = aiConfig.apiKey.trim(),
                        modelName = resolved.effectiveModel,
                        skillMd = skillMd,
                        appLabel = appLabel,
                        packageName = packageName,
                        mode = targetMode,
                        history = history,
                        userInstruction = effectiveUserPrompt,
                        currentAttachments = currentAttachments,
                        origBase64Png = origBase64,
                        colorHint = colorHint,
                        styleConfig = styleConfig,
                        includeLargeTiles = includeLargeTiles,
                        previousAssets = previousAssets,
                    )
                }
            }
        } finally {
            tempLoadedPreview?.recycle()
        }
    }

    private fun bitmapToPngBytes(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun extractDominantHexHint(bmp: Bitmap): String {
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return ""
        return runCatching {
            val safeBmp = SafeBitmaps.ensureSoftwareArgb(bmp, recycleInputIfConverted = false)
            val w = safeBmp.width
            val h = safeBmp.height
            val allPx = IntArray(w * h)
            safeBmp.getPixels(allPx, 0, w, 0, 0, w, h)
            if (safeBmp !== bmp) safeBmp.recycle()

            class ColorBucket(var count: Int = 0, var sumR: Long = 0, var sumG: Long = 0, var sumB: Long = 0) {
                fun toHex(): String {
                    val c = count.coerceAtLeast(1)
                    val r = (sumR / c).toInt().coerceIn(0, 255)
                    val g = (sumG / c).toInt().coerceIn(0, 255)
                    val b = (sumB / c).toInt().coerceIn(0, 255)
                    return String.format("#%02X%02X%02X", r, g, b)
                }
            }

            fun topHexInRegion(x0: Int, x1: Int, y0: Int, y1: Int, maxCount: Int): List<String> {
                val buckets = HashMap<Int, ColorBucket>()
                val step = maxOf(2, minOf(w, h) / 40)
                for (y in y0 until y1 step step) {
                    val ro = y * w
                    for (x in x0 until x1 step step) {
                        val px = allPx[ro + x]
                        if (Color.alpha(px) < 190) continue
                        val r = Color.red(px)
                        val g = Color.green(px)
                        val b = Color.blue(px)
                        val key = ((r / 20) shl 10) or ((g / 20) shl 5) or (b / 20)
                        val bkt = buckets.getOrPut(key) { ColorBucket() }
                        bkt.count++
                        bkt.sumR += r
                        bkt.sumG += g
                        bkt.sumB += b
                    }
                }
                return buckets.values
                    .sortedByDescending { it.count }
                    .take(maxCount)
                    .map { it.toHex() }
                    .distinct()
            }

            // Sample upper-outer safe zone [14%..74% Y] to capture true plate hue while avoiding bottom promo banners
            val plateHex = topHexInRegion(
                x0 = (w * 0.14f).toInt(),
                x1 = (w * 0.86f).toInt().coerceAtLeast(1),
                y0 = (h * 0.12f).toInt(),
                y1 = (h * 0.28f).toInt().coerceAtLeast(1),
                maxCount = 2,
            )
            val coreHex = topHexInRegion(
                x0 = (w * 0.24f).toInt(),
                x1 = (w * 0.76f).toInt().coerceAtLeast(1),
                y0 = (h * 0.24f).toInt(),
                y1 = (h * 0.74f).toInt().coerceAtLeast(1),
                maxCount = 3,
            )
            buildList {
                if (plateHex.isNotEmpty()) add("底板采样 ${plateHex.joinToString("/")}")
                if (coreHex.isNotEmpty()) add("中心主体采样 ${coreHex.joinToString("/")}")
            }.joinToString("；")
        }.getOrDefault("")
    }

    /**
     * Detects genuine edge-bleeding brand geometry on the unmasked 240×240 viewport (e.g. Steam's
     * left-entering mechanical crank arm or bottom-bleeding mascot busts) while ignoring full-width
     * promo banners and corner badges, giving the LLM an explicit measured instruction not to chop
     * bleeding limbs inside the [44..196] safe zone.
     */
    private fun detectOriginalEdgeBleedHint(bmp: Bitmap): String {
        if (bmp.isRecycled || bmp.width < 32 || bmp.height < 32) return ""
        return runCatching {
            val n = 120
            val scaled = if (bmp.width == n && bmp.height == n) bmp else Bitmap.createScaledBitmap(bmp, n, n, true)
            val px = IntArray(n * n)
            scaled.getPixels(px, 0, n, 0, 0, n, n)
            if (scaled !== bmp) scaled.recycle()

            class BgBucket(var count: Int = 0, var sumR: Long = 0, var sumG: Long = 0, var sumB: Long = 0)
            val buckets = HashMap<Int, BgBucket>()
            var opaqueRim = 0
            fun samplePlate(x: Int, y: Int) {
                val c = px[y * n + x]
                if (Color.alpha(c) < 185) return
                opaqueRim++
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                val key = ((r / 18) shl 10) or ((g / 18) shl 5) or (b / 18)
                val bkt = buckets.getOrPut(key) { BgBucket() }
                bkt.count++; bkt.sumR += r; bkt.sumG += g; bkt.sumB += b
            }
            for (i in 14 until n - 14 step 3) {
                samplePlate(i, 6); samplePlate(i, 10)
                samplePlate(6, i); samplePlate(n - 7, i)
            }
            val transparentBg = opaqueRim < 8
            val best = buckets.values.maxByOrNull { it.count }
            val bgR = if (!transparentBg && best != null && best.count > 0) best.sumR.toFloat() / best.count else 0f
            val bgG = if (!transparentBg && best != null && best.count > 0) best.sumG.toFloat() / best.count else 0f
            val bgB = if (!transparentBg && best != null && best.count > 0) best.sumB.toFloat() / best.count else 0f

            fun isFg(x: Int, y: Int): Boolean {
                val c = px[y * n + x]
                if (Color.alpha(c) < 140) return false
                if (transparentBg) return true
                val dr = Color.red(c) - bgR
                val dg = Color.green(c) - bgG
                val db = Color.blue(c) - bgB
                return sqrt(0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db) > 36f
            }

            var leftRim = 0; var leftInner = 0; var leftMinY = n; var leftMaxY = -1
            var rightRim = 0; var rightInner = 0; var rightMinY = n; var rightMaxY = -1
            for (y in 12 until n - 12) {
                if ((0..2).any { isFg(it, y) }) {
                    leftRim++
                    if (y < leftMinY) leftMinY = y; if (y > leftMaxY) leftMaxY = y
                    if ((5..11).any { isFg(it, y) }) leftInner++
                }
                if (((n - 3) until n).any { isFg(it, y) }) {
                    rightRim++
                    if (y < rightMinY) rightMinY = y; if (y > rightMaxY) rightMaxY = y
                    if (((n - 12) until (n - 5)).any { isFg(it, y) }) rightInner++
                }
            }

            var topRim = 0; var topInner = 0
            var botRim = 0; var botInner = 0
            for (x in 14 until n - 14) {
                if ((0..2).any { isFg(x, it) }) {
                    topRim++
                    if ((5..11).any { isFg(x, it) }) topInner++
                }
                if (((n - 3) until n).any { isFg(x, it) }) {
                    botRim++
                    if (((n - 12) until (n - 5)).any { isFg(x, it) }) botInner++
                }
            }

            val isLowerPromoSideRibbons = leftMinY > (n * 0.54f).toInt() && rightMinY > (n * 0.54f).toInt() && botRim >= 52
            val leftValid = !isLowerPromoSideRibbons && leftRim in 6..66 && leftInner >= (leftRim * 0.65f).toInt() && leftMaxY >= 34
            val rightValid = !isLowerPromoSideRibbons && rightRim in 6..66 && rightInner >= (rightRim * 0.65f).toInt() && rightMaxY >= 34
            // Exclude full-width bottom promo banners (botRim > 68 out of 92) and require upward continuation
            val botValid = botRim in 14..66 && botInner >= (botRim * 0.65f).toInt() && topRim < 18
            val topValid = topRim in 10..62 && topInner >= (topRim * 0.65f).toInt() && botRim < 18

            // Reject 4-edge full-bleed framed illustrations
            if (leftRim > 60 && rightRim > 60 && topRim > 60 && botRim > 60) return@runCatching ""

            val dirs = ArrayList<String>(2)
            val coords = ArrayList<String>(2)
            if (leftValid) {
                dirs.add("左侧（约 y=${leftMinY * 2}..${leftMaxY * 2}）")
                coords.add("x ≤ 0（建议延伸至 x = -6，并顺沿原连杆斜率外推 y 坐标）")
            }
            if (rightValid) {
                dirs.add("右侧（约 y=${rightMinY * 2}..${rightMaxY * 2}）")
                coords.add("x ≥ 240（建议延伸至 x = 246）")
            }
            if (botValid) {
                dirs.add("底部")
                coords.add("y ≥ 240（建议延伸至 y = 246）")
            }
            if (topValid) {
                dirs.add("顶部")
                coords.add("y ≤ 0（建议延伸至 y = -6）")
            }
            if (dirs.isEmpty()) return@runCatching ""
            "【原图贴边出血实测（必读）】：实测原图前景主体在 ${dirs.joinToString("、")} 直接穿出图标边界出血！重绘时该延伸部件必须顺沿原有角度与曲率一路贯通直达画布外边界（${coords.joinToString("；")}），严禁受 [44..196] 安全区限制在画布半空垂直/水平一刀截断！若使用 `<mask>` 或 `<clipPath>`，其范围必须设为 `x=\"-12\" y=\"-12\" width=\"264\" height=\"264\"` 以免腰斩出血段。"
        }.getOrDefault("")
    }

    private fun rdpSimplifyPoints(pts: List<Pair<Float, Float>>, eps: Float): List<Pair<Float, Float>> {
        if (pts.size < 3) return pts
        val (x1, y1) = pts.first()
        val (x2, y2) = pts.last()
        val dx = x2 - x1
        val dy = y2 - y1
        val denom = hypot(dx, dy)
        var maxDist = -1f
        var splitIdx = -1
        for (i in 1 until pts.size - 1) {
            val (px, py) = pts[i]
            val d = if (denom < 1e-5f) {
                hypot(px - x1, py - y1)
            } else {
                abs(dy * px - dx * py + x2 * y1 - y2 * x1) / denom
            }
            if (d > maxDist) {
                maxDist = d
                splitIdx = i
            }
        }
        return if (maxDist > eps && splitIdx > 0) {
            val left = rdpSimplifyPoints(pts.subList(0, splitIdx + 1), eps)
            val right = rdpSimplifyPoints(pts.subList(splitIdx, pts.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(pts.first(), pts.last())
        }
    }

    /**
     * Extracts a compact 240×240 Ramer-Douglas-Peucker foreground contour skeleton (`evenodd` subpaths)
     * for text-only models (such as `deepseek-flash`), stripping bottom full-width promo banners and
     * isolated outer-corner promo badges so the model preserves true brand geometry without vision blocks.
     */
    private fun extractSvgContourReference(bmp: Bitmap): String {
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return ""
        return runCatching {
            val n = 120
            val scaled = if (bmp.width == n && bmp.height == n) {
                bmp
            } else {
                Bitmap.createScaledBitmap(bmp, n, n, true)
            }
            val pixels = IntArray(n * n)
            scaled.getPixels(pixels, 0, n, 0, 0, n, n)
            if (scaled !== bmp) scaled.recycle()

            class BorderBucket(var count: Int = 0, var sumR: Long = 0, var sumG: Long = 0, var sumB: Long = 0)
            val borderBuckets = HashMap<Int, BorderBucket>()
            var opaqueBorderSamples = 0

            fun sampleBorderPixel(x: Int, y: Int) {
                val c = pixels[y * n + x]
                if (Color.alpha(c) < 180) return
                opaqueBorderSamples++
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val key = ((r / 16) shl 10) or ((g / 16) shl 5) or (b / 16)
                val bkt = borderBuckets.getOrPut(key) { BorderBucket() }
                bkt.count++
                bkt.sumR += r
                bkt.sumG += g
                bkt.sumB += b
            }

            val sideXs = intArrayOf(10, 13, n - 14, n - 11)
            for (y in 10 until (n * 0.72f).toInt() step 3) {
                for (x in sideXs) sampleBorderPixel(x, y)
            }
            for (x in 16 until n - 16 step 4) {
                sampleBorderPixel(x, 10)
                sampleBorderPixel(x, 13)
            }

            val transparentBg = opaqueBorderSamples < 8
            var bgR = 0f
            var bgG = 0f
            var bgB = 0f
            if (!transparentBg) {
                val best = borderBuckets.values.maxByOrNull { it.count }
                if (best != null && best.count > 0) {
                    bgR = best.sumR.toFloat() / best.count
                    bgG = best.sumG.toFloat() / best.count
                    bgB = best.sumB.toFloat() / best.count
                }
            }

            val fg = BooleanArray(n * n)
            for (y in 0 until n) {
                val rowOff = y * n
                for (x in 0 until n) {
                    val c = pixels[rowOff + x]
                    if (Color.alpha(c) < 110) continue
                    if (transparentBg) {
                        fg[rowOff + x] = true
                    } else {
                        val dr = Color.red(c) - bgR
                        val dg = Color.green(c) - bgG
                        val db = Color.blue(c) - bgB
                        val dist = sqrt(0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db)
                        if (dist > 28f) {
                            fg[rowOff + x] = true
                        }
                    }
                }
            }

            // Strip full-width bottom promo banner rows ONLY when a real horizontal color jump separates them from the upper subject
            val bannerSpan = n - 28
            var bannerTopY = n
            for (y in (n - 7) downTo (n * 0.68f).toInt()) {
                val rowOff = y * n
                var hits = 0
                for (x in 14 until n - 14) {
                    if (fg[rowOff + x]) hits++
                }
                if (hits > bannerSpan * 0.74f) {
                    bannerTopY = y
                } else {
                    break
                }
            }
            if (bannerTopY < n) {
                val ya = (bannerTopY - 4).coerceAtLeast(0)
                val yb = (bannerTopY + 4).coerceAtMost(n - 1)
                var stepCols = 0; var totCols = 0
                for (x in 16 until n - 16) {
                    totCols++
                    val ca = pixels[ya * n + x]; val cb = pixels[yb * n + x]
                    val dr = Color.red(ca) - Color.red(cb)
                    val dg = Color.green(ca) - Color.green(cb)
                    val db = Color.blue(ca) - Color.blue(cb)
                    if (sqrt(0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db) > 28f) stepCols++
                }
                if (totCols > 0 && stepCols >= (totCols * 0.32f).toInt()) {
                    for (y in bannerTopY until n) {
                        val rowOff = y * n
                        for (x in 0 until n) fg[rowOff + x] = false
                    }
                }
            }

            fun traceMaskLoops(mask: BooleanArray, tagPrefix: String, maxLoops: Int): List<Pair<Float, String>> {
                val adj = HashMap<Int, MutableList<Int>>(1024)
                fun packPt(gx: Int, gy: Int): Int = (gx shl 8) or gy
                fun addEdge(p1: Int, p2: Int) {
                    adj.getOrPut(p1) { ArrayList(2) }.add(p2)
                }
                for (y in 1 until n - 1) {
                    val rowOff = y * n
                    for (x in 1 until n - 1) {
                        if (!mask[rowOff + x]) continue
                        if (!mask[(y - 1) * n + x]) addEdge(packPt(x, y), packPt(x + 1, y))
                        if (!mask[rowOff + x + 1]) addEdge(packPt(x + 1, y), packPt(x + 1, y + 1))
                        if (!mask[(y + 1) * n + x]) addEdge(packPt(x + 1, y + 1), packPt(x, y + 1))
                        if (!mask[rowOff + x - 1]) addEdge(packPt(x, y + 1), packPt(x, y))
                    }
                }
                val outLoops = ArrayList<Pair<Float, String>>()
                while (adj.isNotEmpty()) {
                    val start = adj.keys.first()
                    var curr = start
                    val rawLoop = ArrayList<Int>(64)
                    rawLoop.add(curr)
                    while (true) {
                        val nxtList = adj[curr]
                        if (nxtList.isNullOrEmpty()) {
                            adj.remove(curr)
                            break
                        }
                        val nxt = nxtList.removeAt(nxtList.lastIndex)
                        if (nxtList.isEmpty()) adj.remove(curr)
                        curr = nxt
                        if (curr == start) break
                        rawLoop.add(curr)
                    }
                    if (rawLoop.size >= 12) {
                        val pts240 = ArrayList<Pair<Float, Float>>(rawLoop.size + 1)
                        var sumX = 0f; var sumY = 0f
                        var minX = 240f; var maxX = 0f; var minY = 240f; var maxY = 0f
                        for (packed in rawLoop) {
                            val px = ((packed ushr 8) and 0xFF) * 2f
                            val py = (packed and 0xFF) * 2f
                            pts240.add(px to py)
                            sumX += px; sumY += py
                            if (px < minX) minX = px; if (px > maxX) maxX = px
                            if (py < minY) minY = py; if (py > maxY) maxY = py
                        }
                        var signedArea2 = 0f
                        val m = pts240.size
                        for (i in 0 until m) {
                            val (x1, y1) = pts240[i]
                            val (x2, y2) = pts240[(i + 1) % m]
                            signedArea2 += x1 * y2 - x2 * y1
                        }
                        val absArea = abs(signedArea2) * 0.5f
                        if (absArea >= 32f) {
                            val cx = sumX / m; val cy = sumY / m
                            val isCornerBadge = cy < 66f &&
                                (cx > 174f || cx < 66f) &&
                                (maxX >= 204f || minX <= 36f) &&
                                minY <= 36f &&
                                absArea < 2600f
                            if (!isCornerBadge) {
                                pts240.add(pts240[0])
                                val simplified = rdpSimplifyPoints(pts240, eps = 2.1f).dropLast(1)
                                if (simplified.size >= 3) {
                                    var sr = 0L; var sg = 0L; var sb = 0L; var sc = 0
                                    val gx0 = (minX.toInt() / 2).coerceIn(1, n - 2)
                                    val gx1 = (maxX.toInt() / 2).coerceIn(gx0, n - 2)
                                    val gy0 = (minY.toInt() / 2).coerceIn(1, n - 2)
                                    val gy1 = (maxY.toInt() / 2).coerceIn(gy0, n - 2)
                                    for (sy in gy0..gy1 step 2) {
                                        for (sx in gx0..gx1 step 2) {
                                            if (mask[sy * n + sx]) {
                                                val cc = pixels[sy * n + sx]
                                                sr += Color.red(cc); sg += Color.green(cc); sb += Color.blue(cc); sc++
                                            }
                                        }
                                    }
                                    val hex = if (sc > 0) String.format("#%02X%02X%02X", (sr / sc).toInt(), (sg / sc).toInt(), (sb / sc).toInt()) else ""
                                    val coords = simplified.joinToString(" ") { (x, y) -> "${x.roundToInt()},${y.roundToInt()}" }
                                    outLoops.add(absArea to "$tagPrefix($hex): M $coords Z")
                                }
                            }
                        }
                    }
                }
                outLoops.sortByDescending { it.first }
                return outLoops.take(maxLoops)
            }

            val mainLoops = traceMaskLoops(fg, "主体", 10)
            if (mainLoops.isEmpty()) return@runCatching ""
            val brightFeat = BooleanArray(n * n) { i ->
                if (!fg[i]) false else {
                    val c = pixels[i]
                    val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                    minOf(r, g, b) > 224 && maxOf(r, g, b) - minOf(r, g, b) < 28
                }
            }
            val darkFeat = BooleanArray(n * n) { i ->
                if (!fg[i]) false else {
                    val c = pixels[i]
                    (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) < 52f
                }
            }
            val innerLoops = (traceMaskLoops(brightFeat, "亮部/白笔画", 5) + traceMaskLoops(darkFeat, "暗部/五官细节", 4))
                .sortedByDescending { it.first }
                .take(6)
            val allSpecs = (mainLoops + innerLoops).joinToString("\n") { it.second }
            "\n【原图实测前景分层几何轮廓与采样色（240×240 坐标系，已剥离促销底栏与外缘角标；纯文本模式下必须严格忠实于各子路径的真实位置、比例与采样色，将其折线顶点升华为顺滑贝塞尔曲线 `C/Q` 与标准几何图元，严禁脱离此真实轮廓臆造无关图形）】\n$allSpecs"
        }.getOrDefault("")
    }

    private val DATA_IMAGE_B64_REGEX = Regex("""data:image/(?:png|jpeg|jpg|webp);base64,([A-Za-z0-9+/=\s]+)""", RegexOption.IGNORE_CASE)
    private val MARKDOWN_IMAGE_URL_REGEX = Regex("""!\[[^\]]*]\((https?://[^\s)]+)\)""", RegexOption.IGNORE_CASE)
    private val WEB_SEARCH_TRIGGER_KEYWORDS = listOf(
        "搜索", "联网", "网络", "官方", "原版", "官网", "检索", "查找", "official", "brand", "search",
    )

    private fun hasRenderableSvgOrImage(rawResp: String): Boolean {
        if (rawResp.contains("<svg", ignoreCase = true) && rawResp.contains("</svg>", ignoreCase = true)) return true
        if (DATA_IMAGE_B64_REGEX.containsMatchIn(rawResp)) return true
        if (MARKDOWN_IMAGE_URL_REGEX.containsMatchIn(rawResp)) return true
        return false
    }

    private fun shouldEnableWebSearch(userInstruction: String, history: List<AiHistoryTurn>): Boolean {
        val allUserTexts = buildList {
            add(userInstruction)
            for (t in history) {
                if (t.isUser) add(t.text)
            }
        }
        return allUserTexts.any { txt ->
            val lower = txt.lowercase()
            WEB_SEARCH_TRIGGER_KEYWORDS.any { kw -> lower.contains(kw) }
        }
    }

    private fun buildFollowUpTurnPrompt(
        mode: IconTargetMode,
        userInstruction: String,
        includeLargeTiles: Boolean,
        wantsSvg: Boolean = true,
    ): String {
        if (!wantsSvg) {
            return "当前适配类型：${mode.title} (${mode.name})\n用户最新要求：$userInstruction"
        }
        val slotProtocol = if (includeLargeTiles) {
            "请按最新要求继续修改（优先忠实还原官方原版，无官方多字矢量时居中放置官方单字/单图形核心标志，严禁伪造变形汉字）：若涉及全部尺寸，请依次完整输出四个独立代码块 `<svg data-slot=\"1x1\" viewBox=\"0 0 240 240\" ...>`、`<svg data-slot=\"2x1\" viewBox=\"0 0 820 240\" ...>`、`<svg data-slot=\"1x2\" viewBox=\"0 0 240 820\" ...>`、`<svg data-slot=\"2x2\" viewBox=\"0 0 704 704\" ...>`；若仅要求修改某一特定尺寸，请输出带对应 `data-slot` 与 `viewBox` 的 `<svg data-slot=\"...\">...</svg>`。严禁仅回复纯文字说明而不输出 `<svg>` 代码！"
        } else {
            "请基于之前的结果按最新要求继续修改，并直接输出完整的 `<svg data-slot=\"1x1\" viewBox=\"0 0 240 240\" width=\"240\" height=\"240\">...</svg>`，严禁仅回复纯文字说明！"
        }
        return "当前适配类型：${mode.title} (${mode.name})\n用户最新要求：$userInstruction\n$slotProtocol"
    }

    private suspend fun parseSvgOrInlineImageResult(
        context: Context,
        composer: UnifiedIconComposer,
        rawResp: String,
        targetMode: IconTargetMode,
        styleConfig: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
        previousAssets: CloudRedrawPreviousAssets? = null,
    ): CloudRedrawResult {
        val hasSvg = rawResp.contains("<svg", ignoreCase = true) && rawResp.contains("</svg>", ignoreCase = true)
        if (!hasSvg) {
            DATA_IMAGE_B64_REGEX.find(rawResp)?.groupValues?.getOrNull(1)?.let { rawB64 ->
                val cleanB64 = rawB64.replace("\\s".toRegex(), "")
                val decoded = runCatching {
                    val bytes = Base64.decode(cleanB64, Base64.DEFAULT)
                    SafeBitmaps.decodeByteArray(bytes, maxEdge = 1536)
                }.getOrNull()
                if (decoded != null) {
                    val updated = try {
                        composer.composeFromCloudRedraw(
                            aiBitmap = decoded,
                            alreadyTransparentForeground = false,
                            targetMode = targetMode,
                            baseBundle = null,
                            config = styleConfig,
                            includeLargeTiles = includeLargeTiles,
                        )
                    } catch (t: Throwable) {
                        decoded.recycle()
                        throw t
                    }
                    return CloudRedrawResult(updated, decoded, false, "已按要求生成${targetMode.title}", "")
                }
            }
            MARKDOWN_IMAGE_URL_REGEX.find(rawResp)?.groupValues?.getOrNull(1)?.let { imgUrl ->
                val decoded = try {
                    val (dlCode, bytes) = executeHttpBytes(Request.Builder().url(imgUrl).build())
                    if (dlCode in 200..299 && bytes.isNotEmpty()) {
                        SafeBitmaps.decodeByteArray(bytes, maxEdge = 1536)
                    } else {
                        null
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    currentCoroutineContext().ensureActive()
                    null
                }
                if (decoded != null) {
                    val updated = try {
                        composer.composeFromCloudRedraw(
                            aiBitmap = decoded,
                            alreadyTransparentForeground = false,
                            targetMode = targetMode,
                            baseBundle = null,
                            config = styleConfig,
                            includeLargeTiles = includeLargeTiles,
                        )
                    } catch (t: Throwable) {
                        decoded.recycle()
                        throw t
                    }
                    return CloudRedrawResult(updated, decoded, false, "已按要求生成${targetMode.title}", "")
                }
            }
        }
        val parsed = parseMultiSlotSvgsAndReply(rawResp, targetMode, hasPreviousAssets = previousAssets != null)
        return composeRenderedSvgResult(
            context = context,
            composer = composer,
            parsed = parsed,
            rawOutput = rawResp,
            targetMode = targetMode,
            styleConfig = styleConfig,
            includeLargeTiles = includeLargeTiles,
            previousAssets = previousAssets,
        )
    }

    private fun buildContextTurnHeader(
        appLabel: String,
        packageName: String,
        mode: IconTargetMode,
        wantsSvg: Boolean,
        includeLargeTiles: Boolean = false,
    ): String {
        if (wantsSvg) {
            val slotSpec = if (includeLargeTiles) {
                "当前处于四规格灵动图标模式（1×1 [240×240]、2×1 [820×240]、1×2 [240×820]、2×2 [704×704]）：\n" +
                    "1) 官方原版第一优先：请按四种规格分别检索并尽可能忠实复刻官方原版素材（1×1 优先还原 1:1 官方原版方形图标；2×1 优先还原接近 2:1 的官方原版横版组合标志；1×2 优先还原接近 1:2 的官方原版竖版/上下堆叠标志；2×2 优先还原 1:1 官方高细节完整版原版主视觉），仅在某规格确实找不到官方原版素材时再基于官方核心标志自行延展创作；\n" +
                    "2) 严守 ColorOS 居中裁切红线：2×1 (820×240) 手机仅显示中央 x∈[142..678]，所有非出血图形与右侧文字必须严守 x∈[210..608]、y∈[52..188]（最右端绝不超过 x=608！）；1×2 (240×820) 手机仅显示中央 y∈[142..678]，非出血图形与文字必须严守 x∈[48..192]、y∈[210..608]；2×2 (704×704) 非出血主体严守 [172..532]；穿框出血部件顺原斜率延伸直通对应画布极值（0 / 240 / 820 / 704）！\n" +
                    "3) 请依次完整输出全部四个独立的 `<svg data-slot=\"1x1\" viewBox=\"0 0 240 240\" width=\"240\" height=\"240\">...</svg>`、`<svg data-slot=\"2x1\" viewBox=\"0 0 820 240\" width=\"820\" height=\"240\">...</svg>`、`<svg data-slot=\"1x2\" viewBox=\"0 0 240 820\" width=\"240\" height=\"820\">...</svg>`、`<svg data-slot=\"2x2\" viewBox=\"0 0 704 704\" width=\"704\" height=\"704\">...</svg>`，可在代码块外附简短一句话说明。"
            } else {
                "请优先寻找并尽可能忠实还原符合 1:1 比例的官方原版应用图标（仅在找不到官方原版时再基于原图自行创作）；严格遵循系统提示词（仅针对当前「${mode.title}」样式的专属规范，与其他图标样式完全隔离）输出可渲染的完整 `<svg data-slot=\"1x1\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 240 240\" width=\"240\" height=\"240\">...</svg>`，可在代码块外附简短一句话说明。"
            }
            return "目标应用：$appLabel ($packageName)\n" +
                "当前目标图标样式：${mode.title} (${mode.name})\n" +
                slotSpec
        }
        val rasterFmtHint = when (mode) {
            IconTargetMode.DARK -> "Generate a crisp 1:1 flat-vector dark-mode app icon on a solid #0F0F0F background (edge-to-edge square, NO rounded outer frame, NO drop shadows). Prioritize 1:1 official icon assets; strip all promo banners/badges; keep closed marks within ~60% safe zone, EXCEPT any limb/rod/bust that bleeds off the original icon's left/right/bottom/top edge MUST extend all the way to the canvas border (NEVER leave a floating flat guillotine cut mid-air)."
            IconTargetMode.MONET -> "Generate a clean minimal monochrome #000000 1:1 icon glyph on a pure solid #FFFFFF background (NO outer rounded border, NO soft blur). Prioritize 1:1 official icon assets, strip all badges/banners, preserve crisp negative-space cutouts, and if the original mark has an edge-bleeding limb/rod/bust, extend it all the way to the canvas edge rather than chopping it flat inside the safe zone."
            IconTargetMode.ART_PLUS -> "Redesign in ColorOS 17 ART+ refined modern geometric 1:1 style: prioritize 1:1 official icon assets; strip all promo banners, corner badges, and drop shadows; fill 100% of the right-angle square canvas edge-to-edge with a natural vertical gradient background; keep closed marks optically centered, while any edge-bleeding limb/rod/bust (like Steam's left crank arm) MUST extend cleanly all the way to the canvas edge without a floating mid-air cut."
        }
        return "目标应用：$appLabel ($packageName)\n当前目标图标样式：${mode.title} (${mode.name})\n$rasterFmtHint"
    }

    private suspend fun callOpenAiChatSvg(
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        reasoningEffort: AiReasoningEffort,
        skillMd: String,
        appLabel: String,
        packageName: String,
        mode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        currentAttachments: List<CloudChatAttachment>,
        origBase64Png: String,
        colorHint: String,
        contourHintProvider: () -> String,
        includeLargeTiles: Boolean = false,
    ): String {
        val paletteLine = if (colorHint.isNotBlank()) "\n原图标提取主色参考：$colorHint" else ""

        fun buildMessages(allowVisionBlocks: Boolean): JSONArray {
            val contourLine = if (!allowVisionBlocks) contourHintProvider() else ""
            val messages = JSONArray()
            messages.put(JSONObject().apply {
                put("role", "system")
                put("content", skillMd)
            })

            fun buildOpenAiUserContent(
                textPrompt: String,
                includeOrigIcon: Boolean,
                atts: List<CloudChatAttachment>,
                includeBinaryPayloads: Boolean = true,
            ): Any {
                val fullText = buildTextWithFileAttachments(textPrompt, atts)
                if (!allowVisionBlocks) return fullText
                val imgPayloads = if (includeBinaryPayloads) {
                    atts.mapNotNull { att ->
                        if (!att.isImage) null
                        else att.resolveBase64Data().takeIf { it.isNotEmpty() }?.let { att.mimeType to it }
                    }
                } else {
                    emptyList()
                }
                if (!includeOrigIcon && imgPayloads.isEmpty()) return fullText
                return JSONArray().apply {
                    put(JSONObject().put("type", "text").put("text", fullText))
                    if (includeOrigIcon) {
                        put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64,$origBase64Png")))
                    }
                    for ((mime, b64) in imgPayloads) {
                        put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:$mime;base64,$b64")))
                    }
                }
            }

            if (history.isEmpty()) {
                messages.put(JSONObject().apply {
                    put("role", "user")
                    put(
                        "content",
                        buildOpenAiUserContent(
                            "${buildContextTurnHeader(appLabel, packageName, mode, true, includeLargeTiles)}$paletteLine$contourLine\n\n用户要求：$userInstruction",
                            includeOrigIcon = true,
                            atts = currentAttachments,
                        ),
                    )
                })
            } else {
                val binaryTurnIndices = recentBinaryAttachmentTurnIndices(history)
                var attachedImage = false
                for ((turnIdx, turn) in history.withIndex()) {
                    if (turn.isUser) {
                        val includeOrig = !attachedImage
                        if (includeOrig) attachedImage = true
                        val prefix = if (includeOrig) {
                            "${buildContextTurnHeader(appLabel, packageName, mode, true, includeLargeTiles)}$paletteLine$contourLine\n\n用户要求：${turn.text}"
                        } else {
                            turn.text
                        }
                        messages.put(JSONObject().apply {
                            put("role", "user")
                            put(
                                "content",
                                buildOpenAiUserContent(
                                    prefix,
                                    includeOrigIcon = includeOrig,
                                    atts = turn.attachments,
                                    includeBinaryPayloads = turnIdx in binaryTurnIndices,
                                ),
                            )
                        })
                    } else if (turn.rawModelSvgOrReply.isNotBlank()) {
                        messages.put(JSONObject().put("role", "assistant").put("content", turn.rawModelSvgOrReply))
                    }
                }
                messages.put(JSONObject().apply {
                    put("role", "user")
                    put(
                        "content",
                        buildOpenAiUserContent(
                            buildFollowUpTurnPrompt(mode, userInstruction, includeLargeTiles, wantsSvg = true),
                            includeOrigIcon = false,
                            atts = currentAttachments,
                        ),
                    )
                })
            }
            return messages
        }

        val lowerUrl = endpointUrl.lowercase()
        val lowerModel = modelName.trim().lowercase()
        val isDeepSeek = lowerUrl.contains("api.deepseek.com") || lowerModel.contains("deepseek")
        val modelEndpointKey = "$lowerUrl|$lowerModel"
        val isLegacyTextOnlyDeepSeek = isDeepSeek && !lowerModel.contains("vl") && (
            lowerModel.contains("deepseek-chat") ||
                lowerModel.contains("deepseek-reasoner") ||
                lowerModel.contains("deepseek-coder") ||
                lowerModel.contains("deepseek-v3") ||
                lowerModel.contains("deepseek-r1")
            )
        val isKnownTextOnly = isLegacyTextOnlyDeepSeek || modelEndpointKey in confirmedTextOnlyModels
        val defaultOmitTemp = isDeepSeek ||
            lowerModel.startsWith("o1") ||
            lowerModel.startsWith("o3") ||
            lowerModel.startsWith("o4") ||
            lowerModel.startsWith("gpt-5") ||
            lowerModel.startsWith("gpt-6")

        fun applyReasoningFields(target: JSONObject) {
            if (isDeepSeek) {
                when (reasoningEffort) {
                    AiReasoningEffort.DISABLED -> target.put("thinking", JSONObject().put("type", "disabled"))
                    AiReasoningEffort.FOLLOW_MODEL -> {
                        if (lowerModel.contains("flash")) {
                            target.put("reasoning_effort", "low")
                        }
                    }
                    AiReasoningEffort.LOW -> target.put("reasoning_effort", "low")
                    AiReasoningEffort.MEDIUM -> target.put("reasoning_effort", "medium")
                    AiReasoningEffort.HIGH -> target.put("reasoning_effort", "high")
                }
            } else {
                when (reasoningEffort) {
                    AiReasoningEffort.FOLLOW_MODEL -> Unit
                    AiReasoningEffort.DISABLED -> target.put("reasoning_effort", "none")
                    AiReasoningEffort.LOW -> target.put("reasoning_effort", "low")
                    AiReasoningEffort.MEDIUM -> target.put("reasoning_effort", "medium")
                    AiReasoningEffort.HIGH -> target.put("reasoning_effort", "high")
                }
            }
        }

        suspend fun sendChatPayload(
            allowVisionBlocks: Boolean,
            includeTemperature: Boolean,
            includeReasoning: Boolean,
            includeMaxTokens: Boolean,
            streamSse: Boolean,
        ): Pair<Int, String> {
            val bodyJson = JSONObject().apply {
                put("model", modelName)
                if (includeTemperature) {
                    put("temperature", 0.25)
                }
                if (includeMaxTokens && isDeepSeek) {
                    put("max_tokens", 24576)
                }
                if (includeReasoning) {
                    applyReasoningFields(this)
                }
                if (streamSse) {
                    put("stream", true)
                }
                put("messages", buildMessages(allowVisionBlocks))
            }
            val reqBuilder = Request.Builder()
                .url(endpointUrl)
                .header("Authorization", "Bearer $apiKey")
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
            if (streamSse) {
                reqBuilder.header("Accept", "text/event-stream, application/json")
            }
            val req = reqBuilder
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            if (!streamSse) {
                return executeHttpString(req)
            }
            return executeHttpWithRetry(req) { resp ->
                if (resp.code !in 200..299) {
                    resp.code to resp.body?.string().orEmpty()
                } else {
                    val ct = resp.header("Content-Type").orEmpty().lowercase()
                    if (ct.contains("text/event-stream")) {
                        val reader = resp.body?.charStream()?.buffered()
                        val streamed = if (reader != null) reader.use { extractChatContentFromSse(it) } else ""
                        resp.code to ("\u0000SSE_PARSED\u0000" + streamed)
                    } else {
                        resp.code to resp.body?.string().orEmpty()
                    }
                }
            }
        }

        fun extractContentFromChatBody(rawBody: String): String {
            if (rawBody.startsWith("\u0000SSE_PARSED\u0000")) {
                return rawBody.removePrefix("\u0000SSE_PARSED\u0000")
            }
            if (looksLikeSseStream(rawBody)) {
                return rawBody.reader().buffered().use { extractChatContentFromSse(it) }
            }
            val rootObj = JSONObject(rawBody)
            if (rootObj.has("error") && !rootObj.has("choices")) {
                throw IOException(extractApiErrorMsg(rawBody))
            }
            val msgObj = rootObj.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?: throw IOException("API 未返回有效的 choices 消息结构")
            val contentAny = msgObj.opt("content")
            return if (contentAny is JSONArray) {
                buildString {
                    for (i in 0 until contentAny.length()) {
                        val item = contentAny.optJSONObject(i) ?: continue
                        append(item.optCleanString("text"))
                        item.optJSONObject("image_url")?.optCleanString("url")?.takeIf { it.isNotEmpty() }?.let { u ->
                            append("\n![]($u)\n")
                        }
                    }
                }
            } else {
                msgObj.optCleanString("content")
            }
        }

        var useVision = !isKnownTextOnly
        var useTemp = !defaultOmitTemp
        var useReasoning = reasoningEffort != AiReasoningEffort.FOLLOW_MODEL || (isDeepSeek && lowerModel.contains("flash"))
        var useMaxTokens = isDeepSeek
        var useStream = true

        var (code, respText) = sendChatPayload(
            allowVisionBlocks = useVision,
            includeTemperature = useTemp,
            includeReasoning = useReasoning,
            includeMaxTokens = useMaxTokens,
            streamSse = useStream,
        )

        for (retryStep in 0 until 3) {
            if (code !in 400..422) break
            val lowerErr = respText.lowercase()
            var changed = false
            if (useStream && lowerErr.contains("stream")) {
                useStream = false
                changed = true
            }
            if (useReasoning && (
                    lowerErr.contains("reasoning") ||
                        lowerErr.contains("thinking") ||
                        lowerErr.contains("effort") ||
                        lowerErr.contains("unrecognized") ||
                        lowerErr.contains("extra_forbidden") ||
                        lowerErr.contains("unknown field")
                    )
            ) {
                useReasoning = false
                changed = true
            }
            if (useMaxTokens && lowerErr.contains("max_tokens")) {
                useMaxTokens = false
                changed = true
            }
            if (useTemp && lowerErr.contains("temperature")) {
                useTemp = false
                changed = true
            }
            if (useVision && (
                    lowerErr.contains("image_url") ||
                        lowerErr.contains("vision") ||
                        lowerErr.contains("multimodal") ||
                        lowerErr.contains("expected a string") ||
                        lowerErr.contains("unknown variant") ||
                        lowerErr.contains("invalid type: sequence") ||
                        lowerErr.contains("deserialize")
                    )
            ) {
                confirmedTextOnlyModels.add(modelEndpointKey)
                useVision = false
                changed = true
            }
            if (!changed) break
            val fallback = sendChatPayload(
                allowVisionBlocks = useVision,
                includeTemperature = useTemp,
                includeReasoning = useReasoning,
                includeMaxTokens = useMaxTokens,
                streamSse = useStream,
            )
            code = fallback.first
            respText = fallback.second
        }

        if (code !in 200..299) {
            val errMsg = extractApiErrorMsg(respText)
            val lower = errMsg.lowercase()
            if (lower.contains("model not exist") || lower.contains("model_not_found") || lower.contains("does not exist")) {
                throw IllegalStateException("模型「$modelName」不存在，请在「云端 AI 服务 - 模型」中获取或选择可用模型")
            }
            throw IllegalStateException("API 请求失败 (HTTP $code): $errMsg")
        }

        val parsedContent = extractContentFromChatBody(respText)
        // Guard against OpenAI-compatible proxies silently stripping `image_url` for text-only backends
        if (useVision && !parsedContent.contains("<svg", ignoreCase = true) && (
                parsedContent.contains("无法查看") ||
                    parsedContent.contains("看不到图片") ||
                    parsedContent.contains("cannot view") ||
                    parsedContent.contains("can't see the image")
                )
        ) {
            confirmedTextOnlyModels.add(modelEndpointKey)
            val textRetry = sendChatPayload(
                allowVisionBlocks = false,
                includeTemperature = useTemp,
                includeReasoning = useReasoning,
                includeMaxTokens = useMaxTokens,
                streamSse = useStream,
            )
            if (textRetry.first in 200..299) {
                return extractContentFromChatBody(textRetry.second)
            }
        }
        return parsedContent
    }

    private fun looksLikeSseStream(raw: String): Boolean {
        val t = raw.trimStart()
        return t.startsWith("data:") || t.startsWith("event:") || t.startsWith(":") || t.startsWith("id:") || t.startsWith("retry:")
    }

    private fun ssePayloads(reader: BufferedReader): Sequence<String> = sequence {
        val data = ArrayList<String>()
        var hasData = false
        while (true) {
            val line = reader.readLine() ?: break
            if (line.startsWith(":")) {
                // Valid W3C SSE comment / heartbeat line (e.g. ": keep-alive" or ":")
                continue
            }
            if (line.isEmpty()) {
                if (hasData) {
                    yield(data.joinToString("\n"))
                    data.clear()
                    hasData = false
                }
                continue
            }
            val colon = line.indexOf(':')
            val field = if (colon >= 0) line.substring(0, colon) else line
            val value = if (colon >= 0) {
                val after = line.substring(colon + 1)
                if (after.startsWith(" ")) after.substring(1) else after
            } else {
                ""
            }
            if (field == "data") {
                data.add(value)
                hasData = true
            }
            // Non-data SSE fields (event:, id:, retry:) are accepted & ignored without emitting payloads.
        }
        if (hasData) yield(data.joinToString("\n"))
    }

    private fun extractChatContentFromSse(reader: BufferedReader): String {
        val text = StringBuilder()
        var finished = false
        for (payload in ssePayloads(reader)) {
            val trimmed = payload.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed == "[DONE]") {
                finished = true
                break
            }
            val obj = try {
                JSONObject(trimmed)
            } catch (e: Exception) {
                throw IOException("流式响应数据帧损坏，请重试", e)
            }
            if (obj.has("error")) throw IOException(extractApiErrorMsg(trimmed))
            val choices = obj.optJSONArray("choices")
            if (choices == null || choices.length() == 0) continue
            val choice = choices.optJSONObject(0) ?: continue
            val reason = choice.optCleanString("finish_reason")
            if (reason == "length" || reason == "content_filter") throw IOException("模型输出未完成（$reason）")
            if (reason.isNotBlank()) finished = true
            val delta = choice.optJSONObject("delta")?.optCleanString("content").orEmpty()
            if (delta.isNotEmpty()) text.append(delta)
            else choice.optJSONObject("message")?.let { text.append(it.optCleanString("content")) }
        }
        if (!finished) {
            throw IOException("流式响应提前中断，请重试")
        }
        return text.toString()
    }

    private fun extractResponsesFromSse(reader: BufferedReader): Pair<JSONObject?, String> {
        var completed: JSONObject? = null
        var finished = false
        val text = StringBuilder()
        for (payload in ssePayloads(reader)) {
            val trimmed = payload.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed == "[DONE]") {
                finished = true
                break
            }
            val obj = try {
                JSONObject(trimmed)
            } catch (e: Exception) {
                throw IOException("流式响应数据帧损坏，请重试", e)
            }
            if (obj.has("error") && !obj.has("type")) throw IOException(extractApiErrorMsg(trimmed))
            when (obj.optCleanString("type")) {
                "error", "response.failed", "response.incomplete" -> throw IOException("模型响应未完成，请重试")
                "response.completed" -> {
                    completed = obj.optJSONObject("response")
                    finished = true
                }
                "response.output_text.delta" -> text.append(obj.optCleanString("delta"))
                else -> if (obj.optCleanString("object") == "response" && obj.optCleanString("status") == "completed") {
                    completed = obj
                    finished = true
                }
            }
        }
        if (!finished && completed == null) {
            throw IOException("流式响应提前中断，请重试")
        }
        return completed to text.toString()
    }

    private suspend fun callOpenAiResponsesApi(
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        reasoningEffort: AiReasoningEffort,
        skillMd: String,
        appLabel: String,
        packageName: String,
        mode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        currentAttachments: List<CloudChatAttachment>,
        origBase64Png: String,
        colorHint: String,
        contourHintProvider: () -> String,
        includeLargeTiles: Boolean = false,
    ): Pair<String, Bitmap?> {
        val paletteLine = if (colorHint.isNotBlank()) "\n原图标提取主色参考：$colorHint" else ""

        fun buildInputArr(allowVisionBlocks: Boolean): JSONArray {
            val contourLine = if (!allowVisionBlocks) contourHintProvider() else ""
            fun buildInputUserBlock(
                textPrompt: String,
                includeOrigIcon: Boolean,
                atts: List<CloudChatAttachment>,
                includeBinaryPayloads: Boolean = true,
            ): JSONObject {
                val fullText = buildTextWithFileAttachments(textPrompt, atts)
                val contentArr = JSONArray().apply {
                    put(JSONObject().put("type", "input_text").put("text", fullText))
                    if (allowVisionBlocks) {
                        if (includeOrigIcon) {
                            put(JSONObject().put("type", "input_image").put("image_url", "data:image/png;base64,$origBase64Png"))
                        }
                        if (includeBinaryPayloads) {
                            for (att in atts) {
                                if (att.isImage) {
                                    val b64 = att.resolveBase64Data()
                                    if (b64.isNotEmpty()) {
                                        put(JSONObject().put("type", "input_image").put("image_url", "data:${att.mimeType};base64,$b64"))
                                    }
                                }
                            }
                        }
                    }
                }
                return JSONObject().put("role", "user").put("content", contentArr)
            }

            val inputArr = JSONArray()
            if (history.isEmpty()) {
                inputArr.put(
                    buildInputUserBlock(
                        "${buildContextTurnHeader(appLabel, packageName, mode, true, includeLargeTiles)}$paletteLine$contourLine\n\n用户要求：$userInstruction",
                        includeOrigIcon = true,
                        atts = currentAttachments,
                    ),
                )
            } else {
                val binaryTurnIndices = recentBinaryAttachmentTurnIndices(history)
                var attachedImg = false
                for ((turnIdx, turn) in history.withIndex()) {
                    if (turn.isUser) {
                        val includeOrig = !attachedImg
                        if (includeOrig) attachedImg = true
                        val prefix = if (includeOrig) {
                            "${buildContextTurnHeader(appLabel, packageName, mode, true, includeLargeTiles)}$paletteLine$contourLine\n\n用户要求：${turn.text}"
                        } else {
                            turn.text
                        }
                        inputArr.put(
                            buildInputUserBlock(
                                prefix,
                                includeOrigIcon = includeOrig,
                                atts = turn.attachments,
                                includeBinaryPayloads = turnIdx in binaryTurnIndices,
                            ),
                        )
                    } else if (turn.rawModelSvgOrReply.isNotBlank()) {
                        inputArr.put(
                            JSONObject()
                                .put("role", "assistant")
                                .put("content", JSONArray().put(JSONObject().put("type", "output_text").put("text", turn.rawModelSvgOrReply))),
                        )
                    }
                }
                inputArr.put(
                    buildInputUserBlock(
                        buildFollowUpTurnPrompt(mode, userInstruction, includeLargeTiles, wantsSvg = true),
                        includeOrigIcon = false,
                        atts = currentAttachments,
                    ),
                )
            }
            return inputArr
        }

        val wantsWebSearch = shouldEnableWebSearch(userInstruction, history)
        val effortValue = when (reasoningEffort) {
            AiReasoningEffort.FOLLOW_MODEL -> null
            AiReasoningEffort.DISABLED -> "none"
            AiReasoningEffort.LOW -> "low"
            AiReasoningEffort.MEDIUM -> "medium"
            AiReasoningEffort.HIGH -> "high"
        }

        suspend fun executeResponsesCall(
            allowVisionBlocks: Boolean,
            withWebSearch: Boolean,
            streamSse: Boolean,
            withReasoning: Boolean,
        ): Pair<Int, String> {
            val payload = JSONObject().apply {
                put("model", modelName)
                put("instructions", skillMd)
                put("input", buildInputArr(allowVisionBlocks))
                if (withReasoning && effortValue != null) {
                    put("reasoning", JSONObject().put("effort", effortValue))
                }
                if (streamSse) {
                    put("stream", true)
                }
                if (withWebSearch) {
                    put("tools", JSONArray().put(JSONObject().put("type", "web_search")))
                }
            }
            val reqBuilder = Request.Builder()
                .url(endpointUrl)
                .header("Authorization", "Bearer $apiKey")
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
            if (streamSse) {
                reqBuilder.header("Accept", "text/event-stream, application/json")
            }
            val req = reqBuilder
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            return executeHttpString(req)
        }

        var useVision = true
        var useSearch = wantsWebSearch
        var useStream = true
        var useReasoning = effortValue != null
        var (code, respText) = executeResponsesCall(
            allowVisionBlocks = useVision,
            withWebSearch = useSearch,
            streamSse = useStream,
            withReasoning = useReasoning,
        )
        if (code in 400..422 && useReasoning) {
            val lowerErr = respText.lowercase()
            if (lowerErr.contains("reasoning") || lowerErr.contains("effort") || lowerErr.contains("unsupported")) {
                useReasoning = false
                val retry = executeResponsesCall(allowVisionBlocks = useVision, withWebSearch = useSearch, streamSse = useStream, withReasoning = false)
                code = retry.first
                respText = retry.second
            }
        }
        if (code in 400..422 && useStream && respText.lowercase().contains("stream")) {
            useStream = false
            val retry = executeResponsesCall(allowVisionBlocks = useVision, withWebSearch = useSearch, streamSse = false, withReasoning = useReasoning)
            code = retry.first
            respText = retry.second
        }
        if (code !in 200..299 && useSearch) {
            delay(250L)
            useSearch = false
            val retry = executeResponsesCall(allowVisionBlocks = useVision, withWebSearch = false, streamSse = useStream, withReasoning = useReasoning)
            code = retry.first
            respText = retry.second
        }
        if (code in 400..422 && useVision) {
            val lowerErr = respText.lowercase()
            if (lowerErr.contains("input_image") || lowerErr.contains("vision") || lowerErr.contains("multimodal")) {
                useVision = false
                val retry = executeResponsesCall(allowVisionBlocks = false, withWebSearch = useSearch, streamSse = useStream, withReasoning = useReasoning)
                code = retry.first
                respText = retry.second
            }
        }
        if (code !in 200..299) {
            throw IllegalStateException("API 请求失败 (HTTP $code): ${extractApiErrorMsg(respText)}")
        }

        val root = if (looksLikeSseStream(respText)) {
            val (completedRoot, deltaText) = respText.reader().buffered().use { extractResponsesFromSse(it) }
            completedRoot ?: return (deltaText to null)
        } else {
            JSONObject(respText)
        }

        val topText = root.optCleanString("output_text")
        var generatedBmp: Bitmap? = null
        val messageBlocks = ArrayList<String>()
        var finalAnswerBlock: String? = null

        val outputArr = root.optJSONArray("output")
        if (outputArr != null) {
            for (i in 0 until outputArr.length()) {
                val item = outputArr.optJSONObject(i) ?: continue
                if (item.optCleanString("type") == "image_generation_call" && generatedBmp == null) {
                    val b64 = item.optCleanString("result")
                    if (b64.isNotEmpty()) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        generatedBmp = SafeBitmaps.decodeByteArray(bytes, maxEdge = 1536)
                    }
                }
                val content = item.optJSONArray("content") ?: continue
                val blockSb = StringBuilder()
                for (j in 0 until content.length()) {
                    val part = content.optJSONObject(j) ?: continue
                    val t = part.optCleanString("text")
                    if (t.isNotEmpty()) blockSb.append(t)
                }
                val blockStr = blockSb.toString().trim()
                if (blockStr.isNotEmpty()) {
                    messageBlocks.add(blockStr)
                    if (item.optCleanString("phase") == "final_answer") {
                        finalAnswerBlock = blockStr
                    }
                }
            }
        }

        val chosenText = when {
            finalAnswerBlock != null && finalAnswerBlock.contains("<svg", ignoreCase = true) -> finalAnswerBlock
            messageBlocks.isNotEmpty() -> messageBlocks.joinToString("\n\n")
            else -> topText
        }
        return chosenText to generatedBmp
    }

    private suspend fun callAnthropicMessagesSvg(
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        skillMd: String,
        appLabel: String,
        packageName: String,
        mode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        currentAttachments: List<CloudChatAttachment>,
        origBase64Png: String,
        colorHint: String,
        includeLargeTiles: Boolean = false,
    ): String {
        val paletteLine = if (colorHint.isNotBlank()) "\n原图标提取主色参考：$colorHint" else ""

        fun buildClaudeUserContent(
            textPrompt: String,
            includeOrigIcon: Boolean,
            atts: List<CloudChatAttachment>,
            includeBinaryPayloads: Boolean = true,
        ): JSONArray {
            val fullText = buildTextWithFileAttachments(textPrompt, atts)
            return JSONArray().apply {
                if (includeOrigIcon) {
                    put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", "image/png")
                                    .put("data", origBase64Png),
                            ),
                    )
                }
                if (includeBinaryPayloads) {
                    for (att in atts) {
                        if (att.isImage) {
                            val b64 = att.resolveBase64Data()
                            if (b64.isNotEmpty()) {
                                put(
                                    JSONObject()
                                        .put("type", "image")
                                        .put(
                                            "source",
                                            JSONObject()
                                                .put("type", "base64")
                                                .put("media_type", att.mimeType)
                                                .put("data", b64),
                                        ),
                                )
                            }
                        }
                    }
                }
                put(JSONObject().put("type", "text").put("text", fullText))
            }
        }

        val messages = JSONArray()
        if (history.isEmpty()) {
            messages.put(
                JSONObject()
                    .put("role", "user")
                    .put(
                        "content",
                        buildClaudeUserContent(
                            "${buildContextTurnHeader(appLabel, packageName, mode, true, includeLargeTiles)}$paletteLine\n\n用户要求：$userInstruction",
                            includeOrigIcon = true,
                            atts = currentAttachments,
                        ),
                    ),
            )
        } else {
            val binaryTurnIndices = recentBinaryAttachmentTurnIndices(history)
            var attachedImg = false
            for ((turnIdx, turn) in history.withIndex()) {
                if (turn.isUser) {
                    val includeOrig = !attachedImg
                    if (includeOrig) attachedImg = true
                    val prefix = if (includeOrig) {
                        "${buildContextTurnHeader(appLabel, packageName, mode, true, includeLargeTiles)}$paletteLine\n\n用户要求：${turn.text}"
                    } else {
                        turn.text
                    }
                    messages.put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "content",
                                buildClaudeUserContent(
                                    prefix,
                                    includeOrigIcon = includeOrig,
                                    atts = turn.attachments,
                                    includeBinaryPayloads = turnIdx in binaryTurnIndices,
                                ),
                            ),
                    )
                } else if (turn.rawModelSvgOrReply.isNotBlank()) {
                    messages.put(JSONObject().put("role", "assistant").put("content", turn.rawModelSvgOrReply))
                }
            }
            messages.put(
                JSONObject()
                    .put("role", "user")
                    .put(
                        "content",
                        buildClaudeUserContent(
                            buildFollowUpTurnPrompt(mode, userInstruction, includeLargeTiles, wantsSvg = true),
                            includeOrigIcon = false,
                            atts = currentAttachments,
                        ),
                    ),
            )
        }

        val bodyJson = JSONObject().apply {
            put("model", modelName)
            put("max_tokens", 8192)
            put("temperature", 0.25)
            put("system", skillMd)
            put("messages", messages)
        }
        val req = Request.Builder()
            .url(endpointUrl)
            .header("x-api-key", apiKey)
            .header("Authorization", "Bearer $apiKey")
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val (code, respText) = executeHttpString(req)
        if (code !in 200..299) {
            throw IllegalStateException("API 请求失败 (HTTP $code): ${extractApiErrorMsg(respText)}")
        }
        val contentArr = JSONObject(respText).optJSONArray("content") ?: JSONArray()
        return buildString {
            for (i in 0 until contentArr.length()) {
                val part = contentArr.optJSONObject(i) ?: continue
                if (part.optCleanString("type") == "text") {
                    append(part.optCleanString("text"))
                }
            }
        }
    }

    private suspend fun callOpenAiImagesApi(
        primaryUrl: String,
        fallbackGenUrl: String?,
        apiKey: String,
        modelName: String,
        skillMd: String,
        appLabel: String,
        packageName: String,
        mode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        pngBytes: ByteArray,
        colorHint: String = "",
    ): Bitmap {
        val paletteLine = if (colorHint.isNotBlank()) "\n原图标提取特征参考：$colorHint" else ""
        val userHistorySummary = history.filter { it.isUser }.takeLast(4).joinToString(" -> ") { it.text }
        val combinedReq = if (userHistorySummary.isNotBlank()) {
            "历史要求：$userHistorySummary\n当前最新要求：$userInstruction"
        } else {
            "用户要求：$userInstruction"
        }
        val prompt = "${skillMd.take(1800)}\n\n${buildContextTurnHeader(appLabel, packageName, mode, false)}$paletteLine\n$combinedReq"

        val isGenerationsOnly = primaryUrl.substringBefore('?').lowercase().endsWith("/generations")
        if (!isGenerationsOnly) {
            val editBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", modelName)
                .addFormDataPart("prompt", prompt)
                .addFormDataPart("size", "1024x1024")
                .addFormDataPart("image", "icon.png", pngBytes.toRequestBody("image/png".toMediaType()))
                .build()

            val editReq = Request.Builder()
                .url(primaryUrl)
                .header("Authorization", "Bearer $apiKey")
                .header("api-key", apiKey)
                .post(editBody)
                .build()

            val (editCode, editRespBody) = executeHttpString(editReq)
            if (editCode in 200..299) {
                return decodeOpenAiImageResponse(editRespBody)
            }
            if (fallbackGenUrl == null) {
                throw IllegalStateException("图像接口请求失败 (HTTP $editCode): ${extractApiErrorMsg(editRespBody)}")
            }
        }

        val targetGenUrl = if (isGenerationsOnly) primaryUrl else fallbackGenUrl!!
        val genJson = JSONObject().apply {
            put("model", modelName)
            put("prompt", prompt)
            put("size", "1024x1024")
            put("response_format", "b64_json")
        }
        val genReq = Request.Builder()
            .url(targetGenUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(genJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val (genCode, genText) = executeHttpString(genReq)
        if (genCode !in 200..299) {
            throw IllegalStateException("图像接口请求失败 (HTTP $genCode): ${extractApiErrorMsg(genText)}")
        }
        return decodeOpenAiImageResponse(genText)
    }

    private suspend fun decodeOpenAiImageResponse(jsonStr: String): Bitmap {
        val dataObj = JSONObject(jsonStr).getJSONArray("data").getJSONObject(0)
        val b64 = dataObj.optCleanString("b64_json")
        if (b64.isNotEmpty()) {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            return SafeBitmaps.decodeByteArray(bytes, maxEdge = 1536)
                ?: throw IllegalStateException("无法解码返回的 Base64 图像")
        }
        val url = dataObj.optCleanString("url")
        if (url.isNotEmpty()) {
            val imgReq = Request.Builder().url(url).build()
            val (dlCode, bytes) = executeHttpBytes(imgReq)
            if (dlCode !in 200..299 || bytes.isEmpty()) {
                throw IllegalStateException("下载生成图片失败 (HTTP $dlCode)")
            }
            return SafeBitmaps.decodeByteArray(bytes, maxEdge = 1536)
                ?: throw IllegalStateException("无法解码下载的生成图片")
        }
        throw IllegalStateException("接口响应未包含图像数据")
    }

    private suspend fun callGeminiChatApi(
        context: Context,
        composer: UnifiedIconComposer,
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        skillMd: String,
        appLabel: String,
        packageName: String,
        mode: IconTargetMode,
        history: List<AiHistoryTurn>,
        userInstruction: String,
        currentAttachments: List<CloudChatAttachment>,
        origBase64Png: String,
        colorHint: String = "",
        styleConfig: StudioStyleConfig,
        includeLargeTiles: Boolean = false,
        previousAssets: CloudRedrawPreviousAssets? = null,
    ): CloudRedrawResult {
        val wantsNativeImage = modelName.contains("image", ignoreCase = true) || modelName.contains("imagen", ignoreCase = true)
        val paletteLine = if (colorHint.isNotBlank()) "\n原图标提取主色参考：$colorHint" else ""

        fun buildGeminiUserParts(
            textPrompt: String,
            includeOrigIcon: Boolean,
            atts: List<CloudChatAttachment>,
            includeBinaryPayloads: Boolean = true,
        ): JSONArray {
            val fullText = buildTextWithFileAttachments(textPrompt, atts)
            return JSONArray().apply {
                put(JSONObject().put("text", fullText))
                if (includeOrigIcon) {
                    put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/png").put("data", origBase64Png)))
                }
                if (includeBinaryPayloads) {
                    for (att in atts) {
                        if (att.isImage || att.mimeType == "application/pdf") {
                            val b64 = att.resolveBase64Data()
                            if (b64.isNotEmpty()) {
                                put(JSONObject().put("inlineData", JSONObject().put("mimeType", att.mimeType).put("data", b64)))
                            }
                        }
                    }
                }
            }
        }

        val contents = JSONArray()
        if (history.isEmpty()) {
            contents.put(JSONObject().apply {
                put("role", "user")
                put(
                    "parts",
                    buildGeminiUserParts(
                        "${buildContextTurnHeader(appLabel, packageName, mode, !wantsNativeImage, includeLargeTiles)}$paletteLine\n\n用户要求：$userInstruction",
                        includeOrigIcon = true,
                        atts = currentAttachments,
                    ),
                )
            })
        } else {
            val binaryTurnIndices = recentBinaryAttachmentTurnIndices(history)
            var attachedImg = false
            for ((turnIdx, turn) in history.withIndex()) {
                if (turn.isUser) {
                    val includeOrig = !attachedImg
                    if (includeOrig) attachedImg = true
                    val prefix = if (includeOrig) "${buildContextTurnHeader(appLabel, packageName, mode, !wantsNativeImage, includeLargeTiles)}$paletteLine\n\n用户要求：${turn.text}" else turn.text
                    contents.put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "parts",
                                buildGeminiUserParts(
                                    prefix,
                                    includeOrigIcon = includeOrig,
                                    atts = turn.attachments,
                                    includeBinaryPayloads = turnIdx in binaryTurnIndices,
                                ),
                            ),
                    )
                } else if (turn.rawModelSvgOrReply.isNotBlank()) {
                    contents.put(JSONObject().apply {
                        put("role", "model")
                        put("parts", JSONArray().put(JSONObject().put("text", turn.rawModelSvgOrReply)))
                    })
                }
            }
            contents.put(JSONObject().apply {
                put("role", "user")
                put(
                    "parts",
                    buildGeminiUserParts(
                        buildFollowUpTurnPrompt(mode, userInstruction, includeLargeTiles, wantsSvg = !wantsNativeImage),
                        includeOrigIcon = false,
                        atts = currentAttachments,
                    ),
                )
            })
        }

        val wantsWebSearch = !wantsNativeImage && shouldEnableWebSearch(userInstruction, history)

        fun buildGeminiPayload(withSearchTool: Boolean): JSONObject = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", skillMd)))
            })
            put("contents", contents)
            if (wantsNativeImage) {
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
                })
            } else if (withSearchTool) {
                put("tools", JSONArray().put(JSONObject().put("googleSearch", JSONObject())))
            }
        }

        suspend fun executeGeminiCall(payload: JSONObject): Pair<Int, String> {
            val r = Request.Builder()
                .url(endpointUrl)
                .header("x-goog-api-key", apiKey)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            return executeHttpString(r)
        }

        var (code, respText) = executeGeminiCall(buildGeminiPayload(withSearchTool = wantsWebSearch))
        if (code !in 200..299 && wantsWebSearch) {
            delay(300L)
            val retry = executeGeminiCall(buildGeminiPayload(withSearchTool = false))
            code = retry.first
            respText = retry.second
        }
        if (code !in 200..299) {
            throw IllegalStateException("Gemini 请求失败 (HTTP $code): ${extractApiErrorMsg(respText)}")
        }

        val geminiRoot = JSONObject(respText)
        val firstCand = geminiRoot.optJSONArray("candidates")?.optJSONObject(0)
        val parts = firstCand?.optJSONObject("content")?.optJSONArray("parts")
        if (parts == null || parts.length() == 0) {
            val reason = geminiRoot.optJSONObject("promptFeedback")?.optCleanString("blockReason")?.takeIf { it.isNotEmpty() }
                ?: firstCand?.optCleanString("finishReason")?.takeIf { it.isNotEmpty() }
                ?: "空候选内容"
            throw IllegalStateException("Gemini 未返回有效内容（$reason），请调整描述或重试")
        }

        val combinedText = StringBuilder()
        var nativeBmp: Bitmap? = null
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
            if (inline != null && nativeBmp == null) {
                val imgB64 = inline.optCleanString("data")
                if (imgB64.isNotEmpty()) {
                    val bytes = Base64.decode(imgB64, Base64.DEFAULT)
                    nativeBmp = SafeBitmaps.decodeByteArray(bytes, maxEdge = 1536)
                }
            }
            combinedText.append(part.optCleanString("text"))
        }

        if (nativeBmp != null) {
            val updated = try {
                composer.composeFromCloudRedraw(
                    aiBitmap = nativeBmp,
                    alreadyTransparentForeground = false,
                    targetMode = mode,
                    baseBundle = null,
                    config = styleConfig,
                    includeLargeTiles = includeLargeTiles,
                )
            } catch (t: Throwable) {
                nativeBmp.recycle()
                throw t
            }
            val reply = combinedText.toString().trim().ifEmpty { "已按要求生成${mode.title}" }
            return CloudRedrawResult(updated, nativeBmp, false, reply, reply)
        }

        var rawOut = combinedText.toString()
        if (!hasRenderableSvgOrImage(rawOut)) {
            contents.put(JSONObject().apply {
                put("role", "model")
                put("parts", JSONArray().put(JSONObject().put("text", rawOut)))
            })
            val retryText = if (includeLargeTiles) {
                "系统纠错：上一条回复未包含 `<svg>...</svg>` 代码！请直接以附带的原始应用图标位图为官方原版真值，立即输出四个独立的 `<svg data-slot=\"1x1|2x1|1x2|2x2\">...</svg>` 矢量代码块！"
            } else {
                "系统纠错：上一条回复未包含 `<svg>...</svg>` 代码！请直接以附带的原始应用图标位图为官方原版真值，立即输出完整 `<svg data-slot=\"1x1\" viewBox=\"0 0 240 240\" width=\"240\" height=\"240\">...</svg>`！"
            }
            contents.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", retryText)))
            })
            val (retryCode, retryBody) = executeGeminiCall(buildGeminiPayload(withSearchTool = false))
            if (retryCode in 200..299) {
                val retryParts = runCatching {
                    JSONObject(retryBody)
                        .getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                }.getOrNull()
                if (retryParts != null) {
                    val sb = StringBuilder()
                    for (i in 0 until retryParts.length()) {
                        sb.append(retryParts.getJSONObject(i).optCleanString("text"))
                    }
                    if (sb.isNotEmpty()) rawOut = sb.toString()
                }
            }
        }
        val parsed = parseMultiSlotSvgsAndReply(rawOut, mode, hasPreviousAssets = previousAssets != null)
        return composeRenderedSvgResult(
            context = context,
            composer = composer,
            parsed = parsed,
            rawOutput = rawOut,
            targetMode = mode,
            styleConfig = styleConfig,
            includeLargeTiles = includeLargeTiles,
            previousAssets = previousAssets,
        )
    }

    private data class ParsedMultiSlotSvgs(
        val svg1x1: String?,
        val svg2x1: String?,
        val svg1x2: String?,
        val svg2x2: String?,
        val note: String,
    )

    private suspend fun renderOptionalSlotSvg(
        context: Context,
        svgCode: String?,
        targetMode: IconTargetMode,
        widthPx: Int,
        heightPx: Int,
    ): Pair<Bitmap?, Bitmap?> {
        if (svgCode.isNullOrBlank()) return null to null
        if (targetMode == IconTargetMode.ART_PLUS) {
            val dual = trySplitArtPlusDualSvg(svgCode)
            if (dual != null) {
                var bg: Bitmap? = null
                var fg: Bitmap? = null
                try {
                    bg = renderSvgToRectBitmap(context, dual.first, widthPx, heightPx)
                    fg = renderSvgToRectBitmap(context, dual.second, widthPx, heightPx)
                } catch (ce: CancellationException) {
                    bg?.recycle()
                    fg?.recycle()
                    throw ce
                } catch (_: Throwable) {
                    bg?.recycle()
                    fg?.recycle()
                    currentCoroutineContext().ensureActive()
                    bg = null
                    fg = null
                }
                if (bg != null && fg != null) {
                    if (hasVisibleOpaquePixels(fg, minRatio = 0.002f) && hasVisibleOpaquePixels(bg, minRatio = 0.15f)) {
                        return fg to bg
                    }
                    bg.recycle()
                    fg.recycle()
                }
            }
        }
        val fg = try {
            renderSvgToRectBitmap(context, svgCode, widthPx, heightPx)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            currentCoroutineContext().ensureActive()
            null
        }
        if (fg != null && hasVisibleOpaquePixels(fg, minRatio = 0.002f)) {
            return fg to null
        }
        fg?.recycle()
        return null to null
    }

    private suspend fun composeRenderedSvgResult(
        context: Context,
        composer: UnifiedIconComposer,
        parsed: ParsedMultiSlotSvgs,
        rawOutput: String,
        targetMode: IconTargetMode,
        styleConfig: StudioStyleConfig,
        includeLargeTiles: Boolean = true,
        previousAssets: CloudRedrawPreviousAssets? = null,
    ): CloudRedrawResult {
        var newFg2x1: Bitmap? = null
        var newBg2x1: Bitmap? = null
        var newFg1x2: Bitmap? = null
        var newBg1x2: Bitmap? = null
        var newFg2x2: Bitmap? = null
        var newBg2x2: Bitmap? = null
        var mergedSlots: CloudMultiRatioSlots? = null
        var succeeded = false
        try {
            val s21 = renderOptionalSlotSvg(context, parsed.svg2x1, targetMode, 820, 240)
            newFg2x1 = s21.first; newBg2x1 = s21.second
            val s12 = renderOptionalSlotSvg(context, parsed.svg1x2, targetMode, 240, 820)
            newFg1x2 = s12.first; newBg1x2 = s12.second
            val s22 = renderOptionalSlotSvg(context, parsed.svg2x2, targetMode, 704, 704)
            newFg2x2 = s22.first; newBg2x2 = s22.second

            val prevSlots = previousAssets?.multiRatioSlots
            fun copyPrevIfUnused(newBmp: Bitmap?, prevBmp: Bitmap?): Bitmap? {
                if (newBmp != null) return newBmp
                if (prevBmp != null && !prevBmp.isRecycled) {
                    return SafeBitmaps.copySoftwareArgb(prevBmp)
                }
                return null
            }

            mergedSlots = if (parsed.svg1x1 == null && previousAssets != null) {
                // Partial slot-only follow-up edit (e.g. user only asked to tweak 2x1 or 1x2)
                CloudMultiRatioSlots(
                    fg2x1 = copyPrevIfUnused(newFg2x1, prevSlots?.fg2x1),
                    bg2x1 = copyPrevIfUnused(newBg2x1, prevSlots?.bg2x1),
                    fg1x2 = copyPrevIfUnused(newFg1x2, prevSlots?.fg1x2),
                    bg1x2 = copyPrevIfUnused(newBg1x2, prevSlots?.bg1x2),
                    fg2x2 = copyPrevIfUnused(newFg2x2, prevSlots?.fg2x2),
                    bg2x2 = copyPrevIfUnused(newBg2x2, prevSlots?.bg2x2),
                ).takeIf { it.hasAny }
            } else {
                CloudMultiRatioSlots(
                    fg2x1 = newFg2x1,
                    bg2x1 = newBg2x1,
                    fg1x2 = newFg1x2,
                    bg1x2 = newBg1x2,
                    fg2x2 = newFg2x2,
                    bg2x2 = newBg2x2,
                ).takeIf { it.hasAny }
            }
            // Ownership transferred to mergedSlots
            newFg2x1 = null; newBg2x1 = null; newFg1x2 = null; newBg1x2 = null; newFg2x2 = null; newBg2x2 = null

            if (parsed.svg1x1 == null && previousAssets != null && !previousAssets.rawBitmap.isRecycled) {
                val rawCopy = SafeBitmaps.copySoftwareArgb(previousAssets.rawBitmap)
                val artBgCopy = previousAssets.artBgBitmap?.takeIf { !it.isRecycled }?.let { SafeBitmaps.copySoftwareArgb(it) }
                val updated = try {
                    composer.composeFromCloudRedraw(
                        aiBitmap = rawCopy,
                        alreadyTransparentForeground = previousAssets.transparentForeground,
                        targetMode = targetMode,
                        baseBundle = null,
                        config = styleConfig,
                        artBgBitmap = artBgCopy,
                        multiRatioSlots = mergedSlots,
                        includeLargeTiles = includeLargeTiles,
                    )
                } catch (t: Throwable) {
                    rawCopy.recycle()
                    artBgCopy?.recycle()
                    throw t
                }
                succeeded = true
                return CloudRedrawResult(
                    bundle = updated,
                    rawBitmap = rawCopy,
                    transparentForeground = previousAssets.transparentForeground,
                    replyText = parsed.note,
                    rawModelOutput = rawOutput,
                    artBgBitmap = artBgCopy,
                    multiRatioSlots = mergedSlots,
                )
            }

            val svg = parsed.svg1x1
                ?: parsed.svg2x2
                ?: throw IllegalStateException("AI 未返回有效的 1×1 主图标 SVG 代码")

            if (targetMode == IconTargetMode.ART_PLUS) {
                val dual = trySplitArtPlusDualSvg(svg)
                if (dual != null) {
                    var bg704: Bitmap? = null
                    var fg704: Bitmap? = null
                    try {
                        bg704 = renderSvgToBitmap(context, dual.first, 704)
                        fg704 = renderSvgToBitmap(context, dual.second, 704)
                    } catch (ce: CancellationException) {
                        bg704?.recycle()
                        fg704?.recycle()
                        throw ce
                    } catch (_: Throwable) {
                        bg704?.recycle()
                        fg704?.recycle()
                        currentCoroutineContext().ensureActive()
                        bg704 = null
                        fg704 = null
                    }
                    if (bg704 != null && fg704 != null) {
                        if (hasVisibleOpaquePixels(fg704, minRatio = 0.004f) && hasVisibleOpaquePixels(bg704, minRatio = 0.20f)) {
                            val updated = try {
                                composer.composeFromCloudRedraw(
                                    aiBitmap = fg704,
                                    alreadyTransparentForeground = true,
                                    targetMode = IconTargetMode.ART_PLUS,
                                    baseBundle = null,
                                    config = styleConfig,
                                    artBgBitmap = bg704,
                                    multiRatioSlots = mergedSlots,
                                    includeLargeTiles = includeLargeTiles,
                                )
                            } catch (t: Throwable) {
                                bg704.recycle()
                                fg704.recycle()
                                throw t
                            }
                            succeeded = true
                            return CloudRedrawResult(
                                bundle = updated,
                                rawBitmap = fg704,
                                transparentForeground = true,
                                replyText = parsed.note,
                                rawModelOutput = rawOutput,
                                artBgBitmap = bg704,
                                multiRatioSlots = mergedSlots,
                            )
                        } else {
                            bg704.recycle()
                            fg704.recycle()
                        }
                    }
                }
            }

            val rendered704 = renderSvgToBitmap(context, svg, 704)
            val transparentFg = targetMode != IconTargetMode.ART_PLUS
            if (!hasVisibleOpaquePixels(rendered704, minRatio = 0.004f)) {
                rendered704.recycle()
                throw IllegalStateException(
                    if (transparentFg) {
                        "模型生成的 SVG 前景为空白，请重试或切换更强的视觉/生图模型"
                    } else {
                        "模型生成的 SVG 前景路径为空或语法损坏，请重试或切换视觉/图像生成模型（如 Gemini / GPT-4o）"
                    },
                )
            }
            if (!transparentFg && isFlatSolidColorOnly(rendered704)) {
                rendered704.recycle()
                throw IllegalStateException("模型生成的 SVG 仅含纯色底板而无前景图形（路径语法可能损坏），请重试或切换视觉/生图模型")
            }
            val updated = try {
                composer.composeFromCloudRedraw(
                    aiBitmap = rendered704,
                    alreadyTransparentForeground = transparentFg,
                    targetMode = targetMode,
                    baseBundle = null,
                    config = styleConfig,
                    multiRatioSlots = mergedSlots,
                    includeLargeTiles = includeLargeTiles,
                )
            } catch (t: Throwable) {
                rendered704.recycle()
                throw t
            }
            succeeded = true
            return CloudRedrawResult(
                bundle = updated,
                rawBitmap = rendered704,
                transparentForeground = transparentFg,
                replyText = parsed.note,
                rawModelOutput = rawOutput,
                multiRatioSlots = mergedSlots,
            )
        } finally {
            if (!succeeded) {
                newFg2x1?.recycle(); newBg2x1?.recycle()
                newFg1x2?.recycle(); newBg1x2?.recycle()
                newFg2x2?.recycle(); newBg2x2?.recycle()
                mergedSlots?.recycleUnkept()
            }
        }
    }

    private fun hideGroupInSvg(svg: String, groupTagRegex: Regex, groupId: String): String {
        val attrHidden = groupTagRegex.replace(svg) { match ->
            val cleaned = match.value.replace(DISPLAY_ATTR_REGEX, "")
            if (cleaned.endsWith("/>")) {
                cleaned.dropLast(2) + " display=\"none\"/>"
            } else {
                cleaned.dropLast(1) + " display=\"none\">"
            }
        }
        val openMatch = SVG_OPEN_TAG_REGEX.find(attrHidden) ?: return attrHidden
        val insertPos = openMatch.range.last + 1
        return attrHidden.substring(0, insertPos) +
            "<style>#$groupId { display: none; }</style>" +
            attrHidden.substring(insertPos)
    }

    private fun trySplitArtPlusDualSvg(svg: String): Pair<String, String>? {
        val hasGroupBg = GROUP_BG_REGEX.containsMatchIn(svg)
        val hasGroupFg = GROUP_FG_REGEX.containsMatchIn(svg)
        if (hasGroupBg && hasGroupFg) {
            val bgOnly = hideGroupInSvg(svg, GROUP_FG_TAG_REGEX, "fg")
            val fgOnly = hideGroupInSvg(svg, GROUP_BG_TAG_REGEX, "bg")
            return bgOnly to fgOnly
        }

        val match = BG_RECT_REGEX.find(svg) ?: return null
        val fgOnly = svg.removeRange(match.range)
        val openTagMatch = SVG_OPEN_TAG_REGEX.find(svg) ?: return null
        val defsBlock = SVG_DEFS_REGEX
            .findAll(svg)
            .joinToString("\n") { it.value }
        val bgOnly = "${openTagMatch.value}\n$defsBlock\n${match.value}\n</svg>"
        return bgOnly to fgOnly
    }

    private fun hasVisibleOpaquePixels(bmp: Bitmap, minRatio: Float): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 8 || h <= 8) return false
        val row = IntArray(w)
        var hits = 0
        var total = 0
        for (y in 4 until h - 4 step 4) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 4 until w - 4 step 4) {
                total++
                if ((row[x] ushr 24) >= 24) hits++
            }
        }
        return total > 0 && (hits.toFloat() / total.toFloat()) >= minRatio
    }

    private fun isFlatSolidColorOnly(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w < 32 || h < 32) return false
        val base = bmp.getPixel(12, 12)
        val br = (base ushr 16) and 0xFF
        val bg = (base ushr 8) and 0xFF
        val bb = base and 0xFF
        val row = IntArray(w)
        var diffCount = 0
        var samples = 0
        for (y in (h / 8) until (h * 7 / 8) step 6) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            for (x in (w / 8) until (w * 7 / 8) step 6) {
                samples++
                val c = row[x]
                val dist = kotlin.math.abs(((c ushr 16) and 0xFF) - br) +
                    kotlin.math.abs(((c ushr 8) and 0xFF) - bg) +
                    kotlin.math.abs((c and 0xFF) - bb)
                if (dist > 22) diffCount++
            }
        }
        return samples > 0 && diffCount < (samples * 0.005f)
    }

    internal val LEADING_JSON_NULLS_REGEX = Regex("""^(?:null\s*)+""")
    private val PAREN_MARKDOWN_CITATION_REGEX = Regex("""\(\s*\[[^\]]*]\([^)]*\)\s*\)""")
    private val INLINE_MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\((https?://[^)]*)\)""")
    private val TRAILING_BROKEN_CITATION_REGEX = Regex("""(?:\(\s*\[[^\n]*|\[[^\]]*]\(https?://[^\s)]*)$""")
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")
    private val ANDROID_SVG_UNSAFE_REGEX = SafeBitmaps.SVG_NEEDS_CHROMIUM_REGEX

    internal fun cleanModelReplyNote(rawStripped: String, fallback: String): String {
        val noCitations = rawStripped
            .replace(LEADING_JSON_NULLS_REGEX, "")
            .replace(CODE_FENCE_OPEN_REGEX, "")
            .replace("```", "")
            .replace("**", "")
            .replace(PAREN_MARKDOWN_CITATION_REGEX, "")
            .replace(INLINE_MARKDOWN_LINK_REGEX, "$1")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .replace(TRAILING_BROKEN_CITATION_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        if (noCitations.isEmpty()) return fallback
        return if (noCitations.length <= 120) noCitations else noCitations.take(119).trimEnd() + "…"
    }

    private fun classifySvgSlotKey(
        svgBlock: String,
        alreadyHas1x1: Boolean,
        hasPreviousAssets: Boolean = false,
    ): String {
        val openTag = SVG_OPEN_TAG_REGEX.find(svgBlock)?.value.orEmpty()
        val attributes = DATA_SLOT_ATTR_REGEX.findAll(openTag).toList()
        val explicit = (attributes.firstOrNull { it.value.startsWith("data-slot", ignoreCase = true) }
            ?: attributes.firstOrNull())?.groupValues?.get(1)?.lowercase()?.replace('×', 'x').orEmpty()
        when {
            explicit.contains("2x1") || explicit.contains("2_1") || explicit.contains("horiz") -> return "2x1"
            explicit.contains("1x2") || explicit.contains("1_2") || explicit.contains("vert") -> return "1x2"
            explicit.contains("2x2") || explicit.contains("2_2") -> return "2x2"
            explicit.contains("1x1") || explicit.contains("1_1") -> return "1x1"
        }
        val vb = VIEWBOX_ATTR_REGEX.find(openTag)
        val w = vb?.groupValues?.getOrNull(3)?.toFloatOrNull()
            ?: WIDTH_ATTR_REGEX.find(openTag)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            ?: 240f
        val h = vb?.groupValues?.getOrNull(4)?.toFloatOrNull()
            ?: HEIGHT_ATTR_REGEX.find(openTag)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            ?: 240f
        if (h > 0f && w / h >= 1.6f) return "2x1"
        if (w > 0f && h / w >= 1.6f) return "1x2"
        if (w in 650f..760f && h in 650f..760f && (alreadyHas1x1 || hasPreviousAssets)) return "2x2"
        if (w >= 500f && h >= 500f && alreadyHas1x1) return "2x2"
        return "1x1"
    }

    private fun parseMultiSlotSvgsAndReply(
        rawText: String,
        mode: IconTargetMode,
        hasPreviousAssets: Boolean = false,
    ): ParsedMultiSlotSvgs {
        val cleanedRaw = rawText
            .replace(LEADING_JSON_NULLS_REGEX, "")
            .replace(THINK_BLOCK_REGEX, "")
            .trim()
        val ranges = ArrayList<IntRange>()
        var start = 0
        var depth = 0
        for (tag in SVG_TAG_REGEX.findAll(cleanedRaw)) {
            if (tag.value.startsWith("<!")) continue
            if (tag.value.startsWith("</")) {
                if (depth > 0 && --depth == 0) ranges.add(start..tag.range.last)
            } else if (!tag.value.endsWith("/>")) {
                if (depth == 0) start = tag.range.first
                depth++
            }
        }
        if (depth != 0 || ranges.isEmpty()) throw IllegalStateException("AI 未返回完整的 SVG 图标代码")
        val drawableRanges = ranges.filter { SVG_PRIMITIVE_REGEX.containsMatchIn(cleanedRaw.substring(it)) }
        var s1x1: String? = null
        var s2x1: String? = null
        var s1x2: String? = null
        var s2x2: String? = null
        for (range in drawableRanges.ifEmpty { ranges }) {
            val sanitized = cleanedRaw.substring(range).replace(SCRIPT_TAG_REGEX, "")
            when (classifySvgSlotKey(sanitized, alreadyHas1x1 = s1x1 != null, hasPreviousAssets = hasPreviousAssets)) {
                "2x1" -> s2x1 = sanitized
                "1x2" -> s1x2 = sanitized
                "2x2" -> s2x2 = sanitized
                else -> s1x1 = sanitized
            }
        }

        val strippedSb = StringBuilder(cleanedRaw)
        for (range in ranges.asReversed()) {
            strippedSb.delete(range.first, range.last + 1)
        }
        val note = cleanModelReplyNote(strippedSb.toString(), "已按要求重绘${mode.title}")

        return ParsedMultiSlotSvgs(
            svg1x1 = s1x1,
            svg2x1 = s2x1,
            svg1x2 = s1x2,
            svg2x2 = s2x2,
            note = note,
        )
    }

    private fun renderSvgViaAndroidSvg(svgCode: String, widthPx: Int, heightPx: Int): Bitmap? {
        return runCatching {
            val svg = SVG.getFromString(svgCode)
            if (svg.documentViewBox == null) {
                val docW = svg.documentWidth
                val docH = svg.documentHeight
                if (docW > 0f && docH > 0f) {
                    svg.setDocumentViewBox(0f, 0f, docW, docH)
                } else {
                    svg.setDocumentViewBox(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
                }
            }
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")
            val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            svg.renderToCanvas(canvas, RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()))
            if (hasVisibleOpaquePixels(bmp, minRatio = 0.001f)) {
                bmp
            } else {
                bmp.recycle()
                null
            }
        }.getOrNull()
    }

    internal suspend fun renderExternalSvgToBitmap(context: Context, svgCode: String, maxEdge: Int): Bitmap? {
        if (svgCode.isBlank()) return null
        val prefersChromium = ANDROID_SVG_UNSAFE_REGEX.containsMatchIn(svgCode)
        if (!prefersChromium) {
            val fastNative = withContext(Dispatchers.Default) {
                SafeBitmaps.decodeSvgString(svgCode, maxEdge)
            }
            if (fastNative != null) return fastNative
        }
        val (targetW, targetH) = withContext(Dispatchers.Default) {
            SafeBitmaps.computeSvgTargetSize(svgCode, maxEdge)
        }
        return runCatching {
            renderSvgViaWebView(context, svgCode, targetW, targetH, requireAnyVisibleOnly = true)
        }.getOrElse {
            currentCoroutineContext().ensureActive()
            if (prefersChromium) {
                withContext(Dispatchers.Default) { SafeBitmaps.decodeSvgString(svgCode, maxEdge) }
            } else {
                null
            }
        }
    }

    private suspend fun renderSvgToBitmap(context: Context, svgCode: String, sizePx: Int): Bitmap =
        renderSvgToRectBitmap(context, svgCode, sizePx, sizePx)

    private suspend fun renderSvgToRectBitmap(context: Context, svgCode: String, widthPx: Int, heightPx: Int): Bitmap {
        val prefersChromium = ANDROID_SVG_UNSAFE_REGEX.containsMatchIn(svgCode)
        if (!prefersChromium) {
            val fastNative = withContext(Dispatchers.Default) {
                renderSvgViaAndroidSvg(svgCode, widthPx, heightPx)
            }
            if (fastNative != null) return fastNative
        }
        return runCatching {
            renderSvgViaWebView(context, svgCode, widthPx, heightPx)
        }.getOrElse { webErr ->
            currentCoroutineContext().ensureActive()
            if (prefersChromium) {
                withContext(Dispatchers.Default) { renderSvgViaAndroidSvg(svgCode, widthPx, heightPx) } ?: throw webErr
            } else {
                throw webErr
            }
        }
    }

    private suspend fun renderSvgViaWebView(
        context: Context,
        svgCode: String,
        widthPx: Int,
        heightPx: Int,
        requireAnyVisibleOnly: Boolean = false,
    ): Bitmap =
        withTimeout(15_000L) {
            withContext(Dispatchers.Main) {
                runCatching { WebView.enableSlowWholeDocumentDraw() }
                suspendCancellableCoroutine { cont ->
                    val webView = WebView(context.applicationContext)
                    webView.settings.javaScriptEnabled = false
                    webView.settings.allowFileAccess = false
                    webView.settings.allowContentAccess = false
                    webView.settings.blockNetworkLoads = true
                    webView.setBackgroundColor(Color.TRANSPARENT)
                    webView.setLayerType(WebView.LAYER_TYPE_SOFTWARE, null)

                    val specW = android.view.View.MeasureSpec.makeMeasureSpec(widthPx, android.view.View.MeasureSpec.EXACTLY)
                    val specH = android.view.View.MeasureSpec.makeMeasureSpec(heightPx, android.view.View.MeasureSpec.EXACTLY)
                    webView.measure(specW, specH)
                    webView.layout(0, 0, widthPx, heightPx)

                    val html = """
                        <!DOCTYPE html>
                        <html>
                        <head>
                        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src data:">
                        <meta name="viewport" content="width=${widthPx}, height=${heightPx}, initial-scale=1.0">
                        <style>
                          html, body { margin:0; padding:0; width:${widthPx}px; height:${heightPx}px; background:transparent; overflow:hidden; }
                          body > svg { width:100% !important; height:100% !important; display:block; background:transparent !important; }
                        </style>
                        </head>
                        <body>$svgCode</body>
                        </html>
                    """.trimIndent()

                    val mainHandler = Handler(Looper.getMainLooper())
                    var destroyed = false
                    fun safeDestroyWebView() {
                        mainHandler.post {
                            if (!destroyed) {
                                destroyed = true
                                mainHandler.removeCallbacksAndMessages(null)
                                runCatching { webView.destroy() }
                            }
                        }
                    }

                    fun captureOrRetry(attempt: Int) {
                        if (!cont.isActive) {
                            safeDestroyWebView()
                            return
                        }
                        runCatching {
                            webView.measure(specW, specH)
                            webView.layout(0, 0, widthPx, heightPx)
                            val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            webView.draw(canvas)
                            bmp
                        }.onSuccess { bmp ->
                            val hasVisible = if (requireAnyVisibleOnly) {
                                SafeBitmaps.hasAnyVisiblePixels(bmp)
                            } else {
                                hasVisibleOpaquePixels(bmp, minRatio = 0.001f)
                            }
                            if (!hasVisible) {
                                bmp.recycle()
                                if (attempt < 3) mainHandler.postDelayed({ captureOrRetry(attempt + 1) }, 200L)
                                else {
                                    safeDestroyWebView()
                                    cont.resumeWithException(IOException("SVG 渲染结果为空"))
                                }
                            } else {
                                safeDestroyWebView()
                                cont.resume(bmp) { _, discarded, _ -> discarded.recycle() }
                            }
                        }.onFailure { err ->
                            safeDestroyWebView()
                            cont.resumeWithException(err)
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        private var captureScheduled = false

                        override fun onPageFinished(view: WebView, url: String?) {
                            if (captureScheduled || !cont.isActive) return
                            captureScheduled = true
                            // An offscreen, unattached WebView need not deliver a visual-state callback.
                            mainHandler.postDelayed({ captureOrRetry(0) }, 80L)
                        }
                    }

                    cont.invokeOnCancellation { safeDestroyWebView() }
                    webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                }
            }
        }
}
