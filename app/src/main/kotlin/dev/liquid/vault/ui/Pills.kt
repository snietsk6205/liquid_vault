package dev.liquid.vault.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.liquid.vault.core.common.BoolSetting
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.Motion
import dev.liquid.vault.core.designsystem.MotionScale
import dev.liquid.vault.core.designsystem.squishOn
import dev.liquid.vault.settings.SettingsStore
import dev.liquid.vault.settings.observe
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * The floating pills (0.6.0, D83; Med's redesign, agreed on the mockup): a small glass pill at the top instead of the big
 * heading, a glass pill floating at the bottom that changes with the screen, and round glass buttons beside them. They
 * are drawn once, over every screen that has them, so they stay where they are while the pages slide under them and
 * only what is in them changes. The pages scroll under them and fade out before they reach them: the glass bends only
 * Liquid Vault's own background, never the scrolling rows (liquid-android smoothness.md).
 */

/** A hue as ink: itself on a dark background, darker on a light one so it reads (as the kit's tiles do). */
@Composable
fun ink(c: Color): Color = if (dev.liquid.vault.core.designsystem.kitDark()) c else androidx.compose.ui.graphics.lerp(c, Color.Black, 0.4f)

/** Where Home's bottom pill sits (Settings › Pills). */
enum class BarPlace { WIDE, LEFT, RIGHT }

/** A round glass button beside a pill: Home's gear, Files' +. [onClick] gets where it is on the screen (for a menu). */
class PillCircle(val icon: Int, val description: String, val onClick: (Rect) -> Unit)

/**
 * What the pills show for one screen. A change of [topKey] or [bottomKey] fades the old content out and the new one in
 * while the pill's size springs from one to the other; the same key only updates what is shown.
 */
class PillSpec(
    val topKey: String,
    val top: (@Composable RowScope.() -> Unit)?,
    /** The top pill takes the whole width; false: only as wide as what it shows (Home's). */
    val topWide: Boolean = true,
    val topCircle: PillCircle? = null,
    val bottomKey: String = topKey,
    val bottom: (@Composable () -> Unit)? = null,
    val bottomPlace: BarPlace = BarPlace.WIDE,
    val bottomCircle: PillCircle? = null,
    /** A ring round the bottom pill while you rearrange it. */
    val bottomRing: Boolean = false,
)

/** How a screen hands its pills to the frame (AppRoot): set by the frame for each page. */
val LocalPillSlot = staticCompositionLocalOf<(PillSpec?) -> Unit> { {} }

/** Shows [spec] in the pills while this screen is the one on top; null hides them (a sub-page with its own heading). */
@Composable
fun Pills(spec: PillSpec?) {
    val slot = LocalPillSlot.current
    SideEffect { slot(spec) }
}

private val TopPillHeight = 44.dp
private val BottomPillHeight = 64.dp
private val TopGap = 6.dp
private val BottomGap = 10.dp
private val SideMargin = 14.dp

/** The room the pills take, so a page's first and last rows can scroll clear of them. */
@Composable
fun pillPadding(extraTop: Dp = 0.dp, extraBottom: Dp = 0.dp): PaddingValues {
    val bars = WindowInsets.systemBars.asPaddingValues()
    return PaddingValues(
        top = bars.calculateTopPadding() + TopGap + TopPillHeight + 10.dp + extraTop,
        bottom = bars.calculateBottomPadding() + BottomGap + BottomPillHeight + 18.dp + extraBottom,
    )
}

/**
 * A page under the pills: no heading, its rows start under the top pill, scroll under both pills and fade out before
 * they reach them.
 */
@Composable
fun PillPage(
    scroll: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(),
    extraTop: Dp = 0.dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    PillSurface {
        Column(
            Modifier.fillMaxSize().fadeUnderPills().verticalScroll(scroll).padding(pillPadding(extraTop)),
            content = content,
        )
    }
}

/** The page's own colour and ink (transparent over Liquid Vault's background), without the kit's heading. */
@Composable
fun PillSurface(content: @Composable () -> Unit) {
    androidx.compose.material3.Surface(
        color = dev.liquid.vault.core.designsystem.LocalKitPageColor.current ?: MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxSize(),
        content = content,
    )
}

/** The spring of the pills' sizes and places: a soft overshoot with "Liquid", none with "Calm" (Motion and feel). */
private fun <T> pillSpring(visibility: T? = null) = spring(
    dampingRatio = when (Motion.style) {
        "calm" -> 1f
        "lively" -> 0.62f
        else -> 0.8f
    },
    stiffness = MotionScale.stiffness(Spring.StiffnessMediumLow * 1.3f),
    visibilityThreshold = visibility,
)

private fun AnimatedContentTransitionScope<PillSpec>.swap(): ContentTransform =
    (fadeIn(tween(MotionScale.ms(220), delayMillis = MotionScale.ms(50))) + scaleIn(pillSpring(), initialScale = 0.94f))
        .togetherWith(fadeOut(tween(MotionScale.ms(120))))
        .using(SizeTransform(clip = false) { _, _ -> snap() })

/** Touches on a pill stop there: they never reach the rows scrolling under it. */
private fun Modifier.stopTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
}

