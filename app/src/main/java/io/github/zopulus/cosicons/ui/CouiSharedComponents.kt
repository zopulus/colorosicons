@file:OptIn(ExperimentalScrollBarApi::class)

package io.github.zopulus.cosicons.ui

import android.content.Context
import android.database.ContentObserver
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.graphics.PathParser
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.basic.CardListPosition
import io.github.suqi8.coui.kmp.basic.Checkbox
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.PopupPositionProvider
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.ScrollBehavior
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.basic.TopAppBarDefaults
import io.github.suqi8.coui.kmp.basic.TopAppBarSearchState
import io.github.suqi8.coui.kmp.basic.VerticalScrollBar
import io.github.suqi8.coui.kmp.basic.cardListPositionOf
import io.github.suqi8.coui.kmp.basic.glowScrollOffsetPx
import io.github.suqi8.coui.kmp.basic.rememberScrollBarAdapter
import io.github.suqi8.coui.kmp.blur.Backdrop
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.MaterialBlendMode
import io.github.suqi8.coui.kmp.blur.MaterialBlurStyle
import io.github.suqi8.coui.kmp.blur.TopAppBarGlow
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiMaterialBlur
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.LocalPopupMaterialBlur
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.effect.MaterialBackdropSpec
import io.github.suqi8.coui.kmp.effect.MaterialBlurBlendMode
import io.github.suqi8.coui.kmp.effect.MaterialBlurProvider
import io.github.suqi8.coui.kmp.effect.MaterialBlurSpec
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.basic.ArrowRight
import io.github.suqi8.coui.kmp.icon.extended.Back
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.interfaces.ExperimentalScrollBarApi
import io.github.suqi8.coui.kmp.overlay.OverlayListPopup
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.utils.overScrollVertical
import io.github.suqi8.coui.kmp.utils.rememberCOUIFlingBehavior
import io.github.suqi8.coui.kmp.utils.scrollEndHaptic
import io.github.zopulus.cosicons.MainViewModel
import io.github.zopulus.cosicons.R
import io.github.zopulus.cosicons.core.AppIconEntry
import io.github.zopulus.cosicons.core.IconPackCornerPreset
import io.github.zopulus.cosicons.core.WorkMode

/**
 * Optically centered [TextStyle] for COUI [SegmentButton] items mixing Chinese (`暗色`, `莫奈`)
 * and uppercase Latin (`ART+`), trimming uneven CJK font ascent/descent padding.
 */
