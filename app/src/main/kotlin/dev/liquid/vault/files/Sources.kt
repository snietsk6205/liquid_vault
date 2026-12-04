package dev.liquid.vault.files

import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import dev.liquid.vault.bridge.DirStore
import dev.liquid.vault.bridge.LockedStore
import dev.liquid.vault.bridge.SideStore
import dev.liquid.vault.channel.Channel
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.FileSide
import dev.liquid.vault.core.common.RawPaths
import dev.liquid.vault.core.common.ShellCommands
import dev.liquid.vault.core.common.StoragePaths
import dev.liquid.vault.shell.Shell
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * One place the file manager reads and writes (Phase 3, D64), in the personal copy. Every call blocks: call it off the
 * main thread. Paths are inside the place ("" for its top); a raw path is absolute.
 */
interface FileSource {
    val side: FileSide
    fun list(dir: String): List<FileItem>
    fun stat(path: String): FileItem?
    /** A new folder in [dir], with a free name; returns its path. */
    fun mkdir(dir: String, name: String): String
    /** A new empty file in [dir], with a free name; returns its path (write it with [openWrite]). */
    fun createFile(dir: String, name: String, mime: String): String
    fun delete(path: String)
    fun rename(path: String, name: String): String
    /** Moves inside this place (a free name if taken); null when it cannot, and the transfer copies, then deletes. */
    fun moveWithin(path: String, toDir: String): String?
    fun openRead(path: String): InputStream
    fun openWrite(path: String): OutputStream
    /** A read-only descriptor to hand to another app (Open with, Share). */
    fun readDescriptor(path: String): ParcelFileDescriptor
    fun child(dir: String, name: String): String = StoragePaths.child(dir, name)
    fun parent(path: String): String = StoragePaths.parent(path)
    val top: String get() = ""
}

/** Your personal files (the personal copy's own storage) or the Locked folder: a safe tree on this phone user. */
class LocalSource(override val side: FileSide, private val store: DirStore) : FileSource {
    override fun list(dir: String) = store.items(dir)
    override fun stat(path: String) = store.item(path)
    override fun mkdir(dir: String, name: String) = store.create(dir, name, Document.MIME_TYPE_DIR)
    override fun createFile(dir: String, name: String, mime: String) = store.create(dir, name, mime)
    override fun delete(path: String) = store.delete(path)
    override fun rename(path: String, name: String) = store.rename(path, name)
    override fun moveWithin(path: String, toDir: String) = store.move(path, toDir)
    override fun openRead(path: String): InputStream = ParcelFileDescriptor.AutoCloseInputStream(store.open(path, "r"))
    override fun openWrite(path: String): OutputStream = ParcelFileDescriptor.AutoCloseOutputStream(store.open(path, "wt"))
    override fun readDescriptor(path: String): ParcelFileDescriptor = store.open(path, "r")
}

/**
 * Files the other copy serves through the channel: from the personal copy, the Vault's storage ([prefix] "store",
 * [SideStore] there); from the Vault copy, the Locked folder for the bridge ("locked", only for Vault apps a rule allows).
 */
class ChannelSource(private val prefix: String, override val side: FileSide) : FileSource {
    private fun call(method: String, arg: String? = null, extras: Bundle? = null): Bundle =
        Channel.callWhenStartedBlocking(prefix + method, arg, extras) ?: error("the Vault copy gave no answer")

    override fun list(dir: String): List<FileItem> {
        val b = call("List", dir)
        val names = b.getStringArray("names").orEmpty()
        val dirs = b.getBooleanArray("dirs") ?: BooleanArray(names.size)
        val sizes = b.getLongArray("sizes") ?: LongArray(names.size)
        val modified = b.getLongArray("modified") ?: LongArray(names.size)
        val mimes = b.getStringArray("mimes") ?: Array(names.size) { "application/octet-stream" }
        return names.indices.map { i -> FileItem(names[i], StoragePaths.child(dir, names[i]), dirs[i], sizes[i], modified[i], mimes[i]) }
    }

    override fun stat(path: String): FileItem? {
        val b = call("Stat", path)
        if (!b.getBoolean("exists")) return null
        return FileItem(StoragePaths.name(path), path, b.getBoolean("dir"), b.getLong("size"), b.getLong("modified"), b.getString("mime") ?: "application/octet-stream")
    }

    private fun create(dir: String, name: String, mime: String): String =
        call("Create", null, Bundle().apply { putString("parent", dir); putString("name", name); putString("mime", mime) }).getString("path") ?: error("$name was not created")

    override fun mkdir(dir: String, name: String) = create(dir, name, Document.MIME_TYPE_DIR)
    override fun createFile(dir: String, name: String, mime: String) = create(dir, name, mime)

    override fun delete(path: String) {
        call("Delete", path)
    }

    override fun rename(path: String, name: String): String =
        call("Rename", null, Bundle().apply { putString("path", path); putString("name", name) }).getString("path") ?: error("$path was not renamed")

    override fun moveWithin(path: String, toDir: String): String? =
        call("Move", null, Bundle().apply { putString("path", path); putString("toDir", toDir) }).getString("path")

