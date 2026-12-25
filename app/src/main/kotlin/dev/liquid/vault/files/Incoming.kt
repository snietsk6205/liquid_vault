package dev.liquid.vault.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.IncomingRules
import dev.liquid.vault.core.common.StoragePaths
import dev.liquid.vault.core.common.TwinRules
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.diag.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A folder files are sent to: remembered, so the last ones come first. */
data class SendPlace(val side: FileSide, val dir: String) {
    val label: String get() = TwinRules.place(side, dir)
    fun encode() = "${side.name}|$dir"

    companion object {
        fun decode(text: String): SendPlace? {
            val side = FileSide.entries.firstOrNull { it.name == text.substringBefore('|') } ?: return null
            return SendPlace(side, StoragePaths.clean(text.substringAfter('|', "")) ?: return null)
        }
    }
}

/**
 * Files other apps hand over (Import in Files; Share › Liquid Vault, 0.7.0, D93): copied one by one, a taken name gets a
 * free one, and a file that did not come through whole is removed again.
 */
object Incoming {
    private const val RECENT = "send_recent"

    fun recent(context: Context): List<SendPlace> =
        (Prefs.of(context).getString(RECENT, null) ?: "").lines().mapNotNull(SendPlace::decode).filter { it.side == FileSide.VAULT }

    fun remember(context: Context, place: SendPlace) {
        if (place.side != FileSide.VAULT) return
        val next = IncomingRules.recent(recent(context).map { it.encode() }, place.encode())
        Prefs.of(context).edit().putString(RECENT, next.joinToString("\n")).apply()
    }

    /**
     * [picked]: you chose them in Android's picker, which can show Liquid Vault's own places too; links another app sent
     * are checked ([IncomingRules]). [onProgress]: files done, bytes so far. Leaving the screen it runs in stops it (its coroutine is cancelled).
     */
    suspend fun copy(context: Context, side: FileSide, dir: String, uris: List<Uri>, picked: Boolean = false, onProgress: (Int, Long) -> Unit = { _, _ -> }): Outcome = withContext(Dispatchers.IO) {
        val target = FileSources.of(side)
        var done = 0
        var bytes = 0L
        var problem: String? = null
        for (uri in uris) {
            currentCoroutineContext().ensureActive()
            var made: String? = null
            try {
                require(picked || IncomingRules.acceptable(uri.scheme, uri.authority, context.packageName)) { "this is not a file another app shares" }
                val asked = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val input = context.contentResolver.openInputStream(uri) ?: error("the other app gave nothing to read")
                input.use { i ->
                    val path = target.createFile(dir, IncomingRules.name(asked ?: uri.lastPathSegment), mime)
                    made = path
                    target.openWrite(path).use { o ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = i.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            bytes += n
                            onProgress(done, bytes)
                        }
                    }
                }
                done++
                onProgress(done, bytes)
            } catch (t: Throwable) {
                made?.let { path -> runCatching { target.delete(path) } }
                if (t is kotlinx.coroutines.CancellationException) {
                    DebugLog.event("Files", "stopped: $done of ${uris.size} files brought into ${side.label}")
                    throw t
                }
                problem = t.asEvidence()
            }
        }
        DebugLog.event("Files", "imported $done of ${uris.size} file${if (uris.size == 1) "" else "s"} (${FileNames.size(bytes)}) into ${side.label}")
        when {
            problem == null -> Outcome(true, if (done == 1) "1 file imported" else "$done files imported")
            done == 0 -> Outcome(false, "Not imported: $problem")
            else -> Outcome(false, "$done of ${uris.size} imported; the rest: $problem")
        }
    }
}
