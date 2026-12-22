package com.luminacalc.android.feature.programmer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luminacalc.android.ui.i18n.SI_UNIT_CATEGORIES
import com.luminacalc.ffi.FfiBitOp
import com.luminacalc.ffi.FfiBitWidth
import com.luminacalc.ffi.FfiLang
import com.luminacalc.ffi.FfiProgSnapshot
import com.luminacalc.ffi.FfiRadix
import com.luminacalc.ffi.ProgrammerSession
import com.luminacalc.ffi.convertUnits
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class UnitConverterUiState(
    val categoryIdx: Int = 0,
    val fromUnitIdx: Int = SI_UNIT_CATEGORIES[0].defaultFrom,
    val toUnitIdx: Int = SI_UNIT_CATEGORIES[0].defaultTo,
    val valueText: String = SI_UNIT_CATEGORIES[0].defaultValue,
    val query: String = "",
    val shownResult: String? = null,
    val plainResult: String? = null,
    val errorMessage: String? = null,
)

@Immutable
data class ProgrammerUiState(
    val rawBits: ULong = 0xCAFEuL,
    val width: FfiBitWidth = FfiBitWidth.BITS64,
    val bitCount: Int = 64,
    val signed: Boolean = false,
    val activeRadix: FfiRadix = FfiRadix.HEX,
    val hexGrouped: String = "CAFE",
    val decGrouped: String = "51 966",
    val octGrouped: String = "145 376",
    val binGrouped: String = "1100 1010 1111 1110",
    val hexPlain: String = "CAFE",
    val decPlain: String = "51966",
    val octPlain: String = "145376",
    val binPlain: String = "1100101011111110",
    val popcount: Int = 11,
    val beBytesHex: String = "00 00 00 00 00 00 CA FE",
    val exprText: String = "(0xFF << 4) | 0x0A",
    val exprError: String? = null,
    val converter: UnitConverterUiState = UnitConverterUiState(),
)

