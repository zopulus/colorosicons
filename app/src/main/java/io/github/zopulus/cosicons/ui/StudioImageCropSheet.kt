package io.github.zopulus.cosicons.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.Close
import io.github.suqi8.coui.kmp.icon.extended.Reset
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.zopulus.cosicons.StudioCropRequest
import io.github.zopulus.cosicons.core.CustomTileSlot
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class CropHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

@Composable
fun StudioImageCropDialog(
    request: StudioCropRequest?,
    isNormalMode: Boolean,
    isApplying: Boolean = false,
    onCancel: () -> Unit,
    onConfirm: (CustomTileSlot, Bitmap) -> Unit,
) {
    val req = request ?: return
    val srcBmp = req.sourceBitmap
    if (srcBmp.isRecycled) return
    val slot = req.slot
    val imgBitmap = remember(srcBmp) { srcBmp.asImageBitmap() }
    val context = LocalContext.current
    val density = LocalDensity.current
    val checkerPaint = remember(density) {
        val cellPx = with(density) { 10.dp.toPx() }.roundToInt().coerceAtLeast(2)
        val tileSize = cellPx * 2
        val tileBmp = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(tileBmp)
        val p = AndroidPaint().apply { style = AndroidPaint.Style.FILL }
        p.color = 0xFF1E2126.toInt()
        c.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), p)
        p.color = 0xFF2A2E35.toInt()
        c.drawRect(0f, 0f, cellPx.toFloat(), cellPx.toFloat(), p)
        c.drawRect(cellPx.toFloat(), cellPx.toFloat(), tileSize.toFloat(), tileSize.toFloat(), p)
        val imgTile: ImageBitmap = tileBmp.asImageBitmap()
        Paint().apply {
            shader = ImageShader(imgTile, TileMode.Repeated, TileMode.Repeated)
        }
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var allowOutOfBounds by remember(req) { mutableStateOf(false) }

    // Image transform relative to viewport center: center = viewportCenter + (panX, panY), size = (srcW * scale, srcH * scale)
    var imgScale by remember(req) { mutableFloatStateOf(1f) }
    var panX by remember(req) { mutableFloatStateOf(0f) }
    var panY by remember(req) { mutableFloatStateOf(0f) }
    var initialized by remember(req) { mutableStateOf(false) }

    // Interactive crop frame rect on the viewport (supports corner-handle resizing while locked to slot aspect ratio)
    var cropRect by remember(req) { mutableStateOf(Rect.Zero) }
    val reusableRectPath = remember { Path() }
    val reusableContourPath = remember { Path() }

    fun computeDefaultCropRect(vw: Float, vh: Float): Rect {
        val pad = with(density) { 28.dp.toPx() }
        val availW = (vw - pad * 2f).coerceAtLeast(80f)
        val availH = (vh - pad * 2f).coerceAtLeast(80f)
        val targetRatio = slot.aspectW / slot.aspectH
        val boxW: Float
        val boxH: Float
        if (availW / availH > targetRatio) {
            boxH = availH * 0.86f
            boxW = boxH * targetRatio
        } else {
            boxW = availW * 0.86f
            boxH = boxW / targetRatio
        }
        val left = (vw - boxW) * 0.5f
        val top = (vh - boxH) * 0.5f
        return Rect(left, top, left + boxW, top + boxH)
    }

    fun clampTransform(
        curScale: Float,
        curPanX: Float,
        curPanY: Float,
        frame: Rect,
        vw: Float,
        vh: Float,
        outOfBoundsAllowed: Boolean,
    ): Triple<Float, Float, Float> {
        if (vw <= 1f || vh <= 1f || frame.width <= 1f || frame.height <= 1f) {
            return Triple(curScale, curPanX, curPanY)
        }
        val srcW = srcBmp.width.toFloat().coerceAtLeast(1f)
        val srcH = srcBmp.height.toFloat().coerceAtLeast(1f)
        val coverScale = max(frame.width / srcW, frame.height / srcH)
        val minScale = if (outOfBoundsAllowed) coverScale * 0.22f else coverScale
        val maxScale = coverScale * 8.0f
        val s = curScale.coerceIn(minScale, maxScale)

        val halfImgW = srcW * s * 0.5f
        val halfImgH = srcH * s * 0.5f
        val cx = vw * 0.5f
        val cy = vh * 0.5f

        val clampedX: Float
        val clampedY: Float
        if (!outOfBoundsAllowed) {
            // Image edges must stay outside or on crop frame edges:
            // cx + panX - halfImgW <= frame.left  =>  panX <= frame.left - cx + halfImgW
            // cx + panX + halfImgW >= frame.right =>  panX >= frame.right - cx - halfImgW
            val minPanX = frame.right - cx - halfImgW
            val maxPanX = frame.left - cx + halfImgW
            val minPanY = frame.bottom - cy - halfImgH
            val maxPanY = frame.top - cy + halfImgH
            clampedX = if (minPanX <= maxPanX) curPanX.coerceIn(minPanX, maxPanX) else (minPanX + maxPanX) * 0.5f
            clampedY = if (minPanY <= maxPanY) curPanY.coerceIn(minPanY, maxPanY) else (minPanY + maxPanY) * 0.5f
        } else {
            // Keep at least 18% of crop frame overlapping with image so user never loses the image off-screen
            val marginX = frame.width * 0.18f
            val marginY = frame.height * 0.18f
            val minPanX = (frame.left + marginX) - cx - halfImgW
            val maxPanX = (frame.right - marginX) - cx + halfImgW
            val minPanY = (frame.top + marginY) - cy - halfImgH
            val maxPanY = (frame.bottom - marginY) - cy + halfImgH
            clampedX = if (minPanX <= maxPanX) curPanX.coerceIn(minPanX, maxPanX) else curPanX
            clampedY = if (minPanY <= maxPanY) curPanY.coerceIn(minPanY, maxPanY) else curPanY
        }
        return Triple(s, clampedX, clampedY)
    }

    fun resetFitToFrame() {
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        if (vw <= 1f || vh <= 1f) return
        val defFrame = computeDefaultCropRect(vw, vh)
        cropRect = defFrame
        val srcW = srcBmp.width.toFloat().coerceAtLeast(1f)
        val srcH = srcBmp.height.toFloat().coerceAtLeast(1f)
        val fitScale = if (allowOutOfBounds) {
            min(defFrame.width / srcW, defFrame.height / srcH)
        } else {
            max(defFrame.width / srcW, defFrame.height / srcH)
        }
        val (s, px, py) = clampTransform(fitScale, 0f, 0f, defFrame, vw, vh, allowOutOfBounds)
        imgScale = s
        panX = px
        panY = py
        initialized = true
    }

    var previousViewport by remember(req) { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(viewportSize, req) {
        if (viewportSize.width <= 1 || viewportSize.height <= 1) return@LaunchedEffect
        val old = previousViewport
        if (!initialized || old.width <= 1 || old.height <= 1) {
            resetFitToFrame()
        } else if (old != viewportSize) {
            val factor = min(viewportSize.width.toFloat() / old.width, viewportSize.height.toFloat() / old.height)
            val dx = (viewportSize.width - old.width * factor) / 2f
            val dy = (viewportSize.height - old.height * factor) / 2f
            cropRect = Rect(cropRect.left * factor + dx, cropRect.top * factor + dy,
                cropRect.right * factor + dx, cropRect.bottom * factor + dy)
            imgScale *= factor
            panX *= factor
            panY *= factor
        }
        previousViewport = viewportSize
    }

    LaunchedEffect(allowOutOfBounds) {
        if (initialized && viewportSize.width > 0 && viewportSize.height > 0) {
            val vw = viewportSize.width.toFloat()
            val vh = viewportSize.height.toFloat()
            val (s, px, py) = clampTransform(imgScale, panX, panY, cropRect, vw, vh, allowOutOfBounds)
            imgScale = s
            panX = px
            panY = py
        }
    }

    fun exportCroppedBitmap(): Bitmap {
        val outW = slot.cropWidthPx
        val outH = slot.cropHeightPx
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        if (vw <= 1f || vh <= 1f || cropRect.width <= 1f || cropRect.height <= 1f) {
            val c = AndroidCanvas(out)
            val s = max(outW.toFloat() / srcBmp.width, outH.toFloat() / srcBmp.height)
            val dx = (outW - srcBmp.width * s) * 0.5f
            val dy = (outH - srcBmp.height * s) * 0.5f
            val m = AndroidMatrix().apply {
                postScale(s, s)
                postTranslate(dx, dy)
            }
            c.drawBitmap(srcBmp, m, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG))
            return out
        }

        val imgLeft = vw * 0.5f + panX - srcBmp.width * imgScale * 0.5f
        val imgTop = vh * 0.5f + panY - srcBmp.height * imgScale * 0.5f
        val matrix = AndroidMatrix().apply {
            postScale(imgScale, imgScale)
            postTranslate(imgLeft - cropRect.left, imgTop - cropRect.top)
            postScale(outW.toFloat() / cropRect.width, outH.toFloat() / cropRect.height)
        }
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
        AndroidCanvas(out).drawBitmap(srcBmp, matrix, paint)
        return out
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val handleTouchRadiusPx = with(density) { 28.dp.toPx() }
        val minBoxShortSidePx = with(density) { 84.dp.toPx() }
        val frameMarginPx = with(density) { 20.dp.toPx() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(COUITheme.colorScheme.backgroundWithCard)
                .padding(top = statusTop, bottom = navBottom.coerceAtLeast(12.dp)),
        ) {
            SmallTopAppBar(
                title = if (isNormalMode) "裁剪自定义图标" else "裁剪 ${slot.label} 图标",
                color = COUITheme.colorScheme.backgroundWithCard,
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = COUIIcons.Close,
                            contentDescription = "取消",
                            tint = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { resetFitToFrame() }) {
                        Icon(
                            imageVector = COUIIcons.Reset,
                            contentDescription = "复位裁剪",
                            tint = COUITheme.colorScheme.labelPrimary,
                        )
                    }
                },
            )

            // Interactive Free-Pan / Pinch-Zoom / Corner-Frame Cropper Canvas
            Box(
                modifier = Modifier
                    .testTag("studio_crop_canvas")
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .background(Color(0xFF111315), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                    .clipToBounds()
                    .onSizeChanged { sz -> viewportSize = sz }
                    .pointerInput(req, allowOutOfBounds, viewportSize) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val vw = size.width.toFloat()
                            val vh = size.height.toFloat()
                            if (vw <= 1f || vh <= 1f) return@awaitEachGesture

                            fun detectHandle(pt: Offset, r: Rect): CropHandle {
                                var bestHandle = CropHandle.NONE
                                var bestDist = handleTouchRadiusPx
                                fun checkCorner(h: CropHandle, c: Offset) {
                                    val d = hypot(pt.x - c.x, pt.y - c.y)
                                    if (d <= bestDist) {
                                        bestDist = d
                                        bestHandle = h
                                    }
                                }
                                checkCorner(CropHandle.TOP_LEFT, r.topLeft)
                                checkCorner(CropHandle.TOP_RIGHT, r.topRight)
                                checkCorner(CropHandle.BOTTOM_LEFT, r.bottomLeft)
                                checkCorner(CropHandle.BOTTOM_RIGHT, r.bottomRight)
                                return bestHandle
                            }

                            var activeHandle = detectHandle(down.position, cropRect)

                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    // Multi-touch pinch-zoom + pan on image
                                    activeHandle = CropHandle.NONE
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    if (zoom != 1f || pan != Offset.Zero) {
                                        context.notifyInteractiveMotionForRefreshRate()
                                        val cx = vw * 0.5f
                                        val cy = vh * 0.5f
                                        val prevScale = imgScale
                                        val rawNextScale = prevScale * zoom
                                        val coverScale = max(
                                            cropRect.width / srcBmp.width.toFloat(),
                                            cropRect.height / srcBmp.height.toFloat(),
                                        )
                                        val minSc = if (allowOutOfBounds) coverScale * 0.22f else coverScale
                                        val effNextScale = rawNextScale.coerceIn(minSc, coverScale * 8.0f)
                                        val actualZoom = effNextScale / prevScale

                                        // Keep centroid stationary during pinch zoom, then apply pan
                                        val imgCx = cx + panX
                                        val imgCy = cy + panY
                                        val nextImgCx = centroid.x + (imgCx - centroid.x) * actualZoom + pan.x
                                        val nextImgCy = centroid.y + (imgCy - centroid.y) * actualZoom + pan.y

                                        val (cs, cpx, cpy) = clampTransform(
                                            curScale = effNextScale,
                                            curPanX = nextImgCx - cx,
                                            curPanY = nextImgCy - cy,
                                            frame = cropRect,
                                            vw = vw,
                                            vh = vh,
                                            outOfBoundsAllowed = allowOutOfBounds,
                                        )
                                        imgScale = cs
                                        panX = cpx
                                        panY = cpy
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (pressedCount == 1) {
                                    val change = event.changes.firstOrNull { it.pressed }
                                    if (change != null && change.positionChanged()) {
                                        context.notifyInteractiveMotionForRefreshRate()
                                        val delta = change.position - change.previousPosition
                                        if (activeHandle != CropHandle.NONE) {
                                            // Resize crop frame while preserving slot aspect ratio
                                            val ratio = slot.aspectW / slot.aspectH
                                            val anchor = when (activeHandle) {
                                                CropHandle.TOP_LEFT -> cropRect.bottomRight
                                                CropHandle.TOP_RIGHT -> cropRect.bottomLeft
                                                CropHandle.BOTTOM_LEFT -> cropRect.topRight
                                                CropHandle.BOTTOM_RIGHT -> cropRect.topLeft
                                                CropHandle.NONE -> cropRect.center
                                            }
                                            val signX = if (activeHandle == CropHandle.TOP_RIGHT || activeHandle == CropHandle.BOTTOM_RIGHT) 1f else -1f
                                            val signY = if (activeHandle == CropHandle.BOTTOM_LEFT || activeHandle == CropHandle.BOTTOM_RIGHT) 1f else -1f

                                            val rawW = ((change.position.x - anchor.x) * signX).coerceAtLeast(minBoxShortSidePx * max(1f, ratio))
                                            val rawH = ((change.position.y - anchor.y) * signY).coerceAtLeast(minBoxShortSidePx * max(1f, 1f / ratio))
                                            var nextW = (rawW + rawH * ratio) * 0.5f
                                            var nextH = nextW / ratio

                                            // Clamp within viewport margins
                                            val maxAvailW = if (signX > 0f) vw - frameMarginPx - anchor.x else anchor.x - frameMarginPx
                                            val maxAvailH = if (signY > 0f) vh - frameMarginPx - anchor.y else anchor.y - frameMarginPx
                                            if (nextW > maxAvailW) {
                                                nextW = maxAvailW
                                                nextH = nextW / ratio
                                            }
                                            if (nextH > maxAvailH) {
                                                nextH = maxAvailH
                                                nextW = nextH * ratio
                                            }

                                            // If out-of-bounds is disallowed, also clamp against current image bounds
                                            if (!allowOutOfBounds) {
                                                val imgL = vw * 0.5f + panX - srcBmp.width * imgScale * 0.5f
                                                val imgR = vw * 0.5f + panX + srcBmp.width * imgScale * 0.5f
                                                val imgT = vh * 0.5f + panY - srcBmp.height * imgScale * 0.5f
                                                val imgB = vh * 0.5f + panY + srcBmp.height * imgScale * 0.5f
                                                val maxImgW = if (signX > 0f) imgR - anchor.x else anchor.x - imgL
                                                val maxImgH = if (signY > 0f) imgB - anchor.y else anchor.y - imgT
                                                if (nextW > maxImgW) {
                                                    nextW = maxImgW
                                                    nextH = nextW / ratio
                                                }
                                                if (nextH > maxImgH) {
                                                    nextH = maxImgH
                                                    nextW = nextH * ratio
                                                }
                                            }

                                            val minW = if (ratio >= 1f) minBoxShortSidePx * ratio else minBoxShortSidePx
                                            val minH = minW / ratio
                                            if (nextW >= minW && nextH >= minH) {
                                                val newLeft = if (signX > 0f) anchor.x else anchor.x - nextW
                                                val newTop = if (signY > 0f) anchor.y else anchor.y - nextH
                                                cropRect = Rect(newLeft, newTop, newLeft + nextW, newTop + nextH)
                                            }
                                        } else {
                                            // Free 1-finger pan of image behind the crop frame
                                            val (cs, cpx, cpy) = clampTransform(
                                                curScale = imgScale,
                                                curPanX = panX + delta.x,
                                                curPanY = panY + delta.y,
                                                frame = cropRect,
                                                vw = vw,
                                                vh = vh,
                                                outOfBoundsAllowed = allowOutOfBounds,
                                            )
                                            imgScale = cs
                                            panX = cpx
                                            panY = cpy
                                        }
                                        change.consume()
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            // After resizing a corner handle, smoothly re-center the crop frame & image together
                            if (activeHandle != CropHandle.NONE && cropRect.width > 1f && cropRect.height > 1f) {
                                val targetFrame = computeDefaultCropRect(vw, vh)
                                val zoomFactor = targetFrame.width / cropRect.width
                                val cx = vw * 0.5f
                                val cy = vh * 0.5f
                                val oldImgCenter = Offset(cx + panX, cy + panY)
                                val newImgCenter = targetFrame.center + (oldImgCenter - cropRect.center) * zoomFactor
                                cropRect = targetFrame
                                val (cs, cpx, cpy) = clampTransform(
                                    curScale = imgScale * zoomFactor,
                                    curPanX = newImgCenter.x - cx,
                                    curPanY = newImgCenter.y - cy,
                                    frame = targetFrame,
                                    vw = vw,
                                    vh = vh,
                                    outOfBoundsAllowed = allowOutOfBounds,
                                )
                                imgScale = cs
                                panX = cpx
                                panY = cpy
                            }
                        }
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (!initialized || cropRect.width <= 1f || cropRect.height <= 1f) return@Canvas
                    val vw = size.width
                    val vh = size.height

                    reusableRectPath.reset()
                    reusableRectPath.addRect(cropRect)

                    // 1. Subtle transparency checkerboard inside cropRect when out-of-bounds is allowed (single GPU shader quad)
                    if (allowOutOfBounds) {
                        clipPath(reusableRectPath) {
                            drawIntoCanvas { canvas ->
                                canvas.drawRect(cropRect, checkerPaint)
                            }
                        }
                    }

                    // 2. Draw user image at sub-pixel float coordinates (zero integer rounding jitter)
                    val drawLeft = vw * 0.5f + panX - srcBmp.width * imgScale * 0.5f
                    val drawTop = vh * 0.5f + panY - srcBmp.height * imgScale * 0.5f
                    withTransform({
                        translate(left = drawLeft, top = drawTop)
                        scale(scaleX = imgScale, scaleY = imgScale, pivot = Offset.Zero)
                    }) {
                        drawImage(image = imgBitmap)
                    }

                    // 3. Darkened scrim outside cropRect
                    clipPath(reusableRectPath, clipOp = ClipOp.Difference) {
                        drawRect(color = Color.Black.copy(alpha = 0.60f))
                    }

                    // 4. Subtle rounded icon/capsule preview contour inside cropRect
                    val contourRadius = min(cropRect.width, cropRect.height) * 0.24f
                    reusableContourPath.reset()
                    reusableContourPath.addRoundRect(
                        RoundRect(
                            rect = cropRect,
                            cornerRadius = CornerRadius(contourRadius, contourRadius),
                        ),
                    )
                    drawPath(
                        path = reusableContourPath,
                        color = Color.White.copy(alpha = 0.28f),
                        style = Stroke(width = 1.dp.toPx()),
                    )

                    // 5. Rule-of-thirds grid lines + crisp crop border
                    val gridColor = Color.White.copy(alpha = 0.26f)
                    val gridStroke = 0.8.dp.toPx()
                    for (i in 1..2) {
                        val gx = cropRect.left + cropRect.width * (i / 3f)
                        val gy = cropRect.top + cropRect.height * (i / 3f)
                        drawLine(gridColor, Offset(gx, cropRect.top), Offset(gx, cropRect.bottom), gridStroke)
                        drawLine(gridColor, Offset(cropRect.left, gy), Offset(cropRect.right, gy), gridStroke)
                    }
                    drawRect(
                        color = Color.White.copy(alpha = 0.88f),
                        topLeft = cropRect.topLeft,
                        size = cropRect.size,
                        style = Stroke(width = 1.4.dp.toPx()),
                    )

                    // 6. Four L-shaped corner drag handles
                    val handleLen = min(22.dp.toPx(), min(cropRect.width, cropRect.height) * 0.26f)
                    val handleThick = 3.2.dp.toPx()
                    val hc = Color.White
                    // Top-Left
                    drawLine(hc, cropRect.topLeft, Offset(cropRect.left + handleLen, cropRect.top), handleThick, StrokeCap.Round)
                    drawLine(hc, cropRect.topLeft, Offset(cropRect.left, cropRect.top + handleLen), handleThick, StrokeCap.Round)
                    // Top-Right
                    drawLine(hc, cropRect.topRight, Offset(cropRect.right - handleLen, cropRect.top), handleThick, StrokeCap.Round)
                    drawLine(hc, cropRect.topRight, Offset(cropRect.right, cropRect.top + handleLen), handleThick, StrokeCap.Round)
                    // Bottom-Left
                    drawLine(hc, cropRect.bottomLeft, Offset(cropRect.left + handleLen, cropRect.bottom), handleThick, StrokeCap.Round)
                    drawLine(hc, cropRect.bottomLeft, Offset(cropRect.left, cropRect.bottom - handleLen), handleThick, StrokeCap.Round)
                    // Bottom-Right
                    drawLine(hc, cropRect.bottomRight, Offset(cropRect.right - handleLen, cropRect.bottom), handleThick, StrokeCap.Round)
                    drawLine(hc, cropRect.bottomRight, Offset(cropRect.right, cropRect.bottom - handleLen), handleThick, StrokeCap.Round)
                }

                // Subtle hint pill at bottom of canvas
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .background(Color.Black.copy(alpha = 0.48f), shape = androidx.compose.foundation.shape.CircleShape)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    val ratioTag = if (abs(slot.aspectW - slot.aspectH) < 0.01f) {
                        "1 : 1"
                    } else if (slot.aspectW > slot.aspectH) {
                        "2×1 横向胶囊"
                    } else {
                        "1×2 纵向胶囊"
                    }
                    Text(
                        text = "$ratioTag · 拖动图片移动，双指或拖四角缩放",
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Out-of-bounds option card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                CardListGroup {
                    item(key = "crop_out_of_bounds_toggle") {
                        SwitchPreference(
                            title = "允许裁剪框超出图片边界",
                            summary = if (allowOutOfBounds) "超出图片的区域将保留为透明背景" else "裁剪框始终限制在图片边缘以内",
                            checked = allowOutOfBounds,
                            onCheckedChange = { allowOutOfBounds = it },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "完成裁剪",
                    enabled = !isApplying,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        if (isApplying) return@TextButton
                        val cropped = exportCroppedBitmap()
                        onConfirm(slot, cropped)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
