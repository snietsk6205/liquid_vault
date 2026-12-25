package dev.liquid.vault.automation

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import dev.liquid.vault.core.common.BoolSetting
import dev.liquid.vault.core.common.ChoiceSetting
import dev.liquid.vault.core.common.IntSetting
import dev.liquid.vault.core.common.Setting
import dev.liquid.vault.core.common.SettingsIo
import dev.liquid.vault.core.common.VaultBackup
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.settings.SettingsStore
import dev.liquid.vault.Env
import dev.liquid.vault.VaultApp
import dev.liquid.vault.core.common.CheckStatus
import dev.liquid.vault.diag.CheckStore
import dev.liquid.vault.diag.Host
import dev.liquid.vault.diag.Prefs
import dev.liquid.vault.diag.Runner
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dev.liquid.vault.control.ActionQueueStore
import dev.liquid.vault.control.Cloning
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultControl
import dev.liquid.vault.core.common.AppRecord
import dev.liquid.vault.core.common.Place
import dev.liquid.vault.core.common.ShellAction
import dev.liquid.vault.bridge.AccessLog
import dev.liquid.vault.bridge.BridgeGrants
import dev.liquid.vault.channel.Channel
import dev.liquid.vault.core.common.AccessEntry
import dev.liquid.vault.core.common.AppRule
import dev.liquid.vault.core.common.OwnFiles
import dev.liquid.vault.core.common.Reach
import dev.liquid.vault.core.common.VaultJson
import dev.liquid.vault.rules.RulesStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import dev.liquid.vault.control.PersonalApps
import kotlinx.coroutines.withContext

/**
 * Lets the emulator test in CI run checks from adb:
 * `am start -W -n dev.liquid.vault/.automation.AutomationActivity --es run S1` (add `--user <id>` for the Vault copy).
 * Extras: `run` (check id), `undo` (true), `answer` (index), `clone`/`vaultApp` (targets), `confirm` (typed phrase),
 * `connect` (forwarded / cpa). Results go to logcat as "AUTOMATION <id> <STATUS> — <summary>".
 *
 * Guarded by INTERACT_ACROSS_USERS_FULL, which only the shell and the system hold, so no app can start it; anything
 * the shell does here it could already do itself (DECISIONS.md, D13).
 */
