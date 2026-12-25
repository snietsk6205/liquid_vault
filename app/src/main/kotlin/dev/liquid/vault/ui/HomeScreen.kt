package dev.liquid.vault.ui

import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.State as AnimState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.liquid.vault.Env
import dev.liquid.vault.channel.Channel
import dev.liquid.vault.control.ActionQueueStore
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.PersonalApps
import dev.liquid.vault.control.VaultControl
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.ActionQueue
import dev.liquid.vault.core.common.CheckStatus
import dev.liquid.vault.core.common.Confirm
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.KitGroup
import dev.liquid.vault.core.designsystem.KitNavRow
import dev.liquid.vault.core.designsystem.KitScreenInfo
import dev.liquid.vault.core.designsystem.KitSection
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LocalKitScreen
import dev.liquid.vault.core.designsystem.Motion
import dev.liquid.vault.core.designsystem.MotionScale
import dev.liquid.vault.core.designsystem.kitLoneCard
import dev.liquid.vault.core.designsystem.squishOn
import dev.liquid.vault.diag.Host
import dev.liquid.vault.diag.Runner
import dev.liquid.vault.settings.SettingsStore
import dev.liquid.vault.settings.observe
import dev.liquid.vault.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Liquid Vault's hues: the Vault purple, the personal side blue (the two copies' Diagnostics headings since 0.1.0). */
val VaultPurple = Color(0xFF7E57C2)
val PersonalBlue = Color(0xFF1E88E5)

/** The hues of the places that are neither side's (the mockup's): Access rules, VPN, What's new. */
private val RulesPink = Color(0xFFE6A8C8)
private val VpnGreen = Color(0xFFA5D6A7)
private val NewsYellow = Color(0xFFFFD54F)

// ---- Home's buttons (Settings › Pills › Home's buttons) ----

/** A button's icon; Pause turns into Play while the Vault is paused. */
fun homeButtonIcon(key: String, paused: Boolean): Int = when (key) {
    "files" -> LauncherIcons.Folder
    "apps" -> LauncherIcons.Work
    "pause" -> if (paused) LauncherIcons.Play else LauncherIcons.Pause
    "lock" -> LauncherIcons.Lock
    "mine" -> LauncherIcons.Apps
    "rules" -> LauncherIcons.Tune
    "twins" -> LauncherIcons.Layers
    "vpn" -> LauncherIcons.Key
    "settings" -> LauncherIcons.Settings
    "checks" -> LauncherIcons.Speed
    else -> LauncherIcons.CircleOutline
}

private fun homeButtonName(key: String, s: HomeState?): String = when (key) {
    "pause" -> if (s?.paused == true) "Resume" else "Pause"
    "lock" -> if (s?.lock?.separate == false) "Lock" else "Lock now"
    else -> VaultSettings.HomeButtons.labelOf(key)
}

@Composable
private fun homeButtonColor(key: String): Color = when (key) {
    "files", "mine", "twins" -> personalColor()
    "apps", "pause", "lock" -> vaultColor()
    "rules" -> RulesPink
    "vpn" -> VpnGreen
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}


