package dev.liquid.vault.core.common

import kotlinx.serialization.Serializable

/**
 * Two folders you keep alike (0.7.0, D92): what is new or newer in the first is brought to the second. One way only, and
 * nothing is ever deleted: a file replaced by a newer one stays beside it under another name.
 */
@Serializable
data class Twin(
    val id: String,
    val from: FileSide,
    val fromDir: String,
    val to: FileSide,
    val toDir: String,
    val lastAt: Long = 0,
    val lastWords: String = "",
    val lastOk: Boolean = true,
) {
    val title: String get() = StoragePaths.name(fromDir).ifEmpty { from.label }
    val route: String get() = "${TwinRules.place(from, fromDir)}  →  ${TwinRules.place(to, toDir)}"
}

@Serializable
data class TwinsFile(val version: Int = 1, val twins: List<Twin> = emptyList())

/** What happens to one file of the first folder. */
enum class TwinStep {
    /** Not there yet: copied. */
    NEW,

    /** Newer here: copied; the older one there keeps its content under another name. */
    NEWER,

    /** The same size, and the one there is not older: nothing to do. */
    SAME,

    /** Different, but the one there is newer (you changed it there), or one is a folder and the other a file: left alone. */
    LEFT,
}

object TwinRules {
    /** File times are kept in whole seconds in places: closer than this is the same time. */
    const val SLACK_MS = 2_000L

    fun place(side: FileSide, dir: String): String = side.label + if (dir.isEmpty()) "" else " › " + dir.replace("/", " › ")

    fun step(here: FileItem, there: FileItem?): TwinStep = when {
        there == null -> TwinStep.NEW
        here.isDir != there.isDir -> TwinStep.LEFT
        here.isDir -> TwinStep.SAME
        here.modified > there.modified + SLACK_MS -> TwinStep.NEWER
        here.size == there.size -> TwinStep.SAME
        else -> TwinStep.LEFT
    }

    /** Why these two folders cannot be twins, or null. The Locked folder and raw paths need you there: not for twins. */
    fun problem(from: FileSide, fromDir: String, to: FileSide, toDir: String, others: List<Twin> = emptyList()): String? = when {
        from !in SIDES || to !in SIDES -> "twins are between your personal files and the Vault's"
        fromDir.isEmpty() -> "choose a folder, not all of ${from.label}"
        from == to && (StoragePaths.inside(toDir, fromDir) || StoragePaths.inside(fromDir, toDir)) -> "a folder cannot be the twin of itself or of one inside it"
        others.any { it.from == from && it.fromDir == fromDir && it.to == to && it.toDir == toDir } -> "these two are twins already"
        else -> null
    }

    private val SIDES = setOf(FileSide.PERSONAL, FileSide.VAULT)

    /** The older file's new name: "essay (before 25 Dec).pdf". */
    fun olderName(name: String, day: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) "${name.substring(0, dot)} (before $day)${name.substring(dot)}" else "$name (before $day)"
    }

    /** "3 new, 1 newer · 47 the same · 2 left alone (changed there)". */
    fun words(new: Int, newer: Int, same: Int, left: Int): String {
        val parts = buildList {
            if (new + newer > 0) add(listOfNotNull("$new new".takeIf { new > 0 }, "$newer newer".takeIf { newer > 0 }).joinToString(", ") + " brought over")
            if (same > 0) add(if (new + newer == 0 && left == 0) "all $same the same already" else "$same the same")
            if (left > 0) add("$left left alone (changed there)")
        }
        return parts.joinToString(" · ").ifEmpty { "nothing in the folder" }
    }
}

/** Which links another app may hand to "Send to the Vault" (0.7.0, D93). */
object IncomingRules {
    /**
     * Only content links of other apps. A file: link would be opened as Liquid Vault itself, which can read its own
     * private files (the Locked folder), and so would a link to one of its own providers.
     */
    fun acceptable(scheme: String?, authority: String?, ownPackage: String): Boolean {
        if (scheme != "content") return false
        val name = authority?.substringAfterLast('@') ?: return false
        return name.isNotEmpty() && name != ownPackage && !name.startsWith("$ownPackage.")
    }

    /** The name another app gives a file, made safe for a folder here. */
    fun name(asked: String?): String {
        val clean = (asked ?: "").replace('/', '_').replace('\\', '_').replace('\u0000', '_').trim()
        return if (StoragePaths.validName(clean)) clean else "imported file"
    }

    /** The folders you sent to last, newest first, each once. */
    fun recent(list: List<String>, latest: String, keep: Int = 4): List<String> = (listOf(latest) + list.filter { it != latest }).take(keep)
}
