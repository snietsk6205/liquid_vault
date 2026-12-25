package dev.liquid.vault.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquid.vault.control.ActionQueueStore
import dev.liquid.vault.control.AppIcons
import dev.liquid.vault.control.AppLaunch
import dev.liquid.vault.control.Cloning
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.PersonalApps
import dev.liquid.vault.control.VaultControl
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.AppLists
import dev.liquid.vault.core.common.AppRecord
import dev.liquid.vault.core.common.AppRow
import dev.liquid.vault.core.common.Place
import dev.liquid.vault.core.common.ShellAction
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.KitScreenInfo
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LocalKitScreen
import dev.liquid.vault.diag.Host
import dev.liquid.vault.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Both sides' apps (Phase 1), under the pills since 0.6.0 (D87): the search in the top pill, the two sides in the bottom
 * pill under your thumb, and a sheet of actions per app. Vault apps are changed by the Vault's owner through the
 * channel; personal apps by the shell (waiting in the queue while it is off).
 */
@Composable
fun AppsScreen(host: Host, start: Place, tick: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var place by rememberSaveable { mutableStateOf(start) }
    var query by rememberSaveable { mutableStateOf("") }
    var local by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<AppRow?>(null) }
    val personal by produceState<List<AppRecord>?>(null, tick, local) { value = withContext(Dispatchers.IO) { PersonalApps.list(context) } }
    val vaultPaused = remember(tick, local) { VaultPower.paused() == true }
    var vaultProblem by remember { mutableStateOf<String?>(null) }
    val vault by produceState<List<AppRecord>?>(null, tick, local) {
        value = if (vaultPaused) emptyList() else VaultControl.apps().also {
            vaultProblem = if (it == null) "The Vault copy did not answer. Open Diagnostics › L0 to check the channel." else null
        } ?: emptyList()
    }
    val rows = remember(place, query, personal, vault) { AppLists.rows(place, personal.orEmpty(), vault.orEmpty(), query) }
    val vaultHue = vaultColor()
    val personalHue = personalColor()
    val accent = if (place == Place.VAULT) vaultHue else personalHue

    // ---- several at once (0.7.0, D98): hold an app, tap the others ----
    val selected = remember { mutableStateListOf<String>() }
    var working by remember { mutableStateOf<String?>(null) }
    val chosenApps = rows.map { it.app }.filter { it.pkg in selected }
    val selecting = selected.isNotEmpty()
    LaunchedEffect(place) { selected.clear() }
    BackHandler(enabled = selecting && working == null) { selected.clear() }

    /** [each] for every chosen app, one after the other; then one line about all of them. */
    fun forAll(doing: String, done: String, each: suspend (AppRecord) -> Outcome) {
        val list = chosenApps
        if (working != null || list.isEmpty()) return
        scope.launch {
            val failed = mutableListOf<String>()
            list.forEachIndexed { i, app ->
                working = "$doing ${i + 1} of ${list.size}: ${app.label}"
                val o = runCatching { each(app) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else Outcome(false, it.message ?: "failed") }
                if (!o.ok) failed += app.label
            }
            working = null
            selected.clear()
            context.say(if (failed.isEmpty()) Outcome(true, "${list.size} $done") else Outcome(false, "Not all: ${failed.joinToString()}"))
            local++
        }
    }
    fun copyAll() {
        val list = chosenApps.filter { app -> vault.orEmpty().none { it.pkg == app.pkg } }
        if (working != null) return
        if (list.isEmpty()) {
            context.say(Outcome(false, "They are in the Vault already"))
            return
        }
        scope.launch {
            val several = Cloning.copySeveral(host.activity, list) { i, app -> working = "Copying ${i + 1} of ${list.size}: ${app.label}" }
            working = null
            selected.clear()
            context.say(several.outcome)
            local++
        }
    }

    Pills(
        if (selecting) PillSpec(
            topKey = "apps-select",
            top = {
                val now = working
                if (now != null) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                    Text(now, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                } else {
                    PillIconButton(LauncherIcons.Close, "Cancel the selection") { selected.clear() }
                    Text("${selected.size} selected", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f).padding(start = 6.dp))
                    TextButton(onClick = { selected.clear(); selected.addAll(rows.map { it.app.pkg }) }) { Text("All") }
                }
            },
            bottomKey = "apps-select-$place",
            bottom = {
                Row(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 6.dp).alpha(if (working == null) 1f else 0.4f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    if (place == Place.PERSONAL) {
                        PillAction(LauncherIcons.Work, "Copy to the Vault") { copyAll() }
                        PillAction(LauncherIcons.Pause, "Freeze") { forAll("Freezing", "frozen, or waiting for the shell") { ActionQueueStore.request(context, ShellAction.FREEZE, it) } }
                        PillAction(LauncherIcons.Play, "Unfreeze") { forAll("Unfreezing", "back, or waiting for the shell") { ActionQueueStore.request(context, ShellAction.UNFREEZE, it) } }
                    } else {
                        PillAction(LauncherIcons.Pause, "Freeze") { forAll("Freezing", "frozen") { VaultControl.appAction("freeze", it.pkg) } }
                        PillAction(LauncherIcons.Play, "Unfreeze") { forAll("Unfreezing", "back") { VaultControl.appAction("unfreeze", it.pkg) } }
                    }
                }
            },
        ) else PillSpec(
            topKey = "apps",
            top = { SearchTop(query, "Search by name", onQuery = { query = it }, onBack = onBack) },
            bottomKey = "apps-sides",
            bottom = {
                PillTabs(
                    listOf(
                        PillTab("vault", LauncherIcons.Work, "Vault", vaultHue, vault?.takeIf { !vaultPaused }?.size?.toString(), "Vault apps"),
                        PillTab("personal", LauncherIcons.Apps, "Personal", personalHue, personal?.size?.toString(), "Personal apps"),
                    ),
                    current = if (place == Place.VAULT) "vault" else "personal",
                ) { place = if (it == "vault") Place.VAULT else Place.PERSONAL }
            },
        ),
    )

    CompositionLocalProvider(LocalKitScreen provides KitScreenInfo(accent = accent, icon = if (place == Place.VAULT) LauncherIcons.Work else LauncherIcons.Apps)) {
        PillSurface {
            val loading = (if (place == Place.VAULT) vault else personal) == null
            LazyColumn(Modifier.fillMaxSize().fadeUnderPills(), contentPadding = pillPadding()) {
                when {
                    place == Place.VAULT && vaultPaused -> item { Note("The Vault is paused: resume it on the Home screen to see and change its apps.") }
                    place == Place.VAULT && vaultProblem != null -> item { Note(vaultProblem ?: "") }
                    loading && place == Place.VAULT -> item { Note("Asking the Vault…") }
                    loading -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    rows.isEmpty() -> item { Note(if (query.isBlank()) "No apps here." else "No app matches \"$query\".") }
                }
                itemsIndexed(rows, key = { _, it -> "${it.app.place}:${it.app.pkg}" }) { i, row ->
                    val pkg = row.app.pkg
                    fun toggle() {
                        if (working == null) if (pkg in selected) selected.remove(pkg) else selected.add(pkg)
                    }
                    AppRowItem(
                        row, i, rows.size,
                        selected = if (selecting) pkg in selected else null,
                        accent = accent,
                        onHold = {
                            Haptics.confirm(view)
                            toggle()
                        },
                    ) { if (selecting) toggle() else chosen = row }
                }
            }
        }
    }

    chosen?.let { row ->
        AppSheet(host.activity, row, onDone = { outcome ->
            chosen = null
            outcome?.let { context.say(it) }
            local++
        })
    }
}

