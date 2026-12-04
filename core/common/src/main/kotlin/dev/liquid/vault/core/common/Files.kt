package dev.liquid.vault.core.common

import kotlinx.serialization.Serializable

/** Where the file manager looks (Phase 3, D64): your personal files, the Vault's, the Locked folder, raw paths. */
enum class FileSide(val label: String) {
    PERSONAL("Personal"),
    VAULT("Vault"),
    LOCKED("Locked"),
    RAW("Raw"),
}

/** One file or folder in the file manager. [path] is inside its side ("" for the top); a raw path is absolute. */
data class FileItem(val name: String, val path: String, val isDir: Boolean, val size: Long, val modified: Long, val mime: String)

/** Names for new files and copies, unit-tested. */
object FileNames {
    /**
     * [name] when it is free, else "name (1).ext", "name (2).ext", …: nothing is ever overwritten (D68). A folder keeps
     * its whole name ("Photos (1)").
     */
    fun free(name: String, isDir: Boolean, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.')
        val hasExt = !isDir && dot > 0
        val base = if (hasExt) name.substring(0, dot) else name
        val ext = if (hasExt) name.substring(dot) else ""
        var n = 1
        while (true) {
            val candidate = "$base ($n)$ext"
            if (!taken(candidate)) return candidate
            n++
        }
    }

    /** "1.2 MB", "340 KB", "12 bytes". */
    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes bytes"
        bytes < 1024L * 1024 -> "${bytes / 1024} KB"
        bytes < 1024L * 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0)
        else -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
    }
}

/** What would be wrong with a copy or move, before it starts (D68). */
object TransferRules {
    fun problem(fromSide: FileSide, fromPath: String, isDir: Boolean, toSide: FileSide, toDir: String, move: Boolean): String? {
        if (fromPath.isEmpty() || fromPath == "/") return "the top of a side cannot be copied or moved"
        if (fromSide == toSide) {
            val parent = if (fromSide == FileSide.RAW) RawPaths.parent(fromPath) else StoragePaths.parent(fromPath)
            if (move && parent == toDir) return "it is already in that folder"
            val inside = if (fromSide == FileSide.RAW) toDir == fromPath || toDir.startsWith("$fromPath/") else StoragePaths.inside(toDir, fromPath)
            if (isDir && inside) return "a folder cannot go into itself"
        }
        if (move && fromSide == FileSide.RAW && !RawPaths.changeable(fromPath)) return "that raw path cannot be moved (too close to the top)"
        return null
    }
}

/**
 * Raw paths, reached through the shell (Phase 3, D71): absolute, cleaned; only paths deep enough may be changed, so a
 * slip cannot remove a whole storage ("/storage/emulated/0" stays out of reach of rm).
 */
object RawPaths {
    fun clean(path: String): String? {
        if (!path.startsWith("/") || '\u0000' in path || '\n' in path) return null
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) return null
        return "/" + parts.joinToString("/")
    }

    fun parent(path: String): String = path.substringBeforeLast('/', "").ifEmpty { "/" }

    fun child(dir: String, name: String): String = if (dir == "/") "/$name" else "$dir/$name"

    fun segments(path: String): Int = path.split('/').count { it.isNotEmpty() }

    /** Deep enough to delete, rename or move: /storage/emulated/0/Android/data/<app> is 6, the storage itself is 3. */
    fun changeable(path: String): Boolean = clean(path) == path && segments(path) >= 4

    /**
     * Parses `find <dir> -mindepth 1 -maxdepth 1 -exec stat -c '%n|%s|%Y|%F' {} +` (toybox): one line per entry,
     * "path|size|mtime|type". The name is the part before the last three fields, so a "|" in it survives.
     */
    fun parse(output: String): List<FileItem> = output.lineSequence().mapNotNull { line ->
        val parts = line.trim().split('|')
        if (parts.size < 4) return@mapNotNull null
        val type = parts[parts.size - 1]
        val mtime = parts[parts.size - 2].toLongOrNull() ?: return@mapNotNull null
        val size = parts[parts.size - 3].toLongOrNull() ?: return@mapNotNull null
        val path = parts.subList(0, parts.size - 3).joinToString("|")
        val name = path.substringAfterLast('/')
        if (name.isEmpty() || name == "." || name == "..") return@mapNotNull null
        val dir = type == "directory"
        FileItem(name, path, dir, if (dir) 0L else size, mtime * 1000, if (dir) "vnd.android.document/directory" else "application/octet-stream")
    }.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() })).toList()
}

/**
 * How Files shows a folder (Settings › Files, Phase 4): entries whose name starts with a dot only when you ask for
 * them; folders first, then by name, newest first or largest first (ties by name).
 */
object FileOrder {
    fun apply(items: List<FileItem>, sort: String, showHidden: Boolean): List<FileItem> {
        val shown = if (showHidden) items else items.filter { !it.name.startsWith('.') }
        val byName = compareBy<FileItem> { it.name.lowercase() }
        val within = when (sort) {
            "date" -> compareByDescending<FileItem> { it.modified }.then(byName)
            "size" -> compareByDescending<FileItem> { it.size }.then(byName)
            else -> byName
        }
        return shown.sortedWith(compareBy<FileItem> { !it.isDir }.then(within))
    }
}

/** A file you chose to open in an app or share (D70): where it is, and until when the link works. */
@Serializable
data class ShareEntry(val side: FileSide, val path: String, val name: String, val mime: String, val size: Long, val until: Long)
