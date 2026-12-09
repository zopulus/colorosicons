package io.github.zopulus.cosicons

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.suqi8.coui.kmp.anim.couiSpring
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.GridView
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.nav.core.NavController
import io.github.suqi8.coui.kmp.nav.core.NavDisplay
import io.github.suqi8.coui.kmp.nav.core.NavDisplayEffects
import io.github.suqi8.coui.kmp.nav.core.NavKey
import io.github.suqi8.coui.kmp.nav.core.navBackStackOf
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayLoadingDialog
import io.github.suqi8.coui.kmp.squircle.LocalSquircleEnabled
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.ThemeController
import io.github.zopulus.cosicons.core.AppDiagnosticLogger
import io.github.zopulus.cosicons.core.WorkMode
import io.github.zopulus.cosicons.ui.AMBIENT_REFRESH_RATE_IDLE_MS
import io.github.zopulus.cosicons.ui.COLOROS_UNDERLAY_DIM_MAX_ALPHA
import io.github.zopulus.cosicons.ui.CloudAiAppListPage
import io.github.zopulus.cosicons.ui.CloudRedrawChatPage
import io.github.zopulus.cosicons.ui.CouiAiSparkleIcon
import io.github.zopulus.cosicons.ui.InteractiveRefreshRateHost
import io.github.zopulus.cosicons.ui.LocalCouiPageBackdrop
import io.github.zopulus.cosicons.ui.LocalRootSheetBackHost
import io.github.zopulus.cosicons.ui.OnDeviceIconPage
import io.github.zopulus.cosicons.ui.ProvideSystemIconShapes
import io.github.zopulus.cosicons.ui.RootSheetBackHost
import io.github.zopulus.cosicons.ui.SettingsHomePage
import io.github.zopulus.cosicons.ui.SettingsSubPage
import io.github.zopulus.cosicons.ui.SettingsSubPageContent
import io.github.zopulus.cosicons.ui.StudioPreviewSheet
import io.github.zopulus.cosicons.ui.applyColorOSWindowBackground
import io.github.zopulus.cosicons.ui.applyPreferredHighRefreshRate
import io.github.zopulus.cosicons.ui.notifyInteractiveMotionForRefreshRate
import io.github.zopulus.cosicons.ui.releasePreferredHighRefreshRateForLtpo
import io.github.zopulus.cosicons.ui.rememberColorOSNavTransition
import io.github.zopulus.cosicons.ui.rememberCouiBlurBackdrop
import io.github.zopulus.cosicons.ui.rememberCouiMaterialBackdropProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.abs

private sealed interface AppRoute : NavKey {
    data object Main : AppRoute
    data class CloudChat(val packageName: String) : AppRoute
    data class SettingsDetail(val page: SettingsSubPage) : AppRoute
}

@Stable
private class CouiMainPagerState(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    var isNavigating by mutableStateOf(false)
        private set

    private var navJob: Job? = null

    fun animateToPage(targetIndex: Int) {
        if (targetIndex == selectedPage) return
        navJob?.cancel()
        selectedPage = targetIndex
        isNavigating = true

        navJob = coroutineScope.launch {
            val myJob = coroutineContext.job
            try {
                pagerState.scroll(MutatePriority.UserInput) {
                    val distance = abs(targetIndex - pagerState.currentPage).coerceAtLeast(2)
                    val duration = 100 * distance + 100
                    val layoutInfo = pagerState.layoutInfo
                    val pageSize = layoutInfo.pageSize + layoutInfo.pageSpacing
                    val currentDistanceInPages = targetIndex - pagerState.currentPage - pagerState.currentPageOffsetFraction
                    val scrollPixels = currentDistanceInPages * pageSize

                    var previousValue = 0f
                    animate(
                        initialValue = 0f,
                        targetValue = scrollPixels,
                        animationSpec = tween(easing = EaseInOut, durationMillis = duration),
                    ) { currentValue, _ ->
                        previousValue += scrollBy(currentValue - previousValue)
                    }
                }
                if (pagerState.currentPage != targetIndex) {
                    pagerState.scrollToPage(targetIndex)
                }
            } finally {
                if (navJob == myJob) {
                    isNavigating = false
                    if (pagerState.currentPage != targetIndex) {
                        selectedPage = pagerState.currentPage
                    }
                }
            }
        }
    }

    fun syncPage() {
        if (!isNavigating && selectedPage != pagerState.currentPage) {
            selectedPage = pagerState.currentPage
        }
    }
}

