package io.github.zopulus.cosicons.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.RoundedCorner
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.layout.BottomSheetDefaults
import io.github.suqi8.coui.kmp.nav.transition.NavMotion
import io.github.suqi8.coui.kmp.nav.transition.NavSettleSpec
import io.github.suqi8.coui.kmp.nav.transition.NavSwipeDirection
import io.github.suqi8.coui.kmp.nav.transition.NavTransition
import io.github.suqi8.coui.kmp.nav.transition.navGraphicsTransition
import io.github.suqi8.coui.kmp.overlay.OverlayBottomSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// 1. Dynamic Peak Refresh Rate Boost + 3s Idle Hardware LTPO Release
// ============================================================================

const val AMBIENT_REFRESH_RATE_IDLE_MS = 3_000L

interface InteractiveRefreshRateHost {
    fun notifyInteractiveMotion()
}

fun Context.notifyInteractiveMotionForRefreshRate() {
    var cursor: Context? = this
    while (cursor != null) {
        if (cursor is InteractiveRefreshRateHost) {
            cursor.notifyInteractiveMotion()
            return
        }
        cursor = (cursor as? ContextWrapper)?.baseContext
    }
}

@Suppress("DEPRECATION")
fun Window.applyColorOSWindowBackground(isDark: Boolean) {
    val bgColor = if (isDark) android.graphics.Color.parseColor("#121212") else android.graphics.Color.parseColor("#F5F6F8")
    setBackgroundDrawable(ColorDrawable(bgColor))
    statusBarColor = android.graphics.Color.TRANSPARENT
    navigationBarColor = android.graphics.Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isStatusBarContrastEnforced = false
        isNavigationBarContrastEnforced = false
    }
}

/**
 * Boosts the window to the highest physical [Display.Mode] supported at the active resolution
 * (e.g. `1272×2772 @ 165.0Hz` `modeId=5` on OnePlus 15) during touch, scroll, and animations.
 */
fun Activity.applyPreferredHighRefreshRate() {
    val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    val display = window.decorView.display ?: dm?.getDisplay(Display.DEFAULT_DISPLAY)
    val currentMode = display?.mode
    val allModes = display?.supportedModes

    var maxRateSameRes = 0f
    var bestModeSameRes: Display.Mode? = null
    var maxRateAny = 0f
    var bestModeAny: Display.Mode? = null

    if (!allModes.isNullOrEmpty()) {
        val currentWidth = currentMode?.physicalWidth ?: -1
        val currentHeight = currentMode?.physicalHeight ?: -1
        for (mode in allModes) {
            val rate = mode.refreshRate
            if (!rate.isFinite() || rate <= 0f) continue
            if (rate > maxRateAny) {
                maxRateAny = rate
                bestModeAny = mode
            }
            if (currentWidth > 0 && currentHeight > 0 &&
                mode.physicalWidth == currentWidth && mode.physicalHeight == currentHeight
            ) {
                if (rate > maxRateSameRes) {
                    maxRateSameRes = rate
                    bestModeSameRes = mode
                }
            }
        }
    }

    val chosenMode = bestModeSameRes ?: bestModeAny
    val preferredRefreshRate = when {
        chosenMode != null -> chosenMode.refreshRate
        else -> display?.refreshRate?.takeIf { it.isFinite() && it > 0f } ?: 0f
    }
    val preferredModeId = chosenMode?.modeId ?: 0

    val attrs = window.attributes
    if (attrs.preferredRefreshRate != preferredRefreshRate || attrs.preferredDisplayModeId != preferredModeId) {
        attrs.preferredRefreshRate = preferredRefreshRate
        attrs.preferredDisplayModeId = preferredModeId
        window.attributes = attrs
    }

    window.decorView.applyFrameRateRecursive(
        if (preferredRefreshRate > 0f) preferredRefreshRate else View.REQUESTED_FRAME_RATE_CATEGORY_HIGH,
    )
}

