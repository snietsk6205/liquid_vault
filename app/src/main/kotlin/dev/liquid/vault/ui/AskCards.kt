package dev.liquid.vault.ui

import android.Manifest
import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquid.vault.core.common.AccessAsk
import dev.liquid.vault.core.common.AccessAsks
import dev.liquid.vault.core.common.AccessRules
import dev.liquid.vault.core.common.AppRecord
import dev.liquid.vault.core.common.Place
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.designsystem.kitLoneCard
import dev.liquid.vault.rules.Asks
import dev.liquid.vault.rules.RulesStore
import dev.liquid.vault.settings.observe
import kotlinx.coroutines.launch

/** The refused apps still waiting for your answer, newest first (those a rule allows by now are gone by themselves). */
@Composable
internal fun openAsks(): List<AccessAsk> {
    val context = LocalContext.current
    remember { Asks.load(context); RulesStore.load(context) }
    val asks by Asks.file.collectAsState()
    val rules by RulesStore.file.collectAsState()
    return remember(asks, rules) { AccessAsks.open(asks, rules.rules) }
}

/** One refused app, with what it wanted and your answers. [onRule] opens its rule, for what one tap cannot allow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AskCard(ask: AccessAsk, onRule: (AppRecord) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var busy by remember(ask.key) { mutableStateOf(false) }
    val rules by RulesStore.file.collectAsState()
    val rule = AccessRules.ruleFor(rules.rules, ask.pkg, ask.place)
    val app = AppRecord(ask.pkg, ask.label, ask.place)
    fun allow(write: Boolean) {
        scope.launch {
            busy = true
            context.say(Asks.allow(context, ask, write))
            busy = false
        }
    }
    Column(Modifier.fillMaxWidth().kitLoneCard().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, 40.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(ask.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${if (ask.place == Place.VAULT) "In the Vault: it" else "It"} ${AccessAsks.words(ask)}${if (ask.times > 1) ", ${ask.times} times" else ""}. Your rules refused it.",
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                )
            }
        }
        AccessAsks.widens(rule, ask)?.takeIf { ask.quick }?.let {
            Text("Changes: $it", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            if (ask.quick) {
                if (ask.write) {
                    Button(enabled = !busy, onClick = { allow(true) }) { Text("Allow changes") }
                } else {
                    Button(enabled = !busy, onClick = { allow(false) }) { Text("Allow reading") }
                    if (rule?.write != true) OutlinedButton(enabled = !busy, onClick = { allow(true) }) { Text("And changes") }
                }
            } else {
                Button(onClick = { onRule(app) }) { Text("Its rule") }
            }
            TextButton(onClick = { Asks.forget(context, ask) }) { Text("Not now") }
            TextButton(onClick = { Asks.quiet(context, ask) }) { Text("Never") }
        }
    }
}

/** Under the questions, once: notifications are wanted (Settings) but Android has not been asked for them. */
@Composable
internal fun AskNotifyRow(activity: Activity, tick: Int) {
    val on = observe(VaultSettings.AskRefused)
    val may = remember(tick) { Asks.mayNotify(activity) }
    if (!on || may) return
    TextButton(onClick = { activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7302) }, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text("Tell me with a notification, too")
    }
}