    private fun descriptor(path: String, mode: String): ParcelFileDescriptor =
        Channel.openArea(prefix, path, mode) ?: throw FileNotFoundException(path)

    override fun openRead(path: String): InputStream = ParcelFileDescriptor.AutoCloseInputStream(descriptor(path, "r"))
    override fun openWrite(path: String): OutputStream = ParcelFileDescriptor.AutoCloseOutputStream(descriptor(path, "wt"))
    override fun readDescriptor(path: String): ParcelFileDescriptor = descriptor(path, "r")
}

/**
 * Raw paths through the shell (D71), for what no app may reach: Android/data, Android/obb, … Listing is `find` +
 * `stat`; a file is read or written by the shell copying it through a staging folder in your shared storage
 * (".liquid-vault-staging"), which Liquid Vault reads with its All files access. Only deep paths are changed.
 */
class RawSource : FileSource {
    override val side = FileSide.RAW
    override val top: String get() = DEFAULT_TOP

    private fun shell(command: List<String>): String {
        Shell.unavailableReason()?.let { error("the shell is needed: $it") }
        val r = runBlocking { Shell.run(command, 120_000) }
        if (!r.ok) error(ShellCommands.errorSummary(r.output) ?: "the shell said no (exit ${r.exitCode})")
        return r.stdout
    }

    override fun list(dir: String): List<FileItem> {
        Shell.unavailableReason()?.let { error("the shell is needed: $it") }
        val r = runBlocking { Shell.run(ShellCommands.rawList(dir), 60_000) }
        val items = RawPaths.parse(r.stdout)
        if (items.isEmpty() && !r.ok) error(ShellCommands.errorSummary(r.output) ?: "the shell could not list $dir")
        return items
    }

    override fun stat(path: String): FileItem? = runCatching { RawPaths.parse(shell(ShellCommands.rawStat(path))).firstOrNull() }.getOrNull()

    private fun freeName(dir: String, name: String, isDir: Boolean): String {
        val taken = list(dir).map { it.name }.toSet()
        return FileNames.free(name, isDir) { it in taken }
    }

    override fun mkdir(dir: String, name: String): String {
        require(StoragePaths.validName(name)) { "not a folder name: $name" }
        val path = RawPaths.child(dir, freeName(dir, name, true))
        shell(ShellCommands.rawMkdir(path))
        return path
    }

    override fun createFile(dir: String, name: String, mime: String): String {
        require(StoragePaths.validName(name)) { "not a file name: $name" }
        return RawPaths.child(dir, freeName(dir, name, false))
    }

    override fun delete(path: String) {
        shell(ShellCommands.rawRemove(path))
    }

    override fun rename(path: String, name: String): String {
        require(StoragePaths.validName(name)) { "not a file name: $name" }
        val target = RawPaths.child(RawPaths.parent(path), name)
        if (stat(target) != null) error("$name already exists")
        shell(ShellCommands.rawMove(path, target))
        return target
    }

    override fun moveWithin(path: String, toDir: String): String {
        val target = RawPaths.child(toDir, freeName(toDir, path.substringAfterLast('/'), stat(path)?.isDir == true))
        shell(ShellCommands.rawMove(path, target))
        return target
    }

    private fun stagingFile(): File = File(staging(), UUID.randomUUID().toString())

    override fun openRead(path: String): InputStream {
        val f = stagingFile()
        shell(ShellCommands.rawCopy(path, f.path))
        return object : FileInputStream(f) {
            override fun close() {
                super.close()
                f.delete()
            }
        }
    }

    override fun openWrite(path: String): OutputStream {
        val f = stagingFile()
        return object : FileOutputStream(f) {
            private var done = false
            override fun close() {
                super.close()
                if (done) return
                done = true
                try {
                    shell(ShellCommands.rawCopy(f.path, path))
                } finally {
                    f.delete()
                }
            }
        }
    }

    override fun readDescriptor(path: String): ParcelFileDescriptor {
        val f = stagingFile()
        shell(ShellCommands.rawCopy(path, f.path))
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun child(dir: String, name: String) = RawPaths.child(dir, name)
    override fun parent(path: String) = RawPaths.parent(path)

    companion object {
        const val DEFAULT_TOP = "/storage/emulated/0/Android/data"

        /** The shell's staging folder in your shared storage; old files in it are cleared when the app starts. */
        fun staging(): File = File(Environment.getExternalStorageDirectory(), ".liquid-vault-staging").apply { mkdirs() }

        fun clearOldStaging(maxAgeMillis: Long = 24 * 3600_000L) {
            runCatching {
                val dir = File(Environment.getExternalStorageDirectory(), ".liquid-vault-staging")
                dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > maxAgeMillis }?.forEach { it.deleteRecursively() }
            }
        }
    }
}

/** The four places, as the personal copy reaches them. */
object FileSources {
    fun of(side: FileSide): FileSource = when (side) {
        FileSide.PERSONAL -> LocalSource(FileSide.PERSONAL, SideStore)
        FileSide.VAULT -> ChannelSource("store", FileSide.VAULT)
        FileSide.LOCKED -> LocalSource(FileSide.LOCKED, LockedStore)
        FileSide.RAW -> RawSource()
    }
}
