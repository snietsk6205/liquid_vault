package dev.liquid.vault.ui

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileOrder
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.RawPaths
import dev.liquid.vault.core.common.StoragePaths
import dev.liquid.vault.core.common.TransferRules
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.KitScreenInfo
import dev.liquid.vault.core.designsystem.KitSegments
import dev.liquid.vault.core.designsystem.KitTile
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LocalKitScreen
import dev.liquid.vault.core.designsystem.kitCardColor
import dev.liquid.vault.core.designsystem.kitLoneCard
import dev.liquid.vault.core.designsystem.squishOn
import dev.liquid.vault.diag.Host
import dev.liquid.vault.files.FileSources
import dev.liquid.vault.files.LockedGate
import dev.liquid.vault.files.RawSource
import dev.liquid.vault.files.Shares
import dev.liquid.vault.files.TransferJob
import dev.liquid.vault.files.TransferService
import dev.liquid.vault.files.Transfers
import dev.liquid.vault.settings.SettingsStore
import dev.liquid.vault.settings.observe
import dev.liquid.vault.shell.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun topOf(side: FileSide): String = if (side == FileSide.RAW) RawSource.DEFAULT_TOP else ""

private fun parentOf(side: FileSide, path: String): String = if (side == FileSide.RAW) RawPaths.parent(path) else StoragePaths.parent(path)

private fun iconFor(item: FileItem): Int = when {
    item.isDir -> LauncherIcons.Folder
    item.mime.startsWith("image/") -> LauncherIcons.Image
    item.mime.startsWith("video/") -> LauncherIcons.Movie
    item.mime.startsWith("audio/") -> LauncherIcons.Music
    else -> LauncherIcons.Description
}

/** The places' hues (the mockup's): yours blue, the Vault purple, the Locked folder amber, Raw teal. */
private val LockedAmber = Color(0xFFFFB74D)
private val RawTeal = Color(0xFF80CBC4)

@Composable
private fun sideColor(side: FileSide): Color = when (side) {
    FileSide.PERSONAL -> personalColor()
    FileSide.VAULT -> vaultColor()
    FileSide.LOCKED -> LockedAmber
    FileSide.RAW -> RawTeal
}

private fun sideIcon(side: FileSide): Int = when (side) {
    FileSide.PERSONAL -> LauncherIcons.Person
    FileSide.VAULT -> LauncherIcons.Work
    FileSide.LOCKED -> LauncherIcons.Lock
    FileSide.RAW -> LauncherIcons.Terminal
}

/** The folders that lead to [path], top first, as (name, path): what the path in the top pill opens. */
private fun crumbs(side: FileSide, path: String): List<Pair<String, String>> {
    if (side == FileSide.RAW) {
        val parts = path.split('/').filter { it.isNotEmpty() }
        return listOf("/" to "/") + parts.mapIndexed { i, name -> name to "/" + parts.take(i + 1).joinToString("/") }
    }
    val parts = if (path.isEmpty()) emptyList() else path.split('/')
    return listOf(side.label to "") + parts.mapIndexed { i, name -> name to parts.take(i + 1).joinToString("/") }
}

/** Copy to or move to: what is being sent, from where. */
private data class SendRequest(val from: FileSide, val items: List<FileItem>, val move: Boolean)

/** A folder's listing, with the place and folder it is of (so a refresh keeps the rows while it reads). */
private data class Listing(val key: String, val result: Result<List<FileItem>>)

/** A menu open where you pressed: on a row (lifted) or on a pill's button. */
private sealed interface FilesMenu {
    val anchor: Rect
    data class OnRow(val item: FileItem, override val anchor: Rect, val touchX: Float, val shape: Shape) : FilesMenu
    data class More(override val anchor: Rect) : FilesMenu
    data class New(override val anchor: Rect) : FilesMenu
    data class Path(override val anchor: Rect) : FilesMenu
}