/**
 * The pills of the screen on top ([spec]; null: none). Drawn over the pages by AppRoot. While they leave, they keep
 * showing what they showed.
 */
@Composable
fun PillChrome(spec: PillSpec?) {
    val last = remember { arrayOfNulls<PillSpec>(1) }
    if (spec != null) last[0] = spec
    val shown = spec ?: last[0]
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = spec?.top != null,
            modifier = Modifier.align(Alignment.TopStart),
            enter = fadeIn(tween(MotionScale.ms(180))) + scaleIn(pillSpring(), initialScale = 0.9f),
            exit = fadeOut(tween(MotionScale.ms(110))),
            label = "top pill",
        ) { if (shown != null) TopRow(shown) }
        AnimatedVisibility(
            visible = spec?.bottom != null,
            modifier = Modifier.align(Alignment.BottomStart),
            enter = fadeIn(tween(MotionScale.ms(180))) + scaleIn(pillSpring(), initialScale = 0.9f),
            exit = fadeOut(tween(MotionScale.ms(110))),
            label = "bottom pill",
        ) { if (shown != null) BottomRow(shown) }
    }
}

@Composable
private fun TopRow(s: PillSpec) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = SideMargin, end = SideMargin, top = TopGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f, fill = false)
                .height(TopPillHeight)
                .floatingGlass(shape)
                .clip(shape)
                .stopTouches()
                .animateContentSize(pillSpring(IntSize.VisibilityThreshold)),
            contentAlignment = Alignment.CenterStart,
        ) {
            AnimatedContent(
                targetState = s,
                contentKey = { it.topKey },
                transitionSpec = { swap() },
                contentAlignment = Alignment.CenterStart,
                label = "top pill content",
            ) { t ->
                val top = t.top
                if (top != null) {
                    Row(
                        Modifier.then(if (t.topWide) Modifier.fillMaxWidth() else Modifier).fillMaxHeight().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = top,
                    )
                }
            }
        }
        val circle = rememberLast(s.topCircle)
        AnimatedVisibility(
            visible = s.topCircle != null,
            enter = fadeIn(tween(MotionScale.ms(160))) + scaleIn(pillSpring(), initialScale = 0.4f),
            exit = fadeOut(tween(MotionScale.ms(110))) + scaleOut(targetScale = 0.4f),
            label = "top circle",
        ) {
            if (circle != null) {
                Row {
                    Spacer(Modifier.width(8.dp))
                    GlassCircle(circle, TopPillHeight)
                }
            }
        }
    }
}

