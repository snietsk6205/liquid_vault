package dev.liquid.vault.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.Twin
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.KitScaffold
import dev.liquid.vault.core.designsystem.KitScreenInfo
import dev.liquid.vault.core.designsystem.KitSection
import dev.liquid.vault.core.designsystem.KitTile
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LocalKitScreen
import dev.liquid.vault.core.designsystem.kitLoneCard
import dev.liquid.vault.core.designsystem.kitStaggerIn
import dev.liquid.vault.files.TransferService
import dev.liquid.vault.files.Transfers
import dev.liquid.vault.files.TwinStore

/** Your twin folders (0.7.0, D92): each with its way and how it went last, and one button that brings all up to date. */
@Composable
fun TwinsScreen(tick: Int, onFiles: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    remember { TwinStore.load(context) }
    val twins by TwinStore.twins.collectAsState()
    val progress by Transfers.progress.collectAsState()
    val paused = remember(tick) { VaultPower.paused() == true }
    val running = progress?.finished == false
    fun start(list: List<Twin>) {
        Haptics.confirm(view)
        list.forEach { TransferService.start(context, it) }
    }
    CompositionLocalProvider(LocalKitScreen provides KitScreenInfo(accent = vaultColor(), icon = LauncherIcons.Layers)) {
        KitScaffold(title = "Twin folders", onBack = onBack) {
            Note("Two folders you keep alike: what is new or newer in the first is brought to the second. One way, only when you ask, and nothing is ever deleted: a file that gets a newer version stays beside it as \"name (before today)\".")
            progress?.let { TransferCard(it) }
            if (paused && twins.any { it.touchesVault }) Note("The Vault is paused: resume it on Home first.")
            if (twins.size > 1) {
                Button(enabled = !running && !paused, onClick = { start(twins) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) { Text("Bring all ${twins.size} up to date") }
            }
            twins.forEachIndexed { i, twin ->
                Column(Modifier.kitStaggerIn(i).fillMaxWidth().kitLoneCard().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KitTile(LauncherIcons.Folder, if (twin.from == FileSide.VAULT) vaultColor() else personalColor())
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(twin.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                            Text(twin.route, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (twin.lastAt == 0L) "Not brought up to date yet" else "${if (System.currentTimeMillis() - twin.lastAt < 60_000) "Just now" else DateUtils.getRelativeTimeSpanString(twin.lastAt)}: ${twin.lastWords}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (twin.lastOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    Row(Modifier.align(Alignment.End)) {
                        TextButton(enabled = !running, onClick = { TwinStore.remove(context, twin.id) }) { Text("Take off") }
                        Spacer(Modifier.width(4.dp))
                        FilledTonalButton(enabled = !running && !(paused && twin.touchesVault), onClick = { start(listOf(twin)) }) { Text("Bring up to date") }
                    }
                }
            }
            if (twins.isEmpty()) {
                KitSection("None yet")
                Note("In Files, hold a folder and choose Keep a twin…, then the place its twin should be in.")
                Button(onClick = onFiles, modifier = Modifier.padding(horizontal = 32.dp)) { Text("Open Files") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private val Twin.touchesVault: Boolean get() = from == FileSide.VAULT || to == FileSide.VAULT
