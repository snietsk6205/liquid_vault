package dev.liquid.vault.bridge

import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import dev.liquid.vault.Env
import dev.liquid.vault.core.common.FileItem
import dev.liquid.vault.core.common.FileNames
import dev.liquid.vault.core.common.StoragePaths
import java.io.File
import java.io.FileNotFoundException

/**
 * A folder tree served safely: list, details, open, create, rename, move, delete — always inside [root]: paths are
 * cleaned and the real (canonical) file must stay inside, so neither ".." nor a link leads out. Nothing is overwritten:
 * a new name that is taken becomes "name (1)". Used for a side's storage ([SideStore], Phase 2) and for the Locked
 * folder ([LockedStore], Phase 3).
 */
open class DirStore(private val rootOf: () -> File) {
    fun root(): File = rootOf()

    fun resolve(relative: String): File? {
        val clean = StoragePaths.clean(relative) ?: return null
        val base = root().canonicalFile
        val f = File(base, clean).canonicalFile
        val inside = f.path == base.path || f.path.startsWith(base.path + File.separator)
        return f.takeIf { inside }
    }

    protected fun existing(relative: String): File = resolve(relative)?.takeIf { it.exists() } ?: throw FileNotFoundException(relative)

    fun mimeOf(file: File): String = if (file.isDirectory) Document.MIME_TYPE_DIR else
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"

    /** Why a folder could not be listed when Android gave nothing back (no permission). */
    protected open fun cannotList(): Nothing = throw IllegalStateException("this folder cannot be read")

    /** A folder's entries, folders first, by name. */
    fun items(relative: String): List<FileItem> {
        val dir = existing(relative).takeIf { it.isDirectory } ?: throw FileNotFoundException("$relative is not a folder")
        val files = dir.listFiles() ?: cannotList()
        val clean = StoragePaths.clean(relative) ?: ""
        return files.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).map { itemOf(it, StoragePaths.child(clean, it.name)) }
    }

    private fun itemOf(f: File, path: String) = FileItem(f.name, path, f.isDirectory, if (f.isFile) f.length() else 0L, f.lastModified(), mimeOf(f))

    fun item(relative: String): FileItem? {
        val clean = StoragePaths.clean(relative) ?: return null
        val f = resolve(clean)?.takeIf { it.exists() } ?: return null
        return itemOf(f, clean)
    }

    /** A folder's entries in the shape the channel sends (the bridge reads it). */
    fun list(relative: String): Bundle {
        val list = items(relative)
        return Bundle().apply {
            putStringArray("names", list.map { it.name }.toTypedArray())
            putBooleanArray("dirs", list.map { it.isDir }.toBooleanArray())
            putLongArray("sizes", list.map { it.size }.toLongArray())
            putLongArray("modified", list.map { it.modified }.toLongArray())
            putStringArray("mimes", list.map { it.mime }.toTypedArray())
        }
    }

    /** One entry's details; "exists" is false when there is nothing at that path. */
    fun stat(relative: String): Bundle {
        val it = item(relative)
        return Bundle().apply {
            putBoolean("exists", it != null)
            if (it != null) {
                putBoolean("dir", it.isDir)
                putLong("size", it.size)
                putLong("modified", it.modified)
                putString("mime", it.mime)
            }
        }
    }

    /** Creates a file or a folder in [parent], with a free name; returns its path. */
    fun create(parent: String, name: String, mime: String): String {
        require(StoragePaths.validName(name)) { "not a file name: $name" }
        val dir = existing(parent).takeIf { it.isDirectory } ?: throw FileNotFoundException("$parent is not a folder")
        val isDir = mime == Document.MIME_TYPE_DIR
        val target = File(dir, FileNames.free(name, isDir) { File(dir, it).exists() })
        val ok = if (isDir) target.mkdir() else target.createNewFile()
        if (!ok) { if (dir.listFiles() == null) cannotList() else error("could not create ${target.name}") }
        return StoragePaths.child(StoragePaths.clean(parent) ?: "", target.name)
    }

    fun delete(relative: String) {
        require((StoragePaths.clean(relative) ?: "").isNotEmpty()) { "the top cannot be deleted" }
        val f = existing(relative)
        if (!f.deleteRecursively()) error("could not delete ${f.name}")
    }

    /** Renames a file or folder in place; returns its new path. */
    fun rename(relative: String, name: String): String {
        require(StoragePaths.validName(name)) { "not a file name: $name" }
        val clean = StoragePaths.clean(relative)?.takeIf { it.isNotEmpty() } ?: error("the top cannot be renamed")
        val f = existing(clean)
        val target = File(f.parentFile, name)
        if (target.exists()) error("$name already exists")
        if (!f.renameTo(target)) error("could not rename ${f.name}")
        return StoragePaths.child(StoragePaths.parent(clean), name)
    }

    /** Moves a file or folder into [toDir] of the same tree (a free name if taken); returns its new path. */
    fun move(relative: String, toDir: String): String {
        val clean = StoragePaths.clean(relative)?.takeIf { it.isNotEmpty() } ?: error("the top cannot be moved")
        val f = existing(clean)
        val dir = existing(toDir).takeIf { it.isDirectory } ?: throw FileNotFoundException("$toDir is not a folder")
        if (f.isDirectory && (dir.canonicalPath == f.canonicalPath || dir.canonicalPath.startsWith(f.canonicalPath + File.separator))) error("a folder cannot go into itself")
        val target = File(dir, FileNames.free(f.name, f.isDirectory) { File(dir, it).exists() })
        if (!f.renameTo(target)) error("could not move ${f.name}")
        return StoragePaths.child(StoragePaths.clean(toDir) ?: "", target.name)
    }

    /** Opens a file ("r", "w", "wt", "wa", "rw", "rwt"); writing creates it if needed, inside its folder only. */
    fun open(relative: String, mode: String): ParcelFileDescriptor {
        val f = resolve(relative) ?: throw FileNotFoundException(relative)
        if (f.isDirectory) throw FileNotFoundException("$relative is a folder")
        if (mode == "r" && !f.exists()) throw FileNotFoundException(relative)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
    }
}

/**
 * This copy's own side's storage, served to the other copy through the channel for the bridge (Phase 2, D58) and read
 * by the file manager (Phase 3). It needs All files on its side: the Vault copy gives it to itself as the owner, the
 * personal copy asks you.
 */
object SideStore : DirStore({ Environment.getExternalStorageDirectory() }) {
    /** Whether this copy may read every file of its side (All files). */
    fun canReadAll(): Boolean = Environment.isExternalStorageManager()

    override fun cannotList(): Nothing = throw IllegalStateException(
        if (Env.isVaultSide) "the Vault copy may not read all of the Vault's files yet (it allows itself when it starts): try again"
        else "Liquid Vault may not read your personal files yet: allow \"All files access\" for it (Home › Access rules)",
    )

    /** What the bridge's root shows about this side. */
    fun info(): Bundle = Bundle().apply {
        putBoolean("allFiles", canReadAll())
        putString("root", root().path)
        putLong("free", runCatching { root().usableSpace }.getOrDefault(-1L))
    }
}

/**
 * The Locked folder (brief decision 5, Phase 3, D65): a folder in the personal copy's private storage, which no other
 * app sees, not even one with All files. Liquid Vault opens it after Android's own check (fingerprint, face or PIN);
 * other apps reach it only through the bridge, with a rule.
 */
object LockedStore : DirStore({ File(Env.app.filesDir, "locked").apply { mkdirs() } })