@Composable
private fun BottomRow(s: PillSpec) {
    val shape = RoundedCornerShape(32.dp)
    val ring = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val room by animateDpAsState(if (s.bottomCircle != null) 52.dp + 8.dp else 0.dp, pillSpring(Dp.VisibilityThreshold), label = "room for the circle")
    val bias by animateFloatAsState(
        when (s.bottomPlace) {
            BarPlace.LEFT -> -1f
            BarPlace.RIGHT -> 1f
            BarPlace.WIDE -> 0f
        },
        pillSpring(0.001f),
        label = "bar place",
    )
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = SideMargin, end = SideMargin, bottom = BottomGap)) {
        Box(Modifier.fillMaxWidth().padding(end = room), contentAlignment = BiasAlignment(bias, 0f)) {
            Box(
                Modifier
                    .height(BottomPillHeight)
                    .floatingGlass(shape)
                    .then(if (s.bottomRing) Modifier.border(2.dp, ring, shape) else Modifier)
                    .clip(shape)
                    .stopTouches()
                    .animateContentSize(pillSpring(IntSize.VisibilityThreshold)),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = s,
                    contentKey = { it.bottomKey },
                    transitionSpec = { swap() },
                    contentAlignment = Alignment.Center,
                    label = "bottom pill content",
                ) { t ->
                    Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) { t.bottom?.invoke() }
                }
            }
        }
        val circle = rememberLast(s.bottomCircle)
        AnimatedVisibility(
            visible = s.bottomCircle != null,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = fadeIn(tween(MotionScale.ms(160))) + scaleIn(pillSpring(), initialScale = 0.4f),
            exit = fadeOut(tween(MotionScale.ms(110))) + scaleOut(targetScale = 0.4f),
            label = "bottom circle",
        ) { if (circle != null) GlassCircle(circle, 52.dp) }
    }
}

/** The last non-null [value], so something that leaves keeps its looks while it goes. */
@Composable
private fun <T> rememberLast(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return value ?: last[0] as T?
}

/** Where something is on the screen, kept for the moment it is pressed (not state: nothing redraws when it moves). */
class ScreenRect {
    var rect: Rect = Rect.Zero
}

fun LayoutCoordinates.screenRect(): Rect = Rect(positionOnScreen(), size.toSize())

/** Records where this element is on the screen into [into]. */
fun Modifier.onScreen(into: ScreenRect): Modifier = onGloballyPositioned { into.rect = it.screenRect() }

@Composable
private fun GlassCircle(c: PillCircle, size: Dp) {
    val at = remember { ScreenRect() }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier
            .size(size)
            .onScreen(at)
            .floatingGlass(CircleShape)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null) { c.onClick(at.rect) }
            .semantics {
                contentDescription = c.description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.squishOn(interaction)) {
            LauncherIcon(c.icon, contentDescription = null, size = if (size > 48.dp) 26.dp else 22.dp)
        }
    }
}

/** A round icon button inside a pill (Back, More, Cancel); [onClick] gets where it is on the screen. */
@Composable
fun PillIconButton(icon: Int, description: String, tint: Color = LocalContentColor.current, onClick: (Rect) -> Unit) {
    val at = remember { ScreenRect() }
    Box(
        Modifier
            .size(36.dp)
            .onScreen(at)
            .clip(CircleShape)
            .clickable { onClick(at.rect) }
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) { LauncherIcon(icon, contentDescription = null, tint = tint, size = 22.dp) }
}

/**
 * The rows of a page fade out before they reach the pills (the mockup's mask). Only the two edges are drawn in layers of
 * their own (a strip each, not the whole screen); the middle is drawn as it is, and the content is one layer drawn three
 * times by reference.
 */
