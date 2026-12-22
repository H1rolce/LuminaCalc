package com.luminacalc.android.ui.haptics

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * Semantic haptic feedback wrapper over [View.performHapticFeedback].
 *
 * Uses the single-argument [View.performHapticFeedback] overload so Android automatically
 * respects the user's system "Touch feedback" setting without requiring the VIBRATE permission
 * or raw Vibrator APIs.
 */
@Stable
class LuminaHaptics(
    private val perform: (Int) -> Unit,
    private val isEnabled: () -> Boolean,
) {
    /** Digits and standard keypad taps. */
    fun tap() {
        fire(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** Equals (=), Apply, S<->D, and copy confirmation. */
    fun confirm() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        fire(code)
    }

    /** Math error or invalid input rejection. */
    fun reject() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        fire(code)
    }

    /** Ultra-light tick for single bit flip, graph snap-point lock, or quantized slider step. */
    fun tick() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        fire(code)
    }

    /** Mode toggles: DEG/RAD/GRAD, theme, AC, SHIFT/HYP, Signed/Unsigned, settings switches. */
    fun toggle(checked: Boolean) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        fire(code)
    }

    private fun fire(constant: Int) {
        if (isEnabled()) {
            perform(constant)
        }
    }

    companion object {
        val NoOp = LuminaHaptics(perform = {}, isEnabled = { false })
    }
}

val LocalLuminaHaptics = staticCompositionLocalOf { LuminaHaptics.NoOp }

@Composable
fun ProvideLuminaHaptics(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val enabledState = rememberUpdatedState(enabled)
    val haptics = remember(view) {
        LuminaHaptics(
            perform = { constant -> view.performHapticFeedback(constant) },
            isEnabled = { enabledState.value },
        )
    }
    CompositionLocalProvider(LocalLuminaHaptics provides haptics, content = content)
}
