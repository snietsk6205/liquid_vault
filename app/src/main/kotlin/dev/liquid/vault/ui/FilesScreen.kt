package dev.liquid.vault.ui

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.settings.observe
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.common.FileOrder
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.RawPaths
import dev.liquid.vault.core.common.StoragePaths
import dev.liquid.vault.core.common.TransferRules
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.core.designsystem.KitScaffold
import dev.liquid.vault.core.designsystem.KitScreenInfo
import dev.liquid.vault.core.designsystem.KitSegments
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LocalKitScreen
import dev.liquid.vault.core.designsystem.kitLoneCard
import dev.liquid.vault.diag.Host
import dev.liquid.vault.files.FileSources
import dev.liquid.vault.files.LockedGate
import dev.liquid.vault.files.RawSource
import dev.liquid.vault.files.Shares
import dev.liquid.vault.files.TransferJob
import dev.liquid.vault.files.TransferService
import dev.liquid.vault.files.Transfers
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
    item.mime.startsWith("video/") -> LauncherIcons.Camera
    item.mime.startsWith("audio/") -> LauncherIcons.Music
    else -> LauncherIcons.Pages
}

/** Copy to or move to: what is being sent, from where. */
private data class SendRequest(val from: FileSide, val items: List<FileItem>, val move: Boolean)