/**
 * Releases explicit window `preferredDisplayModeId` & View frame-rate votes once touch and
 * animations have settled, allowing ColorOS `OPlusOAManager` to return the panel from `SA`
 * overdrive (`165Hz`) back to `OA` hardware LTPO (`1Hz~120Hz`) on static frames.
 */
fun Activity.releasePreferredHighRefreshRateForLtpo() {
    val attrs = window.attributes
    if (attrs.preferredRefreshRate != 0f || attrs.preferredDisplayModeId != 0) {
        attrs.preferredRefreshRate = 0f
        attrs.preferredDisplayModeId = 0
        window.attributes = attrs
    }
    window.decorView.applyFrameRateRecursive(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT)
}

private fun View.applyFrameRateRecursive(targetFrameRate: Float) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    val current = requestedFrameRate
    val unchanged = current == targetFrameRate || (current.isNaN() && targetFrameRate.isNaN())
    if (!unchanged) {
        requestedFrameRate = targetFrameRate
    }
    if (this is ViewGroup) {
        for (i in 0 until childCount) {
            getChildAt(i)?.applyFrameRateRecursive(targetFrameRate)
        }
    }
}

// ============================================================================
// 2. ColorOS 17 In-App Page Transition & Predictive Back Spec (NeriPlayer 1:1)
// ============================================================================

const val COLOROS_BACK_UNDERLAY_PARALLAX_FRACTION = 0.25f
const val COLOROS_UNDERLAY_DIM_MAX_ALPHA = 0.5f
const val COLOROS_BACK_MAX_DRAG_PROGRESS = 0.999f
const val COLOROS_BACK_OPEN_DURATION_MS = 500
private val COLOROS_FALLBACK_SCREEN_CORNER_RADIUS = 36.dp

const val COLOROS_SPRING_DAMPING_RATIO = 1.0f
const val COLOROS_SPRING_STIFFNESS = 146.0f
const val COLOROS_SPRING_VISIBILITY_THRESHOLD = 0.0025f
private val COLOROS_SPRING_OMEGA = sqrt(COLOROS_SPRING_STIFFNESS)
private const val VELOCITY_STALE_TIMEOUT_MS = 80L

private const val CONTINUOUS_CORNER_EXTENSION = 1.1f
private const val CONTINUOUS_CORNER_CONTROL = 0.643f
private const val MAX_GENERIC_CLIP_AXIS_PX = 8192f

/**
 * Analytical damped-oscillator easing curve (`1 + e^(r*t) * (-cos(w*t) + (r/w)*sin(w*t))`)
 * matching ColorOS 17 programmatic navigation transitions (`response = 0.8f`, `damping = 0.95f`).
 */
class ColorOSSettleEasing(
    response: Float = 0.8f,
    damping: Float = 0.95f,
) : Easing {
    private val r: Double
    private val w: Double
    private val c2: Double

    init {
        val omega = (2.0 * PI) / response.toDouble()
        val dampTerm = damping.toDouble() * 4.0 * PI / response.toDouble()
        w = sqrt((4.0 * omega * omega - dampTerm * dampTerm).coerceAtLeast(1e-6)) / 2.0
        r = -dampTerm / 2.0
        c2 = r / w
    }

    override fun transform(fraction: Float): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        val t = fraction.toDouble()
        val value = 1.0 + exp(r * t) * (-cos(w * t) + c2 * sin(w * t))
        return value.toFloat().coerceIn(0f, 1f)
    }
}

val ColorOSBackEnterEasing: Easing = ColorOSSettleEasing(response = 0.8f, damping = 0.95f)
val ColorOSBackGestureEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

val ColorOSBackSettleSpring: SpringSpec<Float> = spring(
    dampingRatio = COLOROS_SPRING_DAMPING_RATIO,
    stiffness = COLOROS_SPRING_STIFFNESS,
    visibilityThreshold = COLOROS_SPRING_VISIBILITY_THRESHOLD,
)