/** Everything the Home screen shows, read off the main thread. */
private data class HomeState(
    val vault: UserHandle?,
    val ours: Boolean,
    val paused: Boolean?,
    val canPause: Boolean,
    val vaultApps: Int?,
    val personalApps: Int?,
    val lock: VaultControl.Lock?,
    val vaultState: VaultControl.State?,
    val channel: Boolean,
    val wirelessDebugging: Boolean?,
) {
    companion object {
        /** The last state read: Home shows it at once when it comes back, while the new one is read. */
        @Volatile var last: HomeState? = null

        /**
         * What Android says at once, without asking the Vault copy. What only the Vault copy knows is kept from [before]
         * while the Vault is in the same state (paused or running), and dropped when it changed.
         */
        fun quick(context: Context, before: HomeState?): HomeState {
            val vault = Env.vaultUser()
            val ours = vault != null && vault in Env.profilesWithThisApp()
            val paused = VaultPower.paused()
            val same = before != null && before.ours == ours && before.paused == paused
            return HomeState(
                vault = vault,
                ours = ours,
                paused = paused,
                canPause = VaultPower.canPause(context),
                vaultApps = if (same) before.vaultApps else null,
                personalApps = before?.personalApps,
                lock = if (same) before.lock else null,
                vaultState = if (same) before.vaultState else null,
                channel = Channel.ready(),
                wirelessDebugging = runCatching { Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled") == 1 }.getOrNull(),
            )
        }

        /** Then what the Vault copy answers (it waits for the copy to start right after Resume, D88). */
        suspend fun full(context: Context, quick: HomeState): HomeState {
            val reachable = quick.ours && quick.paused == false && quick.channel
            return quick.copy(
                vaultApps = if (reachable) VaultControl.apps()?.size ?: quick.vaultApps else null,
                personalApps = runCatching { PersonalApps.list(context).size }.getOrNull() ?: quick.personalApps,
                lock = if (reachable) VaultControl.lock() ?: quick.lock else null,
                vaultState = if (reachable) VaultControl.state() ?: quick.vaultState else null,
            )
        }
    }
}

/**
 * The personal copy's first screen (0.6.0, D83; Med's redesign): a small status pill at the top instead of the big
 * heading, with the gear beside it; what the Vault and the shell are doing, then the places; and a floating pill under
 * your thumb with the buttons you chose (hold it to move them, add some or take some off).
 */
@Composable
fun HomeScreen(host: Host, tick: Int, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var local by remember { mutableIntStateOf(0) }
    val shell by Shell.state.collectAsState()
    val queue by ActionQueueStore.queue.collectAsState()
    remember { dev.liquid.vault.files.TwinStore.load(context) }
    val twins by dev.liquid.vault.files.TwinStore.twins.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }
    var createFailed by remember { mutableStateOf<String?>(null) }
    var confirmDestroy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<Rect?>(null) }
    val state by produceState(HomeState.last, tick, local, shell.connected) {
        ActionQueueStore.load(context)
        val quick = withContext(Dispatchers.IO) { HomeState.quick(context, value) }
        value = quick
        val full = withContext(Dispatchers.IO) { HomeState.full(context, quick) }
        value = full
        HomeState.last = full
    }
    val buttons = observe(VaultSettings.HomeButtons)
    val names = observe(VaultSettings.HomeNames)
    val wave = observe(VaultSettings.Wave)
    val place = when (observe(VaultSettings.HomePlace)) {
        "left" -> BarPlace.LEFT
        "right" -> BarPlace.RIGHT
        else -> BarPlace.WIDE
    }
    val vault = vaultColor()
    val personal = personalColor()
    BackHandler(enabled = editing) { editing = false }

    fun act(label: String, block: suspend () -> Outcome) {
        scope.launch {
            busy = label
            val outcome = runCatching { block() }.getOrElse { Outcome(false, it.message ?: "failed") }
            busy = null
            context.say(outcome)
            local++
        }
    }

    fun tap(key: String) {
        val s = state ?: return
        when (key) {
            "files" -> open(Screen.FILES)
            "apps" -> open(Screen.APPS_VAULT)
            "mine" -> open(Screen.APPS_PERSONAL)
            "rules" -> open(Screen.RULES)
            "twins" -> open(Screen.TWINS)
            "vpn" -> open(Screen.VPN)
            "settings" -> open(Screen.SETTINGS)
            "checks" -> open(Screen.DIAGNOSTICS)
            "pause" -> when {
                busy != null -> Unit
                !s.canPause -> context.say(Outcome(false, "To pause the Vault, run once on your PC: adb shell pm grant ${context.packageName} android.permission.MODIFY_QUIET_MODE"))
                s.paused == true -> {
                    Haptics.confirm(view)
                    // The wave starts under your finger, not when Android is done; if Android says no, it runs back.
                    VaultWave.go(freeze = false, animate = wave)
                    act("Resuming the Vault…") {
                        try {
                            VaultPower.setPaused(context, false)
                        } finally {
                            VaultWave.answered(VaultPower.paused(), wave)
                        }
                    }
                }
                s.paused == false -> {
                    Haptics.confirm(view)
                    // The wave starts under your finger, not when Android is done; if Android says no, it runs back.
                    VaultWave.go(freeze = true, animate = wave)
                    act("Pausing the Vault…") {
                        try {
                            VaultPower.setPaused(context, true)
                        } finally {
                            VaultWave.answered(VaultPower.paused(), wave)
                        }
                    }
                }
            }
            "lock" -> when {
                busy != null -> Unit
                s.paused == true -> context.say(Outcome(false, "The Vault is paused: resume it first"))
                s.lock?.separate == true -> {
                    Haptics.confirm(view)
                    act("Locking the Vault…") { VaultControl.lockNow() }
                }
                else -> open(Screen.LOCK)
            }
        }
    }

    val s = state
    Pills(
        PillSpec(
            topKey = "home",
            top = { HomeTop(s, busy) { options = it } },
            topWide = false,
            topCircle = PillCircle(LauncherIcons.Settings, "Settings") { open(Screen.SETTINGS) },
            bottom = if (s?.ours == true) {
                {
                    HomeBar(
                        keys = buttons,
                        names = names,
                        wide = place == BarPlace.WIDE,
                        editing = editing,
                        s = s,
                        busy = busy != null,
                        onTap = ::tap,
                        onHold = {
                            Haptics.confirm(view)
                            editing = true
                        },
                        onRemove = { k ->
                            if (buttons.size > VaultSettings.HomeButtons.minSize) {
                                SettingsStore.set(VaultSettings.HomeButtons, buttons - k)
                                Haptics.tick(view)
                            } else {
                                context.say(Outcome(false, "Keep at least two"))
                            }
                        },
                        onOrder = { SettingsStore.set(VaultSettings.HomeButtons, it) },
                    )
                }
            } else {
                null
            },
            bottomPlace = place,
            bottomRing = editing,
        ),
    )

    CompositionLocalProvider(LocalKitScreen provides KitScreenInfo(accent = vault, icon = LauncherIcons.Lock)) {
        Box(Modifier.fillMaxSize()) {
            PillPage(rememberScrollState()) {
                if (s == null) {
                    Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
                    return@PillPage
                }

                // ---- apps your rules refused, until you answer ----
                val asks = openAsks()
                if (s.ours && asks.isNotEmpty()) {
                    KitSection("Refused")
                    asks.take(2).forEach { ask -> androidx.compose.runtime.key(ask.key) { AskCard(ask) { open(Screen.RULES) } } }
                    AskNotifyRow(host.activity, tick)
                    if (asks.size > 2) TextButton(onClick = { open(Screen.RULES) }, modifier = Modifier.padding(horizontal = 20.dp)) { Text("${asks.size - 2} more in Access rules") }
                }

                // ---- what is going on (top) ----
                KitSection("The Vault")
                VaultCard(
                    host, s, busy == null, createFailed,
                    // What is not in the bottom pill stays one tap away here.
                    pauseHere = "pause" !in buttons,
                    lockHere = "lock" !in buttons,
                    onTap = ::tap,
                    onCreateFailed = { createFailed = it }, onBusy = { busy = it }, onChanged = { local++ },
                )
                KitSection("The shell (Shevery)")
                ShellCard(context, s, queue.size, busy == null, onApply = { act("Running the waiting actions…") { ActionQueueStore.applyDue(context); Outcome(true, "") } })
                queue.forEach { a ->
                    Row(Modifier.fillMaxWidth().kitLoneCard().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.title, style = MaterialTheme.typography.bodyLarge)
                            val note = when {
                                ActionQueue.givenUp(a) -> "Gave up after ${a.attempts} tries: ${a.lastError}"
                                a.lastError != null -> "Last try: ${a.lastError}"
                                else -> "Waits for the shell"
                            }
                            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (ActionQueue.givenUp(a)) TextButton(onClick = { ActionQueueStore.retry(context, a.id) }) { Text("Retry") }
                        TextButton(onClick = { ActionQueueStore.remove(context, a.id) }) { Text("Cancel") }
                    }
                }

                // ---- places (middle) ----
                if (s.ours) {
                    KitSection("Apps and files")
                    KitGroup {
                        // Files is always one tap away: here when it is not in the bottom pill.
                        if ("files" !in buttons) {
                            KitNavRow("Files", "Yours, the Vault's, the Locked folder and Raw", icon = LauncherIcons.Folder, accent = personal, onClick = { open(Screen.FILES) })
                        }
                        KitNavRow(
                            title = "Vault apps",
                            summary = "Open, freeze, suspend or remove",
                            icon = LauncherIcons.Work,
                            accent = vault,
                            value = s.vaultApps?.toString() ?: if (s.paused == true) "paused" else null,
                            onClick = { open(Screen.APPS_VAULT) },
                        )
                        KitNavRow(
                            title = "Personal apps",
                            summary = "Freeze, or copy into the Vault",
                            icon = LauncherIcons.Apps,
                            accent = personal,
                            value = s.personalApps?.toString(),
                            onClick = { open(Screen.APPS_PERSONAL) },
                        )
                        KitNavRow(
                            title = "Twin folders",
                            summary = "Two folders kept alike, in one tap",
                            icon = LauncherIcons.Layers,
                            accent = personal,
                            value = twins.size.let { if (it == 0) null else "$it" },
                            onClick = { open(Screen.TWINS) },
                        )
                        KitNavRow(
                            title = "Access rules",
                            summary = "What each app may reach",
                            icon = LauncherIcons.Tune,
                            accent = RulesPink,
                            value = dev.liquid.vault.rules.RulesStore.rules(context).size.let { if (it == 0) "none yet" else "$it" },
                            onClick = { open(Screen.RULES) },
                        )
                    }
                }
                KitSection("More")
                KitGroup {
                    if (s.ours) {
                        KitNavRow("VPN", "A VPN for each side", icon = LauncherIcons.Key, accent = VpnGreen, onClick = { open(Screen.VPN) })
                        KitNavRow("The Vault's lock", "Its own PIN or fingerprint", icon = LauncherIcons.Lock, accent = vault, onClick = { open(Screen.LOCK) })
                    }
                    KitNavRow("Settings", "Look, pills, motion, Files, backup", icon = LauncherIcons.Settings, accent = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { open(Screen.SETTINGS) })
                    KitNavRow("Diagnostics", "Checks, the debug log, smoothness", icon = LauncherIcons.Speed, accent = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { open(Screen.DIAGNOSTICS) })
                    KitNavRow("What's new", "What changed in each version", icon = LauncherIcons.Sparkle, accent = NewsYellow, onClick = { open(Screen.WHATS_NEW) })
                    if (s.ours) KitNavRow("Destroy the Vault", "Removes the Vault and everything in it", icon = LauncherIcons.Delete, accent = MaterialTheme.colorScheme.error, onClick = { confirmDestroy = true })
                }
                Spacer(Modifier.height(12.dp))
            }

            // ---- rearranging the bottom pill ----
            if (editing) {
                // A tap anywhere else ends it, as Done does.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { editing = false } })
            }
            val navBottom = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
            AnimatedVisibility(
                visible = editing && s?.ours == true,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + 10.dp + 64.dp + 12.dp),
                enter = fadeIn(tween(MotionScale.ms(160))) + slideInVertically(androidx.compose.animation.core.spring(stiffness = MotionScale.stiffness(700f))) { it / 4 },
                exit = fadeOut(tween(MotionScale.ms(110))) + slideOutVertically(tween(MotionScale.ms(110))) { it / 6 },
                label = "edit tray",
            ) {
                EditTray(buttons, names, place, onDone = { editing = false })
            }
        }
    }

    options?.let { anchor ->
        PillOptions(
            anchor = anchor,
            options = listOf(VaultSettings.TopState, VaultSettings.TopLock, VaultSettings.TopShell, VaultSettings.TopCount),
            onDismiss = { options = null },
        )
    }

    if (confirmDestroy) {
        TypedConfirm(
            title = "Destroy the Vault?",
            text = "This removes the Vault and EVERYTHING in it: its apps, their data and its files. It cannot be undone.",
            phrase = Confirm.DESTROY_VAULT,
            confirmLabel = "Destroy",
            onDismiss = { confirmDestroy = false },
        ) {
            confirmDestroy = false
            act("Destroying the Vault…") {
                val r = Runner.run("D1", host, mapOf("confirm" to Confirm.DESTROY_VAULT))
                Outcome(r.status == CheckStatus.PASS, r.summary)
            }
        }
    }
}

