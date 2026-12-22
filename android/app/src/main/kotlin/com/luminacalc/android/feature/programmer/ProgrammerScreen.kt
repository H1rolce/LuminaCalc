package com.luminacalc.android.feature.programmer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luminacalc.android.ui.haptics.LocalLuminaHaptics
import com.luminacalc.android.ui.i18n.LocalAppStrings
import com.luminacalc.android.ui.i18n.SI_UNIT_CATEGORIES
import com.luminacalc.android.ui.theme.LuminaTheme
import com.luminacalc.android.ui.theme.monoTabularStyle
import com.luminacalc.ffi.FfiBitOp
import com.luminacalc.ffi.FfiBitWidth
import com.luminacalc.ffi.FfiRadix

@Composable
fun ProgrammerScreen(
    state: ProgrammerUiState,
    viewModel: ProgrammerViewModel,
    onStatePersisted: (rawBits: Long, widthBits: Int, signed: Boolean) -> Unit,
    onCopy: (text: String, label: String) -> Unit,
    onSendToNotebook: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val haptics = LocalLuminaHaptics.current
    var subTab by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Sub-mode switcher: Register & Bits | SI Unit Converter
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = subTab == 0,
                onClick = {
                    if (subTab != 0) {
                        haptics.toggle(true)
                        subTab = 0
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) {
                Text(strings.progTabRegister, maxLines = 1)
            }
            SegmentedButton(
                selected = subTab == 1,
                onClick = {
                    if (subTab != 1) {
                        haptics.toggle(true)
                        subTab = 1
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) {
                Text(strings.progTabConverter, maxLines = 1)
            }
        }

        if (subTab == 0) {
            RadixCardsPanel(
                state = state,
                viewModel = viewModel,
                onCopy = onCopy,
            )

            QuickHexKeypad(
                activeRadix = state.activeRadix,
                onDigit = { ch ->
                    viewModel.appendDigit(ch) { accepted ->
                        if (accepted) haptics.tap() else haptics.reject()
                    }
                },
                onBackspace = {
                    haptics.tap()
                    viewModel.backspaceDigit()
                },
                onClear = {
                    haptics.toggle(false)
                    viewModel.applyUnary(FfiBitOp.CLEAR, onStatePersisted)
                },
            )

            BitWidthAndOpsPanel(
                state = state,
                viewModel = viewModel,
                onStatePersisted = onStatePersisted,
            )

            BitGridCard(
                state = state,
                viewModel = viewModel,
                onStatePersisted = onStatePersisted,
            )
        } else {
            SiUnitConverterCard(
                converter = state.converter,
                viewModel = viewModel,
                onCopy = onCopy,
                onSendToNotebook = onSendToNotebook,
            )
        }
    }
}

@Composable
private fun RadixCardsPanel(
    state: ProgrammerUiState,
    viewModel: ProgrammerViewModel,
    onCopy: (text: String, label: String) -> Unit,
) {
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current

    val rows = listOf(
        Triple(FfiRadix.HEX, "HEX", syntax.number),
        Triple(FfiRadix.DEC, "DEC", MaterialTheme.colorScheme.primary),
        Triple(FfiRadix.OCT, "OCT", syntax.unit),
        Triple(FfiRadix.BIN, "BIN", syntax.function),
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            rows.forEachIndexed { idx, (radix, tag, badgeColor) ->
                val isActive = state.activeRadix == radix
                val displayText = when (radix) {
                    FfiRadix.HEX -> state.hexGrouped
                    FfiRadix.DEC -> state.decGrouped
                    FfiRadix.OCT -> state.octGrouped
                    FfiRadix.BIN -> state.binGrouped
                }
                val copyText = when (radix) {
                    FfiRadix.HEX -> "0x${state.hexPlain}"
                    FfiRadix.DEC -> state.decPlain
                    FfiRadix.OCT -> "0o${state.octPlain}"
                    FfiRadix.BIN -> "0b${state.binPlain}"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clickable {
                            haptics.tap()
                            viewModel.setActiveRadix(radix)
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = badgeColor.copy(alpha = if (isActive) 0.24f else 0.10f),
                        border = BorderStroke(
                            width = if (isActive) 1.5.dp else 1.dp,
                            color = badgeColor.copy(alpha = if (isActive) 0.85f else 0.35f),
                        ),
                        modifier = Modifier.widthIn(min = 52.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = tag,
                                style = monoTabularStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = badgeColor,
                            )
                        }
                    }

                    Text(
                        text = displayText,
                        style = monoTabularStyle(
                            fontSize = if (radix == FfiRadix.BIN) 13.sp else 16.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isActive) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (radix == FfiRadix.BIN) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    IconButton(
                        onClick = {
                            haptics.confirm()
                            onCopy(copyText, copyText)
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy $tag",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun BitWidthAndOpsPanel(
    state: ProgrammerUiState,
    viewModel: ProgrammerViewModel,
    onStatePersisted: (Long, Int, Boolean) -> Unit,
) {
    val strings = LocalAppStrings.current
    val scheme = MaterialTheme.colorScheme
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Compact non-scrolling bit-width selector (64 | 32 | 16 | 8) + signedness toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val widths = listOf(
                FfiBitWidth.BITS64 to "64",
                FfiBitWidth.BITS32 to "32",
                FfiBitWidth.BITS16 to "16",
                FfiBitWidth.BITS8 to "8",
            )
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = scheme.surfaceContainer,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp),
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    widths.forEachIndexed { idx, (w, lbl) ->
                        val selected = state.width == w
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    if (selected) scheme.secondaryContainer else Color.Transparent,
                                )
                                .selectable(
                                    selected = selected,
                                    role = Role.Tab,
                                    onClick = {
                                        if (!selected) {
                                            haptics.toggle(true)
                                            viewModel.setWidth(w, onStatePersisted)
                                        }
                                    },
                                ),
                        ) {
                            Text(
                                text = lbl,
                                style = monoTabularStyle(
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) {
                                    scheme.onSecondaryContainer
                                } else {
                                    scheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (idx < widths.lastIndex) {
                            VerticalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            Surface(
                onClick = {
                    val next = !state.signed
                    haptics.toggle(next)
                    viewModel.setSigned(next, onStatePersisted)
                },
                shape = RoundedCornerShape(11.dp),
                color = if (state.signed) scheme.primaryContainer else scheme.surfaceContainer,
                contentColor = if (state.signed) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.signed) scheme.primary.copy(alpha = 0.55f) else scheme.outlineVariant,
                ),
                modifier = Modifier
                    .height(38.dp)
                    .widthIn(min = 78.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = if (state.signed) strings.progSignedShort else strings.progUnsignedShort,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // Compact 2-row x 5-column bitwise operations grid (9 ops, '~ NOT' spans 2 columns)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gap = 6.dp
            val cellWidth = ((maxWidth - gap * 4) / 5).coerceAtLeast(48.dp)
            val wideWidth = cellWidth * 2 + gap

            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    BitwiseOpKey(
                        label = "~ NOT",
                        isBinary = false,
                        onClick = {
                            haptics.tap()
                            viewModel.applyUnary(FfiBitOp.NOT, onStatePersisted)
                        },
                        modifier = Modifier.width(wideWidth),
                    )
                    BitwiseOpKey(
                        label = "± NEG",
                        isBinary = false,
                        onClick = {
                            haptics.tap()
                            viewModel.applyUnary(FfiBitOp.NEG, onStatePersisted)
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                    BitwiseOpKey(
                        label = "<< 1",
                        isBinary = false,
                        onClick = {
                            haptics.tap()
                            viewModel.applyUnary(FfiBitOp.SHL1, onStatePersisted)
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                    BitwiseOpKey(
                        label = ">> 1",
                        isBinary = false,
                        onClick = {
                            haptics.tap()
                            viewModel.applyUnary(FfiBitOp.SHR1, onStatePersisted)
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    BitwiseOpKey(
                        label = "ROL",
                        isBinary = false,
                        onClick = {
                            haptics.tap()
                            viewModel.applyUnary(FfiBitOp.ROL1, onStatePersisted)
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                    BitwiseOpKey(
                        label = "ROR",
                        isBinary = false,
                        onClick = {
                            haptics.tap()
                            viewModel.applyUnary(FfiBitOp.ROR1, onStatePersisted)
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                    BitwiseOpKey(
                        label = "& AND",
                        isBinary = true,
                        onClick = {
                            haptics.tap()
                            viewModel.appendBinaryOpToExpr("&")
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                    BitwiseOpKey(
                        label = "| OR",
                        isBinary = true,
                        onClick = {
                            haptics.tap()
                            viewModel.appendBinaryOpToExpr("|")
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                    BitwiseOpKey(
                        label = "^ XOR",
                        isBinary = true,
                        onClick = {
                            haptics.tap()
                            viewModel.appendBinaryOpToExpr("^")
                        },
                        modifier = Modifier.width(cellWidth),
                    )
                }
            }
        }

        // Bitwise expression bar + harmonized Apply button
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceContainer,
            border = BorderStroke(
                1.dp,
                if (state.exprError != null) syntax.error else scheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicTextField(
                        value = state.exprText,
                        onValueChange = viewModel::onExprChange,
                        singleLine = true,
                        textStyle = monoTabularStyle(fontSize = 14.sp).copy(
                            color = scheme.onSurface,
                        ),
                        cursorBrush = SolidColor(scheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                viewModel.applyExpression(
                                    onResult = { ok -> if (ok) haptics.confirm() else haptics.reject() },
                                    onSaved = onStatePersisted,
                                )
                            },
                        ),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (state.exprText.isEmpty()) {
                                    Text(
                                        text = strings.progExprHint,
                                        style = monoTabularStyle(fontSize = 13.sp),
                                        color = scheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )

                    Surface(
                        onClick = {
                            viewModel.applyExpression(
                                onResult = { ok -> if (ok) haptics.confirm() else haptics.reject() },
                                onSaved = onStatePersisted,
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = scheme.primary,
                        contentColor = scheme.onPrimary,
                        modifier = Modifier.height(38.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Text(
                                text = strings.progApply,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                if (state.exprError != null) {
                    Text(
                        text = state.exprError,
                        style = MaterialTheme.typography.labelSmall,
                        color = syntax.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BitwiseOpKey(
    label: String,
    isBinary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = if (isBinary) scheme.secondaryContainer.copy(alpha = 0.72f) else scheme.surfaceContainerHigh,
        contentColor = if (isBinary) scheme.onSecondaryContainer else scheme.onSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isBinary) scheme.secondary.copy(alpha = 0.38f) else scheme.outlineVariant,
        ),
        modifier = modifier.height(38.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        ) {
            Text(
                text = label,
                style = monoTabularStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

@Composable
private fun BitGridCard(
    state: ProgrammerUiState,
    viewModel: ProgrammerViewModel,
    onStatePersisted: (Long, Int, Boolean) -> Unit,
) {
    val strings = LocalAppStrings.current

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.progBitGrid,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "${strings.progPopcount}: ${state.popcount}",
                    style = monoTabularStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Text(
                text = "${strings.progBytesBe}: ${state.beBytesHex}",
                style = monoTabularStyle(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            BitGridCanvas(
                rawBits = state.rawBits,
                bitCount = state.bitCount,
                onSetBit = { bit, value, onChanged ->
                    viewModel.setBit(bit, value) { changed ->
                        onChanged(changed)
                        if (changed) {
                            val nextBits = if (value) {
                                state.rawBits or (1uL shl bit)
                            } else {
                                state.rawBits and (1uL shl bit).inv()
                            }
                            onStatePersisted(nextBits.toLong(), state.bitCount, state.signed)
                        }
                    }
                },
            )

            Text(
                text = strings.progBitGridHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QuickHexKeypad(
    activeRadix: FfiRadix,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
) {
    val rows = listOf(
        listOf("A", "B", "C", "D", "E", "F"),
        listOf("7", "8", "9", "4", "5", "6"),
        listOf("1", "2", "3", "0", "DEL", "CLR"),
    )

    fun isEnabled(key: String): Boolean = when (key) {
        "DEL", "CLR" -> true
        "A", "B", "C", "D", "E", "F" -> activeRadix == FfiRadix.HEX
        "8", "9" -> activeRadix == FfiRadix.HEX || activeRadix == FfiRadix.DEC
        "2", "3", "4", "5", "6", "7" -> activeRadix != FfiRadix.BIN
        else -> true
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                row.forEach { key ->
                    val enabled = isEnabled(key)
                    val isDanger = key == "DEL" || key == "CLR"
                    Surface(
                        onClick = {
                            when (key) {
                                "DEL" -> onBackspace()
                                "CLR" -> onClear()
                                else -> onDigit(key)
                            }
                        },
                        enabled = enabled,
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            !enabled -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.4f)
                            isDanger -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = when {
                            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            isDanger -> MaterialTheme.colorScheme.onErrorContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = key,
                                style = monoTabularStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiUnitConverterCard(
    converter: UnitConverterUiState,
    viewModel: ProgrammerViewModel,
    onCopy: (text: String, label: String) -> Unit,
    onSendToNotebook: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    val syntax = LuminaTheme.syntax
    val haptics = LocalLuminaHaptics.current

    val catIdx = converter.categoryIdx.coerceIn(0, SI_UNIT_CATEGORIES.lastIndex)
    val cat = SI_UNIT_CATEGORIES[catIdx]
    val fromUnit = cat.units[converter.fromUnitIdx.coerceIn(0, cat.units.lastIndex)]
    val toUnit = cat.units[converter.toUnitIdx.coerceIn(0, cat.units.lastIndex)]

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = strings.progConverterTitle,
                style = MaterialTheme.typography.titleMedium,
            )

            // Category chips (localized names, strictly SI units inside!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SI_UNIT_CATEGORIES.forEachIndexed { idx, spec ->
                    FilterChip(
                        selected = catIdx == idx,
                        onClick = {
                            if (catIdx != idx) {
                                haptics.toggle(true)
                                viewModel.selectCategory(idx)
                            }
                        },
                        label = { Text(spec.localizedName(strings.ffiLang)) },
                    )
                }
            }

            // Input value field
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = strings.progConvValue,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    BasicTextField(
                        value = converter.valueText,
                        onValueChange = viewModel::setConverterValue,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = monoTabularStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold).copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // From <-> To SI unit selectors
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UnitDropdownButton(
                    selectedUnit = fromUnit,
                    units = cat.units,
                    onSelect = { idx ->
                        haptics.tap()
                        viewModel.setFromUnit(idx)
                    },
                    modifier = Modifier.weight(1f),
                )

                FilledTonalButton(
                    onClick = {
                        haptics.tap()
                        viewModel.swapUnits()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap")
                }

                UnitDropdownButton(
                    selectedUnit = toUnit,
                    units = cat.units,
                    onSelect = { idx ->
                        haptics.tap()
                        viewModel.setToUnit(idx)
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            // Conversion result card
            when {
                converter.shownResult != null && converter.plainResult != null -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = syntax.success.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, syntax.success.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable {
                                haptics.confirm()
                                onCopy(converter.plainResult, converter.shownResult)
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "= ${converter.shownResult}",
                                style = monoTabularStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                                color = syntax.success,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = syntax.success,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        FilledTonalButton(
                            onClick = {
                                haptics.confirm()
                                onSendToNotebook(converter.query)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.NoteAdd,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                            Text(strings.progSendNotebook)
                        }
                    }
                }
                converter.errorMessage != null -> {
                    Text(
                        text = converter.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = syntax.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun UnitDropdownButton(
    selectedUnit: String,
    units: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = selectedUnit,
                style = monoTabularStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            units.forEachIndexed { idx, unit ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = unit,
                            style = monoTabularStyle(fontSize = 15.sp),
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(idx)
                    },
                )
            }
        }
    }
}
