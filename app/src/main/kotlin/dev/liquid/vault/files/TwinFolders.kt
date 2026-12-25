package dev.liquid.vault.files

import android.content.Context
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.StoragePaths
import dev.liquid.vault.core.common.Twin
import dev.liquid.vault.core.common.TwinRules
import dev.liquid.vault.core.common.TwinStep
import dev.liquid.vault.core.common.TwinsFile
import dev.liquid.vault.core.common.VaultJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Your twin folders (0.7.0, D92), kept by the personal copy in twins.json. */
object TwinStore {
    private val _twins = MutableStateFlow<List<Twin>>(emptyList())
    val twins: StateFlow<List<Twin>> = _twins
    @Volatile private var loaded = false

    private fun path(context: Context) = File(context.filesDir, "twins.json")

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val f = path(context)
        _twins.value = runCatching { if (f.isFile) VaultJson.decodeFromString(TwinsFile.serializer(), f.readText()).twins else emptyList() }
            .onFailure {
                DebugLog.error("Files", "the twin folders could not be read (${it.message}); kept aside as ${f.name}.broken")
                f.renameTo(File(f.parentFile, f.name + ".broken"))
            }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun save(context: Context, next: List<Twin>) {
        _twins.value = next
        val target = path(context)
        val tmp = File(target.parentFile, target.name + ".tmp")
        runCatching {
            tmp.writeText(VaultJson.encodeToString(TwinsFile.serializer(), TwinsFile(twins = next)))
            if (!tmp.renameTo(target)) error("rename failed")
        }.onFailure { DebugLog.error("Files", "the twin folders could not be saved: ${it.message}") }
    }

    /** The twin made, or why these two cannot be twins. */
    @Synchronized
    fun add(context: Context, from: FileSide, fromDir: String, to: FileSide, toDir: String): Result<Twin> {
        load(context)
        TwinRules.problem(from, fromDir, to, toDir, _twins.value)?.let { return Result.failure(IllegalArgumentException(it)) }
        val twin = Twin(UUID.randomUUID().toString(), from, fromDir, to, toDir)
        save(context, _twins.value + twin)
        return Result.success(twin)
    }

    /** Only forgets that they are twins: both folders stay as they are. */
    @Synchronized
    fun remove(context: Context, id: String) {
        load(context)
        save(context, _twins.value.filter { it.id != id })
    }

    @Synchronized
    fun ended(context: Context, id: String, outcome: Outcome) {
        load(context)
        save(context, _twins.value.map { if (it.id == id) it.copy(lastAt = System.currentTimeMillis(), lastWords = outcome.message, lastOk = outcome.ok) else it })
    }
}

/**
 * Brings one twin up to date: walks both folders and copies what [TwinRules.step] calls new or newer. Nothing is deleted
 * or overwritten: a newer file is copied whole under a free name first, then the older one steps aside
 * ("essay (before 25 Dec).pdf") and the new one takes its name.
 */
internal class TwinRun(private val twin: Twin, private val copy: (FileSource, FileSource, FileItem, String) -> String, private val stopHere: () -> Unit) {
    private val src = FileSources.of(twin.from)
    private val dst = FileSources.of(twin.to)
    private val day = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date())
    private var new = 0
    private var newer = 0
    private var same = 0
    private var left = 0

    fun run(): String {
        if (src.stat(twin.fromDir)?.isDir != true) error("the folder ${TwinRules.place(twin.from, twin.fromDir)} is not there any more")
        if (twin.toDir.isNotEmpty() && dst.stat(twin.toDir)?.isDir != true) {
            if (twin.lastAt > 0) error("the folder ${TwinRules.place(twin.to, twin.toDir)} is not there any more: take this twin off and make it again")
            val made = dst.mkdir(StoragePaths.parent(twin.toDir), StoragePaths.name(twin.toDir))
            check(made == twin.toDir) { "a file has the name of the folder ${TwinRules.place(twin.to, twin.toDir)}" }
        }
        folder(twin.fromDir, twin.toDir)
        return TwinRules.words(new, newer, same, left)
    }

    private fun folder(from: String, to: String) {
        // Android's shared storage does not tell "A.txt" from "a.txt".
        val there = dst.list(to).associateBy { it.name.lowercase() }.toMutableMap()
        for (item in src.list(from)) {
            stopHere()
            val twinItem = there[item.name.lowercase()]
            when (TwinRules.step(item, twinItem)) {
                TwinStep.NEW -> if (item.isDir) {
                    folder(item.path, dst.mkdir(to, item.name))
                } else {
                    copy(src, dst, item, to)
                    new++
                }
                TwinStep.NEWER -> {
                    val fresh = copy(src, dst, item, to)
                    val aside = FileNames.free(TwinRules.olderName(twinItem!!.name, day), false) { it.lowercase() in there }
                    dst.rename(twinItem.path, aside)
                    there[aside.lowercase()] = twinItem
                    dst.rename(fresh, item.name)
                    newer++
                }
                TwinStep.SAME -> if (item.isDir) folder(item.path, twinItem!!.path) else same++
                TwinStep.LEFT -> left++
            }
        }
    }
}
