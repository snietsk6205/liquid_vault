package dev.liquid.vault.core.designsystem

import android.view.HapticFeedbackConstants
import android.view.View

/*
 * From the Liquid kit's Shims (Liquid Launcher 0.15.3): the switches the kit's motion reads. Liquid Vault keeps them in
 * step with its Motion and feel settings (Phase 4, D72).
 */

/** Every animation's speed: durations divide by it, spring stiffness multiplies by its square (the "Speed" setting). */
object MotionScale {
    @Volatile
    var speed = 1f

    fun ms(base: Int): Int = (base / speed.coerceIn(0.25f, 4f)).toInt()

    fun stiffness(base: Float): Float = base * speed * speed
}

/** Haptic ticks behind one switch: [tick] when something passes a point, [confirm] when an action is done. */
object Haptics {
    @Volatile
    var enabled = true

    @Volatile
    var strong = false

    fun tick(view: View?) {
        if (enabled) view?.performHapticFeedback(if (strong) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.CLOCK_TICK)
    }

    fun confirm(view: View?) {
        if (enabled) view?.performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CONTEXT_CLICK)
    }
}

/** What is on screen ("Home", "Files"…), for the frame meter's lines. Set as screens open. */
object FrameCost {
    @Volatile
    var label = ""

    /** Fewer frames than this are not worth a line. */
    @Volatile
    var minFrames = 120
}