@Composable
internal fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp))
}

@Composable
internal fun AppIcon(app: AppRecord, size: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val icon by produceState<ImageBitmap?>(null, app.pkg, app.place) { value = AppIcons.get(context, app, px) }
    Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(size)) }
            ?: Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest))
    }
}

/** [selected]: null while nothing is being chosen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRowItem(row: AppRow, index: Int, count: Int, selected: Boolean?, accent: Color, onHold: () -> Unit, onClick: () -> Unit) {
    val dim = row.app.frozen || row.app.suspended
    Row(
        Modifier
            .groupRow(index, count)
            .background(if (selected == true) accent.copy(alpha = 0.2f) else Color.Transparent)
            .combinedClickable(onLongClick = onHold, onLongClickLabel = "Select", hapticFeedbackEnabled = false, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.alpha(if (dim) 0.45f else 1f)) { AppIcon(row.app, 40.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(row.app.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.status.isNotEmpty()) Text(row.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected != null) {
            Spacer(Modifier.width(8.dp))
            LauncherIcon(
                if (selected) LauncherIcons.CheckCircle else LauncherIcons.CircleOutline,
                contentDescription = if (selected) "selected" else "not selected",
                tint = if (selected) ink(accent) else MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** One action of the sheet: its words, what it explains, and what it does (null outcome: nothing to say). */