// ---- the top pill ----

/**
 * Home's top pill: only what is needed (Med): a dot and the Vault's state, its lock, the shell; what runs while an
 * action is going. Hold it to choose what it shows (Settings › Pills has the same switches).
 */
@Composable
private fun RowScope.HomeTop(s: HomeState?, busy: String?, onHold: (Rect) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val at = remember { ScreenRect() }
    val hold by rememberUpdatedState(onHold)
    val showState = observe(VaultSettings.TopState)
    val showLock = observe(VaultSettings.TopLock)
    val showShell = observe(VaultSettings.TopShell)
    val showCount = observe(VaultSettings.TopCount)
    val shell by Shell.state.collectAsState()
    val vault = vaultColor()
    Row(
        Modifier
            .fillMaxHeight()
            .onScreen(at)
            .pointerInput(Unit) { detectTapGestures(onLongPress = { hold(at.rect) }) }
            .semantics { onLongClick("Choose what the top pill shows") { hold(at.rect); true } }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        var shown = 0
        if (busy != null) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = vault)
            PillText(busy)
            return@Row
        }
        if (showState) {
            val (words, dot) = when {
                s == null -> "Liquid Vault" to scheme.outline
                s.vault == null -> "No Vault yet" to scheme.outline
                !s.ours -> "Not Liquid Vault's" to scheme.error
                s.paused == true -> "Vault paused" to scheme.outline
                s.paused == false -> "Vault running" to Color(0xFF66BB6A)
                else -> "Vault" to scheme.outline
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(8.dp))
                PillText(words)
            }
            shown++
        }
        if (showCount && s?.vaultApps != null) {
            Text("${s.vaultApps} apps", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            shown++
        }
        if (showLock && s?.paused == false && s.lock != null) {
            val locked = s.lock.separate == true && s.lock.locked
            LauncherIcon(
                if (locked) LauncherIcons.Lock else LauncherIcons.LockOpen,
                contentDescription = if (locked) "The Vault is locked" else "The Vault is open",
                tint = ink(vault),
                size = 20.dp,
            )
            shown++
        }
        if (showShell) {
            val connected = shell.connected
            Box {
                LauncherIcon(LauncherIcons.Terminal, contentDescription = if (connected) "The shell is connected" else "The shell is not connected", tint = scheme.onSurfaceVariant, size = 20.dp)
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (connected) Color(0xFF66BB6A) else scheme.outline),
                )
            }
            shown++
        }
        if (shown == 0) PillText("Liquid Vault")
    }
}