@Composable
fun Modifier.fadeUnderPills(): Modifier {
    val density = LocalDensity.current
    val topBar = WindowInsets.statusBars.getTop(density).toFloat()
    val bottomBar = WindowInsets.navigationBars.getBottom(density).toFloat()
    return this
        .drawWithCache {
            val clearTop = topBar + 12.dp.toPx()
            val solidTop = topBar + 66.dp.toPx()
            val solidBottom = size.height - bottomBar - 108.dp.toPx()
            val clearBottom = size.height - bottomBar - 46.dp.toPx()
            val topFade = Brush.verticalGradient(
                0f to Color.Transparent, (clearTop / solidTop) to Color.Transparent, 1f to Color.Black,
                startY = 0f, endY = solidTop,
            )
            val bottomFade = Brush.verticalGradient(
                0f to Color.Black, ((clearBottom - solidBottom) / (size.height - solidBottom)).coerceIn(0f, 1f) to Color.Transparent, 1f to Color.Transparent,
                startY = solidBottom, endY = size.height,
            )
            val paint = Paint()
            onDrawWithContent {
                if (solidBottom <= solidTop) {
                    drawContent()
                } else {
                    clipRect(top = solidTop, bottom = solidBottom) { this@onDrawWithContent.drawContent() }
                    fadedStrip(0f, solidTop, topFade, paint)
                    fadedStrip(solidBottom, size.height, bottomFade, paint)
                }
            }
        }
        .graphicsLayer()
}

private fun ContentDrawScope.fadedStrip(from: Float, to: Float, brush: Brush, paint: Paint) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(0f, from, size.width, to), paint)
    clipRect(top = from, bottom = to) { this@fadedStrip.drawContent() }
    drawRect(brush, topLeft = Offset(0f, from), size = Size(size.width, to - from), blendMode = BlendMode.DstIn)
    canvas.restore()
}

// ---- menus and panels that open where you press ----

/** One line of a menu. */
sealed interface MenuEntry

class MenuItem(
    val label: String,
    val icon: Int? = null,
    val danger: Boolean = false,
    /** A check mark: the chosen one of a few (Order), or a switch that is on. */
    val checked: Boolean = false,
    val onClick: () -> Unit,
) : MenuEntry

object MenuDivider : MenuEntry

class MenuHeader(val text: String) : MenuEntry

/** What a floating layer's content knows: where the layer is on the screen, how far it has arrived, how to close it. */
class LayerScope(val origin: Offset, val presence: () -> Float, val close: () -> Unit) {
    fun local(r: Rect): Rect = r.translate(-origin)
}

private object AtTopLeft : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

/**
 * A layer over the whole screen, the pills included: a scrim (a tap on it closes the layer) and [content], placed in
 * screen coordinates. It arrives with the Feel's spring and leaves quickly (Motion.exit) before [onDismiss].
 */
@Composable
fun FloatingLayer(onDismiss: () -> Unit, scrim: Float = 0.45f, content: @Composable BoxScope.(LayerScope) -> Unit) {
    val scope = rememberCoroutineScope()
    val presence = remember { Animatable(0f) }
    var origin by remember { mutableStateOf<Offset?>(null) }
    var closing by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                presence.animateTo(0f, Motion.exit())
                onDismiss()
            }
        }
    }
    LaunchedEffect(origin != null) { if (origin != null && !closing) presence.animateTo(1f, Motion.enter()) }
    Popup(popupPositionProvider = AtTopLeft, onDismissRequest = close, properties = PopupProperties(focusable = true, clippingEnabled = false)) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen() }) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = presence.value.coerceIn(0f, 1f) }
                    .background(Color(0xFF0C080C).copy(alpha = scrim))
                    .pointerInput(Unit) { detectTapGestures { close() } },
            )
            val o = origin
            if (o != null) content(LayerScope(o, { presence.value }, close))
        }
    }
}

/**
 * A menu that opens where you pressed (Med: "around the area i clicked, not at the bottom"): under [anchor], or over it
 * when there is no room below ([above] first for a button at the bottom), centred on the finger ([touchX], screen
 * pixels) or lined up with the anchor's end ([alignEnd]). [lifted] draws the pressed row again, lifted over the scrim.
 */
