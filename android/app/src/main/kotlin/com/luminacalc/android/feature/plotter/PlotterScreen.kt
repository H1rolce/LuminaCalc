package com.luminacalc.android.feature.plotter

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.theme.LuminaTheme
import com.luminacalc.android.ui.theme.monoTabularStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun PlotterScreen(
    state: PlotterUiState,
    viewport: PlotViewportBounds,
    viewModel: PlotterViewModel,
    onSnapPersisted: (Boolean) -> Unit,
    onCopyCoords: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val haptics = LocalLuminaHaptics.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val isWide = with(density) { LocalWindowInfo.current.containerSize.width.toDp() >= 640.dp }
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    val anyAnimating = state.params.any { it.animating }
    LaunchedEffect(anyAnimating) {
        if (!anyAnimating) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = (now - lastNanos) / 1_000_000_000.0
                    viewModel.stepAnimations(dt)
                }
                lastNanos = now
            }
        }
    }

    if (isWide) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlotControlsPane(
                state = state,
                viewModel = viewModel,
                onSnapPersisted = onSnapPersisted,
                isImeVisible = isImeVisible,
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1.35f).fillMaxHeight(),
            ) {
                PlotCanvas(
                    viewport = viewport,
                    renderData = state.renderData,
                    snapEnabled = state.snapEnabled,
                    traceMode = state.traceMode,
                    onViewportChanged = viewModel::updateViewport,
                    onEvalAtX = viewModel::evalCurveAtX,
                    onCopyCoords = onCopyCoords,
                    onCanvasTap = { focusManager.clearFocus() },
                )
            }
        }
    } else {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            val targetCanvasHeight = if (isImeVisible) {
                (maxHeight * 0.36f)
                    .coerceIn(130.dp, 156.dp)
                    .coerceAtMost((maxHeight - 148.dp).coerceAtLeast(96.dp))
            } else {
                (maxHeight * 0.48f).coerceIn(190.dp, 380.dp)
            }
            val animatedCanvasHeight by animateDpAsState(
                targetValue = targetCanvasHeight,
                label = "plotCanvasHeight",
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Top interactive 2D Graph Canvas (outside verticalScroll to preserve pan/zoom gestures)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(animatedCanvasHeight),
                ) {
                    PlotCanvas(
                        viewport = viewport,
                        renderData = state.renderData,
                        snapEnabled = state.snapEnabled,
                        traceMode = state.traceMode,
                        onViewportChanged = viewModel::updateViewport,
                        onEvalAtX = viewModel::evalCurveAtX,
                        onCopyCoords = onCopyCoords,
                        onCanvasTap = { focusManager.clearFocus() },
                    )
                }

                // Quick Canvas Controls Strip (Trace / Pan / Snap / Reset)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = state.traceMode,
                        onClick = {
                            haptics.toggle(!state.traceMode)
                            viewModel.setTraceMode(!state.traceMode)
                        },
                        label = { Text(if (state.traceMode) strings.plotTraceMode else strings.plotPanMode) },
                    )
                    FilterChip(
                        selected = state.snapEnabled,
                        onClick = {
                            val next = !state.snapEnabled
                            haptics.toggle(next)
                            viewModel.setSnapEnabled(next)
                            onSnapPersisted(next)
                        },
                        label = { Text(strings.plotSnapPoints) },
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            haptics.tap()
                            viewModel.resetViewport()
                        },
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                        Text(strings.plotResetView)
                    }
                }

                // Independently scrollable Functions + Parameter Sliders Pane
                PlotControlsPane(
                    state = state,
                    viewModel = viewModel,
                    onSnapPersisted = onSnapPersisted,
                    isImeVisible = isImeVisible,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    showCanvasToggles = false,
                )
            }
        }
    }
}

