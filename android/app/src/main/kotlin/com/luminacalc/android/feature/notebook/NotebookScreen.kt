package com.luminacalc.android.feature.notebook

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.R
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.i18n.rememberLocalizedResources
import com.luminacalc.android.ui.theme.LuminaSyntaxColors
import com.luminacalc.android.ui.theme.LuminaTheme
import com.luminacalc.android.ui.theme.monoTabularStyle
import com.luminacalc.ffi.FfiHighlightKind
import kotlinx.coroutines.launch

private val QUICK_TOKENS = listOf(
    " = ", "+", "-", "*", "/", "^", "(", ")", "%", "°", "π", "sqrt(", " in ", "#", "sum", "avg",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookScreen(
    state: NotebookUiState,
    onTextChange: (String) -> Unit,
    onLoadExamples: () -> Unit,
    onClear: () -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    onSendToPlotter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val isTabletSplit = with(density) {
        windowInfo.containerSize.width.toDp() >= 720.dp &&
            windowInfo.containerSize.height.toDp() >= 520.dp
    }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var tfv by remember { mutableStateOf(TextFieldValue(state.text, TextRange(state.text.length))) }
    LaunchedEffect(state.text) {
        if (state.text != tfv.text) {
            val newCursor = tfv.selection.end.coerceIn(0, state.text.length)
            tfv = TextFieldValue(state.text, TextRange(newCursor))
        }
    }

    val activeLogicalLine = remember(tfv.text, tfv.selection) {
        val cursor = tfv.selection.end.coerceIn(0, tfv.text.length)
        var line = 0
        for (idx in 0 until cursor) {
            if (tfv.text[idx] == '\n') line++
        }
        line
    }

    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    fun insertAtCursor(snippet: String) {
        val current = tfv.text
        val start = tfv.selection.min.coerceIn(0, current.length)
        val end = tfv.selection.max.coerceIn(start, current.length)
        val updated = current.substring(0, start) + snippet + current.substring(end)
        val nextCursor = start + snippet.length
        tfv = TextFieldValue(updated, TextRange(nextCursor))
        onTextChange(updated)
    }

    val sciTransform = remember(tfv.text) { transformScientificNotation(tfv.text) }
    val visualTransformation = remember(tfv.text, sciTransform, state.docHighlights, state.lines, syntax) {
        NotebookSyntaxTransformation(tfv.text, sciTransform, state.docHighlights, state.lines, syntax)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        // Compact toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${state.lines.size}",
                style = monoTabularStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButton(
                onClick = {
                    haptics.tap()
                    onLoadExamples()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp),
                )
                Text(text = strings.examples)
            }
            TextButton(
                onClick = {
                    haptics.toggle(false)
                    onClear()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 4.dp),
                )
                Text(text = strings.clear)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Main Split Content (Side-by-side on large tablets, editor + Material 3 BottomSheetScaffold on phones)
        if (isTabletSplit) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                NotebookEditorPane(
                    tfv = tfv,
                    onValueChange = { next ->
                        tfv = next
                        if (next.text != state.text) onTextChange(next.text)
                    },
                    placeholder = strings.nbPlaceholder,
                    visualTransformation = visualTransformation,
                    sciTransform = sciTransform,
                    activeLogicalLine = activeLogicalLine,
                    modifier = Modifier.weight(1.35f).fillMaxHeight(),
                )
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NotebookResultsPane(
                    lines = state.lines,
                    onCopy = onCopy,
                    onInsertRef = { lineNo ->
                        haptics.tap()
                        insertAtCursor("#$lineNo")
                    },
                    onSendToPlotter = onSendToPlotter,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            val res = rememberLocalizedResources()
            val scheme = MaterialTheme.colorScheme
            val dragHandleCd = res.getString(R.string.nb_results_drag_handle_cd)
            val toggleCd = res.getString(R.string.nb_results_toggle_cd)

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
                val handleHeight = 20.dp
                val effectivePeekHeight = 60.dp.coerceAtMost((maxHeight * 0.45f).coerceAtLeast(44.dp))
                val headerHeight = (effectivePeekHeight - handleHeight).coerceAtLeast(24.dp)
                val expandedSheetBodyHeight = (maxHeight * 0.84f - handleHeight)
                    .coerceAtLeast(headerHeight)
                    .coerceAtMost((maxHeight - handleHeight - 16.dp).coerceAtLeast(headerHeight))

                val sheetState = rememberStandardBottomSheetState(
                    initialValue = SheetValue.PartiallyExpanded,
                    skipHiddenState = true,
                )
                val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)

                // Auto-collapse when the soft keyboard opens so the edited line stays visible
                var prevImeVisible by remember { mutableStateOf(isImeVisible) }
                LaunchedEffect(isImeVisible) {
                    if (isImeVisible && !prevImeVisible && sheetState.currentValue == SheetValue.Expanded) {
                        sheetState.partialExpand()
                    }
                    prevImeVisible = isImeVisible
                }

                // Dismiss IME cleanly if user pulls up or taps to expand the output sheet
                LaunchedEffect(sheetState.targetValue) {
                    if (sheetState.targetValue == SheetValue.Expanded && isImeVisible) {
                        focusManager.clearFocus()
                    }
                }

                // Subtle haptic tick when the sheet settles into a new state
                var lastSettledValue by remember { mutableStateOf(sheetState.currentValue) }
                LaunchedEffect(sheetState.currentValue) {
                    if (sheetState.currentValue != lastSettledValue) {
                        lastSettledValue = sheetState.currentValue
                        haptics.tick()
                    }
                }

                val isSheetExpanded = sheetState.targetValue == SheetValue.Expanded

                fun toggleOutputSheet() {
                    haptics.tap()
                    scope.launch {
                        if (sheetState.currentValue == SheetValue.Expanded) {
                            sheetState.partialExpand()
                        } else {
                            if (isImeVisible) focusManager.clearFocus()
                            sheetState.expand()
                        }
                    }
                }

                BottomSheetScaffold(
                    scaffoldState = scaffoldState,
                    modifier = Modifier.fillMaxSize(),
                    sheetPeekHeight = effectivePeekHeight,
                    sheetShape = BottomSheetDefaults.ExpandedShape,
                    sheetContainerColor = BottomSheetDefaults.ContainerColor,
                    sheetContentColor = scheme.onSurface,
                    sheetTonalElevation = 0.dp,
                    sheetShadowElevation = BottomSheetDefaults.Elevation,
                    containerColor = scheme.surface,
                    sheetDragHandle = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(handleHeight)
                                .clickable(onClickLabel = dragHandleCd) { toggleOutputSheet() }
                                .semantics { contentDescription = dragHandleCd },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(32.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(scheme.onSurfaceVariant.copy(alpha = 0.4f)),
                            )
                        }
                    },
                    sheetContent = {
                        NotebookOutputSheetContent(
                            lines = state.lines,
                            activeLogicalLine = activeLogicalLine,
                            isExpanded = isSheetExpanded,
                            headerHeight = headerHeight,
                            sheetBodyHeight = expandedSheetBodyHeight,
                            toggleContentDescription = toggleCd,
                            onToggle = ::toggleOutputSheet,
                            onCopy = onCopy,
                            onInsertRef = { lineNo ->
                                haptics.tap()
                                insertAtCursor("#$lineNo")
                            },
                            onSendToPlotter = onSendToPlotter,
                        )
                    },
                ) { innerPadding ->
                    NotebookEditorPane(
                        tfv = tfv,
                        onValueChange = { next ->
                            tfv = next
                            if (next.text != state.text) onTextChange(next.text)
                        },
                        placeholder = strings.nbPlaceholder,
                        visualTransformation = visualTransformation,
                        sciTransform = sciTransform,
                        activeLogicalLine = activeLogicalLine,
                        bottomContentPadding = innerPadding.calculateBottomPadding(),
                        onEditorFocused = {
                            if (sheetState.currentValue == SheetValue.Expanded) {
                                scope.launch { sheetState.partialExpand() }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Quick Symbol & Variable Bar docked directly above the system IME
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                if (state.variables.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(state.variables, key = { it.name }) { variable ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clickable {
                                        haptics.tap()
                                        insertAtCursor(variable.name)
                                    },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = "${variable.name} = ${variable.preview}",
                                        style = monoTabularStyle(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QUICK_TOKENS.forEach { tok ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .widthIn(min = 44.dp)
                                .clickable {
                                    haptics.tap()
                                    insertAtCursor(tok)
                                },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = tok.trim().ifEmpty { "=" },
                                    style = monoTabularStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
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
private fun NotebookEditorPane(
    tfv: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    visualTransformation: VisualTransformation,
    sciTransform: ScientificTransformResult,
    activeLogicalLine: Int,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp,
    onEditorFocused: () -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val editorStyle = monoTabularStyle(fontSize = 15.sp, lineHeight = 22.sp)
    val gutterStyle = monoTabularStyle(fontSize = 12.sp)
    val activeLineColor = MaterialTheme.colorScheme.primary
    val normalLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)

    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var wasFocused by remember { mutableStateOf(false) }

    val lineStartOffsets = remember(tfv.text) {
        buildList {
            add(0)
            val text = tfv.text
            for (idx in text.indices) {
                if (text[idx] == '\n') {
                    add(idx + 1)
                }
            }
        }
    }

    val gutterHeightDp = with(density) {
        (layoutResult?.size?.height ?: 24).toDp()
    }

    Row(
        modifier = modifier
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(scrollState)
            .padding(top = 10.dp, bottom = 10.dp + bottomContentPadding),
    ) {
        // Line numbers gutter anchored directly to BasicTextField TextLayoutResult geometry
        Canvas(
            modifier = Modifier
                .width(40.dp)
                .height(gutterHeightDp),
        ) {
            val layout = layoutResult ?: return@Canvas
            val maxOffset = layout.layoutInput.text.length
            val lineCount = layout.lineCount
            if (lineCount <= 0) return@Canvas
            val rightPadPx = 8.dp.toPx()

            for (idx in lineStartOffsets.indices) {
                val rawOffset = lineStartOffsets[idx].coerceIn(0, tfv.text.length)
                val offset = sciTransform.offsetMapping
                    .originalToTransformed(rawOffset)
                    .coerceIn(0, maxOffset)
                val visualLine = layout.getLineForOffset(offset)
                if (visualLine !in 0 until lineCount) continue

                val top = layout.getLineTop(visualLine)
                val bottom = layout.getLineBottom(visualLine)
                val isCurrent = idx == activeLogicalLine
                val label = (idx + 1).toString()
                val measured = textMeasurer.measure(
                    text = label,
                    style = gutterStyle.copy(
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                )
                val x = (size.width - rightPadPx - measured.size.width).coerceAtLeast(0f)
                val y = top + ((bottom - top) - measured.size.height) / 2f
                drawText(
                    textLayoutResult = measured,
                    color = if (isCurrent) activeLineColor else normalLineColor,
                    topLeft = Offset(x, y),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            if (tfv.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = editorStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                )
            }
            BasicTextField(
                value = tfv,
                onValueChange = onValueChange,
                onTextLayout = { layoutResult = it },
                textStyle = editorStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = visualTransformation,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && !wasFocused) {
                            onEditorFocused()
                        }
                        wasFocused = focusState.isFocused
                    },
            )
        }
    }
}

private fun resolvePreviewLine(
    lines: List<NotebookLineUi>,
    activeLogicalLine: Int,
): NotebookLineUi? {
    if (lines.isEmpty()) return null
    val current = lines.getOrNull(activeLogicalLine)
    if (current != null && (current.formattedResult != null || current.errorMessage != null)) {
        return current
    }
    val searchStart = (activeLogicalLine - 1).coerceAtMost(lines.lastIndex)
    for (idx in searchStart downTo 0) {
        val candidate = lines[idx]
        if (candidate.formattedResult != null) {
            return candidate
        }
    }
    return null
}

@Composable
private fun NotebookOutputSheetContent(
    lines: List<NotebookLineUi>,
    activeLogicalLine: Int,
    isExpanded: Boolean,
    headerHeight: Dp,
    sheetBodyHeight: Dp,
    toggleContentDescription: String,
    onToggle: () -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    onInsertRef: (Int) -> Unit,
    onSendToPlotter: (String) -> Unit,
) {
    val res = rememberLocalizedResources()
    val syntax = LuminaTheme.syntax
    val scheme = MaterialTheme.colorScheme

    val nonEmptyCount = remember(lines) {
        lines.count { it.formattedResult != null || it.errorMessage != null }
    }
    val previewLine = remember(lines, activeLogicalLine) {
        resolvePreviewLine(lines, activeLogicalLine)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(sheetBodyHeight),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight)
                .clickable(onClickLabel = toggleContentDescription) { onToggle() }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (previewLine != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = scheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "#${previewLine.lineNumber}",
                            style = monoTabularStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = if (previewLine.errorMessage != null) syntax.error else syntax.lineRef,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (previewLine.formattedResult != null) {
                        Text(
                            text = previewLine.formattedResult,
                            style = monoTabularStyle(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = syntax.success,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (previewLine.errorMessage != null) {
                        Text(
                            text = "! ${previewLine.errorMessage}",
                            style = MaterialTheme.typography.labelMedium,
                            color = syntax.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    val summaryText = if (nonEmptyCount > 0) {
                        res.getString(R.string.nb_results_count, nonEmptyCount)
                    } else {
                        res.getString(R.string.nb_results_empty)
                    }
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isExpanded) scheme.secondaryContainer else scheme.surfaceContainerHigh,
            ) {
                val toggleLabel = res.getString(
                    if (isExpanded) R.string.nb_results_all_expanded else R.string.nb_results_all_collapsed,
                    nonEmptyCount,
                )
                Text(
                    text = toggleLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpanded) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
        NotebookResultsPane(
            lines = lines,
            onCopy = onCopy,
            onInsertRef = onInsertRef,
            onSendToPlotter = onSendToPlotter,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun NotebookResultsPane(
    lines: List<NotebookLineUi>,
    onCopy: (text: String, label: String) -> Unit,
    onInsertRef: (Int) -> Unit,
    onSendToPlotter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current

    val nonEmptyLines = remember(lines) {
        lines.filter { it.formattedResult != null || it.errorMessage != null }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.clipToBounds(),
    ) {
        if (nonEmptyLines.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = strings.nbNoVars,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(nonEmptyLines, key = { it.lineNumber }) { line ->
                    var menuExpanded by remember { mutableStateOf(false) }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (line.errorMessage != null) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    if (line.formattedResult != null && line.plainResult != null) {
                                        menuExpanded = true
                                    } else {
                                        haptics.reject()
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                ) {
                                    Text(
                                        text = "#${line.lineNumber}",
                                        style = monoTabularStyle(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = syntax.lineRef,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                    Text(
                                        text = transformScientificNotation(line.source.trim()).transformed,
                                        style = monoTabularStyle(fontSize = 13.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                if (line.formattedResult != null) {
                                    Text(
                                        text = line.formattedResult,
                                        style = monoTabularStyle(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = syntax.success,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else if (line.errorMessage != null) {
                                    Text(
                                        text = "! ${line.errorMessage}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = syntax.error,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            if (line.plainResult != null && line.formattedResult != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.nbCopyFull) },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        haptics.confirm()
                                        onCopy(line.plainResult, line.formattedResult)
                                    },
                                )
                            }
                            if (line.numberOnlyResult != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.nbCopyNumber) },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        haptics.confirm()
                                        onCopy(line.numberOnlyResult, line.numberOnlyResult)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("${strings.nbInsertRef} #${line.lineNumber}") },
                                leadingIcon = { Icon(Icons.Outlined.Tag, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onInsertRef(line.lineNumber)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(strings.nbSendToPlot) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ShowChart, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    haptics.confirm()
                                    onSendToPlotter(line.source)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

internal data class ScientificTransformResult(
    val transformed: String,
    val offsetMapping: OffsetMapping,
)

private fun toSuperscriptChar(c: Char): Char = when (c) {
    '0' -> '\u2070'
    '1' -> '\u00B9'
    '2' -> '\u00B2'
    '3' -> '\u00B3'
    '4' -> '\u2074'
    '5' -> '\u2075'
    '6' -> '\u2076'
    '7' -> '\u2077'
    '8' -> '\u2078'
    '9' -> '\u2079'
    '+' -> '\u207A'
    '-' -> '\u207B'
    else -> c
}

/**
 * Pure, crash-proof bidirectional transformation that displays decimal scientific literals
 * matching `lumina-core`'s lexer rule (`1.380649e-23` -> `1.380649×10⁻²³`) while leaving
 * the underlying raw expression untouched and preserving Euler's `e`, hex literals, and comments.
 */
internal fun transformScientificNotation(raw: String): ScientificTransformResult {
    val n = raw.length
    if (n == 0 || (!raw.contains('e') && !raw.contains('E'))) {
        return ScientificTransformResult(raw, OffsetMapping.Identity)
    }

    val sb = StringBuilder(n + 16)
    val origToTrans = IntArray(n + 1)
    val transToOrigList = ArrayList<Int>(n + 17)
    var transformedAny = false

    fun emitVerbatimChar(rawIdx: Int) {
        origToTrans[rawIdx] = sb.length
        transToOrigList.add(rawIdx)
        sb.append(raw[rawIdx])
    }

    var i = 0
    while (i < n) {
        val c = raw[i]

        // 1. Line comments (`# ...` when not a `#12` line ref, or `// ...`): keep verbatim
        if ((c == '#' && (i + 1 >= n || raw[i + 1] !in '0'..'9')) ||
            (c == '/' && i + 1 < n && raw[i + 1] == '/')
        ) {
            while (i < n && raw[i] != '\n') {
                emitVerbatimChar(i)
                i++
            }
            continue
        }

        // 2. Identifiers (including Euler's `e`, `x1e`, units): keep verbatim
        if (c.isLetter() || c == '_') {
            emitVerbatimChar(i)
            i++
            while (i < n && (raw[i].isLetterOrDigit() || raw[i] == '_')) {
                emitVerbatimChar(i)
                i++
            }
            continue
        }

        // 3. Non-decimal radix literals (`0x...`, `0b...`, `0o...`): keep verbatim so `0x1e-2` never transforms
        if (c == '0' && i + 1 < n) {
            val p = raw[i + 1]
            val isHex = p == 'x' || p == 'X'
            val isBin = p == 'b' || p == 'B'
            val isOct = p == 'o' || p == 'O'
            if (isHex || isBin || isOct) {
                emitVerbatimChar(i)
                emitVerbatimChar(i + 1)
                i += 2
                while (i < n) {
                    val d = raw[i]
                    val ok = when {
                        isHex -> d in '0'..'9' || d in 'a'..'f' || d in 'A'..'F' || d == '_'
                        isBin -> d == '0' || d == '1' || d == '_'
                        else -> d in '0'..'7' || d == '_'
                    }
                    if (!ok) break
                    emitVerbatimChar(i)
                    i++
                }
                continue
            }
        }

        // 4. Decimal literal: check for `digits[.digits]?[eE][+-]?digits+`
        val startsDec = (c in '0'..'9') ||
            (c == '.' && i + 1 < n && raw[i + 1] in '0'..'9' && (i == 0 || (raw[i - 1] !in '0'..'9' && raw[i - 1] != '.')))
        if (startsDec) {
            var j = i
            var hasDigit = false
            var seenDot = false
            while (j < n) {
                val mc = raw[j]
                if (mc in '0'..'9') {
                    hasDigit = true
                    j++
                } else if (mc == '_') {
                    j++
                } else if (mc == '.' && !seenDot) {
                    seenDot = true
                    j++
                } else {
                    break
                }
            }
            if (hasDigit && j < n && (raw[j] == 'e' || raw[j] == 'E')) {
                var k = j + 1
                if (k < n && (raw[k] == '+' || raw[k] == '-')) {
                    k++
                }
                val expDigitsStart = k
                while (k < n && raw[k] in '0'..'9') {
                    k++
                }
                if (k > expDigitsStart) {
                    transformedAny = true
                    // Copy mantissa 1:1
                    while (i < j) {
                        emitVerbatimChar(i)
                        i++
                    }
                    // Map single 'e'/'E' char (index j) -> 3 chars "×10"
                    origToTrans[j] = sb.length
                    transToOrigList.add(j) // before '×' -> before 'e'
                    sb.append('×')
                    transToOrigList.add(j) // between '×' and '1' -> before 'e'
                    sb.append('1')
                    transToOrigList.add(j + 1) // between '1' and '0' -> after 'e'
                    sb.append('0')
                    i = j + 1
                    // Map exponent sign and digits 1:1 to BMP superscript chars
                    while (i < k) {
                        origToTrans[i] = sb.length
                        transToOrigList.add(i)
                        sb.append(toSuperscriptChar(raw[i]))
                        i++
                    }
                    continue
                }
            }
            while (i < j) {
                emitVerbatimChar(i)
                i++
            }
            continue
        }

        // 5. Any other character: 1:1 verbatim
        emitVerbatimChar(i)
        i++
    }

    if (!transformedAny) {
        return ScientificTransformResult(raw, OffsetMapping.Identity)
    }

    val transformed = sb.toString()
    origToTrans[n] = transformed.length
    transToOrigList.add(n)
    val transToOrig = IntArray(transToOrigList.size) { transToOrigList[it] }

    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int {
            val clamped = offset.coerceIn(0, n)
            return origToTrans[clamped].coerceIn(0, transformed.length)
        }

        override fun transformedToOriginal(offset: Int): Int {
            val clamped = offset.coerceIn(0, transformed.length)
            return transToOrig[clamped].coerceIn(0, n)
        }
    }
    return ScientificTransformResult(transformed, mapping)
}

private class NotebookSyntaxTransformation(
    private val cachedRaw: String,
    private val cachedTransform: ScientificTransformResult,
    private val spans: List<com.luminacalc.ffi.FfiHighlightSpan>,
    private val lines: List<NotebookLineUi>,
    private val syntax: LuminaSyntaxColors,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val rawLen = raw.length
        val tx = if (raw == cachedRaw) cachedTransform else transformScientificNotation(raw)
        val transformed = tx.transformed
        val outLen = transformed.length
        val mapping = tx.offsetMapping
        val builder = AnnotatedString.Builder(transformed)

        val headingRanges = lines
            .filter { it.isHeading }
            .map { it.docStartUtf16..(it.docStartUtf16 + it.source.length) }

        for (sp in spans) {
            val rawStart = sp.startUtf16.toInt().coerceIn(0, rawLen)
            val rawEnd = sp.endUtf16.toInt().coerceIn(rawStart, rawLen)
            val start = mapping.originalToTransformed(rawStart).coerceIn(0, outLen)
            val end = mapping.originalToTransformed(rawEnd).coerceIn(start, outLen)
            if (start < end) {
                val isHeading = sp.kind == FfiHighlightKind.COMMENT &&
                    headingRanges.any { rawStart in it }
                val color = when (sp.kind) {
                    FfiHighlightKind.NUMBER -> syntax.number
                    FfiHighlightKind.VARIABLE -> syntax.variable
                    FfiHighlightKind.ASSIGN_TARGET -> syntax.assign
                    FfiHighlightKind.CONSTANT -> syntax.constant
                    FfiHighlightKind.FUNCTION -> syntax.function
                    FfiHighlightKind.UNIT -> syntax.unit
                    FfiHighlightKind.KEYWORD -> syntax.keyword
                    FfiHighlightKind.OPERATOR -> syntax.operator
                    FfiHighlightKind.PUNCT -> syntax.punct
                    FfiHighlightKind.LINE_REF -> syntax.lineRef
                    FfiHighlightKind.COMMENT -> if (isHeading) syntax.heading else syntax.comment
                    FfiHighlightKind.ERROR -> syntax.error
                }
                builder.addStyle(
                    SpanStyle(
                        color = color,
                        fontStyle = if (isHeading) FontStyle.Italic else FontStyle.Normal,
                        fontWeight = if (isHeading || sp.kind == FfiHighlightKind.ASSIGN_TARGET) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                    ),
                    start,
                    end,
                )
            }
        }

        for (line in lines) {
            if (line.errorMessage != null) {
                val rawStart = (line.docStartUtf16 + line.errorStartUtf16).coerceIn(0, rawLen)
                val rawEnd = (line.docStartUtf16 + line.errorEndUtf16).coerceIn(rawStart, rawLen)
                val start = mapping.originalToTransformed(rawStart).coerceIn(0, outLen)
                val end = mapping.originalToTransformed(rawEnd).coerceIn(start, outLen)
                if (start < end) {
                    builder.addStyle(
                        SpanStyle(
                            color = syntax.error,
                            textDecoration = TextDecoration.Underline,
                            background = syntax.error.copy(alpha = 0.14f),
                        ),
                        start,
                        end,
                    )
                }
            }
        }

        return TransformedText(builder.toAnnotatedString(), mapping)
    }
}