val ColorOSNavMotion = NavMotion(
    commit = NavSettleSpec.Spring(
        dampingRatio = COLOROS_SPRING_DAMPING_RATIO,
        stiffness = COLOROS_SPRING_STIFFNESS,
        clampOvershoot = true,
    ),
    cancel = NavSettleSpec.Spring(
        dampingRatio = COLOROS_SPRING_DAMPING_RATIO,
        stiffness = COLOROS_SPRING_STIFFNESS,
        clampOvershoot = true,
    ),
    programmatic = NavSettleSpec.Tween(
        durationMillis = COLOROS_BACK_OPEN_DURATION_MS,
        easing = ColorOSBackEnterEasing,
    ),
)

private fun clampColorOSCancelVelocity(rawVelocity: Float, currentProgress: Float): Float {
    if (currentProgress <= 0f || !rawVelocity.isFinite()) return 0f
    return rawVelocity.coerceIn(-COLOROS_SPRING_OMEGA * currentProgress, 0f)
}

private fun colorOSAnchoredProgress(anchor: Float, gestureProgress: Float): Float {
    val safeAnchor = anchor.coerceIn(0f, COLOROS_BACK_MAX_DRAG_PROGRESS)
    val clampedGesture = gestureProgress.coerceIn(0f, COLOROS_BACK_MAX_DRAG_PROGRESS)
    return (safeAnchor + clampedGesture).coerceIn(0f, COLOROS_BACK_MAX_DRAG_PROGRESS)
}

internal class ColorOSGestureVelocityTracker {
    private var lastProgress = Float.NaN
    private var lastTimestampMs = 0L
    private var smoothedVelocity = 0f

    fun reset() {
        lastProgress = Float.NaN
        lastTimestampMs = 0L
        smoothedVelocity = 0f
    }

    fun record(progress: Float, frameTimeMillis: Long = 0L) {
        val nowMs = if (frameTimeMillis > 0L) frameTimeMillis else System.nanoTime() / 1_000_000L
        val clamped = progress.coerceIn(0f, COLOROS_BACK_MAX_DRAG_PROGRESS)
        if (!lastProgress.isNaN() && lastTimestampMs > 0L && nowMs > lastTimestampMs) {
            val dtMs = nowMs - lastTimestampMs
            if (dtMs <= VELOCITY_STALE_TIMEOUT_MS) {
                val instant = (clamped - lastProgress) * 1000f / dtMs.toFloat()
                smoothedVelocity = if (smoothedVelocity == 0f) {
                    instant
                } else {
                    instant * 0.65f + smoothedVelocity * 0.35f
                }
            } else {
                smoothedVelocity = 0f
            }
        }
        lastProgress = clamped
        lastTimestampMs = nowMs
    }

    fun consumeReleaseVelocity(frameTimeMillis: Long = 0L): Float {
        val nowMs = if (frameTimeMillis > 0L) frameTimeMillis else System.nanoTime() / 1_000_000L
        val velocity = if (lastTimestampMs > 0L && nowMs - lastTimestampMs > VELOCITY_STALE_TIMEOUT_MS) {
            0f
        } else {
            smoothedVelocity
        }
        reset()
        return velocity
    }
}

private fun supportsContinuousCornerOutline(width: Float, height: Float): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        width < MAX_GENERIC_CLIP_AXIS_PX && height < MAX_GENERIC_CLIP_AXIS_PX

private fun Path.addContinuousRoundRect(
    width: Float,
    height: Float,
    topLeft: Float,
    topRight: Float,
    bottomRight: Float,
    bottomLeft: Float,
    extension: Float = CONTINUOUS_CORNER_EXTENSION,
    control: Float = CONTINUOUS_CORNER_CONTROL,
) {
    if (width <= 0f || height <= 0f) return
    val halfMin = min(width, height) * 0.5f
    val ext = extension.coerceIn(1f, 2f)
    fun tile(radius: Float) = max(0f, radius * ext).coerceAtMost(halfMin)
    val tl = tile(topLeft)
    val tr = tile(topRight)
    val br = tile(bottomRight)
    val bl = tile(bottomLeft)
    val handle = 1f - control
    moveTo(tl, 0f)
    lineTo(width - tr, 0f)
    cubicTo(width - tr * handle, 0f, width, tr * handle, width, tr)
    lineTo(width, height - br)
    cubicTo(width, height - br * handle, width - br * handle, height, width - br, height)
    lineTo(bl, height)
    cubicTo(bl * handle, height, 0f, height - bl * handle, 0f, height - bl)
    lineTo(0f, tl)
    cubicTo(0f, tl * handle, tl * handle, 0f, tl, 0f)
    close()
}

