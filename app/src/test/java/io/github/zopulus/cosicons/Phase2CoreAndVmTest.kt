package io.github.zopulus.cosicons

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.android.apksig.ApkVerifier
import io.github.zopulus.cosicons.core.AiRedrawBackend
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.CompanionIconPackBuilder
import io.github.zopulus.cosicons.core.IconPackCornerPreset
import io.github.zopulus.cosicons.core.IconPackStyle
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.OnnxSalientSegmenter
import io.github.zopulus.cosicons.core.PureIconScanner
import io.github.zopulus.cosicons.core.RawIconLayers
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.SafeBitmaps
import io.github.zopulus.cosicons.core.StudioStyleConfig
import io.github.zopulus.cosicons.core.UnifiedIconComposer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Phase2CoreAndVmTest {

    private lateinit var app: Application
    private val tempDirs = ArrayList<File>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        AiChatHistoryStore.testForceWriteFailure = false
        AiChatHistoryStore.clearAllHistory(app)
        RootDeployer.testDownloadsDirOverride = null
        RootDeployer.testSuExecutor = null
        RootDeployer.testUxRootOverride = null
        CompanionIconPackBuilder.testLastApkUpdateMsOverride = null
        File(app.filesDir, "module_stage").deleteRecursively()
        File(app.filesDir, "generated_uxicons").deleteRecursively()
        File(app.filesDir, "iconpack_stage").deleteRecursively()
        File(app.filesDir, "companion_pack_signer").deleteRecursively()
        File(app.filesDir, "folder_backups").deleteRecursively()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        AiChatHistoryStore.testForceWriteFailure = false
        RootDeployer.testDownloadsDirOverride = null
        RootDeployer.testSuExecutor = null
        RootDeployer.testUxRootOverride = null
        CompanionIconPackBuilder.testLastApkUpdateMsOverride = null
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
        Dispatchers.resetMain()
    }

    private fun newTempDir(prefix: String): File {
        val dir = Files.createTempDirectory(prefix).toFile()
        tempDirs.add(dir)
        return dir
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun bitmapPngSha256(bmp: Bitmap): String {
        val bytes = ByteArrayOutputStream().use { bos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bos.toByteArray()
        }
        return sha256Hex(bytes)
    }

    private fun makeSolidPngBytes(color: Int, w: Int = 240, h: Int = 240): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        return ByteArrayOutputStream().use { bos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bmp.recycle()
            bos.toByteArray()
        }
    }

    private suspend fun awaitCondition(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(15L)
            }
        }
    }

    private fun dummyApp(pkg: String, label: String = "测试应用"): AppIconEntry = AppIconEntry(
        packageName = pkg,
        label = label,
        hasNativeMonochrome = false,
        hasBuiltInDark = false,
        hasOfficialMonochrome = false,
        hasOfficialDark = false,
        hasOfficialArtPlus = false,
        hasUxMonochrome = false,
        hasUxDark = false,
        hasUxArtPlus = false,
    )

    // =========================================================================
    // Item 1: 历史索引 (Write failure preserves old history index & reopenable; explicit clear removes index)
    // =========================================================================
    @Test(timeout = 25_000L)
    fun item1_historyIndex_writeFailurePreservesExistingHistoryAndExplicitClearRemovesIt() = runBlocking(Dispatchers.Default) {
        val pkg = "com.example.historyindex"
        val targetApp = dummyApp(pkg, "历史索引应用")
        val initialMsg = CloudChatMessage(
            id = 5001L,
            isUser = true,
            mode = IconTargetMode.ART_PLUS,
            text = "已落盘的第一条有效对话记录",
            backend = AiRedrawBackend.CLOUD,
        )
        assertTrue(
            AiChatHistoryStore.saveSession(
                app,
                CloudChatSession(app = targetApp, targetMode = IconTargetMode.ART_PLUS, messages = listOf(initialMsg)),
            ),
        )

        val vm = MainViewModel(app)
        try {
            awaitCondition { !vm.state.value.isLoading }
            assertTrue("有效历史应存在于 aiHistoryPackages 列表中", vm.state.value.aiHistoryPackages.contains(pkg))

            // Open and verify initial history loads from disk
            vm.openCloudChatForApp(targetApp)
            awaitCondition {
                val s = vm.state.value.cloudChatSession
                s != null && !s.isRestoringHistory && s.messages.isNotEmpty()
            }

            // Inject a write failure on the session that already has valid persisted history
            AiChatHistoryStore.testForceWriteFailure = true
            vm.switchCloudChatMode(IconTargetMode.MONET)
            vm.awaitPendingHistoryWritesForTest()
            AiChatHistoryStore.testForceWriteFailure = false

            assertTrue(
                "注入一次写入失败后，旧有效历史仍必须保留在 aiHistoryPackages 索引列表中",
                vm.state.value.aiHistoryPackages.contains(pkg),
            )

            // Evict warm in-memory cache and reopen strictly from disk
            vm.evictWarmChatSessionsForTest()
            vm.openCloudChatForApp(targetApp)
            awaitCondition {
                val s = vm.state.value.cloudChatSession
                s != null && !s.isRestoringHistory
            }
            val reloadedMsgs = vm.state.value.cloudChatSession!!.messages
            assertEquals("淘汰内存缓存后重新打开应成功读回旧有效历史", 1, reloadedMsgs.size)
            assertEquals("已落盘的第一条有效对话记录", reloadedMsgs.single().text)

            // Explicit user clear must remove index normally
            vm.clearCurrentCloudChatHistory()
            vm.awaitPendingHistoryWritesForTest()
            assertFalse("用户主动清空后索引应正常移除", vm.state.value.aiHistoryPackages.contains(pkg))
            assertFalse("磁盘历史文件应已移除", AiChatHistoryStore.scanPackagesWithHistory(app).contains(pkg))
        } finally {
            vm.clearForTest()
        }
    }

    // =========================================================================
    // Item 2: SSE 缺帧 (Chat Completions & Responses: normal, premature EOF, mid-stream corrupted JSON)
    // =========================================================================
    @Test(timeout = 25_000L)
    fun item2_sseMissingOrCorruptedFrames_chatCompletionsAndResponses() = runBlocking(Dispatchers.Default) {
        val server = MockWebServer()
        server.start()
        val vm = MainViewModel(app)
        try {
            awaitCondition { !vm.state.value.isLoading }
            vm.setAiRedrawBackend(AiRedrawBackend.CLOUD)

            val svgPart1 = """<svg data-slot="1x1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" width="240" height="240"><rect width="240" height="240" fill="#1565C0"/><circle cx="85" cy="120" r="38" fill="#FFFFFF"/>"""
            val svgPart2 = """<circle cx="155" cy="120" r="38" fill="#FFD600"/></svg>"""

            // --- Protocol A: OpenAI Chat Completions (/v1/chat/completions) ---
            vm.saveAiProvider(
                existingId = null,
                name = "FakeOpenAiChat",
                baseUrl = server.url("/v1/chat/completions").toString(),
                apiKey = "chat-key",
                suggestedModels = listOf("gpt-4o"),
            )
            val chatApp = dummyApp("com.example.ssechat", "SSE Chat测试")
            vm.openCloudChatForApp(chatApp)
            awaitCondition { !vm.state.value.cloudChatSession!!.isRestoringHistory }

            // A1. Premature EOF without finish_reason / [DONE] -> must fail & save no draft
            val chatPrematureEofSse = buildString {
                append(": keep-alive comment\n")
                append("event: message\n")
                append("id: 1\n")
                append("retry: 3000\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":${org.json.JSONObject.quote(svgPart1 + svgPart2)}}}]}\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(chatPrematureEofSse),
            )
            vm.sendCloudChatMessage("Chat 提前 EOF 测试")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertNotNull("Chat 提前 EOF 必须报告失败", vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD))
            assertNull("Chat 提前 EOF 不得保存残缺草稿", vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD))

            // A2. Corrupted JSON frame between valid frames followed by normal finish -> must fail & save no draft
            val chatCorruptedMidSse = buildString {
                append(": heartbeat\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":${org.json.JSONObject.quote(svgPart1)}}}]}\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":\"<path broken_json\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":${org.json.JSONObject.quote("</svg>")}},\"finish_reason\":\"stop\"}]}\n\n")
                append("data: [DONE]\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(chatCorruptedMidSse),
            )
            vm.sendCloudChatMessage("Chat 夹入损坏 JSON 测试")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertNotNull("Chat 中途夹入损坏 JSON 必须报告失败", vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD))
            assertNull("Chat 中途夹入损坏 JSON 不得保存残缺草稿", vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD))

            // A3. Valid SSE with comments, heartbeats, non-data events, and normal finish -> must succeed
            val chatValidSse = buildString {
                append(": initial sse comment\n")
                append("event: ping\n")
                append("id: ping-0\n")
                append("retry: 2500\n\n")
                append("event: chat.chunk\n")
                append("id: msg-1\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":${org.json.JSONObject.quote(svgPart1)}}}]}\n\n")
                append(": mid-stream heartbeat\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":${org.json.JSONObject.quote(svgPart2)}},\"finish_reason\":\"stop\"}]}\n\n")
                append("data: [DONE]\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(chatValidSse),
            )
            vm.sendCloudChatMessage("Chat 正常结束测试")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertNull("Chat 正常 SSE 不应报错: ${vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD)}", vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD))
            assertNotNull("Chat 正常 SSE 应生成有效草稿", vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD))

            // --- Protocol B: OpenAI Responses (/v1/responses) ---
            val provId = vm.state.value.activeAiProviderId
            vm.saveAiProvider(
                existingId = provId,
                name = "FakeOpenAiResponses",
                baseUrl = server.url("/v1/responses").toString(),
                apiKey = "resp-key",
                suggestedModels = listOf("gpt-4o"),
            )
            val respApp = dummyApp("com.example.sseresp", "SSE Responses测试")
            vm.openCloudChatForApp(respApp)
            awaitCondition { !vm.state.value.cloudChatSession!!.isRestoringHistory }

            // B1. Premature EOF without response.completed / [DONE] -> must fail & save no draft
            val respPrematureEofSse = buildString {
                append(": keep-alive\n")
                append("event: response.created\n")
                append("data: {\"type\":\"response.created\"}\n\n")
                append("event: response.output_text.delta\n")
                append("data: {\"type\":\"response.output_text.delta\",\"delta\":${org.json.JSONObject.quote(svgPart1 + svgPart2)}}\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(respPrematureEofSse),
            )
            vm.sendCloudChatMessage("Responses 提前 EOF 测试")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertNotNull("Responses 提前 EOF 必须报告失败", vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD))
            assertNull("Responses 提前 EOF 不得保存残缺草稿", vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD))

            // B2. Corrupted JSON frame between valid frames followed by normal response.completed -> must fail & save no draft
            val respCorruptedMidSse = buildString {
                append(": heartbeat\n\n")
                append("event: response.output_text.delta\n")
                append("data: {\"type\":\"response.output_text.delta\",\"delta\":${org.json.JSONObject.quote(svgPart1)}}\n\n")
                append("event: response.output_text.delta\n")
                append("data: {CORRUPTED_JSON_PAYLOAD\n\n")
                append("event: response.output_text.delta\n")
                append("data: {\"type\":\"response.output_text.delta\",\"delta\":${org.json.JSONObject.quote("</svg>")}}\n\n")
                append("event: response.completed\n")
                append("data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output_text\":${org.json.JSONObject.quote(svgPart1 + "</svg>")}}}\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(respCorruptedMidSse),
            )
            vm.sendCloudChatMessage("Responses 夹入损坏 JSON 测试")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertNotNull("Responses 中途夹入损坏 JSON 必须报告失败", vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD))
            assertNull("Responses 中途夹入损坏 JSON 不得保存残缺草稿", vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD))

            // B3. Valid Responses SSE with comments, heartbeats, non-data events, and response.completed -> must succeed
            val respValidSse = buildString {
                append(": stream opened\n")
                append("event: ping\n")
                append("id: r-0\n")
                append("retry: 2000\n\n")
                append("event: response.output_text.delta\n")
                append("data: {\"type\":\"response.output_text.delta\",\"delta\":${org.json.JSONObject.quote(svgPart1)}}\n\n")
                append(": keep-alive\n\n")
                append("event: response.output_text.delta\n")
                append("data: {\"type\":\"response.output_text.delta\",\"delta\":${org.json.JSONObject.quote(svgPart2)}}\n\n")
                append("event: response.completed\n")
                append("data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output_text\":${org.json.JSONObject.quote(svgPart1 + svgPart2)}}}\n\n")
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(respValidSse),
            )
            vm.sendCloudChatMessage("Responses 正常结束测试")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertNull("Responses 正常 SSE 不应报错: ${vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD)}", vm.state.value.cloudChatSession!!.errorFor(AiRedrawBackend.CLOUD))
            assertNotNull("Responses 正常 SSE 应生成有效草稿", vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD))
        } finally {
            vm.clearForTest()
            server.shutdown()
        }
    }

    // =========================================================================
    // Item 3: 滑块并发 (Cross-style drag-back while Style A recomposing + brandTint toggle then release at original ratio + fast drag-back)
    // =========================================================================
    @Test(timeout = 25_000L)
    fun item3_sliderConcurrency_crossStyleAndBrandTintAndFastDragBack() = runBlocking(Dispatchers.Default) {
        val composer = UnifiedIconComposer(OnnxSalientSegmenter(app))
        val vm = MainViewModel(app)
        try {
            awaitCondition { !vm.state.value.isLoading }

            // --- Scenario 3A: Style A (DARK) recomposing 0.96f while Style B (ART_PLUS) drags slider back to original 0.72f ---
            val rawFg = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).apply {
                val c = Canvas(this)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                c.drawCircle(120f, 120f, 70f, p)
            }
            val artBg = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(30, 136, 229))
            }
            val baseCfg = StudioStyleConfig()
            val darkBundle072 = composer.composeFromCloudRedraw(
                aiBitmap = rawFg,
                alreadyTransparentForeground = true,
                targetMode = IconTargetMode.DARK,
                baseBundle = null,
                config = baseCfg.copy(darkSafeRatio = 0.72f),
            )
            val artBundle072 = composer.composeFromCloudRedraw(
                aiBitmap = rawFg,
                alreadyTransparentForeground = true,
                targetMode = IconTargetMode.ART_PLUS,
                baseBundle = null,
                config = baseCfg.copy(artSafeRatio = 0.72f),
                artBgBitmap = artBg,
            )
            val expectedDarkBundle096 = composer.composeFromCloudRedraw(
                aiBitmap = rawFg,
                alreadyTransparentForeground = true,
                targetMode = IconTargetMode.DARK,
                baseBundle = null,
                config = baseCfg.copy(darkSafeRatio = 0.96f),
            )
            val expectedDark096Sha = bitmapPngSha256(expectedDarkBundle096.darkPack240)
            val expectedArt072Sha = bitmapPngSha256(artBundle072.artPreview240)

            val slotDark = ChatSlotKey(AiRedrawBackend.CLOUD, IconTargetMode.DARK)
            val slotArt = ChatSlotKey(AiRedrawBackend.CLOUD, IconTargetMode.ART_PLUS)
            val chatApp = dummyApp("com.example.slider3a", "滑块并发3A")
            vm.setAiRedrawBackend(AiRedrawBackend.CLOUD)
            vm.setCloudChatSessionForTest(
                CloudChatSession(
                    app = chatApp,
                    targetMode = IconTargetMode.DARK,
                    slotDrafts = mapOf(
                        slotDark to CloudModeDraft(darkBundle072, rawFg, true, 0.72f),
                        slotArt to CloudModeDraft(artBundle072, rawFg, true, 0.72f, artBgBitmap = artBg),
                    ),
                    slotSafeRatios = mapOf(slotDark to 0.72f, slotArt to 0.72f),
                ),
            )

            val styleAStarted = CompletableDeferred<Unit>()
            val allowStyleAFinish = CompletableDeferred<Unit>()
            vm.testSliderRecomposeHook = { mode ->
                if (mode == IconTargetMode.DARK) {
                    styleAStarted.complete(Unit)
                    allowStyleAFinish.await()
                }
            }

            // Start Style A (DARK) recomposition to 0.96f
            vm.dragCloudChatSafeRatio(0.96f)
            vm.finishCloudSliderDrag()
            styleAStarted.await()

            // While Style A is still running, switch to Style B (ART_PLUS) and drag ratio away and back to original 0.72f!
            vm.switchCloudChatMode(IconTargetMode.ART_PLUS)
            vm.dragCloudChatSafeRatio(0.88f)
            vm.dragCloudChatSafeRatio(0.72f)
            vm.finishCloudSliderDrag()

            // Now let Style A complete!
            allowStyleAFinish.complete(Unit)
            awaitCondition(3_000L) {
                val d = vm.state.value.cloudChatSession?.slotDrafts?.get(slotDark)
                d != null && kotlin.math.abs(d.safeRatio - 0.96f) < 0.002f
            }

            val finalChat = vm.state.value.cloudChatSession!!
            assertEquals("A 风格最终记录比例应为 0.96", 0.96f, finalChat.slotSafeRatios[slotDark]!!, 0.002f)
            assertEquals("A 风格草稿实际渲染比例应为 0.96", 0.96f, finalChat.slotDrafts[slotDark]!!.safeRatio, 0.002f)
            assertEquals("A 风格输出图像必须与 0.96 比例一致", expectedDark096Sha, bitmapPngSha256(finalChat.slotDrafts[slotDark]!!.bundle.darkPack240))
            assertEquals("B 风格最终比例应保持原值 0.72", 0.72f, finalChat.slotSafeRatios[slotArt]!!, 0.002f)
            assertEquals("B 风格输出图像应保持原值 0.72", expectedArt072Sha, bitmapPngSha256(finalChat.slotDrafts[slotArt]!!.bundle.artPreview240))

            // --- Scenario 3B: Studio toggle brandTintWhite (true -> false) then immediately release slider at original ratio 0.72f ---
            val bg432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(25, 118, 210)) // Vibrant Brand Blue
            }
            val fg432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888).apply {
                val c = Canvas(this)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                c.drawRect(136f, 136f, 296f, 296f, p)
            }
            val full432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888).apply {
                val c = Canvas(this)
                c.drawBitmap(bg432, 0f, 0f, null)
                c.drawBitmap(fg432, 0f, 0f, null)
            }
            val prev240 = Bitmap.createScaledBitmap(full432, 240, 240, true)
            val preparedDark = composer.prepareLayers(
                layers = RawIconLayers(fg432 = fg432, bg432 = bg432, full432 = full432, legacy432 = null, preview240 = prev240),
                targetMode = IconTargetMode.DARK,
                includeLargeTiles = false,
            )
            val initialTintedBundle = composer.recomposeSingleMode(
                prepared = preparedDark,
                baseBundle = UnifiedIconComposer.emptyStubBundle,
                mode = IconTargetMode.DARK,
                config = baseCfg.copy(darkSafeRatio = 0.72f, tintPureWhiteForegroundWithBrand = true),
                includeLargeTiles = false,
            )
            val expectedUntintedBundle = composer.recomposeSingleMode(
                prepared = preparedDark,
                baseBundle = UnifiedIconComposer.emptyStubBundle,
                mode = IconTargetMode.DARK,
                config = baseCfg.copy(darkSafeRatio = 0.72f, tintPureWhiteForegroundWithBrand = false),
                includeLargeTiles = false,
            )
            val expectedUntintedSha = bitmapPngSha256(expectedUntintedBundle.darkPack240)
            val initialTintedSha = bitmapPngSha256(initialTintedBundle.darkPack240)
            assertFalse("测试夹具：品牌染色开/关输出图像应有明显差异", initialTintedSha == expectedUntintedSha)

            vm.setStudioSessionForTest(
                StudioSession(
                    app = dummyApp("com.example.slider3b", "品牌染色并发"),
                    targetMode = IconTargetMode.DARK,
                    originalPreview240 = prev240,
                    preparedLayers = preparedDark,
                    aiBaseBundle = initialTintedBundle,
                    previewBundle = initialTintedBundle,
                    modeSafeRatio = 0.72f,
                    renderedAtRatio = 0.72f,
                    brandTintWhite = true,
                ),
            )

            val tintRecomposeStarted = CompletableDeferred<Unit>()
            val allowTintRecomposeFinish = CompletableDeferred<Unit>()
            vm.testSliderRecomposeHook = {
                tintRecomposeStarted.complete(Unit)
                allowTintRecomposeFinish.await()
            }

            // Toggle brandTintWhite -> false, then immediately release slider at original ratio 0.72f!
            vm.updateStudioModeParams(newSafeRatio = 0.72f, newBrandTintWhite = false)
            tintRecomposeStarted.await()
            vm.dragStudioSafeRatio(0.72f)
            vm.finishStudioSliderDrag()
            allowTintRecomposeFinish.complete(Unit)

            awaitCondition(3_000L) {
                val b = vm.state.value.studioSession?.previewBundle
                b != null && bitmapPngSha256(b.darkPack240) == expectedUntintedSha
            }
            val finalStudio = vm.state.value.studioSession!!
            assertEquals(0.72f, finalStudio.modeSafeRatio, 0.002f)
            assertEquals(false, finalStudio.brandTintWhite)
            assertEquals("品牌染色关闭后立即在原比例松手，输出图像必须与关闭染色一致", expectedUntintedSha, bitmapPngSha256(finalStudio.previewBundle!!.darkPack240))

            // --- Scenario 3C: Fast drag-back on the SAME slider preserves original preview ---
            val dragAwayStarted = CompletableDeferred<Unit>()
            val allowDragAwayFinish = CompletableDeferred<Unit>()
            vm.testSliderRecomposeHook = {
                dragAwayStarted.complete(Unit)
                allowDragAwayFinish.await()
            }
            vm.dragStudioSafeRatio(1.02f)
            vm.finishStudioSliderDrag()
            dragAwayStarted.await()
            // Fast callback back to 0.72f on same slider before 1.02f finishes
            vm.dragStudioSafeRatio(0.72f)
            vm.finishStudioSliderDrag()
            allowDragAwayFinish.complete(Unit)
            delay(80L)
            val afterDragBack = vm.state.value.studioSession!!
            assertEquals(0.72f, afterDragBack.modeSafeRatio, 0.002f)
            assertEquals("同一滑块快速调回原值后，旧计算不得覆盖预览", expectedUntintedSha, bitmapPngSha256(afterDragBack.previewBundle!!.darkPack240))
        } finally {
            vm.testSliderRecomposeHook = null
            vm.clearForTest()
        }
    }

    // =========================================================================
    // Item 6: ROOT 模块 ZIP 重名 (Both exportStagedModuleZip and exportIconModuleZip deduplicate deterministically)
    // =========================================================================
    @Test(timeout = 25_000L)
    fun item6_rootModuleZipDuplicateEntry_deduplicatesWithDeterministicPriorityAcrossBothExports() {
        val spm = Shadows.shadowOf(app.packageManager)
        val targetPkg = PureIconScanner.PKG_PHONE_MANAGER_TARGET
        val shellPkg = PureIconScanner.PKG_PHONE_MANAGER_SHELL

        spm.installPackage(
            PackageInfo().apply {
                packageName = targetPkg
                applicationInfo = ApplicationInfo().apply { packageName = targetPkg }
            },
        )
        val shellActivity = ActivityInfo().apply {
            packageName = shellPkg
            name = "$shellPkg.MainActivity"
            applicationInfo = ApplicationInfo().apply { packageName = shellPkg }
        }
        spm.installPackage(
            PackageInfo().apply {
                packageName = shellPkg
                applicationInfo = shellActivity.applicationInfo
                activities = arrayOf(shellActivity)
            },
        )
        @Suppress("DEPRECATION")
        spm.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(shellPkg),
            ResolveInfo().apply { activityInfo = shellActivity },
        )

        val shellRecFg = makeSolidPngBytes(Color.rgb(240, 60, 60)) // UI canonical launcher shell edits win!
        val targetRecFg = makeSolidPngBytes(Color.rgb(40, 120, 240))
        val targetOnlyMono = makeSolidPngBytes(Color.rgb(20, 20, 20))
        val expectedShellSha = sha256Hex(shellRecFg)
        val expectedMonoSha = sha256Hex(targetOnlyMono)

        val outDlDir = newTempDir("module_zip_downloads")
        RootDeployer.testDownloadsDirOverride = outDlDir

        fun assertZipDeduplicatedAndDeterministic(zipPath: String, label: String) {
            val zipFileOnDisk = File(zipPath)
            assertTrue("$label 导出的 ZIP 文件应存在", zipFileOnDisk.isFile)
            val entryCounts = HashMap<String, Int>()
            ZipInputStream(zipFileOnDisk.inputStream().buffered()).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    entryCounts[e.name] = (entryCounts[e.name] ?: 0) + 1
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
            val recFgZipPath = "uxicons/$targetPkg/recfg.png"
            val monoZipPath = "uxicons/$targetPkg/monochrome.png"
            assertEquals("$label 中 $recFgZipPath 只能出现一次", 1, entryCounts[recFgZipPath])
            assertEquals("$label 中非冲突文件 $monoZipPath 应保留且只出现一次", 1, entryCounts[monoZipPath])

            ZipFile(zipFileOnDisk).use { zf ->
                val actualRecFg = zf.getInputStream(zf.getEntry(recFgZipPath)).use { it.readBytes() }
                val actualMono = zf.getInputStream(zf.getEntry(monoZipPath)).use { it.readBytes() }
                assertEquals("$label 冲突同名 PNG 必须稳定优先保留桌面入口壳包内容", expectedShellSha, sha256Hex(actualRecFg))
                assertEquals(expectedMonoSha, sha256Hex(actualMono))
            }
        }

        // Entrance 1: exportStagedModuleZip (tested in both [shell, target] and [target, shell] input orders)
        val stageRoot = RootDeployer.moduleStageRoot(app)
        File(File(stageRoot, shellPkg).apply { mkdirs() }, "recfg.png").writeBytes(shellRecFg)
        File(File(stageRoot, targetPkg).apply { mkdirs() }, "recfg.png").writeBytes(targetRecFg)
        File(File(stageRoot, targetPkg), "monochrome.png").writeBytes(targetOnlyMono)

        val stagedZip1 = RootDeployer.exportStagedModuleZip(app, listOf(shellPkg, targetPkg)).getOrThrow()
        assertZipDeduplicatedAndDeterministic(stagedZip1, "exportStagedModuleZip[shell,target]")
        Thread.sleep(1100L) // ensure distinct timestamp filename or overwrite cleanly
        val stagedZip2 = RootDeployer.exportStagedModuleZip(app, listOf(targetPkg, shellPkg)).getOrThrow()
        assertZipDeduplicatedAndDeterministic(stagedZip2, "exportStagedModuleZip[target,shell]")

        // Entrance 2: exportIconModuleZip (tested in both [shell, target] and [target, shell] input orders)
        val genRoot = newTempDir("gen_ux_export")
        File(File(genRoot, shellPkg).apply { mkdirs() }, "recfg.png").writeBytes(shellRecFg)
        File(File(genRoot, targetPkg).apply { mkdirs() }, "recfg.png").writeBytes(targetRecFg)
        File(File(genRoot, targetPkg), "monochrome.png").writeBytes(targetOnlyMono)

        val iconZip1 = RootDeployer.exportIconModuleZip(app, genRoot, listOf(shellPkg, targetPkg)).getOrThrow()
        assertZipDeduplicatedAndDeterministic(iconZip1, "exportIconModuleZip[shell,target]")
        val iconZip2 = RootDeployer.exportIconModuleZip(app, genRoot, listOf(targetPkg, shellPkg)).getOrThrow()
        assertZipDeduplicatedAndDeterministic(iconZip2, "exportIconModuleZip[target,shell]")
    }

    // =========================================================================
    // Item 7: v1.1 备份兼容 (Missing pack_style with use_monet=false: ART+ only, Dark only, all 3 while receiver is MONET; plus use_monet=true)
    // =========================================================================
    @Test(timeout = 25_000L)
    fun item7_v11LegacyBackupCompatibility_missingPackStyleWithUseMonetFlag() = runBlocking(Dispatchers.Default) {
        val samplePng = makeSolidPngBytes(Color.rgb(80, 150, 240))
        val backupsDir = RootDeployer.folderBackupsDir(app)

        fun writeLegacyV11Backup(
            fileName: String,
            useMonet: Boolean,
            includeDark: Boolean,
            includeArt: Boolean,
            includeMonet: Boolean,
        ) {
            val f = File(backupsDir, fileName)
            val meta = """
                source_mode=NORMAL
                display_time=2026-10-01 12:00
                app_count=1
                use_monet=$useMonet
                corner_preset=ROUNDED_RECT
            """.trimIndent() + "\n"
            ZipOutputStream(f.outputStream().buffered()).use { zos ->
                zos.putNextEntry(ZipEntry("backup_meta.properties"))
                zos.write(meta.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                if (includeDark) {
                    zos.putNextEntry(ZipEntry("iconpack_stage/dark/com.example.demo.png"))
                    zos.write(samplePng)
                    zos.closeEntry()
                }
                if (includeArt) {
                    zos.putNextEntry(ZipEntry("iconpack_stage/art_plus/com.example.demo.png"))
                    zos.write(samplePng)
                    zos.closeEntry()
                }
                if (includeMonet) {
                    zos.putNextEntry(ZipEntry("iconpack_stage/monet/com.example.demo.png"))
                    zos.write(samplePng)
                    zos.closeEntry()
                }
            }
        }

        val vm = MainViewModel(app)
        vm.testSkipPackBuildOnImport = true
        try {
            awaitCondition { !vm.state.value.isLoading }

            // 7A: use_monet=false, ART+ only -> selects ART_PLUS
            CompanionIconPackBuilder.clearPackStage(app, null)
            writeLegacyV11Backup("v11_art_only.zip", useMonet = false, includeDark = false, includeArt = true, includeMonet = false)
            vm.updatePackStyle(IconPackStyle.DARK)
            val sumArt = CompanionIconPackBuilder.importLocalBackupIntoPackStage(app, "v11_art_only.zip").getOrThrow()
            vm.applyNormalPackImportSummaryForTest(sumArt)
            assertEquals("仅 ART+ 的 v1.1 旧备份应选中 ART+", IconPackStyle.ART_PLUS, vm.state.value.packStyle)

            // 7B: use_monet=false, Dark only -> selects DARK
            CompanionIconPackBuilder.clearPackStage(app, null)
            writeLegacyV11Backup("v11_dark_only.zip", useMonet = false, includeDark = true, includeArt = false, includeMonet = false)
            vm.updatePackStyle(IconPackStyle.MONET)
            val sumDark = CompanionIconPackBuilder.importLocalBackupIntoPackStage(app, "v11_dark_only.zip").getOrThrow()
            vm.applyNormalPackImportSummaryForTest(sumDark)
            assertEquals("仅暗色的 v1.1 旧备份应选中暗色", IconPackStyle.DARK, vm.state.value.packStyle)

            // 7C: use_monet=false, ALL THREE styles present, receiver currently on MONET -> must select available non-Monet style!
            CompanionIconPackBuilder.clearPackStage(app, null)
            writeLegacyV11Backup("v11_all_three_non_monet.zip", useMonet = false, includeDark = true, includeArt = true, includeMonet = true)
            vm.updatePackStyle(IconPackStyle.MONET)
            val sumAll3 = CompanionIconPackBuilder.importLocalBackupIntoPackStage(app, "v11_all_three_non_monet.zip").getOrThrow()
            vm.applyNormalPackImportSummaryForTest(sumAll3)
            assertFalse(
                "use_monet=false 且三风格均存在、接收端原为莫奈时，绝不能保持莫奈，必须选中可用非莫奈风格",
                vm.state.value.packStyle == IconPackStyle.MONET,
            )
            assertTrue(
                vm.state.value.packStyle == IconPackStyle.DARK || vm.state.value.packStyle == IconPackStyle.ART_PLUS,
            )

            // 7D: use_monet=true -> selects MONET normally
            CompanionIconPackBuilder.clearPackStage(app, null)
            writeLegacyV11Backup("v11_monet_true.zip", useMonet = true, includeDark = true, includeArt = true, includeMonet = true)
            vm.updatePackStyle(IconPackStyle.DARK)
            val sumMonet = CompanionIconPackBuilder.importLocalBackupIntoPackStage(app, "v11_monet_true.zip").getOrThrow()
            vm.applyNormalPackImportSummaryForTest(sumMonet)
            assertEquals("use_monet=true 的旧备份应正常还原为莫奈", IconPackStyle.MONET, vm.state.value.packStyle)
        } finally {
            vm.testSkipPackBuildOnImport = false
            vm.clearForTest()
        }
    }

    // =========================================================================
    // Item 8: 图片流解码 (SafeBitmaps.decodeStream reopenable real PNG stream + maxEdge + stream closure + corrupted inputs)
    // =========================================================================
    @Test(timeout = 25_000L)
    fun item8_safeBitmapsDecodeStream_reopenableRealPngAndCorruptedInputs() {
        val realPngBytes = makeSolidPngBytes(Color.rgb(32, 180, 120), w = 1600, h = 1200)
        val openCount = AtomicInteger(0)
        val closeCount = AtomicInteger(0)

        val decoded = SafeBitmaps.decodeStream(
            openStream = {
                openCount.incrementAndGet()
                object : FilterInputStream(ByteArrayInputStream(realPngBytes)) {
                    private var closed = false
                    override fun close() {
                        if (!closed) {
                            closed = true
                            closeCount.incrementAndGet()
                        }
                        super.close()
                    }
                }
            },
            maxEdge = 400,
        )

        assertNotNull("可重新打开的真实 PNG 输入流必须解码出非空位图", decoded)
        assertTrue(
            "采样后尺寸必须符合 maxEdge=400 (actual=${decoded!!.width}x${decoded.height})",
            maxOf(decoded.width, decoded.height) <= 400,
        )
        assertEquals("应以 4:3 等比采样到 400x300", 400, decoded.width)
        assertEquals(300, decoded.height)
        assertEquals("应打开两次输入流（首次探边界，二次采样解码）", 2, openCount.get())
        assertEquals("两次打开的输入流均必须正确关闭", 2, closeCount.get())
        decoded.recycle()

        // Corrupted Input A: completely invalid header
        val badHeaderOpens = AtomicInteger(0)
        val badHeaderCloses = AtomicInteger(0)
        val badHeaderRes = SafeBitmaps.decodeStream(
            openStream = {
                badHeaderOpens.incrementAndGet()
                object : FilterInputStream(ByteArrayInputStream("NOT_A_VALID_PNG_DATA".toByteArray(Charsets.UTF_8))) {
                    private var closed = false
                    override fun close() {
                        if (!closed) {
                            closed = true
                            badHeaderCloses.incrementAndGet()
                        }
                        super.close()
                    }
                }
            },
            maxEdge = 400,
        )
        assertNull("损坏头部输入流必须安全返回 null", badHeaderRes)
        assertEquals(1, badHeaderOpens.get())
        assertEquals("损坏头部打开的流必须正确关闭", badHeaderOpens.get(), badHeaderCloses.get())

        // Corrupted Input B: valid 33-byte PNG IHDR header (passes bounds pass 1) + truncated/corrupted IDAT body
        val truncatedAfterIhdr = realPngBytes.copyOfRange(0, 40)
        val truncOpens = AtomicInteger(0)
        val truncCloses = AtomicInteger(0)
        val truncRes = SafeBitmaps.decodeStream(
            openStream = {
                truncOpens.incrementAndGet()
                object : FilterInputStream(ByteArrayInputStream(truncatedAfterIhdr)) {
                    private var closed = false
                    override fun close() {
                        if (!closed) {
                            closed = true
                            truncCloses.incrementAndGet()
                        }
                        super.close()
                    }
                }
            },
            maxEdge = 400,
        )
        assertNull("IHDR 有效但数据体截断损坏的 PNG 必须安全返回 null", truncRes)
        assertTrue(truncOpens.get() >= 1)
        assertEquals("所有已打开的损坏输入流均必须正确关闭", truncOpens.get(), truncCloses.get())
    }

    // =========================================================================
    // Item 9: 独立伴生图标包构建、APK v2/v3 签名校验、密钥备份还原与主包零内嵌私钥保证
    // =========================================================================
    @Test(timeout = 35_000L)
    fun item9_standaloneCompanionPack_buildsValidV2V3SignedApkWithZeroEmbeddedPrivateKey() {
        val assetNames = app.assets.list("").orEmpty().toList()
        assertFalse(
            "主应用 assets 严禁内嵌任何 .pk8 或 .der 签名密钥文件: $assetNames",
            assetNames.any { it.endsWith(".pk8", ignoreCase = true) || it.endsWith(".der", ignoreCase = true) },
        )

        val darkPng = makeSolidPngBytes(Color.rgb(42, 48, 58), w = 240, h = 240)
        val monetMaskBmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            c.drawCircle(120f, 120f, 70f, p)
        }
        val monetPng = ByteArrayOutputStream().use { bos ->
            monetMaskBmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bos.toByteArray()
        }
        monetMaskBmp.recycle()

        val darkStageDir = File(app.filesDir, "iconpack_stage/dark").apply { mkdirs() }
        val monetStageDir = File(app.filesDir, "iconpack_stage/monet").apply { mkdirs() }
        File(darkStageDir, "com.demo.chat.png").writeBytes(darkPng)
        File(monetStageDir, "com.demo.chat.png").writeBytes(monetPng)

        // 1. Build HYPERELLIPSE DARK standalone companion APK & verify v2+v3 signatures + structure
        val darkApk = CompanionIconPackBuilder.buildSignedIconPackApk(
            context = app,
            packStyle = IconPackStyle.DARK,
            cornerPreset = IconPackCornerPreset.HYPERELLIPSE,
        ).getOrThrow()
        assertTrue(darkApk.isFile && darkApk.length() > 1024L)

        val darkVerify = ApkVerifier.Builder(darkApk)
            .setMinCheckedPlatformVersion(24)
            .build()
            .verify()
        assertTrue(
            "独立伴生图标包必须通过 apksig 签名校验: verified=${darkVerify.isVerified}, v2=${darkVerify.isVerifiedUsingV2Scheme}, v3=${darkVerify.isVerifiedUsingV3Scheme}, v31=${darkVerify.isVerifiedUsingV31Scheme}, allErrors=${darkVerify.allErrors}",
            darkVerify.isVerified && darkVerify.isVerifiedUsingV2Scheme && darkVerify.isVerifiedUsingV3Scheme,
        )
        val firstCertDer = darkVerify.signerCertificates.single().encoded

        ZipFile(darkApk).use { zf ->
            val names = zf.entries().asSequence().map { it.name }.toSet()
            assertTrue(names.contains("resources.arsc"))
            assertTrue(names.contains("AndroidManifest.xml"))
            assertTrue(names.contains("res/xml/appfilter.xml"))
            assertTrue(names.contains("assets/appfilter.xml"))
            assertTrue(names.contains("res/drawable-nodpi/ic_pack_logo.png"))
            assertTrue(names.contains("res/drawable-nodpi/ic_pack_umask.png"))
            assertTrue(names.contains("res/drawable-nodpi/ic_pack_u0001.png"))
            assertFalse(
                "伴生图标包必须为纯资源无代码包，不得包含任何 .dex / .so / .pk8",
                names.any { it.endsWith(".dex") || it.endsWith(".so") || it.endsWith(".pk8") || it.endsWith(".der") },
            )
            val arscEntry = zf.getEntry("resources.arsc")
            assertEquals("resources.arsc 必须以 STORED 无压缩方式存储", ZipEntry.STORED, arscEntry.method)
            val plainXml = zf.getInputStream(zf.getEntry("assets/appfilter.xml")).readBytes().toString(Charsets.UTF_8)
            assertTrue(plainXml.contains("com.demo.chat"))
            assertTrue(plainXml.contains("ic_pack_umask"))
            assertTrue(plainXml.contains("cosicons_style=\"DARK\""))
        }

        // 2. Build MONET CIRCLE standalone companion APK & verify day+night drawables + identical local signer
        val monetApk = CompanionIconPackBuilder.buildSignedIconPackApk(
            context = app,
            packStyle = IconPackStyle.MONET,
            cornerPreset = IconPackCornerPreset.CIRCLE,
        ).getOrThrow()
        val monetVerify = ApkVerifier.Builder(monetApk)
            .setMinCheckedPlatformVersion(24)
            .build()
            .verify()
        assertTrue(monetVerify.isVerified && monetVerify.isVerifiedUsingV2Scheme && monetVerify.isVerifiedUsingV3Scheme)
        assertTrue(
            "同一设备重复构建伴生图标包必须复用相同的本地签名证书以支持免卸载覆盖更新",
            firstCertDer.contentEquals(monetVerify.signerCertificates.single().encoded),
        )
        ZipFile(monetApk).use { zf ->
            val names = zf.entries().asSequence().map { it.name }.toSet()
            assertTrue(names.contains("res/drawable-nodpi/ic_pack_u0001.png"))
            assertTrue(names.contains("res/drawable-night-nodpi/ic_pack_u0001.png"))
        }

        // 3. Backup -> wipe local signer -> restore backup -> rebuilt companion APK retains original certificate
        val backupItem = CompanionIconPackBuilder.backupNormalPackData(
            context = app,
            packStyle = IconPackStyle.MONET,
            cornerPreset = IconPackCornerPreset.CIRCLE,
        ).getOrThrow()
        File(app.filesDir, "companion_pack_signer").deleteRecursively()
        File(app.filesDir, "iconpack_stage").deleteRecursively()

        CompanionIconPackBuilder.importLocalBackupIntoPackStage(app, backupItem.fileName).getOrThrow()
        val restoredApk = CompanionIconPackBuilder.buildSignedIconPackApk(
            context = app,
            packStyle = IconPackStyle.MONET,
            cornerPreset = IconPackCornerPreset.CIRCLE,
        ).getOrThrow()
        val restoredVerify = ApkVerifier.Builder(restoredApk)
            .setMinCheckedPlatformVersion(24)
            .build()
            .verify()
        assertTrue(restoredVerify.isVerified)
        assertTrue(
            "从备份还原后重新构建的伴生图标包应保持原本地签名证书一致",
            firstCertDer.contentEquals(restoredVerify.signerCertificates.single().encoded),
        )
    }
}
