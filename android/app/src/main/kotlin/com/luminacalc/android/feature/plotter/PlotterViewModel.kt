package com.luminacalc.android.feature.plotter

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luminacalc.ffi.FfiLang
import com.luminacalc.ffi.FfiPlotCurveInput
import com.luminacalc.ffi.FfiPlotParam
import com.luminacalc.ffi.FfiSnapKind
import com.luminacalc.ffi.evalPlotPoint
import com.luminacalc.ffi.inspectPlotExpr
import com.luminacalc.ffi.samplePlotViewport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class PlotViewportBounds(
    val xMin: Double = -8.0,
    val xMax: Double = 8.0,
    val yMin: Double = -5.0,
    val yMax: Double = 5.0,
) {
    val xSpan: Double get() = (xMax - xMin).coerceAtLeast(1e-9)
    val ySpan: Double get() = (yMax - yMin).coerceAtLeast(1e-9)
}

@Immutable
data class PlotCurveUi(
    val id: Int,
    val expr: String,
    val visible: Boolean,
    val colorIdx: Int,
    val valid: Boolean = true,
    val errorMessage: String? = null,
    val params: List<String> = emptyList(),
)

@Immutable
data class PlotParamUi(
    val name: String,
    val value: Double,
    val min: Double = -5.0,
    val max: Double = 5.0,
    val animating: Boolean = false,
    val dir: Double = 1.0,
)

@Immutable
class SampledCurveUi(
    val id: Int,
    val colorIdx: Int,
    val expr: String,
    val segments: List<FloatArray>,
)

@Immutable
data class SnapPointUi(
    val kind: FfiSnapKind,
    val x: Double,
    val y: Double,
    val curveA: Int,
    val curveB: Int?,
)

@Immutable
data class PlotRenderData(
    val curves: List<SampledCurveUi> = emptyList(),
    val snaps: List<SnapPointUi> = emptyList(),
    val sampledViewport: PlotViewportBounds = PlotViewportBounds(),
)

@Immutable
data class PlotterUiState(
    val curves: List<PlotCurveUi> = emptyList(),
    val params: List<PlotParamUi> = emptyList(),
    val snapEnabled: Boolean = true,
    val traceMode: Boolean = false,
    val renderData: PlotRenderData = PlotRenderData(),
)