/**
 * Phase 3's file manager (D64, lean, Liquid Vault's own code): your personal files, the Vault's, the Locked folder
 * (after Android's own check) and raw paths through the shell. Tap a folder to open it, a file for what you can do
 * with it; a long press selects several. Copying and moving run in the background with a notification.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(host: Host, tick: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var side by rememberSaveable { mutableStateOf(FileSide.PERSONAL) }
    val paths = remember { mutableStateMapOf<FileSide, String>().apply { FileSide.entries.forEach { put(it, topOf(it)) } } }
    val path = paths[side] ?: topOf(side)
    var refresh by remember { mutableIntStateOf(0) }
    val selected = remember { mutableStateListOf<FileItem>() }
    var sheet by remember { mutableStateOf<FileItem?>(null) }
    var renaming by remember { mutableStateOf<FileItem?>(null) }
    var makingFolder by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<List<FileItem>?>(null) }
    var sending by remember { mutableStateOf<SendRequest?>(null) }
    val lockedOpen by LockedGate.open.collectAsState()
    val progress by Transfers.progress.collectAsState()
    val shellOk = remember(tick, refresh) { Shell.unavailableReason() == null }
    val personalAllFiles = remember(tick, refresh) { Environment.isExternalStorageManager() }
    val vaultPaused = remember(tick, refresh) { VaultPower.paused() == true }
    val sort = observe(VaultSettings.Sort)
    val showHidden = observe(VaultSettings.ShowHidden)
    val lockAfter = observe(VaultSettings.LockAfter)

    val blocked: String? = when (side) {
        FileSide.PERSONAL -> if (personalAllFiles) null else "needs-all-files"
        FileSide.VAULT -> "The Vault is paused: resume it on Home to see its files.".takeIf { vaultPaused }
        FileSide.LOCKED -> "locked".takeIf { !lockedOpen }
        FileSide.RAW -> "Raw paths go through the shell: start Shevery, then come back.".takeIf { !shellOk }
    }
    val listing by produceState<Result<List<FileItem>>?>(null, side, path, refresh, blocked, progress?.finished) {
        value = null
        if (blocked == null) value = withContext(Dispatchers.IO) { runCatching { FileSources.of(side).list(path) } }
    }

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

    BackHandler(enabled = selected.isNotEmpty() || path != topOf(side)) {
        if (selected.isNotEmpty()) selected.clear() else go(parentOf(side, path))
    }

    CompositionLocalProvider(LocalKitScreen provides KitScreenInfo(accent = if (side == FileSide.VAULT) vaultColor() else personalColor(), icon = LauncherIcons.Folder)) {
        KitScaffold(title = "Files", onBack = onBack, scroll = false) {
            KitSegments(labels = FileSide.entries.map { it.label }, selected = FileSide.entries.indexOf(side)) {
                selected.clear()
                side = FileSide.entries[it]
            }
            progress?.let { p -> TransferCard(p) }
            PathBar(side, path) { go(it) }
            when (blocked) {
                null -> {}
                "needs-all-files" -> PersonalAllFilesCard(context) { refresh++ }
                "locked" -> InfoCard(
                    title = "The Locked folder",
                    lines = listOf(
                        "Only Liquid Vault sees what is in it: no other app, not even one with All files access, unless you give it access in Access rules.",
                        LockedGate.cannotCheck(context)?.let { "To open it: $it." } ?: ("It opens after your fingerprint, face or phone PIN, and locks again " + when (lockAfter) {
                            "1m" -> "a minute after you leave Liquid Vault."
                            "5m" -> "five minutes after you leave Liquid Vault."
                            else -> "when you leave Liquid Vault."
                        } + " (Settings › Files)"),
                    ),
                ) {
                    Button(onClick = { LockedGate.unlock(host.activity) { if (!it.ok) context.say(it) } }) { Text("Unlock") }
                }
                else -> Note(blocked)
            }
            if (blocked == null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selected.isEmpty()) {
                        OutlinedButton(onClick = { makingFolder = true }) { Text("New folder") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { refresh++ }) { Text("Refresh") }
                    } else {
                        Text("${selected.size} selected", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { selected.clear() }) { Text("Done") }
                    }
                }
                val result = listing
                val shown = remember(result, sort, showHidden) { FileOrder.apply(result?.getOrNull().orEmpty(), sort, showHidden) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        result == null -> item { Note("Reading…") }
                        result.isFailure -> item { Note(result.exceptionOrNull()?.message ?: "could not read this folder") }
                        result.getOrThrow().isEmpty() -> item { Note("Nothing here.") }
                        shown.isEmpty() -> item { Note("Only hidden files here (their names start with a dot): Settings › Files › Show hidden files.") }
                    }
                    items(shown, key = { it.path }) { item ->
                        val isSelected = selected.any { it.path == item.path }
                        FileRow(
                            item = item,
                            selected = isSelected,
                            onClick = {
                                when {
                                    selected.isNotEmpty() -> if (isSelected) selected.removeAll { it.path == item.path } else selected.add(item)
                                    item.isDir -> go(item.path)
                                    else -> sheet = item
                                }
                            },
                            onLongClick = { if (isSelected) selected.removeAll { it.path == item.path } else selected.add(item) },
                        )
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
                // What you do with a selection, in glass under your thumb (D74).
                if (selected.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .floatingGlass(RoundedCornerShape(28.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = { sending = SendRequest(side, selected.toList(), move = false) }) { Text("Copy to…") }
                        Button(onClick = { sending = SendRequest(side, selected.toList(), move = true) }) { Text("Move to…") }
                        if (selected.size == 1) OutlinedButton(onClick = { renaming = selected.first(); selected.clear() }) { Text("Rename") }
                        OutlinedButton(onClick = { context.say(Shares.share(host.activity, side, selected.toList())) }) { Text("Share") }
                        OutlinedButton(onClick = { deleting = selected.toList() }) { Text("Delete") }
                    }
                }
            }
        }
    }

    sheet?.let { item ->
        FileSheet(
            side = side,
            item = item,
            onDismiss = { sheet = null },
            onOpen = { sheet = null; context.say(Shares.openWith(host.activity, side, item)) },
            onShare = { sheet = null; context.say(Shares.share(host.activity, side, listOf(item))) },
            onCopy = { sheet = null; sending = SendRequest(side, listOf(item), move = false) },
            onMove = { sheet = null; sending = SendRequest(side, listOf(item), move = true) },
            onRename = { sheet = null; renaming = item },
            onDelete = { sheet = null; deleting = listOf(item) },
        )
    }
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

/** Where you are: the top, then each folder; tap one to go back to it. Raw paths can be typed. */
@Composable
private fun PathBar(side: FileSide, path: String, onGo: (String) -> Unit) {
    if (side == FileSide.RAW) {
        var typed by remember(path) { mutableStateOf(path) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true, modifier = Modifier.weight(1f), label = { Text("Raw path") })
            TextButton(onClick = { RawPaths.clean(typed.trim())?.let(onGo) }) { Text("Go") }
        }
        return
    }
    val parts = if (path.isEmpty()) emptyList() else path.split('/')
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            side.label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onGo("") }.padding(6.dp),
        )
        parts.forEachIndexed { i, name ->
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onGo(parts.take(i + 1).joinToString("/")) }.padding(6.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(item: FileItem, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val date = remember(item.modified) { if (item.modified > 0) SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(item.modified)) else "" }
    Row(
        Modifier
            .fillMaxWidth()
            .kitLoneCard()
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            LauncherIcon(iconFor(item), contentDescription = null, tint = if (item.isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (item.isDir) FontWeight.Medium else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (item.isDir) listOf("Folder", date).filter { it.isNotEmpty() }.joinToString(" · ") else listOf(FileNames.size(item.size), date).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) LauncherIcon(LauncherIcons.CheckCircle, contentDescription = "selected", tint = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileSheet(
    side: FileSide,
    item: FileItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val date = remember(item.modified) { if (item.modified > 0) SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(item.modified)) else "" }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
                Text("${side.label} › ${item.path.replace("/", " › ").removePrefix(" › ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(listOf(FileNames.size(item.size), item.mime, date).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            listOf(
                Triple("Open with…", "In an app you pick; only that app gets this file", onOpen),
                Triple("Share", "Send it with an app you pick", onShare),
                Triple("Copy to…", "Into a folder of any side; nothing is overwritten", onCopy),
                Triple("Move to…", "The original goes once its copy is complete", onMove),
                Triple("Rename", "", onRename),
                Triple("Delete", "For good: you type DELETE first", onDelete),
            ).forEach { (label, explains, run) ->
                Column(Modifier.fillMaxWidth().clickable(onClick = run).padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = if (label == "Delete") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    if (explains.isNotEmpty()) Text(explains, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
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
