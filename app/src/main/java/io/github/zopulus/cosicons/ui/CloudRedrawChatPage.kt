package io.github.zopulus.cosicons.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.suqi8.coui.kmp.anim.couiSpring
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.ChipTabRow
import io.github.suqi8.coui.kmp.basic.DropdownImpl
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.ListPopupColumn
import io.github.suqi8.coui.kmp.basic.PopupPositionProvider
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.ToolbarTextButton
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Add
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Copy
import io.github.suqi8.coui.kmp.icon.extended.Delete
import io.github.suqi8.coui.kmp.icon.extended.File
import io.github.suqi8.coui.kmp.icon.extended.Send
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.icon.extended.Tune
import io.github.suqi8.coui.kmp.icon.extended.Undo
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.overlay.OverlayListPopup
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.zopulus.cosicons.CloudChatMessage
import io.github.zopulus.cosicons.CloudChatSession
import io.github.zopulus.cosicons.CloudModeDraft
import io.github.zopulus.cosicons.MainViewModel
import io.github.zopulus.cosicons.UiState
import io.github.zopulus.cosicons.core.AiRedrawBackend
import io.github.zopulus.cosicons.core.CloudChatAttachment
import io.github.zopulus.cosicons.core.CloudPromptEntry
import io.github.zopulus.cosicons.core.CustomTileSlot
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.LocalAiExtensionState
import io.github.zopulus.cosicons.core.PromptScope
import io.github.zopulus.cosicons.core.WorkMode
import kotlin.math.roundToInt

private val ChatModeItems = listOf("暗色", "\u200AART+", "莫奈")
private val ChatBackendTabs = listOf("本地 AI", "云端 AI")
private val ChatRatioKeyPoints = listOf(0.72f)
private val AttachPopupItems = listOf("上传图片", "上传文件")
private val RootApplyPopupItems = listOf("加入模块", "写入并刷新")
private val NormalApplyPopupItems = listOf("加入图标包", "写入图标包")

private data class QuickPromptItem(
    val label: String,
    val buildPrompt: (appLabel: String, pkg: String, modeTitle: String) -> String,
)

private val LocalDarkQuickPrompts = listOf(
    QuickPromptItem("剥离底部横幅与角标") { _, _, _ -> "去掉底部横幅和右下角角标" },
    QuickPromptItem("纯白高对比前景") { _, _, _ -> "转为纯白前景并光学居中" },
    QuickPromptItem("仅保留上方文字") { _, _, _ -> "只保留上方文字并居中" },
    QuickPromptItem("保留品牌原色") { _, _, _ -> "保留原始颜色并去掉外框" },
    QuickPromptItem("主体适度放大") { _, _, _ -> "保留核心主体并放大一点" },
)

private val LocalArtQuickPrompts = listOf(
    QuickPromptItem("剥离牛皮癣与角标") { _, _, _ -> "剥离底部促销横幅与右下角角标" },
    QuickPromptItem("纯白主体深色底板") { _, _, _ -> "转为纯白主体并搭配深色底板" },
    QuickPromptItem("柔和浅色底板") { _, _, _ -> "切换为浅色底板并居中" },
    QuickPromptItem("仅保留上方文字") { _, _, _ -> "只保留上方文字并居中" },
    QuickPromptItem("主体贴底边对齐") { _, _, _ -> "剥离横幅并将主体贴底对齐" },
)

private val LocalMonetQuickPrompts = listOf(
    QuickPromptItem("双层离散透明度") { _, _, _ -> "双层离散透明度并剥离角标" },
    QuickPromptItem("三阶离散层次") { _, _, _ -> "三阶离散透明度并保留层次" },
    QuickPromptItem("单层高对比剪影") { _, _, _ -> "提炼单层纯剪影轮廓" },
    QuickPromptItem("内部细节镂空反色") { _, _, _ -> "内部细节镂空反色处理" },
    QuickPromptItem("加粗细线条") { _, _, _ -> "加粗轮廓线条并适度放大" },
)

