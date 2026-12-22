package com.luminacalc.android.feature.scientific

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.ui.theme.LuminaSyntaxColors
import com.luminacalc.android.ui.theme.LuminaTheme
import com.luminacalc.android.ui.theme.monoTabularStyle
import com.luminacalc.ffi.FfiMathAst
import com.luminacalc.ffi.FfiMathNode
import com.luminacalc.ffi.FfiMathNodeKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private data class MathMetrics(
    val width: Float,
    val above: Float,
    val below: Float,
) {
    val height: Float get() = above + below
}

private data class MeasuredFormula(
    val fsPx: Float,
    val metrics: MathMetrics,
)

private fun approxSameRect(a: Rect?, b: Rect?): Boolean {
    if (a === b) return true
    if (a == null || b == null) return false
    return abs(a.left - b.left) < 0.5f &&
        abs(a.top - b.top) < 0.5f &&
        abs(a.right - b.right) < 0.5f &&
        abs(a.bottom - b.bottom) < 0.5f
}

private data class HitZone(
    val rect: Rect,
    val bytePos: Int,
    val priority: Int,
)

private data class CaretCoords(
    val x: Float,
    val topY: Float,
    val botY: Float,
)

private class MathFeedback {
    val hits = ArrayList<HitZone>(64)
    var caret: CaretCoords? = null

    fun clear() {
        hits.clear()
        caret = null
    }

    fun byteAtPos(pos: Offset, fallbackEnd: Int): Int {
        var bestPri = -1
        var bestArea = Float.POSITIVE_INFINITY
        var bestByte: Int? = null
        for (h in hits) {
            if (h.rect.contains(pos)) {
                val area = max(1f, h.rect.width) * max(1f, h.rect.height)
                if (h.priority > bestPri || (h.priority == bestPri && area < bestArea)) {
                    bestPri = h.priority
                    bestArea = area
                    bestByte = h.bytePos
                }
            }
        }
        if (bestByte != null) return bestByte

        var bestDist = Float.POSITIVE_INFINITY
        var closest = fallbackEnd
        for (h in hits) {
            val dx = pos.x - h.rect.center.x
            val dy = (pos.y - h.rect.center.y) * 1.35f
            val d = dx * dx + dy * dy
            if (d < bestDist) {
                bestDist = d
                closest = h.bytePos
            }
        }
        return closest
    }
}

/**
 * Custom 2D Mathematical Expression Canvas inside a clipped 2D scrollable viewport.
 * Renders stacked fractions (including deep multi-story nesting), superscripts, square roots,
 * parentheses, and empty slots without ever opening the system soft keyboard (IME).
 */
