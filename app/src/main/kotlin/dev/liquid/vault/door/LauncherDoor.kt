package dev.liquid.vault.door

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import dev.liquid.vault.AppSide
import dev.liquid.vault.Env
import dev.liquid.vault.channel.Channel
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultControl
import dev.liquid.vault.control.VaultPower
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.profilesHaveVault
import kotlinx.coroutines.runBlocking

/**
 * Phase 5 (0.7.0, D90): the small door for Liquid Launcher (docs/LAUNCHER_API.md). Four calls: "state", "pause",
 * "resume", "lock". Android lets only apps signed with Liquid Vault's own key through ([PERMISSION] is a signature
 * permission); the caller is checked again here, because a provider's call() is not covered by every check. Nothing
 * here opens files or changes rules, and destroying the Vault is not in it.
 */
class LauncherDoor : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let { Env.init(it) }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = context ?: return answer(Outcome(false, "Liquid Vault is starting"))
        context.enforceCallingOrSelfPermission(PERMISSION, "Liquid Vault's launcher door")
        Env.init(context)
        if (Env.side() != AppSide.PERSONAL) return answer(Outcome(false, "ask the personal copy"))
        val who = callingPackage
        return try {
            when (method) {
                "state" -> state()
                "pause", "resume" -> {
                    DebugLog.event("Door", "$who asked to $method the Vault")
                    answer(runBlocking { VaultPower.setPaused(context, pause = method == "pause") })
                }
                "lock" -> {
                    DebugLog.event("Door", "$who asked to lock the Vault")
                    answer(if (VaultPower.paused() == true) Outcome(false, "the Vault is paused: it is locked away already") else runBlocking { VaultControl.lockNow() })
                }
                else -> answer(Outcome(false, "this Liquid Vault does not know \"$method\""))
            }
        } catch (t: Throwable) {
            DebugLog.error("Door", "$method for $who failed: ${t.asEvidence()}")
            answer(Outcome(false, t.asEvidence()))
        }
    }

    /** What Android knows at once: it never waits for the Vault copy, so a launcher may ask while it draws a page. */
    private fun state(): Bundle = Bundle().apply {
        putInt("api", API)
        putBoolean("ok", true)
        putBoolean("vault", profilesHaveVault())
        VaultPower.paused()?.let { putBoolean("paused", it) }
        putBoolean("canPause", VaultPower.canPause(Env.app))
        putBoolean("channel", Channel.ready())
    }

    private fun answer(o: Outcome): Bundle = Bundle().apply {
        putInt("api", API)
        putBoolean("ok", o.ok)
        putString("message", o.message)
        VaultPower.paused()?.let { putBoolean("paused", it) }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        /** Grows only when an answer changes its meaning; new keys and calls do not change it. */
        const val API = 1
        const val PERMISSION = "dev.liquid.vault.permission.CONTROL"
    }
}