class MainActivity : ComponentActivity(), InteractiveRefreshRateHost {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastInteractiveUptimeMs = 0L
    private var isTouchActive = false
    private var isPeakRefreshActive = false

    private val idleLtpoReleaseRunnable = object : Runnable {
        override fun run() {
            if (isTouchActive) return
            val elapsed = SystemClock.uptimeMillis() - lastInteractiveUptimeMs
            if (elapsed >= AMBIENT_REFRESH_RATE_IDLE_MS) {
                isPeakRefreshActive = false
                releasePreferredHighRefreshRateForLtpo()
            } else {
                mainHandler.postDelayed(this, (AMBIENT_REFRESH_RATE_IDLE_MS - elapsed).coerceAtLeast(100L))
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (isPeakRefreshActive) {
                applyPreferredHighRefreshRate()
            }
        }
    }

    private fun boostPeakRefreshAndScheduleIdle(forceReassert: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        lastInteractiveUptimeMs = now
        if (!isPeakRefreshActive || forceReassert) {
            isPeakRefreshActive = true
            applyPreferredHighRefreshRate()
        }
        if (!isTouchActive) {
            mainHandler.removeCallbacks(idleLtpoReleaseRunnable)
            mainHandler.postDelayed(idleLtpoReleaseRunnable, AMBIENT_REFRESH_RATE_IDLE_MS)
        }
    }

    override fun notifyInteractiveMotion() {
        boostPeakRefreshAndScheduleIdle()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        when (ev?.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isTouchActive = true
                mainHandler.removeCallbacks(idleLtpoReleaseRunnable)
                boostPeakRefreshAndScheduleIdle(forceReassert = !isPeakRefreshActive)
            }
            MotionEvent.ACTION_MOVE -> {
                lastInteractiveUptimeMs = SystemClock.uptimeMillis()
                if (!isPeakRefreshActive) {
                    boostPeakRefreshAndScheduleIdle()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTouchActive = false
                lastInteractiveUptimeMs = SystemClock.uptimeMillis()
                mainHandler.removeCallbacks(idleLtpoReleaseRunnable)
                mainHandler.postDelayed(idleLtpoReleaseRunnable, AMBIENT_REFRESH_RATE_IDLE_MS)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            boostPeakRefreshAndScheduleIdle(forceReassert = true)
        }
    }

    override fun onResume() {
        super.onResume()
        (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
            ?.registerDisplayListener(displayListener, mainHandler)
        boostPeakRefreshAndScheduleIdle(forceReassert = true)
        window.decorView.post {
            if (isPeakRefreshActive) applyPreferredHighRefreshRate()
        }
    }

    override fun onPause() {
        isTouchActive = false
        mainHandler.removeCallbacks(idleLtpoReleaseRunnable)
        (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
            ?.unregisterDisplayListener(displayListener)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppDiagnosticLogger.install(applicationContext)
        super.onCreate(savedInstanceState)
        boostPeakRefreshAndScheduleIdle(forceReassert = true)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
                window.applyColorOSWindowBackground(darkTheme)
                boostPeakRefreshAndScheduleIdle(forceReassert = true)
            }

            val vm: MainViewModel = viewModel()
            val rootState = vm.state.collectAsState()
            val workMode by remember { derivedStateOf { rootState.value.workMode } }
            val packCornerPreset by remember { derivedStateOf { rootState.value.packCornerPreset } }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        vm.onActivityResumed()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            val themeController = remember { ThemeController(colorSchemeMode = ColorSchemeMode.System) }
            CompositionLocalProvider(LocalSquircleEnabled provides true) {
                COUITheme(controller = themeController) {
                    ProvideSystemIconShapes(
                        workMode = workMode,
                        packCornerPreset = packCornerPreset,
                    ) {
                        CouiStudioRoot(vm = vm)
                    }
                }
            }
        }
    }
}

@Composable
fun CouiStudioRoot(
    vm: MainViewModel,
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val state by vm.state.collectAsState()

    // Keep active sockets alive without screen sleep while any foreground or background AI chat runs
    DisposableEffect(state.hasRunningAiChat) {
        hostView.keepScreenOn = state.hasRunningAiChat
        onDispose {
            hostView.keepScreenOn = false
        }
    }

    val navController = remember { NavController(navBackStackOf(AppRoute.Main)) }
    val backStack = navController.backStack
    val rootBackdrop = rememberCouiBlurBackdrop()
    val rootSheetBackHost = remember { RootSheetBackHost() }
    val colorOSNavTransition = rememberColorOSNavTransition()

    fun pushRoute(route: AppRoute) {
        context.notifyInteractiveMotionForRefreshRate()
        if (backStack.lastOrNull() != route && !backStack.contains(route)) {
            navController.push(route)
        }
    }

    // Sync CloudChatSession with NavDisplay stack seamlessly
    val activeCloudPkg = state.cloudChatSession?.app?.packageName
    LaunchedEffect(activeCloudPkg) {
        if (activeCloudPkg != null && backStack.none { it is AppRoute.CloudChat }) {
            navController.push(AppRoute.CloudChat(activeCloudPkg))
        }
    }

    val hasCloudRoute by remember {
        derivedStateOf { backStack.any { it is AppRoute.CloudChat } }
    }
    LaunchedEffect(hasCloudRoute) {
        if (!hasCloudRoute && vm.state.value.cloudChatSession != null) {
            vm.closeCloudChat()
        }
    }

    CompositionLocalProvider(
        LocalCouiPageBackdrop provides rootBackdrop,
        LocalRootSheetBackHost provides rootSheetBackHost,
    ) {
        Scaffold(
            containerColor = COUITheme.colorScheme.backgroundWithCard,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            Box(modifier = Modifier.fillMaxSize()) {
                // NeriPlayer 1:1 ColorOS 17 In-App Predictive Back & Continuous-Depth Navigation Stack
                NavDisplay(
                    navController = navController,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (rootBackdrop != null) Modifier.layerBackdrop(rootBackdrop) else Modifier),
                    onBack = {
                        context.notifyInteractiveMotionForRefreshRate()
                        navController.pop()
                    },
                    transition = colorOSNavTransition,
                    effects = NavDisplayEffects(
                        enableCornerClip = false,
                        dimAmount = COLOROS_UNDERLAY_DIM_MAX_ALPHA,
                        blockInputDuringTransition = true,
                        backdropColor = COUITheme.colorScheme.backgroundWithCard,
                    ),
                ) {
                    entry<AppRoute.Main> {
                        MainTabsShell(
                            vm = vm,
                            onNavigateCloudChat = { pkg -> pushRoute(AppRoute.CloudChat(pkg)) },
                            onNavigateSubPage = { page -> pushRoute(AppRoute.SettingsDetail(page)) },
                        )
                    }

                    entry<AppRoute.CloudChat> { route ->
                        val liveState by vm.state.collectAsState()
                        var cachedSession by remember(route.packageName) {
                            mutableStateOf(
                                liveState.cloudChatSession?.takeIf { it.app.packageName == route.packageName },
                            )
                        }
                        if (liveState.cloudChatSession?.app?.packageName == route.packageName) {
                            cachedSession = liveState.cloudChatSession
                        }
                        val displaySession = liveState.cloudChatSession
                            ?.takeIf { it.app.packageName == route.packageName }
                            ?: cachedSession
                        if (displaySession != null) {
                            CloudRedrawChatPage(
                                session = displaySession,
                                state = liveState,
                                vm = vm,
                                onBack = { navController.pop() },
                                onOpenLocalAiSettings = { pushRoute(AppRoute.SettingsDetail(SettingsSubPage.LOCAL_AI)) },
                                onOpenCloudAiSettings = { pushRoute(AppRoute.SettingsDetail(SettingsSubPage.CLOUD_AI)) },
                            )
                        }
                    }

                    entry<AppRoute.SettingsDetail> { route ->
                        val liveState by vm.state.collectAsState()
                        SettingsSubPageContent(
                            page = route.page,
                            state = liveState,
                            vm = vm,
                            onBack = { navController.pop() },
                            onNavigateSubPage = { next -> pushRoute(AppRoute.SettingsDetail(next)) },
                        )
                    }
                }

                // Global Overlays (Bottom Sheet, Progress Dialog, Loading Dialog)
                StudioPreviewSheet(
                    session = state.studioSession,
                    state = state,
                    vm = vm,
                )

                OverlayDialog(
                    show = state.batchProgress != null,
                    title = state.batchProgress?.title,
                    onDismissRequest = null,
                ) {
                    val bp = state.batchProgress ?: return@OverlayDialog
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "${bp.currentLabel} (${bp.current}/${bp.total})",
                            fontSize = 14.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                        LinearProgressIndicator(
                            progress = bp.current.toFloat() / bp.total.coerceAtLeast(1).toFloat(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = "取消",
                            onClick = { vm.cancelBatch() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                OverlayLoadingDialog(
                    show = state.busyMessage != null,
                    text = state.busyMessage ?: "正在处理…",
                )

                val updateInfo = state.availableUpdate
                OverlayDialog(
                    show = updateInfo != null,
                    title = updateInfo?.let { "发现新版本 ${it.versionTag}" },
                    onDismissRequest = { vm.dismissUpdateDialog() },
                ) {
                    val info = updateInfo ?: return@OverlayDialog
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp)
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = info.changelog.ifBlank { "检测到仓库发布了新版本，建议前往下载更新。" },
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = "稍后",
                            onClick = { vm.dismissUpdateDialog() },
                        ),
                        positive = DialogButtonBarAction(
                            text = "前往更新",
                            onClick = {
                                val url = info.downloadUrl
                                vm.dismissUpdateDialog()
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url)),
                                    )
                                }
                            },
                        ),
                    )
                }

                // Unknown Sources Install Permission Request Dialog (Normal Mode Icon Pack Update)
                OverlayDialog(
                    show = state.showInstallPermissionDialog,
                    title = "需要安装应用权限",
                    summary = "普通模式通过安装或更新独立伴生图标包来生效桌面图标。请前往开启「允许来自此来源的应用」，授权返回后将自动继续安装。",
                    onDismissRequest = { vm.dismissInstallPermissionDialog() },
                ) {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = "取消",
                            onClick = { vm.dismissInstallPermissionDialog() },
                        ),
                        positive = DialogButtonBarAction(
                            text = "前往开启",
                            onClick = { vm.confirmOpenInstallPermissionSettings() },
                        ),
                    )
                }

                // Non-ColorOS 15/16/17 Warning Dialog (Triggered ONLY when switching to ROOT mode on unsupported ROMs)
                OverlayDialog(
                    show = state.showRootColorOs17Warning,
                    title = "ROOT 模式支持 ColorOS 15 – 17",
                    summary = "未检测到 ColorOS 15 / 16 / 17 系统环境。ROOT 模式的系统目录直写针对 ColorOS 15 – 17 设计（其中 ColorOS 15 系统原生仅支持 ART+ 与莫奈 1×1），强行开启可能导致图标显示异常，建议在当前系统使用普通模式（伴生图标包）。",
                    onDismissRequest = { vm.dismissRootColorOs17Warning() },
                ) {
                    DialogButtonBar(
                        negative = DialogButtonBarAction(
                            text = "保持普通模式",
                            onClick = { vm.dismissRootColorOs17Warning() },
                        ),
                        positive = DialogButtonBarAction(
                            text = "继续开启",
                            onClick = { vm.requestSwitchWorkMode(WorkMode.ROOT, confirmNonCos17 = true) },
                        ),
                    )
                }
            }
        }

        // Renders bottom-sheet PredictiveDismissHandlers AFTER Scaffold's COUIPopupHost (NeriPlayer 1:1)
        rootSheetBackHost.RenderHandlers()
    }
}