@Composable
fun MathDisplayCanvas(
    expr: String,
    ast: FfiMathAst?,
    cursorByte: Int,
    onTapBytePos: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val syntax = LuminaTheme.syntax
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val feedback = remember { MathFeedback() }

    val infiniteTransition = rememberInfiniteTransition(label = "caret")
    val caretAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "caretAlpha",
    )

    val radicalPath = remember { Path() }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    var caretBounds by remember { mutableStateOf<Rect?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        val viewportWidthDp = maxWidth
        val viewportHeightDp = if (constraints.hasBoundedHeight) maxHeight else 76.dp
        val viewportWPx = with(density) { viewportWidthDp.toPx() }.coerceAtLeast(60f)
        val viewportHPx = with(density) { viewportHeightDp.toPx() }.coerceAtLeast(36f)
        val padXPx = with(density) { 8.dp.toPx() }
        val padYPx = with(density) { 6.dp.toPx() }

        val measuredFormula = remember(expr, ast, viewportWPx, viewportHPx, density.density) {
            if (expr.isEmpty() || ast == null || ast.nodes.isEmpty()) {
                null
            } else {
                val nodes = ast.nodes
                val rootIdx = ast.root.toInt().coerceIn(0, nodes.lastIndex)
                val targetW = (viewportWPx - padXPx * 2f).coerceAtLeast(60f)
                val targetH = (viewportHPx - padYPx * 2f).coerceAtLeast(28f)
                var fsPx = with(density) { 25.sp.toPx() }
                val minFsPx = with(density) { 14.sp.toPx() }
                var m = measureNode(nodes, rootIdx, textMeasurer, fsPx, density.density, 0)
                repeat(4) {
                    val fitW = targetW / max(1f, m.width)
                    val fitH = targetH / max(1f, m.height)
                    val fit = min(fitW, fitH)
                    if (fit >= 0.99f || fsPx <= minFsPx) return@repeat
                    fsPx = max(minFsPx, fsPx * fit * 0.96f)
                    m = measureNode(nodes, rootIdx, textMeasurer, fsPx, density.density, 0)
                }
                MeasuredFormula(fsPx = fsPx, metrics = m)
            }
        }

        val contentWPx = if (measuredFormula == null) {
            viewportWPx
        } else {
            max(viewportWPx, measuredFormula.metrics.width + padXPx * 2f)
        }
        val contentHPx = if (measuredFormula == null) {
            viewportHPx
        } else {
            max(viewportHPx, measuredFormula.metrics.height + padYPx * 2f)
        }
        val canvasWidthDp = with(density) { contentWPx.toDp() }
        val canvasHeightDp = with(density) { contentHPx.toDp() }

        // Smoothly keep the active cursor / newly added fraction slot inside the visible viewport
        LaunchedEffect(expr, cursorByte, caretBounds, viewportWPx, viewportHPx) {
            if (expr.isEmpty()) {
                caretBounds = null
                if (vScroll.value != 0 || hScroll.value != 0) {
                    coroutineScope {
                        if (vScroll.value != 0) launch { vScroll.animateScrollTo(0) }
                        if (hScroll.value != 0) launch { hScroll.animateScrollTo(0) }
                    }
                }
                return@LaunchedEffect
            }
            val rect = caretBounds ?: return@LaunchedEffect
            val targetV = when {
                rect.top < vScroll.value -> rect.top.toInt()
                rect.bottom > vScroll.value + viewportHPx -> (rect.bottom - viewportHPx).toInt()
                else -> vScroll.value
            }.coerceIn(0, vScroll.maxValue)

            val targetH = when {
                rect.left < hScroll.value -> rect.left.toInt()
                rect.right > hScroll.value + viewportWPx -> (rect.right - viewportWPx).toInt()
                else -> hScroll.value
            }.coerceIn(0, hScroll.maxValue)

            if (targetV != vScroll.value || targetH != hScroll.value) {
                coroutineScope {
                    if (targetV != vScroll.value) launch { vScroll.animateScrollTo(targetV) }
                    if (targetH != hScroll.value) launch { hScroll.animateScrollTo(targetH) }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .verticalScroll(vScroll)
                .horizontalScroll(hScroll),
        ) {
            Canvas(
                modifier = Modifier
                    .size(width = canvasWidthDp, height = canvasHeightDp)
                    .pointerInput(expr) {
                        detectTapGestures { offset ->
                            if (expr.isNotEmpty()) {
                                val targetByte = feedback.byteAtPos(
                                    offset,
                                    expr.toByteArray(Charsets.UTF_8).size,
                                )
                                onTapBytePos(targetByte)
                            }
                        }
                    },
            ) {
                feedback.clear()

                if (expr.isEmpty() || ast == null || ast.nodes.isEmpty() || measuredFormula == null) {
                    val placeholderSizePx = with(density) { 20.sp.toPx() }
                    val caretH = placeholderSizePx * 1.15f
                    val cy = size.height * 0.5f
                    drawLine(
                        color = colors.primary.copy(alpha = caretAlpha),
                        start = Offset(padXPx, cy - caretH * 0.5f),
                        end = Offset(padXPx, cy + caretH * 0.5f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    val phLayout = textMeasurer.measure(
                        text = "2/3 + 1/6",
                        style = monoTabularStyle(fontSize = 20.sp),
                    )
                    drawText(
                        textLayoutResult = phLayout,
                        color = colors.onSurfaceVariant.copy(alpha = 0.35f),
                        topLeft = Offset(padXPx + 8.dp.toPx(), cy - phLayout.size.height * 0.5f),
                    )
                    return@Canvas
                }

                val nodes = ast.nodes
                val rootIdx = ast.root.toInt().coerceIn(0, nodes.lastIndex)
                val fsPx = measuredFormula.fsPx
                val measured = measuredFormula.metrics

                val topY = max(padYPx, (size.height - measured.height) * 0.5f)
                val midY = topY + measured.above
                paintNode(
                    nodes = nodes,
                    idx = rootIdx,
                    textMeasurer = textMeasurer,
                    leftX = padXPx,
                    midY = midY,
                    fsPx = fsPx,
                    densityFactor = density.density,
                    cursorByte = cursorByte,
                    syntax = syntax,
                    primary = colors.primary,
                    onSurface = colors.onSurface,
                    muted = colors.onSurfaceVariant,
                    slotFill = colors.surfaceContainerHigh,
                    radicalPath = radicalPath,
                    fb = feedback,
                    depth = 0,
                )

                val currentCaretRect = feedback.caret?.let { caret ->
                    drawLine(
                        color = colors.primary.copy(alpha = caretAlpha),
                        start = Offset(caret.x, caret.topY),
                        end = Offset(caret.x, caret.botY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    Rect(
                        left = (caret.x - 14.dp.toPx()).coerceAtLeast(0f),
                        top = (caret.topY - 8.dp.toPx()).coerceAtLeast(0f),
                        right = caret.x + 18.dp.toPx(),
                        bottom = caret.botY + 8.dp.toPx(),
                    )
                }
                if (!approxSameRect(caretBounds, currentCaretRect)) {
                    caretBounds = currentCaretRect
                }
            }
        }
    }
}

/**
 * 2D Stacked Fraction Result renderer (for `23/12` or mixed `1 11/12`).
 */
@Composable
fun StackedFractionResultCanvas(
    fraction: StackedFractionUi,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 54.dp,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val mainSp = 24.sp
        val fracSp = 17.sp
        val numText = fraction.num.toString()
        val denText = fraction.den.toString()

        val numLayout = textMeasurer.measure(
            text = numText,
            style = monoTabularStyle(fontSize = fracSp, fontWeight = FontWeight.SemiBold),
        )
        val denLayout = textMeasurer.measure(
            text = denText,
            style = monoTabularStyle(fontSize = fracSp, fontWeight = FontWeight.SemiBold),
        )

        val padX = with(density) { 5.dp.toPx() }
        val barW = max(numLayout.size.width, denLayout.size.width) + padX * 2f
        val gap = with(density) { 2.5.dp.toPx() }
        val midY = size.height * 0.5f

        val fracRight = size.width - with(density) { 4.dp.toPx() }
        val fracLeft = fracRight - barW

        drawText(
            textLayoutResult = numLayout,
            color = color,
            topLeft = Offset(
                x = fracLeft + (barW - numLayout.size.width) * 0.5f,
                y = midY - gap - numLayout.size.height,
            ),
        )
        drawLine(
            color = color,
            start = Offset(fracLeft + 2f, midY),
            end = Offset(fracRight - 2f, midY),
            strokeWidth = with(density) { 1.8.dp.toPx() },
            cap = StrokeCap.Round,
        )
        drawText(
            textLayoutResult = denLayout,
            color = color,
            topLeft = Offset(
                x = fracLeft + (barW - denLayout.size.width) * 0.5f,
                y = midY + gap,
            ),
        )

        val prefixStr = buildString {
            if (fraction.signNegative) append("−")
            if (fraction.whole != null) append(fraction.whole)
        }
        if (prefixStr.isNotEmpty()) {
            val prefixLayout = textMeasurer.measure(
                text = prefixStr,
                style = monoTabularStyle(fontSize = mainSp, fontWeight = FontWeight.SemiBold),
            )
            val prefixGap = with(density) { 5.dp.toPx() }
            drawText(
                textLayoutResult = prefixLayout,
                color = color,
                topLeft = Offset(
                    x = fracLeft - prefixGap - prefixLayout.size.width,
                    y = midY - prefixLayout.size.height * 0.5f,
                ),
            )
        }
    }
}

private fun measureNode(
    nodes: List<FfiMathNode>,
    idx: Int,
    measurer: TextMeasurer,
    fsPx: Float,
    densityFactor: Float,
    depth: Int,
): MathMetrics {
    if (depth >= 40 || idx !in nodes.indices) {
        return MathMetrics(fsPx * 0.6f, fsPx * 0.55f, fsPx * 0.55f)
    }
    val node = nodes[idx]
    val sp = (fsPx / densityFactor).sp
    return when (node.kind) {
        FfiMathNodeKind.SEQ -> {
            var w = 0f
            var above = fsPx * 0.55f
            var below = fsPx * 0.55f
            node.children.forEachIndexed { i, child ->
                if (i > 0) w += fsPx * 0.14f
                val m = measureNode(nodes, child.toInt(), measurer, fsPx, densityFactor, depth + 1)
                w += m.width
                above = max(above, m.above)
                below = max(below, m.below)
            }
            MathMetrics(w, above, below)
        }
        FfiMathNodeKind.TEXT -> {
            if (node.text.isEmpty()) return MathMetrics(0f, fsPx * 0.55f, fsPx * 0.55f)
            val layout = measurer.measure(node.text, monoTabularStyle(fontSize = sp))
            val halfH = layout.size.height * 0.5f
            MathMetrics(layout.size.width.toFloat(), halfH, halfH)
        }
        FfiMathNodeKind.SCI_NUM -> {
            val mNode = nodes.getOrNull(node.children.getOrNull(0)?.toInt() ?: -1)
            val eNode = nodes.getOrNull(node.children.getOrNull(1)?.toInt() ?: -1)
            val mantText = mNode?.text.orEmpty()
            val expDisp = (eNode?.text.orEmpty()).replace('-', '−')
            val tenSp = (max(fsPx * 0.90f, 10f * densityFactor) / densityFactor).sp
            val expSp = (max(fsPx * 0.65f, 9f * densityFactor) / densityFactor).sp
            val gm = measurer.measure(mantText, monoTabularStyle(fontSize = sp))
            val gt = measurer.measure("×10", monoTabularStyle(fontSize = tenSp))
            val ge = measurer.measure(expDisp, monoTabularStyle(fontSize = expSp))
            val baseAbove = max(gm.size.height * 0.5f, gt.size.height * 0.5f)
            val lift = baseAbove * 0.55f
            MathMetrics(
                width = gm.size.width + gt.size.width + ge.size.width + 2f * densityFactor,
                above = max(baseAbove, lift + ge.size.height * 0.5f),
                below = baseAbove,
            )
        }
        FfiMathNodeKind.OP -> {
            val pad = if (node.text == ",") fsPx * 0.12f else fsPx * 0.24f
            val layout = measurer.measure(node.text, monoTabularStyle(fontSize = sp))
            val halfH = layout.size.height * 0.5f
            MathMetrics(layout.size.width + pad * 2f, halfH, halfH)
        }
        FfiMathNodeKind.SLOT -> {
            val s = max(fsPx * 0.85f, 14f * densityFactor)
            MathMetrics(s + 6f * densityFactor, s * 0.55f, s * 0.55f)
        }
        FfiMathNodeKind.FRAC -> {
            val subFs = max(fsPx * 0.78f, 10.5f * densityFactor)
            val mn = measureNode(nodes, node.children.getOrNull(0)?.toInt() ?: -1, measurer, subFs, densityFactor, depth + 1)
            val md = measureNode(nodes, node.children.getOrNull(1)?.toInt() ?: -1, measurer, subFs, densityFactor, depth + 1)
            val padX = max(fsPx * 0.28f, 3f * densityFactor)
            val gap = max(fsPx * 0.14f, 2f * densityFactor)
            MathMetrics(max(mn.width, md.width) + padX * 2f, mn.height + gap, md.height + gap)
        }
        FfiMathNodeKind.MIXED_FRAC -> {
            val mw = measureNode(nodes, node.children.getOrNull(0)?.toInt() ?: -1, measurer, fsPx, densityFactor, depth + 1)
            val subFs = max(fsPx * 0.78f, 10.5f * densityFactor)
            val mn = measureNode(nodes, node.children.getOrNull(1)?.toInt() ?: -1, measurer, subFs, densityFactor, depth + 1)
            val md = measureNode(nodes, node.children.getOrNull(2)?.toInt() ?: -1, measurer, subFs, densityFactor, depth + 1)
            val wholeGap = max(fsPx * 0.16f, 2.5f * densityFactor)
            val padX = max(fsPx * 0.28f, 3f * densityFactor)
            val gap = max(fsPx * 0.14f, 2f * densityFactor)
            val fracW = max(mn.width, md.width) + padX * 2f
            MathMetrics(mw.width + wholeGap + fracW, max(mw.above, mn.height + gap), max(mw.below, md.height + gap))
        }
        FfiMathNodeKind.SUP -> {
            val mb = measureNode(nodes, node.children.getOrNull(0)?.toInt() ?: -1, measurer, fsPx, densityFactor, depth + 1)
            val expFs = max(fsPx * 0.65f, 9f * densityFactor)
            val me = measureNode(nodes, node.children.getOrNull(1)?.toInt() ?: -1, measurer, expFs, densityFactor, depth + 1)
            val lift = mb.above * 0.55f
            MathMetrics(mb.width + me.width + 2f, max(mb.above, lift + me.above), mb.below)
        }
        FfiMathNodeKind.SQRT -> {
            val mi = measureNode(nodes, node.children.getOrNull(0)?.toInt() ?: -1, measurer, fsPx, densityFactor, depth + 1)
            val hookW = fsPx * 0.62f
            val topPad = max(fsPx * 0.15f, 2.5f * densityFactor)
            MathMetrics(hookW + mi.width + 4f * densityFactor, mi.above + topPad, mi.below)
        }
        FfiMathNodeKind.PAREN_CLOSED, FfiMathNodeKind.PAREN_OPEN -> {
            val mi = measureNode(nodes, node.children.getOrNull(0)?.toInt() ?: -1, measurer, fsPx, densityFactor, depth + 1)
            val pw = max(fsPx * 0.42f, 7f * densityFactor)
            MathMetrics(mi.width + pw * 2f, mi.above + 2f, mi.below + 2f)
        }
    }
}

private fun DrawScope.paintNode(
    nodes: List<FfiMathNode>,
    idx: Int,
    textMeasurer: TextMeasurer,
    leftX: Float,
    midY: Float,
    fsPx: Float,
    densityFactor: Float,
    cursorByte: Int,
    syntax: LuminaSyntaxColors,
    primary: Color,
    onSurface: Color,
    muted: Color,
    slotFill: Color,
    radicalPath: Path,
    fb: MathFeedback,
    depth: Int,
): MathMetrics {
    if (depth >= 40 || idx !in nodes.indices) {
        return MathMetrics(fsPx * 0.6f, fsPx * 0.55f, fsPx * 0.55f)
    }
    val node = nodes[idx]
    val sp = (fsPx / densityFactor).sp
    val spanStart = node.spanStart.toInt()
    val spanEnd = node.spanEnd.toInt()

    return when (node.kind) {
        FfiMathNodeKind.SEQ -> {
            var x = leftX
            var above = fsPx * 0.55f
            var below = fsPx * 0.55f
            node.children.forEachIndexed { i, child ->
                if (i > 0) x += fsPx * 0.14f
                val m = paintNode(
                    nodes, child.toInt(), textMeasurer, x, midY, fsPx, densityFactor,
                    cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
                )
                x += m.width
                above = max(above, m.above)
                below = max(below, m.below)
            }
            MathMetrics(x - leftX, above, below)
        }
        FfiMathNodeKind.TEXT -> {
            if (node.text.isEmpty()) return MathMetrics(0f, fsPx * 0.55f, fsPx * 0.55f)
            val color = when {
                node.text.all { it.isDigit() || it == '.' || it == '_' } -> syntax.number
                node.text in setOf("π", "e", "τ", "φ") -> syntax.constant
                node.text in setOf("ans", "Ans", "ANS", "M") -> syntax.keyword
                else -> syntax.function
            }
            val layout = textMeasurer.measure(node.text, monoTabularStyle(fontSize = sp))
            val w = layout.size.width.toFloat()
            val h = layout.size.height.toFloat()
            val topY = midY - h * 0.5f
            val botY = midY + h * 0.5f
            drawText(layout, color = color, topLeft = Offset(leftX, topY))

            val utf8Bytes = node.text.toByteArray(Charsets.UTF_8).size
            val spanLen = (spanEnd - spanStart).coerceAtLeast(0)
            if (utf8Bytes == spanLen && node.text.length > 1) {
                val cw = w / node.text.length
                var b = spanStart
                for (ci in node.text.indices) {
                    val ch = node.text[ci]
                    val x0 = leftX + ci * cw
                    val xMid = x0 + cw * 0.5f
                    val x1 = x0 + cw
                    val nextB = b + ch.toString().toByteArray(Charsets.UTF_8).size
                    fb.hits.add(HitZone(Rect(x0, topY, xMid, botY), b, 3))
                    fb.hits.add(HitZone(Rect(xMid, topY, x1, botY), nextB, 3))
                    if (cursorByte == b) fb.caret = CaretCoords(x0, topY, botY)
                    b = nextB
                }
                if (cursorByte == spanEnd) fb.caret = CaretCoords(leftX + w, topY, botY)
            } else {
                val xMid = leftX + w * 0.5f
                fb.hits.add(HitZone(Rect(leftX, topY, xMid, botY), spanStart, 3))
                fb.hits.add(HitZone(Rect(xMid, topY, leftX + w, botY), spanEnd, 3))
                if (cursorByte == spanStart) {
                    fb.caret = CaretCoords(leftX, topY, botY)
                } else if (cursorByte in (spanStart + 1)..spanEnd) {
                    fb.caret = CaretCoords(leftX + w, topY, botY)
                }
            }
            MathMetrics(w, h * 0.5f, h * 0.5f)
        }
        FfiMathNodeKind.SCI_NUM -> {
            val mNode = nodes.getOrNull(node.children.getOrNull(0)?.toInt() ?: -1)
            val eNode = nodes.getOrNull(node.children.getOrNull(1)?.toInt() ?: -1)
            val mantText = mNode?.text.orEmpty()
            val mantStart = mNode?.spanStart?.toInt() ?: spanStart
            val mantEnd = mNode?.spanEnd?.toInt() ?: spanStart
            val expText = eNode?.text.orEmpty()
            val expStart = eNode?.spanStart?.toInt() ?: spanEnd
            val expEnd = eNode?.spanEnd?.toInt() ?: spanEnd

            val color = syntax.number
            val gm = textMeasurer.measure(mantText, monoTabularStyle(fontSize = sp))
            val mW = gm.size.width.toFloat()
            val mH = gm.size.height.toFloat()
            val mTop = midY - mH * 0.5f
            val mBot = midY + mH * 0.5f
            drawText(gm, color = color, topLeft = Offset(leftX, mTop))

            if (mantText.isNotEmpty()) {
                val mCw = mW / mantText.length
                var b = mantStart
                for (ci in mantText.indices) {
                    val ch = mantText[ci]
                    val x0 = leftX + ci * mCw
                    val xMid = x0 + mCw * 0.5f
                    val x1 = x0 + mCw
                    val nextB = (b + ch.toString().toByteArray(Charsets.UTF_8).size).coerceAtMost(mantEnd)
                    fb.hits.add(HitZone(Rect(x0, mTop, xMid, mBot), b, 3))
                    fb.hits.add(HitZone(Rect(xMid, mTop, x1, mBot), nextB, 3))
                    if (cursorByte == b) fb.caret = CaretCoords(x0, mTop, mBot)
                    b = nextB
                }
            }
            if (cursorByte == mantEnd) {
                fb.caret = CaretCoords(leftX + mW, mTop, mBot)
            }

            // Tight "×10" representing the 'e'/'E' byte
            val gapPx = 1f * densityFactor
            val tenX = leftX + mW + gapPx
            val tenSp = (max(fsPx * 0.90f, 10f * densityFactor) / densityFactor).sp
            val gt = textMeasurer.measure("×10", monoTabularStyle(fontSize = tenSp))
            val tW = gt.size.width.toFloat()
            val tH = gt.size.height.toFloat()
            val tTop = midY - tH * 0.5f
            val tBot = midY + tH * 0.5f
            drawText(gt, color = color, topLeft = Offset(tenX, tTop))
            val tMid = tenX + tW * 0.5f
            fb.hits.add(HitZone(Rect(tenX, tTop, tMid, tBot), mantEnd, 3))
            fb.hits.add(HitZone(Rect(tMid, tTop, tenX + tW, tBot), expStart, 3))

            // Superscript exponent with exact per-character hit zones and caret
            val baseAbove = max(mH * 0.5f, tH * 0.5f)
            val lift = baseAbove * 0.55f
            val expX = tenX + tW + gapPx
            val expSp = (max(fsPx * 0.65f, 9f * densityFactor) / densityFactor).sp
            val expDisp = expText.replace('-', '−')
            val ge = textMeasurer.measure(expDisp, monoTabularStyle(fontSize = expSp))
            val eW = ge.size.width.toFloat()
            val eH = ge.size.height.toFloat()
            val eMidY = midY - lift
            val eTop = eMidY - eH * 0.5f
            val eBot = eMidY + eH * 0.5f
            drawText(ge, color = color, topLeft = Offset(expX, eTop))

            if (expText.isNotEmpty()) {
                val eCw = eW / expText.length
                var eb = expStart
                for (ci in expText.indices) {
                    val ch = expText[ci]
                    val x0 = expX + ci * eCw
                    val xMid = x0 + eCw * 0.5f
                    val x1 = x0 + eCw
                    val nextB = (eb + ch.toString().toByteArray(Charsets.UTF_8).size).coerceAtMost(expEnd)
                    fb.hits.add(HitZone(Rect(x0, eTop, xMid, eBot), eb, 3))
                    fb.hits.add(HitZone(Rect(xMid, eTop, x1, eBot), nextB, 3))
                    if (cursorByte == eb) fb.caret = CaretCoords(x0, eTop, eBot)
                    eb = nextB
                }
            }
            if (cursorByte == expEnd) {
                fb.caret = CaretCoords(expX + eW, eTop, eBot)
            }

            MathMetrics(
                width = mW + tW + eW + gapPx * 2f,
                above = max(baseAbove, lift + eH * 0.5f),
                below = baseAbove,
            )
        }
        FfiMathNodeKind.OP -> {
            val pad = if (node.text == ",") fsPx * 0.12f else fsPx * 0.24f
            val layout = textMeasurer.measure(node.text, monoTabularStyle(fontSize = sp))
            val w = layout.size.width + pad * 2f
            val h = layout.size.height.toFloat()
            val topY = midY - h * 0.5f
            val botY = midY + h * 0.5f
            drawText(layout, color = syntax.operator, topLeft = Offset(leftX + pad, topY))

            val xMid = leftX + w * 0.5f
            fb.hits.add(HitZone(Rect(leftX, topY, xMid, botY), spanStart, 2))
            fb.hits.add(HitZone(Rect(xMid, topY, leftX + w, botY), spanEnd, 2))
            if (cursorByte == spanStart) {
                fb.caret = CaretCoords(leftX + pad * 0.4f, topY, botY)
            } else if (cursorByte == spanEnd) {
                fb.caret = CaretCoords(leftX + w - pad * 0.4f, topY, botY)
            }
            MathMetrics(w, h * 0.5f, h * 0.5f)
        }
        FfiMathNodeKind.SLOT -> {
            val s = max(fsPx * 0.85f, 14f * densityFactor)
            val rect = Rect(
                left = leftX + 3f * densityFactor,
                top = midY - s * 0.5f,
                right = leftX + 3f * densityFactor + s,
                bottom = midY + s * 0.5f,
            )
            val bytePos = node.bytePos.toInt()
            val active = (cursorByte in spanStart..spanEnd) || cursorByte == bytePos
            drawRoundRect(
                color = if (active) primary.copy(alpha = 0.22f) else slotFill,
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(4f * densityFactor),
            )
            drawRoundRect(
                color = if (active) primary else muted.copy(alpha = 0.65f),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(4f * densityFactor),
                style = Stroke(width = (if (active) 1.6f else 1.1f) * densityFactor),
            )
            fb.hits.add(HitZone(rect.inflate(6f * densityFactor), bytePos, 5))
            if (active) {
                fb.caret = CaretCoords(rect.center.x, rect.top + 3f * densityFactor, rect.bottom - 3f * densityFactor)
            }
            MathMetrics(s + 6f * densityFactor, s * 0.55f, s * 0.55f)
        }
        FfiMathNodeKind.FRAC -> {
            val numIdx = node.children.getOrNull(0)?.toInt() ?: -1
            val denIdx = node.children.getOrNull(1)?.toInt() ?: -1
            val subFs = max(fsPx * 0.78f, 10.5f * densityFactor)
            val mn = measureNode(nodes, numIdx, textMeasurer, subFs, densityFactor, depth + 1)
            val md = measureNode(nodes, denIdx, textMeasurer, subFs, densityFactor, depth + 1)
            val padX = max(fsPx * 0.28f, 3f * densityFactor)
            val gap = max(fsPx * 0.14f, 2f * densityFactor)
            val totalW = max(mn.width, md.width) + padX * 2f

            val numNode = nodes.getOrNull(numIdx)
            val denNode = nodes.getOrNull(denIdx)
            val numRect = Rect(leftX, midY - gap - mn.height, leftX + totalW, midY - gap * 0.4f)
            val denRect = Rect(leftX, midY + gap * 0.4f, leftX + totalW, midY + gap + md.height)
            if (numNode != null) fb.hits.add(HitZone(numRect, numNode.spanEnd.toInt(), 1))
            if (denNode != null) fb.hits.add(HitZone(denRect, denNode.spanEnd.toInt(), 1))

            val edgeW = max(padX * 0.7f, 6f * densityFactor)
            fb.hits.add(HitZone(Rect(leftX - edgeW * 0.5f, numRect.top, leftX + edgeW * 0.5f, denRect.bottom), spanStart, 2))
            fb.hits.add(HitZone(Rect(leftX + totalW - edgeW * 0.5f, numRect.top, leftX + totalW + edgeW * 0.5f, denRect.bottom), spanEnd, 2))

            paintNode(
                nodes, numIdx, textMeasurer,
                leftX + (totalW - mn.width) * 0.5f, midY - gap - mn.below,
                subFs, densityFactor, cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )

            val numActive = numNode != null && cursorByte in numNode.spanStart.toInt()..numNode.spanEnd.toInt()
            val denActive = denNode != null && cursorByte in denNode.spanStart.toInt()..denNode.spanEnd.toInt()
            drawLine(
                color = if (numActive || denActive) primary else onSurface,
                start = Offset(leftX + padX * 0.2f, midY),
                end = Offset(leftX + totalW - padX * 0.2f, midY),
                strokeWidth = (fsPx * 0.08f).coerceIn(1.3f * densityFactor, 2.4f * densityFactor),
                cap = StrokeCap.Round,
            )

            paintNode(
                nodes, denIdx, textMeasurer,
                leftX + (totalW - md.width) * 0.5f, midY + gap + md.above,
                subFs, densityFactor, cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )

            if (cursorByte == spanStart) {
                fb.caret = CaretCoords(leftX - 1f, midY - fsPx * 0.55f, midY + fsPx * 0.55f)
            } else if (cursorByte == spanEnd) {
                fb.caret = CaretCoords(leftX + totalW + 1f, midY - fsPx * 0.55f, midY + fsPx * 0.55f)
            }
            MathMetrics(totalW, mn.height + gap, md.height + gap)
        }
        FfiMathNodeKind.MIXED_FRAC -> {
            val wholeIdx = node.children.getOrNull(0)?.toInt() ?: -1
            val numIdx = node.children.getOrNull(1)?.toInt() ?: -1
            val denIdx = node.children.getOrNull(2)?.toInt() ?: -1
            val mw = measureNode(nodes, wholeIdx, textMeasurer, fsPx, densityFactor, depth + 1)
            val subFs = max(fsPx * 0.78f, 10.5f * densityFactor)
            val mn = measureNode(nodes, numIdx, textMeasurer, subFs, densityFactor, depth + 1)
            val md = measureNode(nodes, denIdx, textMeasurer, subFs, densityFactor, depth + 1)
            val wholeGap = max(fsPx * 0.16f, 2.5f * densityFactor)
            val padX = max(fsPx * 0.28f, 3f * densityFactor)
            val gap = max(fsPx * 0.14f, 2f * densityFactor)
            val fracW = max(mn.width, md.width) + padX * 2f
            val fracLeft = leftX + mw.width + wholeGap
            val totalW = mw.width + wholeGap + fracW
            val above = max(mw.above, mn.height + gap)
            val below = max(mw.below, md.height + gap)

            val wholeNode = nodes.getOrNull(wholeIdx)
            val numNode = nodes.getOrNull(numIdx)
            val denNode = nodes.getOrNull(denIdx)
            val numRect = Rect(fracLeft, midY - gap - mn.height, fracLeft + fracW, midY - gap * 0.4f)
            val denRect = Rect(fracLeft, midY + gap * 0.4f, fracLeft + fracW, midY + gap + md.height)
            if (numNode != null) fb.hits.add(HitZone(numRect, numNode.spanEnd.toInt(), 1))
            if (denNode != null) fb.hits.add(HitZone(denRect, denNode.spanEnd.toInt(), 1))

            val edgeW = max(padX * 0.7f, 6f * densityFactor)
            fb.hits.add(HitZone(Rect(leftX - edgeW * 0.5f, midY - above, leftX + edgeW * 0.5f, midY + below), spanStart, 2))
            fb.hits.add(HitZone(Rect(leftX + totalW - edgeW * 0.5f, midY - above, leftX + totalW + edgeW * 0.5f, midY + below), spanEnd, 2))

            paintNode(
                nodes, wholeIdx, textMeasurer,
                leftX, midY,
                fsPx, densityFactor, cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )

            paintNode(
                nodes, numIdx, textMeasurer,
                fracLeft + (fracW - mn.width) * 0.5f, midY - gap - mn.below,
                subFs, densityFactor, cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )

            val wholeActive = wholeNode != null && cursorByte in wholeNode.spanStart.toInt()..wholeNode.spanEnd.toInt()
            val numActive = numNode != null && cursorByte in numNode.spanStart.toInt()..numNode.spanEnd.toInt()
            val denActive = denNode != null && cursorByte in denNode.spanStart.toInt()..denNode.spanEnd.toInt()
            drawLine(
                color = if (wholeActive || numActive || denActive) primary else onSurface,
                start = Offset(fracLeft + padX * 0.2f, midY),
                end = Offset(fracLeft + fracW - padX * 0.2f, midY),
                strokeWidth = (fsPx * 0.08f).coerceIn(1.3f * densityFactor, 2.4f * densityFactor),
                cap = StrokeCap.Round,
            )

            paintNode(
                nodes, denIdx, textMeasurer,
                fracLeft + (fracW - md.width) * 0.5f, midY + gap + md.above,
                subFs, densityFactor, cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )

            if (cursorByte == spanStart) {
                fb.caret = CaretCoords(leftX - 1f, midY - fsPx * 0.55f, midY + fsPx * 0.55f)
            } else if (cursorByte == spanEnd) {
                fb.caret = CaretCoords(leftX + totalW + 1f, midY - fsPx * 0.55f, midY + fsPx * 0.55f)
            }
            MathMetrics(totalW, above, below)
        }
        FfiMathNodeKind.SUP -> {
            val baseIdx = node.children.getOrNull(0)?.toInt() ?: -1
            val expIdx = node.children.getOrNull(1)?.toInt() ?: -1
            val mb = paintNode(
                nodes, baseIdx, textMeasurer, leftX, midY, fsPx, densityFactor,
                cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )
            val expFs = max(fsPx * 0.65f, 9f * densityFactor)
            val lift = mb.above * 0.55f
            val me = paintNode(
                nodes, expIdx, textMeasurer, leftX + mb.width + 1.5f, midY - lift, expFs, densityFactor,
                cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )
            MathMetrics(mb.width + me.width + 2f, max(mb.above, lift + me.above), mb.below)
        }
        FfiMathNodeKind.SQRT -> {
            val innerIdx = node.children.getOrNull(0)?.toInt() ?: -1
            val mi = measureNode(nodes, innerIdx, textMeasurer, fsPx, densityFactor, depth + 1)
            val hookW = fsPx * 0.62f
            val topPad = max(fsPx * 0.15f, 2.5f * densityFactor)
            val topBarY = midY - mi.above - topPad * 0.5f
            val botY = midY + mi.below
            val totalW = hookW + mi.width + 4f * densityFactor

            radicalPath.reset()
            radicalPath.moveTo(leftX + 1f, midY + mi.below * 0.15f)
            radicalPath.lineTo(leftX + hookW * 0.35f, botY - 1f)
            radicalPath.lineTo(leftX + hookW * 0.85f, topBarY)
            radicalPath.lineTo(leftX + totalW - 1f, topBarY)
            drawPath(
                path = radicalPath,
                color = syntax.function,
                style = Stroke(
                    width = (fsPx * 0.08f).coerceIn(1.3f * densityFactor, 2.3f * densityFactor),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            paintNode(
                nodes, innerIdx, textMeasurer, leftX + hookW, midY, fsPx, densityFactor,
                cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )
            if (cursorByte == spanStart) {
                fb.caret = CaretCoords(leftX, topBarY, botY)
            } else if (cursorByte == spanEnd) {
                fb.caret = CaretCoords(leftX + totalW, topBarY, botY)
            }
            MathMetrics(totalW, mi.above + topPad, mi.below)
        }
        FfiMathNodeKind.PAREN_CLOSED, FfiMathNodeKind.PAREN_OPEN -> {
            val innerIdx = node.children.getOrNull(0)?.toInt() ?: -1
            val mi = measureNode(nodes, innerIdx, textMeasurer, fsPx, densityFactor, depth + 1)
            val pw = max(fsPx * 0.42f, 7f * densityFactor)
            val topY = midY - mi.above - 1.5f
            val botY = midY + mi.below + 1.5f
            val closed = node.kind == FfiMathNodeKind.PAREN_CLOSED
            val strokeW = (fsPx * 0.075f).coerceIn(1.2f * densityFactor, 2.2f * densityFactor)

            drawArc(
                color = syntax.punct,
                startAngle = 115f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(leftX + pw * 0.15f, topY),
                size = Size(pw * 1.3f, botY - topY),
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            paintNode(
                nodes, innerIdx, textMeasurer, leftX + pw, midY, fsPx, densityFactor,
                cursorByte, syntax, primary, onSurface, muted, slotFill, radicalPath, fb, depth + 1,
            )
            drawArc(
                color = if (closed) syntax.punct else syntax.punct.copy(alpha = 0.35f),
                startAngle = -65f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(leftX + pw + mi.width - pw * 0.45f, topY),
                size = Size(pw * 1.3f, botY - topY),
                style = Stroke(width = strokeW, cap = StrokeCap.Round),
            )
            val totalW = mi.width + pw * 2f
            fb.hits.add(HitZone(Rect(leftX, topY, leftX + pw, botY), spanStart, 2))
            fb.hits.add(HitZone(Rect(leftX + pw + mi.width, topY, leftX + totalW, botY), spanEnd, 2))
            if (cursorByte == spanStart) {
                fb.caret = CaretCoords(leftX, topY, botY)
            } else if (cursorByte == spanEnd) {
                fb.caret = CaretCoords(leftX + totalW, topY, botY)
            }
            MathMetrics(totalW, mi.above + 2f, mi.below + 2f)
        }
    }
}
