package io.github.zopulus.cosicons

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.CompanionIconPackBuilder
import io.github.zopulus.cosicons.core.CustomTileSlot
import io.github.zopulus.cosicons.core.GeneratedStudioBundle
import io.github.zopulus.cosicons.core.IconPackCornerPreset
import io.github.zopulus.cosicons.core.IconPackStyle
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.InstalledPackStatus
import io.github.zopulus.cosicons.core.OnnxSalientSegmenter
import io.github.zopulus.cosicons.core.RawIconLayers
import io.github.zopulus.cosicons.core.StudioStyleConfig
import io.github.zopulus.cosicons.core.UnifiedIconComposer
import io.github.zopulus.cosicons.core.WorkMode
import io.github.zopulus.cosicons.ui.CloudAiAppListPage
import io.github.zopulus.cosicons.ui.CompanionPackSummaryCard
import io.github.zopulus.cosicons.ui.OnDeviceIconPage
import io.github.zopulus.cosicons.ui.StudioImageCropDialog
import io.github.zopulus.cosicons.ui.testLastTopBarEffectiveScrollPx
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

@Implements(RuntimeShader::class, minSdk = 33)
class AgslCompatShadowRuntimeShader {
    @RealObject
    private lateinit var realShader: RuntimeShader

    @Implementation
    protected fun __constructor__(sksl: String) {
        Shadow.invokeConstructor(
            RuntimeShader::class.java,
            realShader,
            ReflectionHelpers.ClassParameter.from(
                String::class.java,
                sksl.replace("layout(color)", ""),
            ),
        )
    }

    @Implementation
    protected fun setColorUniform(uniformName: String, color: Int) {
        realShader.setFloatUniform(
            uniformName,
            Color.red(color) / 255f,
            Color.green(color) / 255f,
            Color.blue(color) / 255f,
            Color.alpha(color) / 255f,
        )
    }

    @Implementation
    protected fun setColorUniform(uniformName: String, color: Long) {
        val c = Color.valueOf(color)
        realShader.setFloatUniform(uniformName, c.red(), c.green(), c.blue(), c.alpha())
    }

    @Implementation
    protected fun setColorUniform(uniformName: String, color: Color) {
        realShader.setFloatUniform(uniformName, color.red(), color.green(), color.blue(), color.alpha())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class Phase2ComposeUiTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(app.packageName, ComponentActivity::class.java.name),
        )
        CompanionIconPackBuilder.testLastApkUpdateMsOverride = null
        File(app.filesDir, "iconpack_stage").deleteRecursively()
        File(app.filesDir, "iconpack_installed_baseline").deleteRecursively()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        CompanionIconPackBuilder.testLastApkUpdateMsOverride = null
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun dummyApp(pkg: String): AppIconEntry = AppIconEntry(
        packageName = pkg,
        label = "UI测试应用",
        hasNativeMonochrome = false,
        hasBuiltInDark = false,
        hasOfficialMonochrome = false,
        hasOfficialDark = false,
        hasOfficialArtPlus = false,
        hasUxMonochrome = false,
        hasUxDark = false,
        hasUxArtPlus = false,
    )

    private fun pumpMainLooper(rounds: Int = 6, sleepMs: Long = 20L) {
        val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
        repeat(rounds) {
            shadowLooper.idle()
            if (sleepMs > 0L) Thread.sleep(sleepMs)
            shadowLooper.idle()
        }
    }