@Composable
private fun MainTabsShell(
    vm: MainViewModel,
    onNavigateCloudChat: (String) -> Unit,
    onNavigateSubPage: (SettingsSubPage) -> Unit,
) {
    val state by vm.state.collectAsState()
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val mainPagerState = remember(pagerState, scope) { CouiMainPagerState(pagerState, scope) }
    val shellBackdrop = rememberCouiBlurBackdrop()
    val shellMaterialBackdrop = rememberCouiMaterialBackdropProvider(shellBackdrop)

    LaunchedEffect(mainPagerState.pagerState.currentPage) {
        mainPagerState.syncPage()
    }

    val showFloatingBottomBar = !(mainPagerState.selectedPage == 0 && state.localSelecting)

    Scaffold(
        containerColor = COUITheme.colorScheme.backgroundWithCard,
        bottomBar = {
            AnimatedVisibility(
                visible = showFloatingBottomBar,
                enter = slideInVertically(animationSpec = couiSpring(0.32f)) { it } + fadeIn(couiSpring(0.26f)),
                exit = slideOutVertically(animationSpec = couiSpring(0.28f)) { it } + fadeOut(couiSpring(0.22f)),
            ) {
                CompositionLocalProvider(
                    LocalMaterialBackdrop provides shellMaterialBackdrop,
                ) {
                    FloatingNavigationBar {
                        FloatingNavigationBarItem(
                            selected = mainPagerState.selectedPage == 0,
                            onClick = { mainPagerState.animateToPage(0) },
                            icon = COUIIcons.GridView,
                            label = "图标补全",
                        )
                        FloatingNavigationBarItem(
                            selected = mainPagerState.selectedPage == 1,
                            onClick = { mainPagerState.animateToPage(1) },
                            icon = CouiAiSparkleIcon,
                            label = "AI重绘",
                        )
                        FloatingNavigationBarItem(
                            selected = mainPagerState.selectedPage == 2,
                            onClick = { mainPagerState.animateToPage(2) },
                            icon = COUIIcons.Settings,
                            label = "设置",
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val hostBottomPadding = innerPadding.calculateBottomPadding().coerceAtLeast(88.dp)

        HorizontalPager(
            state = mainPagerState.pagerState,
            beyondViewportPageCount = 2,
            userScrollEnabled = !state.localSelecting,
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxSize()
                .then(if (shellBackdrop != null) Modifier.layerBackdrop(shellBackdrop) else Modifier),
        ) { page ->
            when (page) {
                0 -> OnDeviceIconPage(
                    state = state,
                    vm = vm,
                    hostBottomPadding = hostBottomPadding,
                )
                1 -> CloudAiAppListPage(
                    state = state,
                    vm = vm,
                    hostBottomPadding = hostBottomPadding,
                    onOpenCloudChat = { app ->
                        vm.openCloudChatForApp(app)
                        onNavigateCloudChat(app.packageName)
                    },
                )
                else -> SettingsHomePage(
                    state = state,
                    vm = vm,
                    hostBottomPadding = hostBottomPadding,
                    onNavigateSubPage = onNavigateSubPage,
                )
            }
        }
    }
}