private fun shouldClipColorOSLeadingTranslation(
    translationX: Float,
    widthPx: Float,
    isRtl: Boolean,
): Boolean {
    if (widthPx <= 1f) return false
    val forwardShift = if (isRtl) -translationX else translationX
    return forwardShift >= 0.5f && forwardShift < widthPx - 0.5f
}

@Immutable
private class ColorOSLeadingCornerShape(
    private val topLeftPx: Float,
    private val topRightPx: Float,
    private val bottomRightPx: Float,
    private val bottomLeftPx: Float,
) : Shape {
    private var cachedWidth = Float.NaN
    private var cachedHeight = Float.NaN
    private var cachedDirection: LayoutDirection? = null
    private var cachedOutline: Outline? = null

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val existing = cachedOutline
        if (existing != null &&
            size.width == cachedWidth &&
            size.height == cachedHeight &&
            layoutDirection == cachedDirection
        ) {
            return existing
        }
        val ltr = layoutDirection == LayoutDirection.Ltr
        val tl = if (ltr) topLeftPx else 0f
        val bl = if (ltr) bottomLeftPx else 0f
        val tr = if (ltr) 0f else topRightPx
        val br = if (ltr) 0f else bottomRightPx
        val built = when {
            tl + tr + br + bl <= 0.5f -> Outline.Rectangle(size.toRect())
            !supportsContinuousCornerOutline(size.width, size.height) -> Outline.Rounded(
                RoundRect(
                    rect = size.toRect(),
                    topLeft = CornerRadius(tl),
                    topRight = CornerRadius(tr),
                    bottomRight = CornerRadius(br),
                    bottomLeft = CornerRadius(bl),
                ),
            )
            else -> Outline.Generic(
                Path().apply {
                    addContinuousRoundRect(
                        width = size.width,
                        height = size.height,
                        topLeft = tl,
                        topRight = tr,
                        bottomRight = br,
                        bottomLeft = bl,
                    )
                },
            )
        }
        cachedWidth = size.width
        cachedHeight = size.height
        cachedDirection = layoutDirection
        cachedOutline = built
        return built
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ColorOSLeadingCornerShape) return false
        return topLeftPx == other.topLeftPx &&
            topRightPx == other.topRightPx &&
            bottomRightPx == other.bottomRightPx &&
            bottomLeftPx == other.bottomLeftPx
    }

    override fun hashCode(): Int {
        var result = topLeftPx.hashCode()
        result = 31 * result + topRightPx.hashCode()
        result = 31 * result + bottomRightPx.hashCode()
        result = 31 * result + bottomLeftPx.hashCode()
        return result
    }
}

private data class FrameworkCornerRadiiPx(val topPx: Int?, val bottomPx: Int?)

@Volatile
private var cachedFrameworkCornerRadii: FrameworkCornerRadiiPx? = null

private fun queryFrameworkCornerRadiusPx(context: Context, resName: String): Int {
    val id = context.resources.getIdentifier(resName, "dimen", "android")
    return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
}

private fun resolveFrameworkCornerRadiiPx(context: Context): FrameworkCornerRadiiPx {
    cachedFrameworkCornerRadii?.let { return it }
    val genericPx = queryFrameworkCornerRadiusPx(context, "rounded_corner_radius")
    val topPx = queryFrameworkCornerRadiusPx(context, "rounded_corner_radius_top")
        .takeIf { it > 0 } ?: genericPx.takeIf { it > 0 }
    val bottomPx = queryFrameworkCornerRadiusPx(context, "rounded_corner_radius_bottom")
        .takeIf { it > 0 } ?: genericPx.takeIf { it > 0 }
    return FrameworkCornerRadiiPx(topPx, bottomPx).also { cachedFrameworkCornerRadii = it }
}

