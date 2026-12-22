package com.luminacalc.android

import com.luminacalc.android.feature.notebook.NotebookViewModel
import com.luminacalc.android.feature.plotter.PlotterViewModel
import com.luminacalc.android.feature.programmer.ProgrammerViewModel
import com.luminacalc.android.feature.scientific.ScientificViewModel
import com.luminacalc.android.ui.haptics.LuminaHaptics
import com.luminacalc.ffi.FfiAfterCommit
import com.luminacalc.ffi.FfiBitOp
import com.luminacalc.ffi.FfiBitWidth
import com.luminacalc.ffi.FfiLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelStateTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun notebookViewModelEvaluatesAndTracksVariables() = runTest(testDispatcher) {
        val vm = NotebookViewModel(computeDispatcher = testDispatcher)
        vm.initIfNeeded("x = 120 km/h\nx in m/s\n#2 * 3.6", 4, FfiLang.EN)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(3, state.lines.size)
        assertEquals("33.3333 m/s", state.lines[1].plainResult)
        assertEquals(1, state.variables.size)
        assertEquals("x", state.variables[0].name)
    }

    @Test
    fun scientificViewModelCommitsHistoryAndSignalsErrorHaptics() = runTest(testDispatcher) {
        val vm = ScientificViewModel(computeDispatcher = testDispatcher)
        advanceUntilIdle()

        vm.insertToken("1", FfiAfterCommit.REPLACE)
        vm.insertToken(" / ", FfiAfterCommit.CHAIN_ANS)
        vm.insertToken("0", FfiAfterCommit.REPLACE)
        advanceUntilIdle()

        var errorFlag: Boolean? = null
        vm.evaluateCommit { isErr -> errorFlag = isErr }
        advanceUntilIdle()
        assertEquals(true, errorFlag)

        vm.clearAll()
        vm.insertToken("2 + 3", FfiAfterCommit.REPLACE)
        advanceUntilIdle()
        vm.evaluateCommit { isErr -> errorFlag = isErr }
        advanceUntilIdle()
        assertEquals(false, errorFlag)
        assertEquals("5", vm.uiState.value.plainResult)
        assertEquals(1, vm.uiState.value.history.size)
    }

    @Test
    fun plotterViewModelExtractsParamsAndSamplesCurves() = runTest(testDispatcher) {
        val vm = PlotterViewModel(computeDispatcher = testDispatcher)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(2, state.curves.size)
        assertTrue(state.params.any { it.name == "a" })
        assertTrue(state.renderData.curves.isNotEmpty())
        assertTrue(state.renderData.curves.first().segments.isNotEmpty())

        vm.setParamValue("a", 3.5)
        advanceUntilIdle()
        assertEquals(3.5, vm.uiState.value.params.first { it.name == "a" }.value, 1e-6)
    }

    @Test
    fun programmerViewModelBitSwipeFiresChangedOnlyOncePerFlip() = runTest(testDispatcher) {
        val vm = ProgrammerViewModel(computeDispatcher = testDispatcher)
        advanceUntilIdle()
        vm.applyUnary(FfiBitOp.CLEAR)
        advanceUntilIdle()

        val changes = mutableListOf<Boolean>()
        vm.setBit(3, true) { changes.add(it) }
        advanceUntilIdle()
        vm.setBit(3, true) { changes.add(it) }
        advanceUntilIdle()
        vm.setBit(4, true) { changes.add(it) }
        advanceUntilIdle()

        assertEquals(listOf(true, false, true), changes)
        assertEquals(0b11000uL, vm.uiState.value.rawBits)

        vm.setWidth(FfiBitWidth.BITS8)
        vm.setSigned(true)
        vm.setRadixText("FF", com.luminacalc.ffi.FfiRadix.HEX)
        advanceUntilIdle()
        assertEquals("-1", vm.uiState.value.decPlain)
    }

    @Test
    fun hapticsHelperRespectsEnabledFlag() {
        val fired = mutableListOf<Int>()
        var enabled = true
        val haptics = LuminaHaptics(perform = { fired.add(it) }, isEnabled = { enabled })

        haptics.tap()
        haptics.confirm()
        haptics.reject()
        haptics.tick()
        haptics.toggle(true)
        assertEquals(5, fired.size)

        enabled = false
        haptics.tap()
        haptics.tick()
        assertEquals(5, fired.size)
    }
}