class AutomationActivity : ComponentActivity(), Host {
    override val activity get() = this
    private var pending: CompletableDeferred<Pair<Int, Intent?>>? = null
    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        pending?.complete(res.resultCode to res.data)
    }

    override suspend fun startForResult(intent: Intent): Pair<Int, Intent?> = withContext(Dispatchers.Main) {
        val d = CompletableDeferred<Pair<Int, Intent?>>()
        pending = d
        launcher.launch(intent)
        d.await()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Env.init(this)
        CheckStore.load(this)
        val extras = intent.extras ?: Bundle()
        extras.getString("clone")?.let { Prefs.app.edit().putString(Prefs.CLONE_TARGET, it).apply() }
        extras.getString("vaultApp")?.let { Prefs.app.edit().putString(Prefs.VAULT_APP_TARGET, it).apply() }
        val act = extras.getString("act")
        if (savedInstanceState == null && act != null) {
            runAct(act, extras)
            return
        }
        val id = extras.getString("run")
        if (savedInstanceState != null || id == null) {
            finish()
            return
        }
        Log.i(VaultApp.LOG_TAG, "AUTOMATION-START u${Env.myUserId} $id")
        // adb cannot pass spaces easily: "DESTROY_VAULT" stands for "DESTROY VAULT".
        val map = extras.keySet().filter { extras.getString(it) != null }.associateWith { k -> extras.getString(k)!!.let { if (k == "confirm") it.replace('_', ' ') else it } }
        lifecycleScope.launch {
            val answer = extras.getString("answer")?.toIntOrNull()
            val result = when {
                // Read the saved result without running (for checks whose process Android may kill, like F8).
                extras.getString("peek") == "true" -> CheckStore.get(id)
                answer != null -> {
                    Runner.answer(id, answer)
                    CheckStore.get(id)
                }
                extras.getString("undo") == "true" -> Runner.undo(id, this@AutomationActivity, map)
                else -> Runner.run(id, this@AutomationActivity, map)
            }
            val status = result?.status ?: CheckStatus.NOT_RUN
            Log.i(VaultApp.LOG_TAG, "AUTOMATION u${Env.myUserId} $id ${status.name} — ${result?.summary}")
            result?.evidence?.forEach { e -> e.lines().forEach { Log.i(VaultApp.LOG_TAG, "AUTOMATION   · $it") } }
            result?.question?.let { Log.i(VaultApp.LOG_TAG, "AUTOMATION   ? $it") }
            finish()
        }
    }

    /**
     * Phase 1's actions, through the same code the screens use, for the emulator test. Logs
     * "AUTOMATION-ACT u<user> <act> <OK|FAIL> — <words>". Extras: `do` (what), `pkg`, `on`.
     */
    private fun runAct(act: String, extras: Bundle) {
        Log.i(VaultApp.LOG_TAG, "AUTOMATION-START u${Env.myUserId} act:$act")
        val pkg = extras.getString("pkg")
        val what = extras.getString("do")
        lifecycleScope.launch {
            val outcome: Outcome = runCatching {
                when (act) {
                    "vault-apps" -> VaultControl.apps()?.let { apps ->
                        val one = pkg?.let { p -> apps.firstOrNull { it.pkg == p } }
                        Outcome(true, "${apps.size} apps" + (pkg?.let { " · $it: " + (one?.let { a -> "frozen=${a.frozen} suspended=${a.suspended}" } ?: "not listed") } ?: ""))
                    } ?: Outcome(false, "the Vault copy did not answer")
                    "vault-app" -> VaultControl.appAction(what ?: "", pkg ?: "")
                    "personal-apps" -> withContext(Dispatchers.IO) { PersonalApps.list(this@AutomationActivity) }.let { apps ->
                        val one = pkg?.let { p -> apps.firstOrNull { it.pkg == p } }
                        Outcome(true, "${apps.size} apps" + (pkg?.let { " · $it: " + (one?.let { a -> "frozen=${a.frozen} suspended=${a.suspended}" } ?: "not listed") } ?: ""))
                    }
                    "personal" -> {
                        val action = ShellAction.valueOf(what ?: "")
                        val app = AppRecord(pkg ?: "", pkg ?: "", Place.PERSONAL)
                        val o = ActionQueueStore.request(this@AutomationActivity, action, app)
                        o.copy(message = "${o.message} · waiting: ${ActionQueueStore.queue.value.size}")
                    }
                    "queue-apply" -> {
                        ActionQueueStore.applyDue(this@AutomationActivity)
                        Outcome(true, "waiting: ${ActionQueueStore.queue.value.size}")
                    }
                    "copy" -> {
                        val system = runCatching {
                            packageManager.getApplicationInfo(pkg ?: "", PackageManager.MATCH_UNINSTALLED_PACKAGES).flags and ApplicationInfo.FLAG_SYSTEM != 0
                        }.getOrDefault(false)
                        Cloning.copyIntoVault(this@AutomationActivity, AppRecord(pkg ?: "", pkg ?: "", Place.PERSONAL, system = system))
                    }
                    "vault-lock" -> VaultControl.lock()?.let { Outcome(true, "separate=${it.separate} secure=${it.secure} locked=${it.locked}") } ?: Outcome(false, "no answer")
                    "vault-vpn" -> VaultControl.vpn()?.let { Outcome(true, "current=${it.current} apps=${it.apps.size}") } ?: Outcome(false, "no answer")
                    "vault-icon" -> VaultControl.setIconVisible(extras.getString("on") == "true")
                    "vault-state" -> VaultControl.state()?.let { Outcome(true, "shellBlocked=${it.shellBlocked} iconVisible=${it.iconVisible} setupVersion=${it.setupVersion}") } ?: Outcome(false, "no answer")
                    // Phase 2 (D60): a rule as the rules screen saves it, a bridge folder lent to an app as the picker
                    // would, and both copies' access logs counted.
                    "rule" -> {
                        val place = if (extras.getString("place") == "vault") Place.VAULT else Place.PERSONAL
                        val rule = AppRule(
                            pkg = pkg ?: "",
                            place = place,
                            label = pkg ?: "",
                            own = OwnFiles.valueOf(extras.getString("own") ?: "ANDROID"),
                            reach = Reach.valueOf(extras.getString("reach") ?: "NONE"),
                            folders = extras.getString("folders")?.split('|')?.filter { it.isNotBlank() } ?: emptyList(),
                            write = extras.getString("write") == "true",
                            locked = dev.liquid.vault.core.common.LockedAccess.valueOf(extras.getString("locked") ?: "NONE"),
                        )
                        RulesStore.put(this@AutomationActivity, rule)
                    }
                    // 0.7.0: refused apps and your answer (D91), twin folders (D92), a file sent in (D93), the door (D90), a report (D94).
                    "asks" -> {
                        dev.liquid.vault.rules.Asks.load(this@AutomationActivity)
                        if (what == "clear") dev.liquid.vault.rules.Asks.file.value.asks.forEach { dev.liquid.vault.rules.Asks.forget(this@AutomationActivity, it) }
                        val open = dev.liquid.vault.core.common.AccessAsks.open(dev.liquid.vault.rules.Asks.file.value, RulesStore.rules(this@AutomationActivity))
                        Outcome(true, "${open.size} open" + open.joinToString("") { " · ${it.pkg} ${it.place} ${dev.liquid.vault.core.common.AccessAsks.words(it)}" })
                    }
                    "ask-allow" -> {
                        dev.liquid.vault.rules.Asks.load(this@AutomationActivity)
                        val ask = dev.liquid.vault.rules.Asks.file.value.asks.firstOrNull { it.pkg == pkg } ?: error("no question about $pkg")
                        dev.liquid.vault.rules.Asks.allow(this@AutomationActivity, ask, write = extras.getString("write") == "true")
                    }
                    "twin" -> withContext(Dispatchers.IO) {
                        val store = dev.liquid.vault.files.TwinStore
                        val dir = extras.getString("dir") ?: ""
                        val to = extras.getString("todir") ?: ""
                        store.load(this@AutomationActivity)
                        val twin = store.twins.value.firstOrNull { it.fromDir == dir && it.toDir == to }
                            ?: store.add(this@AutomationActivity, dev.liquid.vault.core.common.FileSide.PERSONAL, dir, dev.liquid.vault.core.common.FileSide.VAULT, to).getOrThrow()
                        dev.liquid.vault.files.Transfers.runTwin(this@AutomationActivity, twin)
                    }
                    "door" -> withContext(Dispatchers.IO) {
                        val b = contentResolver.call(android.net.Uri.parse("content://$packageName.launcher"), what ?: "state", null, null) ?: error("no answer")
                        Outcome(b.getBoolean("ok"), "api=${b.getInt("api")} vault=${b.getBoolean("vault")} paused=${b.getBoolean("paused")} canPause=${b.getBoolean("canPause")} ${b.getString("message") ?: ""}")
                    }
                    "report" -> withContext(Dispatchers.IO) {
                        val text = dev.liquid.vault.diag.Reports.build(this@AutomationActivity, includeOtherSide = true)
                        val word = extras.getString("word") ?: ""
                        Outcome(true, "${text.lines().size} lines, \"$word\" ${if (text.contains(word)) "is in it" else "is not in it"}")
                    }
                    // Phase 3 (D64): the file manager's own operations, as the Files screen does them.
                    "files-list", "files-mkdir", "files-copy", "files-move", "files-rename", "files-delete", "files-share" -> withContext(Dispatchers.IO) { files(act, extras) }
                    "bridge-grant" -> {
                        val folder = extras.getString("folder") ?: ""
                        val file = extras.getString("file")
                        val area = extras.getString("area")
                        val b = if (extras.getString("side") == "vault") {
                            withContext(Dispatchers.IO) { Channel.call("bridgeGrant", folder, Bundle().apply { putString("pkg", pkg); putString("file", file); putString("area", area) }) }
                        } else {
                            BridgeGrants.grant(this@AutomationActivity, pkg ?: "", folder, file, area)
                        }
                        b?.let { Outcome(true, "children=${it.getString("children")} file=${it.getString("file")}") } ?: Outcome(false, "no answer")
                    }
                    "access-log" -> {
                        val mine = AccessLog.entries()
                        val theirs = VaultControl.accessLog().mapNotNull { runCatching { VaultJson.decodeFromString(AccessEntry.serializer(), it) }.getOrNull() }
                        fun count(list: List<AccessEntry>) = "${list.count { it.allowed }} allowed, ${list.count { !it.allowed }} refused"
                        val probe = (mine + theirs).filter { it.callerPackage == pkg }
                        Outcome(true, "personal bridge: ${count(mine)} · Vault bridge: ${count(theirs)}" + (pkg?.let { " · $it: ${count(probe)}" } ?: ""))
                    }
                    // Phase 4 (D72): the settings, as the Settings screens set them ("key" and "value"), and the backup format.
                    "settings-set", "settings-get", "settings-export", "settings-reset", "settings-backup" -> settings(act, extras)
                    else -> Outcome(false, "unknown act $act")
                }
            }.getOrElse { Outcome(false, it.message ?: it.javaClass.simpleName) }
            Log.i(VaultApp.LOG_TAG, "AUTOMATION-ACT u${Env.myUserId} $act ${if (outcome.ok) "OK" else "FAIL"} — ${outcome.message}")
            finish()
        }
    }

    /** Settings for the emulator test: set one as the screens do (refused when the registry refuses it), read it, export. */
    private fun settings(act: String, extras: Bundle): Outcome {
        val key = extras.getString("key") ?: ""
        val setting = VaultSettings.byKey(key)
        fun shown(s: Setting<*>): String {
            val v = SettingsStore.get(s)
            val words = (v as? List<*>)?.joinToString(",") ?: v.toString()
            return "${s.key}=$words${if (SettingsStore.isChanged(s)) " (changed)" else " (default)"}"
        }
        return when (act) {
            "settings-set" -> {
                setting ?: return Outcome(false, "no setting $key")
                val raw = extras.getString("value") ?: ""
                val (values, refused) = SettingsIo.read(kotlinx.serialization.json.buildJsonObject {
                    when (setting) {
                        is BoolSetting -> put(key, kotlinx.serialization.json.JsonPrimitive(raw.toBooleanStrictOrNull()))
                        is IntSetting -> put(key, kotlinx.serialization.json.JsonPrimitive(raw.toIntOrNull()))
                        is ChoiceSetting -> put(key, kotlinx.serialization.json.JsonPrimitive(raw))
                        // Home's buttons: "files,apps,lock".
                        is dev.liquid.vault.core.common.ListSetting -> put(key, kotlinx.serialization.json.JsonPrimitive(raw))
                    }
                })
                if (refused.isNotEmpty()) return Outcome(false, "$key cannot be $raw")
                @Suppress("UNCHECKED_CAST")
                SettingsStore.set(setting as Setting<Any>, values.getValue(key))
                Outcome(true, shown(setting))
            }
            "settings-get" -> setting?.let { Outcome(true, shown(it)) } ?: Outcome(false, "no setting $key")
            "settings-reset" -> { SettingsStore.resetAll(); Outcome(true, "every setting at its default") }
            // The backup as Settings › Backup writes it, read back as Restore reads it (nothing is replaced).
            "settings-backup" -> {
                RulesStore.load(this)
                val text = VaultBackup.write(SettingsStore.values.value, RulesStore.file.value, Env.versionName(), System.currentTimeMillis())
                val c = VaultBackup.read(text).getOrThrow()
                Outcome(true, "backup: ${c.settings?.size} settings, ${c.rules?.rules?.size} rules · ${VaultBackup.describe(c, RulesStore.file.value.rules.size)}")
            }
            else -> Outcome(true, SettingsStore.exportText().replace(Regex("\\s+"), " "))
        }
    }

    /** The file manager's operations for the emulator test: "side" and "path" name the item; "to" and "dir" the target. */
    private suspend fun files(act: String, extras: Bundle): Outcome {
        val side = dev.liquid.vault.core.common.FileSide.valueOf(extras.getString("side") ?: "PERSONAL")
        val path = extras.getString("path") ?: ""
        val src = dev.liquid.vault.files.FileSources.of(side)
        return when (act) {
            "files-list" -> src.list(path).let { items -> Outcome(true, "${items.size} items: ${items.joinToString { it.name }}") }
            "files-mkdir" -> Outcome(true, "made ${src.mkdir(path, extras.getString("name") ?: "")}")
            "files-rename" -> Outcome(true, "renamed to ${src.rename(path, extras.getString("name") ?: "")}")
            "files-delete" -> { src.delete(path); Outcome(true, "deleted $path") }
            "files-share" -> {
                val item = src.stat(path) ?: return Outcome(false, "$path is not there")
                val uri = dev.liquid.vault.files.Shares.offer(this, side, item)
                grantUriPermission(extras.getString("pkg") ?: "", uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                Outcome(true, "uri=$uri")
            }
            else -> {
                val item = src.stat(path) ?: return Outcome(false, "$path is not there")
                val to = dev.liquid.vault.core.common.FileSide.valueOf(extras.getString("to") ?: "VAULT")
                dev.liquid.vault.files.Transfers.run(dev.liquid.vault.files.TransferJob(side, listOf(item), to, extras.getString("dir") ?: "", move = act == "files-move"))
            }
        }
    }
}