@Composable
fun rememberColorOSLeadingCornerShape(): Shape {
    val context = LocalContext.current
    val density = LocalDensity.current
    val rootWindowInsets = LocalView.current.rootWindowInsets
    val fallbackPx = with(density) { COLOROS_FALLBACK_SCREEN_CORNER_RADIUS.toPx() }
    val frameworkRadii = remember(context) { resolveFrameworkCornerRadiiPx(context) }

    var tl = frameworkRadii.topPx?.toFloat() ?: fallbackPx
    var tr = frameworkRadii.topPx?.toFloat() ?: fallbackPx
    var br = frameworkRadii.bottomPx?.toFloat() ?: fallbackPx
    var bl = frameworkRadii.bottomPx?.toFloat() ?: fallbackPx

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rootWindowInsets != null) {
        rootWindowInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
            ?.radius?.takeIf { it > 0 }?.let { tl = it.toFloat() }
        rootWindowInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)
            ?.radius?.takeIf { it > 0 }?.let { tr = it.toFloat() }
        rootWindowInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)
            ?.radius?.takeIf { it > 0 }?.let { br = it.toFloat() }
        rootWindowInsets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)
            ?.radius?.takeIf { it > 0 }?.let { bl = it.toFloat() }
    }

    return remember(tl, tr, br, bl) {
        ColorOSLeadingCornerShape(
            topLeftPx = tl,
            topRightPx = tr,
            bottomRightPx = br,
            bottomLeftPx = bl,
        )
    }
}

/**
 * Exact NeriPlayer ColorOS 17 in-app page transition:
 * - Foreground translates `0% -> +100%` (`-100%` in RTL) at `scale = 1.0f`, `translationY = 0f`,
 *   `shadowElevation = 0f`, clipping ONLY its leading edge to physical display bezel curvature.
 * - Underlay translates `-25% -> 0%` at `scale = 1.0f`, `alpha = 1.0f` under a `0.5f * coverProgress` black scrim.
 * - Settles via `ColorOSNavMotion` (`1.0f / 146.0f` spring for commit & cancel, `500ms` damped oscillator for push/pop).
 */
@Composable
fun rememberColorOSNavTransition(): NavTransition {
    val context = LocalContext.current
    val leadingCornerShape = rememberColorOSLeadingCornerShape()
    return remember(context, leadingCornerShape) {
        navGraphicsTransition(
            dismissDirection = NavSwipeDirection.None,
            motion = ColorOSNavMotion,
            scrim = { scope -> scope.relativeDepth.coerceIn(0f, 1f) },
        ) { scope ->
            if (scope.gesture != null) {
                context.notifyInteractiveMotionForRefreshRate()
            }
            val widthPx = size.width.coerceAtLeast(1f)
            val isRtl = scope.layoutDirection == LayoutDirection.Rtl
            val dir = if (isRtl) -1f else 1f
            val rel = scope.relativeDepth

            transformOrigin = TransformOrigin.Center
            scaleX = 1f
            scaleY = 1f
            translationY = 0f
            alpha = 1f
            shadowElevation = 0f

            if (rel <= 0f) {
                val slide = (-rel).coerceIn(0f, 1f)
                val tx = dir * widthPx * slide
                translationX = tx
                if (shouldClipColorOSLeadingTranslation(tx, widthPx, isRtl)) {
                    shape = leadingCornerShape
                    clip = true
                } else {
                    clip = false
                }
            } else {
                val coverProgress = rel.coerceIn(0f, 1f)
                translationX = -dir * widthPx * COLOROS_BACK_UNDERLAY_PARALLAX_FRACTION * coverProgress
                clip = false
            }
        }
    }
}

// ============================================================================
// 3. NeriPlayer Bottom Sheet Predictive Back (MoreOptionsSheetPredictiveBack 1:1)
// ============================================================================