val CouiCenteredSegmentTextStyle = TextStyle(
    fontSize = 14.sp,
    fontWeight = FontWeight.Medium,
    lineHeight = 18.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/**
 * Holds system-synchronized icon shapes decoded directly from ColorOS 17's live
 * `key_ux_icon_config` ([android.app.OplusUxIconConfigParser]) with fallback to
 * [AdaptiveIconDrawable.getIconMask], ensuring Dark, ART+, Monet, and Original previews
 * all match the exact active desktop icon shape (Circle, Squircle, Square, Pebble, or Custom).
 */
@Immutable
data class SystemIconShapes(
    val icon1x1: Shape,
    val cornerFraction: Float,
) {
    private val isCircular: Boolean get() = cornerFraction >= 0.46f

    fun capsuleShapeFor(shortSide: Dp): Shape = if (isCircular) {
        RoundedCornerShape(percent = 50)
    } else {
        SquircleShape(cornerRadius = (shortSide * cornerFraction).coerceAtLeast(2.dp))
    }

    fun large2x2ShapeFor(cell: Dp): Shape = if (isCircular) {
        RoundedCornerShape(size = cell * 0.50f)
    } else {
        SquircleShape(cornerRadius = (cell * cornerFraction * 1.22f).coerceAtLeast(3.dp))
    }
}

private var _couiAiSparkleIcon: ImageVector? = null

/**
 * Outlined ColorOS 17 AI Sparkle icon matched to [COUIIcons.GridView] and [COUIIcons.Settings]
 * (`24×24` viewport, `1.4f` rounded stroke, `[3..21]` optical bounds).
 */
val CouiAiSparkleIcon: ImageVector
    get() {
        _couiAiSparkleIcon?.let { return it }
        return ImageVector.Builder(
            name = "CouiAiSparkle",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(
                    "M10.4,5.2C10.72,9.62 13.58,12.48 18.0,12.8C13.58,13.12 10.72,15.98 10.4,20.4C10.08,15.98 7.22,13.12 2.8,12.8C7.22,12.48 10.08,9.62 10.4,5.2Z",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes(
                    "M18.1,2.8C18.26,4.55 19.45,5.74 21.2,5.9C19.45,6.06 18.26,7.25 18.1,9.0C17.94,7.25 16.75,6.06 15.0,5.9C16.75,5.74 17.94,4.55 18.1,2.8Z",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.35f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build().also { _couiAiSparkleIcon = it }
    }

private var _couiExportModuleIcon: ImageVector? = null

/**
 * Outlined ColorOS 17 Export icon matched to [COUIIcons.Download] and [COUIIcons.Ok]
 * (`24×24` viewport, `1.45f` rounded stroke).
 */
val CouiExportModuleIcon: ImageVector
    get() {
        _couiExportModuleIcon?.let { return it }
        return ImageVector.Builder(
            name = "CouiExportModule",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(
                    "M4.5,15.0V17.5C4.5,18.88 5.62,20.0 7.0,20.0H17.0C18.38,20.0 19.5,18.88 19.5,17.5V15.0",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M12.0,15.2V4.2"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M8.0,8.2L12.0,4.2L16.0,8.2"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build().also { _couiExportModuleIcon = it }
    }

private var _couiAddModuleIcon: ImageVector? = null

/**
 * Outlined ColorOS 17 Add-to-Module icon matched to [COUIIcons.Download] and [COUIIcons.Ok]
 * (`24×24` viewport, `1.45f` rounded stroke: bottom tray + centered plus).
 */
val CouiAddModuleIcon: ImageVector
    get() {
        _couiAddModuleIcon?.let { return it }
        return ImageVector.Builder(
            name = "CouiAddModule",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(
                    "M4.5,14.8V17.5C4.5,18.88 5.62,20.0 7.0,20.0H17.0C18.38,20.0 19.5,18.88 19.5,17.5V14.8",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M12.0,4.5V13.5"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M7.5,9.0H16.5"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build().also { _couiAddModuleIcon = it }
    }

private var _couiInstallPackIcon: ImageVector? = null

/**
 * Outlined ColorOS 17 Install / Update Icon Pack icon (`24×24` viewport, `1.45f` rounded stroke:
 * bottom tray + downward arrow).
 */
val CouiInstallPackIcon: ImageVector
    get() {
        _couiInstallPackIcon?.let { return it }
        return ImageVector.Builder(
            name = "CouiInstallPack",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(
                    "M4.5,15.0V17.5C4.5,18.88 5.62,20.0 7.0,20.0H17.0C18.38,20.0 19.5,18.88 19.5,17.5V15.0",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M12.0,4.2V14.5"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M8.2,10.7L12.0,14.5L15.8,10.7"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build().also { _couiInstallPackIcon = it }
    }

private var _couiInfoCircleIcon: ImageVector? = null

/**
 * Outlined ColorOS 17 Info Circle (`ⓘ`) icon (`24×24` viewport, `1.5f` rounded stroke).
 */
val CouiInfoCircleIcon: ImageVector
    get() {
        _couiInfoCircleIcon?.let { return it }
        return ImageVector.Builder(
            name = "CouiInfoCircle",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(
                    "M12.0,3.2C16.86,3.2 20.8,7.14 20.8,12.0C20.8,16.86 16.86,20.8 12.0,20.8C7.14,20.8 3.2,16.86 3.2,12.0C3.2,7.14 7.14,3.2 12.0,3.2Z",
                ),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M12.0,11.2V16.2"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes("M12.0,7.9H12.02"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build().also { _couiInfoCircleIcon = it }
    }

@Immutable
private class NormalizedSystemMaskShape(
    private val unitPath: Path,
    private val pathKey: String? = null,
) : Shape {
    private val cacheSizes = arrayOfNulls<Size>(4)
    private val cacheOutlines = arrayOfNulls<Outline>(4)
    private var cacheSlot = 0

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        synchronized(cacheSizes) {
            for (i in cacheSizes.indices) {
                if (cacheSizes[i] == size) {
                    cacheOutlines[i]?.let { return it }
                }
            }
        }
        val scaled = Path()
        val matrix = Matrix().apply {
            setScale(size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        }
        unitPath.transform(matrix, scaled)
        return Outline.Generic(scaled.asComposePath()).also { outline ->
            synchronized(cacheSizes) {
                cacheSizes[cacheSlot] = size
                cacheOutlines[cacheSlot] = outline
                cacheSlot = (cacheSlot + 1) and 3
            }
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NormalizedSystemMaskShape) return false
        return if (pathKey != null && other.pathKey != null) {
            pathKey == other.pathKey
        } else {
            unitPath === other.unitPath
        }
    }

    override fun hashCode(): Int = pathKey?.hashCode() ?: System.identityHashCode(unitPath)
}

@Immutable
private class FractionalSquircleShape(
    private val fractionOfMinSide: Float,
) : Shape {
    private val cacheSizes = arrayOfNulls<Size>(4)
    private val cacheOutlines = arrayOfNulls<Outline>(4)
    private var cacheSlot = 0

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        synchronized(cacheSizes) {
            for (i in cacheSizes.indices) {
                if (cacheSizes[i] == size) {
                    cacheOutlines[i]?.let { return it }
                }
            }
        }
        val minSide = minOf(size.width, size.height).coerceAtLeast(1f)
        val radiusDp = with(density) { (minSide * fractionOfMinSide).toDp() }
        return SquircleShape(cornerRadius = radiusDp).createOutline(size, layoutDirection, density).also { outline ->
            synchronized(cacheSizes) {
                cacheSizes[cacheSlot] = size
                cacheOutlines[cacheSlot] = outline
                cacheSlot = (cacheSlot + 1) and 3
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is FractionalSquircleShape && fractionOfMinSide == other.fractionOfMinSide)

    override fun hashCode(): Int = fractionOfMinSide.hashCode()
}

private fun buildShapesFromPath(rawMask: Path, pathKey: String? = null): SystemIconShapes? {
    val bounds = RectF()
    if (!rawMask.isEmpty) {
        rawMask.computeBounds(bounds, true)
    }
    if (bounds.width() <= 1f || bounds.height() <= 1f) return null

    val unitPath = Path()
    val normMatrix = Matrix().apply {
        postTranslate(-bounds.left, -bounds.top)
        postScale(1f / bounds.width(), 1f / bounds.height())
    }
    rawMask.transform(normMatrix, unitPath)

    val probeScale = 200
    val probePath = Path()
    unitPath.transform(Matrix().apply { setScale(probeScale.toFloat(), probeScale.toFloat()) }, probePath)
    val region = Region().apply {
        setPath(probePath, Region(0, 0, probeScale, probeScale))
    }
    var hitDiag = 0
    for (d in 0 until probeScale / 2) {
        if (region.contains(d, d)) {
            hitDiag = d
            break
        }
    }
    val diagNorm = hitDiag.toFloat() / probeScale.toFloat()
    val cornerFraction = (diagNorm / 0.2928932f).coerceIn(0.04f, 0.50f)
    val circular = cornerFraction >= 0.46f

    return SystemIconShapes(
        icon1x1 = if (circular) CircleShape else NormalizedSystemMaskShape(unitPath, pathKey),
        cornerFraction = cornerFraction,
    )
}

private fun buildShapesFromCornerFraction(rawFraction: Float): SystemIconShapes {
    val cf = rawFraction.coerceIn(0.03f, 0.50f)
    val circular = cf >= 0.46f
    if (circular) {
        return SystemIconShapes(
            icon1x1 = CircleShape,
            cornerFraction = 0.50f,
        )
    }
    return SystemIconShapes(
        icon1x1 = FractionalSquircleShape(cf),
        cornerFraction = cf,
    )
}

/**
 * Decodes ColorOS 17's 64-bit packed `Settings.System["key_ux_icon_config"]` bitfield
 * matching `android.app.OplusUxIconConfigParser.parseConfig` & `parseCustomPlusConfig`:
 * - `[7:4]`   = `theme`
 * - `[15:12]` = `iconShape` (`0` = corner-radius slider on `150×150` box, `1..4` = polygon/pebble presets)
 * - `[59:48]` = `iconRadius` (`0..75` on `150f` reference box; `>= 75` = Circle, `0x100` flag = preset path)
 */
private fun resolveColorOsUxIconShapes(context: Context): SystemIconShapes? {
    val cfg = runCatching {
        Settings.System.getLong(context.contentResolver, "key_ux_icon_config")
    }.getOrDefault(-1L)
    if (cfg == -1L || cfg == 0L) return null

    val res = context.resources
    val theme = ((cfg ushr 4) and 0xFL).toInt()
    if (theme == 5) {
        return buildShapesFromCornerFraction(0.25f)
    }

    val commonThemes = runCatching { res.getIntArray(0x0c070027) }.getOrNull()
    val themeIdx = commonThemes?.indexOf(theme) ?: if (theme == 3) 0 else -1

    // Material square preset (commonThemes[1], 8f corner on 150f box)
    if (themeIdx == 1) {
        return buildShapesFromCornerFraction(8f / 150f)
    }

    // Pebble preset (commonThemes[2], path from oplus commonStylePathArray)
    if (themeIdx == 2) {
        val stylePaths = runCatching { res.getStringArray(0x0c070024) }.getOrNull()
            ?: runCatching { res.getStringArray(0x0c070005) }.getOrNull()
        val pebbleData = stylePaths?.getOrNull(2)
        if (!pebbleData.isNullOrBlank()) {
            runCatching { PathParser.createPathFromPathData(pebbleData) }.getOrNull()
                ?.let { buildShapesFromPath(it, pebbleData) }
                ?.let { return it }
        }
    }

    // Custom (themeIdx == 0 / themeIdx == 5 / theme == 3) or Default/Simple (themeIdx >= 3)
    val iconShape = if (themeIdx == 0 || themeIdx == 5 || (commonThemes == null && theme == 3)) {
        ((cfg ushr 12) and 0xFL).toInt()
    } else {
        0
    }

    if (iconShape in 1..4) {
        val presetResId = when (iconShape) {
            1 -> 0x0c0400d1
            2 -> 0x0c0400d2
            3 -> 0x0c0400d3
            else -> 0x0c0400d5
        }
        val pathStr = runCatching { res.getString(presetResId) }.getOrNull()
        if (!pathStr.isNullOrBlank()) {
            runCatching { PathParser.createPathFromPathData(pathStr) }.getOrNull()
                ?.let { buildShapesFromPath(it, pathStr) }
                ?.let { return it }
        }
    }

    val rawRadius = ((cfg ushr 48) and 0xFFFL).toInt()
    if ((rawRadius and 0xF00) == 0x100) {
        val specialStr = runCatching { res.getString(0x0c040243) }.getOrNull()
        if (!specialStr.isNullOrBlank()) {
            runCatching { PathParser.createPathFromPathData(specialStr) }.getOrNull()
                ?.let { buildShapesFromPath(it, specialStr) }
                ?.let { return it }
        }
    }

    val radiusOn150 = (rawRadius and 0xFF)
    if (radiusOn150 >= 75) {
        return SystemIconShapes(
            icon1x1 = CircleShape,
            cornerFraction = 0.50f,
        )
    }
    if (radiusOn150 in 1..74) {
        return buildShapesFromCornerFraction(radiusOn150.toFloat() / 150f)
    }
    // radiusOn150 == 0 in Custom mode means sharpest square preset (~3% micro-chamfer on ColorOS)
    if (themeIdx == 0 || theme == 3) {
        return buildShapesFromCornerFraction(0.04f)
    }
    return null
}

private fun resolveSystemIconShapes(context: Context): SystemIconShapes {
    resolveColorOsUxIconShapes(context)?.let { return it }

    val maskSize = 300
    val rawMask: Path? = runCatching {
        val pm = context.packageManager
        val appDrawable = runCatching { pm.getApplicationIcon(context.packageName) }.getOrNull()
        val adaptive = (appDrawable as? AdaptiveIconDrawable)
            ?: AdaptiveIconDrawable(
                ColorDrawable(android.graphics.Color.WHITE),
                ColorDrawable(android.graphics.Color.WHITE),
            )
        adaptive.setBounds(0, 0, maskSize, maskSize)
        adaptive.iconMask?.let { Path(it) }
    }.getOrNull()

    if (rawMask != null) {
        buildShapesFromPath(rawMask)?.let { return it }
    }

    return buildShapesFromCornerFraction(0.25f)
}

private val LocalIconWorkMode = staticCompositionLocalOf { WorkMode.NORMAL }
private val LocalSystemIconShapes = staticCompositionLocalOf<SystemIconShapes?> { null }

@Composable
private fun computeSystemIconShapesLive(): SystemIconShapes {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshGeneration by remember(context) { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner, context) {
        val cr = context.contentResolver
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshGeneration++
            }
        }
        runCatching {
            val uri = Settings.System.getUriFor("key_ux_icon_config")
            if (uri != null) {
                cr.registerContentObserver(uri, false, contentObserver)
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshGeneration++
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            runCatching { cr.unregisterContentObserver(contentObserver) }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }
    val shapes by produceState(
        initialValue = remember { buildShapesFromCornerFraction(0.25f) },
        context, refreshGeneration,
    ) {
        value = withContext(Dispatchers.IO) { resolveSystemIconShapes(context) }
    }
    return shapes
}

fun iconShapesForPackPreset(preset: IconPackCornerPreset): SystemIconShapes {
    if (preset == IconPackCornerPreset.CIRCLE) {
        return SystemIconShapes(
            icon1x1 = CircleShape,
            cornerFraction = 0.50f,
        )
    }
    val parsed = runCatching { PathParser.createPathFromPathData(preset.svgPath150) }.getOrNull()
    if (parsed != null) {
        buildShapesFromPath(parsed, preset.svgPath150)?.let { return it }
    }
    return buildShapesFromCornerFraction(0.24f)
}

@Composable
fun ProvideSystemIconShapes(
    workMode: WorkMode = WorkMode.ROOT,
    packCornerPreset: IconPackCornerPreset = IconPackCornerPreset.ROUNDED_RECT,
    content: @Composable () -> Unit,
) {
    val shapes = if (workMode == WorkMode.NORMAL) {
        remember(packCornerPreset) { iconShapesForPackPreset(packCornerPreset) }
    } else {
        computeSystemIconShapesLive()
    }
    CompositionLocalProvider(LocalSystemIconShapes provides shapes, LocalIconWorkMode provides workMode, content = content)
}

@Composable
fun rememberSystemIconShapes(): SystemIconShapes {
    LocalSystemIconShapes.current?.let { return it }
    return computeSystemIconShapesLive()
}

val LocalCouiPageBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

@Immutable
class CouiPanelBlur(
    val backgroundModifier: Modifier,
    val backgroundColor: Color,
)

@Composable
fun rememberCouiBlurBackdrop(): LayerBackdrop? {
    if (!isRuntimeShaderSupported()) return null
    val bgColor = COUITheme.colorScheme.backgroundWithCard
    return rememberLayerBackdrop {
        drawRect(bgColor)
        drawContent()
    }
}

@Composable
fun rememberCouiMaterialBackdropProvider(backdrop: Backdrop?): MaterialBackdropProvider? {
    val supported = isRuntimeShaderSupported()
    return remember(backdrop, supported) {
        if (supported && backdrop != null) {
            MaterialBackdropProvider { spec, shape ->
                Modifier.couiViewBlur(backdrop = backdrop, style = spec.toViewBlurStyle(), shape = shape)
            }
        } else {
            null
        }
    }
}

@Composable
fun rememberCouiPopupMaterialBlur(backdrop: Backdrop?): MaterialBlurProvider? {
    val supported = isRuntimeShaderSupported()
    return remember(backdrop, supported) {
        if (supported && backdrop != null) {
            MaterialBlurProvider { spec, shape ->
                Modifier.couiMaterialBlur(backdrop = backdrop, style = spec.toMaterialBlurStyle(), shape = shape)
            }
        } else {
            null
        }
    }
}

@Composable
fun rememberCouiPanelBlur(style: (isDark: Boolean) -> MaterialBlurStyle): CouiPanelBlur? {
    val backdrop = LocalCouiPageBackdrop.current
    if (backdrop == null || !isRuntimeShaderSupported()) return null
    val isDark = COUITheme.colorScheme.isDark
    return CouiPanelBlur(
        backgroundModifier = Modifier.couiMaterialBlur(backdrop = backdrop, style = style(isDark)),
        backgroundColor = Color.Transparent,
    )
}

private fun MaterialBackdropSpec.toViewBlurStyle(): ViewBlurStyle = ViewBlurStyle(
    blurRadiusPx = blurRadiusPx,
    layer1 = layer1,
    mode1 = mode1,
    layer2 = layer2,
    mode2 = mode2,
)

private fun MaterialBlurSpec.toMaterialBlurStyle(): MaterialBlurStyle = MaterialBlurStyle(
    blurRadiusPx = blurRadiusPx,
    mixColor = mixColor,
    blendColor = blendColor,
    blendMode = when (blendMode) {
        MaterialBlurBlendMode.Overlay -> MaterialBlendMode.Overlay
        MaterialBlurBlendMode.ColorDodge -> MaterialBlendMode.ColorDodge
        MaterialBlurBlendMode.GlowOverlay -> MaterialBlendMode.GlowOverlay
        MaterialBlurBlendMode.GlowColorDodge -> MaterialBlendMode.GlowColorDodge
    },
)

enum class CouiTopBarStyle {
    MainHome,
    Large,
    Small,
}

@Stable
private class DynamicCouiContentPadding(
    private val innerPadding: PaddingValues,
    private val measuredTopBarHeightProvider: () -> Dp,
    private val topGap: Dp,
    private val extraBottomPadding: Dp,
    private val navBottom: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        innerPadding.calculateLeftPadding(layoutDirection)

    override fun calculateTopPadding(): Dp =
        maxOf(innerPadding.calculateTopPadding(), measuredTopBarHeightProvider()) + topGap

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        innerPadding.calculateRightPadding(layoutDirection)

    override fun calculateBottomPadding(): Dp =
        maxOf(innerPadding.calculateBottomPadding(), navBottom) + extraBottomPadding
}

@Stable
internal class CouiConnectedListHolder {
    var listState by mutableStateOf<LazyListState?>(null)
    var carriedCollapsePx by mutableFloatStateOf(0f)

    fun listScrollOffsetPx(): Float {
        val s = listState ?: return 0f
        return if (s.firstVisibleItemIndex > 0) {
            200f
        } else {
            s.firstVisibleItemScrollOffset.toFloat().coerceAtLeast(0f)
        }
    }
}

@Volatile
internal var testLastTopBarEffectiveScrollPx: Float = 0f

@Stable
class CouiPageScope internal constructor(
    val contentPadding: PaddingValues,
    val scrollBehavior: ScrollBehavior,
    internal val listHolder: CouiConnectedListHolder,
    internal val nestedScrollConnection: NestedScrollConnection,
)

@Composable
fun CouiPageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    navigationIconSlot: (@Composable () -> Unit)? = null,
    topBarStyle: CouiTopBarStyle = CouiTopBarStyle.Large,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottomContent: @Composable () -> Unit = {},
    topBarSearchState: TopAppBarSearchState? = null,
    searchScrollOffsetPxProvider: (() -> Float)? = null,
    extraBottomPadding: Dp = 0.dp,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (CouiPageScope) -> Unit,
) {
    val density = LocalDensity.current
    val backdrop = rememberCouiBlurBackdrop()
    val expandableScrollBehavior = COUIScrollBehavior()
    val smallScrollBehavior = COUIScrollBehavior()
    val listHolder = remember { CouiConnectedListHolder() }
    var lastTopBarStyle by remember { mutableStateOf(topBarStyle) }
    val listScrollPx = listHolder.listScrollOffsetPx()
    if (listScrollPx > 0f && listHolder.carriedCollapsePx > 0f) {
        listHolder.carriedCollapsePx = 0f
    }
    if (lastTopBarStyle != topBarStyle) {
        if (topBarStyle == CouiTopBarStyle.Small) {
            val prevCollapsedPx = maxOf(
                -expandableScrollBehavior.state.heightOffset,
                -expandableScrollBehavior.state.contentOffset,
            ).coerceAtLeast(0f)
            listHolder.carriedCollapsePx = if (listScrollPx > 0f) 0f else prevCollapsedPx
            smallScrollBehavior.state.contentOffset = -maxOf(listScrollPx, prevCollapsedPx)
        } else {
            if (listScrollPx <= 0f && listHolder.carriedCollapsePx <= 0f) {
                expandableScrollBehavior.state.heightOffset = 0f
                expandableScrollBehavior.state.contentOffset = 0f
            } else {
                val carryBackPx = maxOf(listScrollPx, listHolder.carriedCollapsePx, -smallScrollBehavior.state.contentOffset)
                expandableScrollBehavior.state.contentOffset = -carryBackPx
                val limit = expandableScrollBehavior.state.heightOffsetLimit
                if (expandableScrollBehavior.state.heightOffset == 0f && limit < 0f && limit > -10_000f) {
                    expandableScrollBehavior.state.heightOffset = limit
                }
            }
            listHolder.carriedCollapsePx = 0f
        }
        lastTopBarStyle = topBarStyle
    }
    if (topBarStyle == CouiTopBarStyle.Small) {
        smallScrollBehavior.state.contentOffset = -maxOf(listScrollPx, listHolder.carriedCollapsePx)
    }
    val scrollBehavior = if (topBarStyle == CouiTopBarStyle.Small) {
        smallScrollBehavior
    } else {
        expandableScrollBehavior
    }
    val materialBackdrop = rememberCouiMaterialBackdropProvider(backdrop)
    val popupMaterialBlur = rememberCouiPopupMaterialBlur(backdrop)
    val colors = COUITheme.colorScheme
    val barColor = if (backdrop != null) Color.Transparent else colors.backgroundWithCard
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val isSearchActive = topBarSearchState?.isActive == true

    val currentEffScrollPx = if (isSearchActive && searchScrollOffsetPxProvider != null) {
        searchScrollOffsetPxProvider()
    } else {
        maxOf(scrollBehavior.glowScrollOffsetPx(), listScrollPx, listHolder.carriedCollapsePx)
    }
    SideEffect {
        testLastTopBarEffectiveScrollPx = currentEffScrollPx
    }

    val glow: (@Composable BoxScope.() -> Unit)? = if (backdrop != null) {
        {
            TopAppBarGlow(
                backdrop = backdrop,
                scrollOffsetPx = currentEffScrollPx,
                isDark = colors.isDark,
                baseColor = colors.backgroundWithCard,
                enabled = true,
            )
        }
    } else {
        null
    }

    val navIcon: @Composable () -> Unit = {
        when {
            navigationIconSlot != null -> navigationIconSlot()
            onBack != null -> CouiBackButton(onClick = onBack)
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.backgroundWithCard,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { sz -> measuredTopBarHeightPx = sz.height },
            ) {
                CompositionLocalProvider(
                    LocalCouiPageBackdrop provides backdrop,
                    LocalMaterialBackdrop provides materialBackdrop,
                ) {
                    if (topBarStyle == CouiTopBarStyle.Small) {
                        SmallTopAppBar(
                            title = title,
                            color = barColor,
                            titleColor = colors.labelPrimary,
                            scrollBehavior = scrollBehavior,
                            glow = glow,
                            navigationIcon = navIcon,
                            actions = actions,
                            bottomContent = topBarBottomContent,
                        )
                    } else {
                        val isHome = topBarStyle == CouiTopBarStyle.MainHome
                        TopAppBar(
                            title = title,
                            color = barColor,
                            titleColor = colors.labelPrimary,
                            largeTitleColor = colors.labelPrimary,
                            scrollBehavior = if (isSearchActive) null else scrollBehavior,
                            expandedHeight = if (isHome) 116.dp else TopAppBarDefaults.ExpandedHeight,
                            largeTitleFontSize = if (isHome) 40.sp else TopAppBarDefaults.largeTitleFontSize(),
                            titlePadding = if (isHome) 24.dp else Dp.Unspecified,
                            largeTitleBottomMargin = if (isHome) 18.dp else Dp.Unspecified,
                            glow = glow,
                            navigationIcon = navIcon,
                            actions = actions,
                            searchState = topBarSearchState,
                            bottomContent = topBarBottomContent,
                        )
                    }
                }
            }
        },
        bottomBar = {
            CompositionLocalProvider(
                LocalCouiPageBackdrop provides backdrop,
                LocalMaterialBackdrop provides materialBackdrop,
            ) {
                bottomBar()
            }
        },
    ) { innerPadding ->
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val resolvedPadding = remember(innerPadding, density, extraBottomPadding, navBottom) {
            DynamicCouiContentPadding(
                innerPadding = innerPadding,
                measuredTopBarHeightProvider = { with(density) { measuredTopBarHeightPx.toDp() } },
                topGap = 12.dp,
                extraBottomPadding = extraBottomPadding,
                navBottom = navBottom,
            )
        }
        val wrappedConnection = remember(scrollBehavior, listHolder) {
            val delegate = scrollBehavior.nestedScrollConnection
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                    delegate.onPreScroll(available, source)

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (available.y > 0f && listHolder.listScrollOffsetPx() <= 0.5f && listHolder.carriedCollapsePx > 0f) {
                        listHolder.carriedCollapsePx = (listHolder.carriedCollapsePx - available.y).coerceAtLeast(0f)
                    }
                    return delegate.onPostScroll(consumed, available, source)
                }

                override suspend fun onPreFling(available: Velocity): Velocity =
                    delegate.onPreFling(available)

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                    delegate.onPostFling(consumed, available)
            }
        }
        val scope = remember(resolvedPadding, scrollBehavior, listHolder, wrappedConnection) {
            CouiPageScope(resolvedPadding, scrollBehavior, listHolder, wrappedConnection)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            CompositionLocalProvider(
                LocalCouiPageBackdrop provides backdrop,
                LocalPopupMaterialBlur provides popupMaterialBlur,
            ) {
                content(scope)
            }
        }
    }
}

@Composable
fun CouiLazyPageList(
    scope: CouiPageScope,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    connectTopBarScroll: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    if (connectTopBarScroll && scope.listHolder.listState !== listState) {
        scope.listHolder.listState = listState
    }
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val baseBottom = scope.contentPadding.calculateBottomPadding()
    val extraImePadding = (imeBottom - baseBottom).coerceAtLeast(0.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = extraImePadding),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxHeight()
                .scrollEndHaptic()
                .overScrollVertical()
                .then(
                    if (connectTopBarScroll) {
                        Modifier.nestedScroll(scope.nestedScrollConnection)
                    } else {
                        Modifier
                    },
                ),
            contentPadding = scope.contentPadding,
            flingBehavior = rememberCOUIFlingBehavior(),
        ) {
            content()
            item(key = "coui_page_tail_spacer") { Spacer(Modifier.height(28.dp)) }
        }
        VerticalScrollBar(
            adapter = rememberScrollBarAdapter(listState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight(),
            trackPadding = scope.contentPadding,
        )
    }
}

@Composable
fun CouiBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    IconButton(
        modifier = modifier,
        onClick = onClick,
    ) {
        Icon(
            modifier = Modifier.graphicsLayer {
                if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
            },
            imageVector = COUIIcons.Back,
            contentDescription = "返回",
            tint = COUITheme.colorScheme.labelPrimary,
        )
    }
}

@Composable
fun CouiAppIconSlot(
    packageName: String,
    label: String,
    vm: MainViewModel,
) {
    val iconShapes = rememberSystemIconShapes()
    val iconBmp = key(vm, packageName, LocalIconWorkMode.current) {
        val cached = remember { vm.peekCachedAppIcon(packageName) }
        val bitmap by produceState(initialValue = cached) {
            if (cached == null) value = vm.getOrLoadAppIcon(packageName)
        }
        bitmap
    }
    val imageBitmap = remember(iconBmp) {
        iconBmp?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(iconShapes.icon1x1)
            .background(COUITheme.colorScheme.container4),
        contentAlignment = Alignment.Center,
    ) {
        imageBitmap?.let {
            Image(
                bitmap = it,
                contentDescription = label,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private val AppTitleBadgeSize = 16.dp

private val GrayedColorOsBadgeFilter: ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * Edge-to-edge `24×24` (`r = 12`) circular Android head cutout badge (`PathFillType.EvenOdd`):
 * outer circle fills 100% of the `24×24` viewport so its visual diameter is 100% identical to
 * [ColorOsOfficialRoundBadge] (`R.drawable.ic_badge_coloros_17`, `80×80` edge-to-edge circle),
 * while the center official flat-bottomed Google Android head + 60° antennae are hollowed out.
 */
private val CouiAndroidHollowHeadBadgeIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "CouiAndroidHollowHeadBadge",
        defaultWidth = 16.dp,
        defaultHeight = 16.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(
            "M12,0A12,12,0,1,0,12,24A12,12,0,1,0,12,0Z" +
                "M16.42,8.89L17.88,6.36A0.52,0.52,0,1,0,16.98,5.84L15.48,8.42A9.11,9.11,0,0,0,8.52,8.42L7.02,5.84A0.52,0.52,0,1,0,6.12,6.36L7.58,8.89A8.56,8.56,0,0,0,3.38,15.82H20.62A8.56,8.56,0,0,0,16.42,8.89Z" +
                "M8.18,13.64A1.0,1.0,0,1,0,8.18,11.64A1.0,1.0,0,1,0,8.18,13.64Z" +
                "M15.82,13.64A1.0,1.0,0,1,0,15.82,11.64A1.0,1.0,0,1,0,15.82,13.64Z",
        ),
        pathFillType = PathFillType.EvenOdd,
        fill = SolidColor(Color.White),
    ).build()
}

@Composable
private fun ColorOsOfficialRoundBadge(grayed: Boolean) {
    Image(
        painter = painterResource(R.drawable.ic_badge_coloros_17),
        contentDescription = "ColorOS 官方适配",
        contentScale = ContentScale.Crop,
        colorFilter = if (grayed) GrayedColorOsBadgeFilter else null,
        modifier = Modifier
            .size(AppTitleBadgeSize)
            .clip(CircleShape)
            .graphicsLayer { alpha = if (grayed) 0.52f else 1f },
    )
}

@Composable
private fun AndroidBuiltInRoundBadge(grayed: Boolean) {
    val isDark = COUITheme.colorScheme.isDark
    val tint = if (grayed) {
        if (isDark) Color(0xFF6E737D) else Color(0xFF9EA3AE)
    } else {
        if (isDark) Color(0xFF2FD87A) else Color(0xFF00C268)
    }
    Icon(
        imageVector = CouiAndroidHollowHeadBadgeIcon,
        contentDescription = "应用原生适配",
        tint = tint,
        modifier = Modifier.size(AppTitleBadgeSize),
    )
}

private enum class AppBadgeTipKind {
    COLOROS,
    ANDROID,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TappableAppTitleBadge(
    selecting: Boolean,
    showTip: Boolean,
    startPad: Dp,
    endPad: Dp,
    tipText: String,
    onTap: () -> Unit,
    onLongClick: (() -> Unit)?,
    onDismissTip: () -> Unit,
    badgeContent: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tipInteractionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .then(
                if (!selecting) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onTap,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(start = startPad, end = endPad, top = 2.dp, bottom = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        badgeContent()
        OverlayListPopup(
            show = showTip,
            alignment = PopupPositionProvider.Align.Start,
            enableWindowDim = false,
            minWidth = 176.dp,
            onDismissRequest = onDismissTip,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 264.dp)
                    .combinedClickable(
                        interactionSource = tipInteractionSource,
                        indication = null,
                        onClick = onDismissTip,
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                badgeContent()
                Text(
                    text = tipText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = COUITheme.colorScheme.labelPrimary,
                )
            }
        }
    }
}

/**
 * Renders one lazy row inside a seamless COUI grouped card list (`16.dp` page margin,
 * rounded head/tail corners matching [CardDefaults.CornerRadius], and COUI title-aligned divider).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CouiGroupedAppRow(
    app: AppIconEntry,
    index: Int,
    totalCount: Int,
    vm: MainViewModel,
    selecting: Boolean = false,
    checked: Boolean = false,
    showColorOsBadge: Boolean = false,
    showAndroidBadge: Boolean = false,
    badgesGrayed: Boolean = false,
    customSummary: String? = null,
    trailingTag: String? = null,
    onRemoveClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val pos = cardListPositionOf(index, totalCount)
    val radius = CardDefaults.CornerRadius
    val rowShape = remember(pos, radius) {
        when (pos) {
            CardListPosition.Full -> RoundedCornerShape(radius)
            CardListPosition.Head -> RoundedCornerShape(topStart = radius, topEnd = radius)
            CardListPosition.Tail -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
            else -> RectangleShape
        }
    }
    val summaryText = customSummary ?: app.packageName
    val handleLongPress = onLongClick != null
    var activeBadgeTip by remember(app.packageName, selecting, showColorOsBadge, showAndroidBadge) {
        mutableStateOf<AppBadgeTipKind?>(null)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(rowShape)
            .background(COUITheme.colorScheme.card)
            .then(
                if (handleLongPress) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        BasicComponent(
            cardListPosition = pos,
            startAction = {
                CouiAppIconSlot(packageName = app.packageName, label = app.label, vm = vm)
            },
            endActions = {
                when {
                    selecting -> {
                        Checkbox(
                            state = ToggleableState(checked),
                            onClick = null,
                        )
                    }
                    onRemoveClick != null -> {
                        IconButton(onClick = onRemoveClick) {
                            Icon(
                                imageVector = COUIIcons.Close,
                                contentDescription = "移出待打包",
                                tint = COUITheme.colorScheme.labelTertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    else -> {
                        if (trailingTag != null) {
                            Text(
                                text = trailingTag,
                                fontSize = 12.5.sp,
                                color = COUITheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .align(Alignment.CenterVertically),
                            )
                        }
                        Image(
                            imageVector = COUIIcons.Basic.ArrowRight,
                            contentDescription = null,
                            modifier = Modifier
                                .size(width = 12.dp, height = 24.dp)
                                .align(Alignment.CenterVertically),
                            colorFilter = ColorFilter.tint(COUITheme.colorScheme.labelTertiary),
                        )
                    }
                }
            },
            onClick = if (handleLongPress) null else onClick,
        ) {
            if (showColorOsBadge || showAndroidBadge) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.label,
                        style = COUITheme.textStyles.headlineXS,
                        color = COUITheme.colorScheme.labelPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showColorOsBadge) {
                        Spacer(Modifier.width(3.dp))
                        TappableAppTitleBadge(
                            selecting = selecting,
                            showTip = activeBadgeTip == AppBadgeTipKind.COLOROS,
                            startPad = 3.dp,
                            endPad = if (showAndroidBadge) 2.25.dp else 2.dp,
                            tipText = if (badgesGrayed) {
                                "ColorOS 官方已适配该应用当前风格的图标，当前已被自定义适配覆盖。"
                            } else {
                                "ColorOS 官方已适配该应用当前风格的图标。"
                            },
                            onTap = {
                                activeBadgeTip = if (activeBadgeTip == AppBadgeTipKind.COLOROS) {
                                    null
                                } else {
                                    AppBadgeTipKind.COLOROS
                                }
                            },
                            onLongClick = onLongClick,
                            onDismissTip = {
                                if (activeBadgeTip == AppBadgeTipKind.COLOROS) {
                                    activeBadgeTip = null
                                }
                            },
                        ) {
                            ColorOsOfficialRoundBadge(grayed = badgesGrayed)
                        }
                    }
                    if (showAndroidBadge) {
                        if (!showColorOsBadge) {
                            Spacer(Modifier.width(3.dp))
                        }
                        TappableAppTitleBadge(
                            selecting = selecting,
                            showTip = activeBadgeTip == AppBadgeTipKind.ANDROID,
                            startPad = if (showColorOsBadge) 2.25.dp else 3.dp,
                            endPad = 2.dp,
                            tipText = if (badgesGrayed) {
                                "该应用安装包原生自带当前风格的图标，当前已被自定义适配覆盖。"
                            } else {
                                "该应用安装包原生自带当前风格的图标。"
                            },
                            onTap = {
                                activeBadgeTip = if (activeBadgeTip == AppBadgeTipKind.ANDROID) {
                                    null
                                } else {
                                    AppBadgeTipKind.ANDROID
                                }
                            },
                            onLongClick = onLongClick,
                            onDismissTip = {
                                if (activeBadgeTip == AppBadgeTipKind.ANDROID) {
                                    activeBadgeTip = null
                                }
                            },
                        ) {
                            AndroidBuiltInRoundBadge(grayed = badgesGrayed)
                        }
                    }
                }
            } else {
                Text(
                    text = app.label,
                    style = COUITheme.textStyles.headlineXS,
                    color = COUITheme.colorScheme.labelPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = summaryText,
                style = COUITheme.textStyles.bodyS,
                color = COUITheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        if (index < totalCount - 1) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = 72.dp,
                    end = 16.dp,
                ),
            )
        }
    }
}