private fun quickPromptsForMode(
    mode: IconTargetMode,
    backend: AiRedrawBackend,
    promptEntries: List<CloudPromptEntry>,
    includeLargeTiles: Boolean = false,
): List<QuickPromptItem> {
    if (backend == AiRedrawBackend.LOCAL) {
        return when (mode) {
            IconTargetMode.DARK -> LocalDarkQuickPrompts
            IconTargetMode.ART_PLUS -> LocalArtQuickPrompts
            IconTargetMode.MONET -> LocalMonetQuickPrompts
        }
    }

    val targetScope = PromptScope.fromMode(mode)
    return buildList {
        for (entry in promptEntries) {
            if (entry.scope == targetScope && entry.showAsQuickChip && entry.content.isNotBlank()) {
                add(
                    QuickPromptItem(entry.title) { app, pkg, mTitle ->
                        entry.resolveQuickPrompt(app, pkg, mTitle, includeLargeTiles)
                    },
                )
            }
        }
        for (entry in promptEntries) {
            if (entry.scope == PromptScope.GLOBAL && entry.showAsQuickChip && entry.content.isNotBlank()) {
                add(
                    QuickPromptItem(entry.title) { app, pkg, mTitle ->
                        entry.resolveQuickPrompt(app, pkg, mTitle, includeLargeTiles)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudRedrawChatPage(
    session: CloudChatSession,
    state: UiState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenLocalAiSettings: () -> Unit,
    onOpenCloudAiSettings: () -> Unit,
) {
    var inputText by rememberSaveable(session.app.packageName) { mutableStateOf("") }
    val mode = session.targetMode
    val backend = state.aiRedrawBackend
    var showScaleSlider by rememberSaveable(session.app.packageName, backend, mode) { mutableStateOf(false) }
    var showAttachPopup by remember(session.app.packageName, backend, mode) { mutableStateOf(false) }
    var showApplyPopup by remember(session.app.packageName, backend, mode) { mutableStateOf(false) }
    var showClearHistoryDialog by remember(session.app.packageName, backend, mode) { mutableStateOf(false) }
    var pendingRevertMsg by remember(session.app.packageName, backend, mode) { mutableStateOf<CloudChatMessage?>(null) }
    val focusManager = LocalFocusManager.current
    val chatListState = rememberLazyListState()
    val liveCloudRatioState = vm.cloudLiveRatio.collectAsState()
    val activeDraft = session.draftFor(backend, mode)
    val slotSending = session.isSendingSlot(backend, mode)
    val slotError = session.errorFor(backend, mode)
    val isLocalBackend = backend == AiRedrawBackend.LOCAL
    val localReady = state.localAiStatus.isReady
    val isCloudConfigured = state.cloudAiConfig.apiKey.isNotBlank()
    val isNormalMode = state.workMode == WorkMode.NORMAL
    val applyPopupItems = if (isNormalMode) NormalApplyPopupItems else RootApplyPopupItems
    val visibleMessages = remember(session.messages, backend, mode) {
        session.messages.filter { it.backend == backend && it.mode == mode }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) vm.addCloudAttachment(uri)
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.addCloudAttachment(uri)
    }

    LaunchedEffect(session.pendingInputRestore?.first) {
        val restore = session.pendingInputRestore ?: return@LaunchedEffect
        inputText = restore.second
        vm.consumeCloudInputRestore()
    }

    val hasSlotError = slotError != null
    LaunchedEffect(visibleMessages.size, slotSending, hasSlotError, mode, backend) {
        val total = visibleMessages.size + (if (slotSending) 1 else 0) + (if (hasSlotError) 1 else 0)
        if (total > 0) {
            chatListState.animateScrollToItem(total - 1)
        }
    }

    fun submitCurrentMessage() {
        if (slotSending) return
        if (isLocalBackend) {
            if (!localReady) {
                onOpenLocalAiSettings()
                return
            }
        } else if (!isCloudConfigured) {
            onOpenCloudAiSettings()
            return
        }
        val toSend = inputText
        inputText = ""
        focusManager.clearFocus()
        vm.sendCloudChatMessage(toSend)
    }

    Scaffold(
        containerColor = COUITheme.colorScheme.backgroundWithCard,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SmallTopAppBar(
                title = session.app.label,
                color = COUITheme.colorScheme.backgroundWithCard,
                navigationIcon = { CouiBackButton(onClick = onBack) },
                actions = {
                    val hasAnyHistory = session.messages.isNotEmpty() || session.slotDrafts.isNotEmpty() || session.slotErrors.isNotEmpty()
                    if (hasAnyHistory && !session.isApplying && !session.isRestoringHistory) {
                        IconButton(onClick = { showClearHistoryDialog = true }) {
                            Icon(
                                imageVector = COUIIcons.Delete,
                                contentDescription = "清除记录",
                                tint = COUITheme.colorScheme.labelPrimary,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (isLocalBackend) onOpenLocalAiSettings() else onOpenCloudAiSettings()
                        },
                    ) {
                        Icon(
                            imageVector = COUIIcons.Tune,
                            contentDescription = if (isLocalBackend) "本地 AI 拓展设置" else "自定义 API 设置",
                            tint = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                    // Fixed label "应用" so TopAppBar capsule width never jumps
                    Box {
                        ToolbarTextButton(
                            text = "应用",
                            enabled = activeDraft != null && !session.isApplying && !slotSending,
                            onClick = { showApplyPopup = true },
                        )
                        OverlayListPopup(
                            show = showApplyPopup,
                            alignment = PopupPositionProvider.Align.BottomEnd,
                            onDismissRequest = { showApplyPopup = false },
                        ) {
                            ListPopupColumn {
                                applyPopupItems.forEachIndexed { idx, title ->
                                    DropdownImpl(
                                        text = title,
                                        optionSize = applyPopupItems.size,
                                        isSelected = false,
                                        index = idx,
                                        onSelectedIndexChange = { chosen ->
                                            showApplyPopup = false
                                            when (chosen) {
                                                0 -> if (isNormalMode) vm.stageCloudChatToPack() else vm.stageCloudChatCurrentMode()
                                                1 -> if (isNormalMode) vm.applyCloudChatToPackAndInstall() else vm.applyCloudChatCurrentMode()
                                            }
                                        },
                                    )
                                }
                            }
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 16.dp)
                    .padding(bottom = 4.dp),
            ) {
                ChipTabRow(
                    tabs = ChatBackendTabs,
                    selectedTabIndex = if (isLocalBackend) 0 else 1,
                    onTabSelected = { idx ->
                        vm.setAiRedrawBackend(if (idx == 0) AiRedrawBackend.LOCAL else AiRedrawBackend.CLOUD)
                    },
                    modifier = Modifier.weight(1f),
                )

                val canTuneScale = activeDraft != null
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(COUITheme.colorScheme.containerSolid)
                        .clickable(enabled = canTuneScale) {
                            showScaleSlider = !showScaleSlider
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = COUIIcons.Settings,
                        contentDescription = "调整图标主体大小",
                        tint = when {
                            !canTuneScale -> COUITheme.colorScheme.labelTertiary.copy(alpha = 0.45f)
                            showScaleSlider -> COUITheme.colorScheme.primary
                            else -> COUITheme.colorScheme.labelSecondary
                        },
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // 1. Pinned Top Card: Fixed dimensions (zero deformation when opening IME keyboard)
            Card(
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 6.dp),
            ) {
                SegmentButton(
                    items = ChatModeItems,
                    selectedIndex = mode.ordinal,
                    onSelectedIndexChange = { idx ->
                        vm.switchCloudChatMode(IconTargetMode.entries.getOrElse(idx) { IconTargetMode.ART_PLUS })
                    },
                    responsiveWidthEnabled = false,
                    textStyle = CouiCenteredSegmentTextStyle,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(14.dp))

                val selectedTiles = session.selectedTilesFor(backend, mode)
                CloudLiveComparisonRow(
                    mode = mode,
                    originalBmp = session.originalPreview,
                    draft = activeDraft,
                    showLargeTiles = !isNormalMode,
                    selectedTiles = selectedTiles,
                    onToggleTile = { vm.toggleCloudTileSelection(it) },
                    liveRatioProvider = { liveCloudRatioState.value },
                )

                AnimatedVisibility(
                    visible = showScaleSlider && activeDraft != null,
                    enter = expandVertically(animationSpec = couiSpring(0.30f)) + fadeIn(couiSpring(0.24f)),
                    exit = shrinkVertically(animationSpec = couiSpring(0.26f)) + fadeOut(couiSpring(0.20f)),
                ) {
                    val liveRatio = liveCloudRatioState.value
                    Column {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider()
                        SliderPreference(
                            title = "图标主体比例",
                            valueText = "${(liveRatio * 100).roundToInt()}%",
                            value = liveRatio,
                            valueRange = 0.50f..1.10f,
                            showKeyPoints = true,
                            keyPoints = ChatRatioKeyPoints,
                            onValueChange = { vm.dragCloudChatSafeRatio(it) },
                            onValueChangeFinished = { vm.finishCloudSliderDrag() },
                        )
                    }
                }
            }

            // 2. Multi-Turn Conversational Stream
            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .overScrollVertical(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isLocalBackend && !localReady) {
                    item(key = "local_ai_missing_guide") {
                        CouiLocalAiDownloadGuideCard(
                            ext = state.localAiStatus,
                            onGoDownload = onOpenLocalAiSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else if (!session.isRestoringHistory && visibleMessages.isEmpty() && !slotSending) {
                    item(key = "quick_prompts_${backend.name}_${mode.name}") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            remember(mode, backend, isNormalMode, state.promptEntries) {
                                quickPromptsForMode(mode, backend, state.promptEntries, includeLargeTiles = !isNormalMode)
                            }.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(COUITheme.colorScheme.card)
                                        .clickable {
                                            if (isLocalBackend && !localReady) {
                                                onOpenLocalAiSettings()
                                            } else if (!isLocalBackend && !isCloudConfigured) {
                                                onOpenCloudAiSettings()
                                            } else {
                                                vm.sendCloudChatMessage(
                                                    preset.buildPrompt(
                                                        session.app.label,
                                                        session.app.packageName,
                                                        mode.title,
                                                    ),
                                                )
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = preset.label,
                                        fontSize = 13.sp,
                                        color = COUITheme.colorScheme.labelPrimary,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isLocalBackend || localReady) {
                    items(
                        items = visibleMessages,
                        key = { it.id },
                        contentType = { if (it.isUser) "user_msg" else "ai_msg" },
                    ) { msg ->
                        val slotDraft = session.draftFor(msg.backend, msg.mode)
                        val snap = msg.snapshotDraft
                        ChatMessageBubble(
                            message = msg,
                            isActiveSnapshot = snap != null && (slotDraft === snap || slotDraft?.rawBitmap === snap.rawBitmap),
                            canRevert = !session.isApplying && !session.isReverting,
                            onSelectSnapshot = { vm.adoptCloudSnapshot(msg) },
                            onCopy = { vm.copyCloudChatMessage(msg) },
                            onRevert = {
                                if (vm.countRevertAffectedTurns(msg) > 1) {
                                    pendingRevertMsg = msg
                                } else {
                                    vm.revertCloudChatMessage(msg.id)
                                }
                            },
                        )
                    }
                }

                if (slotSending) {
                    item(key = "ai_generating_indicator_${backend.name}_${mode.name}") {
                        Card(
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                InfiniteProgressIndicator(modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (isLocalBackend) "正在通过本地分割与几何算法处理…" else "正在重绘图标…",
                                    fontSize = 13.5.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }
                    }
                }

                slotError?.let { err ->
                    item(key = "ai_error_banner_${backend.name}_${mode.name}") {
                        Text(
                            text = err,
                            fontSize = 12.5.sp,
                            color = COUITheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // 3. Pending Attachments Strip
            AnimatedVisibility(
                visible = (!isLocalBackend || localReady) && session.pendingAttachments.isNotEmpty(),
                enter = expandVertically(animationSpec = couiSpring(0.28f)) + fadeIn(couiSpring(0.22f)),
                exit = shrinkVertically(animationSpec = couiSpring(0.24f)) + fadeOut(couiSpring(0.18f)),
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(session.pendingAttachments, key = { it.id }) { att ->
                        PendingAttachmentChip(
                            attachment = att,
                            onRemove = { vm.removeCloudAttachment(att.id) },
                        )
                    }
                }
            }

            // 4. COUI 17 Unified Floating Capsule Composer Card (Hidden when Local AI extension not yet downloaded)
            if (!isLocalBackend || localReady) {
                Card(
                    cornerRadius = 26.dp,
                    colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.card),
                    insideMargin = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 38.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Left: COUI Attachment Popup Anchor (+)
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(COUITheme.colorScheme.secondaryContainer)
                                    .clickable(enabled = !slotSending && !session.isReverting) {
                                        if (isLocalBackend) {
                                            pickImageLauncher.launch("image/*")
                                        } else {
                                            showAttachPopup = true
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = COUIIcons.Add,
                                    contentDescription = if (isLocalBackend) "上传参考图片" else "添加图片或文件",
                                    tint = COUITheme.colorScheme.labelPrimary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }

                            OverlayListPopup(
                                show = showAttachPopup,
                                alignment = PopupPositionProvider.Align.Start,
                                onDismissRequest = { showAttachPopup = false },
                            ) {
                                ListPopupColumn {
                                    AttachPopupItems.forEachIndexed { idx, title ->
                                        DropdownImpl(
                                            text = title,
                                            optionSize = AttachPopupItems.size,
                                            isSelected = false,
                                            index = idx,
                                            onSelectedIndexChange = {
                                                showAttachPopup = false
                                                if (idx == 0) {
                                                    pickImageLauncher.launch("image/*")
                                                } else {
                                                    pickFileLauncher.launch(arrayOf("*/*"))
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Center: Stable Single/Multi-line Input Slot (constant geometry on focus)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = if (isLocalBackend) "输入抠图、去角标、分层或换色指令…" else "描述你想要的重绘效果…",
                                    fontSize = 14.5.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = COUITheme.colorScheme.hintNeutral,
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { next -> inputText = next },
                                textStyle = TextStyle(
                                    fontSize = 14.5.sp,
                                    lineHeight = 20.sp,
                                    color = COUITheme.colorScheme.labelPrimary,
                                ),
                                cursorBrush = SolidColor(COUITheme.colorScheme.primary),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { submitCurrentMessage() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Right: Primary COUI Send Action
                        val canSend = !slotSending && !session.isReverting
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canSend) COUITheme.colorScheme.primary else COUITheme.colorScheme.secondaryContainer,
                                )
                                .clickable(enabled = canSend, onClick = ::submitCurrentMessage),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = COUIIcons.Send,
                                contentDescription = "发送",
                                tint = if (canSend) COUITheme.colorScheme.labelOnColor else COUITheme.colorScheme.labelTertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        OverlayDialog(
            show = showClearHistoryDialog,
            title = "清除对话记录",
            summary = "确定清除「${session.app.label}」的 AI 对话历史与重绘草稿吗？已应用到桌面或图标包的图标不受影响。",
            onDismissRequest = { showClearHistoryDialog = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { showClearHistoryDialog = false },
                ),
                positive = DialogButtonBarAction(
                    text = "清除",
                    onClick = {
                        showClearHistoryDialog = false
                        showScaleSlider = false
                        vm.clearCurrentCloudChatHistory()
                    },
                ),
            )
        }

        val revertTarget = pendingRevertMsg
        val affectedTurns = remember(revertTarget, session.messages) {
            revertTarget?.let { vm.countRevertAffectedTurns(it) } ?: 0
        }
        OverlayDialog(
            show = revertTarget != null,
            title = "撤回到此条消息",
            summary = "将撤回此条及之后的 $affectedTurns 轮对话与对应生成草稿，并将消息内容填回输入框重新编辑。",
            onDismissRequest = { pendingRevertMsg = null },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction(
                    text = "取消",
                    onClick = { pendingRevertMsg = null },
                ),
                positive = DialogButtonBarAction(
                    text = "撤回",
                    onClick = {
                        val id = revertTarget?.id
                        pendingRevertMsg = null
                        if (id != null) {
                            vm.revertCloudChatMessage(id)
                        }
                    },
                ),
            )
        }
    }
}

@Composable
private fun PendingAttachmentChip(
    attachment: CloudChatAttachment,
    onRemove: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(COUITheme.colorScheme.card)
            .padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    ) {
        val attachPreviewImg = remember(attachment.previewBitmap) {
            attachment.previewBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
        }
        if (attachPreviewImg != null) {
            Image(
                bitmap = attachPreviewImg,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(COUITheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = COUIIcons.File,
                    contentDescription = null,
                    tint = COUITheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        Text(
            text = attachment.name,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = COUITheme.colorScheme.labelPrimary,
            modifier = Modifier.widthIn(max = 120.dp),
        )

        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = COUIIcons.Close,
                contentDescription = "移除附件",
                tint = COUITheme.colorScheme.labelSecondary,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
private fun CloudLiveComparisonRow(
    mode: IconTargetMode,
    originalBmp: Bitmap?,
    draft: CloudModeDraft?,
    showLargeTiles: Boolean,
    selectedTiles: Set<CustomTileSlot>,
    onToggleTile: (CustomTileSlot) -> Unit,
    liveRatioProvider: () -> Float,
) {
    val context = LocalContext.current
    val isDarkTheme = COUITheme.colorScheme.isDark
    var monetDarkPreview by rememberSaveable(isDarkTheme) { mutableStateOf(isDarkTheme) }
    val iconShapes = rememberSystemIconShapes()

    val monetLightBg = remember(context) {
        runCatching { Color(ContextCompat.getColor(context, android.R.color.system_accent1_100)) }.getOrDefault(Color(0xFFE2ECF5))
    }
    val monetLightFg = remember(context) {
        runCatching { Color(ContextCompat.getColor(context, android.R.color.system_accent1_700)) }.getOrDefault(Color(0xFF3E546D))
    }
    val monetDarkBg = remember(context) {
        runCatching { Color(ContextCompat.getColor(context, android.R.color.system_neutral1_800)) }.getOrDefault(Color(0xFF262D35))
    }
    val monetDarkFg = remember(context) {
        runCatching { Color(ContextCompat.getColor(context, android.R.color.system_accent1_200)) }.getOrDefault(Color(0xFFB8CFE8))
    }

    val activeMonetBg = if (monetDarkPreview) monetDarkBg else monetLightBg
    val activeMonetFg = if (monetDarkPreview) monetDarkFg else monetLightFg
    val origImg = remember(originalBmp) {
        originalBmp?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val hasAnySelection = draft != null && selectedTiles.isNotEmpty()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (mode == IconTargetMode.MONET) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "壁纸色调",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = COUITheme.colorScheme.labelSecondary,
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(COUITheme.colorScheme.secondaryContainer)
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CloudMonetTonePill(
                        text = "浅色",
                        selected = !monetDarkPreview,
                        onClick = { monetDarkPreview = false },
                    )
                    CloudMonetTonePill(
                        text = "深色",
                        selected = monetDarkPreview,
                        onClick = { monetDarkPreview = true },
                    )
                }
            }
        }

        if (showLargeTiles) {
            // Proportional 5×2 COUI 17 Bento Grid (原图 + 1×1 + 2×1 + 1×2 + 2×2)
            // Exact 1:1 horizontal width alignment with the top 3-way SegmentButton (5*cell + 4*gutter == maxWidth).
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
            ) {
                val gutter = 8.dp
                val cell: Dp = ((maxWidth - gutter * 4) / 5f).coerceAtLeast(36.dp)
                val span2: Dp = cell * 2 + gutter
                val capsuleShape = remember(cell, iconShapes) { iconShapes.capsuleShapeFor(cell) }
                val large2x2Shape = remember(cell, iconShapes) { iconShapes.large2x2ShapeFor(cell) }
                val baseRatio = (draft?.safeRatio ?: 0.72f).coerceAtLeast(0.35f)
                val sel1x1 = CustomTileSlot.TILE_1X1 in selectedTiles
                val sel2x1 = CustomTileSlot.TILE_2X1 in selectedTiles
                val sel1x2 = CustomTileSlot.TILE_1X2 in selectedTiles
                val sel2x2 = CustomTileSlot.TILE_2X2 in selectedTiles

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gutter),
                        verticalAlignment = Alignment.Top,
                    ) {
                        // Left Block (2 columns × 2 rows): [原图 | 1×1] over [2×1]
                        Column(
                            modifier = Modifier.width(span2),
                            verticalArrangement = Arrangement.spacedBy(gutter),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gutter),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(cell)
                                        .clip(iconShapes.icon1x1)
                                        .background(COUITheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (origImg != null) {
                                        Image(
                                            bitmap = origImg,
                                            contentDescription = "原图",
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }

                                if (draft == null) {
                                    CloudPlaceholderTile(
                                        modifier = Modifier.size(cell),
                                        shape = iconShapes.icon1x1,
                                        label = "1×1",
                                    )
                                } else {
                                    CloudPreviewTile(
                                        modifier = Modifier.size(cell),
                                        shape = iconShapes.icon1x1,
                                        mode = mode,
                                        bgBitmap = draft.bundle.recBg240,
                                        fgBitmap = when (mode) {
                                            IconTargetMode.DARK -> draft.bundle.recNight240
                                            IconTargetMode.ART_PLUS -> draft.bundle.recFg240
                                            IconTargetMode.MONET -> draft.bundle.monoViewport190
                                        },
                                        monetBg = activeMonetBg,
                                        monetFg = activeMonetFg,
                                        baseRatio = baseRatio,
                                        liveRatioProvider = liveRatioProvider,
                                        contentScale = ContentScale.Fit,
                                        isSelected = sel1x1,
                                        hasAnySelection = hasAnySelection,
                                        onClick = { onToggleTile(CustomTileSlot.TILE_1X1) },
                                    )
                                }
                            }

                            if (draft == null) {
                                CloudPlaceholderTile(
                                    modifier = Modifier
                                        .width(span2)
                                        .height(cell),
                                    shape = capsuleShape,
                                    label = "2×1",
                                )
                            } else {
                                CloudPreviewTile(
                                    modifier = Modifier
                                        .width(span2)
                                        .height(cell),
                                    shape = capsuleShape,
                                    mode = mode,
                                    bgBitmap = draft.bundle.recBg2x1,
                                    fgBitmap = when (mode) {
                                        IconTargetMode.DARK -> draft.bundle.recNight2x1
                                        IconTargetMode.ART_PLUS -> draft.bundle.recFg2x1
                                        IconTargetMode.MONET -> draft.bundle.monochrome2x1
                                    },
                                    monetBg = activeMonetBg,
                                    monetFg = activeMonetFg,
                                    baseRatio = baseRatio,
                                    liveRatioProvider = liveRatioProvider,
                                    contentScale = ContentScale.Crop,
                                    isSelected = sel2x1,
                                    hasAnySelection = hasAnySelection,
                                    onClick = { onToggleTile(CustomTileSlot.TILE_2X1) },
                                )
                            }
                        }

                        // Middle Block (1 column × 2 rows): Adapted 1×2
                        if (draft == null) {
                            CloudPlaceholderTile(
                                modifier = Modifier
                                    .width(cell)
                                    .height(span2),
                                shape = capsuleShape,
                                label = "1×2",
                            )
                        } else {
                            CloudPreviewTile(
                                modifier = Modifier
                                    .width(cell)
                                    .height(span2),
                                shape = capsuleShape,
                                mode = mode,
                                bgBitmap = draft.bundle.recBg1x2,
                                fgBitmap = when (mode) {
                                    IconTargetMode.DARK -> draft.bundle.recNight1x2
                                    IconTargetMode.ART_PLUS -> draft.bundle.recFg1x2
                                    IconTargetMode.MONET -> draft.bundle.monochrome1x2
                                },
                                monetBg = activeMonetBg,
                                monetFg = activeMonetFg,
                                baseRatio = baseRatio,
                                liveRatioProvider = liveRatioProvider,
                                contentScale = ContentScale.Crop,
                                isSelected = sel1x2,
                                hasAnySelection = hasAnySelection,
                                onClick = { onToggleTile(CustomTileSlot.TILE_1X2) },
                            )
                        }

                        // Right Block (2 columns × 2 rows): Adapted 2×2
                        if (draft == null) {
                            CloudPlaceholderTile(
                                modifier = Modifier.size(span2),
                                shape = large2x2Shape,
                                label = "2×2",
                            )
                        } else {
                            CloudPreviewTile(
                                modifier = Modifier.size(span2),
                                shape = large2x2Shape,
                                mode = mode,
                                bgBitmap = draft.bundle.recBg2x2,
                                fgBitmap = when (mode) {
                                    IconTargetMode.DARK -> draft.bundle.recNight2x2
                                    IconTargetMode.ART_PLUS -> draft.bundle.recFg2x2
                                    IconTargetMode.MONET -> draft.bundle.monochrome2x2
                                },
                                monetBg = activeMonetBg,
                                monetFg = activeMonetFg,
                                baseRatio = baseRatio,
                                liveRatioProvider = liveRatioProvider,
                                contentScale = ContentScale.Fit,
                                isSelected = sel2x2,
                                hasAnySelection = hasAnySelection,
                                onClick = { onToggleTile(CustomTileSlot.TILE_2X2) },
                            )
                        }
                    }
                }
            }
        } else {
            // Normal (Icon Pack) Mode: 1×1 Original + 1×1 Redrawn Preview (without bottom text labels)
            val tileSize = 56.dp
            val baseRatio = (draft?.safeRatio ?: 0.72f).coerceAtLeast(0.35f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(tileSize)
                        .clip(iconShapes.icon1x1)
                        .background(COUITheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (origImg != null) {
                        Image(
                            bitmap = origImg,
                            contentDescription = "原图",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (draft == null) {
                    CloudPlaceholderTile(
                        modifier = Modifier.size(tileSize),
                        shape = iconShapes.icon1x1,
                        label = "AI",
                    )
                } else {
                    CloudPreviewTile(
                        modifier = Modifier.size(tileSize),
                        shape = iconShapes.icon1x1,
                        mode = mode,
                        bgBitmap = draft.bundle.recBg240,
                        fgBitmap = when (mode) {
                            IconTargetMode.DARK -> draft.bundle.recNight240
                            IconTargetMode.ART_PLUS -> draft.bundle.recFg240
                            IconTargetMode.MONET -> draft.bundle.monoViewport190
                        },
                        monetBg = activeMonetBg,
                        monetFg = activeMonetFg,
                        baseRatio = baseRatio,
                        liveRatioProvider = liveRatioProvider,
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudPreviewTile(
    modifier: Modifier,
    shape: Shape,
    mode: IconTargetMode,
    bgBitmap: Bitmap,
    fgBitmap: Bitmap,
    monetBg: Color,
    monetFg: Color,
    baseRatio: Float,
    liveRatioProvider: () -> Float,
    contentScale: ContentScale,
    isSelected: Boolean = false,
    hasAnySelection: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val isDarkUi = COUITheme.colorScheme.isDark
    val primaryColor = COUITheme.colorScheme.primary
    val contentAlpha by animateFloatAsState(
        targetValue = if (hasAnySelection && !isSelected) 0.56f else 1f,
        animationSpec = couiSpring(0.24f),
        label = "TileSelectAlpha",
    )

    Box(
        modifier = modifier
            .graphicsLayer { alpha = contentAlpha }
            .clip(shape)
            .then(
                when (mode) {
                    IconTargetMode.DARK -> Modifier
                        .background(OfficialColorOsDarkIconBrush)
                        .then(
                            if (isDarkUi && !isSelected) {
                                Modifier.border(0.75.dp, Color.White.copy(alpha = 0.14f), shape)
                            } else {
                                Modifier
                            },
                        )
                    IconTargetMode.MONET -> Modifier.background(monetBg)
                    IconTargetMode.ART_PLUS -> Modifier
                },
            )
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
            )
            .then(
                if (isSelected) Modifier.border(2.dp, primaryColor, shape) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (mode == IconTargetMode.ART_PLUS) {
            val bgImg = remember(bgBitmap) { bgBitmap.takeIf { !it.isRecycled }?.asImageBitmap() }
            if (bgImg != null) {
                Image(
                    bitmap = bgImg,
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        val fgImg = remember(fgBitmap) { fgBitmap.takeIf { !it.isRecycled }?.asImageBitmap() }
        if (fgImg != null) {
            Image(
                bitmap = fgImg,
                contentDescription = null,
                contentScale = contentScale,
                colorFilter = if (mode == IconTargetMode.MONET) ColorFilter.tint(monetFg) else null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val sc = (liveRatioProvider() / baseRatio).coerceIn(0.60f, 1.60f)
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin.Center
                    },
            )
        }
    }
}

@Composable
private fun CloudPlaceholderTile(
    modifier: Modifier,
    shape: Shape,
    label: String,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(COUITheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.labelTertiary,
        )
    }
}

@Composable
private fun CloudMonetTonePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) COUITheme.colorScheme.card else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 3.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) COUITheme.colorScheme.labelPrimary else COUITheme.colorScheme.labelSecondary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatMessageBubble(
    message: CloudChatMessage,
    isActiveSnapshot: Boolean,
    canRevert: Boolean,
    onSelectSnapshot: () -> Unit,
    onCopy: () -> Unit,
    onRevert: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start,
    ) {
        if (message.isUser) {
            Column(horizontalAlignment = Alignment.End) {
                Card(
                    cornerRadius = 18.dp,
                    colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.primary),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.widthIn(max = 286.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (message.attachments.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                message.attachments.forEach { att ->
                                    val attPreviewImg = remember(att.previewBitmap) {
                                        att.previewBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
                                    }
                                    if (attPreviewImg != null) {
                                        Image(
                                            bitmap = attPreviewImg,
                                            contentDescription = att.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                    } else {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.White.copy(alpha = 0.16f))
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Icon(
                                                imageVector = COUIIcons.File,
                                                contentDescription = null,
                                                tint = COUITheme.colorScheme.labelOnColor,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = att.name,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = COUITheme.colorScheme.labelOnColor,
                                                modifier = Modifier.widthIn(max = 150.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = message.text,
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            color = COUITheme.colorScheme.labelOnColor,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp, end = 2.dp),
                ) {
                    CouiMessageActionIconButton(
                        icon = COUIIcons.Copy,
                        contentDescription = "复制",
                        onClick = onCopy,
                    )
                    CouiMessageActionIconButton(
                        icon = COUIIcons.Undo,
                        contentDescription = "撤回",
                        enabled = canRevert,
                        onClick = onRevert,
                    )
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.Start) {
                Card(
                    cornerRadius = 18.dp,
                    colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.card),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                    onClick = if (message.snapshotDraft != null) onSelectSnapshot else null,
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .then(
                            if (isActiveSnapshot) {
                                Modifier.border(
                                    1.dp,
                                    COUITheme.colorScheme.primary.copy(alpha = 0.55f),
                                    SquircleShape(cornerRadius = 18.dp),
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        message.snapshotDraft?.let { snap ->
                            val iconShapes = rememberSystemIconShapes()
                            val thumb = when (message.mode) {
                                IconTargetMode.DARK -> snap.bundle.darkPack240
                                IconTargetMode.ART_PLUS -> snap.bundle.artPreview240
                                IconTargetMode.MONET -> snap.bundle.monoViewport190
                            }
                            val thumbImg = remember(thumb) { thumb.takeIf { !it.isRecycled }?.asImageBitmap() }
                            if (thumbImg != null) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(iconShapes.icon1x1)
                                        .background(if (message.mode == IconTargetMode.MONET) Color(0xFF262D35) else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = thumbImg,
                                        contentDescription = null,
                                        colorFilter = if (message.mode == IconTargetMode.MONET) ColorFilter.tint(Color(0xFFB8CFE8)) else null,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = message.text,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            if (message.snapshotDraft != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (isActiveSnapshot) {
                                        "${message.mode.shortTitle} · 当前预览版本"
                                    } else {
                                        "${message.mode.shortTitle} · 点击采用此版本"
                                    },
                                    fontSize = 11.5.sp,
                                    color = if (isActiveSnapshot) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp, start = 2.dp),
                ) {
                    CouiMessageActionIconButton(
                        icon = COUIIcons.Copy,
                        contentDescription = "复制",
                        onClick = onCopy,
                    )
                }
            }
        }
    }
}

@Composable
private fun CouiMessageActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val contentTint = if (enabled) {
        COUITheme.colorScheme.labelSecondary
    } else {
        COUITheme.colorScheme.labelTertiary.copy(alpha = 0.45f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentTint,
            modifier = Modifier.size(14.5.dp),
        )
    }
}

@Composable
private fun CouiLocalAiDownloadGuideCard(
    ext: LocalAiExtensionState,
    onGoDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (ext.isDownloading) "正在下载本地 AI 拓展" else "未下载本地 AI 拓展",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Text(
                text = if (ext.isDownloading) {
                    "${ext.statusText.ifBlank { "正在下载模型组件…" }}（${(ext.progress * 100).roundToInt()}%）"
                } else {
                    "本地 AI 通过端侧分割与算法离线精修原图，使用前请先下载拓展模型包。"
                },
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = COUITheme.colorScheme.labelSecondary,
            )
            if (ext.isDownloading) {
                LinearProgressIndicator(
                    progress = ext.progress.coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ext.errorMessage?.let { err ->
                Text(
                    text = err,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = COUITheme.colorScheme.error,
                )
            }
            TextButton(
                text = if (ext.isDownloading) "查看下载进度" else "前往下载",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onGoDownload,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