@Composable
private fun PillText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

// ---- the bottom pill ----

/**
 * The wiggle of the buttons when you start rearranging them and after each change (iOS's, small): a few shakes, then
 * still, so nothing keeps drawing while the pill waits for you (degrees, read while drawing).
 */
@Composable
private fun wiggle(editing: Boolean, change: Any): AnimState<Float> {
    val angle = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(editing, change) {
        if (!editing) {
            angle.snapTo(0f)
            return@LaunchedEffect
        }
        repeat(4) {
            angle.animateTo(1.4f, tween(MotionScale.ms(140), easing = LinearEasing))
            angle.animateTo(-1.4f, tween(MotionScale.ms(140), easing = LinearEasing))
        }
        angle.animateTo(0f, tween(MotionScale.ms(140)))
    }
    return angle.asState()
}

/**
 * Home's buttons in the floating pill. A tap does what it says; a hold starts rearranging: the buttons wiggle, a drag
 * moves one (the others slide out of its way), − takes one off. Wide fills the pill; Left and Right keep it as narrow
 * as its buttons.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HomeBar(
    keys: List<String>,
    names: Boolean,
    wide: Boolean,
    editing: Boolean,
    s: HomeState,
    busy: Boolean,
    onTap: (String) -> Unit,
    onHold: () -> Unit,
    onRemove: (String) -> Unit,
    onOrder: (List<String>) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val latestKeys by rememberUpdatedState(keys)
    var dragOrder by remember { mutableStateOf<List<String>?>(null) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val shifts = remember { mutableStateMapOf<String, Float>() }
    val jobs = remember { HashMap<String, Job>() }
    var rowWidth by remember { mutableIntStateOf(0) }
    LaunchedEffect(keys) { if (dragging == null && dragOrder == keys) dragOrder = null }
    val shown = dragOrder ?: keys
    val buttonWidth = if (names) 62.dp else 52.dp
    val buttonPx = with(density) { buttonWidth.toPx() }
    val wig = wiggle(editing, keys)

    // A button that changed place slides from where it was to where it is now (set in the same frame as the move).
    fun slide(k: String, from: Float) {
        jobs[k]?.cancel()
        shifts[k] = from
        jobs[k] = scope.launch {
            animate(from, 0f, animationSpec = Motion.pop()) { v, _ -> shifts[k] = v }
        }
    }
    fun step(count: Int): Float = if (wide) rowWidth / count.coerceAtLeast(1).toFloat() else buttonPx
    fun finish() {
        val k = dragging ?: return
        val list = dragOrder
        slide(k, dragX)
        dragX = 0f
        dragging = null
        if (list != null && list != latestKeys) onOrder(list) else dragOrder = null
    }

    Row(
        Modifier
            .then(if (wide) Modifier.fillMaxWidth() else Modifier)
            .fillMaxHeight()
            .padding(horizontal = 6.dp)
            .onSizeChanged { rowWidth = it.width },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.forEachIndexed { index, k ->
            key(k) {
                val name = homeButtonName(k, s)
                val color = homeButtonColor(k)
                val available = when (k) {
                    "pause" -> s.canPause && s.paused != null && !busy
                    "lock" -> s.paused == false && !busy
                    else -> true
                }
                val interaction = remember { MutableInteractionSource() }
                Box(
                    (if (wide) Modifier.weight(1f) else Modifier.width(buttonWidth))
                        .fillMaxHeight()
                        .zIndex(if (dragging == k) 1f else 0f)
                        .graphicsLayer {
                            val lifted = dragging == k
                            translationX = if (lifted) dragX else shifts[k] ?: 0f
                            scaleX = if (lifted) 1.1f else 1f
                            scaleY = if (lifted) 1.1f else 1f
                            rotationZ = if (lifted) 0f else wig.value * (if (index % 2 == 0) 1f else -1f)
                        }
                        .then(
                            if (editing) {
                                Modifier
                                    .pointerInput(k, wide, names) {
                                        detectDragGestures(
                                            onDragStart = {
                                                dragOrder = dragOrder ?: latestKeys
                                                dragging = k
                                                dragX = 0f
                                                Haptics.tick(view)
                                            },
                                            onDragEnd = { finish() },
                                            onDragCancel = { finish() },
                                        ) { change, amount ->
                                            change.consume()
                                            dragX += amount.x
                                            val list = dragOrder ?: return@detectDragGestures
                                            val i = list.indexOf(k)
                                            val w = step(list.size)
                                            if (i < 0 || w <= 0f) return@detectDragGestures
                                            if (dragX > w / 2 && i < list.lastIndex) {
                                                val next = list[i + 1]
                                                dragOrder = list.toMutableList().also { it[i] = next; it[i + 1] = k }
                                                dragX -= w
                                                slide(next, w)
                                                Haptics.tick(view)
                                            } else if (dragX < -w / 2 && i > 0) {
                                                val prev = list[i - 1]
                                                dragOrder = list.toMutableList().also { it[i] = prev; it[i - 1] = k }
                                                dragX += w
                                                slide(prev, -w)
                                                Haptics.tick(view)
                                            }
                                        }
                                    }
                                    .semantics { contentDescription = name }
                            } else {
                                Modifier
                                    .combinedClickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onLongClick = onHold,
                                        hapticFeedbackEnabled = false,
                                        onClick = {
                                            Haptics.tick(view)
                                            onTap(k)
                                        },
                                    )
                                    .squishOn(interaction)
                                    .clearAndSetSemantics {
                                        contentDescription = name
                                        role = Role.Button
                                        onLongClick("Rearrange the buttons") { onHold(); true }
                                    }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BarFace(homeButtonIcon(k, s.paused == true), name, color, names, available, onRemove = if (editing) ({ onRemove(k) }) else null)
                }
            }
        }
    }
}

/** A button of the bottom pill: its icon in a circle, its name under it; while rearranging, a − on the circle's edge. */
@Composable
private fun BarFace(icon: Int, name: String, color: Color, names: Boolean, available: Boolean, onRemove: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val alpha = if (available) 1f else 0.45f
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(if (names) 32.dp else 40.dp)) {
            Box(
                Modifier.matchParentSize().clip(CircleShape).background(color.copy(alpha = 0.22f * alpha)),
                contentAlignment = Alignment.Center,
            ) { LauncherIcon(icon, contentDescription = null, tint = ink(color).copy(alpha = alpha), size = if (names) 19.dp else 22.dp) }
            if (onRemove != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-8).dp, y = (-8).dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(scheme.error)
                        .clickable(onClick = onRemove)
                        .semantics { contentDescription = "Take $name off" },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(width = 9.dp, height = 2.dp).background(scheme.onError)) }
            }
        }
        if (names) {
            Spacer(Modifier.height(2.dp))
            Text(
                name,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurface.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** What can be added, Names and Bar, while you rearrange the bottom pill (the mockup's tray). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditTray(buttons: List<String>, names: Boolean, place: BarPlace, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val accent = vaultColor()
    val full = buttons.size >= VaultSettings.HomeButtons.maxSize
    Column(
        Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .shadow(14.dp, shape)
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Drag a button to move it, tap − to take it off. Up to five; tap one below to add it.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        val rest = VaultSettings.HomeButtons.options.filter { it.first !in buttons }
        if (rest.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rest.forEach { (k, label) ->
                    val color = homeButtonColor(k)
                    val chip = RoundedCornerShape(12.dp)
                    Row(
                        Modifier
                            .clip(chip)
                            .background(color.copy(alpha = if (full) 0.06f else 0.16f))
                            .clickable(enabled = !full) { SettingsStore.set(VaultSettings.HomeButtons, buttons + k) }
                            .semantics { contentDescription = "Add $label" }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LauncherIcon(homeButtonIcon(k, false), contentDescription = null, tint = ink(color).copy(alpha = if (full) 0.4f else 1f), size = 18.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface.copy(alpha = if (full) 0.45f else 1f))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Names", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            MiniSegments(listOf("on" to "On", "off" to "Off"), if (names) "on" else "off", accent) {
                SettingsStore.set(VaultSettings.HomeNames, it == "on")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bar", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            MiniSegments(
                listOf("wide" to "Wide", "left" to "Left", "right" to "Right"),
                when (place) {
                    BarPlace.LEFT -> "left"
                    BarPlace.RIGHT -> "right"
                    BarPlace.WIDE -> "wide"
                },
                accent,
            ) { SettingsStore.set(VaultSettings.HomePlace, it) }
        }
        Button(onClick = onDone, modifier = Modifier.align(Alignment.End)) { Text("Done") }
    }
}

// ---- the cards ----

/** The Vault's state; while there is none, how to make it (Android's setup, or the shell when that failed). */
@Composable
private fun VaultCard(
    host: Host,
    s: HomeState,
    enabled: Boolean,
    createFailed: String?,
    pauseHere: Boolean,
    lockHere: Boolean,
    onTap: (String) -> Unit,
    onCreateFailed: (String?) -> Unit,
    onBusy: (String?) -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    when {
        s.vault == null -> InfoCard(
            "Not created yet",
            listOf(
                "The Vault is Android's work profile: a separate space for apps and files that your normal apps cannot see. Liquid Vault owns it.",
                createFailed?.let { "Android's setup did not make it: $it" } ?: "",
            ),
        ) {
            Button(enabled = enabled, onClick = {
                scope.launch {
                    onBusy("Android's setup is open…")
                    val r = Runner.run("V1", host)
                    onBusy(null)
                    onCreateFailed(if (r.status == CheckStatus.PASS) null else r.summary)
                    onChanged()
                }
            }) { Text("Create the Vault") }
            if (createFailed != null && Shell.unavailableReason() == null) {
                OutlinedButton(enabled = enabled, onClick = {
                    scope.launch {
                        onBusy("Creating the Vault with the shell…")
                        val r = Runner.run("V2", host)
                        onBusy(null)
                        context.say(Outcome(r.status == CheckStatus.PASS, r.summary))
                        onChanged()
                    }
                }) { Text("Use the shell") }
            }
        }
        !s.ours -> InfoCard(
            "Another app's work profile",
            listOf("This phone has a work profile that Liquid Vault does not own. Remove it in Android's settings (Accounts › Work profile) before making the Vault."),
        )
        else -> {
            val lines = mutableListOf<String>()
            lines += when (s.paused) {
                true -> "Paused: its apps are stopped and hidden until you resume it."
                false -> "Running${s.vaultApps?.let { " · $it apps" } ?: ""}."
                null -> "State unknown."
            }
            if (s.paused == false) lines += when (s.lock?.separate) {
                true -> "It has a lock of its own${if (s.lock.locked) " and is locked now" else " and is open now"}."
                false -> "It has no lock of its own (your phone's lock opens it): The Vault's lock, below, sets one."
                null -> ""
            }
            if (!s.canPause) lines += "To pause it, run once on your PC: adb shell pm grant ${context.packageName} android.permission.MODIFY_QUIET_MODE"
            if (!s.channel) lines += "Liquid Vault cannot talk to its copy in the Vault yet: open Diagnostics › L0."
            InfoCard(if (s.paused == true) "The Vault is paused" else "The Vault is running", lines) {
                if (pauseHere && s.canPause && s.paused != null) {
                    FilledTonalButton(enabled = enabled, onClick = { onTap("pause") }) { Text(if (s.paused == true) "Resume" else "Pause") }
                }
                if (lockHere && s.paused == false && s.lock?.separate == true) {
                    OutlinedButton(enabled = enabled, onClick = { onTap("lock") }) { Text("Lock now") }
                }
            }
        }
    }
}

@Composable
private fun ShellCard(context: Context, s: HomeState, waiting: Int, enabled: Boolean, onApply: () -> Unit) {
    val lines = mutableListOf<String>()
    val reason = Shell.unavailableReason()
    lines += when {
        !Shell.alive -> "Not running. Personal-side actions wait until you start Shevery; everything in the Vault works without it."
        !Shell.permitted() -> "Running, but it has not allowed Liquid Vault yet."
        else -> "Connected through ${Shell.state.value.door?.label ?: "Shevery"}."
    }
    s.vaultState?.let {
        lines += if (it.shellBlocked) "In the Vault: Android keeps the shell out (\"no debugging features\"), so copying uses Android's installer." else "In the Vault: the shell may act (apps are copied silently)."
    }
    s.wirelessDebugging?.let { lines += "Wireless debugging: ${if (it) "on" else "off"}." }
    if (waiting > 0) lines += "$waiting action${if (waiting == 1) "" else "s"} wait for the shell (below)."
    InfoCard("Shell", lines) {
        OutlinedButton(onClick = {
            val launch = context.packageManager.getLaunchIntentForPackage("com.hamondev.shevery")
            if (launch != null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else context.say(Outcome(false, "Shevery is not installed"))
        }) { Text("Open Shevery") }
        if (Shell.alive && !Shell.permitted()) TextButton(onClick = { Shell.requestPermission() }) { Text("Allow") }
        if (waiting > 0 && reason == null) FilledTonalButton(enabled = enabled, onClick = onApply) { Text("Apply now") }
    }
}
