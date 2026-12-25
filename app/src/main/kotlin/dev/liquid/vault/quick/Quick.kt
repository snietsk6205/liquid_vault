package dev.liquid.vault.quick

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.liquid.vault.AppSide
import dev.liquid.vault.Env
import dev.liquid.vault.R
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultControl
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.profilesHaveVault
import dev.liquid.vault.ui.MainActivity
import dev.liquid.vault.ui.say
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Pausing and locking without opening Liquid Vault (0.7.0, D95): the Quick Settings tile and the icon's shortcuts. */
object Quick {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    const val PAUSE = "dev.liquid.vault.action.QUICK_PAUSE"
    const val LOCK = "dev.liquid.vault.action.QUICK_LOCK"

    /** Does [action], says how it ended, then [after]. It outlives the screen or tile it was asked from. */
    fun run(action: String, after: () -> Unit = {}) {
        val app = Env.app
        scope.launch {
            val outcome = runCatching {
                when (action) {
                    PAUSE -> when (val paused = VaultPower.paused()) {
                        null -> Outcome(false, "there is no Vault")
                        else -> VaultPower.setPaused(app, !paused)
                    }
                    LOCK -> if (VaultPower.paused() == true) Outcome(false, "the Vault is paused: it is locked away already") else VaultControl.lockNow()
                    else -> Outcome(false, "")
                }
            }.getOrElse { Outcome(false, it.asEvidence()) }
            app.say(outcome)
            after()
        }
    }

    /** What holding Liquid Vault's icon offers. Only the personal copy's icon has them. */
    fun publishShortcuts(context: Context) {
        val sm = context.getSystemService(ShortcutManager::class.java)
        fun icon(res: Int) = Icon.createWithResource(context, res)
        fun quick(action: String) = Intent(context, QuickActivity::class.java).setAction(action)
        fun page(key: String) = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_SCREEN, key)
        runCatching {
            sm.dynamicShortcuts = listOf(
                ShortcutInfo.Builder(context, "pause").setShortLabel("Pause or resume").setLongLabel("Pause or resume the Vault").setRank(0)
                    .setIcon(icon(R.drawable.shortcut_pause)).setIntent(quick(PAUSE)).build(),
                ShortcutInfo.Builder(context, "lock").setShortLabel("Lock the Vault").setRank(1)
                    .setIcon(icon(R.drawable.shortcut_lock)).setIntent(quick(LOCK)).build(),
                ShortcutInfo.Builder(context, "files").setShortLabel("Files").setRank(2)
                    .setIcon(icon(R.drawable.shortcut_folder)).setIntent(page("files")).build(),
                ShortcutInfo.Builder(context, "twins").setShortLabel("Twin folders").setRank(3)
                    .setIcon(icon(R.drawable.shortcut_layers)).setIntent(page("twins")).build(),
            )
        }.onFailure { DebugLog.error("Quick", "the icon's shortcuts could not be set: ${it.asEvidence()}") }
    }
}

/** Where a shortcut lands: nothing to see, gone at once. Not exported: Android starts it for Liquid Vault's own shortcuts. */
class QuickActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Env.init(this)
        if (savedInstanceState == null) intent.action?.let { Quick.run(it) }
        finish()
    }
}

/** The Quick Settings tile: lit while the Vault runs; a tap pauses or resumes it. */
class VaultTile : TileService() {
    override fun onStartListening() = show()

    private fun show(busy: String? = null) {
        val tile = qsTile ?: return
        Env.init(this)
        val paused = if (Env.side() == AppSide.PERSONAL && profilesHaveVault()) VaultPower.paused() else null
        tile.label = "The Vault"
        tile.subtitle = busy ?: when (paused) {
            true -> "Paused"
            false -> "Running"
            null -> "No Vault"
        }
        tile.state = when {
            paused == null || busy != null -> Tile.STATE_UNAVAILABLE
            paused -> Tile.STATE_INACTIVE
            else -> Tile.STATE_ACTIVE
        }
        tile.updateTile()
    }

    override fun onClick() {
        Env.init(this)
        val paused = VaultPower.paused() ?: return show()
        val go = {
            show(if (paused) "Resuming…" else "Pausing…")
            Quick.run(Quick.PAUSE) { show() }
        }
        // Anyone may put the Vault away; bringing it back from the lock screen needs you.
        if (paused && isLocked) unlockAndRun(go) else go()
    }
}