private val SheetBackMaxWidthReduction = 48.dp
private val SheetBackMaxHeightReduction = 24.dp
private val SheetBackMaxEdgeShift = 10.dp

private fun sheetBackScale(fraction: Float, sizePx: Float, reductionPx: Float): Float =
    if (sizePx > 0f) 1f - min(reductionPx, sizePx) * fraction / sizePx else 1f

@Stable
class PredictiveDismissState {
    var progress by mutableFloatStateOf(0f)
        internal set
    var swipeEdge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
        internal set
    var isDragging by mutableStateOf(false)
        internal set

    internal var settleJob: Job? = null
    internal val velocityTracker = ColorOSGestureVelocityTracker()

    fun reset() {
        settleJob?.cancel()
        settleJob = null
        velocityTracker.reset()
        isDragging = false
        progress = 0f
    }
}

@Composable
fun rememberPredictiveDismissState(): PredictiveDismissState = remember { PredictiveDismissState() }

@Composable
fun PredictiveDismissHandler(
    state: PredictiveDismissState,
    enabled: Boolean = true,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(state, enabled) {
        if (enabled) {
            if (!state.isDragging && state.settleJob?.isActive != true && state.progress > 0f) {
                state.reset()
            }
        } else if (!state.isDragging && state.settleJob?.isActive != true && state.progress > 0f) {
            delay(450L)
            if (!state.isDragging && state.settleJob?.isActive != true) {
                state.reset()
            }
        }
    }

    PredictiveBackHandler(enabled = enabled) { events ->
        context.notifyInteractiveMotionForRefreshRate()
        val resumeAnchor = if (state.settleJob?.isActive == true) {
            state.progress.coerceIn(0f, COLOROS_BACK_MAX_DRAG_PROGRESS)
        } else {
            0f
        }
        state.settleJob?.cancel()
        state.settleJob = null
        state.velocityTracker.reset()
        if (resumeAnchor <= 0f) {
            state.progress = 0f
        }
        try {
            events.collect { event ->
                state.isDragging = true
                state.swipeEdge = event.swipeEdge
                state.velocityTracker.record(event.progress)
                state.progress = colorOSAnchoredProgress(resumeAnchor, event.progress)
            }
            state.isDragging = false
            state.velocityTracker.reset()
            currentOnDismiss()
        } catch (cancelled: CancellationException) {
            state.isDragging = false
            val startProgress = state.progress.coerceIn(0f, COLOROS_BACK_MAX_DRAG_PROGRESS)
            val cancelVelocity = clampColorOSCancelVelocity(
                state.velocityTracker.consumeReleaseVelocity(),
                startProgress,
            )
            if (startProgress > COLOROS_SPRING_VISIBILITY_THRESHOLD) {
                state.settleJob = scope.launch {
                    val anim = Animatable(startProgress)
                    anim.updateBounds(lowerBound = 0f, upperBound = 1f)
                    anim.animateTo(
                        targetValue = 0f,
                        animationSpec = ColorOSBackSettleSpring,
                        initialVelocity = cancelVelocity,
                    ) {
                        state.progress = value.coerceIn(0f, 1f)
                    }
                    state.progress = 0f
                }
            } else {
                state.reset()
            }
            throw cancelled
        }
    }
}

/**
 * Root registrar mounted AFTER the root [io.github.suqi8.coui.kmp.basic.Scaffold]'s `COUIPopupHost`
 * so bottom-sheet [PredictiveDismissHandler]s always sit above `COUIPopupHost`'s static back handler.
 */
@Stable
class RootSheetBackHost {
    internal class Entry(
        val state: PredictiveDismissState,
    ) {
        var enabled by mutableStateOf(false)
        var onDismiss by mutableStateOf({})
    }

    private val entries = mutableStateListOf<Entry>()

    internal fun register(entry: Entry) { entries.add(entry) }
    internal fun unregister(entry: Entry) { entries.remove(entry) }

