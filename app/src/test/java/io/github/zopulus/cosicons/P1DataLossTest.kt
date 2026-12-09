package io.github.zopulus.cosicons

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import io.github.zopulus.cosicons.core.AiRedrawBackend
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.CloudAiRedrawEngine
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.PureIconScanner
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.ShellResult
import io.github.zopulus.cosicons.core.StudioStyleConfig
import io.github.zopulus.cosicons.core.UnifiedIconComposer
import io.github.zopulus.cosicons.core.OnnxSalientSegmenter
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class P1DataLossTest {

    private lateinit var app: Application
    private val tempDirs = ArrayList<File>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        AiChatHistoryStore.clearAllHistory(app)
        File(app.filesDir, "ai_att_staging").deleteRecursively()
        File(app.filesDir, "original_backups").deleteRecursively()
        File(app.filesDir, "generated_uxicons").deleteRecursively()
        RootDeployer.testSuExecutor = null
        RootDeployer.testUxRootOverride = null
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        RootDeployer.testSuExecutor = null
        RootDeployer.testUxRootOverride = null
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

    private fun buildSamplePdfBytes(tag: String): ByteArray {
        val pdfText = """
            %PDF-1.7
            1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [] /Count 0 >> endobj
            %PayloadTag:$tag
            %%EOF
        """.trimIndent()
        return pdfText.toByteArray(Charsets.UTF_8)
    }

    private fun makeSolidPngBytes(color: Int, size: Int = 240): ByteArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        return ByteArrayOutputStream().use { bos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bmp.recycle()
            bos.toByteArray()
        }
    }

    private fun geminiSvgSuccessResponse(): MockResponse {
        val svg = """<svg data-slot="1x1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" width="240" height="240"><rect width="240" height="240" fill="#1565C0"/><circle cx="120" cy="120" r="64" fill="#FFFFFF"/></svg>"""
        val body = JSONObject().put(
            "candidates",
            JSONArray().put(
                JSONObject().put(
                    "content",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "已完成重绘\n```xml\n$svg\n```"))),
                ),
            ),
        )
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "application/json; charset=utf-8")
            .setBody(body.toString())
    }

    private fun extractCapturedPdfBytesFromGeminiRequest(requestBody: String): ByteArray? {
        val root = JSONObject(requestBody)
        val contents = root.optJSONArray("contents") ?: return null
        for (i in contents.length() - 1 downTo 0) {
            val parts = contents.optJSONObject(i)?.optJSONArray("parts") ?: continue
            for (j in 0 until parts.length()) {
                val inline = parts.optJSONObject(j)?.optJSONObject("inlineData") ?: continue
                if (inline.optString("mimeType") == "application/pdf") {
                    val b64 = inline.optString("data")
                    if (b64.isNotEmpty()) {
                        return Base64.decode(b64, Base64.DEFAULT)
                    }
                }
            }
        }
        return null
    }

    private suspend fun awaitCondition(timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(20L)
            }
        }
    }

    @Test(timeout = 25_000L)
    fun p1a_revertReloadedPdfMessage_whenHistoryBecomesEmpty_preservesPdfOnResend() = runBlocking(Dispatchers.Default) {
        runRevertReloadedPdfScenario(keepPriorMessage = false)
    }

    @Test(timeout = 25_000L)
    fun p1a_revertReloadedPdfMessage_whenOtherMessagesRemain_preservesPdfOnResend() = runBlocking(Dispatchers.Default) {
        runRevertReloadedPdfScenario(keepPriorMessage = true)
    }

    private suspend fun runRevertReloadedPdfScenario(keepPriorMessage: Boolean) {
        val server = MockWebServer()
        server.start()
        try {
            val vm = MainViewModel(app)
            awaitCondition { !vm.state.value.isLoading }

            vm.setAiRedrawBackend(AiRedrawBackend.CLOUD)
            vm.saveAiProvider(
                existingId = null,
                name = "FakeGemini",
                baseUrl = server.url("/v1beta").toString(),
                apiKey = "fake-gemini-key",
                suggestedModels = listOf("gemini-2.5-pro"),
            )

            val targetApp = AppIconEntry(
                packageName = if (keepPriorMessage) "com.example.pdfkeep" else "com.example.pdfempty",
                label = "PDF测试应用",
                hasNativeMonochrome = false,
                hasBuiltInDark = false,
                hasOfficialMonochrome = false,
                hasOfficialDark = false,
                hasOfficialArtPlus = false,
                hasUxMonochrome = false,
                hasUxDark = false,
                hasUxArtPlus = false,
            )

            vm.openCloudChatForApp(targetApp)
            awaitCondition { vm.state.value.cloudChatSession?.isRestoringHistory == false }

            if (keepPriorMessage) {
                // Keep an earlier turn (e.g. in DARK mode) so session is NOT empty after reverting the ART_PLUS PDF turn.
                vm.switchCloudChatMode(IconTargetMode.DARK)
                server.enqueue(geminiSvgSuccessResponse())
                vm.sendCloudChatMessage("先生成一版暗色草稿")
                awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
                assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
                vm.awaitPendingHistoryWritesForTest()
                vm.switchCloudChatMode(IconTargetMode.ART_PLUS)
                vm.awaitPendingHistoryWritesForTest()
            }

            val pdfBytes = buildSamplePdfBytes(if (keepPriorMessage) "WITH_OTHER_MESSAGES" else "EMPTY_AFTER_REVERT")
            val expectedPdfSha256 = sha256Hex(pdfBytes)
            val pdfFile = File(newTempDir("pdf_src"), "brand_spec.pdf").apply { writeBytes(pdfBytes) }

            vm.addCloudAttachment(Uri.fromFile(pdfFile))
            awaitCondition { vm.state.value.cloudChatSession?.pendingAttachments?.size == 1 }

            server.enqueue(geminiSvgSuccessResponse())
            vm.sendCloudChatMessage("按 PDF 品牌规范重绘 ART+ 图标")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            val initialReq = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull("首次发送应命中假接口", initialReq)
            vm.awaitPendingHistoryWritesForTest()

            // Clear in-memory session + warm cache, and delete original source PDF so reload relies strictly on persisted history.
            pdfFile.delete()
            File(app.filesDir, "ai_att_staging").deleteRecursively()
            vm.evictWarmChatSessionsForTest()

            // Reload conversation strictly from disk.
            vm.openCloudChatForApp(targetApp)
            awaitCondition {
                val s = vm.state.value.cloudChatSession
                s != null && !s.isRestoringHistory && s.messages.any { it.isUser && it.attachments.isNotEmpty() }
            }

            val reloadedPdfMsg = vm.state.value.cloudChatSession!!.messages.last { it.isUser && it.attachments.isNotEmpty() }
            assertEquals("重载时应保持按需读取（base64Data 为空）", "", reloadedPdfMsg.attachments.single().base64Data)

            // Revert the PDF message and wait for async save & file cleanup to finish completely.
            vm.revertCloudChatMessage(reloadedPdfMsg.id)
            vm.awaitPendingHistoryWritesForTest()

            if (keepPriorMessage) {
                assertTrue("撤回后仍应保留其他消息", vm.state.value.cloudChatSession!!.messages.isNotEmpty())
            } else {
                assertTrue("撤回后历史消息应为空", vm.state.value.cloudChatSession!!.messages.isEmpty())
            }
            assertEquals("撤回后附件应回到待发送区", 1, vm.state.value.cloudChatSession!!.pendingAttachments.size)

            // Re-send the reverted message and verify captured HTTP request carries intact PDF bytes with matching SHA-256.
            server.enqueue(geminiSvgSuccessResponse())
            vm.sendCloudChatMessage("重新发送带 PDF 的要求")
            awaitCondition { !vm.state.value.cloudChatSession!!.hasAnySending }
            vm.awaitPendingHistoryWritesForTest()

            val resentReq = server.takeRequest(5, TimeUnit.SECONDS)
            assertNotNull("再次发送应命中本地假接口", resentReq)
            val decodedPdf = extractCapturedPdfBytesFromGeminiRequest(resentReq!!.body.readUtf8())
            assertNotNull("重发请求中不得丢失 PDF 附件 inlineData", decodedPdf)
            assertEquals("重发 PDF 字节数应一致", pdfBytes.size, decodedPdf!!.size)
            assertEquals("重发 PDF SHA-256 必须与原 PDF 完全一致", expectedPdfSha256, sha256Hex(decodedPdf))
        } finally {
            server.shutdown()
        }
    }

    @Test(timeout = 25_000L)
    fun p1b_expired24hStagingCleanup_doesNotDeleteSavedHistoryAttachmentOnSubsequentSave() = runBlocking(Dispatchers.Default) {
        val pkg = "com.example.staging24h"
        val targetApp = AppIconEntry(
            packageName = pkg,
            label = "暂存清理测试",
            hasNativeMonochrome = false,
            hasBuiltInDark = false,
            hasOfficialMonochrome = false,
            hasOfficialDark = false,
            hasOfficialArtPlus = false,
            hasUxMonochrome = false,
            hasUxDark = false,
            hasUxArtPlus = false,
        )

        val pdfBytes = buildSamplePdfBytes("STAGING_24H_RETENTION_TEST")
        val expectedSha = sha256Hex(pdfBytes)
        val srcDir = newTempDir("p1b_src")
        val pdfFile = File(srcDir, "guideline.pdf").apply { writeBytes(pdfBytes) }

        val att1 = CloudAiRedrawEngine.loadAttachmentFromUri(app, Uri.fromFile(pdfFile), id = 1001L)
        val stagedFile1 = att1.payloadFile
        assertNotNull("上传后应写入暂存目录文件", stagedFile1)
        assertTrue(stagedFile1!!.isFile)
        assertEquals("应保持按需读取，不把附件预编码进内存 base64Data", "", att1.base64Data)

        // Resident in-memory session saved to disk for the first time.
        val msg1 = CloudChatMessage(
            id = 2001L,
            isUser = true,
            mode = IconTargetMode.ART_PLUS,
            text = "第一轮附带 PDF",
            backend = AiRedrawBackend.CLOUD,
            attachments = listOf(att1),
        )
        var residentSession = CloudChatSession(
            app = targetApp,
            targetMode = IconTargetMode.ART_PLUS,
            messages = listOf(msg1),
        )
        assertTrue("首次保存会话应成功", AiChatHistoryStore.saveSession(app, residentSession))

        val historyCopy = File(File(File(app.filesDir, "ai_chat_history"), pkg), "att_1001_payload.bin")
        assertTrue("历史目录应已落盘附件副本", historyCopy.isFile)
        assertEquals(pdfBytes.size.toLong(), historyCopy.length())

        // Age the staging file to 25 hours ago and trigger 24-hour staging cleanup via another attachment upload.
        val twentyFiveHoursAgo = System.currentTimeMillis() - 25L * 3600L * 1000L
        assertTrue(stagedFile1.setLastModified(twentyFiveHoursAgo))

        val otherPdf = File(srcDir, "trigger_cleanup.pdf").apply { writeBytes(buildSamplePdfBytes("TRIGGER")) }
        CloudAiRedrawEngine.loadAttachmentFromUri(app, Uri.fromFile(otherPdf), id = 9999L)
        assertTrue("超过 24 小时的暂存文件应已被清理", !stagedFile1.exists())

        // Save the STILL-RESIDENT in-memory session again (e.g. user adds a second text turn without reloading).
        val msg2 = CloudChatMessage(
            id = 2002L,
            isUser = true,
            mode = IconTargetMode.ART_PLUS,
            text = "第二轮补充文字说明",
            backend = AiRedrawBackend.CLOUD,
        )
        residentSession = residentSession.copy(messages = residentSession.messages + msg2)
        assertTrue("再次保存驻留内存会话应成功", AiChatHistoryStore.saveSession(app, residentSession))

        // Reopen strictly from disk and assert lazy loading + byte count + SHA-256 match original!
        val composer = UnifiedIconComposer(OnnxSalientSegmenter(app))
        val reloaded = AiChatHistoryStore.loadSession(
            context = app,
            app = targetApp,
            originalPreview = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888),
            composer = composer,
            baseStyleConfig = StudioStyleConfig(),
        )
        assertNotNull("重新从磁盘加载历史应非空", reloaded)
        val reloadedAtt = reloaded!!.session.messages.first { it.id == 2001L }.attachments.single()
        assertEquals("重新打开历史时必须保持按需读取（base64Data 为空）", "", reloadedAtt.base64Data)

        val readBytes = reloadedAtt.resolveRawBytes()
        assertNotNull("清理暂存并二次保存后，已保存附件仍必须可读", readBytes)
        assertEquals("附件字节数必须与原件相同", pdfBytes.size, readBytes!!.size)
        assertEquals("附件 SHA-256 必须与原件相同", expectedSha, sha256Hex(readBytes))
    }

    private fun setupPhoneManagerAliasAndPosixRunner(
        fakeUxRoot: File,
        factoryPng: ByteArray,
    ): Pair<File, (String) -> Pair<Int, List<String>>> {
        val shExe = listOf(
            File("C:/Program Files/Git/bin/sh.exe"),
            File("C:/Program Files/Git/usr/bin/sh.exe"),
        ).firstOrNull { it.isFile }
        assertNotNull("测试环境需要 Git POSIX sh.exe 执行真实生成脚本", shExe)

        val spm = Shadows.shadowOf(app.packageManager)
        val targetPkg = PureIconScanner.PKG_PHONE_MANAGER_TARGET
        val shellPkg = PureIconScanner.PKG_PHONE_MANAGER_SHELL

        val targetAppInfo = ApplicationInfo().apply {
            packageName = targetPkg
            sourceDir = "/my_product/app/PhoneManager/PhoneManager.apk"
            flags = ApplicationInfo.FLAG_SYSTEM
        }
        spm.installPackage(
            PackageInfo().apply {
                packageName = targetPkg
                applicationInfo = targetAppInfo
            },
        )
        val shellAppInfo = ApplicationInfo().apply {
            packageName = shellPkg
            sourceDir = "/my_product/app/PhoneManagerLite/PhoneManagerLite.apk"
            flags = ApplicationInfo.FLAG_SYSTEM
        }
        val shellActivity = ActivityInfo().apply {
            packageName = shellPkg
            name = "$shellPkg.MainActivity"
            applicationInfo = shellAppInfo
        }
        spm.installPackage(
            PackageInfo().apply {
                packageName = shellPkg
                applicationInfo = shellAppInfo
                activities = arrayOf(shellActivity)
            },
        )
        @Suppress("DEPRECATION")
        spm.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(shellPkg),
            ResolveInfo().apply { activityInfo = shellActivity },
        )

        assertEquals(targetPkg, RootDeployer.resolveUxTargetPkg(app, shellPkg))
        assertEquals(targetPkg, RootDeployer.resolveUxTargetPkg(app, targetPkg))

        File(app.filesDir, "original_backups").deleteRecursively()
        RootDeployer.saveManagedByMode(app, io.github.zopulus.cosicons.core.ManagedByMode())

        val uxRootPosix = fakeUxRoot.absolutePath.replace('\\', '/')
        val targetDiskDir = File(fakeUxRoot, targetPkg).apply { mkdirs() }
        File(targetDiskDir, "recfg.png").writeBytes(factoryPng)

        val capturedScripts = ArrayList<String>()
        RootDeployer.testUxRootOverride = uxRootPosix
        RootDeployer.testSuExecutor = { rawScript ->
            capturedScripts.add(rawScript)
            val pathFixed = rawScript.replace(Regex("""([A-Za-z]:)(\\[^\s"'`]+)+""")) { m ->
                m.value.replace('\\', '/')
            }
            val prelude = """
                export PATH="/usr/bin:/bin:${'$'}PATH"
                chown() { return 0; }
                restorecon() { return 0; }
                am() { return 0; }
            """.trimIndent()
            val proc = ProcessBuilder(shExe!!.absolutePath).start()
            proc.outputStream.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write(prelude)
                w.write("\n")
                w.write(pathFixed)
                w.write("\n")
            }
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            val err = proc.errorStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            ShellResult(code, out, err)
        }

        val countBackupLoopsForDir: (String) -> Pair<Int, List<String>> = { backupDirPosix ->
            val count = capturedScripts.sumOf { script ->
                val norm = script.replace('\\', '/')
                Regex(Regex.escape(backupDirPosix) + "/\"").findAll(norm).count()
            }
            count to capturedScripts.toList()
        }
        return targetDiskDir to countBackupLoopsForDir
    }

    @Test(timeout = 25_000L)
    fun p1c_rootBatchDeploy_sharedTargetDir_backsUpFactorySnapshotOnlyOnce() {
        val targetPkg = PureIconScanner.PKG_PHONE_MANAGER_TARGET
        val shellPkg = PureIconScanner.PKG_PHONE_MANAGER_SHELL
        val factoryPng = makeSolidPngBytes(Color.rgb(12, 180, 90))
        val customPngA = makeSolidPngBytes(Color.rgb(220, 40, 40))
        val customPngB = makeSolidPngBytes(Color.rgb(40, 90, 230))
        val factorySha = sha256Hex(factoryPng)

        val fakeUxRoot = newTempDir("fake_uxicons_deploy")
        val (targetDiskDir, inspectBackupLoops) = setupPhoneManagerAliasAndPosixRunner(fakeUxRoot, factoryPng)

        val genDir = newTempDir("generated_ux_deploy")
        File(File(genDir, shellPkg).apply { mkdirs() }, "recfg.png").writeBytes(customPngA)
        File(File(genDir, targetPkg).apply { mkdirs() }, "recfg.png").writeBytes(customPngB)

        val deployRes = RootDeployer.deployModePackages(
            context = app,
            generatedUxDir = genDir,
            packages = listOf(shellPkg, targetPkg),
            modes = setOf(IconTargetMode.ART_PLUS),
            refreshLauncher = false,
        )
        assertTrue("批量部署应执行成功: ${deployRes.exceptionOrNull()}", deployRes.isSuccess)

        val restoreRes = RootDeployer.restoreToOfficialDefaults(
            context = app,
            mode = IconTargetMode.ART_PLUS,
            refreshLauncher = false,
            packages = setOf(shellPkg, targetPkg),
        )
        assertTrue("批量部署后还原应执行成功: ${restoreRes.exceptionOrNull()}", restoreRes.isSuccess)

        val backupDirPosix = File(File(app.filesDir, "original_backups"), targetPkg).absolutePath.replace('\\', '/')
        val (backupLoopCount, _) = inspectBackupLoops(backupDirPosix)
        val restoredFile = File(targetDiskDir, "recfg.png")
        assertTrue("还原后目标目录应恢复原厂图", restoredFile.isFile)
        assertEquals(
            "批量部署还原后的 SHA-256 必须等于原厂图 (backupBlocks=$backupLoopCount)",
            factorySha,
            sha256Hex(restoredFile.readBytes()),
        )
        assertEquals("批量部署只在首次写入前备份一次", 1, backupLoopCount)
    }

    @Test(timeout = 25_000L)
    fun p1c_rootBackupImport_sharedTargetDir_backsUpFactorySnapshotOnlyOnce() {
        val targetPkg = PureIconScanner.PKG_PHONE_MANAGER_TARGET
        val shellPkg = PureIconScanner.PKG_PHONE_MANAGER_SHELL
        val factoryPng = makeSolidPngBytes(Color.rgb(12, 180, 90))
        val customPngA = makeSolidPngBytes(Color.rgb(220, 40, 40))
        val customPngB = makeSolidPngBytes(Color.rgb(40, 90, 230))
        val factorySha = sha256Hex(factoryPng)

        val fakeUxRoot = newTempDir("fake_uxicons_import")
        val (targetDiskDir, inspectBackupLoops) = setupPhoneManagerAliasAndPosixRunner(fakeUxRoot, factoryPng)

        val zipBytes = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zos ->
                zos.putNextEntry(ZipEntry("uxicons/$shellPkg/recfg.png"))
                zos.write(customPngA)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("uxicons/$targetPkg/recfg.png"))
                zos.write(customPngB)
                zos.closeEntry()
            }
            bos.toByteArray()
        }

        val importedCount = RootDeployer.restoreUxIconsFromZipStream(
            context = app,
            inputStream = ByteArrayInputStream(zipBytes),
        )
        assertTrue("备份导入应成功恢复至少 1 项应用", importedCount >= 1)

        val restoreRes = RootDeployer.restoreToOfficialDefaults(
            context = app,
            mode = IconTargetMode.ART_PLUS,
            refreshLauncher = false,
            packages = setOf(shellPkg, targetPkg),
        )
        assertTrue("备份导入后还原应执行成功: ${restoreRes.exceptionOrNull()}", restoreRes.isSuccess)

        val backupDirPosix = File(File(app.filesDir, "original_backups"), targetPkg).absolutePath.replace('\\', '/')
        val (backupLoopCount, _) = inspectBackupLoops(backupDirPosix)
        val restoredFile = File(targetDiskDir, "recfg.png")
        assertTrue("备份导入还原后目标目录应恢复原厂图", restoredFile.isFile)
        assertEquals(
            "备份导入还原后的 SHA-256 必须等于原厂图 (backupBlocks=$backupLoopCount)",
            factorySha,
            sha256Hex(restoredFile.readBytes()),
        )
        assertEquals("备份导入只在首次写入前备份一次", 1, backupLoopCount)
    }
}
