package com.luminacalc.android.feature.plotter

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.theme.LuminaTheme
import com.luminacalc.android.ui.theme.monoTabularStyle
import com.luminacalc.ffi.FfiSnapKind
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

@Immutable
data class SnapKey(
    val kind: FfiSnapKind,
    val curveA: Int,
    val qx: Long,
    val qy: Long,
)

@Immutable
data class ActiveInspectPoint(
    val x: Double,
    val y: Double,
    val label: String?,
    val color: Color,
    val snapKey: SnapKey?,
)

@Composable
fun PlotCanvas(
    viewport: PlotViewportBounds,
    renderData: PlotRenderData,
    snapEnabled: Boolean,
    traceMode: Boolean,
    onViewportChanged: (PlotViewportBounds) -> Unit,
    onEvalAtX: (Double) -> Triple<Double, Double, Int>?,
    onCopyCoords: (String) -> Unit,
    modifier: Modifier = Modifier,
    onCanvasTap: () -> Unit = {},
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalLuminaHaptics.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    // Keep live state references for gesture loop without restarting pointerInput
    val latestViewport by rememberUpdatedState(viewport)
    val latestRender by rememberUpdatedState(renderData)
    val latestSnapEnabled by rememberUpdatedState(snapEnabled)
    val latestTraceMode by rememberUpdatedState(traceMode)
    val latestOnViewport by rememberUpdatedState(onViewportChanged)
    val latestEvalAtX by rememberUpdatedState(onEvalAtX)
    val latestOnCanvasTap by rememberUpdatedState(onCanvasTap)

    var inspectPoint by remember { mutableStateOf<ActiveInspectPoint?>(null) }
    var lastSnapKey by remember { mutableStateOf<SnapKey?>(null) }

    val curvePath = remember { Path() }
    val diamondPath = remember { Path() }
    val snapThresholdPx = with(density) { 26.dp.toPx() }

    fun inspectAtScreenPos(pos: Offset, widthPx: Float, heightPx: Float) {
        if (widthPx <= 1f || heightPx <= 1f) return
        val vp = latestViewport
        val snaps = latestRender.snaps

        if (latestSnapEnabled && snaps.isNotEmpty()) {
            var bestDist = snapThresholdPx
            var bestSnap: SnapPointUi? = null
            for (sp in snaps) {
                val sx = ((sp.x - vp.xMin) / vp.xSpan * widthPx).toFloat()
                val sy = ((vp.yMax - sp.y) / vp.ySpan * heightPx).toFloat()
                val dist = hypot((sx - pos.x).toDouble(), (sy - pos.y).toDouble()).toFloat()
                if (dist < bestDist) {
                    bestDist = dist
                    bestSnap = sp
                }
            }
            if (bestSnap != null) {
                val key = SnapKey(
                    kind = bestSnap.kind,
                    curveA = bestSnap.curveA,
                    qx = (bestSnap.x * 1000.0).roundToLong(),
                    qy = (bestSnap.y * 1000.0).roundToLong(),
                )
                // Fire haptic tick STRICTLY ONCE when snapping onto a new feature point
                if (key != lastSnapKey) {
                    lastSnapKey = key
                    haptics.tick()
                }
                val (lbl, col) = when (bestSnap.kind) {
                    FfiSnapKind.ROOT -> strings.plotSnapRoot to syntax.success
                    FfiSnapKind.INTERSECTION -> strings.plotSnapIntersection to syntax.warning
                    FfiSnapKind.Y_INTERCEPT -> strings.plotSnapYIntercept to scheme.tertiary
                    FfiSnapKind.EXTREMUM -> strings.plotSnapExtremum to scheme.secondary
                }
                inspectPoint = ActiveInspectPoint(
                    x = bestSnap.x,
                    y = bestSnap.y,
                    label = lbl,
                    color = col,
                    snapKey = key,
                )
                return
            }
        }

        lastSnapKey = null
        val worldX = vp.xMin + (pos.x / widthPx) * vp.xSpan
        val hit = latestEvalAtX(worldX)
        inspectPoint = if (hit != null) {
            val (hx, hy, colorIdx) = hit
            val col = syntax.plotColors[colorIdx % syntax.plotColors.size]
            ActiveInspectPoint(x = hx, y = hy, label = null, color = col, snapKey = null)
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.surfaceContainerLowest)
            .clipToBounds(),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = false
                        var multiTouch = false

                        if (latestTraceMode) {
                            inspectAtScreenPos(down.position, size.width.toFloat(), size.height.toFloat())
                        }

                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers >= 2) {
                                multiTouch = true
                            }

                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)

                            if (latestTraceMode && !multiTouch) {
                                val change = event.changes.firstOrNull { it.pressed }
                                if (change != null && change.positionChanged()) {
                                    moved = true
                                    inspectAtScreenPos(change.position, w, h)
                                    change.consume()
                                }
                            } else {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (zoom != 1f || pan != Offset.Zero) {
                                    moved = true
                                    val vp = latestViewport
                                    val dxWorld = -(pan.x / w) * vp.xSpan
                                    val dyWorld = (pan.y / h) * vp.ySpan

                                    var x0 = vp.xMin + dxWorld
                                    var x1 = vp.xMax + dxWorld
                                    var y0 = vp.yMin + dyWorld
                                    var y1 = vp.yMax + dyWorld

                                    if (zoom != 1f && zoom.isFinite() && zoom > 0.01f && centroid != Offset.Unspecified) {
                                        val cx = x0 + (centroid.x / w) * (x1 - x0)
                                        val cy = y1 - (centroid.y / h) * (y1 - y0)
                                        val invZ = (1.0 / zoom.toDouble()).coerceIn(0.2, 5.0)
                                        val newXSpan = ((x1 - x0) * invZ).coerceIn(1e-5, 1e6)
                                        val newYSpan = ((y1 - y0) * invZ).coerceIn(1e-5, 1e6)
                                        val rx = (centroid.x / w).toDouble()
                                        val ry = (centroid.y / h).toDouble()
                                        x0 = cx - rx * newXSpan
                                        x1 = x0 + newXSpan
                                        y1 = cy + ry * newYSpan
                                        y0 = y1 - newYSpan
                                    }
                                    latestOnViewport(PlotViewportBounds(x0, x1, y0, y1))
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (!moved && !multiTouch) {
                            latestOnCanvasTap()
                            if (!latestTraceMode) {
                                inspectAtScreenPos(down.position, size.width.toFloat(), size.height.toFloat())
                            }
                        }
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            if (w <= 2f || h <= 2f) return@Canvas

            val vp = viewport
            fun toScreenX(x: Double): Float = ((x - vp.xMin) / vp.xSpan * w).toFloat()
            fun toScreenY(y: Double): Float = ((vp.yMax - y) / vp.ySpan * h).toFloat()

            // Grid lines & adaptive nice ticks
            val xStep = niceStep(vp.xSpan, (w / 72.dp.toPx()).coerceIn(3f, 12f).toInt())
            val yStep = niceStep(vp.ySpan, (h / 60.dp.toPx()).coerceIn(3f, 10f).toInt())

            val gridCol = scheme.outlineVariant.copy(alpha = 0.42f)
            val axisCol = scheme.onSurfaceVariant.copy(alpha = 0.72f)
            val labelCol = scheme.onSurfaceVariant.copy(alpha = 0.85f)
            val labelStyle = monoTabularStyle(fontSize = 10.sp)

            val xAxisY = toScreenY(0.0)
            val yAxisX = toScreenX(0.0)
            val labelAnchorY = xAxisY.coerceIn(16.dp.toPx(), h - 18.dp.toPx())
            val labelAnchorX = yAxisX.coerceIn(6.dp.toPx(), w - 42.dp.toPx())

            var gx = ceil(vp.xMin / xStep) * xStep
            var guard = 0
            while (gx <= vp.xMax && guard++ < 64) {
                val sx = toScreenX(gx)
                drawLine(gridCol, Offset(sx, 0f), Offset(sx, h), strokeWidth = 1f)
                if (abs(gx) > xStep * 1e-4) {
                    val txt = formatAxisTick(gx)
                    val layout = textMeasurer.measure(txt, labelStyle)
                    drawText(
                        layout,
                        color = labelCol,
                        topLeft = Offset(
                            x = (sx - layout.size.width * 0.5f).coerceIn(2f, w - layout.size.width - 2f),
                            y = (labelAnchorY + 3.dp.toPx()).coerceAtMost(h - layout.size.height - 2f),
                        ),
                    )
                }
                gx += xStep
            }

            var gy = ceil(vp.yMin / yStep) * yStep
            guard = 0
            while (gy <= vp.yMax && guard++ < 64) {
                val sy = toScreenY(gy)
                drawLine(gridCol, Offset(0f, sy), Offset(w, sy), strokeWidth = 1f)
                if (abs(gy) > yStep * 1e-4) {
                    val txt = formatAxisTick(gy)
                    val layout = textMeasurer.measure(txt, labelStyle)
                    drawText(
                        layout,
                        color = labelCol,
                        topLeft = Offset(
                            x = (labelAnchorX + 4.dp.toPx()).coerceAtMost(w - layout.size.width - 2f),
                            y = (sy - layout.size.height * 0.5f).coerceIn(2f, h - layout.size.height - 2f),
                        ),
                    )
                }
                gy += yStep
            }

            // Principal axes
            if (xAxisY in -2f..(h + 2f)) {
                drawLine(axisCol, Offset(0f, xAxisY), Offset(w, xAxisY), strokeWidth = 1.5.dp.toPx())
            }
            if (yAxisX in -2f..(w + 2f)) {
                drawLine(axisCol, Offset(yAxisX, 0f), Offset(yAxisX, h), strokeWidth = 1.5.dp.toPx())
            }

            // Sampled curves from primitive FloatArray (zero allocations!)
            val curveStroke = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
            for (curve in renderData.curves) {
                val col = syntax.plotColors[curve.colorIdx % syntax.plotColors.size]
                for (coords in curve.segments) {
                    if (coords.size < 4) continue
                    curvePath.reset()
                    curvePath.moveTo(toScreenX(coords[0].toDouble()), toScreenY(coords[1].toDouble()))
                    var i = 2
                    while (i + 1 < coords.size) {
                        curvePath.lineTo(toScreenX(coords[i].toDouble()), toScreenY(coords[i + 1].toDouble()))
                        i += 2
                    }
                    drawPath(path = curvePath, color = col, style = curveStroke)
                }
            }

            // Snap point markers
            if (snapEnabled) {
                val rRoot = 4.5.dp.toPx()
                val rInter = 5.5.dp.toPx()
                val rOther = 4.0.dp.toPx()
                for (sp in renderData.snaps) {
                    val sx = toScreenX(sp.x)
                    val sy = toScreenY(sp.y)
                    if (sx < -12f || sx > w + 12f || sy < -12f || sy > h + 12f) continue
                    when (sp.kind) {
                        FfiSnapKind.ROOT -> {
                            drawCircle(syntax.success, radius = rRoot, center = Offset(sx, sy))
                            drawCircle(scheme.surfaceContainerLowest, radius = rRoot * 0.4f, center = Offset(sx, sy))
                        }
                        FfiSnapKind.INTERSECTION -> {
                            diamondPath.reset()
                            diamondPath.moveTo(sx, sy - rInter)
                            diamondPath.lineTo(sx + rInter, sy)
                            diamondPath.lineTo(sx, sy + rInter)
                            diamondPath.lineTo(sx - rInter, sy)
                            diamondPath.close()
                            drawPath(diamondPath, color = syntax.warning)
                        }
                        FfiSnapKind.Y_INTERCEPT, FfiSnapKind.EXTREMUM -> {
                            drawCircle(scheme.secondary, radius = rOther, center = Offset(sx, sy))
                        }
                    }
                }
            }

            // Active crosshair / inspected snap point
            inspectPoint?.let { pt ->
                val sx = toScreenX(pt.x)
                val sy = toScreenY(pt.y)
                if (sx in -20f..(w + 20f) && sy in -20f..(h + 20f)) {
                    val guide = pt.color.copy(alpha = 0.45f)
                    drawLine(guide, Offset(sx, 0f), Offset(sx, h), strokeWidth = 1.dp.toPx())
                    drawLine(guide, Offset(0f, sy), Offset(w, sy), strokeWidth = 1.dp.toPx())
                    drawCircle(pt.color.copy(alpha = 0.25f), radius = 11.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(pt.color, radius = 5.dp.toPx(), center = Offset(sx, sy))
                }
            }
        }

        // Floating tappable coordinate HUD badge
        inspectPoint?.let { pt ->
            val coordStr = formatCoordPair(pt.x, pt.y)
            val hudText = if (pt.label != null) "${pt.label}  $coordStr" else coordStr
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clickable {
                        haptics.confirm()
                        onCopyCoords(coordStr)
                    },
            ) {
                Text(
                    text = hudText,
                    style = monoTabularStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = pt.color,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private fun niceStep(span: Double, targetTicks: Int): Double {
    val raw = span / targetTicks.coerceAtLeast(2)
    val mag = 10.0.pow(floor(log10(raw)))
    val norm = raw / mag
    val nice = when {
        norm < 1.5 -> 1.0
        norm < 3.5 -> 2.0
        norm < 7.5 -> 5.0
        else -> 10.0
    }
    return (nice * mag).coerceAtLeast(1e-9)
}

private fun formatAxisTick(v: Double): String {
    if (abs(v) < 1e-11) return "0"
    val absV = abs(v)
    return when {
        absV >= 1e5 || absV < 1e-3 -> String.format(Locale.US, "%.1e", v)
        abs(v - v.roundToLong().toDouble()) < 1e-7 -> v.roundToLong().toString()
        else -> String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
    }
}

private fun formatCoordPair(x: Double, y: Double): String {
    fun fmt(v: Double): String {
        val clean = if (abs(v) < 1e-9) 0.0 else v
        return String.format(Locale.US, "%.4f", clean).trimEnd('0').trimEnd('.')
    }
    return "(${fmt(x)}, ${fmt(y)})"
}
