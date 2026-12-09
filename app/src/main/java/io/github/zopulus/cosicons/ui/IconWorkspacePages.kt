package io.github.zopulus.cosicons.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.anim.couiSpring
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.ChipTabRow
import io.github.suqi8.coui.kmp.basic.EmptyState
import io.github.suqi8.coui.kmp.basic.FloatingEditToolbar
import io.github.suqi8.coui.kmp.basic.FloatingEditToolbarItem
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchBar
import io.github.suqi8.coui.kmp.basic.rememberTopAppBarSearchState
import io.github.suqi8.coui.kmp.basic.topAppBarSearchContent
import io.github.suqi8.coui.kmp.basic.topAppBarSearchResults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Ok
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Reset
import io.github.suqi8.coui.kmp.icon.extended.SelectAll
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.zopulus.cosicons.AdaptedFilterTab
import io.github.zopulus.cosicons.MainViewModel
import io.github.zopulus.cosicons.UiState
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.IconPackCornerPreset
import io.github.zopulus.cosicons.core.IconPackStyle
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.InstalledPackStatus
import io.github.zopulus.cosicons.core.StagedByMode
import io.github.zopulus.cosicons.core.WorkMode

private val ModeSegmentLabels = listOf("暗色", "\u200AART+", "莫奈")

