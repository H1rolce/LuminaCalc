package com.luminacalc.android.feature.scientific

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luminacalc.ffi.FfiAfterCommit
import com.luminacalc.ffi.FfiAngleUnit
import com.luminacalc.ffi.FfiDisplayMode
import com.luminacalc.ffi.FfiErrorCategory
import com.luminacalc.ffi.FfiLang
import com.luminacalc.ffi.FfiMathAst
import com.luminacalc.ffi.FfiSciEval
import com.luminacalc.ffi.FfiSciHistoryItem
import com.luminacalc.ffi.FfiSciSnapshot
import com.luminacalc.ffi.FfiStackedFraction
import com.luminacalc.ffi.ScientificSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class SciHistoryItemUi(
    val expr: String,
    val resultDisplay: String,
    val resultPlain: String,
)

@Immutable
data class StackedFractionUi(
    val signNegative: Boolean,
    val whole: Long?,
    val num: Long,
    val den: Long,
)

@Immutable
data class ScientificUiState(
    val expr: String = "",
    val cursorByte: Int = 0,
    val mathAst: FfiMathAst? = null,
    val angleUnit: FfiAngleUnit = FfiAngleUnit.DEG,
    val displayMode: FfiDisplayMode = FfiDisplayMode.FRACTION,
    val shift: Boolean = false,
    val hyp: Boolean = false,
    val memoryPreview: String? = null,
    val committed: Boolean = false,
    val hasEmptySlot: Boolean = false,
    val canUndo: Boolean = false,
    val mainResult: String? = null,
    val altResult: String? = null,
    val plainResult: String? = null,
    val stackedFraction: StackedFractionUi? = null,
    val errorMessage: String? = null,
    val errorCategory: FfiErrorCategory? = null,
    val history: List<SciHistoryItemUi> = emptyList(),
)

enum class SciKeyFeedback {
    TAP,
    CONFIRM,
    REJECT,
    TOGGLE_ON,
    TOGGLE_OFF,
}