    private fun collectComposeRoots(activity: ComponentActivity): List<Pair<View, RootForTest>> {
        val roots = ArrayList<Pair<View, RootForTest>>()
        val visited = HashSet<View>()
        fun walk(v: View?) {
            if (v == null || !visited.add(v)) return
            if (v is RootForTest) {
                roots.add(v to v)
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    walk(v.getChildAt(i))
                }
            }
        }
        walk(activity.window?.decorView)
        ShadowDialog.getShownDialogs().forEach { dlg ->
            walk(dlg?.window?.decorView)
        }
        runCatching { WindowInspector.getGlobalWindowViews() }.getOrNull()?.forEach { walk(it) }
        return roots
    }

    private fun findNodeByText(activity: ComponentActivity, text: String): Pair<View, SemanticsNode>? {
        for ((view, root) in collectComposeRoots(activity)) {
            fun search(node: SemanticsNode): SemanticsNode? {
                val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                if (texts.any { it == text }) {
                    // Prefer an ancestor or self carrying OnClick if present, else self
                    if (node.config.contains(SemanticsActions.OnClick) || node.config.contains(SemanticsProperties.Disabled)) {
                        return node
                    }
                }
                for (child in node.children) {
                    val found = search(child)
                    if (found != null) return found
                }
                if (texts.any { it == text }) return node
                return null
            }
            // Check merged tree first so Button wrapping Text exposes OnClick + Disabled + Text together!
            val mergedMatch = search(root.semanticsOwner.rootSemanticsNode)
            if (mergedMatch != null) return view to mergedMatch
        }
        return null
    }

    private fun findNodeByTag(activity: ComponentActivity, tag: String): Pair<View, SemanticsNode>? {
        for ((view, root) in collectComposeRoots(activity)) {
            fun search(node: SemanticsNode): SemanticsNode? {
                if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
                for (child in node.children) {
                    val found = search(child)
                    if (found != null) return found
                }
                return null
            }
            val unmergedMatch = search(root.semanticsOwner.unmergedRootSemanticsNode)
            if (unmergedMatch != null) return view to unmergedMatch
        }
        return null
    }

    private fun isNodeEnabled(node: SemanticsNode): Boolean =
        !node.config.contains(SemanticsProperties.Disabled)

    private fun clickNode(node: SemanticsNode) {
        assertTrue("目标按钮当前不可点击（处于 Disabled 状态）", isNodeEnabled(node))
        val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
        assertNotNull("目标节点缺少 OnClick 语义动作", action)
        assertTrue(action!!.invoke())
    }

    private fun dispatchDragOnView(
        hostComposeView: View,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        steps: Int = 10,
    ) {
        val downTime = SystemClock.uptimeMillis()
        var now = downTime
        val down = MotionEvent.obtain(downTime, now, MotionEvent.ACTION_DOWN, startX, startY, 0)
        hostComposeView.dispatchTouchEvent(down)
        down.recycle()
        for (i in 1..steps) {
            now += 12L
            val t = i.toFloat() / steps.toFloat()
            val x = startX + (endX - startX) * t
            val y = startY + (endY - startY) * t
            val move = MotionEvent.obtain(downTime, now, MotionEvent.ACTION_MOVE, x, y, 0)
            hostComposeView.dispatchTouchEvent(move)
            move.recycle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        now += 12L
        val up = MotionEvent.obtain(downTime, now, MotionEvent.ACTION_UP, endX, endY, 0)
        hostComposeView.dispatchTouchEvent(up)
        up.recycle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    // =========================================================================
    // Item 4: 裁剪重试 (1st composition fails -> crop box & pan preserved, "完成裁剪" clickable again; 2nd succeeds & commits once)
    // =========================================================================
    @Test(timeout = 30_000L)
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", shadows = [AgslCompatShadowRuntimeShader::class])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun item4_cropRetry_firstFailurePreservesCropFrameAndReEnablesConfirm_secondAttemptCommitsOnce() {
        val activityCtrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityCtrl.get()
        val composer = UnifiedIconComposer(OnnxSalientSegmenter(app))
        val vm = MainViewModel(app)
        try {
            pumpMainLooper()
            val base432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.DKGRAY)
            }
            val prev240 = Bitmap.createScaledBitmap(base432, 240, 240, true)
            val prepared = composer.prepareLayers(
                layers = RawIconLayers(fg432 = base432, bg432 = base432, full432 = base432, legacy432 = null, preview240 = prev240),
                targetMode = IconTargetMode.ART_PLUS,
                includeLargeTiles = false,
            )
            val baseBundle = composer.recomposeSingleMode(
                prepared = prepared,
                baseBundle = UnifiedIconComposer.emptyStubBundle,
                mode = IconTargetMode.ART_PLUS,
                config = StudioStyleConfig(),
                includeLargeTiles = false,
            )

            // Wide 800x400 image: Left 400x400 = RED (#FF0000), Right 400x400 = GREEN (#00FF00).
            // Default centered 1:1 crop covers x=[200..600] (50% RED + 50% GREEN).
            // Panning image to the LEFT shifts crop window onto the Right half x=[400..800] (100% GREEN)!
            val twoToneSrc = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888).apply {
                val c = Canvas(this)
                val p = Paint()
                p.color = Color.RED
                c.drawRect(0f, 0f, 400f, 400f, p)
                p.color = Color.GREEN
                c.drawRect(400f, 0f, 800f, 400f, p)
            }

            val cropReq = StudioCropRequest(CustomTileSlot.TILE_1X1, twoToneSrc)
            vm.setStudioSessionForTest(
                StudioSession(
                    app = dummyApp("com.example.cropretry"),
                    targetMode = IconTargetMode.ART_PLUS,
                    originalPreview240 = prev240,
                    preparedLayers = prepared,
                    aiBaseBundle = baseBundle,
                    previewBundle = baseBundle,
                    modeSafeRatio = 0.72f,
                    renderedAtRatio = 0.72f,
                    brandTintWhite = true,
                    pendingCrop = cropReq,
                ),
            )

            val applyAttempts = AtomicInteger(0)
            vm.testCropApplyHook = {
                if (applyAttempts.incrementAndGet() == 1) {
                    throw RuntimeException("Injected 1st crop composition failure")
                }
            }

            activity.setContent {
                COUITheme {
                    val st by vm.state.collectAsState()
                    val s = st.studioSession
                    StudioImageCropDialog(
                        request = s?.pendingCrop,
                        isNormalMode = true,
                        isApplying = s?.isApplyingCrop == true,
                        onCancel = { vm.cancelStudioCrop() },
                        onConfirm = { slot, bmp -> vm.confirmStudioCrop(slot, bmp) },
                    )
                }
            }
            pumpMainLooper(8, 25L)

            val (canvasHostView, canvasNode) = findNodeByTag(activity, "studio_crop_canvas")
                ?: throw AssertionError("未找到裁剪画布节点 studio_crop_canvas")
            val rect = canvasNode.boundsInRoot
            assertTrue("裁剪画布尺寸应大于 0 (actual=$rect)", rect.width > 50f && rect.height > 50f)

            // Drag image strongly to the left so the 1:1 crop frame sits strictly on the GREEN right half
            dispatchDragOnView(
                hostComposeView = canvasHostView,
                startX = rect.center.x + rect.width * 0.35f,
                startY = rect.center.y,
                endX = rect.center.x - rect.width * 0.35f,
                endY = rect.center.y,
            )
            pumpMainLooper(4, 20L)

            // Attempt #1: Click "完成裁剪" -> composition fails
            val (_, confirmBtn1) = findNodeByText(activity, "完成裁剪")
                ?: throw AssertionError("未找到“完成裁剪”按钮")
            assertTrue("首次点击前“完成裁剪”应可点", isNodeEnabled(confirmBtn1))
            clickNode(confirmBtn1)

            val t0 = System.currentTimeMillis()
            while (applyAttempts.get() < 1 && System.currentTimeMillis() - t0 < 5_000L) {
                pumpMainLooper(2, 20L)
            }
            pumpMainLooper(6, 25L)

            assertEquals(1, applyAttempts.get())
            assertNotNull("首次合成失败后原裁剪会话必须保留", vm.state.value.studioSession?.pendingCrop)

            val (_, confirmBtnAfterFail) = findNodeByText(activity, "完成裁剪")
                ?: throw AssertionError("首次合成失败后“完成裁剪”按钮仍应显示")
            assertTrue("首次合成失败后“完成裁剪”按钮必须重新可点", isNodeEnabled(confirmBtnAfterFail))

            // Attempt #2: Without re-panning, click "完成裁剪" again -> must succeed and commit once with preserved GREEN crop!
            clickNode(confirmBtnAfterFail)
            val t1 = System.currentTimeMillis()
            while (vm.state.value.studioSession?.pendingCrop != null && System.currentTimeMillis() - t1 < 5_000L) {
                pumpMainLooper(2, 20L)
            }
            pumpMainLooper(4, 20L)

            assertEquals("总共应只提交合成两次（首次失败 + 二次成功）", 2, applyAttempts.get())
            val committedBmp = vm.state.value.studioSession?.customTiles?.get(CustomTileSlot.TILE_1X1)
            assertNotNull("第二次重试成功后应只提交一次裁剪位图", committedBmp)
            assertNull("提交成功后裁剪弹窗应关闭", vm.state.value.studioSession?.pendingCrop)

            val centerPx = committedBmp!!.getPixel(committedBmp.width / 2, committedBmp.height / 2)
            assertTrue(
                "首次失败后原裁剪框和位置必须保留（期望绿色右半区，实际中心像素 RGB=(${Color.red(centerPx)},${Color.green(centerPx)},${Color.blue(centerPx)})）",
                Color.green(centerPx) > 200 && Color.red(centerPx) < 40,
            )
        } finally {
            vm.testCropApplyHook = null
            vm.clearForTest()
            activityCtrl.pause().stop().destroy()
        }
    }

    // =========================================================================
    // Item 5: 清空当前 (Only pending item is a new modification of an installed icon -> button enabled; click resets pending to 0, preserves installed version & other styles' staging)
    // =========================================================================
    @Test(timeout = 30_000L)
    fun item5_clearCurrent_enabledForModifiedInstalledIconAndRestoresInstalledBaselineWhilePreservingOtherStyles() {
        val activityCtrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityCtrl.get()
        val vm = MainViewModel(app)
        try {
            pumpMainLooper()
            val pkgInstalled = "com.example.installedmod"
            val pkgOtherStyle = "com.example.artstaged"
            val apkInstallTimeMs = 1_750_000_000_000L
            CompanionIconPackBuilder.testLastApkUpdateMsOverride = apkInstallTimeMs

            fun solidBundle(color: Int): GeneratedStudioBundle {
                val b = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                return UnifiedIconComposer.emptyStubBundle.copy(
                    darkPack240 = b,
                    artPreview240 = b,
                    monoViewport190 = b,
                )
            }

            // 1. Write installed v1 version of pkgInstalled into DARK stage at timestamp <= apkInstallTimeMs
            val v1Bundle = solidBundle(Color.rgb(20, 90, 210))
            CompanionIconPackBuilder.saveBundleToPackStage(app, pkgInstalled, v1Bundle, IconTargetMode.DARK)
            val darkStageFile = File(File(File(app.filesDir, "iconpack_stage"), "dark"), "$pkgInstalled.png")
            assertTrue(darkStageFile.setLastModified(apkInstallTimeMs))
            val installedV1Sha = sha256Hex(darkStageFile.readBytes())

            // Stage an icon in ART+ style (must remain untouched when clearing DARK!)
            val artBundle = solidBundle(Color.rgb(230, 140, 20))
            CompanionIconPackBuilder.saveBundleToPackStage(app, pkgOtherStyle, artBundle, IconTargetMode.ART_PLUS)
            val artStageFile = File(File(File(app.filesDir, "iconpack_stage"), "art_plus"), "$pkgOtherStyle.png")
            val expectedArtSha = sha256Hex(artStageFile.readBytes())

            val installedStatus = InstalledPackStatus(
                packStyle = IconPackStyle.DARK,
                cornerPreset = IconPackCornerPreset.ROUNDED_RECT,
                packages = setOf(pkgInstalled),
                darkPackages = setOf(pkgInstalled),
            )
            assertEquals(emptySet<String>(), CompanionIconPackBuilder.scanPendingPackStage(app, installedStatus).dark)

            // 2. Modify the ALREADY-INSTALLED icon in DARK mode (new timestamp > apkInstallTimeMs)!
            val v2ModifiedBundle = solidBundle(Color.rgb(220, 30, 50))
            CompanionIconPackBuilder.saveBundleToPackStage(app, pkgInstalled, v2ModifiedBundle, IconTargetMode.DARK)
            assertTrue(darkStageFile.setLastModified(apkInstallTimeMs + 60_000L))

            val stagedBefore = CompanionIconPackBuilder.scanPackStage(app)
            val pendingBefore = CompanionIconPackBuilder.scanPendingPackStage(app, installedStatus)
            assertEquals("唯一待更新项应是已安装图标的新修改", setOf(pkgInstalled), pendingBefore.dark)
            vm.setInstalledPackStateForTest(installedStatus, stagedBefore, pendingBefore)

            activity.setContent {
                COUITheme {
                    val st by vm.state.collectAsState()
                    CompanionPackSummaryCard(
                        mode = IconTargetMode.DARK,
                        packStaged = st.packStagedByMode,
                        packPending = st.packPendingByMode,
                        cornerPreset = st.packCornerPreset,
                        installedStatus = st.installedPackStatus,
                        onRequestClear = { vm.clearPackApps(IconTargetMode.DARK) },
                        onInstallOrUpdate = {},
                    )
                }
            }
            pumpMainLooper(6, 20L)

            val (_, clearBtnBefore) = findNodeByText(activity, "清空当前")
                ?: throw AssertionError("未找到“清空当前”按钮")
            assertTrue("当唯一待更新项是已安装图标的新修改时，“清空当前”按钮必须可用", isNodeEnabled(clearBtnBefore))

            clickNode(clearBtnBefore)
            val t0 = System.currentTimeMillis()
            while (vm.state.value.packPendingByMode.dark.isNotEmpty() && System.currentTimeMillis() - t0 < 5_000L) {
                pumpMainLooper(2, 20L)
            }
            pumpMainLooper(6, 20L)

            assertEquals("点击后待更新数必须归零", 0, vm.state.value.packPendingByMode.dark.size)
            val (_, clearBtnAfter) = findNodeByText(activity, "清空当前")!!
            assertFalse("待更新数归零后“清空当前”按钮应变为禁用", isNodeEnabled(clearBtnAfter))

            assertTrue("已安装版本仍应保留在当前风格列表中", vm.state.value.packStagedByMode.dark.contains(pkgInstalled))
            assertTrue("已安装版本磁盘文件仍应保留", darkStageFile.isFile)
            assertEquals("已安装图标内容应回退并保留为已安装版本", installedV1Sha, sha256Hex(darkStageFile.readBytes()))

            assertTrue("其他风格的暂存列表仍应保留", vm.state.value.packStagedByMode.artPlus.contains(pkgOtherStyle))
            assertTrue("其他风格的暂存文件仍应保留", artStageFile.isFile)
            assertEquals("其他风格暂存文件内容不受影响", expectedArtSha, sha256Hex(artStageFile.readBytes()))
        } finally {
            vm.clearForTest()
            activityCtrl.pause().stop().destroy()
        }
    }

    // =========================================================================
    // Bonus UX Feature: 搜索时可长按选中，退出搜索依旧保留选中
    // =========================================================================
    @Test(timeout = 30_000L)
    fun searchLongPressMultiSelect_andExitSearchRetainsSelection() {
        val activityCtrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityCtrl.get()
        val vm = MainViewModel(app)
        try {
            pumpMainLooper()
            val appAlpha = dummyApp("com.example.alpha").copy(label = "云盘相册Alpha")
            val appBeta = dummyApp("com.example.beta").copy(label = "云盘笔记Beta")
            val appGamma = dummyApp("com.example.gamma").copy(label = "本地音乐Gamma")
            vm.setAppsForTest(listOf(appAlpha, appBeta, appGamma))

            activity.setContent {
                COUITheme {
                    val st by vm.state.collectAsState()
                    OnDeviceIconPage(
                        state = st,
                        vm = vm,
                        hostBottomPadding = 88.dp,
                    )
                }
            }
            pumpMainLooper(6, 20L)

            // 1. Tap search bar to expand search, then enter query "云盘"
            val (_, searchBarNode) = findNodeByText(activity, "搜索应用或包名")
                ?: throw AssertionError("未找到搜索栏")
            clickNode(searchBarNode)
            pumpMainLooper(6, 20L)

            vm.setLocalQuery("云盘")
            pumpMainLooper(6, 20L)

            // 2. Long-press first matched search result ("云盘相册Alpha") -> enters multi-select inside search!
            val (_, alphaRowInSearch) = findNodeByText(activity, "云盘相册Alpha")
                ?: throw AssertionError("搜索结果中未找到 云盘相册Alpha")
            val longClickAction = alphaRowInSearch.config.getOrNull(SemanticsActions.OnLongClick)?.action
            assertNotNull("搜索结果行必须支持长按多选 (OnLongClick)", longClickAction)
            assertTrue(longClickAction!!.invoke())
            pumpMainLooper(6, 20L)

            assertTrue("搜索页长按后应进入多选模式", vm.state.value.localSelecting)
            assertEquals(
                setOf("com.example.alpha"),
                vm.state.value.selectedForLocal(vm.state.value.localMode),
            )

            // 3. While still in search, tap second search result ("云盘笔记Beta") to select it too!
            val (_, betaRowInSearch) = findNodeByText(activity, "云盘笔记Beta")
                ?: throw AssertionError("长按进入多选后搜索结果页仍应保持打开并显示 云盘笔记Beta")
            clickNode(betaRowInSearch)
            pumpMainLooper(6, 20L)

            assertEquals(
                "搜索页内应可继续选中第二项",
                setOf("com.example.alpha", "com.example.beta"),
                vm.state.value.selectedForLocal(vm.state.value.localMode),
            )

            // 4. Tap "取消" on search bar to exit search -> query clears, multi-select & both selected items MUST remain!
            val (_, cancelSearchBtn) = findNodeByText(activity, "取消")
                ?: throw AssertionError("搜索页应保留“取消”按钮用于退出搜索")
            clickNode(cancelSearchBtn)
            pumpMainLooper(8, 25L)

            assertEquals("退出搜索后搜索词应清空", "", vm.state.value.localQuery)
            assertTrue("退出搜索后多选状态必须继续保留", vm.state.value.localSelecting)
            assertEquals(
                "退出搜索后已选中的应用集合必须完整保留",
                setOf("com.example.alpha", "com.example.beta"),
                vm.state.value.selectedForLocal(vm.state.value.localMode),
            )
            assertNotNull("退出搜索后顶栏应显示“已选择 2 项”", findNodeByText(activity, "已选择 2 项"))
        } finally {
            vm.clearForTest()
            activityCtrl.pause().stop().destroy()
        }
    }

    // =========================================================================
    // ROOT 模式屏蔽系统应用（普通模式照常展示并可打包）
    // =========================================================================
    @Test(timeout = 30_000L)
    fun rootModeHidesOfficialSystemAppsWhileNormalModeShowsThem() {
        val activityCtrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityCtrl.get()
        val vm = MainViewModel(app)
        try {
            pumpMainLooper()
            val sysSettings = dummyApp("com.android.settings").copy(
                label = "设置SystemTest",
                hasOfficialDark = true,
                hasUxDark = true,
                isOfficialSystemApp = true,
            )
            val sysPhoneMgr = dummyApp("com.oplus.phonemanagerlite").copy(
                label = "手机管家SystemTest",
                hasOfficialDark = true,
                hasUxDark = true,
                isOfficialSystemApp = true,
            )
            val userAppA = dummyApp("com.tencent.mm").copy(label = "微信UserTest")
            val userAppB = dummyApp("tv.danmaku.bili").copy(label = "哔哩哔哩UserTest")
            val allApps = listOf(sysSettings, sysPhoneMgr, userAppA, userAppB)

            // 1. In NORMAL mode, both official system apps and third-party apps must appear
            vm.requestSwitchWorkMode(WorkMode.NORMAL)
            pumpMainLooper(4, 20L)
            vm.setAppsForTest(allApps)

            activity.setContent {
                COUITheme {
                    val st by vm.state.collectAsState()
                    OnDeviceIconPage(
                        state = st,
                        vm = vm,
                        hostBottomPadding = 88.dp,
                    )
                }
            }
            pumpMainLooper(6, 20L)
            assertNotNull("普通模式下应显示系统设置", findNodeByText(activity, "设置SystemTest"))
            assertNotNull("普通模式下应显示手机管家", findNodeByText(activity, "手机管家SystemTest"))
            assertNotNull("普通模式下未适配计数应包含全部 4 款应用", findNodeByText(activity, "未适配 4"))

            // 2. Switch to ROOT mode -> official system apps MUST be hidden from lists, counts, and search
            vm.requestSwitchWorkMode(WorkMode.ROOT, confirmNonCos17 = true)
            pumpMainLooper(6, 20L)
            vm.setAppsForTest(allApps)
            pumpMainLooper(6, 20L)

            assertNull("ROOT 模式下应屏蔽系统设置", findNodeByText(activity, "设置SystemTest"))
            assertNull("ROOT 模式下应屏蔽手机管家", findNodeByText(activity, "手机管家SystemTest"))
            assertNotNull("ROOT 模式下三方应用微信仍应正常显示", findNodeByText(activity, "微信UserTest"))
            assertNotNull("ROOT 模式下未适配计数只统计 2 款三方应用", findNodeByText(activity, "未适配 2"))
            assertNotNull("ROOT 模式下已适配计数不应计入被屏蔽的系统应用", findNodeByText(activity, "已适配 0"))

            assertEquals(
                listOf("com.tencent.mm", "tv.danmaku.bili"),
                MainViewModel.filterCloudApps(allApps, "", WorkMode.ROOT).map { it.packageName },
            )
            assertEquals(
                allApps.map { it.packageName },
                MainViewModel.filterCloudApps(allApps, "", WorkMode.NORMAL).map { it.packageName },
            )

            // 3. Also verify CloudAiAppListPage in ROOT mode hides system apps
            activity.setContent {
                COUITheme {
                    val st by vm.state.collectAsState()
                    CloudAiAppListPage(
                        state = st,
                        vm = vm,
                        hostBottomPadding = 88.dp,
                        onOpenCloudChat = {},
                    )
                }
            }
            pumpMainLooper(6, 20L)
            assertNull("AI重绘页在 ROOT 模式下也应屏蔽系统设置", findNodeByText(activity, "设置SystemTest"))
            assertNotNull("AI重绘页在 ROOT 模式下应正常显示三方应用", findNodeByText(activity, "微信UserTest"))
        } finally {
            vm.requestSwitchWorkMode(WorkMode.NORMAL)
            vm.clearForTest()
            activityCtrl.pause().stop().destroy()
        }
    }

    // =========================================================================
    // 列表滚动后长按进入多选，顶栏毛玻璃滚动偏移必须保留（不能重置为 0 变全透明）
    // =========================================================================
    @Test(timeout = 30_000L)
    fun scrolledListLongPressMultiSelect_preservesTopBarBlurOffset() {
        val activityCtrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = activityCtrl.get()
        val vm = MainViewModel(app)
        try {
            pumpMainLooper()
            testLastTopBarEffectiveScrollPx = 0f
            val manyApps = (1..28).map { idx ->
                dummyApp("com.example.scrollapp$idx").copy(label = "滚动测试应用%02d".format(idx))
            }
            vm.setAppsForTest(manyApps)

            activity.setContent {
                COUITheme {
                    val st by vm.state.collectAsState()
                    OnDeviceIconPage(
                        state = st,
                        vm = vm,
                        hostBottomPadding = 88.dp,
                    )
                }
            }
            pumpMainLooper(6, 20L)
            assertEquals("初始未滚动时顶栏模糊偏移应为 0", 0f, testLastTopBarEffectiveScrollPx, 0.5f)

            // Scroll the list strongly downward so header collapses and list scrolls past item 0
            val (hostView, firstVisibleRow) = findNodeByText(activity, "滚动测试应用02")
                ?: throw AssertionError("未找到列表行 滚动测试应用02")
            val centerX = firstVisibleRow.boundsInRoot.center.x
            repeat(2) {
                dispatchDragOnView(
                    hostComposeView = hostView,
                    startX = centerX,
                    startY = 1350f,
                    endX = centerX,
                    endY = 350f,
                )
                pumpMainLooper(6, 20L)
            }

            val blurOffsetBeforeLongPress = testLastTopBarEffectiveScrollPx
            assertTrue(
                "列表向下滚动后顶栏必须处于毛玻璃激活态 (offset=$blurOffsetBeforeLongPress)",
                blurOffsetBeforeLongPress >= 100f,
            )

            // Find a currently visible row in the scrolled list and long-press it to enter multi-select
            val targetRow = (6..24).firstNotNullOfOrNull { idx ->
                findNodeByText(activity, "滚动测试应用%02d".format(idx))?.second
            } ?: throw AssertionError("滚动后未找到可见应用行")

            val longClick = targetRow.config.getOrNull(SemanticsActions.OnLongClick)?.action
            assertNotNull("应用行应支持长按进入多选", longClick)
            assertTrue(longClick!!.invoke())
            pumpMainLooper(6, 20L)

            assertTrue("长按后应进入多选模式", vm.state.value.localSelecting)
            assertNotNull("顶栏应切换为 SmallTopAppBar 显示“已选择 1 项”", findNodeByText(activity, "已选择 1 项"))
            val blurOffsetDuringMultiSelect = testLastTopBarEffectiveScrollPx
            assertTrue(
                "长按进入多选切换 SmallTopAppBar 时顶栏模糊偏移严禁归零变透明 (actual=$blurOffsetDuringMultiSelect)",
                blurOffsetDuringMultiSelect >= 100f,
            )

            // Exit multi-select while still scrolled -> top bar blur offset must STILL remain active
            vm.exitLocalMultiSelect()
            pumpMainLooper(6, 20L)
            val blurOffsetAfterExit = testLastTopBarEffectiveScrollPx
            assertTrue(
                "在已滚动位置退出多选后顶栏仍应保持毛玻璃偏移 (actual=$blurOffsetAfterExit)",
                blurOffsetAfterExit >= 100f,
            )
        } finally {
            vm.clearForTest()
            activityCtrl.pause().stop().destroy()
        }
    }
}