/**
 * The file manager (Phase 3, D64), under the pills since 0.6.0 (D85, Med's redesign): a small pill at the top says
 * where you are (tap the path for the folders above, ⋯ for the order and the rest), the bottom pill holds the four
 * places as icons with the current one named, and + makes a folder or imports files. Tap a folder to open it, a file
 * to open it in its app; hold either and its menu opens right there, the row lifted over the rest. "Select" turns the
 * bottom pill into what you can do with the selection. Pull down to read the folder again.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(host: Host, tick: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var side by rememberSaveable { mutableStateOf(FileSide.PERSONAL) }
    val paths = remember { mutableStateMapOf<FileSide, String>().apply { FileSide.entries.forEach { put(it, topOf(it)) } } }
    val path = paths[side] ?: topOf(side)
    var refresh by remember { mutableIntStateOf(0) }
    var pulling by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<FileItem>() }
    var menu by remember { mutableStateOf<FilesMenu?>(null) }
    var options by remember { mutableStateOf<Rect?>(null) }
    var renaming by remember { mutableStateOf<FileItem?>(null) }
    var makingFolder by remember { mutableStateOf(false) }
    var typingPath by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<List<FileItem>?>(null) }
    var sending by remember { mutableStateOf<SendRequest?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val lockedOpen by LockedGate.open.collectAsState()
    val progress by Transfers.progress.collectAsState()
    val shellOk = remember(tick, refresh) { Shell.unavailableReason() == null }
    val personalAllFiles = remember(tick, refresh) { Environment.isExternalStorageManager() }
    val vaultPaused = remember(tick, refresh) { VaultPower.paused() == true }
    val sort = observe(VaultSettings.Sort)
    val showHidden = observe(VaultSettings.ShowHidden)
    val lockAfter = observe(VaultSettings.LockAfter)
    val showCount = observe(VaultSettings.FilesCount)
    val showFree = observe(VaultSettings.FilesFree)
    val accent = sideColor(side)
    val selecting = selected.isNotEmpty()

    val blocked: String? = when (side) {
        FileSide.PERSONAL -> if (personalAllFiles) null else "needs-all-files"
        FileSide.VAULT -> "The Vault is paused: resume it on Home to see its files.".takeIf { vaultPaused }
        FileSide.LOCKED -> "locked".takeIf { !lockedOpen }
        FileSide.RAW -> "Raw paths go through the shell: start Shevery, then come back.".takeIf { !shellOk }
    }
    val where = "${side.name}|$path"
    val listing by produceState<Listing?>(null, side, path, refresh, blocked, progress?.finished) {
        // Another folder: its rows only once read. The same folder again (a refresh): the rows stay while it reads.
        if (value?.key != where) value = null
        if (blocked == null) value = Listing(where, withContext(Dispatchers.IO) { runCatching { FileSources.of(side).list(path) } })
    }
    LaunchedEffect(listing) { pulling = false }
    val result = listing?.result
    val shown = remember(result, sort, showHidden) { FileOrder.apply(result?.getOrNull().orEmpty(), sort, showHidden) }
    val free by produceState<Long?>(null, refresh, progress?.finished) {
        value = withContext(Dispatchers.IO) { runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrNull() }
    }

    // Each folder keeps where you were in it, for when you come back up.
    val scrolls = remember { HashMap<String, Pair<Int, Int>>() }
    val list = remember(where) { scrolls[where].let { LazyListState(it?.first ?: 0, it?.second ?: 0) } }
    DisposableEffect(list) { onDispose { scrolls[where] = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset } }

    fun go(to: String) {
        selected.clear()
        paths[side] = to
    }

    fun act(block: suspend () -> Outcome) {
        scope.launch {
            val outcome = runCatching { withContext(Dispatchers.IO) { block() } }.getOrElse { Outcome(false, it.asEvidence()) }
            context.say(outcome)
            refresh++
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val at = side
            val dir = path
            scope.launch {
                busy = if (uris.size == 1) "Importing a file…" else "Importing ${uris.size} files…"
                val outcome = importInto(context, at, dir, uris)
                busy = null
                context.say(outcome)
                refresh++
            }
        }
    }

    BackHandler(enabled = selecting || path != topOf(side)) {
        if (selecting) selected.clear() else go(parentOf(side, path))
    }

    // ---- the pills ----
    val count = if (blocked == null && result?.isSuccess == true) shown.size else null
    Pills(
        if (selecting) {
            PillSpec(
                topKey = "files-select",
                top = {
                    PillIconButton(LauncherIcons.Close, "Cancel the selection") { selected.clear() }
                    Text(
                        "${selected.size} selected",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                    TextButton(onClick = {
                        val missing = shown.filter { s -> selected.none { it.path == s.path } }
                        selected.addAll(missing)
                    }) { Text("All") }
                },
                bottomKey = "files-select",
                bottom = {
                    SelectionActions(
                        one = selected.size == 1,
                        onCopy = { sending = SendRequest(side, selected.toList(), move = false) },
                        onMove = { sending = SendRequest(side, selected.toList(), move = true) },
                        onShare = { context.say(Shares.share(host.activity, side, selected.toList())) },
                        onRename = {
                            renaming = selected.firstOrNull()
                            selected.clear()
                        },
                        onDelete = { deleting = selected.toList() },
                    )
                },
            )
        } else {
            PillSpec(
                topKey = "files",
                top = {
                    FilesTop(
                        side = side,
                        path = path,
                        accent = accent,
                        busy = busy,
                        count = count.takeIf { showCount },
                        free = free.takeIf { showFree && blocked == null },
                        onBack = { if (path != topOf(side)) go(parentOf(side, path)) else onBack() },
                        onPath = { menu = FilesMenu.Path(it) },
                        onMore = { menu = FilesMenu.More(it) },
                        onHold = { options = it },
                    )
                },
                bottomKey = "files-places",
                bottom = {
                    PlacesPill(side) {
                        if (it != side) {
                            Haptics.tick(view)
                            selected.clear()
                            side = it
                        }
                    }
                },
                bottomCircle = PillCircle(LauncherIcons.Add, "New") { menu = FilesMenu.New(it) },
            )
        },
    )

    // ---- the folder ----
    CompositionLocalProvider(LocalKitScreen provides KitScreenInfo(accent = accent, icon = LauncherIcons.Folder)) {
        PillSurface {
            val density = LocalDensity.current
            val topRoom = with(density) { WindowInsets.statusBars.getTop(this).toDp() } + 6.dp + 44.dp + 6.dp
            val ptr = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = pulling,
                onRefresh = {
                    pulling = true
                    refresh++
                },
                state = ptr,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = ptr,
                        isRefreshing = pulling,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = topRoom),
                    )
                },
            ) {
                LazyColumn(Modifier.fillMaxSize().fadeUnderPills(), state = list, contentPadding = pillPadding()) {
                    progress?.let { p -> item(key = "transfer") { TransferCard(p) } }
                    when (blocked) {
                        null -> {}
                        "needs-all-files" -> item(key = "blocked") { PersonalAllFilesCard(context) { refresh++ } }
                        "locked" -> item(key = "blocked") {
                            LockedCard(
                                why = LockedGate.cannotCheck(context)?.let { "To open it: $it." } ?: ("Your fingerprint, face or phone PIN opens it; it locks again " + when (lockAfter) {
                                    "1m" -> "a minute after you leave Liquid Vault."
                                    "5m" -> "five minutes after you leave Liquid Vault."
                                    else -> "when you leave Liquid Vault."
                                } + " (Settings › Files)"),
                            ) { LockedGate.unlock(host.activity) { if (!it.ok) context.say(it) } }
                        }
                        else -> item(key = "blocked") { Note(blocked) }
                    }
                    if (blocked == null) {
                        when {
                            result == null -> item(key = "note") { Note("Reading…") }
                            result.isFailure -> item(key = "note") { Note(result.exceptionOrNull()?.message ?: "could not read this folder") }
                            result.getOrThrow().isEmpty() -> item(key = "note") { Note("Nothing here. + makes a folder or brings files in.") }
                            shown.isEmpty() -> item(key = "note") { Note("Only hidden files here (their names start with a dot): ⋯ › Show hidden files.") }
                        }
                        itemsIndexed(shown, key = { _, it -> it.path }) { i, item ->
                            val isSelected = selected.any { it.path == item.path }
                            val shape = groupRowShape(i, shown.size)
                            FileRow(
                                item = item,
                                accent = accent,
                                selecting = selecting,
                                selected = isSelected,
                                shape = shape,
                                onClick = {
                                    when {
                                        selecting -> if (isSelected) selected.removeAll { it.path == item.path } else selected.add(item)
                                        item.isDir -> go(item.path)
                                        else -> context.say(Shares.open(host.activity, side, item))
                                    }
                                },
                                onHold = { rect, x ->
                                    Haptics.confirm(view)
                                    menu = FilesMenu.OnRow(item, rect, x, shape)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // ---- menus where you pressed ----
    when (val m = menu) {
        null -> {}
        is FilesMenu.OnRow -> {
            val item = m.item
            val entries = buildList<MenuEntry> {
                if (item.isDir) add(MenuItem("Open", LauncherIcons.Folder) { go(item.path) })
                else add(MenuItem("Open with…", LauncherIcons.OpenInNew) { context.say(Shares.openWith(host.activity, side, item)) })
                if (!item.isDir) add(MenuItem("Share", LauncherIcons.Share) { context.say(Shares.share(host.activity, side, listOf(item))) })
                add(MenuItem("Copy to…", LauncherIcons.Copy) { sending = SendRequest(side, listOf(item), move = false) })
                add(MenuItem("Move to…", LauncherIcons.Move) { sending = SendRequest(side, listOf(item), move = true) })
                add(MenuItem("Rename", LauncherIcons.Edit) { renaming = item })
                add(MenuItem("Select", LauncherIcons.CheckCircle) { if (selected.none { it.path == item.path }) selected.add(item) })
                add(MenuDivider)
                add(MenuItem("Delete", LauncherIcons.Delete, danger = true) { deleting = listOf(item) })
            }
            AnchoredMenu(
                anchor = m.anchor,
                entries = entries,
                onDismiss = { menu = null },
                touchX = m.touchX,
                lifted = {
                    Box(Modifier.fillMaxSize().clip(m.shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        FileRowFace(item, accent, selecting = false, selected = false)
                    }
                },
            )
        }
        is FilesMenu.More -> AnchoredMenu(
            anchor = m.anchor,
            alignEnd = true,
            onDismiss = { menu = null },
            entries = buildList<MenuEntry> {
                add(MenuHeader("Order"))
                VaultSettings.Sort.options.forEach { (value, label) ->
                    add(MenuItem(label, checked = sort == value) { SettingsStore.set(VaultSettings.Sort, value) })
                }
                add(MenuDivider)
                add(MenuItem("Show hidden files", LauncherIcons.Visibility, checked = showHidden) { SettingsStore.set(VaultSettings.ShowHidden, !showHidden) })
                if (blocked == null && shown.isNotEmpty()) add(MenuItem("Select all", LauncherIcons.CheckCircle) { selected.clear(); selected.addAll(shown) })
                if (blocked == null) add(MenuItem("New folder", LauncherIcons.NewFolder) { makingFolder = true })
                add(MenuItem("Read it again", LauncherIcons.Undo) { refresh++ })
            },
        )
        is FilesMenu.New -> AnchoredMenu(
            anchor = m.anchor,
            above = true,
            alignEnd = true,
            onDismiss = { menu = null },
            entries = if (blocked != null) {
                listOf(MenuItem("Open this place first", LauncherIcons.Info) {})
            } else {
                listOf(
                    MenuItem("New folder", LauncherIcons.NewFolder) { makingFolder = true },
                    MenuItem("Import files", LauncherIcons.Download) { importer.launch(arrayOf("*/*")) },
                )
            },
        )
        is FilesMenu.Path -> AnchoredMenu(
            anchor = m.anchor,
            onDismiss = { menu = null },
            entries = buildList<MenuEntry> {
                val trail = crumbs(side, path)
                trail.forEachIndexed { i, (name, to) ->
                    add(MenuItem(name, if (i == 0) sideIcon(side) else LauncherIcons.Folder, checked = to == path) { go(to) })
                }
                if (side == FileSide.RAW) {
                    add(MenuDivider)
                    add(MenuItem("Go to a path…", LauncherIcons.Edit) { typingPath = true })
                }
            },
        )
    }
    options?.let { anchor ->
        PillOptions(anchor = anchor, options = listOf(VaultSettings.FilesCount, VaultSettings.FilesFree), onDismiss = { options = null })
    }

    // ---- dialogs ----
    renaming?.let { item ->
        NameDialog(title = "Rename ${item.name}", initial = item.name, confirm = "Rename", onDismiss = { renaming = null }) { name ->
            renaming = null
            val from = side
            act { FileSources.of(from).rename(item.path, name); Outcome(true, "Renamed to $name") }
        }
    }
    if (makingFolder) {
        NameDialog(title = "New folder", initial = "", confirm = "Create", onDismiss = { makingFolder = false }) { name ->
            makingFolder = false
            val at = side
            val dir = path
            act { FileSources.of(at).mkdir(dir, name); Outcome(true, "Folder $name made") }
        }
    }
    if (typingPath) {
        RawPathDialog(initial = path, onDismiss = { typingPath = false }) {
            typingPath = false
            go(it)
        }
    }
    deleting?.let { items ->
        TypedConfirm(
            title = if (items.size == 1) "Delete ${items[0].name}?" else "Delete ${items.size} items?",
            text = "They are deleted for good from ${side.label}${if (items.any { it.isDir }) ", folders with everything in them" else ""}. Nothing goes to a bin.",
            phrase = "DELETE",
            confirmLabel = "Delete",
            onDismiss = { deleting = null },
        ) {
            deleting = null
            selected.clear()
            val at = side
            act {
                val src = FileSources.of(at)
                items.forEach { src.delete(it.path) }
                Outcome(true, "Deleted ${items.size} item${if (items.size == 1) "" else "s"}")
            }
        }
    }
    sending?.let { request ->
        DestinationChooser(request, host = host, onDismiss = { sending = null }) { toSide, toDir ->
            sending = null
            selected.clear()
            val problem = request.items.firstNotNullOfOrNull { TransferRules.problem(request.from, it.path, it.isDir, toSide, toDir, request.move) }
            if (problem != null) context.say(Outcome(false, problem))
            else TransferService.start(context, TransferJob(request.from, request.items, toSide, toDir, request.move))
        }
    }
}

