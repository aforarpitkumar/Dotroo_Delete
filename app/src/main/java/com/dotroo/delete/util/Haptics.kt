package com.dotroo.delete.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import com.dotroo.delete.data.HapticLevel

/**
 * Semantic haptics. Uses the platform's constants first (they honour the user's system
 * touch-feedback setting) and enriches the delete/undo moments with vibration primitives
 * where the hardware supports them.
 */
class Haptics(private val view: View, private val level: () -> HapticLevel) {
    private val context: Context = view.context
    private val vibrator: Vibrator? = context.getSystemService(Vibrator::class.java)

    private val enabled get() = level() != HapticLevel.OFF
    private val scale get() = if (level() == HapticLevel.LIGHT) 0.6f else 1f
    private val systemTouchFeedbackOn: Boolean
        get() = Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1

    private fun perform(constant: Int) {
        if (!enabled) return
        view.performHapticFeedback(constant)
    }

    /** Crossing the commit threshold: one crisp detent. */
    fun thresholdActivate() {
        if (Build.VERSION.SDK_INT >= 34) perform(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
        else perform(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Dragging back below the threshold: a softer tick, skipped on light setting. */
    fun thresholdDeactivate() {
        if (level() != HapticLevel.STANDARD) return
        if (Build.VERSION.SDK_INT >= 34) perform(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
    }

    fun keep() = perform(HapticFeedbackConstants.CONFIRM)

    fun maybe() = perform(HapticFeedbackConstants.CLOCK_TICK)

    fun delete() {
        if (!enabled) return
        if (playComposition(
                listOf(
                    Triple(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.8f, 0),
                    Triple(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.3f, 40),
                ),
            )
        ) return
        perform(HapticFeedbackConstants.CONFIRM)
    }

    fun undo() {
        if (!enabled) return
        if (playComposition(
                listOf(
                    Triple(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.3f, 0),
                    Triple(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.6f, 30),
                ),
            )
        ) return
        perform(HapticFeedbackConstants.GESTURE_END)
    }

    /** Session or milestone complete: one longer, warm pattern under 250 ms. */
    fun complete() {
        if (!enabled) return
        if (playComposition(
                listOf(
                    Triple(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.5f, 0),
                    Triple(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.9f, 20),
                ),
            )
        ) return
        perform(HapticFeedbackConstants.CONFIRM)
    }

    fun reject() = perform(HapticFeedbackConstants.REJECT)

    private fun playComposition(steps: List<Triple<Int, Float, Int>>): Boolean {
        val v = vibrator ?: return false
        if (!systemTouchFeedbackOn || !v.hasVibrator()) return false
        val ids = steps.map { it.first }.toIntArray()
        if (!v.areAllPrimitivesSupported(*ids)) return false
        return try {
            val c = VibrationEffect.startComposition()
            steps.forEach { (id, amp, delay) -> c.addPrimitive(id, (amp * scale).coerceIn(0f, 1f), delay) }
            v.vibrate(c.compose())
            true
        } catch (_: Exception) {
            false
        }
    }
}