class ProgrammerViewModel(
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val session = ProgrammerSession(0xCAFEuL, FfiBitWidth.BITS64, false)
    private var precision: Int = 8
    private var lang: FfiLang = FfiLang.EN
    private var restored = false

    private val _uiState = MutableStateFlow(ProgrammerUiState())
    val uiState: StateFlow<ProgrammerUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun updateConfig(newPrecision: Int, newLang: FfiLang) {
        val clamped = newPrecision.coerceIn(1, 15)
        if (clamped != precision || newLang != lang) {
            precision = clamped
            lang = newLang
            recomputeConverter()
        }
    }

    fun restoreIfNeeded(rawBits: Long, widthBits: Int, signed: Boolean) {
        if (restored) return
        restored = true
        val width = when (widthBits) {
            8 -> FfiBitWidth.BITS8
            16 -> FfiBitWidth.BITS16
            32 -> FfiBitWidth.BITS32
            else -> FfiBitWidth.BITS64
        }
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) {
                session.restore(rawBits.toULong(), width, signed)
            }
            applySnapshot(snap)
        }
    }

    private fun refreshAll() {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { session.snapshot() }
            applySnapshot(snap)
            recomputeConverter()
        }
    }

    fun setBit(bit: Int, value: Boolean, onChanged: (Boolean) -> Unit = {}) {
        // Compute bit state synchronously via FFI or fast local update so swipe stays 120 FPS
        val current = _uiState.value
        if (bit < 0 || bit >= current.bitCount) {
            onChanged(false)
            return
        }
        val wasSet = ((current.rawBits shr bit) and 1uL) == 1uL
        if (wasSet == value) {
            onChanged(false)
            return
        }
        onChanged(true)
        viewModelScope.launch {
            val res = withContext(computeDispatcher) { session.setBit(bit.toUInt(), value) }
            applySnapshot(res.snapshot)
        }
    }

    fun setWidth(width: FfiBitWidth, onSaved: (Long, Int, Boolean) -> Unit = { _, _, _ -> }) {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { session.setWidth(width) }
            applySnapshot(snap)
            onSaved(snap.rawBits.toLong(), snap.bitCount.toInt(), snap.signed)
        }
    }

    fun setSigned(signed: Boolean, onSaved: (Long, Int, Boolean) -> Unit = { _, _, _ -> }) {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { session.setSigned(signed) }
            applySnapshot(snap)
            onSaved(snap.rawBits.toLong(), snap.bitCount.toInt(), snap.signed)
        }
    }

    fun setActiveRadix(radix: FfiRadix) {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { session.setActiveRadix(radix) }
            applySnapshot(snap)
        }
    }

    fun appendDigit(digit: String, onOutcome: (accepted: Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val out = withContext(computeDispatcher) { session.appendDigit(digit) }
            applySnapshot(out.snapshot)
            onOutcome(out.accepted)
        }
    }

    fun backspaceDigit() {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { session.backspaceDigit() }
            applySnapshot(snap)
        }
    }

    fun setRadixText(input: String, radix: FfiRadix, onOutcome: (accepted: Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val out = withContext(computeDispatcher) { session.setRadixText(input, radix) }
            applySnapshot(out.snapshot)
            onOutcome(out.accepted)
        }
    }

    fun applyUnary(op: FfiBitOp, onSaved: (Long, Int, Boolean) -> Unit = { _, _, _ -> }) {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { session.applyUnary(op) }
            applySnapshot(snap)
            onSaved(snap.rawBits.toLong(), snap.bitCount.toInt(), snap.signed)
        }
    }

    fun appendBinaryOpToExpr(op: String) {
        _uiState.update { state ->
            val trimmed = state.exprText.trimEnd()
            val next = if (trimmed.isEmpty()) {
                "0x${state.hexPlain} $op "
            } else {
                "$trimmed $op "
            }
            state.copy(exprText = next, exprError = null)
        }
    }

    fun onExprChange(newExpr: String) {
        _uiState.update { it.copy(exprText = newExpr, exprError = null) }
    }

    fun applyExpression(
        onResult: (success: Boolean) -> Unit,
        onSaved: (Long, Int, Boolean) -> Unit = { _, _, _ -> },
    ) {
        val expr = _uiState.value.exprText
        viewModelScope.launch {
            val out = withContext(computeDispatcher) { session.applyExpression(expr, lang) }
            applySnapshot(out.snapshot, exprError = out.error?.message)
            val ok = out.error == null
            if (ok) {
                onSaved(out.snapshot.rawBits.toLong(), out.snapshot.bitCount.toInt(), out.snapshot.signed)
            }
            onResult(ok)
        }
    }

    // --- SI Unit Converter ---
    fun selectCategory(idx: Int) {
        val safeIdx = idx.coerceIn(0, SI_UNIT_CATEGORIES.lastIndex)
        val cat = SI_UNIT_CATEGORIES[safeIdx]
        _uiState.update {
            it.copy(
                converter = it.converter.copy(
                    categoryIdx = safeIdx,
                    fromUnitIdx = cat.defaultFrom,
                    toUnitIdx = cat.defaultTo,
                    valueText = cat.defaultValue,
                ),
            )
        }
        recomputeConverter()
    }

    fun setConverterValue(value: String) {
        _uiState.update { it.copy(converter = it.converter.copy(valueText = value)) }
        recomputeConverter()
    }

    fun setFromUnit(idx: Int) {
        _uiState.update { it.copy(converter = it.converter.copy(fromUnitIdx = idx)) }
        recomputeConverter()
    }

    fun setToUnit(idx: Int) {
        _uiState.update { it.copy(converter = it.converter.copy(toUnitIdx = idx)) }
        recomputeConverter()
    }

    fun swapUnits() {
        _uiState.update {
            val c = it.converter
            it.copy(converter = c.copy(fromUnitIdx = c.toUnitIdx, toUnitIdx = c.fromUnitIdx))
        }
        recomputeConverter()
    }

    private fun recomputeConverter() {
        val conv = _uiState.value.converter
        val cat = SI_UNIT_CATEGORIES[conv.categoryIdx.coerceIn(0, SI_UNIT_CATEGORIES.lastIndex)]
        val fromU = cat.units[conv.fromUnitIdx.coerceIn(0, cat.units.lastIndex)]
        val toU = cat.units[conv.toUnitIdx.coerceIn(0, cat.units.lastIndex)]
        val raw = conv.valueText
        viewModelScope.launch {
            val res = withContext(computeDispatcher) {
                convertUnits(raw, fromU, toU, precision.toUInt(), lang)
            }
            _uiState.update { state ->
                state.copy(
                    converter = state.converter.copy(
                        query = res.query,
                        shownResult = res.shown,
                        plainResult = res.plain,
                        errorMessage = res.error?.message,
                    ),
                )
            }
        }
    }

    override fun onCleared() {
        session.close()
    }

    private fun applySnapshot(snap: FfiProgSnapshot, exprError: String? = _uiState.value.exprError) {
        _uiState.update { cur ->
            cur.copy(
                rawBits = snap.rawBits,
                width = snap.width,
                bitCount = snap.bitCount.toInt(),
                signed = snap.signed,
                activeRadix = snap.activeRadix,
                hexGrouped = snap.hexGrouped,
                decGrouped = snap.decGrouped,
                octGrouped = snap.octGrouped,
                binGrouped = snap.binGrouped,
                hexPlain = snap.hexPlain,
                decPlain = snap.decPlain,
                octPlain = snap.octPlain,
                binPlain = snap.binPlain,
                popcount = snap.popcount.toInt(),
                beBytesHex = snap.beBytesHex,
                exprError = exprError,
            )
        }
    }
}
