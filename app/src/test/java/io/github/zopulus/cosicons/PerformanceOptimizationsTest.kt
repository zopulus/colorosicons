package io.github.zopulus.cosicons

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.zopulus.cosicons.core.AiRedrawBackend
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.CloudAiRedrawEngine
import io.github.zopulus.cosicons.core.CompanionIconPackBuilder
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.OnnxSalientSegmenter
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.ShellResult
import io.github.zopulus.cosicons.core.StudioStyleConfig
import io.github.zopulus.cosicons.core.UnifiedIconComposer
import io.github.zopulus.cosicons.core.WorkMode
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
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PerformanceOptimizationsTest {

    private lateinit var app: Application
    private val tempDirs = ArrayList<File>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        CloudAiRedrawEngine.testForceRestageFailure = false
        CloudAiRedrawEngine.testLastRestageThreadName = null
        CompanionIconPackBuilder.testPackDirScanCount.set(0)
        RootDeployer.testSuExecutor = { ShellResult(0, "OK", "") }
        File(app.filesDir, "ai_chat_history").deleteRecursively()
        File(app.filesDir, "ai_att_staging").deleteRecursively()
        File(app.filesDir, "iconpack_stage").deleteRecursively()
        File(app.filesDir, "module_stage").deleteRecursively()
    }

    @After
    fun tearDown() {
        CloudAiRedrawEngine.testForceRestageFailure = false
        CloudAiRedrawEngine.testLastRestageThreadName = null
        CompanionIconPackBuilder.testPackDirScanCount.set(0)
        RootDeployer.testSuExecutor = null
        tempDirs.forEach { runCatching { it.deleteRecursively() } }
        tempDirs.clear()
        Dispatchers.resetMain()
    }

    private fun newTempDir(prefix: String): File {
        val dir = Files.createTempDirectory(prefix).toFile()
        tempDirs.add(dir)
        return dir
    }

    private fun dummyApp(pkg: String, label: String = pkg): AppIconEntry = AppIconEntry(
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

    private fun geminiLayeredArtPlusResponse(): MockResponse {
        val dualSvg = """
            <svg data-slot="1x1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" width="240" height="240">
              <g id="bg"><rect width="240" height="240" fill="#1E88E5"/></g>
              <g id="fg"><circle cx="120" cy="120" r="64" fill="#FFFFFF"/></g>
            </svg>
        """.trimIndent()
        val body = JSONObject().put(
            "candidates",
            JSONArray().put(
                JSONObject().put(
                    "content",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", "已完成分层 ART+ 重绘\n```xml\n$dualSvg\n```")),
                    ),
                ),
            ),
        )
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json; charset=utf-8")
            .setBody(body.toString())
    }

    private suspend fun awaitCondition(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(20L)
            }
        }
    }

    // =========================================================================
    // Optimization 1: 把撤回附件的文件复制移出主线程，复制成功后再提交撤回
    // =========================================================================
    @Test(timeout = 25_000L)
    fun opt1_revertAttachmentsRunsOffMainThreadAndRollsBackOnCopyFailure() {
        assertTrue("Robolectric @Test 入口应在主线程执行", Thread.currentThread() === Looper.getMainLooper().thread)
        val mainThreadName = Looper.getMainLooper().thread.name
        val server = MockWebServer()
        server.start()
        val vm = MainViewModel(app)
        try {
            val targetApp = dummyApp("com.example.opt1revert", "撤回IO线程测试")
            val srcDir = newTempDir("opt1_pdf")
            val payloadA = ByteArray(256 * 1024) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
            val payloadB = ByteArray(256 * 1024) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
            val pdfA = File(srcDir, "a.pdf").apply { writeBytes("%PDF-1.7\n".toByteArray() + payloadA) }
            val pdfB = File(srcDir, "b.pdf").apply { writeBytes("%PDF-1.7\n".toByteArray() + payloadB) }

            val userMsgId = runBlocking(Dispatchers.Default) {
                awaitCondition { !vm.state.value.isLoading }
                vm.setAiRedrawBackend(AiRedrawBackend.CLOUD)
                vm.saveAiProvider(
                    existingId = null,
                    name = "FakeGeminiOpt1",
                    baseUrl = server.url("/v1beta").toString(),
                    apiKey = "fake-key",
                    suggestedModels = listOf("gemini-2.5-pro"),
                )

                vm.openCloudChatForApp(targetApp)
                awaitCondition { vm.state.value.cloudChatSession?.isRestoringHistory == false }

                vm.addCloudAttachment(Uri.fromFile(pdfA))
                awaitCondition { vm.state.value.cloudChatSession?.pendingAttachments?.size == 1 }
                vm.addCloudAttachment(Uri.fromFile(pdfB))
                awaitCondition { vm.state.value.cloudChatSession?.pendingAttachments?.size == 2 }

                server.enqueue(geminiLayeredArtPlusResponse())
                vm.sendCloudChatMessage("带双附件生成")
                awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
                vm.awaitPendingHistoryWritesForTest()
                vm.state.value.cloudChatSession!!.messages.first { it.isUser }.id
            }

            // Case A: Inject copy failure -> call revert directly on Main thread -> MUST NOT commit or lose message/history!
            File(app.filesDir, "ai_att_staging").deleteRecursively()
            CloudAiRedrawEngine.testForceRestageFailure = true
            vm.revertCloudChatMessage(userMsgId)
            runBlocking(Dispatchers.Default) {
                vm.awaitPendingHistoryWritesForTest()
                awaitCondition { vm.state.value.cloudChatSession?.isReverting == false }
            }

            val afterFailedRevert = vm.state.value.cloudChatSession!!
            assertEquals("复制失败时原对话消息不得被撤回删除", 2, afterFailedRevert.messages.size)
            assertEquals("复制失败时待发送附件区应保持为空", 0, afterFailedRevert.pendingAttachments.size)
            val leakedStaging = File(app.filesDir, "ai_att_staging").listFiles().orEmpty()
            assertEquals("复制失败时不得残留半成品暂存文件", 0, leakedStaging.size)
            assertTrue("磁盘历史记录仍必须完好保留", AiChatHistoryStore.hasSavedSessionOnDisk(app, targetApp.packageName))

            // Case B: Normal revert invoked directly on Main thread -> copy executes on Dispatchers.IO worker thread, then commits!
            CloudAiRedrawEngine.testForceRestageFailure = false
            CloudAiRedrawEngine.testLastRestageThreadName = null
            vm.revertCloudChatMessage(userMsgId)
            runBlocking(Dispatchers.Default) {
                vm.awaitPendingHistoryWritesForTest()
                awaitCondition {
                    val s = vm.state.value.cloudChatSession
                    s != null && !s.isReverting && s.messages.isEmpty() && s.pendingAttachments.size == 2
                }
            }

            val workerThread = CloudAiRedrawEngine.testLastRestageThreadName
            assertNotNull("应记录执行附件复制的线程名", workerThread)
            assertNotEquals("撤回附件复制必须在后台 IO 线程执行，不得跑在主线程", mainThreadName, workerThread)
            val restoredFiles = vm.state.value.cloudChatSession!!.pendingAttachments.mapNotNull { it.payloadFile }
            assertEquals(2, restoredFiles.size)
            assertEquals(pdfA.length(), restoredFiles[0].length())
            assertEquals(pdfB.length(), restoredFiles[1].length())
        } finally {
            vm.clearForTest()
            server.shutdown()
        }
    }

    // =========================================================================
    // Optimization 2: 普通模式 ART+ 预览按需生成大规格图层（省约 6.78 MiB/草稿，切 ROOT 或导出时再生成）
    // =========================================================================
    @Test(timeout = 25_000L)
    fun opt2_normalModeArtPlusDefersLargeTilesSaving6_78MiB_andGeneratesOnRootSwitchOrExport() = runBlocking(Dispatchers.Default) {
        val composer = UnifiedIconComposer(OnnxSalientSegmenter(app))
        val fg704 = Bitmap.createBitmap(704, 704, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            setPixel(352, 352, Color.WHITE)
        }
        val bg704 = Bitmap.createBitmap(704, 704, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(30, 136, 229))
        }

        fun uniqueOwnedBytes(bundle: io.github.zopulus.cosicons.core.GeneratedStudioBundle): Int {
            val stub = UnifiedIconComposer.stubBitmap1x1
            return bundle.allBitmaps()
                .filter { it !== stub && !it.isRecycled }
                .distinctBy { System.identityHashCode(it) }
                .sumOf { it.allocationByteCount }
        }

        val normalBundle = composer.composeFromCloudRedraw(
            aiBitmap = fg704,
            alreadyTransparentForeground = true,
            targetMode = IconTargetMode.ART_PLUS,
            baseBundle = null,
            config = StudioStyleConfig(),
            artBgBitmap = bg704,
            includeLargeTiles = false,
        )
        val rootBundle = composer.composeFromCloudRedraw(
            aiBitmap = fg704,
            alreadyTransparentForeground = true,
            targetMode = IconTargetMode.ART_PLUS,
            baseBundle = null,
            config = StudioStyleConfig(),
            artBgBitmap = bg704,
            includeLargeTiles = true,
        )
        try {
            assertFalse("普通模式 ART+ 草稿不应预生成 6 张大图", normalBundle.hasArtPlusLargeTiles)
            assertTrue("ROOT 模式 ART+ 草稿应包含全部 6 张大图", rootBundle.hasArtPlusLargeTiles)
            assertEquals(240, normalBundle.artPreview240.width)
            assertEquals(240, normalBundle.recFg240.width)
            assertEquals(240, normalBundle.recBg240.width)

            // 6 large ARGB_8888 bitmaps: 2*(704*704*4) + 2*(240*820*4) + 2*(820*240*4) = 7,113,728 bytes (6.784 MiB)
            val savedBytes = uniqueOwnedBytes(rootBundle) - uniqueOwnedBytes(normalBundle)
            assertEquals("普通模式每个分层 ART+ 草稿应精确节省 7,113,728 字节（约 6.78 MiB）", 7_113_728, savedBytes)
        } finally {
            normalBundle.recycleOwnedBitmaps()
            rootBundle.recycleOwnedBitmaps()
            fg704.recycle()
            bg704.recycle()
        }

        // End-to-end ViewModel check: Normal Mode AI redraw -> deferred -> (A) export stages full tiles, (B) switching to ROOT hydrates
        val server = MockWebServer()
        server.start()
        val vm = MainViewModel(app)
        try {
            awaitCondition { !vm.state.value.isLoading }
            assertEquals(WorkMode.NORMAL, vm.state.value.workMode)
            vm.setAiRedrawBackend(AiRedrawBackend.CLOUD)
            vm.saveAiProvider(
                existingId = null,
                name = "FakeGeminiOpt2",
                baseUrl = server.url("/v1beta").toString(),
                apiKey = "fake-key",
                suggestedModels = listOf("gemini-2.5-pro"),
            )

            // (A) Export path: generate ART+ draft in Normal Mode, then export to module stage
            val appExport = dummyApp("com.example.opt2export", "按需导出测试")
            vm.openCloudChatForApp(appExport)
            awaitCondition { vm.state.value.cloudChatSession?.isRestoringHistory == false }
            vm.switchCloudChatMode(IconTargetMode.ART_PLUS)
            server.enqueue(geminiLayeredArtPlusResponse())
            vm.sendCloudChatMessage("普通模式生成 ART+")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            vm.awaitPendingHistoryWritesForTest()

            val draftBeforeExport = vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD, IconTargetMode.ART_PLUS)!!
            assertFalse("普通模式下会话中的 ART+ 草稿不应持有大图", draftBeforeExport.bundle.hasArtPlusLargeTiles)

            vm.stageCloudChatCurrentMode()
            awaitCondition {
                val s = vm.state.value.cloudChatSession
                s != null && !s.isApplying && File(File(RootDeployer.moduleStageRoot(app), appExport.packageName), "recfg_2x2.png").isFile
            }
            val stageDir = File(RootDeployer.moduleStageRoot(app), appExport.packageName)
            val bounds2x2 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(File(stageDir, "recfg_2x2.png").absolutePath, bounds2x2)
            assertEquals(704, bounds2x2.outWidth)
            assertEquals(704, bounds2x2.outHeight)
            val bounds2x1 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(File(stageDir, "recbg_2x1.png").absolutePath, bounds2x1)
            assertEquals(820, bounds2x1.outWidth)
            assertEquals(240, bounds2x1.outHeight)
            val bounds1x2 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(File(stageDir, "recfg_1x2.png").absolutePath, bounds1x2)
            assertEquals(240, bounds1x2.outWidth)
            assertEquals(820, bounds1x2.outHeight)

            // (B) Switch WorkMode NORMAL -> ROOT path: Normal Mode ART+ draft automatically hydrates 6 large bitmaps
            val appSwitch = dummyApp("com.example.opt2switch", "切换ROOT按需生成测试")
            vm.openCloudChatForApp(appSwitch)
            awaitCondition { vm.state.value.cloudChatSession?.app?.packageName == appSwitch.packageName && !vm.state.value.cloudChatSession!!.isRestoringHistory }
            vm.switchCloudChatMode(IconTargetMode.ART_PLUS)
            server.enqueue(geminiLayeredArtPlusResponse())
            vm.sendCloudChatMessage("普通模式第二张 ART+")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            vm.awaitPendingHistoryWritesForTest()

            val draftBeforeSwitch = vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD, IconTargetMode.ART_PLUS)!!
            assertFalse("切到 ROOT 前不应生成大图", draftBeforeSwitch.bundle.hasArtPlusLargeTiles)

            vm.requestSwitchWorkMode(WorkMode.ROOT, confirmNonCos17 = true)
            awaitCondition {
                vm.state.value.workMode == WorkMode.ROOT &&
                    vm.state.value.cloudChatSession
                        ?.draftFor(AiRedrawBackend.CLOUD, IconTargetMode.ART_PLUS)
                        ?.bundle
                        ?.hasArtPlusLargeTiles == true
            }
            val hydratedBundle = vm.state.value.cloudChatSession!!.draftFor(AiRedrawBackend.CLOUD, IconTargetMode.ART_PLUS)!!.bundle
            assertEquals(704, hydratedBundle.recFg2x2.width)
            assertEquals(704, hydratedBundle.recBg2x2.width)
            assertEquals(820, hydratedBundle.recFg2x1.width)
            assertEquals(240, hydratedBundle.recFg1x2.width)
        } finally {
            vm.clearForTest()
            server.shutdown()
        }
    }

    // =========================================================================
    // Optimization 3: 合并批量暂存结束后的重复扫描（三风格目录遍历从 12 次减为 6 次，且计数一致）
    // =========================================================================
    @Test(timeout = 25_000L)
    fun opt3_batchPackStagingScansThreeStyleDirs6TimesInsteadOf12() = runBlocking(Dispatchers.Default) {
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val testPkgs = listOf("com.example.batchscan1", "com.example.batchscan2")
        for ((i, pkg) in testPkgs.withIndex()) {
            val appInfo = ApplicationInfo().apply {
                packageName = pkg
                name = "BatchApp$i"
                nonLocalizedLabel = "BatchApp$i"
            }
            val actInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.MainActivity"
                applicationInfo = appInfo
                exported = true
            }
            val pkgInfo = PackageInfo().apply {
                packageName = pkg
                applicationInfo = appInfo
                activities = arrayOf(actInfo)
            }
            shadowPm.installPackage(pkgInfo)
            @Suppress("DEPRECATION")
            shadowPm.addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),
                ResolveInfo().apply { activityInfo = actInfo },
            )
            shadowPm.setUnbadgedApplicationIcon(pkg, ColorDrawable(if (i == 0) Color.BLUE else Color.RED))
        }

        val vm = MainViewModel(app)
        try {
            awaitCondition { !vm.state.value.isLoading }
            val entries = testPkgs.mapIndexed { idx, pkg -> dummyApp(pkg, "批量测试$idx") }
            vm.setAppsForTest(entries)
            vm.setLocalMode(IconTargetMode.DARK)
            vm.enterLocalMultiSelect(testPkgs[0])
            vm.toggleLocalSelection(IconTargetMode.DARK, testPkgs[1])
            assertEquals(testPkgs.toSet(), vm.state.value.selectedForLocal(IconTargetMode.DARK))

            CompanionIconPackBuilder.testPackDirScanCount.set(0)
            vm.runBatchPackAction(IconTargetMode.DARK, installNow = false)
            awaitCondition {
                vm.state.value.batchProgress == null &&
                    !vm.state.value.localSelecting &&
                    vm.state.value.packStagedByMode.dark.size == 2
            }
            // Give any stray trailing finally block time if one existed
            delay(120L)

            assertEquals(
                "批量暂存正常完成路径的三风格目录遍历次数应从 12 次减为 6 次（scanPackStage 3 次 + scanPendingPackStage 3 次）",
                6,
                CompanionIconPackBuilder.testPackDirScanCount.get(),
            )
            assertEquals(testPkgs.toSet(), vm.state.value.packStagedByMode.dark)
            assertEquals(testPkgs.toSet(), vm.state.value.packPendingByMode.dark)
        } finally {
            vm.clearForTest()
        }
    }
}