class ScientificViewModel(
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val session = ScientificSession()
    private var precision: Int = 8
    private var lang: FfiLang = FfiLang.EN
    private var angleRestored: Boolean = false

    private val _uiState = MutableStateFlow(ScientificUiState())
    val uiState: StateFlow<ScientificUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun updateConfig(newPrecision: Int, newLang: FfiLang) {
        val clamped = newPrecision.coerceIn(1, 15)
        if (clamped != precision || newLang != lang) {
            precision = clamped
            lang = newLang
            refresh()
        }
    }

    fun restoreAngleUnit(code: Int) {
        if (angleRestored) return
        angleRestored = true
        val unit = when (code) {
            1 -> FfiAngleUnit.RAD
            2 -> FfiAngleUnit.GRAD
            else -> FfiAngleUnit.DEG
        }
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) {
                val cur = session.snapshot(precision.toUInt(), lang)
                session.restoreState(cur.history, unit, precision.toUInt(), lang)
            }
            _uiState.value = mapSnapshot(snap)
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) {
                session.snapshot(precision.toUInt(), lang)
            }
            _uiState.value = mapSnapshot(snap)
        }
    }

    private fun runAction(block: () -> FfiSciSnapshot) {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) { block() }
            _uiState.value = mapSnapshot(snap)
        }
    }

    fun insertToken(token: String, afterCommit: FfiAfterCommit) {
        runAction { session.insertToken(token, afterCommit, precision.toUInt(), lang) }
    }

    fun insertHypToken(token: String, afterCommit: FfiAfterCommit) {
        runAction { session.insertHypToken(token, afterCommit, precision.toUInt(), lang) }
    }

    fun insertOpenParen() {
        runAction { session.insertOpenParen(precision.toUInt(), lang) }
    }

    fun insertCloseParen() {
        runAction { session.insertCloseParen(precision.toUInt(), lang) }
    }

    fun insertFraction(mixed: Boolean) {
        runAction { session.insertFraction(mixed, precision.toUInt(), lang) }
    }

    fun insertRandom() {
        runAction { session.insertRandom(precision.toUInt(), lang) }
    }

    fun backspace() {
        runAction { session.backspace(precision.toUInt(), lang) }
    }

    fun clearAll() {
        runAction { session.clearAll(precision.toUInt(), lang) }
    }

    fun evaluateCommit(onResult: (isError: Boolean) -> Unit) {
        viewModelScope.launch {
            val outcome = withContext(computeDispatcher) {
                session.evaluateCommit(precision.toUInt(), lang)
            }
            _uiState.value = mapSnapshot(outcome.snapshot)
            onResult(outcome.isError)
        }
    }

    fun toggleShift() {
        runAction { session.toggleShift(precision.toUInt(), lang) }
    }

    fun toggleHyp() {
        runAction { session.toggleHyp(precision.toUInt(), lang) }
    }

    fun cycleAngleUnit(onAngleChanged: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val snap = withContext(computeDispatcher) {
                session.cycleAngleUnit(precision.toUInt(), lang)
            }
            _uiState.value = mapSnapshot(snap)
            val code = when (snap.angleUnit) {
                FfiAngleUnit.DEG -> 0
                FfiAngleUnit.RAD -> 1
                FfiAngleUnit.GRAD -> 2
            }
            onAngleChanged(code)
        }
    }

    fun toggleSd(mixed: Boolean = false) {
        runAction { session.toggleSd(mixed, precision.toUInt(), lang) }
    }

    fun cycleDisplayMode() {
        runAction { session.cycleDisplayMode(precision.toUInt(), lang) }
    }

    fun toggleEngineering() {
        runAction { session.toggleEngineering(precision.toUInt(), lang) }
    }

    fun memClear() {
        runAction { session.memClear(precision.toUInt(), lang) }
    }

    fun memStore() {
        runAction { session.memStore(precision.toUInt(), lang) }
    }

    fun memAdd(sign: Byte) {
        runAction { session.memAdd(sign, precision.toUInt(), lang) }
    }

    fun moveLeft() {
        runAction { session.moveLeft(precision.toUInt(), lang) }
    }

    fun moveRight() {
        runAction { session.moveRight(precision.toUInt(), lang) }
    }

    fun jumpUp() {
        runAction { session.jumpUp(precision.toUInt(), lang) }
    }

    fun jumpDown() {
        runAction { session.jumpDown(precision.toUInt(), lang) }
    }

    fun setCursorByte(bytePos: Int) {
        runAction { session.setCursorByte(bytePos.coerceAtLeast(0).toUInt(), precision.toUInt(), lang) }
    }

    fun undo() {
        runAction { session.undo(precision.toUInt(), lang) }
    }

    fun recallHistory(index: Int) {
        runAction { session.recallHistory(index.coerceAtLeast(0).toUInt(), precision.toUInt(), lang) }
    }

    fun clearHistory() {
        runAction { session.clearHistory(precision.toUInt(), lang) }
    }

    override fun onCleared() {
        session.close()
    }

    private fun mapSnapshot(snap: FfiSciSnapshot): ScientificUiState {
        var mainResult: String? = null
        var altResult: String? = null
        var plainResult: String? = null
        var stacked: StackedFractionUi? = null
        var errMsg: String? = null
        var errCat: FfiErrorCategory? = null

        when (val ev = snap.eval) {
            is FfiSciEval.Empty -> {}
            is FfiSciEval.Value -> {
                mainResult = ev.mainText
                altResult = ev.altText
                plainResult = ev.plainText
                stacked = ev.fraction?.toUi()
            }
            is FfiSciEval.Error -> {
                errMsg = ev.err.message
                errCat = ev.err.category
            }
        }

        return ScientificUiState(
            expr = snap.expr,
            cursorByte = snap.cursorByte.toInt(),
            mathAst = snap.mathAst,
            angleUnit = snap.angleUnit,
            displayMode = snap.displayMode,
            shift = snap.shift,
            hyp = snap.hyp,
            memoryPreview = snap.memoryPreview,
            committed = snap.committed,
            hasEmptySlot = snap.hasEmptySlot,
            canUndo = snap.canUndo,
            mainResult = mainResult,
            altResult = altResult,
            plainResult = plainResult,
            stackedFraction = stacked,
            errorMessage = errMsg,
            errorCategory = errCat,
            history = snap.history.map { it.toUi() },
        )
    }

    private fun FfiStackedFraction.toUi() = StackedFractionUi(
        signNegative = signNegative,
        whole = whole,
        num = num,
        den = den,
    )

    private fun FfiSciHistoryItem.toUi() = SciHistoryItemUi(
        expr = expr,
        resultDisplay = resultDisplay,
        resultPlain = resultPlain,
    )
}