private data class SampleTrigger(
    val curves: List<PlotCurveUi>,
    val params: List<PlotParamUi>,
    val viewport: PlotViewportBounds,
    val snapEnabled: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PlotterViewModel(
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private var nextCurveId = 3
    private var lang: FfiLang = FfiLang.EN
    private var snapRestored = false
    private val paramMemory = mutableMapOf(
        "a" to Triple(2.0, -5.0, 5.0),
        "b" to Triple(1.5, 0.1, 5.0),
        "c" to Triple(1.5, -5.0, 5.0),
    )

    private val viewportFlow = MutableStateFlow(PlotViewportBounds())
    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<PlotterUiState> = _uiState.asStateFlow()

    val viewport: StateFlow<PlotViewportBounds> = viewportFlow.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                _uiState,
                viewportFlow,
            ) { state, vp ->
                SampleTrigger(state.curves, state.params, vp, state.snapEnabled)
            }.distinctUntilChanged().collectLatest { trigger ->
                val data = withContext(computeDispatcher) {
                    val inputs = trigger.curves.map {
                        FfiPlotCurveInput(
                            id = it.id.toUInt(),
                            expr = it.expr,
                            visible = it.visible,
                            colorIdx = it.colorIdx.toUInt(),
                        )
                    }
                    val pList = trigger.params.map { FfiPlotParam(it.name, it.value) }
                    val ffi = samplePlotViewport(
                        curves = inputs,
                        params = pList,
                        xMin = trigger.viewport.xMin,
                        xMax = trigger.viewport.xMax,
                        yMin = trigger.viewport.yMin,
                        yMax = trigger.viewport.yMax,
                        samples = 520u,
                        snapSteps = 280u,
                        computeSnaps = trigger.snapEnabled,
                    )
                    val sampledCurves = ffi.curves.map { sc ->
                        SampledCurveUi(
                            id = sc.id.toInt(),
                            colorIdx = sc.colorIdx.toInt(),
                            expr = sc.expr,
                            segments = sc.segments.map { seg ->
                                FloatArray(seg.coords.size) { i -> seg.coords[i].toFloat() }
                            },
                        )
                    }
                    val snaps = ffi.snaps.map { sp ->
                        SnapPointUi(
                            kind = sp.kind,
                            x = sp.x,
                            y = sp.y,
                            curveA = sp.curveA.toInt(),
                            curveB = sp.curveB?.toInt(),
                        )
                    }
                    PlotRenderData(
                        curves = sampledCurves,
                        snaps = snaps,
                        sampledViewport = trigger.viewport,
                    )
                }
                _uiState.update { it.copy(renderData = data) }
            }
        }
    }

    private fun initialState(): PlotterUiState {
        val c1 = inspectCurve(1, "y = a * sin(b * x)", true, 0)
        val c2 = inspectCurve(2, "y = 0.25 * x^2 - c", true, 1)
        val curves = listOf(c1, c2)
        val params = reconcileParams(curves, emptyList())
        return PlotterUiState(curves = curves, params = params)
    }

    private fun inspectCurve(id: Int, expr: String, visible: Boolean, colorIdx: Int): PlotCurveUi {
        val res = inspectPlotExpr(expr, lang)
        return PlotCurveUi(
            id = id,
            expr = expr,
            visible = visible,
            colorIdx = colorIdx,
            valid = res.valid,
            errorMessage = res.error?.message,
            params = res.params,
        )
    }

    fun updateLanguage(newLang: FfiLang) {
        if (newLang != lang) {
            lang = newLang
            viewModelScope.launch {
                val updated = withContext(computeDispatcher) {
                    _uiState.value.curves.map { inspectCurve(it.id, it.expr, it.visible, it.colorIdx) }
                }
                _uiState.update { it.copy(curves = updated) }
            }
        }
    }

    fun updateViewport(bounds: PlotViewportBounds) {
        if (bounds.xMin.isFinite() && bounds.xMax.isFinite() &&
            bounds.yMin.isFinite() && bounds.yMax.isFinite() &&
            bounds.xMax > bounds.xMin && bounds.yMax > bounds.yMin
        ) {
            viewportFlow.value = bounds
        }
    }

    fun resetViewport() {
        viewportFlow.value = PlotViewportBounds()
    }

    fun setSnapEnabled(enabled: Boolean) {
        _uiState.update { it.copy(snapEnabled = enabled) }
    }

    fun restoreSnapIfNeeded(enabled: Boolean) {
        if (!snapRestored) {
            snapRestored = true
            setSnapEnabled(enabled)
        }
    }

    fun setTraceMode(enabled: Boolean) {
        _uiState.update { it.copy(traceMode = enabled) }
    }

    fun addExpression(expr: String? = null) {
        viewModelScope.launch {
            val curCurves = _uiState.value.curves
            val id = nextCurveId++
            val colorIdx = (0 until 6).firstOrNull { idx -> curCurves.none { it.colorIdx % 6 == idx } }
                ?: ((id - 1) % 6)
            val formula = expr ?: when (curCurves.size % 3) {
                0 -> "y = cos(x)"
                1 -> "y = 0.5 * x"
                else -> "y = sin(x) / x"
            }
            val added = withContext(computeDispatcher) { inspectCurve(id, formula, true, colorIdx) }
            _uiState.update { state ->
                val nextCurves = state.curves + added
                state.copy(curves = nextCurves, params = reconcileParams(nextCurves, state.params))
            }
        }
    }

    fun updateCurveExpr(id: Int, newExpr: String) {
        _uiState.update { state ->
            state.copy(curves = state.curves.map { if (it.id == id) it.copy(expr = newExpr) else it })
        }
        viewModelScope.launch {
            val target = _uiState.value.curves.firstOrNull { it.id == id } ?: return@launch
            val inspected = withContext(computeDispatcher) {
                inspectCurve(id, newExpr, target.visible, target.colorIdx)
            }
            _uiState.update { state ->
                val nextCurves = state.curves.map { if (it.id == id) inspected else it }
                state.copy(curves = nextCurves, params = reconcileParams(nextCurves, state.params))
            }
        }
    }

    fun toggleCurveVisibility(id: Int) {
        _uiState.update { state ->
            state.copy(curves = state.curves.map { if (it.id == id) it.copy(visible = !it.visible) else it })
        }
    }

    fun removeCurve(id: Int) {
        _uiState.update { state ->
            if (state.curves.size <= 1) return@update state
            val nextCurves = state.curves.filterNot { it.id == id }
            state.copy(curves = nextCurves, params = reconcileParams(nextCurves, state.params))
        }
    }

    fun setParamValue(name: String, value: Double) {
        _uiState.update { state ->
            val next = state.params.map { p ->
                if (p.name == name) {
                    val v = value.coerceIn(p.min, p.max)
                    paramMemory[name] = Triple(v, p.min, p.max)
                    p.copy(value = v)
                } else {
                    p
                }
            }
            state.copy(params = next)
        }
    }

    fun toggleParamAnimating(name: String) {
        _uiState.update { state ->
            state.copy(
                params = state.params.map { p ->
                    if (p.name == name) p.copy(animating = !p.animating) else p
                },
            )
        }
    }

    fun resetParam(name: String) {
        paramMemory[name] = Triple(1.0, -5.0, 5.0)
        _uiState.update { state ->
            state.copy(
                params = state.params.map { p ->
                    if (p.name == name) p.copy(value = 1.0, min = -5.0, max = 5.0, animating = false) else p
                },
            )
        }
    }

    fun stepAnimations(dtSeconds: Double) {
        val dt = dtSeconds.coerceIn(0.0, 0.05)
        if (_uiState.value.params.none { it.animating }) return
        _uiState.update { state ->
            val next = state.params.map { p ->
                if (!p.animating) {
                    p
                } else {
                    val span = (p.max - p.min).coerceAtLeast(0.01)
                    var v = p.value + p.dir * span * 0.24 * dt
                    var d = p.dir
                    if (v >= p.max) {
                        v = p.max
                        d = -1.0
                    } else if (v <= p.min) {
                        v = p.min
                        d = 1.0
                    }
                    paramMemory[p.name] = Triple(v, p.min, p.max)
                    p.copy(value = v, dir = d)
                }
            }
            state.copy(params = next)
        }
    }

    fun evalCurveAtX(x: Double): Triple<Double, Double, Int>? {
        val state = _uiState.value
        val pList = state.params.map { FfiPlotParam(it.name, it.value) }
        for (c in state.curves) {
            if (!c.visible || !c.valid) continue
            val y = evalPlotPoint(c.expr, pList, x)
            if (y != null && y.isFinite()) {
                return Triple(x, y, c.colorIdx)
            }
        }
        return null
    }

    private fun reconcileParams(
        curves: List<PlotCurveUi>,
        existing: List<PlotParamUi>,
    ): List<PlotParamUi> {
        for (p in existing) {
            paramMemory[p.name] = Triple(p.value, p.min, p.max)
        }
        val needed = LinkedHashSet<String>()
        for (c in curves) {
            if (c.valid) needed.addAll(c.params)
        }
        val prevMap = existing.associateBy { it.name }
        return needed.map { name ->
            val (v, lo, hi) = paramMemory[name] ?: Triple(1.0, -5.0, 5.0)
            val prev = prevMap[name]
            PlotParamUi(
                name = name,
                value = v,
                min = lo,
                max = hi,
                animating = prev?.animating ?: false,
                dir = prev?.dir ?: 1.0,
            )
        }
    }
}
