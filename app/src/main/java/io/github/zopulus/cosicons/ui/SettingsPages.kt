package io.github.zopulus.cosicons.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.DropdownArrowEndAction
import io.github.suqi8.coui.kmp.basic.DropdownDefaults
import io.github.suqi8.coui.kmp.basic.DropdownImpl
import io.github.suqi8.coui.kmp.basic.FloatingEditToolbar
import io.github.suqi8.coui.kmp.basic.FloatingEditToolbarItem
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.InputView
import io.github.suqi8.coui.kmp.basic.InputViewDefaults
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.ListPopupColumn
import io.github.suqi8.coui.kmp.basic.PopupPositionProvider
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Add
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.Reset
import io.github.suqi8.coui.kmp.icon.extended.SelectAll
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayListPopup
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.squircle.squircleBackground
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.zopulus.cosicons.MainViewModel
import io.github.zopulus.cosicons.R
import io.github.zopulus.cosicons.UiState
import io.github.zopulus.cosicons.core.AiProviderEntry
import io.github.zopulus.cosicons.core.AiReasoningEffort
import io.github.zopulus.cosicons.core.AppDiagnosticLogger
import io.github.zopulus.cosicons.core.AppUpdateChecker
import io.github.zopulus.cosicons.core.CloudAiRedrawEngine
import io.github.zopulus.cosicons.core.CloudPromptEntry
import io.github.zopulus.cosicons.core.CompanionIconPackBuilder
import io.github.zopulus.cosicons.core.FolderBackupItem
import io.github.zopulus.cosicons.core.IconPackCornerPreset
import io.github.zopulus.cosicons.core.IconPackStyle
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.PromptScope
import io.github.zopulus.cosicons.core.WorkMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val SettingsRatioKeyPoints = listOf(0.72f)

enum class SettingsSubPage {
    SAFE_ZONE,
    LOCAL_AI,
    CLOUD_AI,
    PROMPT_GLOBAL,
    PROMPT_DARK,
    PROMPT_ART_PLUS,
    PROMPT_MONET,
    PROMPT_EDITOR,
    BACKUP_RESTORE,
    RESTORE,
    PACK_STATUS,
    ABOUT,
    OPEN_SOURCE,
    DIAGNOSTIC_LOG,
}