@Composable
fun AnchoredMenu(
    anchor: Rect,
    entries: List<MenuEntry>,
    onDismiss: () -> Unit,
    touchX: Float? = null,
    above: Boolean = false,
    alignEnd: Boolean = false,
    lifted: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    // Read here, in the app's window: the popup's own window may not be given the bars' insets.
    val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
    FloatingLayer(onDismiss) { layer ->
        val a = layer.local(anchor)
        if (lifted != null) {
            val shape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .graphicsLayer {
                        translationX = a.left
                        translationY = a.top
                        val p = layer.presence()
                        scaleX = 1f + 0.035f * p
                        scaleY = 1f + 0.035f * p
                        shadowElevation = 18.dp.toPx() * p.coerceIn(0f, 1f)
                        this.shape = shape
                        clip = true
                        alpha = if (p <= 0.02f) 0f else 1f
                    }
                    .size(with(density) { a.width.toDp() }, with(density) { a.height.toDp() }),
            ) { lifted() }
        }
        val margin = with(density) { 12.dp.toPx() }
        val gap = with(density) { 10.dp.toPx() }
        val topLimit = statusTop + margin - layer.origin.y
        Layout(content = { MenuPanel(entries, layer.close) }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
            val panel = measurables.first().measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = (constraints.maxHeight * 0.8f).roundToInt()))
            val w = panel.width.toFloat()
            val h = panel.height.toFloat()
            val below = a.bottom + gap
            val over = a.top - gap - h
            var top = if (above) over else below
            if (!above && top + h > constraints.maxHeight - margin) top = over
            if (above && top < topLimit) top = below
            top = top.coerceIn(topLimit, (constraints.maxHeight - margin - h).coerceAtLeast(topLimit))
            val wantLeft = when {
                alignEnd -> a.right - w
                touchX != null -> touchX - layer.origin.x - w / 2
                else -> a.left
            }
            val left = wantLeft.coerceIn(margin, (constraints.maxWidth - margin - w).coerceAtLeast(margin))
            val fx = ((touchX?.minus(layer.origin.x) ?: a.center.x) - left).coerceIn(0f, w)
            val fy = if (top < a.top) h else 0f
            layout(constraints.maxWidth, constraints.maxHeight) {
                panel.placeWithLayer(left.roundToInt(), top.roundToInt()) {
                    val p = layer.presence()
                    transformOrigin = TransformOrigin(if (w > 0f) fx / w else 0.5f, if (h > 0f) fy / h else 0f)
                    alpha = (p * 1.6f).coerceIn(0f, 1f)
                    scaleX = 0.55f + 0.45f * p
                    scaleY = 0.55f + 0.45f * p
                }
            }
        }
    }
}

@Composable
private fun MenuPanel(entries: List<MenuEntry>, close: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .width(232.dp)
            .shadow(14.dp, shape)
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .padding(6.dp),
    ) {
        entries.forEach { e ->
            when (e) {
                is MenuItem -> Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            e.onClick()
                            close()
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (e.danger) scheme.error else scheme.onSurfaceVariant
                    if (e.icon != null) {
                        LauncherIcon(e.icon, contentDescription = null, tint = tint, size = 20.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        e.label,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = if (e.danger) scheme.error else scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (e.checked) LauncherIcon(LauncherIcons.Check, contentDescription = "chosen", tint = scheme.primary, size = 18.dp)
                }
                MenuDivider -> Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(scheme.outlineVariant.copy(alpha = 0.6f)))
                is MenuHeader -> Text(
                    e.text,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp),
                )
            }
        }
    }
}

/**
 * What a top pill shows, chosen where it is (hold the pill): a panel under it with a switch per thing it can show. The
 * same options are in Settings › Pills.
 */
