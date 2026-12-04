package dev.liquid.vault.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.graphics.layer.drawLayer
import kotlinx.coroutines.launch

/**
 * The launcher's motion in one place. Every sheet, menu, folder and label takes its spring
 * from here, so they all move alike and one setting ("Feel") changes them together. Up to
 * 0.5.0 each surface had its own numbers (damping 0.72 to 0.85, stiffness 360 to 700) and
 * most of them appeared with a spring but vanished in a single frame.
 */
object Motion {
    /** "calm" (no overshoot), "liquid" (a soft overshoot) or "lively" (a clear bounce). */
    @Volatile
    var style = "liquid"

    private fun damping(): Float = when (style) {
        "calm" -> 1f
        "lively" -> 0.6f
        else -> 0.78f
    }

    private fun stiffness(): Float = when (style) {
        "calm" -> 440f
        "lively" -> 640f
        else -> 540f
    }

    /** Something large arriving: a sheet, a menu, a folder opening. */
    fun enter(): SpringSpec<Float> = spring(dampingRatio = damping(), stiffness = MotionScale.stiffness(stiffness()))

    /** Something small popping in: a notice, a bubble, a chip. Quicker, a touch more bounce. */
    fun pop(): SpringSpec<Float> = spring(dampingRatio = (damping() - 0.08f).coerceAtLeast(0.5f), stiffness = MotionScale.stiffness(stiffness() * 1.35f))

    /**
     * Leaving: quick and without bounce, so it never delays what comes next. 0.11.2: 110 ms and a fade only (Med: "now
     * almost all the animations lag"): 0.11.1's sheets sank back as they faded, which drew their glass anew every frame.
     */
    fun exit(): FiniteAnimationSpec<Float> = tween(MotionScale.ms(110))

    /** 0.13.0 (D176): an overlay leaving as a picture of itself: no bounce, about a quarter of a second. */
    fun leave(): SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = MotionScale.stiffness(420f), visibilityThreshold = 0.005f)
}

/** 1 while an overlay is shown, falling to 0 while it leaves (see [Presence]). */
val LocalPresence = compositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }
