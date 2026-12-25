package dev.liquid.vault.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.designsystem.GlassQuality
import dev.liquid.vault.core.designsystem.GlassStyle
import dev.liquid.vault.core.designsystem.liquidGlass
import dev.liquid.vault.settings.observe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the floating glass samples (the app's own background, D73), and how the glass is drawn. */
class AppGlass(
    val backdrop: LayerBackdrop?,
    val quality: GlassQuality,
    /** The background is a soft gradient: blurring it again changes nothing you can see, so Liquid glass skips it (D97). */
    val smooth: Boolean = false,
) {
    fun style(tint: Color, edge: Color = Color.White): GlassStyle =
        GlassStyle.Default.copy(quality = quality, tint = tint, rim = 0.45f, rimColor = edge, blur = if (smooth) 0.dp else GlassStyle.Default.blur)
}

/**
 * How the floating glass looks. The Tinted tier bends and blurs nothing (Glass › Tinted, or a plain background), so a
 * tint like the page's own colour would make the bar vanish on a plain page: it takes the theme's raised surface colour
 * and a visible edge instead.
 */
@Composable
fun AppGlass.floatingStyle(): GlassStyle {
    val scheme = MaterialTheme.colorScheme
    return if (quality == GlassQuality.Tint) style(scheme.surfaceContainerHighest.copy(alpha = 0.34f), edge = scheme.outline)
    else style(scheme.surface.copy(alpha = 0.38f))
}

val LocalAppGlass = staticCompositionLocalOf { AppGlass(null, GlassQuality.Tint) }

/**
 * A surface that floats over the screens in glass (D74): Home's buttons, the settings search, the Files bar. Only a
 * few at a time, never on the rows of a list (liquid-android smoothness.md). Without a background to bend (in a
 * preview, or before the first frame) it is a plain tinted surface.
 */
@Composable
fun Modifier.floatingGlass(shape: CornerBasedShape): Modifier {
    val glass = LocalAppGlass.current
    val backdrop = glass.backdrop ?: return this.clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
    return this.liquidGlass(backdrop, shape, glass.floatingStyle())
}

/**
 * The two sides' colours (D75, Med's choice "a colour per side"): the Vault purple and the personal side blue, so you
 * always see which side a screen is about. With "A colour per side" off, both follow the wallpaper (Material You).
 */
@Composable
fun vaultColor(): Color = if (observe(VaultSettings.SideColours)) VaultPurple else MaterialTheme.colorScheme.tertiary

@Composable
fun personalColor(): Color = if (observe(VaultSettings.SideColours)) PersonalBlue else MaterialTheme.colorScheme.primary

/**
 * The background Liquid Vault draws behind every screen (Phase 4, D73; Med chose wallpaper colours): a soft gradient
 * from your wallpaper's colours, your picture (blurred and dimmed, the blurred copy made once off the main thread), or
 * plain. Glass can only bend what the app draws itself, so it records this layer for the glass.
 */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    val mode = observe(VaultSettings.Background)
    val glass = observe(VaultSettings.Glass)
    val backdrop = rememberLayerBackdrop()
    val quality = if (mode == "plain") GlassQuality.Tint else GlassQuality.fromSetting(glass)
    Box(Modifier.fillMaxSize().rememberTouch()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            BackgroundLayer(mode)
            WaveLayer()
        }
        CompositionLocalProvider(
            LocalAppGlass provides AppGlass(backdrop, quality, smooth = mode == "wallpaper"),
            dev.liquid.vault.core.designsystem.LocalKitPageColor provides Color.Transparent,
            // A see-through page gives no text colour of its own: the theme's, not the default black.
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) { content() }
    }
}

/** Just the background, also used by the Look page's live preview. */
@Composable
fun BackgroundLayer(mode: String, blurDp: Int = observe(VaultSettings.Blur), dimPercent: Int = observe(VaultSettings.Dim), modifier: Modifier = Modifier.fillMaxSize()) {
    val scheme = MaterialTheme.colorScheme
    when (mode) {
        "picture" -> {
            val picture = rememberBackgroundPicture(blurDp)
            if (picture == null) {
                Box(modifier.background(scheme.background))
            } else {
                Box(modifier) {
                    Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(scheme.background.copy(alpha = dimPercent / 100f)))
                }
            }
        }
        "plain" -> Box(modifier.background(scheme.background))
        else -> {
            val colors = rememberWallpaperColors()
            // Soft: the wallpaper's colours mixed into the theme's background, so text stays readable on it.
            val base = scheme.background
            val a = lerp(base, colors.getOrNull(0) ?: scheme.primaryContainer, 0.28f)
            val b = lerp(base, colors.getOrNull(1) ?: scheme.tertiaryContainer, 0.22f)
            val c = lerp(base, colors.getOrNull(2) ?: scheme.secondaryContainer, 0.18f)
            Box(modifier.background(Brush.linearGradient(listOf(a, b, c))))
        }
    }
}