@Composable
fun PillOptions(anchor: Rect, options: List<BoolSetting>, onDismiss: () -> Unit) {
    FloatingLayer(onDismiss, scrim = 0.2f) { layer ->
        val a = layer.local(anchor)
        val scheme = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier
                .graphicsLayer {
                    val p = layer.presence()
                    translationX = a.left.coerceAtLeast(12.dp.toPx())
                    translationY = a.bottom + 8.dp.toPx() - 10.dp.toPx() * (1f - p)
                    alpha = (p * 1.6f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0.2f, 0f)
                    scaleX = 0.97f + 0.03f * p
                    scaleY = 0.97f + 0.03f * p
                }
                .width(270.dp)
                .shadow(14.dp, shape)
                .clip(shape)
                .background(scheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("The top pill shows", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            options.forEach { s ->
                val on = observe(s)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { SettingsStore.set(s, !on) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = { SettingsStore.set(s, it) })
                }
            }
        }
    }
}

/** A list's rows as one group (WM Keyboard's): 24 dp at its ends, 6 dp where two rows meet. */
fun groupRowShape(index: Int, count: Int): androidx.compose.ui.graphics.Shape {
    val end = 24.dp
    val inner = 6.dp
    return RoundedCornerShape(
        topStart = if (index == 0) end else inner,
        topEnd = if (index == 0) end else inner,
        bottomStart = if (index == count - 1) end else inner,
        bottomEnd = if (index == count - 1) end else inner,
    )
}

/** A row of a group in a long list: its card, at the page's margins, 3 dp from the next. */
@Composable
fun Modifier.groupRow(index: Int, count: Int): Modifier =
    this
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 1.5.dp)
        .clip(groupRowShape(index, count))
        .background(dev.liquid.vault.core.designsystem.kitCardColor())

/** A top pill with Back and a search field (Apps, Access rules); the keyboard opens under your thumb as usual. */
@Composable
fun RowScope.SearchTop(query: String, hint: String, onQuery: (String) -> Unit, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    PillIconButton(LauncherIcons.ArrowBack, "Back") { onBack() }
    LauncherIcon(LauncherIcons.Search, contentDescription = null, tint = scheme.onSurfaceVariant, size = 20.dp)
    Spacer(Modifier.width(10.dp))
    androidx.compose.foundation.text.BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.primary),
        modifier = Modifier.weight(1f),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, maxLines = 1)
                inner()
            }
        },
    )
    if (query.isNotEmpty()) PillIconButton(LauncherIcons.Close, "Clear the search") { onQuery("") } else Spacer(Modifier.width(12.dp))
}

/** One tab of a bottom pill: its icon and name, in its hue when chosen; [badge] a number beside the name. */
class PillTab(val key: String, val icon: Int, val label: String, val color: Color, val badge: String? = null, val description: String = label)

/** Two or three tabs in the bottom pill (Apps' and Access rules' sides), each named. */
@Composable
fun PillTabs(tabs: List<PillTab>, current: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { t ->
            androidx.compose.runtime.key(t.key) {
                val on = t.key == current
                val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (on) t.color.copy(alpha = 0.24f) else Color.Transparent)
                        .clickable(interactionSource = interaction, indication = null) { onSelect(t.key) }
                        .squishOn(interaction)
                        .clearAndSetSemantics {
                            contentDescription = t.description
                            role = Role.Tab
                            selected = on
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LauncherIcon(t.icon, contentDescription = null, tint = ink(t.color), size = 22.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                    if (t.badge != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(t.badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A small row of choices (the bottom pill's tray: Names, Bar). */
@Composable
fun MiniSegments(options: List<Pair<String, String>>, selected: String, accent: Color, onSelect: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(scheme.onSurface.copy(alpha = 0.07f)).padding(3.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (on) accent.copy(alpha = 0.3f) else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (on) scheme.onSurface else scheme.onSurfaceVariant,
                )
            }
        }
    }
}
