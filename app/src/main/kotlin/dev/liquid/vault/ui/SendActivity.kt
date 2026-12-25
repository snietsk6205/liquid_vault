package dev.liquid.vault.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.liquid.vault.Env
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.Place
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.KitTile
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LauncherTheme
import dev.liquid.vault.files.Incoming
import dev.liquid.vault.files.SendPlace
import dev.liquid.vault.profilesHaveVault
import dev.liquid.vault.settings.observe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Share › Liquid Vault, from any app (0.7.0, D93): a small sheet with the folders you sent to last; one tap copies the
 * files there. The Locked folder is in it too: files go in without opening it. Exported, so it trusts nothing it is
 * given: only content links of other apps, and nothing happens before you choose a place.
 */
class SendActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Env.init(this)
        val uris = links(intent)
        if (uris.isEmpty()) {
            say(Outcome(false, "Liquid Vault takes files: this has none"))
            finish()
            return
        }
        setContent {
            val dark = when (observe(VaultSettings.Theme)) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            LauncherTheme(dark = dark) { SendSheet(uris, onClose = ::finish) }
        }
    }

    @Suppress("DEPRECATION")
    private fun links(intent: Intent): List<Uri> = runCatching {
        when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
    }.getOrDefault(emptyList())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendSheet(uris: List<Uri>, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val hasVault = remember { profilesHaveVault() }
    val paused = remember(tick) { VaultPower.paused() == true }
    var resuming by remember { mutableStateOf(false) }
    var going by remember { mutableStateOf<SendPlace?>(null) }
    var files by remember { mutableIntStateOf(0) }
    var bytes by remember { mutableLongStateOf(0L) }
    var ended by remember { mutableStateOf<Outcome?>(null) }
    var choosing by remember { mutableStateOf(false) }
    val places = remember {
        val usual = listOf("Download", "Documents", "Pictures").map { SendPlace(FileSide.VAULT, it) }
        val recent = Incoming.recent(context)
        (recent + usual.filter { it !in recent }).take(4)
    }

    fun send(place: SendPlace) {
        if (going != null) return
        Haptics.confirm(view)
        going = place
        scope.launch {
            val o = runCatching { Incoming.copy(context, place.side, place.dir, uris) { f, b -> files = f; bytes = b } }
                .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else Outcome(false, it.asEvidence()) }
            if (o.ok) Incoming.remember(context, place)
            ended = o
        }
    }
    LaunchedEffect(ended) {
        if (ended?.ok == true) {
            Haptics.confirm(view)
            delay(1_100)
            onClose()
        }
    }

    // Closing the sheet closes the activity, and with it a copy still going: its half file is removed.
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            val what = if (uris.size == 1) "this file" else "${uris.size} files"
            val place = going
            val end = ended
            Text(
                when {
                    end?.ok == true -> "In ${place?.label}"
                    end != null -> "Not all there"
                    place != null -> "Copying to ${place.label}"
                    else -> "Copy $what to"
                },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            when {
                end != null -> {
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (end.ok) {
                            LauncherIcon(LauncherIcons.CheckCircle, contentDescription = null, tint = ink(vaultColor()), size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("${if (uris.size == 1) "Copied" else "All ${uris.size} copied"} (${FileNames.size(bytes)}). The original${if (uris.size == 1) " stays" else "s stay"} where ${if (uris.size == 1) "it was" else "they were"}.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text(end.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (!end.ok) Button(onClick = onClose, modifier = Modifier.align(Alignment.End).padding(horizontal = 24.dp)) { Text("Close") }
                }
                place != null -> Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Text("$files of ${uris.size} · ${FileNames.size(bytes)}", style = MaterialTheme.typography.bodyMedium)
                    if (uris.size == 1) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    else LinearProgressIndicator(progress = { files.toFloat() / uris.size }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                else -> {
                    if (hasVault && !paused) {
                        places.forEach { p -> PlaceRow(p.dir.replace("/", " › ").ifEmpty { "The Vault's top" }, "In the Vault", LauncherIcons.Folder, vaultColor()) { send(p) } }
                        PlaceRow("Another folder…", "Choose one in the Vault", LauncherIcons.Work, vaultColor()) { choosing = true }
                    } else if (hasVault) {
                        PlaceRow(if (resuming) "Resuming the Vault…" else "The Vault is paused", if (resuming) "A few seconds" else "Tap to resume it, then choose a folder", LauncherIcons.Play, vaultColor()) {
                            if (!resuming) scope.launch {
                                resuming = true
                                val o = VaultPower.setPaused(context, false)
                                resuming = false
                                if (!o.ok) context.say(o)
                                tick++
                            }
                        }
                    }
                    PlaceRow("The Locked folder", "Goes in without opening it", LauncherIcons.Lock, Color(0xFFFFB74D)) { send(SendPlace(FileSide.LOCKED, "")) }
                }
            }
        }
    }
    if (choosing) {
        FolderChooser(title = "A folder in the Vault", filesOn = Place.VAULT, onDismiss = { choosing = false }) { dir ->
            choosing = false
            send(SendPlace(FileSide.VAULT, dir))
        }
    }
}

@Composable
private fun PlaceRow(title: String, words: String, icon: Int, hue: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        KitTile(icon, hue)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
            Text(words, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