/**
 * Files' top pill: back (up a folder, or out of Files at the top), the place, where you are (tap it for the folders
 * above), how many items and the free space if you chose them, and ⋯. Hold it to choose what it shows.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.FilesTop(
    side: FileSide,
    path: String,
    accent: Color,
    busy: String?,
    count: Int?,
    free: Long?,
    onBack: () -> Unit,
    onPath: (Rect) -> Unit,
    onMore: (Rect) -> Unit,
    onHold: (Rect) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val at = remember { ScreenRect() }
    PillIconButton(LauncherIcons.ArrowBack, "Back") { onBack() }
    Row(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .onScreen(at)
            .pointerInput(Unit) { detectTapGestures(onTap = { onPath(at.rect) }, onLongPress = { onHold(at.rect) }) }
            .semantics {
                role = Role.Button
                onLongClick("Choose what the top pill shows") { onHold(at.rect); true }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LauncherIcon(sideIcon(side), contentDescription = null, tint = ink(accent), size = 20.dp)
        Spacer(Modifier.width(8.dp))
        if (busy != null) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = accent)
            Spacer(Modifier.width(8.dp))
            Text(busy, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        } else {
            val trail = crumbs(side, path)
            val words = if (side == FileSide.RAW) "Raw › ${trail.last().first}" else trail.takeLast(2).joinToString(" › ") { it.first }
            Text(
                words,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val extra = listOfNotNull(count?.toString(), free?.let { "${FileNames.size(it)} free" }).joinToString(" · ")
            if (extra.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(extra, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
    PillIconButton(LauncherIcons.More, "More") { onMore(it) }
}

/** The four places in the bottom pill, as icons; the one you are in is named (Med: logos, linked to Files). */
@Composable
private fun PlacesPill(side: FileSide, onSide: (FileSide) -> Unit) {
    Row(
        Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileSide.entries.forEach { place ->
            key(place) {
                val on = place == side
                val color = sideColor(place)
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (on) color.copy(alpha = 0.24f) else Color.Transparent)
                        .clickable(interactionSource = interaction, indication = null) { onSide(place) }
                        .squishOn(interaction)
                        .clearAndSetSemantics {
                            contentDescription = place.label
                            role = Role.Tab
                            selected = on
                        }
                        .padding(horizontal = if (on) 14.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LauncherIcon(sideIcon(place), contentDescription = null, tint = ink(color), size = 22.dp)
                    AnimatedVisibility(visible = on, label = "place name") {
                        Row {
                            Spacer(Modifier.width(6.dp))
                            Text(place.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** What you can do with the selection, in the bottom pill. */
@Composable
private fun SelectionActions(one: Boolean, onCopy: () -> Unit, onMove: () -> Unit, onShare: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillAction(LauncherIcons.Copy, "Copy", onClick = onCopy)
        PillAction(LauncherIcons.Move, "Move", onClick = onMove)
        PillAction(LauncherIcons.Share, "Share", onClick = onShare)
        if (one) PillAction(LauncherIcons.Edit, "Rename", onClick = onRename)
        PillAction(LauncherIcons.Delete, "Delete", danger = true, onClick = onDelete)
    }
}

@Composable
private fun PillAction(icon: Int, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val tint = if (danger) scheme.error else scheme.onSurface
    Column(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .squishOn(interaction)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LauncherIcon(icon, contentDescription = null, tint = tint, size = 22.dp)
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(item: FileItem, accent: Color, selecting: Boolean, selected: Boolean, shape: Shape, onClick: () -> Unit, onHold: (Rect, Float) -> Unit) {
    val at = remember { ScreenRect() }
    val press = remember { floatArrayOf(0f) }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Press) press[0] = it.pressPosition.x }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.5.dp)
            .onScreen(at)
            .clip(shape)
            .background(if (selected) lerpTint(kitCardColor(), accent) else kitCardColor())
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onLongClick = { onHold(at.rect, at.rect.left + press[0]) },
                onLongClickLabel = "More",
                hapticFeedbackEnabled = false,
                onClick = onClick,
            ),
    ) { FileRowFace(item, accent, selecting, selected) }
}

private fun lerpTint(card: Color, accent: Color): Color = androidx.compose.ui.graphics.lerp(card, accent.copy(alpha = card.alpha), 0.22f)

@Composable
private fun FileRowFace(item: FileItem, accent: Color, selecting: Boolean, selected: Boolean) {
    val date = remember(item.modified) { if (item.modified > 0) SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(item.modified)) else "" }
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        KitTile(iconFor(item), accent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (item.isDir) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (item.isDir) listOf("Folder", date).filter { it.isNotEmpty() }.joinToString(" · ") else listOf(FileNames.size(item.size), date).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (selecting) {
            Spacer(Modifier.width(8.dp))
            if (selected) {
                LauncherIcon(LauncherIcons.CheckCircle, contentDescription = "selected", tint = ink(accent))
            } else {
                LauncherIcon(LauncherIcons.CircleOutline, contentDescription = "not selected", tint = scheme.outline)
            }
        }
    }
}

/** The Locked folder while it is locked: what it is, and Unlock. */
@Composable
private fun LockedCard(why: String, onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().kitLoneCard().padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitTile(LauncherIcons.Lock, LockedAmber, size = 56.dp)
        Text("The Locked folder is locked", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        Text(
            "Only Liquid Vault sees what is in it: no other app, not even one with All files access, unless you give it access in Access rules.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onUnlock) { Text("Unlock") }
    }
}

/** Brings files from another app (Android's picker) into the folder you are in; a name that is taken gets a free one. */
private suspend fun importInto(context: Context, side: FileSide, dir: String, uris: List<Uri>): Outcome = withContext(Dispatchers.IO) {
    val source = FileSources.of(side)
    var done = 0
    var problem: String? = null
    for (uri in uris) {
        runCatching {
            val asked = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            val name = (asked ?: uri.lastPathSegment ?: "imported").replace('/', '_').replace('\u0000', '_').trim().let {
                if (StoragePaths.validName(it)) it else "imported file"
            }
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val target = source.createFile(dir, name, mime)
            val input = context.contentResolver.openInputStream(uri) ?: error("the other app gave nothing to read")
            input.use { i -> source.openWrite(target).use { o -> i.copyTo(o) } }
            done++
        }.onFailure { problem = it.asEvidence() }
    }
    DebugLog.event("Files", "imported $done of ${uris.size} file${if (uris.size == 1) "" else "s"} into ${side.label}")
    when {
        problem == null -> Outcome(true, if (done == 1) "1 file imported" else "$done files imported")
        done == 0 -> Outcome(false, "Not imported: $problem")
        else -> Outcome(false, "$done of ${uris.size} imported; the rest: $problem")
    }
}

/** Raw: go to a path you type (it is cleaned first: no "..", no doubled slashes). */
@Composable
private fun RawPathDialog(initial: String, onDismiss: () -> Unit, onGo: (String) -> Unit) {
    var typed by remember { mutableStateOf(initial) }
    val clean = RawPaths.clean(typed.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to a path") },
        text = { OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true, isError = clean == null, label = { Text("Raw path") }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(enabled = clean != null, onClick = { clean?.let(onGo) }) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** How the current copy or move is going, with Cancel (or Close once it has finished). */
@Composable
private fun TransferCard(p: dev.liquid.vault.files.TransferProgress) {
    Column(Modifier.fillMaxWidth().kitLoneCard().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(if (p.finished) p.message else p.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = if (p.finished && !p.ok) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (!p.finished) {
            Text("${p.filesDone} of ${p.filesTotal} files · ${FileNames.size(p.bytesDone)}${if (p.current.isNotEmpty()) " · ${p.current}" else ""}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LinearProgressIndicator(
                progress = { if (p.filesTotal > 0) p.filesDone.toFloat() / p.filesTotal else 0f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
        }
        Row {
            Spacer(Modifier.weight(1f))
            if (p.finished) TextButton(onClick = { Transfers.clearFinished() }) { Text("Close") }
            else TextButton(onClick = { Transfers.cancel() }) { Text("Cancel") }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val valid = StoragePaths.validName(name.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, isError = name.isNotEmpty() && !valid, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(enabled = valid, onClick = { onOk(name.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Where to copy or move: a side, then a folder of it ("Copy here" / "Move here"). */
@Composable
private fun DestinationChooser(request: SendRequest, host: Host, onDismiss: () -> Unit, onChoose: (FileSide, String) -> Unit) {
    val context = LocalContext.current
    var toSide by remember { mutableStateOf(if (request.from == FileSide.PERSONAL) FileSide.VAULT else FileSide.PERSONAL) }
    var dir by remember(toSide) { mutableStateOf(topOf(toSide)) }
    val lockedOpen by LockedGate.open.collectAsState()
    val needsUnlock = toSide == FileSide.LOCKED && !lockedOpen
    val listing by produceState<Result<List<String>>?>(null, toSide, dir, needsUnlock) {
        value = null
        if (!needsUnlock) value = withContext(Dispatchers.IO) { runCatching { FileSources.of(toSide).list(dir).filter { it.isDir }.map { it.name } } }
    }
    val sides = FileSide.entries.filter { it != FileSide.RAW || Shell.unavailableReason() == null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${if (request.move) "Move" else "Copy"} ${if (request.items.size == 1) request.items[0].name else "${request.items.size} items"} to") },
        text = {
            Column {
                KitSegments(labels = sides.map { it.label }, selected = sides.indexOf(toSide).coerceAtLeast(0)) { toSide = sides[it] }
                Text(
                    if (dir == topOf(toSide)) "${toSide.label}: top" else "${toSide.label} › ${dir.replace("/", " › ").removePrefix(" › ")}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                if (needsUnlock) {
                    Button(onClick = { LockedGate.unlock(host.activity) { if (!it.ok) context.say(it) } }) { Text("Unlock the Locked folder") }
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        if (dir != topOf(toSide) && dir.isNotEmpty() && dir != "/") item {
                            Text("‹ Up", color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth().clickable { dir = parentOf(toSide, dir) }.padding(vertical = 10.dp))
                        }
                        val result = listing
                        when {
                            result == null -> item { Text("Reading…", modifier = Modifier.padding(vertical = 10.dp)) }
                            result.isFailure -> item { Text(result.exceptionOrNull()?.message ?: "could not read it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 10.dp)) }
                            else -> items(result.getOrThrow()) { name ->
                                Text("$name ›", modifier = Modifier.fillMaxWidth().clickable { dir = if (toSide == FileSide.RAW) RawPaths.child(dir, name) else StoragePaths.child(dir, name) }.padding(vertical = 10.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(enabled = !needsUnlock && listing?.isSuccess == true, onClick = { onChoose(toSide, dir) }) { Text(if (request.move) "Move here" else "Copy here") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