@Composable
fun OnDeviceIconPage(
    state: UiState,
    vm: MainViewModel,
    hostBottomPadding: Dp,
) {
    val mode = state.localMode
    val adaptedTab = state.localAdaptedTab
    val selecting = state.localSelecting
    val selectedSet = state.selectedForTab(mode, adaptedTab)
    val isNormalMode = state.workMode == WorkMode.NORMAL

    var searching by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showRestoreSelectedConfirm by remember { mutableStateOf(false) }
    val searchState = rememberTopAppBarSearchState(active = searching)
    val mainListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val multiSelectDismiss = rememberPredictiveDismissState()
    val searchDismiss = rememberPredictiveDismissState()

    LaunchedEffect(selecting) {
        if (selecting) {
            multiSelectDismiss.reset()
        }
    }

    LaunchedEffect(searching) {
        if (searching) {
            searchDismiss.reset()
        }
    }

    LaunchedEffect(searching, state.localQuery) {
        if (searching) {
            searchListState.scrollToItem(0)
        }
    }

    val inSearchUi = searching || searchState.isActive

    PredictiveDismissHandler(
        state = multiSelectDismiss,
        enabled = selecting && !inSearchUi,
        onDismiss = { vm.exitLocalMultiSelect() },
    )

    PredictiveDismissHandler(
        state = searchDismiss,
        enabled = searching,
        onDismiss = {
            searching = false
            vm.setLocalQuery("")
        },
    )

    val modeApps = remember(state.apps, state.workMode) {
        MainViewModel.filterAppsForWorkMode(state.apps, state.workMode)
    }
    val visibleRootStaged = remember(state.stagedByMode, modeApps, isNormalMode) {
        if (isNormalMode) {
            state.stagedByMode
        } else {
            val allowed = modeApps.mapTo(HashSet(modeApps.size)) { it.packageName }
            StagedByMode(
                dark = state.stagedByMode.dark.intersect(allowed),
                artPlus = state.stagedByMode.artPlus.intersect(allowed),
                monet = state.stagedByMode.monet.intersect(allowed),
            )
        }
    }
    val unadaptedCount = remember(modeApps, isNormalMode, state.hasRoot, state.managedByMode, state.installedPackStatus, mode) {
        modeApps.count { app ->
            if (isNormalMode) {
                !MainViewModel.isAppAdaptedInPack(app, mode, state.installedPackStatus)
            } else {
                !MainViewModel.isAppNativelyAdapted(app, mode) &&
                    !MainViewModel.isAppAdaptedInUx(app, mode, state.managedByMode, state.hasRoot)
            }
        }
    }
    val adaptedCount = (modeApps.size - unadaptedCount).coerceAtLeast(0)
    val stagedCount = if (isNormalMode) {
        state.packStagedByMode.forMode(mode).size
    } else {
        visibleRootStaged.allPackages.size
    }

    val mainListQuery = if (searching) "" else state.localQuery
    val visibleApps = remember(
        modeApps,
        state.workMode,
        state.hasRoot,
        state.managedByMode,
        visibleRootStaged,
        state.packStagedByMode,
        state.installedPackStatus,
        mode,
        adaptedTab,
        mainListQuery,
    ) {
        MainViewModel.filterLocalApps(
            apps = modeApps,
            workMode = state.workMode,
            managed = state.managedByMode,
            staged = visibleRootStaged,
            packStaged = state.packStagedByMode,
            packStatus = state.installedPackStatus,
            targetMode = mode,
            adaptedTab = adaptedTab,
            query = mainListQuery,
            hasRoot = state.hasRoot,
        )
    }

    val searchMatchedApps = remember(
        modeApps,
        state.localQuery,
        selecting,
        adaptedTab,
        isNormalMode,
        state.packStagedByMode,
        visibleRootStaged,
        mode,
    ) {
        val q = state.localQuery.trim()
        if (q.isEmpty()) {
            emptyList()
        } else {
            val stagedLimit: Set<String>? = if (selecting && adaptedTab == AdaptedFilterTab.STAGED) {
                if (isNormalMode) state.packStagedByMode.forMode(mode) else visibleRootStaged.allPackages
            } else {
                null
            }
            modeApps.filter { app ->
                (stagedLimit == null || stagedLimit.contains(app.packageName)) &&
                    (app.label.contains(q, ignoreCase = true) || app.packageName.contains(q, ignoreCase = true))
            }
        }
    }

    val restorableSelectedPkgs = remember(
        selectedSet,
        isNormalMode,
        state.installedPackStatus,
        state.packStagedByMode,
        state.uxRestorableDark,
        state.uxRestorableArt,
        state.uxRestorableMonet,
        state.managedByMode,
        mode,
    ) {
        if (selectedSet.isEmpty()) {
            emptySet()
        } else if (isNormalMode) {
            val adaptedInPack = state.installedPackStatus.adaptedPackagesFor(mode)
            val stagedInPack = state.packStagedByMode.forMode(mode)
            selectedSet.filterTo(LinkedHashSet()) { it in adaptedInPack || it in stagedInPack }
        } else {
            val restorableInMode = state.uxRestorableFor(mode) + state.managedByMode.forMode(mode)
            selectedSet.filterTo(LinkedHashSet()) { it in restorableInMode }
        }
    }
    val canRestoreSelected = restorableSelectedPkgs.isNotEmpty() &&
        state.busyMessage == null &&
        state.batchProgress == null

    CouiPageScaffold(
        title = if (selecting) "已选择 ${selectedSet.size} 项" else "图标补全",
        topBarStyle = if (selecting && !inSearchUi) CouiTopBarStyle.Small else CouiTopBarStyle.MainHome,
        navigationIconSlot = if (selecting && !inSearchUi) {
            {
                IconButton(onClick = { vm.exitLocalMultiSelect() }) {
                    Icon(
                        imageVector = COUIIcons.Close,
                        contentDescription = "取消",
                        tint = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        } else {
            null
        },
        actions = {
            if (selecting && !inSearchUi) {
                val allSelected = visibleApps.isNotEmpty() && visibleApps.all { it.packageName in selectedSet }
                IconButton(onClick = { vm.selectAllLocalVisible(mode, visibleApps) }) {
                    Icon(
                        imageVector = COUIIcons.SelectAll,
                        contentDescription = "全选",
                        tint = if (allSelected) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelPrimary,
                    )
                }
            } else if (!selecting && isNormalMode) {
                val tabPendingCount = when (mode) {
                    IconTargetMode.MONET -> state.packPendingByMode.monet.size
                    IconTargetMode.DARK -> state.packPendingByMode.dark.size
                    IconTargetMode.ART_PLUS -> state.packPendingByMode.artPlus.size
                }
                val stylePendingCount = when (state.packStyle) {
                    IconPackStyle.MONET -> state.packPendingByMode.monet.size
                    IconPackStyle.DARK -> state.packPendingByMode.dark.size
                    IconPackStyle.ART_PLUS -> state.packPendingByMode.artPlus.size
                }
                val badgeCount = if (tabPendingCount > 0) tabPendingCount else stylePendingCount
                val installedCorner = state.installedPackStatus.cornerPreset ?: IconPackCornerPreset.ROUNDED_RECT
                val styleOrCornerDirty = installedCorner != state.packCornerPreset ||
                    (state.installedPackStatus.packages.isNotEmpty() && state.installedPackStatus.packStyle != state.packStyle)
                val isDirtyBlue = badgeCount > 0 || styleOrCornerDirty
                val actionEnabled = state.busyMessage == null

                if (isDirtyBlue) {
                    Row(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(COUITheme.colorScheme.primary)
                            .clickable(enabled = actionEnabled) { vm.buildAndInstallPackFromHome(mode) }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = CouiInstallPackIcon,
                            contentDescription = "更新图标包",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (badgeCount > 0) "$badgeCount" else "更新",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                } else {
                    IconButton(
                        enabled = actionEnabled,
                        onClick = { vm.buildAndInstallPackFromHome(mode) },
                    ) {
                        Icon(
                            imageVector = CouiInstallPackIcon,
                            contentDescription = "更新图标包",
                            tint = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                }
            } else if (!selecting) {
                IconButton(onClick = { vm.triggerLauncherRefresh() }) {
                    Icon(
                        imageVector = COUIIcons.Refresh,
                        contentDescription = "刷新桌面",
                        tint = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        },
        topBarSearchState = searchState,
        searchScrollOffsetPxProvider = {
            if (searchListState.firstVisibleItemIndex > 0) 200f else searchListState.firstVisibleItemScrollOffset.toFloat()
        },
        topBarBottomContent = {
            TopAppBarSearchBar(
                query = state.localQuery,
                onQueryChange = { vm.setLocalQuery(it) },
                expanded = searching,
                onExpandedChange = { active ->
                    searching = active
                    if (!active) vm.setLocalQuery("")
                },
                cancelText = "取消",
                label = "搜索应用或包名",
            )
        },
        extraBottomPadding = hostBottomPadding,
        bottomBar = {
            Box(
                modifier = Modifier.graphicsLayer {
                    val p = ColorOSBackGestureEasing.transform(multiSelectDismiss.progress.coerceIn(0f, 1f))
                    translationY = p * 52.dp.toPx()
                    alpha = 1f - p * 0.85f
                    val sc = 1f - p * 0.04f
                    scaleX = sc
                    scaleY = sc
                },
            ) {
                FloatingEditToolbar(visible = selecting) {
                    if (isNormalMode) {
                        if (adaptedTab == AdaptedFilterTab.STAGED) {
                            FloatingEditToolbarItem(
                                onClick = { vm.removeSelectedPackApps(mode) },
                                icon = COUIIcons.Close,
                                label = "移出图标包",
                                enabled = selectedSet.isNotEmpty(),
                            )
                            FloatingEditToolbarItem(
                                onClick = { vm.buildAndInstallPackForMode(mode) },
                                icon = COUIIcons.Ok,
                                label = if (state.installedPackStatus.packages.isNotEmpty()) "更新图标包" else "安装图标包",
                                enabled = stagedCount > 0,
                            )
                        } else {
                            FloatingEditToolbarItem(
                                onClick = { vm.runBatchPackAction(mode, installNow = false) },
                                icon = CouiAddModuleIcon,
                                label = "加入图标包",
                                enabled = selectedSet.isNotEmpty(),
                            )
                            FloatingEditToolbarItem(
                                onClick = { vm.runBatchPackAction(mode, installNow = true) },
                                icon = COUIIcons.Ok,
                                label = "生成并安装",
                                enabled = selectedSet.isNotEmpty(),
                            )
                            FloatingEditToolbarItem(
                                onClick = { showRestoreSelectedConfirm = true },
                                icon = COUIIcons.Reset,
                                label = "恢复默认",
                                enabled = canRestoreSelected,
                            )
                        }
                    } else {
                        if (adaptedTab == AdaptedFilterTab.STAGED) {
                            FloatingEditToolbarItem(
                                onClick = { vm.removeSelectedStagedApps() },
                                icon = COUIIcons.Close,
                                label = "移出列表",
                                enabled = selectedSet.isNotEmpty(),
                            )
                            FloatingEditToolbarItem(
                                onClick = { vm.exportStagedModule(onlySelected = true) },
                                icon = CouiExportModuleIcon,
                                label = "打包所选",
                                enabled = selectedSet.isNotEmpty(),
                            )
                        } else {
                            FloatingEditToolbarItem(
                                onClick = { vm.runBatchStageModule(mode) },
                                icon = CouiAddModuleIcon,
                                label = "加入模块",
                                enabled = selectedSet.isNotEmpty(),
                            )
                            FloatingEditToolbarItem(
                                onClick = { vm.runBatchOnDeviceDeploy(mode) },
                                icon = COUIIcons.Ok,
                                label = "写入并刷新",
                                enabled = selectedSet.isNotEmpty(),
                            )
                            FloatingEditToolbarItem(
                                onClick = { showRestoreSelectedConfirm = true },
                                icon = COUIIcons.Reset,
                                label = "恢复默认",
                                enabled = canRestoreSelected,
                            )
                        }
                    }
                }
            }
        },
    ) { scope ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (!inSearchUi || searchState.isContentVisible) {
                CouiLazyPageList(
                    scope = scope,
                    modifier = if (selecting && !inSearchUi) Modifier else Modifier.topAppBarSearchContent(searchState),
                    listState = mainListState,
                ) {
                    item(key = "local_mode_segment") {
                        SegmentButton(
                            items = ModeSegmentLabels,
                            selectedIndex = mode.ordinal,
                            onSelectedIndexChange = { idx ->
                                vm.setLocalMode(IconTargetMode.entries.getOrElse(idx) { IconTargetMode.DARK })
                            },
                            responsiveWidthEnabled = false,
                            textStyle = CouiCenteredSegmentTextStyle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 10.dp),
                        )
                    }

                    item(key = "local_adapted_chips") {
                        val thirdLabel = if (isNormalMode) "图标包 $stagedCount" else "待打包 $stagedCount"
                        val chipLabels = remember(unadaptedCount, adaptedCount, thirdLabel) {
                            listOf("未适配 $unadaptedCount", "已适配 $adaptedCount", thirdLabel)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 16.dp)
                                .padding(bottom = 10.dp),
                        ) {
                            ChipTabRow(
                                tabs = chipLabels,
                                selectedTabIndex = adaptedTab.ordinal,
                                onTabSelected = { idx ->
                                    vm.setLocalAdaptedTab(
                                        AdaptedFilterTab.entries.getOrElse(idx) { AdaptedFilterTab.UNADAPTED },
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )

                            AnimatedVisibility(
                                visible = !selecting && visibleApps.isNotEmpty(),
                                enter = fadeIn(couiSpring(0.24f)),
                                exit = fadeOut(couiSpring(0.20f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(COUITheme.colorScheme.containerSolid)
                                        .clickable { vm.enterLocalMultiSelect() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = COUIIcons.SelectAll,
                                        contentDescription = "多选",
                                        tint = COUITheme.colorScheme.labelSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (adaptedTab == AdaptedFilterTab.STAGED && visibleApps.isNotEmpty() && !selecting) {
                        item(key = "local_staged_summary_card") {
                            if (isNormalMode) {
                                CompanionPackSummaryCard(
                                    mode = mode,
                                    packStaged = state.packStagedByMode,
                                    packPending = state.packPendingByMode,
                                    cornerPreset = state.packCornerPreset,
                                    installedStatus = state.installedPackStatus,
                                    onRequestClear = { showClearConfirm = true },
                                    onInstallOrUpdate = { vm.buildAndInstallPackForMode(mode) },
                                )
                            } else {
                                StagedModuleSummaryCard(
                                    staged = visibleRootStaged,
                                    onRequestClear = { showClearConfirm = true },
                                    onExportAll = { vm.exportStagedModule(onlySelected = false) },
                                )
                            }
                        }
                    }

                    if (state.isLoading) {
                        item(key = "local_loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                InfiniteProgressIndicator()
                            }
                        }
                    } else if (visibleApps.isEmpty()) {
                        item(key = "local_empty") {
                            EmptyState(
                                title = when {
                                    adaptedTab == AdaptedFilterTab.STAGED && isNormalMode -> "当前图标包暂无应用"
                                    adaptedTab == AdaptedFilterTab.STAGED -> "暂无待打包应用"
                                    !isNormalMode && !state.hasRoot && state.apps.isEmpty() -> "等待授予 Root 权限"
                                    else -> "暂无应用"
                                },
                                subtitle = when (adaptedTab) {
                                    AdaptedFilterTab.UNADAPTED -> "当前类型下没有待适配的应用"
                                    AdaptedFilterTab.ADAPTED -> if (isNormalMode) {
                                        "将暂存图标写入伴生图标包并安装后，已包含的应用会显示在此处"
                                    } else {
                                        "当前类型下尚无已适配应用"
                                    }
                                    AdaptedFilterTab.STAGED -> if (isNormalMode) {
                                        "在预览页或多选底栏点击「加入图标包」，即可编译安装伴生图标包"
                                    } else {
                                        "在预览页或多选底栏点击「加入模块」，选好后在此统一打包导出"
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp),
                            )
                        }
                    } else {
                        val isStagedTab = adaptedTab == AdaptedFilterTab.STAGED
                        val stagedForModeSet = if (isNormalMode) {
                            state.packStagedByMode.forMode(mode)
                        } else {
                            visibleRootStaged.forMode(mode)
                        }
                        val selfOverriddenSet = if (isNormalMode) {
                            state.installedPackStatus.adaptedPackagesFor(mode)
                        } else {
                            state.uxRestorableFor(mode)
                        }
                        itemsIndexed(
                            items = visibleApps,
                            key = { _, app -> "loc_${state.workMode.name}_${mode.name}_${adaptedTab.name}_${app.packageName}" },
                            contentType = { _, _ -> "app_row" },
                        ) { index, app ->
                            val isStagedForCurrentMode = stagedForModeSet.contains(app.packageName)
                            val isSelfOverridden = selfOverriddenSet.contains(app.packageName)
                            CouiGroupedAppRow(
                                app = app,
                                index = index,
                                totalCount = visibleApps.size,
                                vm = vm,
                                selecting = selecting,
                                checked = selectedSet.contains(app.packageName),
                                showColorOsBadge = app.hasOfficialFor(mode),
                                showAndroidBadge = MainViewModel.isAppNativelyAdapted(app, mode),
                                badgesGrayed = isSelfOverridden,
                                customSummary = if (isStagedTab) {
                                    if (isNormalMode) {
                                        "${mode.title} · 圆角：${state.packCornerPreset.title}"
                                    } else {
                                        "已含：${state.stagedByMode.summaryForPackage(app.packageName)}"
                                    }
                                } else {
                                    null
                                },
                                trailingTag = if (!isStagedTab && isStagedForCurrentMode) {
                                    if (isNormalMode) "已加入" else "已暂存"
                                } else {
                                    null
                                },
                                onRemoveClick = if (isStagedTab) {
                                    if (isNormalMode) {
                                        { vm.removeSinglePackApp(app.packageName, app.label, mode) }
                                    } else {
                                        { vm.removeSingleStagedApp(app.packageName, app.label) }
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    if (selecting) {
                                        vm.toggleLocalSelection(mode, app.packageName)
                                    } else {
                                        vm.openOnDevicePreview(app, mode)
                                    }
                                },
                                onLongClick = {
                                    if (selecting) {
                                        vm.toggleLocalSelection(mode, app.packageName)
                                    } else {
                                        vm.enterLocalMultiSelect(app.packageName)
                                    }
                                },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = couiSpring(0.28f),
                                    placementSpec = couiSpring(0.32f),
                                    fadeOutSpec = couiSpring(0.24f),
                                ),
                            )
                        }
                    }
                }
            }

            if (searchState.isResultsVisible) {
                CouiLazyPageList(
                    scope = scope,
                    connectTopBarScroll = false,
                    modifier = Modifier
                        .topAppBarSearchResults(searchState)
                        .graphicsLayer {
                            val p = ColorOSBackGestureEasing.transform(searchDismiss.progress.coerceIn(0f, 1f))
                            if (p > 0f) {
                                val sc = 1f - 0.06f * p
                                scaleX = sc
                                scaleY = sc
                                alpha = 1f - 0.55f * p
                                translationY = p * 24.dp.toPx()
                            }
                        },
                    listState = searchListState,
                ) {
                    if (searchMatchedApps.isEmpty() && state.localQuery.isNotBlank()) {
                        item(key = "search_empty") {
                            EmptyState(
                                title = "未找到相关应用",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp),
                            )
                        }
                    } else {
                        val stagedForModeSet = if (isNormalMode) {
                            state.packStagedByMode.forMode(mode)
                        } else {
                            visibleRootStaged.forMode(mode)
                        }
                        val selfOverriddenSet = if (isNormalMode) {
                            state.installedPackStatus.adaptedPackagesFor(mode)
                        } else {
                            state.uxRestorableFor(mode)
                        }
                        itemsIndexed(
                            items = searchMatchedApps,
                            key = { _, app -> "loc_search_${app.packageName}" },
                            contentType = { _, _ -> "app_row" },
                        ) { index, app ->
                            val isSelfOverridden = selfOverriddenSet.contains(app.packageName)
                            val isStagedForCurrentMode = stagedForModeSet.contains(app.packageName)
                            CouiGroupedAppRow(
                                app = app,
                                index = index,
                                totalCount = searchMatchedApps.size,
                                vm = vm,
                                selecting = selecting,
                                checked = selectedSet.contains(app.packageName),
                                showColorOsBadge = app.hasOfficialFor(mode),
                                showAndroidBadge = MainViewModel.isAppNativelyAdapted(app, mode),
                                badgesGrayed = isSelfOverridden,
                                trailingTag = if (isStagedForCurrentMode) {
                                    if (isNormalMode) "已加入" else "已暂存"
                                } else {
                                    null
                                },
                                onClick = {
                                    if (selecting) {
                                        vm.toggleLocalSelection(mode, app.packageName)
                                    } else {
                                        searching = false
                                        vm.setLocalQuery("")
                                        vm.openOnDevicePreview(app, mode)
                                    }
                                },
                                onLongClick = {
                                    if (selecting) {
                                        vm.toggleLocalSelection(mode, app.packageName)
                                    } else {
                                        vm.enterLocalMultiSelectFromSearch(app.packageName)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            OverlayDialog(
                show = showClearConfirm,
                title = if (isNormalMode) "移除未安装暂存项" else "清空待打包列表",
                summary = if (isNormalMode) {
                    "确定移除当前${mode.title}下尚未安装生效的暂存图标吗？已安装到系统的图标包不会受影响。"
                } else {
                    "确定移出全部 ${stagedCount} 款已暂存的应用图标吗？此操作不影响已写入系统的图标。"
                },
                onDismissRequest = { showClearConfirm = false },
            ) {
                DialogButtonBar(
                    negative = DialogButtonBarAction(
                        text = "取消",
                        onClick = { showClearConfirm = false },
                    ),
                    positive = DialogButtonBarAction(
                        text = if (isNormalMode) "移除" else "清空",
                        onClick = {
                            showClearConfirm = false
                            if (isNormalMode) vm.clearPackApps(mode) else vm.clearAllStagedApps()
                        },
                    ),
                )
            }

            OverlayDialog(
                show = showRestoreSelectedConfirm,
                title = "恢复默认图标",
                summary = "确定将所选 ${restorableSelectedPkgs.size} 款应用恢复为默认图标吗？",
                onDismissRequest = { showRestoreSelectedConfirm = false },
            ) {
                DialogButtonBar(
                    negative = DialogButtonBarAction(
                        text = "取消",
                        onClick = { showRestoreSelectedConfirm = false },
                    ),
                    positive = DialogButtonBarAction(
                        text = "恢复默认",
                        onClick = {
                            showRestoreSelectedConfirm = false
                            vm.restoreSelectedAppsForMode(mode)
                        },
                    ),
                )
            }
        }
    }
}

@Composable
internal fun CompanionPackSummaryCard(
    mode: IconTargetMode,
    packStaged: StagedByMode,
    packPending: StagedByMode = StagedByMode(),
    cornerPreset: IconPackCornerPreset,
    installedStatus: InstalledPackStatus,
    onRequestClear: () -> Unit,
    onInstallOrUpdate: () -> Unit,
) {
    val targetStyle = IconPackStyle.fromTargetMode(mode)
    val stagedInMode = packStaged.forMode(mode)
    val pendingInMode = packPending.forMode(mode)
    val installedInMode = installedStatus.adaptedPackagesFor(mode)
    val canClear = if (installedInMode.isNotEmpty()) {
        pendingInMode.isNotEmpty() || (stagedInMode - installedInMode).isNotEmpty()
    } else {
        stagedInMode.isNotEmpty()
    }
    val installedCorner = installedStatus.cornerPreset ?: IconPackCornerPreset.ROUNDED_RECT
    val titleText = when (targetStyle) {
        IconPackStyle.DARK -> "暗色图标包（${packStaged.dark.size} 项）"
        IconPackStyle.ART_PLUS -> "ART+ 图标包（${packStaged.artPlus.size} 项）"
        IconPackStyle.MONET -> "莫奈图标包（${packStaged.monet.size} 项）"
    }
    val statusHint = when {
        installedStatus.packages.isEmpty() ->
            "圆角：${cornerPreset.title} · 风格：${targetStyle.title}"
        installedStatus.packStyle != targetStyle ->
            "当前为「${installedStatus.packStyle.title}」，点击写入切换"
        installedCorner != cornerPreset ->
            "圆角已改为「${cornerPreset.title}」，点击写入生效"
        else ->
            "圆角：${cornerPreset.title} · 已生效 ${installedStatus.packages.size} 项"
    }

    Card(
        insideMargin = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = titleText,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusHint,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = COUITheme.colorScheme.labelSecondary,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "清空当前",
                    enabled = canClear,
                    onClick = onRequestClear,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "写入图标包",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = onInstallOrUpdate,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StagedModuleSummaryCard(
    staged: StagedByMode,
    onRequestClear: () -> Unit,
    onExportAll: () -> Unit,
) {
    Card(
        insideMargin = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "已暂存 ${staged.allPackages.size} 款应用",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "暗色 ${staged.dark.size} · ART+ ${staged.artPlus.size} · 莫奈 ${staged.monet.size}（导出后自动保留列表）",
                fontSize = 12.5.sp,
                color = COUITheme.colorScheme.labelSecondary,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "清空暂存",
                    onClick = onRequestClear,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "打包导出",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = onExportAll,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun CloudAiAppListPage(
    state: UiState,
    vm: MainViewModel,
    hostBottomPadding: Dp,
    onOpenCloudChat: (AppIconEntry) -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    val searchState = rememberTopAppBarSearchState(active = searching)
    val mainListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val cloudSearchDismiss = rememberPredictiveDismissState()

    LaunchedEffect(searching) {
        if (searching) {
            cloudSearchDismiss.reset()
        }
    }

    LaunchedEffect(searching, state.cloudQuery) {
        if (searching) {
            searchListState.scrollToItem(0)
        }
    }

    PredictiveDismissHandler(
        state = cloudSearchDismiss,
        enabled = searching,
        onDismiss = {
            searching = false
            vm.setCloudQuery("")
        },
    )

    val modeApps = remember(state.apps, state.workMode) {
        MainViewModel.filterAppsForWorkMode(state.apps, state.workMode)
    }
    val filteredApps = remember(modeApps, state.cloudQuery, state.workMode) {
        MainViewModel.filterCloudApps(modeApps, state.cloudQuery, state.workMode)
    }
    var showClearAllAiHistoryDialog by remember { mutableStateOf(false) }

    CouiPageScaffold(
        title = "AI重绘",
        topBarStyle = CouiTopBarStyle.MainHome,
        actions = {
            if (state.aiHistoryPackages.isNotEmpty()) {
                IconButton(
                    onClick = { showClearAllAiHistoryDialog = true },
                ) {
                    Icon(
                        imageVector = COUIIcons.Delete,
                        contentDescription = "清除全部重绘记录",
                        tint = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        },
        topBarSearchState = searchState,
        searchScrollOffsetPxProvider = {
            if (searchListState.firstVisibleItemIndex > 0) 200f else searchListState.firstVisibleItemScrollOffset.toFloat()
        },
        topBarBottomContent = {
            TopAppBarSearchBar(
                query = state.cloudQuery,
                onQueryChange = { vm.setCloudQuery(it) },
                expanded = searching,
                onExpandedChange = { active ->
                    searching = active
                    if (!active) vm.setCloudQuery("")
                },
                cancelText = "取消",
                label = "搜索应用或包名",
            )
        },
        extraBottomPadding = hostBottomPadding,
    ) { scope ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (searchState.isContentVisible) {
                CouiLazyPageList(
                    scope = scope,
                    modifier = Modifier.topAppBarSearchContent(searchState),
                    listState = mainListState,
                ) {
                    if (state.isLoading) {
                        item(key = "cloud_loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                InfiniteProgressIndicator()
                            }
                        }
                    } else if (modeApps.isEmpty()) {
                        item(key = "cloud_empty") {
                            EmptyState(
                                title = "暂无可重绘应用",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp),
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = modeApps,
                            key = { _, app -> "cloud_app_${app.packageName}" },
                            contentType = { _, _ -> "app_row" },
                        ) { index, app ->
                            CouiGroupedAppRow(
                                app = app,
                                index = index,
                                totalCount = modeApps.size,
                                vm = vm,
                                onClick = { onOpenCloudChat(app) },
                            )
                        }
                    }
                }
            }

            if (searchState.isResultsVisible) {
                CouiLazyPageList(
                    scope = scope,
                    connectTopBarScroll = false,
                    modifier = Modifier
                        .topAppBarSearchResults(searchState)
                        .graphicsLayer {
                            val p = ColorOSBackGestureEasing.transform(cloudSearchDismiss.progress.coerceIn(0f, 1f))
                            if (p > 0f) {
                                val sc = 1f - 0.06f * p
                                scaleX = sc
                                scaleY = sc
                                alpha = 1f - 0.55f * p
                                translationY = p * 24.dp.toPx()
                            }
                        },
                    listState = searchListState,
                ) {
                    if (filteredApps.isEmpty() && state.cloudQuery.isNotBlank()) {
                        item(key = "cloud_search_empty") {
                            EmptyState(
                                title = "未找到相关应用",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp),
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = filteredApps,
                            key = { _, app -> "cloud_search_${app.packageName}" },
                            contentType = { _, _ -> "app_row" },
                        ) { index, app ->
                            CouiGroupedAppRow(
                                app = app,
                                index = index,
                                totalCount = filteredApps.size,
                                vm = vm,
                                onClick = {
                                    searching = false
                                    vm.setCloudQuery("")
                                    onOpenCloudChat(app)
                                },
                            )
                        }
                    }
                }
            }
        }

        OverlayDialog(
            show = showClearAllAiHistoryDialog,
            title = "清除全部重绘记录",
            summary = "确定清除已保存的 ${state.aiHistoryPackages.size} 款应用的 AI 对话与生成历史记录吗？已应用到桌面或图标包的图标不受影响。",
            onDismissRequest = { showClearAllAiHistoryDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showClearAllAiHistoryDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = "清除",
                    onClick = {
                        showClearAllAiHistoryDialog = false
                        vm.clearAllAiChatHistory()
                    },
                ),
            )
        }
    }
}
