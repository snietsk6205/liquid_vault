package dev.liquid.vault.rules

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import dev.liquid.vault.Env
import dev.liquid.vault.SideComponents
import dev.liquid.vault.bridge.BridgeAllowlist
import dev.liquid.vault.channel.Channel
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.core.common.AccessAsk
import dev.liquid.vault.core.common.AccessAsks
import dev.liquid.vault.core.common.AccessRules
import dev.liquid.vault.core.common.AsksFile
import dev.liquid.vault.core.common.BridgeAction
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.Place
import dev.liquid.vault.core.common.StoragePaths
import dev.liquid.vault.core.common.VaultJson
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Refused apps, as questions (0.7.0, D91): until now a refusal was a line in the access log, and the app just seemed
 * broken. Each copy's bridge hands its refusals here; the Vault copy passes them to the personal copy, which keeps them
 * (asks.json), shows them on Home and in a notification, and turns your answer into a rule.
 */
object Asks {
    private val _file = MutableStateFlow(AsksFile())
    val file: StateFlow<AsksFile> = _file
    @Volatile private var loaded = false
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "asks").apply { isDaemon = true } }
    private val lastSeen = ConcurrentHashMap<String, Long>()

    /** An app that keeps trying is counted at most this often: a file app asks many times a second. */
    private const val EVERY_MS = 5_000L

    // ---- what the bridges hand over ----

    /** Called on the refused app's own call: it only notes the refusal and returns. */
    fun refused(pkg: String?, place: Place, action: BridgeAction, path: String, locked: Boolean) {
        val ask = AccessAsks.of(pkg, place, action, path, locked, Env.app.packageName, BridgeAllowlist.systemPickers(), System.currentTimeMillis()) ?: return
        val now = SystemClock.elapsedRealtime()
        val seen = "${ask.key}|${ask.write}"
        if (now - (lastSeen[seen] ?: -EVERY_MS) < EVERY_MS) return
        lastSeen[seen] = now
        worker.execute {
            runCatching {
                val named = ask.copy(label = labelOf(ask.pkg))
                if (Env.isVaultSide) Channel.call("refused", VaultJson.encodeToString(AccessAsk.serializer(), named)) else note(Env.app, named)
            }.onFailure { DebugLog.decision("Rules", "a refusal of ${ask.pkg} could not be passed on: ${it.asEvidence()}") }
        }
    }

    private fun labelOf(pkg: String): String = runCatching {
        val pm = Env.app.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)).toString()
    }.getOrDefault(pkg)

    /** Personal copy: a refusal in the Vault, as the Vault copy tells it. */
    fun fromVault(context: Context, json: String) {
        check(!Env.isVaultSide) { "the personal copy keeps the questions" }
        val ask = VaultJson.decodeFromString(AccessAsk.serializer(), json)
        note(context, ask.copy(place = Place.VAULT, folder = StoragePaths.clean(ask.folder) ?: "", times = 1))
    }

    private fun note(context: Context, ask: AccessAsk) {
        load(context)
        val quiet = AccessAsks.quietKey(ask.place, ask.pkg) in _file.value.quiet
        change(context) { AccessAsks.add(it, ask) }
        if (!quiet && SettingsStore.get(VaultSettings.AskRefused)) notify(context, _file.value.asks.first { it.key == ask.key })
    }

    // ---- kept on disk ----

    private fun path(context: Context) = File(context.filesDir, "asks.json")

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val f = path(context)
        _file.value = runCatching { if (f.isFile) VaultJson.decodeFromString(AsksFile.serializer(), f.readText()) else AsksFile() }
            .onFailure {
                DebugLog.error("Rules", "the refused apps could not be read (${it.message}); kept aside as ${f.name}.broken")
                f.renameTo(File(f.parentFile, f.name + ".broken"))
            }.getOrDefault(AsksFile())
    }

    @Synchronized
    private fun change(context: Context, how: (AsksFile) -> AsksFile) {
        load(context)
        val next = how(_file.value)
        if (next == _file.value) return
        _file.value = next
        val target = path(context)
        val tmp = File(target.parentFile, target.name + ".tmp")
        runCatching {
            tmp.writeText(VaultJson.encodeToString(AsksFile.serializer(), next))
            if (!tmp.renameTo(target)) error("rename failed")
        }.onFailure { DebugLog.error("Rules", "the refused apps could not be saved: ${it.message}") }
    }

    // ---- your answers ----

    /** The app may use the folder it asked for; [write] lets it change files there too. */
    suspend fun allow(context: Context, ask: AccessAsk, write: Boolean): Outcome {
        val rule = AccessAsks.allow(AccessRules.ruleFor(RulesStore.rules(context), ask.pkg, ask.place), ask, write)
        val saved = RulesStore.put(context, rule)
        forget(context, ask)
        return if (saved.ok) Outcome(true, "${ask.label} may ${if (rule.write) "read and change" else "read"} files in ${ask.folder.replace("/", " › ")}: try again there") else saved
    }

    /** Not now: the question goes; it comes back if the app tries again. */
    fun forget(context: Context, ask: AccessAsk) {
        change(context) { f -> f.copy(asks = f.asks.filter { it.key != ask.key }) }
        context.getSystemService(NotificationManager::class.java).cancel(tagOf(ask), NOTIFICATION)
    }

    /** Never ask about this app again (it stays refused). */
    fun quiet(context: Context, ask: AccessAsk) {
        val key = AccessAsks.quietKey(ask.place, ask.pkg)
        change(context) { f -> f.copy(asks = f.asks.filter { AccessAsks.quietKey(it.place, it.pkg) != key }, quiet = (f.quiet + key).distinct()) }
        context.getSystemService(NotificationManager::class.java).cancel(tagOf(ask), NOTIFICATION)
        DebugLog.event("Rules", "${ask.label}: no more questions when it is refused")
    }

    fun hearAll(context: Context) = change(context) { it.copy(quiet = emptyList()) }

    // ---- the notification ----

    private const val CHANNEL = "refused"
    private const val NOTIFICATION = 4201
    private const val ACTION_ALLOW = "dev.liquid.vault.action.ASK_ALLOW"
    private const val ACTION_QUIET = "dev.liquid.vault.action.ASK_QUIET"
    private const val EXTRA_KEY = "dev.liquid.vault.extra.ASK"

    /** One per app and side, so an app that wants several folders does not fill the shade. */
    private fun tagOf(ask: AccessAsk) = AccessAsks.quietKey(ask.place, ask.pkg)

    fun mayNotify(context: Context) = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun builder(context: Context): Notification.Builder {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Refused apps", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "When your access rules stop an app, with Allow" },
        )
        return Notification.Builder(context, CHANNEL).setSmallIcon(dev.liquid.vault.core.designsystem.R.drawable.ic_lock).setAutoCancel(true)
    }

    private fun answer(context: Context, action: String, ask: AccessAsk): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        // The identifier keeps two apps' answers apart (extras alone do not).
        Intent(context, AskReceiver::class.java).setAction(action).setIdentifier(ask.key).putExtra(EXTRA_KEY, ask.key),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notify(context: Context, ask: AccessAsk) {
        if (!mayNotify(context)) return
        val open = PendingIntent.getActivity(
            context, 2,
            SideComponents.page(context, "rules"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val where = if (ask.place == Place.VAULT) "in the Vault" else "personal"
        val words = "It ${AccessAsks.words(ask)}." + (AccessAsks.widens(AccessRules.ruleFor(RulesStore.rules(context), ask.pkg, ask.place), ask)?.takeIf { ask.write }?.let { " $it" } ?: "")
        val b = builder(context)
            .setContentTitle("${ask.label} ($where) was refused")
            .setContentText(words)
            .setStyle(Notification.BigTextStyle().bigText(words))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(builder(context).setContentTitle("An app was refused").build())
        // Allowing opens files: the phone must be unlocked for it, also from the lock screen.
        if (ask.quick) {
            b.addAction(Notification.Action.Builder(null, if (ask.write) "Allow changes" else "Allow reading", answer(context, ACTION_ALLOW, ask)).setAuthenticationRequired(true).build())
        }
        b.addAction(Notification.Action.Builder(null, "Not this app again", answer(context, ACTION_QUIET, ask)).build())
        runCatching { context.getSystemService(NotificationManager::class.java).notify(tagOf(ask), NOTIFICATION, b.build()) }
    }

    /** The notification's buttons: only Liquid Vault can call it (not exported), and it answers only a question it kept. */
    class AskReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Env.init(context)
            load(context)
            val ask = _file.value.asks.firstOrNull { it.key == intent.getStringExtra(EXTRA_KEY) } ?: return
            if (intent.action == ACTION_QUIET) {
                quiet(context, ask)
                return
            }
            if (intent.action != ACTION_ALLOW) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                val done = runCatching { allow(context, ask, write = ask.write) }.getOrElse { Outcome(false, it.asEvidence()) }
                val n = builder(context).setContentTitle(if (done.ok) "Allowed" else "Not allowed").setContentText(done.message)
                    .setStyle(Notification.BigTextStyle().bigText(done.message)).setTimeoutAfter(if (done.ok) 6_000 else 60_000).build()
                runCatching { context.getSystemService(NotificationManager::class.java).notify(tagOf(ask), NOTIFICATION, n) }
                pending.finish()
            }
        }
    }
}