    @Composable
    fun RenderHandlers() {
        entries.forEach { entry ->
            key(entry) {
                PredictiveDismissHandler(
                    state = entry.state,
                    enabled = entry.enabled,
                    onDismiss = { entry.onDismiss() },
                )
            }
        }
    }
}

val LocalRootSheetBackHost = staticCompositionLocalOf<RootSheetBackHost?> { null }

/**
 * COUI [OverlayBottomSheet] augmented with NeriPlayer's exact ColorOS 17 sheet predictive back:
 * - `-48.dp` width & `-24.dp` height compression along `ColorOSBackGestureEasing`
 * - `10.dp` horizontal shift away from the swiped edge (`EDGE_RIGHT -> -10.dp`, `EDGE_LEFT -> +10.dp`)
 * - Bottom-anchored `TransformOrigin(0.5f, 1f)` + inner content aspect-ratio compensation (`scaleY = scaleX / scaleY`)
 * - `ColorOSBackSettleSpring` (`1.0f / 146.0f`) cancel snap-back with velocity clamping & mid-spring re-grab.
 */
@Composable
fun CouiPredictiveBottomSheet(
    show: Boolean,
    title: String?,
    onDismissRequest: () -> Unit,
    allowDismiss: Boolean = true,
    backgroundModifier: Modifier = Modifier,
    backgroundColor: Color = BottomSheetDefaults.backgroundColor(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dismissState = rememberPredictiveDismissState()
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val rootHost = LocalRootSheetBackHost.current

    LaunchedEffect(show) {
        if (show) {
            dismissState.reset()
            context.notifyInteractiveMotionForRefreshRate()
        } else if (dismissState.progress > 0f) {
            delay(450L)
            dismissState.reset()
        }
    }

    if (rootHost != null) {
        if (show) {
            val entry = remember(dismissState) { RootSheetBackHost.Entry(dismissState) }
            SideEffect {
                entry.enabled = allowDismiss
                entry.onDismiss = onDismissRequest
            }
            DisposableEffect(rootHost, entry) {
                rootHost.register(entry)
                onDispose {
                    entry.enabled = false
                    rootHost.unregister(entry)
                }
            }
        }
    } else {
        PredictiveDismissHandler(
            state = dismissState,
            enabled = show && allowDismiss,
            onDismiss = onDismissRequest,
        )
    }

    OverlayBottomSheet(
        show = show,
        modifier = Modifier
            .onSizeChanged { containerSize = it }
            .graphicsLayer {
                val fraction = ColorOSBackGestureEasing.transform(dismissState.progress.coerceIn(0f, 1f))
                if (fraction > 0f) {
                    scaleX = sheetBackScale(fraction, size.width, SheetBackMaxWidthReduction.toPx())
                    scaleY = sheetBackScale(fraction, size.height, SheetBackMaxHeightReduction.toPx())
                    val edgeDirection = if (dismissState.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    translationX = edgeDirection * SheetBackMaxEdgeShift.toPx() * fraction
                }
            },
        backgroundModifier = backgroundModifier,
        backgroundColor = backgroundColor,
        title = title,
        allowDismiss = allowDismiss,
        enablePullUp = false,
        onDismissRequest = {
            if (allowDismiss) onDismissRequest()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val fraction = ColorOSBackGestureEasing.transform(dismissState.progress.coerceIn(0f, 1f))
                    if (fraction > 0f) {
                        val sheetScaleX = sheetBackScale(
                            fraction,
                            containerSize.width.toFloat(),
                            SheetBackMaxWidthReduction.toPx(),
                        )
                        val sheetScaleY = sheetBackScale(
                            fraction,
                            containerSize.height.toFloat(),
                            SheetBackMaxHeightReduction.toPx(),
                        )
                        // 容器横纵缩放不同，统一补偿内容让文字与图标最终等比缩放（与 NeriPlayer 完全一致）
                        scaleY = if (sheetScaleY != 0f) sheetScaleX / sheetScaleY else 1f
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                },
        ) {
            content()
        }
    }
}
