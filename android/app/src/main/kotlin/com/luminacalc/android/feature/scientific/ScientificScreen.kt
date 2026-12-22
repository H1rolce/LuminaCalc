package com.luminacalc.android.feature.scientific

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.i18n.SCIENTIFIC_CONSTANTS
import com.luminacalc.android.ui.theme.LuminaTheme
import com.luminacalc.android.ui.theme.monoTabularStyle
import com.luminacalc.ffi.FfiAfterCommit
import com.luminacalc.ffi.FfiAngleUnit
import com.luminacalc.ffi.FfiDisplayMode
import com.luminacalc.ffi.FfiErrorCategory

private enum class CalcKeyTone {
    DIGIT,
    SCI,
    SD,
    OP,
    DANGER,
    ACCENT,
    SHIFT,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScientificScreen(
    state: ScientificUiState,
    viewModel: ScientificViewModel,
    onAnglePersisted: (Int) -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    onSendToNotebook: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val haptics = LocalLuminaHaptics.current
    val isWide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 640.dp }

    var showHistorySheet by remember { mutableStateOf(false) }
    var showConstantsSheet by remember { mutableStateOf(false) }

    if (isWide) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.95f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScientificDisplayCard(
                    state = state,
                    viewModel = viewModel,
                    onAnglePersisted = onAnglePersisted,
                    onCopy = onCopy,
                    onSendToNotebook = onSendToNotebook,
                    onOpenHistory = { showHistorySheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.52f),
                )
                ScientificHistoryCard(
                    history = state.history,
                    onRecall = { idx ->
                        haptics.tap()
                        viewModel.recallHistory(idx)
                    },
                    onCopy = onCopy,
                    onClear = {
                        haptics.toggle(false)
                        viewModel.clearHistory()
                    },
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxWidth(),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ScientificKeypad(
                    state = state,
                    viewModel = viewModel,
                    onAnglePersisted = onAnglePersisted,
                    onOpenConstants = { showConstantsSheet = true },
                )
            }
        }
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val isCompactMultiWindow = maxHeight < 520.dp

            if (isCompactMultiWindow) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScientificDisplayCard(
                        state = state,
                        viewModel = viewModel,
                        onAnglePersisted = onAnglePersisted,
                        onCopy = onCopy,
                        onSendToNotebook = onSendToNotebook,
                        onOpenHistory = { showHistorySheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(188.dp),
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScientificKeypad(
                            state = state,
                            viewModel = viewModel,
                            onAnglePersisted = onAnglePersisted,
                            onOpenConstants = { showConstantsSheet = true },
                            useWeightedRows = false,
                            sciKeyHeight = 42.dp,
                            numKeyHeight = 48.dp,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ScientificDisplayCard(
                        state = state,
                        viewModel = viewModel,
                        onAnglePersisted = onAnglePersisted,
                        onCopy = onCopy,
                        onSendToNotebook = onSendToNotebook,
                        onOpenHistory = { showHistorySheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.32f),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.68f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScientificKeypad(
                            state = state,
                            viewModel = viewModel,
                            onAnglePersisted = onAnglePersisted,
                            onOpenConstants = { showConstantsSheet = true },
                            useWeightedRows = true,
                        )
                    }
                }
            }
        }
    }

    if (showHistorySheet) {
        val historySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            sheetState = historySheetState,
            modifier = Modifier.statusBarsPadding(),
            contentWindowInsets = {
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(strings.sciHistory, style = MaterialTheme.typography.headlineSmall)
                    if (state.history.isNotEmpty()) {
                        TextButton(onClick = {
                            haptics.toggle(false)
                            viewModel.clearHistory()
                        }) {
                            Text(strings.clear)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ScientificHistoryList(
                    history = state.history,
                    onRecall = { idx ->
                        haptics.tap()
                        viewModel.recallHistory(idx)
                        showHistorySheet = false
                    },
                    onCopy = onCopy,
                    contentPadding = PaddingValues(top = 4.dp, bottom = navBarBottom + 16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }

    if (showConstantsSheet) {
        val constantsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        ModalBottomSheet(
            onDismissRequest = { showConstantsSheet = false },
            sheetState = constantsSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            modifier = Modifier.statusBarsPadding(),
            contentWindowInsets = {
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = strings.sciConstants,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyColumn(
                    contentPadding = PaddingValues(top = 4.dp, bottom = navBarBottom + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    itemsIndexed(SCIENTIFIC_CONSTANTS) { _, item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable {
                                    haptics.tap()
                                    viewModel.insertToken(item.token, FfiAfterCommit.REPLACE)
                                    showConstantsSheet = false
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = item.symbol,
                                        style = monoTabularStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                                        color = LuminaTheme.syntax.constant,
                                    )
                                    Text(
                                        text = item.localizedName(strings.ffiLang),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = item.preview,
                                    style = monoTabularStyle(fontSize = 12.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScientificDisplayCard(
    state: ScientificUiState,
    viewModel: ScientificViewModel,
    onAnglePersisted: (Int) -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    onSendToNotebook: (String) -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            // Status pills + compact navigation/history bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    label = "SHIFT",
                    active = state.shift,
                    activeColor = syntax.warning,
                    onClick = {
                        haptics.toggle(!state.shift)
                        viewModel.toggleShift()
                    },
                )
                StatusPill(
                    label = "HYP",
                    active = state.hyp,
                    activeColor = MaterialTheme.colorScheme.primary,
                    onClick = {
                        haptics.toggle(!state.hyp)
                        viewModel.toggleHyp()
                    },
                )
                StatusPill(
                    label = when (state.angleUnit) {
                        FfiAngleUnit.DEG -> "DEG"
                        FfiAngleUnit.RAD -> "RAD"
                        FfiAngleUnit.GRAD -> "GRAD"
                    },
                    active = true,
                    activeColor = syntax.unit,
                    onClick = {
                        haptics.toggle(true)
                        viewModel.cycleAngleUnit(onAnglePersisted)
                    },
                )
                StatusPill(
                    label = when (state.displayMode) {
                        FfiDisplayMode.FRACTION -> "FRAC"
                        FfiDisplayMode.MIXED_FRACTION -> "a b/c"
                        FfiDisplayMode.DECIMAL -> "DEC"
                        FfiDisplayMode.ENGINEERING -> "ENG"
                    },
                    active = true,
                    activeColor = MaterialTheme.colorScheme.tertiary,
                    onClick = {
                        haptics.confirm()
                        viewModel.cycleDisplayMode()
                    },
                )
                if (state.memoryPreview != null) {
                    StatusPill(
                        label = "M",
                        active = true,
                        activeColor = syntax.number,
                        onClick = {
                            haptics.tap()
                            viewModel.insertToken("M", FfiAfterCommit.REPLACE)
                        },
                    )
                }
            }

            // Isolated, clipped, 2D-scrollable formula area between status badges and D-pad arrows
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 4.dp)
                    .clipToBounds(),
            ) {
                MathDisplayCanvas(
                    expr = state.expr,
                    ast = state.mathAst,
                    cursorByte = state.cursorByte,
                    onTapBytePos = { bytePos ->
                        haptics.tap()
                        viewModel.setCursorByte(bytePos)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Cursor D-Pad + Undo + History + Send to Notebook
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { haptics.tap(); viewModel.moveLeft() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = "Left",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = { haptics.tap(); viewModel.jumpUp() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowUp,
                            contentDescription = "Up",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = { haptics.tap(); viewModel.jumpDown() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Down",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = { haptics.tap(); viewModel.moveRight() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Right",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    if (state.canUndo) {
                        IconButton(
                            onClick = { haptics.tap(); viewModel.undo() },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Undo,
                                contentDescription = "Undo",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.expr.isNotBlank() && !state.hasEmptySlot) {
                        IconButton(
                            onClick = {
                                haptics.confirm()
                                onSendToNotebook(state.expr.trim())
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.NoteAdd,
                                contentDescription = strings.sciSendNotebook,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            haptics.tap()
                            onOpenHistory()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = strings.sciHistory,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Result Row (2D stacked fraction or tabular decimal/engineering + alt readout)
            val resultColor = if (state.committed) syntax.success else MaterialTheme.colorScheme.onSurface
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = state.plainResult != null && state.mainResult != null) {
                        val plain = state.plainResult ?: return@clickable
                        val main = state.mainResult ?: return@clickable
                        haptics.confirm()
                        onCopy(plain, main)
                    }
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (state.altResult != null) {
                    Text(
                        text = state.altResult,
                        style = monoTabularStyle(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                } else {
                    Spacer(Modifier.size(4.dp))
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    when {
                        state.errorMessage != null -> {
                            val prefix = if (state.errorCategory == FfiErrorCategory.SYNTAX) {
                                strings.sciSyntaxError
                            } else {
                                strings.sciMathError
                            }
                            Text(
                                text = "$prefix: ${state.errorMessage}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = syntax.error,
                                textAlign = TextAlign.End,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        state.stackedFraction != null -> {
                            StackedFractionResultCanvas(
                                fraction = state.stackedFraction,
                                color = resultColor,
                                height = 48.dp,
                            )
                        }
                        state.mainResult != null -> {
                            Text(
                                text = state.mainResult,
                                style = monoTabularStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                                color = resultColor,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        else -> {
                            Text(
                                text = if (state.hasEmptySlot) "…" else "0",
                                style = monoTabularStyle(fontSize = 26.sp, fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) activeColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) activeColor.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .heightIn(min = 28.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ColumnScope.ScientificKeypad(
    state: ScientificUiState,
    viewModel: ScientificViewModel,
    onAnglePersisted: (Int) -> Unit,
    onOpenConstants: () -> Unit,
    useWeightedRows: Boolean = false,
    sciKeyHeight: Dp = 46.dp,
    numKeyHeight: Dp = 52.dp,
) {
    val haptics = LocalLuminaHaptics.current
    val shift = state.shift
    val hyp = state.hyp

    val sciRowMod = if (useWeightedRows) Modifier.fillMaxWidth().weight(0.86f) else Modifier.fillMaxWidth()
    val numRowMod = if (useWeightedRows) Modifier.fillMaxWidth().weight(1.14f) else Modifier.fillMaxWidth()
    val effectiveSciHeight = if (useWeightedRows) Dp.Unspecified else sciKeyHeight
    val effectiveNumHeight = if (useWeightedRows) Dp.Unspecified else numKeyHeight

    // Row 1 (6 keys): SHIFT | HYP | DEG | CONST | π (e) | log₂ (τ)
    Row(
        modifier = sciRowMod,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        CalcKeyButton(
            mainLabel = "SHIFT",
            shiftLabel = "",
            tone = CalcKeyTone.SHIFT,
            active = shift,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            onClick = {
                haptics.toggle(!shift)
                viewModel.toggleShift()
            },
            modifier = Modifier.weight(1f),
        )
        CalcKeyButton(
            mainLabel = "HYP",
            shiftLabel = "",
            tone = CalcKeyTone.SCI,
            active = hyp,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            onClick = {
                haptics.toggle(!hyp)
                viewModel.toggleHyp()
            },
            modifier = Modifier.weight(1f),
        )
        CalcKeyButton(
            mainLabel = when (state.angleUnit) {
                FfiAngleUnit.DEG -> "DEG"
                FfiAngleUnit.RAD -> "RAD"
                FfiAngleUnit.GRAD -> "GRAD"
            },
            shiftLabel = "",
            tone = CalcKeyTone.SCI,
            active = false,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            onClick = {
                haptics.toggle(true)
                viewModel.cycleAngleUnit(onAnglePersisted)
            },
            modifier = Modifier.weight(1f),
        )
        CalcKeyButton(
            mainLabel = "CONST",
            shiftLabel = "",
            tone = CalcKeyTone.SCI,
            active = false,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            onClick = {
                haptics.tap()
                onOpenConstants()
            },
            modifier = Modifier.weight(1f),
        )
        CalcKeyButton(
            mainLabel = "π",
            shiftLabel = "e",
            tone = CalcKeyTone.SCI,
            active = false,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            onClick = {
                haptics.tap()
                viewModel.insertToken(if (shift) "e" else "pi", FfiAfterCommit.REPLACE)
            },
            modifier = Modifier.weight(1f),
        )
        CalcKeyButton(
            mainLabel = "log₂",
            shiftLabel = "τ",
            tone = CalcKeyTone.SCI,
            active = false,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            onClick = {
                haptics.tap()
                viewModel.insertToken(if (shift) "tau" else "log2(", FfiAfterCommit.REPLACE)
            },
            modifier = Modifier.weight(1f),
        )
    }

    // Row 2 (6 keys): a/b (a b/c) | √ (³√) | x² (x³) | xʸ (ʸ√x) | log (10ˣ) | ln (eˣ)
    Row(modifier = sciRowMod, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        CalcKeyButton("a/b", "a b/c", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertFraction(shift)
        }
        CalcKeyButton("√", "³√", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "cbrt(" else "sqrt(", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("x²", "x³", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "³" else "²", FfiAfterCommit.CHAIN_ANS)
        }
        CalcKeyButton("xʸ", "ʸ√x", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "^(1/" else "^", FfiAfterCommit.CHAIN_ANS)
        }
        CalcKeyButton("log", "10ˣ", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "10^(" else "log(", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("ln", "eˣ", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "exp(" else "ln(", FfiAfterCommit.REPLACE)
        }
    }

    // Row 3 (6 keys): x⁻¹ (x!) | (-) (abs) | MC | sin (sin⁻¹) | cos (cos⁻¹) | tan (tan⁻¹)
    Row(modifier = sciRowMod, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        CalcKeyButton("x⁻¹", "x!", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "!" else "^(-1)", FfiAfterCommit.CHAIN_ANS)
        }
        CalcKeyButton("(-)", "abs", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "abs(" else "-", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("MC", "", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap()
            viewModel.memClear()
        }
        CalcKeyButton(
            if (hyp) "sinh" else "sin",
            if (hyp) "sinh⁻¹" else "sin⁻¹",
            CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f),
        ) {
            haptics.tap()
            if (hyp) {
                viewModel.insertHypToken(if (shift) "asinh(" else "sinh(", FfiAfterCommit.REPLACE)
            } else {
                viewModel.insertToken(if (shift) "asin(" else "sin(", FfiAfterCommit.REPLACE)
            }
        }
        CalcKeyButton(
            if (hyp) "cosh" else "cos",
            if (hyp) "cosh⁻¹" else "cos⁻¹",
            CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f),
        ) {
            haptics.tap()
            if (hyp) {
                viewModel.insertHypToken(if (shift) "acosh(" else "cosh(", FfiAfterCommit.REPLACE)
            } else {
                viewModel.insertToken(if (shift) "acos(" else "cos(", FfiAfterCommit.REPLACE)
            }
        }
        CalcKeyButton(
            if (hyp) "tanh" else "tan",
            if (hyp) "tanh⁻¹" else "tan⁻¹",
            CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f),
        ) {
            haptics.tap()
            if (hyp) {
                viewModel.insertHypToken(if (shift) "atanh(" else "tanh(", FfiAfterCommit.REPLACE)
            } else {
                viewModel.insertToken(if (shift) "atan(" else "tan(", FfiAfterCommit.REPLACE)
            }
        }
    }

    // Row 4 (6 keys): MR (STO) | ENG | ( (%) | ) (,) | S⇔D (d/c) | M+ (M-)
    Row(modifier = sciRowMod, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        CalcKeyButton("MR", "STO", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.memStore() else viewModel.insertToken("M", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton(
            mainLabel = "ENG",
            shiftLabel = "",
            tone = CalcKeyTone.SCI,
            active = state.displayMode == FfiDisplayMode.ENGINEERING,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            modifier = Modifier.weight(1f),
        ) {
            haptics.toggle(state.displayMode != FfiDisplayMode.ENGINEERING)
            viewModel.toggleEngineering()
        }
        CalcKeyButton("(", "%", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken("%", FfiAfterCommit.CHAIN_ANS) else viewModel.insertOpenParen()
        }
        CalcKeyButton(")", ",", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken(", ", FfiAfterCommit.KEEP) else viewModel.insertCloseParen()
        }
        CalcKeyButton(
            mainLabel = "S⇔D",
            shiftLabel = "d/c",
            tone = CalcKeyTone.SD,
            active = state.displayMode == FfiDisplayMode.FRACTION || state.displayMode == FfiDisplayMode.MIXED_FRACTION,
            shiftActive = shift,
            minHeight = effectiveSciHeight,
            modifier = Modifier.weight(1f),
        ) {
            haptics.confirm()
            viewModel.toggleSd(false)
        }
        CalcKeyButton("M+", "M-", CalcKeyTone.SCI, false, shift, effectiveSciHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.memAdd(-1) else viewModel.memAdd(1)
        }
    }

    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        modifier = Modifier.padding(vertical = 1.dp),
    )

    // Row 5 (5 keys): 7 (mod) | 8 | 9 (gcd) | DEL | AC
    Row(modifier = numRowMod, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CalcKeyButton("7", "mod", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken(" mod ", FfiAfterCommit.CHAIN_ANS)
            else viewModel.insertToken("7", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("8", "", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            viewModel.insertToken("8", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("9", "gcd", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "gcd(" else "9", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("DEL", "", CalcKeyTone.DANGER, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.backspace()
        }
        CalcKeyButton("AC", "", CalcKeyTone.DANGER, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.toggle(false); viewModel.clearAll()
        }
    }

    // Row 6 (5 keys): 4 (lcm) | 5 (hypot) | 6 (round) | × (nPr) | ÷ (nCr)
    Row(modifier = numRowMod, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CalcKeyButton("4", "lcm", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "lcm(" else "4", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("5", "hypot", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "hypot(" else "5", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("6", "round", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "round(" else "6", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("×", "nPr", CalcKeyTone.OP, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken("nPr(", FfiAfterCommit.REPLACE)
            else viewModel.insertToken(" * ", FfiAfterCommit.CHAIN_ANS)
        }
        CalcKeyButton("÷", "nCr", CalcKeyTone.OP, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken("nCr(", FfiAfterCommit.REPLACE)
            else viewModel.insertToken(" ÷ ", FfiAfterCommit.CHAIN_ANS)
        }
    }

    // Row 7 (5 keys): 1 (floor) | 2 (ceil) | 3 (trunc) | + (max) | − (min)
    Row(modifier = numRowMod, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CalcKeyButton("1", "floor", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "floor(" else "1", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("2", "ceil", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "ceil(" else "2", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("3", "trunc", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "trunc(" else "3", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("+", "max", CalcKeyTone.OP, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken("max(", FfiAfterCommit.REPLACE)
            else viewModel.insertToken(" + ", FfiAfterCommit.CHAIN_ANS)
        }
        CalcKeyButton("−", "min", CalcKeyTone.OP, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertToken("min(", FfiAfterCommit.REPLACE)
            else viewModel.insertToken(" - ", FfiAfterCommit.CHAIN_ANS)
        }
    }

    // Row 8 (5 keys): 0 (Rnd) | . (Ran#) | ×10ˣ | Ans | =
    Row(modifier = numRowMod, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CalcKeyButton("0", "Rnd", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(if (shift) "round(" else "0", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton(".", "Ran#", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            if (shift) viewModel.insertRandom() else viewModel.insertToken(".", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("×10ˣ", "", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap(); viewModel.insertToken(" * 10^", FfiAfterCommit.CHAIN_ANS)
        }
        CalcKeyButton("Ans", "", CalcKeyTone.DIGIT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            haptics.tap()
            viewModel.insertToken("Ans", FfiAfterCommit.REPLACE)
        }
        CalcKeyButton("=", "", CalcKeyTone.ACCENT, false, shift, effectiveNumHeight, Modifier.weight(1f)) {
            viewModel.evaluateCommit { isError ->
                if (isError) haptics.reject() else haptics.confirm()
            }
        }
    }
}

@Composable
private fun CalcKeyButton(
    mainLabel: String,
    shiftLabel: String,
    tone: CalcKeyTone,
    active: Boolean,
    shiftActive: Boolean,
    minHeight: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val syntax = LuminaTheme.syntax
    val isDark = syntax.isDark

    val (container, content) = when (tone) {
        CalcKeyTone.DIGIT -> if (isDark) {
            scheme.surfaceContainerHighest to scheme.onSurface
        } else {
            scheme.surfaceContainerLowest to scheme.onSurface
        }
        CalcKeyTone.SCI -> if (active) {
            scheme.primaryContainer to scheme.onPrimaryContainer
        } else if (isDark) {
            scheme.surfaceContainer to scheme.onSurface
        } else {
            scheme.surfaceContainerHigh to scheme.onSurface
        }
        CalcKeyTone.SD -> if (active) {
            scheme.primaryContainer to scheme.onPrimaryContainer
        } else {
            (if (isDark) scheme.surfaceContainer else scheme.surfaceContainerHigh) to scheme.primary
        }
        CalcKeyTone.OP -> scheme.secondaryContainer to scheme.onSecondaryContainer
        CalcKeyTone.DANGER -> scheme.errorContainer to scheme.onErrorContainer
        CalcKeyTone.ACCENT -> scheme.primary to scheme.onPrimary
        CalcKeyTone.SHIFT -> if (active) {
            syntax.warning to Color(0xFF14151C)
        } else {
            syntax.warning.copy(alpha = 0.16f) to syntax.warning
        }
    }

    val border: BorderStroke? = when (tone) {
        CalcKeyTone.DIGIT -> if (isDark) null else BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.55f))
        CalcKeyTone.SCI -> if (active) BorderStroke(1.dp, scheme.primary.copy(alpha = 0.50f)) else null
        CalcKeyTone.SD -> BorderStroke(1.dp, scheme.primary.copy(alpha = if (active) 0.55f else 0.45f))
        CalcKeyTone.SHIFT -> if (active) null else BorderStroke(1.dp, syntax.warning.copy(alpha = 0.42f))
        CalcKeyTone.OP, CalcKeyTone.DANGER, CalcKeyTone.ACCENT -> null
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = container,
        contentColor = content,
        border = border,
        modifier = if (minHeight == Dp.Unspecified) {
            modifier.fillMaxHeight()
        } else {
            modifier.heightIn(min = minHeight)
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
        ) {
            if (shiftLabel.isNotEmpty()) {
                Text(
                    text = shiftLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = if (shiftActive) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (shiftActive) syntax.warning else content.copy(alpha = 0.62f),
                    maxLines = 1,
                )
            }
            Text(
                text = mainLabel,
                style = when (tone) {
                    CalcKeyTone.DIGIT -> if (mainLabel.length >= 3) {
                        monoTabularStyle(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        monoTabularStyle(fontSize = 18.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    CalcKeyTone.OP, CalcKeyTone.ACCENT -> monoTabularStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    CalcKeyTone.DANGER -> MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    else -> MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ScientificHistoryCard(
    history: List<SciHistoryItemUi>,
    onRecall: (Int) -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(strings.sciHistory, style = MaterialTheme.typography.titleMedium)
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClear) { Text(strings.clear) }
                }
            }
            ScientificHistoryList(
                history = history,
                onRecall = onRecall,
                onCopy = onCopy,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ScientificHistoryList(
    history: List<SciHistoryItemUi>,
    onRecall: (Int) -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 4.dp),
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current

    if (history.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 48.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(
                text = strings.sciHistoryEmpty,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier.fillMaxWidth(),
        ) {
            itemsIndexed(history) { idx, item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRecall(idx) },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = item.expr,
                            style = monoTabularStyle(fontSize = 13.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Text(
                                text = "= ${item.resultDisplay}",
                                style = monoTabularStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                                color = syntax.success,
                                modifier = Modifier.clickable {
                                    haptics.confirm()
                                    onCopy(item.resultPlain, item.resultDisplay)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