@Composable
private fun PlotControlsPane(
    state: PlotterUiState,
    viewModel: PlotterViewModel,
    onSnapPersisted: (Boolean) -> Unit,
    isImeVisible: Boolean,
    modifier: Modifier = Modifier,
    showCanvasToggles: Boolean = true,
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current
    var pendingFocusNewCurve by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showCanvasToggles) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = state.traceMode,
                    onClick = {
                        haptics.toggle(!state.traceMode)
                        viewModel.setTraceMode(!state.traceMode)
                    },
                    label = { Text(if (state.traceMode) strings.plotTraceMode else strings.plotPanMode) },
                )
                FilterChip(
                    selected = state.snapEnabled,
                    onClick = {
                        val next = !state.snapEnabled
                        haptics.toggle(next)
                        viewModel.setSnapEnabled(next)
                        onSnapPersisted(next)
                    },
                    label = { Text(strings.plotSnapPoints) },
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { haptics.tap(); viewModel.resetViewport() }) {
                    Icon(Icons.Outlined.RestartAlt, contentDescription = strings.plotResetView)
                }
            }
        }

        // Functions header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = strings.plotFunctions,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    haptics.tap()
                    pendingFocusNewCurve = true
                    viewModel.addExpression()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                Text(strings.plotAddFn)
            }
        }

        // Curve input cards
        state.curves.forEachIndexed { idx, curve ->
            key(curve.id) {
                CurveInputCard(
                    curve = curve,
                    canRemove = state.curves.size > 1,
                    isImeVisible = isImeVisible,
                    autoFocusOnMount = pendingFocusNewCurve && idx == state.curves.lastIndex,
                    onAutoFocusConsumed = { pendingFocusNewCurve = false },
                    onToggleVisibility = { viewModel.toggleCurveVisibility(curve.id) },
                    onExprChange = { viewModel.updateCurveExpr(curve.id, it) },
                    onRemove = { viewModel.removeCurve(curve.id) },
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Parameter sliders
        Text(
            text = strings.plotParams,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (state.params.isEmpty()) {
            Text(
                text = strings.plotNoParams,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.params.forEach { param ->
                var lastBucket by remember(param.name) {
                    mutableIntStateOf((param.value * 10.0).roundToInt())
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        haptics.toggle(!param.animating)
                                        viewModel.toggleParamAnimating(param.name)
                                    },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = if (param.animating) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        tint = if (param.animating) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "${param.name} = ${String.format(Locale.US, "%.2f", param.value)}",
                                    style = monoTabularStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                    color = syntax.assign,
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptics.tap()
                                    viewModel.resetParam(param.name)
                                },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null)
                            }
                        }

                        Slider(
                            value = param.value.toFloat().coerceIn(param.min.toFloat(), param.max.toFloat()),
                            onValueChange = { raw ->
                                val bucket = (raw * 10f).roundToInt()
                                if (bucket != lastBucket) {
                                    lastBucket = bucket
                                    haptics.tick()
                                }
                                viewModel.setParamValue(param.name, raw.toDouble())
                            },
                            valueRange = param.min.toFloat()..param.max.toFloat().coerceAtLeast(param.min.toFloat() + 0.01f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CurveInputCard(
    curve: PlotCurveUi,
    canRemove: Boolean,
    isImeVisible: Boolean,
    autoFocusOnMount: Boolean,
    onAutoFocusConsumed: () -> Unit,
    onToggleVisibility: () -> Unit,
    onExprChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current
    val focusManager = LocalFocusManager.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(autoFocusOnMount) {
        if (autoFocusOnMount) {
            focusRequester.requestFocus()
            onAutoFocusConsumed()
        }
    }

    LaunchedEffect(isFocused, isImeVisible) {
        if (isFocused) {
            bringIntoViewRequester.bringIntoView()
            if (isImeVisible) {
                delay(240)
                bringIntoViewRequester.bringIntoView()
            }
        }
    }

    val curveColor = syntax.plotColors[curve.colorIdx % syntax.plotColors.size]
    val borderStroke = when {
        curve.errorMessage != null -> BorderStroke(1.dp, syntax.error.copy(alpha = 0.7f))
        isFocused -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = borderStroke,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptics.toggle(!curve.visible)
                            onToggleVisibility()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(
                                if (curve.visible) curveColor else curveColor.copy(alpha = 0.25f),
                            ),
                    )
                }

                BasicTextField(
                    value = curve.expr,
                    onValueChange = onExprChange,
                    singleLine = true,
                    textStyle = monoTabularStyle(fontSize = 15.sp).copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                    ),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (curve.expr.isEmpty()) {
                                Text(
                                    text = strings.plotExprHint,
                                    style = monoTabularStyle(fontSize = 15.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onFocusChanged { isFocused = it.isFocused },
                )

                if (canRemove) {
                    IconButton(
                        onClick = {
                            haptics.tap()
                            onRemove()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = strings.clear)
                    }
                }
            }

            if (curve.errorMessage != null) {
                Text(
                    text = curve.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = syntax.error,
                    modifier = Modifier.padding(start = 40.dp, bottom = 4.dp),
                )
            }
        }
    }
}
