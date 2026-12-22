package com.luminacalc.android.feature.notebook

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luminacalc.ffi.FfiErrorCategory
import com.luminacalc.ffi.FfiHighlightSpan
import com.luminacalc.ffi.FfiLang
import com.luminacalc.ffi.FfiLineOutput
import com.luminacalc.ffi.FfiNotebookSnapshot
import com.luminacalc.ffi.NotebookSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class NotebookLineUi(
    val lineNumber: Int,
    val source: String,
    val isHeading: Boolean,
    val formattedResult: String?,
    val plainResult: String?,
    val numberOnlyResult: String?,
    val errorMessage: String?,
    val errorCategory: FfiErrorCategory?,
    val errorStartUtf16: Int,
    val errorEndUtf16: Int,
    val docStartUtf16: Int,
)

@Immutable
data class VariableChipUi(
    val name: String,
    val preview: String,
)

@Immutable
data class NotebookUiState(
    val text: String = "",
    val version: Long = 0L,
    val lines: List<NotebookLineUi> = emptyList(),
    val docHighlights: List<FfiHighlightSpan> = emptyList(),
    val variables: List<VariableChipUi> = emptyList(),
    val isInitialized: Boolean = false,
)

private data class EvalRequest(
    val text: String,
    val precision: Int,
    val lang: FfiLang,
)

@OptIn(ExperimentalCoroutinesApi::class)
class NotebookViewModel(
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val session = NotebookSession()
    private val textFlow = MutableStateFlow("")
    private val precisionFlow = MutableStateFlow(8)
    private val langFlow = MutableStateFlow(FfiLang.EN)

    private val _uiState = MutableStateFlow(NotebookUiState())
    val uiState: StateFlow<NotebookUiState> = _uiState.asStateFlow()

    private var initialized = false

    init {
        viewModelScope.launch {
            combine(textFlow, precisionFlow, langFlow) { text, prec, lang ->
                EvalRequest(text, prec, lang)
            }.collectLatest { req ->
                val snap = withContext(computeDispatcher) {
                    session.evaluate(req.text, req.precision.toUInt(), req.lang)
                }
                _uiState.update { cur ->
                    mapSnapshot(req.text, snap)
                }
            }
        }
    }

    fun initIfNeeded(initialText: String, precision: Int, lang: FfiLang) {
        if (!initialized) {
            initialized = true
            precisionFlow.value = precision
            langFlow.value = lang
            textFlow.value = initialText
            _uiState.update { it.copy(text = initialText, isInitialized = true) }
        }
    }

    fun updateConfig(precision: Int, lang: FfiLang) {
        precisionFlow.value = precision.coerceIn(1, 15)
        langFlow.value = lang
    }

    fun onTextChange(newText: String) {
        _uiState.update { it.copy(text = newText) }
        textFlow.value = newText
    }

    fun appendLine(line: String) {
        val current = _uiState.value.text
        val next = buildString {
            append(current)
            if (current.isNotEmpty() && !current.endsWith('\n')) {
                append('\n')
            }
            append(line)
        }
        onTextChange(next)
    }

    fun loadDocument(doc: String) {
        onTextChange(doc)
    }

    fun clear() {
        onTextChange("")
    }

    override fun onCleared() {
        session.close()
    }

    private fun mapSnapshot(text: String, snap: FfiNotebookSnapshot): NotebookUiState {
        val linesUi = snap.lines.map { line ->
            when (val out = line.output) {
                is FfiLineOutput.Empty -> NotebookLineUi(
                    lineNumber = line.lineNumber.toInt(),
                    source = line.source,
                    isHeading = line.isHeading,
                    formattedResult = null,
                    plainResult = null,
                    numberOnlyResult = null,
                    errorMessage = null,
                    errorCategory = null,
                    errorStartUtf16 = 0,
                    errorEndUtf16 = 0,
                    docStartUtf16 = line.docStartUtf16.toInt(),
                )
                is FfiLineOutput.Value -> NotebookLineUi(
                    lineNumber = line.lineNumber.toInt(),
                    source = line.source,
                    isHeading = line.isHeading,
                    formattedResult = out.formatted,
                    plainResult = out.plain,
                    numberOnlyResult = out.numberOnly,
                    errorMessage = null,
                    errorCategory = null,
                    errorStartUtf16 = 0,
                    errorEndUtf16 = 0,
                    docStartUtf16 = line.docStartUtf16.toInt(),
                )
                is FfiLineOutput.Error -> NotebookLineUi(
                    lineNumber = line.lineNumber.toInt(),
                    source = line.source,
                    isHeading = line.isHeading,
                    formattedResult = null,
                    plainResult = null,
                    numberOnlyResult = null,
                    errorMessage = out.err.message,
                    errorCategory = out.err.category,
                    errorStartUtf16 = out.err.startUtf16.toInt(),
                    errorEndUtf16 = out.err.endUtf16.toInt(),
                    docStartUtf16 = line.docStartUtf16.toInt(),
                )
            }
        }
        val varsUi = snap.variables.map { VariableChipUi(name = it.name, preview = it.valuePreview) }
        return NotebookUiState(
            text = text,
            version = snap.version.toLong(),
            lines = linesUi,
            docHighlights = snap.docHighlights,
            variables = varsUi,
            isInitialized = initialized,
        )
    }
}