@Composable
fun SettingsHomePage(
    state: UiState,
    vm: MainViewModel,
    hostBottomPadding: Dp,
    onNavigateSubPage: (SettingsSubPage) -> Unit,
) {
    var showWorkModeInfoDialog by remember { mutableStateOf(false) }
    var showPackRefreshTipDialog by remember { mutableStateOf(false) }
    var showModuleDiffDialog by remember { mutableStateOf(false) }
    var pendingStyleOrCornerPromptLabel by remember { mutableStateOf<String?>(null) }

    val isNormalMode = state.workMode == WorkMode.NORMAL
    val isDefaultRatio = abs(state.styleConfig.darkSafeRatio - 0.72f) < 0.005f &&
        abs(state.styleConfig.artSafeRatio - 0.72f) < 0.005f &&
        abs(state.styleConfig.monetSafeRatio - 0.72f) < 0.005f
    val safeSummary = if (isDefaultRatio) "默认" else "自定义"
    val localAiSummary = when {
        state.localAiStatus.isDownloading -> "下载中 ${(state.localAiStatus.progress * 100).roundToInt()}%"
        state.localAiStatus.isReady -> "已就绪"
        else -> "未下载"
    }
    val aiSummary = if (state.cloudAiConfig.apiKey.isNotBlank()) {
        state.cloudAiConfig.modelName.ifBlank {
            state.aiProviders.firstOrNull { it.id == state.activeAiProviderId }?.name ?: "已配置"
        }
    } else {
        "未配置"
    }

    CouiPageScaffold(
        title = "设置",
        topBarStyle = CouiTopBarStyle.MainHome,
        extraBottomPadding = hostBottomPadding,
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "group_work_mode") {
                PreferenceCategory(
                    title = "工作模式",
                    titleIcon = {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable { showWorkModeInfoDialog = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = CouiInfoCircleIcon,
                                contentDescription = "模式说明",
                                tint = COUITheme.colorScheme.labelSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    },
                )
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item(key = "mode_normal") {
                            RadioButtonPreference(
                                title = "普通模式",
                                summary = "免 Root 生成桌面图标包",
                                selected = isNormalMode,
                                onClick = { vm.requestSwitchWorkMode(WorkMode.NORMAL) },
                            )
                        }
                        item(key = "mode_root") {
                            RadioButtonPreference(
                                title = "ROOT 模式",
                                summary = "直写系统目录或刷入模块",
                                selected = !isNormalMode,
                                endActions = {
                                    if (!isNormalMode) {
                                        Text(
                                            text = if (state.hasRoot) "已授权" else "未授权",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (state.hasRoot) {
                                                COUITheme.colorScheme.primary
                                            } else {
                                                COUITheme.colorScheme.error
                                            },
                                        )
                                    }
                                },
                                onClick = { vm.requestSwitchWorkMode(WorkMode.ROOT) },
                            )
                        }
                    }
                }
            }

            if (isNormalMode) {
                item(key = "group_companion_pack") {
                    val isPackActionEnabled = state.busyMessage == null
                    val status = state.installedPackStatus
                    val installedCorner = status.cornerPreset ?: IconPackCornerPreset.ROUNDED_RECT
                    val allManagedCount = remember(status.packages, state.packStagedByMode.allPackages) {
                        (status.packages + state.packStagedByMode.allPackages).size
                    }
                    val activeStyleMode = state.packStyle.targetMode
                    val pendingActiveCount = state.packPendingByMode.forMode(activeStyleMode).size
                    val styleOrCornerDirty = installedCorner != state.packCornerPreset ||
                        (status.packages.isNotEmpty() && status.packStyle != state.packStyle)
                    val hasGlobalShape = installedCorner != IconPackCornerPreset.ROUNDED_RECT
                    val adaptedSummary = when {
                        allManagedCount > 0 && pendingActiveCount > 0 ->
                            "$allManagedCount 项 · $pendingActiveCount 待更新"
                        allManagedCount > 0 && styleOrCornerDirty ->
                            "$allManagedCount 项 · 待重装"
                        allManagedCount > 0 -> "$allManagedCount 项"
                        hasGlobalShape -> "${installedCorner.title} · 全局形状"
                        else -> "初始状态"
                    }
                    val styleOptions = remember { IconPackStyle.entries.map { it.title } }
                    val selectedStyleIndex = IconPackStyle.entries.indexOf(state.packStyle).coerceAtLeast(0)
                    val cornerOptions = remember { IconPackCornerPreset.entries.map { it.title } }
                    val selectedCornerIndex = IconPackCornerPreset.entries.indexOf(state.packCornerPreset).coerceAtLeast(0)

                    PreferenceCategory(
                        title = "图标包",
                        titleIcon = {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable { showPackRefreshTipDialog = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = CouiInfoCircleIcon,
                                    contentDescription = "刷新缓存提示",
                                    tint = COUITheme.colorScheme.labelSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        CardListGroup {
                            item(key = "pack_style_dropdown") {
                                CouiRightSideDropdownPreference(
                                    items = styleOptions,
                                    selectedIndex = selectedStyleIndex,
                                    title = "图标风格",
                                    summary = state.packStyle.summary,
                                    enabled = isPackActionEnabled,
                                    onSelectedIndexChange = { idx ->
                                        val targetStyle = IconPackStyle.entries.getOrElse(idx) {
                                            IconPackStyle.DARK
                                        }
                                        val prev = state.packStyle
                                        vm.updatePackStyle(targetStyle)
                                        val needsReinstall = if (status.packages.isNotEmpty()) {
                                            status.packStyle != targetStyle
                                        } else {
                                            prev != targetStyle && state.packStagedByMode.forMode(targetStyle.targetMode).isNotEmpty()
                                        }
                                        if (needsReinstall) {
                                            pendingStyleOrCornerPromptLabel = targetStyle.title
                                        }
                                    },
                                )
                            }
                            item(key = "pack_corner_dropdown") {
                                CouiRightSideDropdownPreference(
                                    items = cornerOptions,
                                    selectedIndex = selectedCornerIndex,
                                    title = "图标圆角",
                                    summary = if (state.packCornerPreset == IconPackCornerPreset.ROUNDED_RECT) {
                                        "系统默认圆角矩形"
                                    } else {
                                        "统一裁剪为${state.packCornerPreset.title}"
                                    },
                                    enabled = isPackActionEnabled,
                                    onSelectedIndexChange = { idx ->
                                        val targetPreset = IconPackCornerPreset.entries.getOrElse(idx) {
                                            IconPackCornerPreset.ROUNDED_RECT
                                        }
                                        vm.updatePackCornerPreset(targetPreset)
                                        if (installedCorner != targetPreset) {
                                            pendingStyleOrCornerPromptLabel = targetPreset.title
                                        }
                                    },
                                )
                            }
                            item(key = "pack_adapted_manage") {
                                ArrowPreference(
                                    title = "已适配图标",
                                    endActions = { SummaryEndText(adaptedSummary) },
                                    onClick = { onNavigateSubPage(SettingsSubPage.PACK_STATUS) },
                                )
                            }
                            item(key = "pack_backup_restore") {
                                val backupSummary = if (state.folderBackups.isNotEmpty()) {
                                    "${state.folderBackups.size} 份备份"
                                } else {
                                    "图标包数据"
                                }
                                ArrowPreference(
                                    title = "备份与还原",
                                    endActions = { SummaryEndText(backupSummary) },
                                    onClick = { onNavigateSubPage(SettingsSubPage.BACKUP_RESTORE) },
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "group_backup") {
                    PreferenceCategory(
                        title = "模块与还原",
                        titleIcon = {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable { showModuleDiffDialog = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = CouiInfoCircleIcon,
                                    contentDescription = "直接写入与模块区别",
                                    tint = COUITheme.colorScheme.labelSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                    )
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        CardListGroup {
                            item {
                                val exportSummary = if (state.stagedByMode.allPackages.isNotEmpty()) {
                                    "待打包 ${state.stagedByMode.allPackages.size} 项"
                                } else {
                                    "保存至下载目录"
                                }
                                ArrowPreference(
                                    title = "导出图标模块",
                                    endActions = { SummaryEndText(exportSummary) },
                                    onClick = { vm.exportIconModule() },
                                )
                            }
                            item {
                                val backupSummary = if (state.folderBackups.isNotEmpty()) {
                                    "${state.folderBackups.size} 份备份"
                                } else {
                                    "图标文件夹"
                                }
                                ArrowPreference(
                                    title = "备份与还原",
                                    endActions = { SummaryEndText(backupSummary) },
                                    onClick = { onNavigateSubPage(SettingsSubPage.BACKUP_RESTORE) },
                                )
                            }
                            item {
                                ArrowPreference(
                                    title = "还原默认图标",
                                    endActions = { SummaryEndText("${state.uxRestorableAll.size} 项") },
                                    onClick = { onNavigateSubPage(SettingsSubPage.RESTORE) },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "group_params") {
                PreferenceCategory(title = "生成与重绘")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "主体比例与着色",
                                endActions = { SummaryEndText(safeSummary) },
                                onClick = { onNavigateSubPage(SettingsSubPage.SAFE_ZONE) },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "本地 AI 拓展",
                                endActions = { SummaryEndText(localAiSummary) },
                                onClick = { onNavigateSubPage(SettingsSubPage.LOCAL_AI) },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "云端 AI 服务",
                                endActions = { SummaryEndText(aiSummary) },
                                onClick = { onNavigateSubPage(SettingsSubPage.CLOUD_AI) },
                            )
                        }
                    }
                }
            }

            item(key = "group_status") {
                PreferenceCategory(title = "关于")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "关于",
                                endActions = { SummaryEndText(AppUpdateChecker.APP_VERSION_DISPLAY) },
                                onClick = { onNavigateSubPage(SettingsSubPage.ABOUT) },
                            )
                        }
                    }
                }
            }
        }

        OverlayDialog(
            show = showWorkModeInfoDialog,
            title = "模式说明",
            onDismissRequest = { showWorkModeInfoDialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "普通模式",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = "无需 Root，端侧本地构建并安装无桌面图标的独立伴生图标包，支持暗色图标、ART+ 图标、莫奈取色三种风格及全局圆角裁剪。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "ROOT 模式",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = "需 Root 权限（ColorOS 15–17），支持直写系统目录或导出模块（ColorOS 16 / 17 完整支持暗色、ART+、莫奈及大图标）。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    text = "知道了",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { showWorkModeInfoDialog = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                )
            }
        }

        val promptLabel = pendingStyleOrCornerPromptLabel
        OverlayDialog(
            show = promptLabel != null,
            title = "更新图标包",
            summary = promptLabel?.let { "已切换为「$it」，重装图标包后生效。" },
            onDismissRequest = { pendingStyleOrCornerPromptLabel = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "稍后更新",
                    onClick = { pendingStyleOrCornerPromptLabel = null },
                ),
                positive = DialogButtonBarAction(
                    text = "立即重装",
                    onClick = {
                        pendingStyleOrCornerPromptLabel = null
                        vm.buildAndInstallPack()
                    },
                ),
            )
        }

        OverlayDialog(
            show = showPackRefreshTipDialog,
            title = "刷新缓存提示",
            summary = "重装图标包后，若桌面未立即更新，可在系统「图标风格」中切至其他样式再切回。",
            onDismissRequest = { showPackRefreshTipDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "知道了",
                    onClick = { showPackRefreshTipDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = "前往图标风格",
                    onClick = {
                        showPackRefreshTipDialog = false
                        vm.openSystemIconStyleSettings()
                    },
                ),
            )
        }

        OverlayDialog(
            show = showModuleDiffDialog,
            title = "直接写入与刷模块的区别",
            onDismissRequest = { showModuleDiffDialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "直接写入（写入并刷新）",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = "直接写入系统图标目录并立即刷新桌面，适合单款或少量应用即时微调；系统大版本更新或重置主题时可能被还原，可配合「备份与还原」随时恢复。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "刷入模块（加入模块 → 打包导出）",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = "将多款应用合包为独立模块安装，支持开机自动校验补齐以防系统覆盖，停用或移除模块即可无损回滚，也便于多设备分享。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    text = "知道了",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { showModuleDiffDialog = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
fun SettingsSubPageContent(
    page: SettingsSubPage,
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onNavigateSubPage: (SettingsSubPage) -> Unit,
) {
    when (page) {
        SettingsSubPage.SAFE_ZONE -> SafeZoneSubPage(state = state, vm = vm, onBack = onBack)
        SettingsSubPage.LOCAL_AI -> LocalAiExtensionSubPage(state = state, vm = vm, onBack = onBack)
        SettingsSubPage.CLOUD_AI -> CloudAiServiceSubPage(
            state = state,
            vm = vm,
            onBack = onBack,
            onOpenPromptScopeList = { scope ->
                val targetPage = when (scope) {
                    PromptScope.GLOBAL -> SettingsSubPage.PROMPT_GLOBAL
                    PromptScope.DARK -> SettingsSubPage.PROMPT_DARK
                    PromptScope.ART_PLUS -> SettingsSubPage.PROMPT_ART_PLUS
                    PromptScope.MONET -> SettingsSubPage.PROMPT_MONET
                }
                onNavigateSubPage(targetPage)
            },
        )
        SettingsSubPage.PROMPT_GLOBAL -> PromptScopeListSubPage(
            scope = PromptScope.GLOBAL,
            state = state,
            onBack = onBack,
            onOpenEditor = { entryId, sc ->
                vm.openPromptEntryEditor(entryId, sc)
                onNavigateSubPage(SettingsSubPage.PROMPT_EDITOR)
            },
        )
        SettingsSubPage.PROMPT_DARK -> PromptScopeListSubPage(
            scope = PromptScope.DARK,
            state = state,
            onBack = onBack,
            onOpenEditor = { entryId, sc ->
                vm.openPromptEntryEditor(entryId, sc)
                onNavigateSubPage(SettingsSubPage.PROMPT_EDITOR)
            },
        )
        SettingsSubPage.PROMPT_ART_PLUS -> PromptScopeListSubPage(
            scope = PromptScope.ART_PLUS,
            state = state,
            onBack = onBack,
            onOpenEditor = { entryId, sc ->
                vm.openPromptEntryEditor(entryId, sc)
                onNavigateSubPage(SettingsSubPage.PROMPT_EDITOR)
            },
        )
        SettingsSubPage.PROMPT_MONET -> PromptScopeListSubPage(
            scope = PromptScope.MONET,
            state = state,
            onBack = onBack,
            onOpenEditor = { entryId, sc ->
                vm.openPromptEntryEditor(entryId, sc)
                onNavigateSubPage(SettingsSubPage.PROMPT_EDITOR)
            },
        )
        SettingsSubPage.PROMPT_EDITOR -> PromptEntryEditorSubPage(
            state = state,
            vm = vm,
            onBack = onBack,
        )
        SettingsSubPage.BACKUP_RESTORE -> BackupRestoreSubPage(state = state, vm = vm, onBack = onBack)
        SettingsSubPage.RESTORE -> RestoreIconsSubPage(state = state, vm = vm, onBack = onBack)
        SettingsSubPage.PACK_STATUS -> PackStatusSubPage(state = state, vm = vm, onBack = onBack)
        SettingsSubPage.ABOUT -> AboutSubPage(
            state = state,
            vm = vm,
            onBack = onBack,
            onNavigateSubPage = onNavigateSubPage,
        )
        SettingsSubPage.OPEN_SOURCE -> OpenSourceLicensesSubPage(onBack = onBack)
        SettingsSubPage.DIAGNOSTIC_LOG -> DiagnosticLogSubPage(
            state = state,
            vm = vm,
            onBack = onBack,
        )
    }
}

// ============================================================================
// Secondary Page 1: 图标主体比例与着色
// ============================================================================
@Composable
private fun SafeZoneSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    CouiPageScaffold(
        title = "主体比例与着色",
        onBack = onBack,
        actions = {
            IconButton(onClick = { vm.resetAllSafeRatios() }) {
                Icon(
                    imageVector = COUIIcons.Reset,
                    contentDescription = "恢复默认",
                    tint = COUITheme.colorScheme.labelPrimary,
                )
            }
        },
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "safe_dark") {
                PreferenceCategory(title = "暗色图标")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            SliderPreference(
                                title = "图标主体比例",
                                valueText = "${(state.styleConfig.darkSafeRatio * 100).roundToInt()}%",
                                value = state.styleConfig.darkSafeRatio,
                                valueRange = 0.50f..1.10f,
                                showKeyPoints = true,
                                keyPoints = SettingsRatioKeyPoints,
                                onValueChange = { vm.updateModeSafeRatio(IconTargetMode.DARK, it) },
                            )
                        }
                        item {
                            SwitchPreference(
                                title = "纯白前景自动映射品牌光场色",
                                checked = state.styleConfig.tintPureWhiteForegroundWithBrand,
                                onCheckedChange = { vm.updateBrandTintWhite(it) },
                            )
                        }
                    }
                }
            }

            item(key = "safe_art") {
                PreferenceCategory(title = "ART+ 图标")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            SliderPreference(
                                title = "图标主体比例",
                                valueText = "${(state.styleConfig.artSafeRatio * 100).roundToInt()}%",
                                value = state.styleConfig.artSafeRatio,
                                valueRange = 0.50f..1.10f,
                                showKeyPoints = true,
                                keyPoints = SettingsRatioKeyPoints,
                                onValueChange = { vm.updateModeSafeRatio(IconTargetMode.ART_PLUS, it) },
                            )
                        }
                    }
                }
            }

            item(key = "safe_monet") {
                PreferenceCategory(title = "莫奈图标")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            SliderPreference(
                                title = "图标主体比例",
                                valueText = "${(state.styleConfig.monetSafeRatio * 100).roundToInt()}%",
                                value = state.styleConfig.monetSafeRatio,
                                valueRange = 0.50f..1.10f,
                                showKeyPoints = true,
                                keyPoints = SettingsRatioKeyPoints,
                                onValueChange = { vm.updateModeSafeRatio(IconTargetMode.MONET, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// Secondary Page 2A: 本地 AI 拓展 (COUI Extension Download & Algorithmic vs Cloud Comparison)
// ============================================================================
@Composable
private fun LocalAiExtensionSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val ext = state.localAiStatus
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun formatMb(bytes: Long): String {
        return String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
    }

    CouiPageScaffold(
        title = "本地 AI 拓展",
        onBack = onBack,
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "local_ai_download_card") {
                PreferenceCategory(title = "拓展模型包")
                Card(
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "CLIPSeg 多语言视觉分割拓展",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = when {
                                        ext.isDownloading -> ext.statusText.ifBlank { "正在下载模型组件…" }
                                        ext.isReady -> "已安装就绪 · 占用 ${formatMb(ext.installedBytes)}"
                                        ext.downloadedBytes > 0L -> "已缓存 ${formatMb(ext.downloadedBytes)} / ${formatMb(ext.totalBytes)}，支持断点续传"
                                        else -> "未下载 · 完整拓展包约 ${formatMb(ext.totalBytes)}"
                                    },
                                    fontSize = 13.sp,
                                    color = if (ext.isReady) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }

                        if (ext.isDownloading || (!ext.isReady && ext.downloadedBytes > 0L)) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = ext.progress.coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${formatMb(ext.downloadedBytes)} / ${formatMb(ext.totalBytes)}",
                                        fontSize = 12.sp,
                                        color = COUITheme.colorScheme.labelTertiary,
                                    )
                                    Text(
                                        text = "${(ext.progress * 100).roundToInt()}%",
                                        fontSize = 12.sp,
                                        color = COUITheme.colorScheme.labelTertiary,
                                    )
                                }
                            }
                        }

                        ext.errorMessage?.let { err ->
                            Text(
                                text = err,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = COUITheme.colorScheme.error,
                            )
                        }

                        when {
                            ext.isDownloading -> {
                                TextButton(
                                    text = "暂停下载",
                                    onClick = { vm.cancelLocalAiDownload() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            ext.isReady -> {
                                TextButton(
                                    text = "删除拓展释放空间",
                                    onClick = { showDeleteConfirm = true },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            else -> {
                                TextButton(
                                    text = if (ext.downloadedBytes > 0L) "继续下载拓展" else "下载本地 AI 拓展",
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    onClick = { vm.startLocalAiDownload() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "local_vs_cloud_explanation") {
                PreferenceCategory(title = "本地 AI 与云端 AI 的区别")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item(key = "explain_local") {
                            BasicComponent(
                                title = "本地 AI",
                                summary = "基于端侧分割模型与几何色彩算法直接处理原图，非生成式绘图。纯离线无需 API Key，支持抠主体、去横幅角标、分层与换色，保留原图形轮廓但无法生成全新图案。",
                            )
                        }
                        item(key = "explain_cloud") {
                            BasicComponent(
                                title = "云端 AI",
                                summary = "调用自定义云端大模型重绘矢量 SVG 或生成位图。支持变换设计风格、补全残缺细节等创造性重绘，需配置 API Key 并消耗接口额度。",
                            )
                        }
                    }
                }
            }
        }

        OverlayDialog(
            show = showDeleteConfirm,
            title = "删除本地 AI 拓展",
            summary = "删除后将释放约 ${formatMb(ext.installedBytes)} 本地存储空间；后续需要使用本地 AI 重绘时可随时重新下载。",
            onDismissRequest = { showDeleteConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showDeleteConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "删除",
                    onClick = {
                        showDeleteConfirm = false
                        vm.deleteLocalAiExtension()
                    },
                ),
            )
        }
    }
}

private val CloudAiCategoryLabels = listOf("供应商", "模型", "提示词设置")

// ============================================================================
// Secondary Page 2B: 云端 AI 服务 (阅读 MD3 分类式：供应商 | 模型 | 提示词设置)
// ============================================================================
@Composable
private fun CloudAiServiceSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenPromptScopeList: (PromptScope) -> Unit,
) {
    val aiCfg = state.cloudAiConfig
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<AiProviderEntry?>(null) }
    var pendingDeleteProvider by remember { mutableStateOf<AiProviderEntry?>(null) }
    var manualAddModelProvider by remember { mutableStateOf<AiProviderEntry?>(null) }
    var manualModelDraft by remember { mutableStateOf("") }
    var showResetAllPromptsDialog by remember { mutableStateOf(false) }

    val activeProvider = remember(state.aiProviders, state.activeAiProviderId) {
        state.aiProviders.firstOrNull { it.id == state.activeAiProviderId }
    }
    val effortOptions = remember { AiReasoningEffort.entries.map { it.title } }
    val selectedEffortIndex = AiReasoningEffort.entries.indexOf(aiCfg.reasoningEffort).coerceAtLeast(0)

    CouiPageScaffold(
        title = "云端 AI 服务",
        onBack = onBack,
        actions = {
            if (selectedTab == 0) {
                IconButton(
                    onClick = {
                        editingProvider = null
                        showProviderSheet = true
                    },
                ) {
                    Icon(
                        imageVector = COUIIcons.Add,
                        contentDescription = "新建供应商",
                        tint = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        },
    ) { scope ->
        val scopeStatusMap = remember(state.promptEntries) {
            PromptScope.entries.associateWith { promptScope ->
                val items = state.promptEntries.filter { it.scope == promptScope }
                val customCount = items.count { !it.isBuiltIn }
                val modifiedBuiltIn = items.any { CloudAiRedrawEngine.isBuiltInPromptModified(it) }
                when {
                    customCount > 0 -> "共 ${items.size} 项 · 含 $customCount 项自定义"
                    modifiedBuiltIn -> "已修改"
                    else -> "默认"
                }
            }
        }

        CouiLazyPageList(scope = scope) {
            item(key = "cloud_ai_category_tabs") {
                SegmentButton(
                    items = CloudAiCategoryLabels,
                    selectedIndex = selectedTab,
                    onSelectedIndexChange = { selectedTab = it },
                    responsiveWidthEnabled = false,
                    textStyle = CouiCenteredSegmentTextStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp),
                )
            }

            when (selectedTab) {
                0 -> {
                    if (state.aiProviders.isEmpty()) {
                        item(key = "providers_empty_card") {
                            PreferenceCategory(title = "供应商管理")
                            Card(
                                insideMargin = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 16.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "暂未配置 AI 供应商",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = COUITheme.colorScheme.labelPrimary,
                                    )
                                    Text(
                                        text = "支持添加多个自定义 AI 接口供应商，随时在模型栏一键切换。",
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp,
                                        color = COUITheme.colorScheme.labelSecondary,
                                    )
                                    TextButton(
                                        text = "新建供应商",
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                        onClick = {
                                            editingProvider = null
                                            showProviderSheet = true
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "providers_configured_list") {
                            PreferenceCategory(title = "已配置供应商")
                            Card(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 14.dp),
                            ) {
                                CardListGroup {
                                    state.aiProviders.forEach { prov ->
                                        item(key = "prov_${prov.id}") {
                                            val cleanHost = prov.baseUrl
                                                .removePrefix("https://")
                                                .removePrefix("http://")
                                            val modelDesc = if (prov.models.isEmpty()) {
                                                "未保存模型"
                                            } else {
                                                "${prov.models.size} 个模型"
                                            }
                                            val isCurrent = prov.id == state.activeAiProviderId && prov.apiKey.isNotBlank()
                                            ArrowPreference(
                                                title = prov.name,
                                                summary = "$cleanHost · $modelDesc",
                                                endActions = {
                                                    when {
                                                        prov.apiKey.isBlank() -> Text(
                                                            text = "未填密钥",
                                                            fontSize = 13.sp,
                                                            color = COUITheme.colorScheme.error,
                                                        )
                                                        isCurrent -> Text(
                                                            text = "当前",
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = COUITheme.colorScheme.primary,
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    editingProvider = prov
                                                    showProviderSheet = true
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            TextButton(
                                text = "新建供应商",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = {
                                    editingProvider = null
                                    showProviderSheet = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 16.dp),
                            )
                        }
                    }
                }

                1 -> {
                    if (state.aiProviders.isEmpty()) {
                        item(key = "models_no_provider_card") {
                            PreferenceCategory(title = "供应商与模型")
                            Card(
                                insideMargin = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 16.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "尚未添加任何供应商，无法选择或获取模型。",
                                        fontSize = 13.5.sp,
                                        color = COUITheme.colorScheme.labelSecondary,
                                    )
                                    TextButton(
                                        text = "前往添加供应商",
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                        onClick = { selectedTab = 0 },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    } else {
                        val prov = activeProvider ?: state.aiProviders.first()
                        val selectedProvIdx = state.aiProviders.indexOfFirst { it.id == prov.id }.coerceAtLeast(0)

                        item(key = "models_provider_and_params") {
                            val providerNames = remember(state.aiProviders) { state.aiProviders.map { it.name } }
                            PreferenceCategory(title = "供应商与推理参数")
                            Card(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 16.dp),
                            ) {
                                CardListGroup {
                                    item(key = "active_provider_dropdown") {
                                        val cleanHost = prov.baseUrl
                                            .removePrefix("https://")
                                            .removePrefix("http://")
                                        CouiRightSideDropdownPreference(
                                            items = providerNames,
                                            selectedIndex = selectedProvIdx,
                                            title = "当前供应商",
                                            summary = cleanHost,
                                            enabled = state.busyMessage == null,
                                            onSelectedIndexChange = { idx ->
                                                state.aiProviders.getOrNull(idx)?.let { chosen ->
                                                    vm.selectActiveAiProvider(chosen.id)
                                                }
                                            },
                                        )
                                    }
                                    item(key = "reasoning_effort_dropdown") {
                                        CouiRightSideDropdownPreference(
                                            items = effortOptions,
                                            selectedIndex = selectedEffortIndex,
                                            title = "模型推理强度",
                                            summary = "控制思考型模型内部推理深度",
                                            enabled = state.busyMessage == null,
                                            onSelectedIndexChange = { idx ->
                                                val target = AiReasoningEffort.entries.getOrElse(idx) {
                                                    AiReasoningEffort.FOLLOW_MODEL
                                                }
                                                vm.updateAiReasoningEffort(target)
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "models_selected_provider_${prov.id}") {
                            val inlineModels = remember(prov.models, aiCfg.modelName) {
                                if (prov.models.size <= 10) {
                                    prov.models
                                } else {
                                    val pinned = if (prov.models.contains(aiCfg.modelName)) {
                                        listOf(aiCfg.modelName)
                                    } else {
                                        emptyList()
                                    }
                                    (pinned + prov.models).distinct().take(8)
                                }
                            }

                            PreferenceCategory(title = "${prov.name} · 可用模型")
                            Card(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 12.dp),
                            ) {
                                CardListGroup {
                                    if (prov.models.isEmpty()) {
                                        item(key = "empty_m_${prov.id}") {
                                            BasicComponent(
                                                title = "暂无已保存模型",
                                                summary = "点击下方「获取模型列表」或「手动添加模型」",
                                            )
                                        }
                                    } else {
                                        inlineModels.forEach { modelId ->
                                            item(key = "m_${prov.id}_$modelId") {
                                                val selected = aiCfg.modelName == modelId
                                                RadioButtonPreference(
                                                    title = modelId,
                                                    selected = selected,
                                                    endActions = {
                                                        IconButton(
                                                            onClick = { vm.removeModelFromProvider(prov.id, modelId) },
                                                        ) {
                                                            Icon(
                                                                imageVector = COUIIcons.Close,
                                                                contentDescription = "移除模型",
                                                                tint = COUITheme.colorScheme.labelTertiary,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                    },
                                                    onClick = { vm.selectActiveAiModel(prov.id, modelId) },
                                                )
                                            }
                                        }
                                        if (prov.models.size > inlineModels.size) {
                                            item(key = "more_m_${prov.id}") {
                                                ArrowPreference(
                                                    title = "查看与搜索全部模型",
                                                    endActions = { SummaryEndText("共 ${prov.models.size} 个") },
                                                    onClick = { vm.openModelPickerForProvider(prov.id) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TextButton(
                                    text = "获取模型列表",
                                    enabled = state.busyMessage == null,
                                    onClick = { vm.fetchModelsForProvider(prov.id, openPickerWhenLarge = true) },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = "手动添加模型",
                                    enabled = state.busyMessage == null,
                                    onClick = {
                                        manualModelDraft = ""
                                        manualAddModelProvider = prov
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                else -> {
                    item(key = "prompt_settings_global_top") {
                        PreferenceCategory(title = "全局提示词")
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 16.dp),
                        ) {
                            CardListGroup {
                                item(key = "prompt_scope_global") {
                                    ArrowPreference(
                                        title = "全局提示词",
                                        summary = "三种图标风格共用的官方原版规范、视口红线与快捷选项",
                                        endActions = { SummaryEndText(scopeStatusMap[PromptScope.GLOBAL].orEmpty()) },
                                        onClick = { onOpenPromptScopeList(PromptScope.GLOBAL) },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "prompt_settings_styles") {
                        PreferenceCategory(title = "图标样式提示词")
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 16.dp),
                        ) {
                            CardListGroup {
                                item(key = "prompt_scope_dark") {
                                    ArrowPreference(
                                        title = "暗色图标提示词",
                                        summary = "全透明前景、夜景品牌色迁移规范与快捷选项",
                                        endActions = { SummaryEndText(scopeStatusMap[PromptScope.DARK].orEmpty()) },
                                        onClick = { onOpenPromptScopeList(PromptScope.DARK) },
                                    )
                                }
                                item(key = "prompt_scope_art_plus") {
                                    ArrowPreference(
                                        title = "ART+ 图标提示词",
                                        summary = "满幅自然光微渐变底板、双层前景规范与快捷选项",
                                        endActions = { SummaryEndText(scopeStatusMap[PromptScope.ART_PLUS].orEmpty()) },
                                        onClick = { onOpenPromptScopeList(PromptScope.ART_PLUS) },
                                    )
                                }
                                item(key = "prompt_scope_monet") {
                                    ArrowPreference(
                                        title = "莫奈图标提示词",
                                        summary = "纯黑 Alpha 离散色阶、真透明镂空规范与快捷选项",
                                        endActions = { SummaryEndText(scopeStatusMap[PromptScope.MONET].orEmpty()) },
                                        onClick = { onOpenPromptScopeList(PromptScope.MONET) },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "prompt_settings_reset_all") {
                        PreferenceCategory(title = "重置")
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 16.dp),
                        ) {
                            CardListGroup {
                                item(key = "reset_all_prompts") {
                                    ArrowPreference(
                                        title = "全部恢复默认",
                                        summary = "恢复全局及暗色、ART+、莫奈提示词的官方默认预设并清除自定义项",
                                        enabled = state.hasCustomizedPrompts,
                                        onClick = { showResetAllPromptsDialog = true },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ProviderConfigBottomSheet(
            show = showProviderSheet,
            existing = editingProvider,
            isBusy = state.busyMessage != null,
            vm = vm,
            onDismiss = { showProviderSheet = false },
            onSave = { id, name, url, key, models ->
                vm.saveAiProvider(
                    existingId = id,
                    name = name,
                    baseUrl = url,
                    apiKey = key,
                    suggestedModels = models,
                )
                showProviderSheet = false
            },
            onRequestDelete = { prov ->
                showProviderSheet = false
                pendingDeleteProvider = prov
            },
        )

        ModelPickerBottomSheet(
            show = state.showModelPickerSheet,
            models = state.fetchedAiModels,
            selectedModel = if (state.modelPickerProviderId == state.activeAiProviderId) aiCfg.modelName else "",
            onSelectModel = { chosen ->
                val targetProvId = state.modelPickerProviderId.ifBlank { state.activeAiProviderId }
                if (targetProvId.isNotBlank()) {
                    vm.selectActiveAiModel(targetProvId, chosen)
                }
                vm.dismissModelPickerSheet()
            },
            onDismiss = { vm.dismissModelPickerSheet() },
        )

        val addTargetProv = manualAddModelProvider
        OverlayDialog(
            show = addTargetProv != null,
            title = addTargetProv?.let { "为「${it.name}」添加模型" },
            onDismissRequest = { manualAddModelProvider = null },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                InputView(
                    value = manualModelDraft,
                    onValueChange = { manualModelDraft = it },
                    title = "模型 ID",
                    label = "输入自定义模型名称",
                    showClearButton = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { manualAddModelProvider = null },
                ),
                positive = DialogButtonBarAction(
                    text = "添加并选用",
                    onClick = {
                        val prov = addTargetProv
                        val modelStr = manualModelDraft.trim()
                        manualAddModelProvider = null
                        if (prov != null && modelStr.isNotEmpty()) {
                            vm.addModelToProvider(prov.id, modelStr, selectAsActive = true)
                        }
                    },
                ),
            )
        }

        val delProv = pendingDeleteProvider
        OverlayDialog(
            show = delProv != null,
            title = "删除供应商",
            summary = delProv?.let { "确定删除供应商「${it.name}」及其保存的 ${it.models.size} 个模型配置吗？" },
            onDismissRequest = { pendingDeleteProvider = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { pendingDeleteProvider = null },
                ),
                positive = DialogButtonBarAction(
                    text = "删除",
                    onClick = {
                        val id = delProv?.id
                        pendingDeleteProvider = null
                        if (id != null) {
                            vm.deleteAiProvider(id)
                        }
                    },
                ),
            )
        }

        OverlayDialog(
            show = showResetAllPromptsDialog,
            title = "全部恢复默认",
            summary = "确定将暗色、ART+、莫奈及全局分组下的所有提示词恢复为官方默认预设，并清除自定义添加的提示词吗？",
            onDismissRequest = { showResetAllPromptsDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showResetAllPromptsDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = "恢复默认",
                    onClick = {
                        showResetAllPromptsDialog = false
                        vm.resetAllStylePrompts()
                    },
                ),
            )
        }
    }
}

@Composable
private fun ProviderConfigBottomSheet(
    show: Boolean,
    existing: AiProviderEntry?,
    isBusy: Boolean,
    vm: MainViewModel,
    onDismiss: () -> Unit,
    onSave: (existingId: String?, name: String, baseUrl: String, apiKey: String, models: List<String>) -> Unit,
    onRequestDelete: (AiProviderEntry) -> Unit,
) {
    var nameDraft by remember(show, existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var urlDraft by remember(show, existing?.id) { mutableStateOf(existing?.baseUrl.orEmpty()) }
    var keyDraft by remember(show, existing?.id) { mutableStateOf(existing?.apiKey.orEmpty()) }
    var modelsDraft by remember(show, existing?.id) { mutableStateOf(existing?.models.orEmpty()) }

    CouiPredictiveBottomSheet(
        show = show,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        title = if (existing == null) "新建供应商" else "编辑供应商",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            KeyboardAutoLiftBox {
                InputView(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    title = "供应商名称",
                    label = "自定义名称（留空按网址自动生成）",
                    showClearButton = true,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                )
            }

            KeyboardAutoLiftBox {
                InputView(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    title = "基础 URL",
                    label = "填写域名或完整接口网址",
                    showClearButton = true,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                )
            }

            KeyboardAutoLiftBox {
                CouiMaskedInputView(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    title = "API Key",
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp),
                )
            }

            if (modelsDraft.isNotEmpty()) {
                Text(
                    text = "已关联模型：${modelsDraft.take(3).joinToString("、")}${if (modelsDraft.size > 3) " 等 ${modelsDraft.size} 个" else ""}",
                    fontSize = 12.5.sp,
                    color = COUITheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 10.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "获取模型列表",
                    enabled = !isBusy,
                    onClick = {
                        vm.fetchModelsForDraftProvider(urlDraft, keyDraft) { fetched ->
                            modelsDraft = fetched
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "测试连接",
                    enabled = !isBusy,
                    onClick = {
                        vm.testProviderConnection(
                            baseUrl = urlDraft,
                            apiKey = keyDraft,
                            preferredModel = modelsDraft.firstOrNull().orEmpty(),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            TextButton(
                text = "保存供应商",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                enabled = !isBusy,
                onClick = {
                    onSave(existing?.id, nameDraft, urlDraft, keyDraft, modelsDraft)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = if (existing != null) 10.dp else 20.dp),
            )

            if (existing != null) {
                TextButton(
                    text = "删除供应商",
                    enabled = !isBusy,
                    onClick = { onRequestDelete(existing) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 20.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelPickerBottomSheet(
    show: Boolean,
    models: List<String>,
    selectedModel: String,
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filterQuery by remember(show) { mutableStateOf("") }
    val filtered = remember(models, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) models else models.filter { it.contains(q, ignoreCase = true) }
    }

    CouiPredictiveBottomSheet(
        show = show,
        backgroundColor = BottomSheetDefaults.backgroundColor(),
        title = "选择模型（${models.size}）",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            if (models.size > 6) {
                InputView(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    title = "筛选模型",
                    label = "输入关键字搜索模型…",
                    showClearButton = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .padding(bottom = 20.dp),
            ) {
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "无匹配模型",
                            fontSize = 14.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        itemsIndexed(
                            items = filtered,
                            key = { _, m -> m },
                            contentType = { _, _ -> "model_row" },
                        ) { _, modelId ->
                            RadioButtonPreference(
                                title = modelId,
                                selected = modelId == selectedModel,
                                onClick = { onSelectModel(modelId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeyboardAutoLiftBox(
    content: @Composable () -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var hasFocus by remember { mutableStateOf(false) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(hasFocus, imeBottomPx) {
        if (hasFocus && imeBottomPx > 0 && boxSize.height > 0) {
            val padPx = with(density) { 28.dp.toPx() }
            requester.bringIntoView(
                Rect(
                    left = 0f,
                    top = -padPx * 0.5f,
                    right = boxSize.width.toFloat(),
                    bottom = boxSize.height.toFloat() + padPx,
                ),
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { boxSize = it }
            .bringIntoViewRequester(requester)
            .onFocusChanged { state -> hasFocus = state.hasFocus },
    ) {
        content()
    }
}

// ============================================================================
// Secondary Page 3A: 分组提示词列表二级页 (全局 / 暗色 / ART+ / 莫奈)
// ============================================================================
@Composable
private fun PromptScopeListSubPage(
    scope: PromptScope,
    state: UiState,
    onBack: () -> Unit,
    onOpenEditor: (entryId: String?, scope: PromptScope) -> Unit,
) {
    val builtInEntries = remember(state.promptEntries, scope) {
        state.promptEntries.filter { it.scope == scope && it.isBuiltIn }
    }
    val customEntries = remember(state.promptEntries, scope) {
        state.promptEntries.filter { it.scope == scope && !it.isBuiltIn }
    }

    CouiPageScaffold(
        title = scope.groupTitle,
        onBack = onBack,
        actions = {
            IconButton(onClick = { onOpenEditor(null, scope) }) {
                Icon(
                    imageVector = COUIIcons.Add,
                    contentDescription = "添加自定义提示词",
                    tint = COUITheme.colorScheme.labelPrimary,
                )
            }
        },
    ) { pageScope ->
        CouiLazyPageList(scope = pageScope) {
            if (builtInEntries.isNotEmpty()) {
                item(key = "builtin_prompts_${scope.name}") {
                    PreferenceCategory(title = "预设提示词")
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        CardListGroup {
                            builtInEntries.forEach { entry ->
                                item(key = "builtin_${entry.id}") {
                                    val isModified = CloudAiRedrawEngine.isBuiltInPromptModified(entry)
                                    val previewLine = remember(entry.content) {
                                        entry.content.lineSequence()
                                            .map { it.trim().trimStart('#', '-', '*', ' ') }
                                            .firstOrNull { it.isNotEmpty() }
                                            ?.take(44)
                                            .orEmpty()
                                    }
                                    ArrowPreference(
                                        title = entry.title,
                                        summary = previewLine.ifEmpty { null },
                                        endActions = { SummaryEndText(entry.statusSummary(isModified)) },
                                        onClick = { onOpenEditor(entry.id, scope) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (customEntries.isNotEmpty()) {
                item(key = "custom_prompts_${scope.name}") {
                    PreferenceCategory(title = "自定义提示词")
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        CardListGroup {
                            customEntries.forEach { entry ->
                                item(key = "custom_${entry.id}") {
                                    val previewLine = remember(entry.content) {
                                        entry.content.lineSequence()
                                            .map { it.trim().trimStart('#', '-', '*', ' ') }
                                            .firstOrNull { it.isNotEmpty() }
                                            ?.take(44)
                                            .orEmpty()
                                    }
                                    ArrowPreference(
                                        title = entry.title,
                                        summary = previewLine.ifEmpty { null },
                                        endActions = { SummaryEndText(entry.statusSummary(false)) },
                                        onClick = { onOpenEditor(entry.id, scope) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// Secondary Page 3B: 提示词详情编辑 / 添加自定义提示词页
// ============================================================================
@Composable
private fun PromptEntryEditorSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val target = state.editingPromptTarget
    val scope = target?.scope ?: PromptScope.GLOBAL
    val existing: CloudPromptEntry? = remember(target, state.promptEntries) {
        target?.entryId?.let { id -> state.promptEntries.firstOrNull { it.id == id } }
    }
    val editorKey = "${scope.name}_${existing?.id ?: "new"}"

    val initialAlwaysActive = existing?.alwaysActive ?: (scope == PromptScope.GLOBAL)
    val initialShowQuickChip = if (initialAlwaysActive) {
        false
    } else {
        existing?.showAsQuickChip ?: (scope != PromptScope.GLOBAL)
    }

    var titleDraft by remember(editorKey) { mutableStateOf(existing?.title.orEmpty()) }
    var contentDraft by remember(editorKey) { mutableStateOf(existing?.content.orEmpty()) }
    var alwaysActiveDraft by remember(editorKey) { mutableStateOf(initialAlwaysActive) }
    var showQuickChipDraft by remember(editorKey) { mutableStateOf(initialShowQuickChip) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    val topTitle = if (existing == null) {
        "添加自定义提示词"
    } else {
        existing.title
    }

    Scaffold(
        containerColor = COUITheme.colorScheme.backgroundWithCard,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SmallTopAppBar(
                title = topTitle,
                color = COUITheme.colorScheme.backgroundWithCard,
                navigationIcon = { CouiBackButton(onClick = onBack) },
                actions = {
                    if (existing?.isBuiltIn == true) {
                        IconButton(onClick = { showResetConfirm = true }) {
                            Icon(
                                imageVector = COUIIcons.Reset,
                                contentDescription = "恢复默认",
                                tint = COUITheme.colorScheme.labelPrimary,
                            )
                        }
                    } else if (existing != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                imageVector = COUIIcons.Delete,
                                contentDescription = "删除提示词",
                                tint = COUITheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
        ) {
            InputView(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                title = "提示词名称",
                label = "例如：联网搜索官方图标 / 设计规范",
                showClearButton = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 8.dp),
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
            ) {
                CardListGroup {
                    item(key = "switch_always_active") {
                        SwitchPreference(
                            title = "默认常驻生效",
                            summary = if (scope == PromptScope.GLOBAL) {
                                "在暗色、ART+、莫奈三种风格重绘时始终作为系统规则自动生效"
                            } else {
                                "在重绘「${scope.title}」时始终作为系统规则自动生效"
                            },
                            checked = alwaysActiveDraft,
                            onCheckedChange = { checked ->
                                alwaysActiveDraft = checked
                                if (checked) showQuickChipDraft = false
                            },
                        )
                    }
                    item(key = "switch_quick_chip") {
                        SwitchPreference(
                            title = "显示为快捷选项",
                            summary = "在云端 AI 对话页面显示为可一键点击发送的快捷气泡（可用 {app} {pkg} {style}）",
                            checked = showQuickChipDraft,
                            onCheckedChange = { checked ->
                                showQuickChipDraft = checked
                                if (checked) alwaysActiveDraft = false
                            },
                        )
                    }
                }
            }

            Card(
                insideMargin = PaddingValues(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (contentDraft.isEmpty()) {
                        Text(
                            text = "输入提示词内容…（作为快捷选项时支持 {app} 应用名、{pkg} 包名、{style} 当前风格、{ratio_hint} 尺寸说明占位符）",
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = COUITheme.colorScheme.labelTertiary,
                        )
                    }
                    BasicTextField(
                        value = contentDraft,
                        onValueChange = { contentDraft = it },
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = COUITheme.colorScheme.labelPrimary,
                        ),
                        cursorBrush = SolidColor(COUITheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState),
                    )
                }
            }

            TextButton(
                text = "保存提示词",
                enabled = contentDraft.isNotBlank(),
                onClick = {
                    vm.savePromptEntry(
                        existingId = existing?.id,
                        scope = scope,
                        title = titleDraft.trim().ifEmpty { existing?.title ?: "自定义提示词" },
                        content = contentDraft,
                        alwaysActive = alwaysActiveDraft,
                        showAsQuickChip = showQuickChipDraft,
                    )
                    onBack()
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 14.dp),
            )
        }

        OverlayDialog(
            show = showResetConfirm,
            title = "恢复默认提示词",
            summary = "确定将「${existing?.title.orEmpty()}」的内容与开关恢复为官方默认设置吗？",
            onDismissRequest = { showResetConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showResetConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "恢复默认",
                    onClick = {
                        showResetConfirm = false
                        val id = existing?.id ?: return@DialogButtonBarAction
                        vm.resetBuiltInPromptEntry(id)
                        CloudAiRedrawEngine.defaultPromptEntries().firstOrNull { it.id == id }?.let { def ->
                            titleDraft = def.title
                            contentDraft = def.content
                            alwaysActiveDraft = def.alwaysActive
                            showQuickChipDraft = def.showAsQuickChip
                        }
                    },
                ),
            )
        }

        OverlayDialog(
            show = showDeleteConfirm,
            title = "删除自定义提示词",
            summary = "确定删除「${existing?.title.orEmpty()}」吗？此操作不可撤销。",
            onDismissRequest = { showDeleteConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showDeleteConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "删除",
                    onClick = {
                        showDeleteConfirm = false
                        val id = existing?.id ?: return@DialogButtonBarAction
                        vm.deleteCustomPromptEntry(id)
                        onBack()
                    },
                ),
            )
        }
    }
}

// ============================================================================
// Secondary Page 4: 备份与还原（支持普通模式与 ROOT 模式双向互导）
// ============================================================================
@Composable
private fun BackupRestoreSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val isNormalMode = state.workMode == WorkMode.NORMAL
    var pendingSameModeItem by remember { mutableStateOf<FolderBackupItem?>(null) }

    val pickBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            vm.requestImportExternalBackupUri(uri)
        }
    }

    val canCreateBackup = if (isNormalMode) {
        state.packStagedByMode.allPackages.isNotEmpty() || state.installedPackStatus.packages.isNotEmpty()
    } else {
        state.hasAnyRootIconsToBackup
    }

    CouiPageScaffold(
        title = "备份与还原",
        onBack = onBack,
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "backup_actions") {
                PreferenceCategory(title = if (isNormalMode) "图标包数据操作" else "系统图标目录操作")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = if (isNormalMode) "生成图标包备份" else "备份当前图标目录",
                                summary = if (isNormalMode) {
                                    "打包已暂存与已生效的图标包数据，同步保存至下载目录"
                                } else {
                                    "打包系统已生效扩展图标，同步保存至下载目录"
                                },
                                enabled = canCreateBackup,
                                onClick = { vm.createBackup() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "从外部文件导入备份",
                                summary = if (isNormalMode) {
                                    "选择备份包导入至伴生图标包并重新构建安装"
                                } else {
                                    "选择备份包或图标模块写入系统目录并刷新桌面"
                                },
                                onClick = {
                                    pickBackupLauncher.launch(
                                        arrayOf("application/zip", "application/octet-stream", "*/*"),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            item(key = "backup_records") {
                PreferenceCategory(title = "本地备份记录")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    if (state.folderBackups.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 22.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "暂无本地备份记录",
                                fontSize = 14.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    } else {
                        CardListGroup {
                            state.folderBackups.forEach { bk ->
                                item(key = bk.fileName) {
                                    val actionHint = if (isNormalMode) "点击导入至图标包" else "点击还原至系统目录"
                                    BasicComponent(
                                        title = bk.displayTime,
                                        summary = "${bk.sourceMode.title}备份 · 共 ${bk.appCount} 款应用 · $actionHint",
                                        endActions = {
                                            IconButton(onClick = { vm.deleteLocalFolderBackup(bk.fileName) }) {
                                                Icon(
                                                    imageVector = COUIIcons.Close,
                                                    contentDescription = "删除备份",
                                                    tint = COUITheme.colorScheme.labelTertiary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        },
                                        onClick = {
                                            if (bk.sourceMode != state.workMode) {
                                                vm.requestImportLocalBackup(bk)
                                            } else {
                                                pendingSameModeItem = bk
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val sameModeBk = pendingSameModeItem
        OverlayDialog(
            show = sameModeBk != null,
            title = if (isNormalMode) "导入图标包备份" else "还原至系统目录",
            summary = sameModeBk?.let {
                if (isNormalMode) {
                    "确定将备份（${it.displayTime}，共 ${it.appCount} 款应用）导入至伴生图标包并构建更新吗？"
                } else {
                    "确定将备份（${it.displayTime}，共 ${it.appCount} 款应用）写入系统图标目录并刷新桌面吗？"
                }
            },
            onDismissRequest = { pendingSameModeItem = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { pendingSameModeItem = null },
                ),
                positive = DialogButtonBarAction(
                    text = if (isNormalMode) "导入" else "还原",
                    onClick = {
                        val target = sameModeBk
                        pendingSameModeItem = null
                        if (target != null) {
                            vm.requestImportLocalBackup(target)
                        }
                    },
                ),
            )
        }

        val crossPending = state.pendingCrossModeBackupImport
        OverlayDialog(
            show = crossPending != null,
            title = "跨模式导入提醒",
            summary = crossPending?.let { p ->
                val srcName = if (p.sourceMode == WorkMode.NORMAL) "普通模式" else "ROOT 模式"
                val destExplain = if (isNormalMode) {
                    "导入后将按当前普通模式转换为图标包数据并构建更新。"
                } else {
                    "导入后将按当前 ROOT 模式转换为系统扩展图标写入目录并刷新桌面。"
                }
                "这是${srcName}下的备份文件（共 ${p.appCount} 款应用），是否确定要导入？$destExplain"
            },
            onDismissRequest = { vm.dismissCrossModeBackupImport() },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { vm.dismissCrossModeBackupImport() },
                ),
                positive = DialogButtonBarAction(
                    text = "确定导入",
                    onClick = { vm.confirmCrossModeBackupImport() },
                ),
            )
        }
    }
}

// ============================================================================
// Secondary Page 5.5: 已适配图标（合并管理已生效与待更新图标 & 一键恢复重装初始状态）
// ============================================================================
@Composable
private fun PackStatusSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val status = state.installedPackStatus
    val staged = state.packStagedByMode
    val activeStyleMode = state.packStyle.targetMode
    val appByPkg = remember(state.apps) {
        state.apps.associateBy { it.packageName }
    }
    val allManagedSet = remember(status.packages, staged.allPackages) {
        status.packages + staged.allPackages
    }
    val pendingActiveSet = state.packPendingByMode.forMode(activeStyleMode)
    val sortedManagedPkgs = remember(allManagedSet, appByPkg) {
        allManagedSet.sortedWith(
            compareBy({ appByPkg[it]?.label ?: it }, { it }),
        )
    }

    var selecting by remember { mutableStateOf(false) }
    var selectedPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingSingleDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showDiscardPendingConfirm by remember { mutableStateOf(false) }
    var showResetInitialConfirm by remember { mutableStateOf(false) }
    val multiSelectDismiss = rememberPredictiveDismissState()

    LaunchedEffect(selecting) {
        if (selecting) {
            multiSelectDismiss.reset()
        }
    }

    PredictiveDismissHandler(
        state = multiSelectDismiss,
        enabled = selecting,
        onDismiss = {
            selecting = false
            selectedPkgs = emptySet()
        },
    )

    LaunchedEffect(sortedManagedPkgs) {
        selectedPkgs = selectedPkgs.intersect(sortedManagedPkgs.toSet())
        if (sortedManagedPkgs.isEmpty()) {
            selecting = false
        }
    }

    fun modesDescFor(pkg: String): String {
        val hasArt = status.artPlusPackages.contains(pkg) || staged.artPlus.contains(pkg)
        val hasDark = status.darkPackages.contains(pkg) || staged.dark.contains(pkg)
        val hasMonet = status.monetPackages.contains(pkg) || staged.monet.contains(pkg)
        val parts = buildList {
            if (hasArt) add("ART+")
            if (hasDark) add("暗色")
            if (hasMonet) add("莫奈")
        }
        return if (parts.isEmpty()) "已适配" else parts.joinToString(" · ")
    }

    val batchNeedsReinstall = remember(selectedPkgs, status.packages) {
        (selectedPkgs intersect status.packages).isNotEmpty()
    }

    CouiPageScaffold(
        title = if (selecting) "已选择 ${selectedPkgs.size} 项" else "已适配图标",
        topBarStyle = if (selecting) CouiTopBarStyle.Small else CouiTopBarStyle.Large,
        onBack = if (selecting) null else onBack,
        navigationIconSlot = if (selecting) {
            {
                IconButton(
                    onClick = {
                        selecting = false
                        selectedPkgs = emptySet()
                    },
                ) {
                    Icon(
                        imageVector = COUIIcons.Close,
                        contentDescription = "取消多选",
                        tint = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        } else {
            null
        },
        actions = {
            if (sortedManagedPkgs.isNotEmpty()) {
                if (selecting) {
                    val allSelected = selectedPkgs.size == sortedManagedPkgs.size
                    IconButton(
                        onClick = {
                            selectedPkgs = if (allSelected) emptySet() else sortedManagedPkgs.toSet()
                        },
                    ) {
                        Icon(
                            imageVector = COUIIcons.SelectAll,
                            contentDescription = "全选",
                            tint = if (allSelected) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelPrimary,
                        )
                    }
                } else {
                    IconButton(onClick = { selecting = true }) {
                        Icon(
                            imageVector = COUIIcons.SelectAll,
                            contentDescription = "多选管理",
                            tint = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                }
            }
        },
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
                    FloatingEditToolbarItem(
                        onClick = {
                            selecting = false
                            selectedPkgs = emptySet()
                        },
                        icon = COUIIcons.Close,
                        label = "取消",
                        enabled = true,
                    )
                    FloatingEditToolbarItem(
                        onClick = {
                            if (selectedPkgs.isNotEmpty()) {
                                if (batchNeedsReinstall) {
                                    showBatchDeleteConfirm = true
                                } else {
                                    val toRemove = selectedPkgs
                                    selecting = false
                                    selectedPkgs = emptySet()
                                    vm.removeManagedPackApps(toRemove)
                                }
                            }
                        },
                        icon = COUIIcons.Reset,
                        label = if (batchNeedsReinstall) "删除并重装" else "直接移除",
                        enabled = selectedPkgs.isNotEmpty(),
                    )
                }
            }
        },
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            if (!selecting) {
                item(key = "pack_status_overview") {
                    PreferenceCategory(title = "当前状态与全局操作")
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        CardListGroup {
                            item(key = "pack_current_style") {
                                val cornerLabel = (status.cornerPreset ?: IconPackCornerPreset.ROUNDED_RECT).title
                                val styleDesc = when {
                                    status.packages.isEmpty() && status.cornerPreset == null -> "初始状态"
                                    else -> "${status.packStyle.title} · $cornerLabel"
                                }
                                BasicComponent(
                                    title = "当前生效配置",
                                    endActions = { SummaryEndText(styleDesc) },
                                )
                            }
                            val installedCornerInPage = status.cornerPreset ?: IconPackCornerPreset.ROUNDED_RECT
                            val hasUninstalledChanges = pendingActiveSet.isNotEmpty() ||
                                installedCornerInPage != state.packCornerPreset ||
                                (status.packages.isNotEmpty() && status.packStyle != state.packStyle)
                            if (hasUninstalledChanges) {
                                item(key = "pack_apply_pending_now") {
                                    BasicComponent(
                                        title = "立即更新重装图标包",
                                        summary = "将当前待更新图标与样式圆角变更一并构建重装",
                                        titleColor = BasicComponentDefaults.titleColor(
                                            color = COUITheme.colorScheme.primary,
                                        ),
                                        enabled = state.busyMessage == null,
                                        onClick = { vm.buildAndInstallPack() },
                                    )
                                }
                            }
                            if (pendingActiveSet.isNotEmpty()) {
                                item(key = "pack_discard_pending") {
                                    BasicComponent(
                                        title = "撤销未重装的待更新项",
                                        summary = "仅移除当前「${state.packStyle.title}」下尚未写入安装包的 ${pendingActiveSet.size} 项图标，不影响已生效图标",
                                        onClick = { showDiscardPendingConfirm = true },
                                    )
                                }
                            }
                            item(key = "pack_reset_initial") {
                                BasicComponent(
                                    title = "恢复为初始状态",
                                    summary = "清空全部适配图标与圆角设置，并卸载伴生图标包恢复初始状态",
                                    titleColor = BasicComponentDefaults.titleColor(
                                        color = COUITheme.colorScheme.error,
                                    ),
                                    onClick = { showResetInitialConfirm = true },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "pack_adapted_header") {
                val headerLabel = if (pendingActiveSet.isNotEmpty()) {
                    "全部适配图标（${sortedManagedPkgs.size} 项 · 含 ${pendingActiveSet.size} 项待更新）"
                } else {
                    "全部适配图标（${sortedManagedPkgs.size} 项）"
                }
                PreferenceCategory(title = headerLabel)
            }

            if (sortedManagedPkgs.isEmpty()) {
                item(key = "pack_adapted_empty") {
                    Card(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 22.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "当前暂无已适配图标",
                                fontSize = 14.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = sortedManagedPkgs,
                    key = { _, pkg -> "pack_managed_$pkg" },
                    contentType = { _, pkg -> if (appByPkg.containsKey(pkg)) "app_row" else "uninstalled_row" },
                ) { index, pkg ->
                    val entry = appByPkg[pkg]
                    val isInstalledInApk = status.packages.contains(pkg)
                    val isPendingActive = pendingActiveSet.contains(pkg)
                    val rowTag = when {
                        isPendingActive -> "待更新"
                        !isInstalledInApk -> "仅暂存"
                        else -> null
                    }
                    val requestRemoveSingle = {
                        if (!isInstalledInApk) {
                            vm.removeManagedPackApps(setOf(pkg))
                        } else {
                            pendingSingleDelete = pkg to (entry?.label ?: pkg)
                        }
                    }
                    if (entry != null) {
                        CouiGroupedAppRow(
                            app = entry,
                            index = index,
                            totalCount = sortedManagedPkgs.size,
                            vm = vm,
                            selecting = selecting,
                            checked = selectedPkgs.contains(pkg),
                            customSummary = modesDescFor(pkg),
                            trailingTag = rowTag,
                            onRemoveClick = if (!selecting) {
                                { requestRemoveSingle() }
                            } else {
                                null
                            },
                            onClick = {
                                if (selecting) {
                                    selectedPkgs = if (selectedPkgs.contains(pkg)) {
                                        selectedPkgs - pkg
                                    } else {
                                        selectedPkgs + pkg
                                    }
                                } else {
                                    requestRemoveSingle()
                                }
                            },
                            onLongClick = {
                                selecting = true
                                selectedPkgs = selectedPkgs + pkg
                            },
                        )
                    } else {
                        Card(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 8.dp),
                        ) {
                            BasicComponent(
                                title = pkg,
                                summary = buildString {
                                    append(modesDescFor(pkg))
                                    if (rowTag != null) append(" · $rowTag")
                                    append(" · 应用未安装")
                                },
                                endActions = {
                                    if (!selecting) {
                                        IconButton(onClick = requestRemoveSingle) {
                                            Icon(
                                                imageVector = COUIIcons.Close,
                                                contentDescription = "删除",
                                                tint = COUITheme.colorScheme.labelTertiary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    if (selecting) {
                                        selectedPkgs = if (selectedPkgs.contains(pkg)) {
                                            selectedPkgs - pkg
                                        } else {
                                            selectedPkgs + pkg
                                        }
                                    } else {
                                        requestRemoveSingle()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        val singleTarget = pendingSingleDelete
        OverlayDialog(
            show = singleTarget != null,
            title = singleTarget?.let { "删除「${it.second}」" },
            summary = singleTarget?.let { "确定从图标包中删除「${it.second}」的适配图标并重新安装生效吗？" },
            onDismissRequest = { pendingSingleDelete = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { pendingSingleDelete = null },
                ),
                positive = DialogButtonBarAction(
                    text = "删除并重装",
                    onClick = {
                        val pkg = singleTarget?.first
                        pendingSingleDelete = null
                        if (pkg != null) {
                            vm.removeManagedPackApps(setOf(pkg))
                        }
                    },
                ),
            )
        }

        OverlayDialog(
            show = showBatchDeleteConfirm,
            title = "删除所选适配图标",
            summary = "确定从图标包中删除选中的 ${selectedPkgs.size} 款适配图标并重新安装生效吗？",
            onDismissRequest = { showBatchDeleteConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showBatchDeleteConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "删除并重装",
                    onClick = {
                        val toRemove = selectedPkgs
                        showBatchDeleteConfirm = false
                        selecting = false
                        selectedPkgs = emptySet()
                        vm.removeManagedPackApps(toRemove)
                    },
                ),
            )
        }

        OverlayDialog(
            show = showDiscardPendingConfirm,
            title = "撤销待更新图标",
            summary = "确定移除当前「${state.packStyle.title}」下尚未重装生效的 ${pendingActiveSet.size} 项图标吗？已安装生效的图标不会受影响。",
            onDismissRequest = { showDiscardPendingConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showDiscardPendingConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "撤销",
                    onClick = {
                        showDiscardPendingConfirm = false
                        vm.discardPendingPackApps()
                    },
                ),
            )
        }

        OverlayDialog(
            show = showResetInitialConfirm,
            title = "恢复为初始状态",
            summary = "确定清空全部已暂存与已适配的图标及圆角设置，并卸载已安装的伴生图标包恢复初始状态吗？",
            onDismissRequest = { showResetInitialConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showResetInitialConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "恢复初始",
                    onClick = {
                        showResetInitialConfirm = false
                        selecting = false
                        selectedPkgs = emptySet()
                        vm.resetInstalledPackToInitialState()
                    },
                ),
            )
        }
    }
}

// ============================================================================
// Secondary Page 6: 还原默认图标
// ============================================================================
@Composable
private fun RestoreIconsSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    var confirmDialog by remember { mutableStateOf<Pair<Boolean, IconTargetMode?>?>(null) }

    CouiPageScaffold(
        title = "还原默认图标",
        onBack = onBack,
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "restore_by_type") {
                PreferenceCategory(title = "按类型还原")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "暗色图标",
                                enabled = state.uxRestorableDark.isNotEmpty(),
                                endActions = { SummaryEndText("${state.uxRestorableDark.size} 项") },
                                onClick = { confirmDialog = true to IconTargetMode.DARK },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "ART+ 图标",
                                enabled = state.uxRestorableArt.isNotEmpty(),
                                endActions = { SummaryEndText("${state.uxRestorableArt.size} 项") },
                                onClick = { confirmDialog = true to IconTargetMode.ART_PLUS },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "莫奈图标",
                                enabled = state.uxRestorableMonet.isNotEmpty(),
                                endActions = { SummaryEndText("${state.uxRestorableMonet.size} 项") },
                                onClick = { confirmDialog = true to IconTargetMode.MONET },
                            )
                        }
                    }
                }
            }

            item(key = "restore_all") {
                PreferenceCategory(title = "全局操作")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            BasicComponent(
                                title = "还原全部已适配图标",
                                titleColor = BasicComponentDefaults.titleColor(
                                    color = COUITheme.colorScheme.error,
                                ),
                                enabled = state.uxRestorableAll.isNotEmpty(),
                                endActions = { SummaryEndText("${state.uxRestorableAll.size} 项") },
                                onClick = { confirmDialog = true to null },
                            )
                        }
                    }
                }
            }
        }

        val targetPair = confirmDialog
        OverlayDialog(
            show = targetPair != null,
            title = "还原${targetPair?.second?.title ?: "全部图标"}",
            summary = if (targetPair?.second == null) {
                "将清除所有非系统官方生成的扩展图标，并将被修改过的系统官方图标恢复为默认原版。"
            } else {
                "将清除所有非系统官方的${targetPair.second!!.title}，并将被修改过的官方${targetPair.second!!.title}恢复为默认原版。"
            },
            onDismissRequest = { confirmDialog = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { confirmDialog = null },
                ),
                positive = DialogButtonBarAction(
                    text = "还原",
                    onClick = {
                        val mode = targetPair?.second
                        confirmDialog = null
                        vm.restoreByMode(mode)
                    },
                ),
            )
        }
    }
}

// ============================================================================
// Secondary Page 7: 关于与检查更新
// ============================================================================
@Composable
private fun AboutSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onNavigateSubPage: (SettingsSubPage) -> Unit,
) {
    val context = LocalContext.current
    val isDarkTheme = COUITheme.colorScheme.isDark
    val iconShapes = rememberSystemIconShapes()
    val appIconBitmap by produceState<ImageBitmap?>(initialValue = null, context, isDarkTheme) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                CompanionIconPackBuilder.renderSelfAppIconBitmap(
                    context = context,
                    nightMode = isDarkTheme,
                    sizePx = 240,
                ).asImageBitmap()
            }.getOrNull()
        }
    }
    val diagErrorCount by produceState(initialValue = 0, context) {
        value = withContext(Dispatchers.IO) {
            AppDiagnosticLogger.countErrorAndCrashLines(AppDiagnosticLogger.readRawLogs(context))
        }
    }

    CouiPageScaffold(
        title = "关于",
        onBack = onBack,
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "about_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(iconShapes.icon1x1)
                            .background(COUITheme.colorScheme.card),
                        contentAlignment = Alignment.Center,
                    ) {
                        appIconBitmap?.let { iconBmp ->
                            Image(
                                bitmap = iconBmp,
                                contentDescription = "应用图标",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "ColorOS 图标工坊",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = COUITheme.colorScheme.labelPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "版本：${AppUpdateChecker.APP_VERSION_DISPLAY}",
                        fontSize = 13.5.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )
                }
            }

            item(key = "about_sponsor_and_github") {
                val openGitHub = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateChecker.GITHUB_REPO_URL)),
                        )
                    }
                    Unit
                }
                val openAfdian = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateChecker.AFDIAN_SPONSOR_URL)),
                        )
                    }
                    Unit
                }
                val afdianAccent = if (isDarkTheme) Color(0xFFB392F8) else Color(0xFF946CE6)
                val afdianBadgeBg = Color(0xFF946CE6).copy(alpha = if (isDarkTheme) 0.22f else 0.12f)

                PreferenceCategory(title = "开源与赞助")
                Card(
                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    Text(
                        text = "免费开源，纯粹无广。如果它让你的桌面更顺眼，欢迎点亮一颗 Star，或在爱发电请作者喝杯咖啡，支持后续图标适配与细节打磨。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = COUITheme.colorScheme.labelSecondary,
                    )

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(iconShapes.icon1x1)
                                    .background(COUITheme.colorScheme.secondaryContainer)
                                    .clickable(onClick = openGitHub),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_github),
                                    contentDescription = "GitHub",
                                    colorFilter = ColorFilter.tint(COUITheme.colorScheme.labelPrimary),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "GitHub",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            TextButton(
                                text = "开源仓库",
                                onClick = openGitHub,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(iconShapes.icon1x1)
                                    .background(afdianBadgeBg)
                                    .clickable(onClick = openAfdian),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_afdian),
                                    contentDescription = "爱发电",
                                    colorFilter = ColorFilter.tint(afdianAccent),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "爱发电",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            TextButton(
                                text = "赞助支持",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = openAfdian,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            item(key = "about_feedback_and_logs") {
                PreferenceCategory(title = "问题反馈与诊断")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "问题反馈",
                                summary = "前往 GitHub 提交 Issue，自动附带机型与脱敏异常摘要",
                                onClick = { vm.openGitHubFeedback() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "诊断日志",
                                summary = "查看、复制、分享或导出本地脱敏运行记录",
                                endActions = {
                                    SummaryEndText(
                                        if (diagErrorCount > 0) "${diagErrorCount} 条异常" else "查看",
                                    )
                                },
                                onClick = { onNavigateSubPage(SettingsSubPage.DIAGNOSTIC_LOG) },
                            )
                        }
                    }
                }
            }

            item(key = "about_update_group") {
                PreferenceCategory(title = "版本与许可")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "检查更新",
                                enabled = !state.isCheckingUpdate,
                                endActions = {
                                    SummaryEndText(
                                        if (state.isCheckingUpdate) "正在检查…" else AppUpdateChecker.APP_VERSION_DISPLAY,
                                    )
                                },
                                onClick = { vm.checkForAppUpdate(manual = true) },
                            )
                        }
                        item {
                            SwitchPreference(
                                title = "启动时自动检查更新",
                                checked = state.autoCheckUpdate,
                                onCheckedChange = { vm.updateAutoCheckUpdate(it) },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "开源协议",
                                summary = "项目开源许可与第三方组件声明",
                                onClick = { onNavigateSubPage(SettingsSubPage.OPEN_SOURCE) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class OpenSourceEntry(
    val name: String,
    val license: String,
    val author: String,
    val url: String,
    val details: String,
)

private val OpenSourceDependencies = listOf(
    OpenSourceEntry(
        name = "compose-coui-ui (COUI KMP)",
        license = "Apache-2.0",
        author = "suqi8",
        url = "https://github.com/suqi8/compose-coui-ui",
        details = "面向 Compose Multiplatform 的 ColorOS 设计系统组件库，涵盖导航栈、超椭圆、材质模糊与偏好设置。",
    ),
    OpenSourceEntry(
        name = "AndroidX Jetpack & Compose",
        license = "Apache-2.0",
        author = "Google / Android Open Source Project",
        url = "https://developer.android.com/jetpack",
        details = "Android 官方现代声明式 UI 框架与 Activity、Lifecycle、NavigationEvent 基础库。",
    ),
    OpenSourceEntry(
        name = "Kotlin & Kotlinx Coroutines",
        license = "Apache-2.0",
        author = "JetBrains",
        url = "https://github.com/JetBrains/kotlin",
        details = "Kotlin 标准库与结构化并发协程运行时。",
    ),
    OpenSourceEntry(
        name = "ONNX Runtime",
        license = "MIT",
        author = "Microsoft",
        url = "https://github.com/microsoft/onnxruntime",
        details = "端侧高性能跨平台神经网络推理引擎，用于应用图标显著主体分割。",
    ),
    OpenSourceEntry(
        name = "U²-Net (U²-Netp)",
        license = "Apache-2.0",
        author = "Xuebin Qin et al.",
        url = "https://github.com/xuebinqin/U-2-Net",
        details = "轻量级嵌套 U 型显著性目标检测网络模型结构与预训练权重。",
    ),
    OpenSourceEntry(
        name = "CLIPSeg Multilingual RD64 ONNX",
        license = "Apache-2.0",
        author = "Timo Lüddecke, Alexander Ecker & Pankaj Garg (Northlight)",
        url = "https://huggingface.co/northlight-ai/clipseg-multilingual-rd64-onnx",
        details = "按需下载的多语言文本条件图像分割量化 ONNX 拓展模型，用于本地 AI 语义抠图与角标剥离。",
    ),
    OpenSourceEntry(
        name = "OkHttp",
        license = "Apache-2.0",
        author = "Square, Inc.",
        url = "https://github.com/square/okhttp",
        details = "高效可靠的现代 HTTP / HTTP/2 网络客户端，用于云端多模态 AI 图标重绘通信。",
    ),
    OpenSourceEntry(
        name = "AndroidSVG",
        license = "Apache-2.0",
        author = "Paul LeBeau",
        url = "https://github.com/BigBadaboom/androidsvg",
        details = "原生 Android SVG 矢量图形解析与 Canvas 渲染引擎，用于云端 AI 矢量图标光栅化。",
    ),
    OpenSourceEntry(
        name = "apksig (Android APK Signer)",
        license = "Apache-2.0",
        author = "Google / Android Open Source Project",
        url = "https://android.googlesource.com/platform/tools/apksig",
        details = "Android 官方 APK Signature Scheme v1 / v2 / v3 签名库，用于普通模式设备端自签名构建图标包。",
    ),
)

private const val APP_MIT_LICENSE_TEXT = """MIT License

Copyright (c) 2026 zopulus

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT."""

// ============================================================================
// Secondary Page 8: 开源协议
// ============================================================================
@Composable
private fun OpenSourceLicensesSubPage(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var selectedEntry by remember { mutableStateOf<OpenSourceEntry?>(null) }
    var showProjectLicenseDialog by remember { mutableStateOf(false) }

    CouiPageScaffold(
        title = "开源协议",
        onBack = onBack,
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "oss_project_license") {
                PreferenceCategory(title = "本项目许可")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "ColorOS 图标工坊",
                                summary = "Copyright © 2026 zopulus · 查看完整许可文本",
                                endActions = { SummaryEndText("MIT") },
                                onClick = { showProjectLicenseDialog = true },
                            )
                        }
                    }
                }
            }

            item(key = "oss_third_party") {
                PreferenceCategory(title = "第三方开源组件")
                Card(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    CardListGroup {
                        OpenSourceDependencies.forEach { dep ->
                            item {
                                ArrowPreference(
                                    title = dep.name,
                                    summary = "${dep.author} · ${dep.url.removePrefix("https://")}",
                                    endActions = { SummaryEndText(dep.license) },
                                    onClick = { selectedEntry = dep },
                                )
                            }
                        }
                    }
                }
            }
        }

        OverlayDialog(
            show = showProjectLicenseDialog,
            title = "MIT 开源许可协议",
            onDismissRequest = { showProjectLicenseDialog = false },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp)
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = APP_MIT_LICENSE_TEXT,
                    fontSize = 12.5.sp,
                    lineHeight = 18.5.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "关闭",
                    onClick = { showProjectLicenseDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = "项目主页",
                    onClick = {
                        showProjectLicenseDialog = false
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateChecker.GITHUB_REPO_URL)),
                            )
                        }
                    },
                ),
            )
        }

        val activeDep = selectedEntry
        OverlayDialog(
            show = activeDep != null,
            title = activeDep?.name,
            onDismissRequest = { selectedEntry = null },
        ) {
            val dep = activeDep ?: return@OverlayDialog
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "开源协议：${dep.license}  ·  作者：${dep.author}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = COUITheme.colorScheme.primary,
                )
                Text(
                    text = dep.details,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = COUITheme.colorScheme.labelSecondary,
                )
            }
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "关闭",
                    onClick = { selectedEntry = null },
                ),
                positive = DialogButtonBarAction(
                    text = "访问仓库",
                    onClick = {
                        val url = dep.url
                        selectedEntry = null
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                ),
            )
        }
    }
}

@Composable
private fun CouiRightSideDropdownPreference(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    onSelectedIndexChange: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val dropdownColors = DropdownDefaults.dropdownColors()
    val selectedText = items.getOrElse(selectedIndex) { items.firstOrNull().orEmpty() }
    val valueColor = if (enabled) {
        COUITheme.colorScheme.labelSecondary
    } else {
        COUITheme.colorScheme.labelSecondary.copy(alpha = 0.38f)
    }
    val arrowColor = if (enabled) {
        COUITheme.colorScheme.labelTertiary
    } else {
        COUITheme.colorScheme.labelTertiary.copy(alpha = 0.38f)
    }

    BasicComponent(
        title = title,
        summary = summary,
        enabled = enabled,
        onClick = null,
        endActions = {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled) { expanded = !expanded }
                    .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selectedText,
                    fontSize = 14.sp,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 4.dp),
                )
                DropdownArrowEndAction(actionColor = arrowColor)
                OverlayListPopup(
                    show = expanded,
                    alignment = PopupPositionProvider.Align.End,
                    onDismissRequest = { expanded = false },
                ) {
                    ListPopupColumn {
                        items.forEachIndexed { idx, text ->
                            DropdownImpl(
                                text = text,
                                optionSize = items.size,
                                isSelected = idx == selectedIndex,
                                index = idx,
                                dropdownColors = dropdownColors,
                                enabled = enabled,
                                onSelectedIndexChange = { chosenIdx ->
                                    expanded = false
                                    onSelectedIndexChange(chosenIdx)
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun CouiMaskedInputView(
    value: String,
    onValueChange: (String) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = InputViewDefaults.inputViewColors()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleBackground(
                color = colors.cardColor,
                cornerRadius = InputViewDefaults.CornerRadius,
            )
            .padding(horizontal = InputViewDefaults.ContentPadding),
    ) {
        Box(
            modifier = Modifier
                .padding(
                    top = InputViewDefaults.TitlePaddingTop,
                    bottom = InputViewDefaults.TitlePaddingBottom,
                )
                .defaultMinSize(minHeight = InputViewDefaults.TitleMinHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = title,
                style = InputViewDefaults.titleTextStyle(),
                color = colors.titleColor,
            )
        }
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = InputViewDefaults.FieldPaddingBottomWithTitle),
            backgroundMode = TextFieldMode.None,
            insideMargin = DpSize(0.dp, 0.dp),
            colors = InputViewDefaults.textFieldColors(),
            label = "",
            useLabelAsPlaceholder = true,
            justShowFocusLine = false,
            showClearButton = true,
            showPasswordToggle = true,
            initialPasswordVisible = false,
            textStyle = InputViewDefaults.textStyle(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
            singleLine = true,
            maxLines = 1,
        )
    }
}

@Composable
internal fun SummaryEndText(text: String) {
    Text(
        text = text,
        fontSize = 13.5.sp,
        color = COUITheme.colorScheme.labelSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private data class ParsedDiagLogEntry(
    val id: Int,
    val headerLine: String,
    val stackTrace: String,
    val level: String,
)

private data class DiagReportSnapshot(
    val envHeader: String = "",
    val rawLogs: String = "",
    val fullReport: String = "",
    val entriesNewestFirst: List<ParsedDiagLogEntry> = emptyList(),
)

private fun parseDiagEntriesNewestFirst(rawLogs: String): List<ParsedDiagLogEntry> {
    if (rawLogs.isBlank()) return emptyList()
    val grouped = ArrayList<ParsedDiagLogEntry>()
    var currentHeader: String? = null
    val stackBuilder = StringBuilder()

    fun flushCurrent() {
        val hdr = currentHeader ?: return
        val lvl = when {
            hdr.contains(" [CRASH] ") -> "CRASH"
            hdr.contains(" [ERROR] ") -> "ERROR"
            hdr.contains(" [WARN] ") -> "WARN"
            else -> "INFO"
        }
        grouped.add(
            ParsedDiagLogEntry(
                id = grouped.size,
                headerLine = hdr,
                stackTrace = stackBuilder.toString().trimEnd(),
                level = lvl,
            ),
        )
        currentHeader = null
        stackBuilder.setLength(0)
    }

    for (line in rawLogs.lineSequence()) {
        if (line.isBlank()) continue
        if (line.startsWith("  ") && currentHeader != null) {
            stackBuilder.appendLine(line.trim())
        } else {
            flushCurrent()
            currentHeader = line
        }
    }
    flushCurrent()
    grouped.reverse()
    return grouped
}

@Composable
private fun DiagnosticLogSubPage(
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDarkTheme = COUITheme.colorScheme.isDark
    var refreshNonce by remember { mutableIntStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val snapshot by produceState(
        initialValue = DiagReportSnapshot(),
        context,
        state.workMode,
        state.hasRoot,
        state.installedPackStatus,
        refreshNonce,
    ) {
        value = withContext(Dispatchers.IO) {
            val raw = AppDiagnosticLogger.readRawLogs(context)
            val header = AppDiagnosticLogger.buildEnvironmentHeader(
                context = context,
                workMode = state.workMode,
                hasRoot = state.hasRoot,
                packStatus = state.installedPackStatus,
            )
            val report = AppDiagnosticLogger.buildFullReport(
                context = context,
                workMode = state.workMode,
                hasRoot = state.hasRoot,
                packStatus = state.installedPackStatus,
                rawLogs = raw,
            )
            DiagReportSnapshot(
                envHeader = header,
                rawLogs = raw,
                fullReport = report,
                entriesNewestFirst = parseDiagEntriesNewestFirst(raw),
            )
        }
    }

    val maxDisplayedEntries = 150
    val displayedEntries = remember(snapshot.entriesNewestFirst) {
        snapshot.entriesNewestFirst.take(maxDisplayedEntries)
    }

    CouiPageScaffold(
        title = "诊断日志",
        onBack = onBack,
        actions = {
            if (snapshot.rawLogs.isNotBlank()) {
                IconButton(onClick = { showClearConfirm = true }) {
                    Icon(
                        imageVector = COUIIcons.Delete,
                        contentDescription = "清空日志",
                        tint = COUITheme.colorScheme.labelPrimary,
                    )
                }
            }
        },
    ) { scope ->
        CouiLazyPageList(scope = scope) {
            item(key = "diag_env_and_export") {
                PreferenceCategory(title = "环境摘要与导出")
                Card(
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "日志仅保存在设备本地（上限 256 KB 自动滚动覆盖），不主动联网上传，且已自动脱敏所有 API Key 与令牌。提交 Issue 时可复制或导出附件帮助快速定位问题。",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )

                        if (snapshot.envHeader.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(COUITheme.colorScheme.secondaryContainer)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = snapshot.envHeader,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 17.sp,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = "复制全部",
                                enabled = snapshot.fullReport.isNotBlank(),
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(
                                        ClipData.newPlainText("CosIcons Diagnostic Log", snapshot.fullReport),
                                    )
                                    vm.notifyToast("已复制完整诊断报告至剪贴板")
                                },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = "分享文件",
                                enabled = snapshot.fullReport.isNotBlank(),
                                onClick = { vm.shareDiagnosticLog(snapshot.fullReport) },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = "保存至下载",
                                enabled = snapshot.fullReport.isNotBlank(),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { vm.exportDiagnosticLogToDownloads(snapshot.fullReport) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            item(key = "diag_records_header") {
                val total = snapshot.entriesNewestFirst.size
                val headerText = if (total == 0) {
                    "运行与异常记录"
                } else {
                    "运行与异常记录（最新在前，共 $total 条）"
                }
                PreferenceCategory(title = headerText)
            }

            if (displayedEntries.isEmpty()) {
                item(key = "diag_records_empty") {
                    Card(
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "当前暂无运行或异常日志记录",
                                fontSize = 13.5.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = displayedEntries,
                    key = { _, entry -> "diag_entry_${entry.id}" },
                    contentType = { _, _ -> "diag_row" },
                ) { idx, entry ->
                    val headerColor = when (entry.level) {
                        "CRASH", "ERROR" -> if (isDarkTheme) Color(0xFFFF6B6B) else Color(0xFFD32F2F)
                        "WARN" -> if (isDarkTheme) Color(0xFFFFB74D) else Color(0xFFE65100)
                        else -> COUITheme.colorScheme.labelPrimary
                    }
                    Card(
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = if (idx == displayedEntries.lastIndex) 16.dp else 8.dp)
                            .clickable {
                                val fullEntry = if (entry.stackTrace.isBlank()) {
                                    entry.headerLine
                                } else {
                                    "${entry.headerLine}\n${entry.stackTrace}"
                                }
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("CosIcons Log Entry", fullEntry))
                                vm.notifyToast("已复制该条日志记录")
                            },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = entry.headerLine,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 17.5.sp,
                                fontWeight = if (entry.level == "INFO") FontWeight.Normal else FontWeight.Medium,
                                color = headerColor,
                            )
                            if (entry.stackTrace.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(COUITheme.colorScheme.secondaryContainer)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = entry.stackTrace,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 15.5.sp,
                                        color = COUITheme.colorScheme.labelSecondary,
                                        maxLines = 18,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (snapshot.entriesNewestFirst.size > maxDisplayedEntries) {
                    item(key = "diag_records_trunc_note") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(bottom = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "界面仅展示最近 $maxDisplayedEntries 条，点击上方复制/分享/保存可导出完整日志",
                                fontSize = 12.sp,
                                color = COUITheme.colorScheme.labelTertiary,
                            )
                        }
                    }
                }
            }
        }

        OverlayDialog(
            show = showClearConfirm,
            title = "清空诊断日志",
            summary = "确定要清除本地保存的所有历史运行与异常日志吗？",
            onDismissRequest = { showClearConfirm = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showClearConfirm = false },
                ),
                positive = DialogButtonBarAction(
                    text = "清空",
                    onClick = {
                        showClearConfirm = false
                        coroutineScope.launch(Dispatchers.IO) {
                            AppDiagnosticLogger.clearLogs(context)
                            withContext(Dispatchers.Main) {
                                refreshNonce++
                                vm.notifyToast("已清空本地诊断日志")
                            }
                        }
                    },
                ),
            )
        }
    }
}