private data class SheetAction(val label: String, val explains: String, val danger: Boolean = false, val run: suspend () -> Outcome?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSheet(activity: Activity, row: AppRow, onDone: (Outcome?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = row.app
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val shellNow = Shell.unavailableReason() == null
    val actions = buildList {
        if (app.place == Place.VAULT) {
            if (!app.frozen && !app.suspended) add(SheetAction("Open", "Start it in the Vault") { AppLaunch.open(context, app) })
            add(
                if (app.frozen) SheetAction("Unfreeze", "Bring it back to the Vault's apps") { VaultControl.appAction("unfreeze", app.pkg) }
                else SheetAction("Freeze", "Gone from the Vault's apps and cannot run; its data stays") { VaultControl.appAction("freeze", app.pkg) },
            )
            add(
                if (app.suspended) SheetAction("Unsuspend", "It opens again") { VaultControl.appAction("unsuspend", app.pkg) }
                else SheetAction("Suspend", "Its icon stays, grey; it cannot open; its data stays") { VaultControl.appAction("suspend", app.pkg) },
            )
            if (!app.frozen) add(SheetAction("App info", "Android's page for it in the Vault (permissions, storage)") { AppLaunch.info(context, app).takeIf { !it.ok } })
            add(SheetAction("Remove from the Vault", "The app and its Vault data go; your personal copy stays", danger = true) { confirmRemove = true; null })
        } else {
            if (row.onOtherSide) add(SheetAction("Open its Vault copy", "Start the copy that is in the Vault") { AppLaunch.open(context, app.copy(place = Place.VAULT)) })
            else add(SheetAction("Copy into the Vault", if (shellNow) "Copied silently by the shell" else if (app.system) "Built into the phone: switched on in the Vault" else "Android asks you to confirm") { Cloning.copyIntoVault(activity, app) })
            val via = if (shellNow) "" else " (waits for the shell)"
            add(
                if (app.frozen) SheetAction("Unfreeze", "Back in your apps$via") { ActionQueueStore.request(context, ShellAction.UNFREEZE, app) }
                else SheetAction("Freeze", "Gone from your apps and cannot run; its data stays$via") { ActionQueueStore.request(context, ShellAction.FREEZE, app) },
            )
            add(
                if (app.suspended) SheetAction("Unsuspend", "It opens again$via") { ActionQueueStore.request(context, ShellAction.UNSUSPEND, app) }
                else SheetAction("Suspend", "Its icon stays, grey; it cannot open$via") { ActionQueueStore.request(context, ShellAction.SUSPEND, app) },
            )
        }
    }

    ModalBottomSheet(onDismissRequest = { onDone(null) }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, 48.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(app.label, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
                    Text(app.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (row.status.isNotEmpty()) Text(row.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (busy) Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            actions.forEach { a ->
                Column(
                    Modifier.fillMaxWidth().clickable(enabled = !busy) {
                        scope.launch {
                            busy = true
                            val outcome = runCatching { a.run() }.getOrElse { Outcome(false, it.message ?: "failed") }
                            busy = false
                            if (!confirmRemove) onDone(outcome)
                        }
                    }.padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text(a.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = if (a.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    Text(a.explains, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (confirmRemove) {
        TypedConfirm(
            title = "Remove ${app.label} from the Vault?",
            text = "The app and everything it keeps in the Vault are deleted. Your personal copy of it (if any) stays.",
            phrase = "REMOVE",
            confirmLabel = "Remove",
            onDismiss = { confirmRemove = false },
        ) {
            confirmRemove = false
            scope.launch {
                busy = true
                val outcome = Cloning.removeFromVault(activity, app)
                busy = false
                onDone(outcome)
            }
        }
    }
}
