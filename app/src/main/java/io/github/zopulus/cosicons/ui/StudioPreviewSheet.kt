package io.github.zopulus.cosicons.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.suqi8.coui.kmp.anim.couiSpring
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.blur.MaterialBlurDefaults
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.SliderPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic
import io.github.zopulus.cosicons.MainViewModel
import io.github.zopulus.cosicons.StudioSession
import io.github.zopulus.cosicons.UiState
import io.github.zopulus.cosicons.core.CustomTileSlot
import io.github.zopulus.cosicons.core.IconTargetMode
import io.github.zopulus.cosicons.core.WorkMode
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val StandardRatioKeyPoints = listOf(0.72f)
private val CustomScaleKeyPoints = listOf(1.00f)

@Composable
fun StudioPreviewSheet(
    session: StudioSession?,
    state: UiState,
    vm: MainViewModel,
) {
    val blur = rememberCouiPanelBlur(MaterialBlurDefaults::bottomSheet)
    // Retain last non-null session during OverlayBottomSheet's ColorOS 17 spring exit animation,
    // then release its ~13-19 MB bitmap references once the sheet finishes sliding off-screen.
    var cachedSession by remember { mutableStateOf(session) }
    if (session != null) {
        cachedSession = session
    }
    LaunchedEffect(session == null) {
        if (session == null && cachedSession != null) {
            delay(450L)
            cachedSession = null
        }
    }
    val displaySession = session ?: cachedSession
    val liveRatioState = vm.studioLiveRatio.collectAsState()
    val isNormalMode = state.workMode == WorkMode.NORMAL
    val isStagedCurrentMode = displaySession?.let { s ->
        if (isNormalMode) {
            state.packStagedByMode.forMode(s.targetMode).contains(s.app.packageName)
        } else {
            state.stagedByMode.forMode(s.targetMode).contains(s.app.packageName)
        }
    } == true

    var pickingSlot by rememberSaveable { mutableStateOf(CustomTileSlot.TILE_1X1) }
    val pickCustomImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            vm.openStudioCropFromUri(pickingSlot, uri)
        }
    }

    CouiPredictiveBottomSheet(
        show = session != null,
        backgroundModifier = blur?.backgroundModifier ?: Modifier,
        backgroundColor = blur?.backgroundColor ?: BottomSheetDefaults.backgroundColor(),
        title = displaySession?.let { "${it.app.label} · ${it.targetMode.title}" },
        allowDismiss = session?.isBusy != true && session?.pendingCrop == null,
        onDismissRequest = {
            if (session?.isBusy != true && session?.pendingCrop == null) {
                vm.closeStudio()
            }
        },
    ) {
        val s = displaySession ?: return@CouiPredictiveBottomSheet

        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val gutter = 11.dp
            val cardHPad = 18.dp
            val maxAllowedWidth = (maxWidth - 28.dp).coerceAtLeast(260.dp)
            val cell = ((maxAllowedWidth - cardHPad * 2 - gutter * 2) / 5f).coerceIn(38.dp, 47.dp)
            val span2 = cell * 2 + gutter
            val alignedWidth = span2 * 2 + cell + gutter * 2 + cardHPad * 2

            LazyColumn(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollEndHaptic()
                    .overScrollVertical(),
            ) {
                // 1. Mode-Aware Preview Stage (1×1 Icon Pack Comparison in Normal Mode vs 5×2 Bento Grid in ROOT Mode)
                item(key = "preview_bento_stage") {
                    Spacer(Modifier.height(4.dp))
                    if (isNormalMode) {
                        NormalPackPreviewStageCard(
                            session = s,
                            cardHPad = cardHPad,
                            liveRatioProvider = { liveRatioState.value },
                            modifier = Modifier.width(alignedWidth),
                        )
                    } else {
                        BentoPreviewStageCard(
                            session = s,
                            cell = cell,
                            gutter = gutter,
                            cardHPad = cardHPad,
                            liveRatioProvider = { liveRatioState.value },
                            onPickTile = { slot ->
                                pickingSlot = slot
                                pickCustomImageLauncher.launch("image/*")
                            },
                            modifier = Modifier.width(alignedWidth),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }

                // 2. Strictly Type-Isolated Options Card (Exact same width & corner radius as Preview Stage)
                item(key = "preview_mode_options") {
                    StudioModeOptionsCard(
                        session = s,
                        isNormalMode = isNormalMode,
                        vm = vm,
                        onPickNormalCustomImage = {
                            pickingSlot = CustomTileSlot.TILE_1X1
                            pickCustomImageLauncher.launch("image/*")
                        },
                        modifier = Modifier.width(alignedWidth),
                    )
                    Spacer(Modifier.height(18.dp))
                }

                // 3. Bottom Dual Action Buttons (Exact same width as Preview Stage, safe from curved screen corners)
                item(key = "preview_bottom_buttons") {
                    Row(
                        modifier = Modifier.width(alignedWidth),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val actionsReady = !s.isBusy && !s.isGenerating && s.previewBundle != null
                        if (isNormalMode) {
                            TextButton(
                                text = if (isStagedCurrentMode) "更新暂存" else "加入图标包",
                                enabled = actionsReady,
                                onClick = { vm.stageStudioToPack() },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = "写入图标包",
                                enabled = actionsReady,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { vm.applyStudioToPackAndInstall() },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            TextButton(
                                text = if (isStagedCurrentMode) "更新模块" else "加入模块",
                                enabled = actionsReady,
                                onClick = { vm.stageStudioCurrentMode() },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = "写入并刷新",
                                enabled = actionsReady,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { vm.applyStudioToSystem() },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val captionBottom = WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
                    val safeBottom = (navBottom + captionBottom).coerceAtLeast(16.dp) + 8.dp
                    Spacer(Modifier.height(safeBottom))
                }
            }
        }
    }

    // Full-Screen Interactive Manual Cropper Overlay (Both Normal Mode & ROOT Mode)
    StudioImageCropDialog(
        request = session?.pendingCrop,
        isNormalMode = isNormalMode,
        isApplying = session?.isApplyingCrop == true,
        onCancel = { vm.cancelStudioCrop() },
        onConfirm = { slot, croppedBmp -> vm.confirmStudioCrop(slot, croppedBmp) },
    )
}

@Composable
private fun BentoPreviewStageCard(
    session: StudioSession,
    cell: Dp,
    gutter: Dp,
    cardHPad: Dp,
    liveRatioProvider: () -> Float,
    onPickTile: (CustomTileSlot) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mode = session.targetMode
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
    val fgOrigin = if (session.isBottomBleed && !session.isFullBleed) {
        TransformOrigin(0.5f, 1.0f)
    } else {
        TransformOrigin.Center
    }

    val span2 = cell * 2 + gutter
    val capsuleShape: Shape = remember(cell, iconShapes) { iconShapes.capsuleShapeFor(cell) }
    val large2x2Shape: Shape = remember(cell, iconShapes) { iconShapes.large2x2ShapeFor(cell) }
    val customSwitchOn = session.customModeEnabled

    Card(
        cornerRadius = CardDefaults.CornerRadius,
        colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.card),
        insideMargin = PaddingValues(horizontal = cardHPad, vertical = 16.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (mode == IconTargetMode.MONET) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "壁纸色调",
                        fontSize = 12.5.sp,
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
                        MonetTonePill(
                            text = "浅色",
                            selected = !monetDarkPreview,
                            onClick = { monetDarkPreview = false },
                        )
                        MonetTonePill(
                            text = "深色",
                            selected = monetDarkPreview,
                            onClick = { monetDarkPreview = true },
                        )
                    }
                }
            }

            val isReady = !session.isGenerating && session.previewBundle != null && session.originalPreview240 != null

            // Constant-height Bento viewport (exact span2 height in both loading and ready states -> zero jump)
            Crossfade(
                targetState = isReady,
                animationSpec = couiSpring(0.26f),
                label = "PreviewBentoCrossfade",
            ) { ready ->
                if (!ready) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(span2),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InfiniteProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(
                                text = "生成中…",
                                fontSize = 13.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    }
                } else {
                    val preview240 = session.originalPreview240 ?: return@Crossfade
                    val bundle = session.previewBundle ?: return@Crossfade
                    val cust1x1 = session.customTiles.containsKey(CustomTileSlot.TILE_1X1)
                    val cust2x1 = session.customTiles.containsKey(CustomTileSlot.TILE_2X1)
                    val cust1x2 = session.customTiles.containsKey(CustomTileSlot.TILE_1X2)
                    val cust2x2 = session.customTiles.containsKey(CustomTileSlot.TILE_2X2)

                    Row(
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
                                val origImg = remember(preview240) {
                                    preview240.takeIf { !it.isRecycled }?.asImageBitmap()
                                }
                                Box(
                                    modifier = Modifier
                                        .size(cell)
                                        .clip(iconShapes.icon1x1),
                                ) {
                                    if (origImg != null) {
                                        Image(
                                            bitmap = origImg,
                                            contentDescription = "原图",
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }

                                Box(modifier = Modifier.size(cell)) {
                                    GpuScaledPreviewTile(
                                        modifier = Modifier.fillMaxSize(),
                                        shape = iconShapes.icon1x1,
                                        mode = mode,
                                        bgBitmap = bundle.recBg240,
                                        fgBitmap = when (mode) {
                                            IconTargetMode.DARK -> bundle.recNight240
                                            IconTargetMode.ART_PLUS -> bundle.recFg240
                                            IconTargetMode.MONET -> bundle.monoViewport190
                                        },
                                        monetBg = activeMonetBg,
                                        monetFg = activeMonetFg,
                                        renderedAtRatio = if (cust1x1) session.renderedCustomScale else session.renderedAtRatio,
                                        liveRatioProvider = liveRatioProvider,
                                        scaleEnabled = if (customSwitchOn) cust1x1 else true,
                                        fgOrigin = if (cust1x1) TransformOrigin.Center else fgOrigin,
                                        isFullBleed = !cust1x1 && session.isFullBleed,
                                        contentScale = ContentScale.Fit,
                                    )
                                    TileCustomPickOverlayButton(
                                        visible = customSwitchOn,
                                        shape = iconShapes.icon1x1,
                                        frameBoxDp = 24.dp,
                                        onClick = { onPickTile(CustomTileSlot.TILE_1X1) },
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(span2)
                                    .height(cell),
                            ) {
                                GpuScaledPreviewTile(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = capsuleShape,
                                    mode = mode,
                                    bgBitmap = bundle.recBg2x1,
                                    fgBitmap = when (mode) {
                                        IconTargetMode.DARK -> bundle.recNight2x1
                                        IconTargetMode.ART_PLUS -> bundle.recFg2x1
                                        IconTargetMode.MONET -> bundle.monochrome2x1
                                    },
                                    monetBg = activeMonetBg,
                                    monetFg = activeMonetFg,
                                    renderedAtRatio = if (cust2x1) session.renderedCustomScale else session.renderedAtRatio,
                                    liveRatioProvider = liveRatioProvider,
                                    scaleEnabled = if (customSwitchOn) cust2x1 else true,
                                    fgOrigin = if (cust2x1) TransformOrigin.Center else fgOrigin,
                                    isFullBleed = !cust2x1 && session.isFullBleed,
                                    contentScale = ContentScale.Crop,
                                )
                                TileCustomPickOverlayButton(
                                    visible = customSwitchOn,
                                    shape = capsuleShape,
                                    frameBoxDp = 24.dp,
                                    onClick = { onPickTile(CustomTileSlot.TILE_2X1) },
                                )
                            }
                        }

                        // Middle Block (1 column × 2 rows): Adapted 1×2
                        Box(
                            modifier = Modifier
                                .width(cell)
                                .height(span2),
                        ) {
                            GpuScaledPreviewTile(
                                modifier = Modifier.fillMaxSize(),
                                shape = capsuleShape,
                                mode = mode,
                                bgBitmap = bundle.recBg1x2,
                                fgBitmap = when (mode) {
                                    IconTargetMode.DARK -> bundle.recNight1x2
                                    IconTargetMode.ART_PLUS -> bundle.recFg1x2
                                    IconTargetMode.MONET -> bundle.monochrome1x2
                                },
                                monetBg = activeMonetBg,
                                monetFg = activeMonetFg,
                                renderedAtRatio = if (cust1x2) session.renderedCustomScale else session.renderedAtRatio,
                                liveRatioProvider = liveRatioProvider,
                                scaleEnabled = if (customSwitchOn) cust1x2 else true,
                                fgOrigin = if (cust1x2) TransformOrigin.Center else fgOrigin,
                                isFullBleed = !cust1x2 && session.isFullBleed,
                                contentScale = ContentScale.Crop,
                            )
                            TileCustomPickOverlayButton(
                                visible = customSwitchOn,
                                shape = capsuleShape,
                                frameBoxDp = 24.dp,
                                onClick = { onPickTile(CustomTileSlot.TILE_1X2) },
                            )
                        }

                        // Right Block (2 columns × 2 rows): Adapted 2×2
                        Box(modifier = Modifier.size(span2)) {
                            GpuScaledPreviewTile(
                                modifier = Modifier.fillMaxSize(),
                                shape = large2x2Shape,
                                mode = mode,
                                bgBitmap = bundle.recBg2x2,
                                fgBitmap = when (mode) {
                                    IconTargetMode.DARK -> bundle.recNight2x2
                                    IconTargetMode.ART_PLUS -> bundle.recFg2x2
                                    IconTargetMode.MONET -> bundle.monochrome2x2
                                },
                                monetBg = activeMonetBg,
                                monetFg = activeMonetFg,
                                renderedAtRatio = if (cust2x2) session.renderedCustomScale else session.renderedAtRatio,
                                liveRatioProvider = liveRatioProvider,
                                scaleEnabled = if (customSwitchOn) cust2x2 else true,
                                fgOrigin = if (cust2x2) TransformOrigin.Center else fgOrigin,
                                isFullBleed = !cust2x2 && session.isFullBleed,
                                contentScale = ContentScale.Fit,
                            )
                            TileCustomPickOverlayButton(
                                visible = customSwitchOn,
                                shape = large2x2Shape,
                                frameBoxDp = 30.dp,
                                onClick = { onPickTile(CustomTileSlot.TILE_2X2) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Translucent rounded square frame housing a centered `+` cross (`透明方框套着十字的按钮`),
 * overlaid on each of the 4 adapted tiles in ROOT mode when custom image mode is enabled.
 */
@Composable
private fun TileCustomPickOverlayButton(
    visible: Boolean,
    shape: Shape,
    frameBoxDp: Dp,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(couiSpring(0.22f)),
        exit = fadeOut(couiSpring(0.18f)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.24f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val frameShape = RoundedCornerShape(7.dp)
            Box(
                modifier = Modifier
                    .size(frameBoxDp)
                    .clip(frameShape)
                    .background(Color.Black.copy(alpha = 0.34f))
                    .border(1.25.dp, Color.White.copy(alpha = 0.88f), frameShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val arm = size.minDimension * 0.24f
                    val stroke = 1.6.dp.toPx()
                    drawLine(
                        color = Color.White,
                        start = Offset(cx - arm, cy),
                        end = Offset(cx + arm, cy),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = Color.White,
                        start = Offset(cx, cy - arm),
                        end = Offset(cx, cy + arm),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

internal val OfficialColorOsDarkIconBrush: Brush = Brush.verticalGradient(
    colors = listOf(Color(0xFF383838), Color(0xFF151515)),
)

@Composable
private fun GpuScaledPreviewTile(
    modifier: Modifier,
    shape: Shape,
    mode: IconTargetMode,
    bgBitmap: Bitmap,
    fgBitmap: Bitmap,
    monetBg: Color,
    monetFg: Color,
    renderedAtRatio: Float,
    liveRatioProvider: () -> Float,
    scaleEnabled: Boolean,
    fgOrigin: TransformOrigin,
    isFullBleed: Boolean,
    contentScale: ContentScale,
) {
    val isDarkUi = COUITheme.colorScheme.isDark
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                when (mode) {
                    IconTargetMode.DARK -> Modifier
                        .background(OfficialColorOsDarkIconBrush)
                        .then(
                            if (isDarkUi) {
                                Modifier.border(0.75.dp, Color.White.copy(alpha = 0.14f), shape)
                            } else {
                                Modifier
                            },
                        )
                    IconTargetMode.MONET -> Modifier.background(monetBg)
                    IconTargetMode.ART_PLUS -> Modifier
                },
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
                    .then(
                        if (isFullBleed && contentScale == ContentScale.Fit) {
                            Modifier.clip(shape)
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        val sc = if (!scaleEnabled) {
                            1f
                        } else {
                            val base = renderedAtRatio.coerceAtLeast(0.35f)
                            (liveRatioProvider() / base).coerceIn(0.40f, 2.40f)
                        }
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = fgOrigin
                    },
            )
        }
    }
}

@Composable
private fun MonetTonePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) COUITheme.colorScheme.card else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) COUITheme.colorScheme.labelPrimary else COUITheme.colorScheme.labelSecondary,
        )
    }
}

@Composable
private fun NormalPackPreviewStageCard(
    session: StudioSession,
    cardHPad: Dp,
    liveRatioProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val mode = session.targetMode
    val context = LocalContext.current
    val isDarkTheme = COUITheme.colorScheme.isDark
    var monetDarkPreview by rememberSaveable(isDarkTheme) { mutableStateOf(isDarkTheme) }
    val iconShapes = rememberSystemIconShapes()
    val tileSize = 68.dp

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
    val isCustom = session.hasCustomImage
    val fgOrigin = if (!isCustom && session.isBottomBleed && !session.isFullBleed) {
        TransformOrigin(0.5f, 1.0f)
    } else {
        TransformOrigin.Center
    }

    Card(
        cornerRadius = CardDefaults.CornerRadius,
        colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.card),
        insideMargin = PaddingValues(horizontal = cardHPad, vertical = 18.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (mode == IconTargetMode.MONET) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "壁纸色调",
                        fontSize = 12.5.sp,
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
                        MonetTonePill(
                            text = "浅色",
                            selected = !monetDarkPreview,
                            onClick = { monetDarkPreview = false },
                        )
                        MonetTonePill(
                            text = "深色",
                            selected = monetDarkPreview,
                            onClick = { monetDarkPreview = true },
                        )
                    }
                }
            }

            val isReady = !session.isGenerating && session.previewBundle != null && session.originalPreview240 != null
            Crossfade(
                targetState = isReady,
                animationSpec = couiSpring(0.26f),
                label = "NormalPackPreviewCrossfade",
            ) { ready ->
                if (!ready) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tileSize),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InfiniteProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(
                                text = "生成中…",
                                fontSize = 13.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                    }
                } else {
                    val preview240 = session.originalPreview240 ?: return@Crossfade
                    val bundle = session.previewBundle ?: return@Crossfade
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val origImg = remember(preview240) {
                            preview240.takeIf { !it.isRecycled }?.asImageBitmap()
                        }
                        Box(
                            modifier = Modifier
                                .size(tileSize)
                                .clip(iconShapes.icon1x1),
                        ) {
                            if (origImg != null) {
                                Image(
                                    bitmap = origImg,
                                    contentDescription = "原图",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        GpuScaledPreviewTile(
                            modifier = Modifier.size(tileSize),
                            shape = iconShapes.icon1x1,
                            mode = mode,
                            bgBitmap = bundle.recBg240,
                            fgBitmap = when (mode) {
                                IconTargetMode.DARK -> bundle.recNight240
                                IconTargetMode.ART_PLUS -> bundle.recFg240
                                IconTargetMode.MONET -> bundle.monoViewport190
                            },
                            monetBg = activeMonetBg,
                            monetFg = activeMonetFg,
                            renderedAtRatio = if (isCustom) session.renderedCustomScale else session.renderedAtRatio,
                            liveRatioProvider = liveRatioProvider,
                            scaleEnabled = true,
                            fgOrigin = fgOrigin,
                            isFullBleed = !isCustom && session.isFullBleed,
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioModeOptionsCard(
    session: StudioSession,
    isNormalMode: Boolean,
    vm: MainViewModel,
    onPickNormalCustomImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liveRatio by vm.studioLiveRatio.collectAsState()
    val mode = session.targetMode
    val controlsEnabled = !session.isBusy && !session.isGenerating && session.previewBundle != null
    val isCustomActive = if (isNormalMode) session.hasCustomImage else session.customModeEnabled

    Card(
        cornerRadius = CardDefaults.CornerRadius,
        colors = CardDefaults.defaultColors(color = COUITheme.colorScheme.card),
        modifier = modifier,
    ) {
        CardListGroup {
            item(key = "${mode.name}_ratio_${isCustomActive}") {
                SliderPreference(
                    title = if (isCustomActive) "图片大小" else "图标主体比例",
                    valueText = "${(liveRatio * 100).roundToInt()}%",
                    value = if (isCustomActive) liveRatio.coerceIn(0.50f, 1.20f) else liveRatio.coerceIn(0.50f, 1.10f),
                    valueRange = if (isCustomActive) 0.50f..1.20f else 0.50f..1.10f,
                    showKeyPoints = true,
                    keyPoints = if (isCustomActive) CustomScaleKeyPoints else StandardRatioKeyPoints,
                    enabled = if (isCustomActive) (controlsEnabled && session.hasCustomImage) else controlsEnabled,
                    onValueChange = { vm.dragStudioSafeRatio(it) },
                    onValueChangeFinished = { vm.finishStudioSliderDrag() },
                )
            }
            if (mode == IconTargetMode.DARK && !isCustomActive && !session.hasCustomImage) {
                item(key = "dark_brand_tint") {
                    SwitchPreference(
                        title = "纯白前景自动映射品牌光场色",
                        checked = session.brandTintWhite,
                        enabled = controlsEnabled,
                        onCheckedChange = {
                            vm.updateStudioModeParams(newBrandTintWhite = it)
                        },
                    )
                }
            }
            if (isNormalMode) {
                item(key = "custom_icon_picker_normal") {
                    ArrowPreference(
                        title = "自定义图标图片",
                        endActions = {
                            SummaryEndText(if (session.hasCustomImage) "重新选择" else "从相册选择")
                        },
                        enabled = controlsEnabled,
                        onClick = onPickNormalCustomImage,
                    )
                }
                if (session.hasCustomImage) {
                    item(key = "custom_icon_reset_normal") {
                        ArrowPreference(
                            title = "恢复默认图标源",
                            endActions = { SummaryEndText("使用应用原图") },
                            enabled = controlsEnabled,
                            onClick = { vm.resetStudioCustomImage() },
                        )
                    }
                }
            } else {
                item(key = "custom_icon_switch_root") {
                    SwitchPreference(
                        title = "自定义图标图片",
                        checked = session.customModeEnabled,
                        enabled = controlsEnabled,
                        onCheckedChange = { vm.setStudioCustomModeEnabled(it) },
                    )
                }
            }
        }
    }
}
