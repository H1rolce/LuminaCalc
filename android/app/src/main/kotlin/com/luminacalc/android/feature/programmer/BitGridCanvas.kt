package com.luminacalc.android.feature.programmer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.theme.monoTabularStyle

/**
 * Single-Canvas 64-bit Interactive Bit Grid (60-120 FPS).
 *
 * Reads [rawBits] inside the Draw phase and computes pointer hit-testing in O(1) without
 * creating 64 separate Composables. Supports tap AND swipe-painting across bits, firing
 * [LuminaHaptics.tick] strictly ONCE at the moment a bit actually changes state.
 */
@Composable
fun BitGridCanvas(
    rawBits: ULong,
    bitCount: Int,
    onSetBit: (bit: Int, value: Boolean, onChanged: (Boolean) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalLuminaHaptics.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val isWide = with(density) { LocalWindowInfo.current.containerSize.width.toDp() >= 640.dp }

    val nibblesPerRow = if (isWide) 8 else 4
    val totalBitsShown = if (bitCount == 64) 64 else 32
    val rowCount = totalBitsShown / (nibblesPerRow * 4)

    val rowHeightDp = 52.dp
    val rowSpacingDp = 8.dp
    val totalHeight = rowHeightDp * rowCount + rowSpacingDp * (rowCount - 1).coerceAtLeast(0)

    val latestBits by rememberUpdatedState(rawBits)
    val latestBitCount by rememberUpdatedState(bitCount)
    val latestOnSetBit by rememberUpdatedState(onSetBit)

    val nibbleGapPx = with(density) { 8.dp.toPx() }
    val bitGapPx = with(density) { 2.5.dp.toPx() }
    val headerHPx = with(density) { 14.dp.toPx() }
    val rowHPx = with(density) { rowHeightDp.toPx() }
    val rowSpacePx = with(density) { rowSpacingDp.toPx() }

    fun hitTestBit(pos: Offset, canvasWidth: Float): Int? {
        if (canvasWidth <= 4f || pos.x < 0f || pos.x > canvasWidth || pos.y < 0f) return null
        val strideY = rowHPx + rowSpacePx
        val rowIdx = (pos.y / strideY).toInt()
        if (rowIdx !in 0 until rowCount) return null
        val yInRow = pos.y - rowIdx * strideY
        if (yInRow < headerHPx - 4f || yInRow > rowHPx) return null

        val nibbleW = (canvasWidth - nibbleGapPx * (nibblesPerRow - 1)) / nibblesPerRow
        val strideX = nibbleW + nibbleGapPx
        val nibIdx = (pos.x / strideX).toInt().coerceIn(0, nibblesPerRow - 1)
        val xInNibble = pos.x - nibIdx * strideX
        if (xInNibble > nibbleW) return null

        val bitW = (nibbleW - bitGapPx * 3f) / 4f
        val bInNib = (xInNibble / (bitW + bitGapPx)).toInt().coerceIn(0, 3)

        val rowTopBit = totalBitsShown - 1 - rowIdx * (nibblesPerRow * 4)
        val bit = rowTopBit - nibIdx * 4 - bInNib
        return if (bit in 0 until latestBitCount) bit else null
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .pointerInput(nibblesPerRow, rowCount) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startBit = hitTestBit(down.position, size.width.toFloat()) ?: return@awaitEachGesture
                    val targetState = ((latestBits shr startBit) and 1uL) == 0uL
                    var lastVisitedBit = startBit

                    latestOnSetBit(startBit, targetState) { changed ->
                        if (changed) haptics.tick()
                    }
                    down.consume()

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.pressed } ?: break
                        if (change.positionChanged()) {
                            val hitBit = hitTestBit(change.position, size.width.toFloat())
                            if (hitBit != null && hitBit != lastVisitedBit) {
                                lastVisitedBit = hitBit
                                latestOnSetBit(hitBit, targetState) { changed ->
                                    if (changed) haptics.tick()
                                }
                            }
                            change.consume()
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val w = size.width
        if (w <= 4f) return@Canvas

        val nibbleW = (w - nibbleGapPx * (nibblesPerRow - 1)) / nibblesPerRow
        val bitW = ((nibbleW - bitGapPx * 3f) / 4f).coerceAtLeast(6f)
        val tileH = (rowHPx - headerHPx).coerceAtLeast(24f)
        val corner = CornerRadius(6.dp.toPx())
        val strokeW = 1.dp.toPx()

        val idxStyle = monoTabularStyle(fontSize = 9.5.sp)
        val bitStyle = monoTabularStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

        val oneLayout = textMeasurer.measure("1", bitStyle)
        val zeroLayout = textMeasurer.measure("0", bitStyle)

        for (rowIdx in 0 until rowCount) {
            val rowTopY = rowIdx * (rowHPx + rowSpacePx)
            val tileTopY = rowTopY + headerHPx
            val rowTopBit = totalBitsShown - 1 - rowIdx * (nibblesPerRow * 4)

            for (nib in 0 until nibblesPerRow) {
                val nibX = nib * (nibbleW + nibbleGapPx)
                val nibHi = rowTopBit - nib * 4
                val nibLo = nibHi - 3
                val nibActive = nibLo < bitCount
                val idxColor = if (nibActive) {
                    scheme.onSurfaceVariant
                } else {
                    scheme.onSurfaceVariant.copy(alpha = 0.3f)
                }

                val hiLayout = textMeasurer.measure(nibHi.toString(), idxStyle)
                val loLayout = textMeasurer.measure(nibLo.toString(), idxStyle)
                drawText(hiLayout, color = idxColor, topLeft = Offset(nibX + 1f, rowTopY))
                drawText(
                    loLayout,
                    color = idxColor,
                    topLeft = Offset(nibX + nibbleW - loLayout.size.width - 1f, rowTopY),
                )

                for (bInNib in 0 until 4) {
                    val bit = nibHi - bInNib
                    val enabled = bit < bitCount
                    val isOne = enabled && ((rawBits shr bit) and 1uL) == 1uL
                    val bx = nibX + bInNib * (bitW + bitGapPx)

                    val fill = when {
                        !enabled -> scheme.surfaceContainerLowest.copy(alpha = 0.45f)
                        isOne -> scheme.primary
                        else -> scheme.surfaceContainerHigh
                    }
                    val border = when {
                        !enabled -> scheme.outlineVariant.copy(alpha = 0.25f)
                        isOne -> scheme.primary
                        else -> scheme.outlineVariant
                    }
                    val fg = when {
                        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.25f)
                        isOne -> scheme.onPrimary
                        else -> scheme.onSurfaceVariant
                    }

                    drawRoundRect(
                        color = fill,
                        topLeft = Offset(bx, tileTopY),
                        size = Size(bitW, tileH),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = border,
                        topLeft = Offset(bx, tileTopY),
                        size = Size(bitW, tileH),
                        cornerRadius = corner,
                        style = Stroke(width = strokeW),
                    )

                    val glyph = if (isOne) oneLayout else zeroLayout
                    drawText(
                        textLayoutResult = glyph,
                        color = fg,
                        topLeft = Offset(
                            x = bx + (bitW - glyph.size.width) * 0.5f,
                            y = tileTopY + (tileH - glyph.size.height) * 0.5f,
                        ),
                    )
                }
            }
        }
    }
}
