package dev.liquid.vault.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.liquid.vault.core.designsystem.MotionScale
import kotlin.math.hypot

/**
 * The Vault freezing over (0.7.0, D96): when it pauses, a ring runs out from your finger across the background and what it
 * has passed turns cold; when it resumes, the ring brings the colour back. It starts at the tap, not when Android is
 * done, and turns round if Android says no. It lives in the background layer, so the glass pills bend it as it passes.
 */
object VaultWave {
    /** Where your finger went down last (kept at each touch; nothing redraws for it). */
    internal var touch = Offset.Unspecified
    internal var cold by mutableStateOf(false)
    internal var origin = Offset.Unspecified
    internal var instant = true
    private var pending = false

    /** You pressed Pause ([freeze]) or Resume: the wave starts now. */
    fun go(freeze: Boolean, animate: Boolean) {
        pending = true
        start(freeze, touch, animate)
    }

    /** Android has answered: [paused] is how it is now; a wave that promised something else runs back. */
    fun answered(paused: Boolean?, animate: Boolean) {
        pending = false
        if (paused != null) start(paused, origin, animate)
    }

    /** The Vault's state as the app sees it, however it changed (the tile, Android's own switch). */
    fun settle(paused: Boolean?, animate: Boolean) {
        if (pending || paused == null) return
        // The first state after the app opens is just how things are.
        start(paused, Offset.Unspecified, animate && known)
        known = true
    }

    private var known = false

    private fun start(freeze: Boolean, from: Offset, animate: Boolean) {
        if (cold == freeze) return
        origin = from
        instant = !animate
        cold = freeze
    }
}

/** Remembers where each touch starts, for the wave; it takes nothing from what is under the finger. */
internal fun Modifier.rememberTouch(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Press) e.changes.firstOrNull()?.let { VaultWave.touch = it.position }
        }
    }
}

/** Over the background, under everything else: nothing while the Vault runs, a cold veil while it is paused. */
@Composable
internal fun WaveLayer() {
    val scheme = MaterialTheme.colorScheme
    val veil = remember(scheme.background) { lerp(scheme.background, Color(0xFF90A4AE), 0.16f).copy(alpha = 0.78f) }
    val ring = vaultColor()
    val progress = remember { Animatable(1f) }
    var cold by remember { mutableStateOf(VaultWave.cold) }
    val wanted = VaultWave.cold
    LaunchedEffect(wanted) {
        if (wanted == cold) return@LaunchedEffect
        // Both at once: the old look stays until the ring has passed.
        progress.snapTo(if (VaultWave.instant) 1f else 0f)
        cold = wanted
        if (!VaultWave.instant) progress.animateTo(1f, tween(MotionScale.ms(900), easing = FastOutSlowInEasing))
    }
    val circle = remember { Path() }
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            // Read while drawing: a wave redraws this layer and never recomposes a screen.
            val t = progress.value
            if (t >= 1f) {
                if (cold) drawRect(veil)
                return@drawBehind
            }
            val o = if (VaultWave.origin == Offset.Unspecified) Offset(size.width / 2, size.height) else VaultWave.origin
            val far = maxOf(hypot(o.x, o.y), hypot(size.width - o.x, o.y), hypot(o.x, size.height - o.y), hypot(size.width - o.x, size.height - o.y))
            val band = 90.dp.toPx()
            val r = (far + band) * t
            if (cold) {
                drawCircle(veil, r, o)
            } else {
                circle.reset()
                circle.addOval(Rect(o, r))
                clipPath(circle, ClipOp.Difference) { drawRect(veil) }
            }
            val outer = r + band / 3
            val inner = ((r - band) / outer).coerceIn(0f, 0.98f)
            val edge = (r / outer).coerceIn(inner + 0.01f, 0.99f)
            drawCircle(
                Brush.radialGradient(
                    0f to Color.Transparent, inner to Color.Transparent,
                    (inner + edge) / 2 to ring.copy(alpha = 0.45f), edge to Color.White.copy(alpha = 0.55f), 1f to Color.Transparent,
                    center = o, radius = outer,
                ),
                radius = outer, center = o, alpha = 1f - t * t,
            )
        },
    )
}