/** The wallpaper's main colours (Material You), and again when the wallpaper changes. */
@Composable
private fun rememberWallpaperColors(): List<Color> {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val wm = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { _, _ -> version++ }
        runCatching { wm.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper())) }
        onDispose { runCatching { wm.removeOnColorsChangedListener(listener) } }
    }
    return remember(version) {
        val colors: WallpaperColors? = runCatching { WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
        listOfNotNull(colors?.primaryColor, colors?.secondaryColor, colors?.tertiaryColor).map { Color(it.toArgb()) }
    }
}

/** Your background picture (kept in Liquid Vault's private storage), blurred once off the main thread. */
object BackgroundPicture {
    private const val NAME = "background.jpg"
    var version by mutableIntStateOf(0)
        private set

    fun file(context: Context) = File(context.filesDir, NAME)

    fun exists(context: Context) = file(context).isFile

    /** Copies a picture you chose into Liquid Vault (scaled to at most 2048 px). */
    suspend fun set(context: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
            val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                ?: error("this file is not a picture Android can read")
            val tmp = File(context.filesDir, "$NAME.tmp")
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            if (!tmp.renameTo(file(context))) error("could not keep the picture")
            version++
            DebugLog.event("Look", "a new background picture (${bitmap.width}×${bitmap.height})")
        }
    }

    fun remove(context: Context) {
        file(context).delete()
        version++
    }

    @Volatile private var made: Triple<Int, Int, ImageBitmap>? = null

    fun madeFor(version: Int, blurDp: Int): ImageBitmap? = made?.takeIf { it.first == version && it.second == blurDp }?.third

    /** Reads the picture and blurs it (off the main thread): a quarter-size copy, decoded at that size straight away. */
    fun make(context: Context, version: Int, blurDp: Int): ImageBitmap? = runCatching {
        val f = file(context)
        if (!f.isFile) return@runCatching null
        if (blurDp <= 0) return@runCatching BitmapFactory.decodeFile(f.path)?.asImageBitmap()
        val small = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return@runCatching null
        val density = context.resources.displayMetrics.density
        boxBlur(small, (blurDp * density / 4).toInt().coerceIn(1, 40)).asImageBitmap()
    }.onFailure { DebugLog.error("Look", "the background picture could not be drawn: ${it.message}") }
        .getOrNull()?.also { made = Triple(version, blurDp, it) }
}

/**
 * The picture as the screens draw it. The last one stays on screen while a new blur is made (no flash while you drag
 * the Blur slider); the screens and the Look preview share what was made.
 */
@Composable
private fun rememberBackgroundPicture(blurDp: Int): ImageBitmap? {
    val context = LocalContext.current
    val version = BackgroundPicture.version
    val picture = remember { mutableStateOf(BackgroundPicture.madeFor(version, blurDp)) }
    LaunchedEffect(version, blurDp) {
        picture.value = BackgroundPicture.madeFor(version, blurDp) ?: withContext(Dispatchers.Default) { BackgroundPicture.make(context, version, blurDp) }
    }
    return picture.value
}

/** A three-pass box blur (close to a Gaussian) of a small bitmap, in place on a copy. */
private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
    val w = src.width
    val h = src.height
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    repeat(3) {
        pass(px, tmp, w, h, radius, horizontal = true)
        pass(tmp, px, w, h, radius, horizontal = false)
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val lines = if (horizontal) h else w
    val len = if (horizontal) w else h
    for (line in 0 until lines) {
        var a = 0; var red = 0; var g = 0; var b = 0
        fun at(i: Int): Int {
            val k = i.coerceIn(0, len - 1)
            return if (horizontal) src[line * w + k] else src[k * w + line]
        }
        for (i in -r..r) { val c = at(i); a += c ushr 24; red += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF }
        val n = 2 * r + 1
        for (i in 0 until len) {
            val out = ((a / n) shl 24) or ((red / n) shl 16) or ((g / n) shl 8) or (b / n)
            if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
            val add = at(i + r + 1)
            val sub = at(i - r)
            a += (add ushr 24) - (sub ushr 24)
            red += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
            g += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
            b += (add and 0xFF) - (sub and 0xFF)
        }
    }
}
