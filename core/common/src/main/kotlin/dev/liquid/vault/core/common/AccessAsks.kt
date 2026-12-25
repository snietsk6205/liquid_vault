package dev.liquid.vault.core.common

import kotlinx.serialization.Serializable

/**
 * An app the bridge refused, kept so you can allow it (0.7.0, D91): which app on which side, the folder it wanted
 * ([folder], "" when none can be offered: it asked for the top), whether it wanted to change something, and how often.
 */
@Serializable
data class AccessAsk(
    val pkg: String,
    val place: Place,
    val label: String = pkg,
    val folder: String = "",
    val write: Boolean = false,
    /** It wanted the Locked folder: only the rule's own page can allow that. */
    val locked: Boolean = false,
    val atMillis: Long = 0,
    val times: Int = 1,
) {
    val key: String get() = "$place|$pkg|$folder|$locked"

    /** One tap can allow it: there is a folder to allow, and it is not the Locked folder. */
    val quick: Boolean get() = folder.isNotEmpty() && !locked
}

/** What is waiting for your answer, and the apps you do not want to hear about, as they are saved. */
@Serializable
data class AsksFile(val version: Int = 1, val asks: List<AccessAsk> = emptyList(), val quiet: List<String> = emptyList())

/** From a refusal to a question, and from your answer to a rule. Pure and unit-tested. */
object AccessAsks {
    const val KEPT = 20

    fun quietKey(place: Place, pkg: String) = "$place|$pkg"

    /**
     * The folder a refused call was about: the folder it listed, or the one its file is in. "" when that would be the
     * whole storage: one tap never allows everything.
     */
    fun folderOf(action: BridgeAction, path: String): String {
        val clean = StoragePaths.clean(path) ?: return ""
        return when (action) {
            BridgeAction.LIST -> clean
            // "Details" does not say whether it is a file or a folder: a name with an ending is taken as a file.
            BridgeAction.DETAILS -> if (StoragePaths.name(clean).lastIndexOf('.') > 0) StoragePaths.parent(clean) else clean
            else -> StoragePaths.parent(clean)
        }
    }

    /** The question for a refused call, or null when there is nobody to ask about (the picker, Liquid Vault, unknown). */
    fun of(
        pkg: String?,
        place: Place,
        action: BridgeAction,
        path: String,
        locked: Boolean,
        ownPackage: String,
        pickers: Set<String>,
        now: Long,
    ): AccessAsk? {
        if (pkg == null || pkg == ownPackage || pkg in pickers) return null
        return AccessAsk(pkg, place, folder = if (locked) "" else folderOf(action, path), write = action.write, locked = locked, atMillis = now)
    }

    /** [ask] added: the same app and folder again is one question, counted. The newest first, at most [KEPT]. */
    fun add(file: AsksFile, ask: AccessAsk): AsksFile {
        if (quietKey(ask.place, ask.pkg) in file.quiet) return file
        val before = file.asks.firstOrNull { it.key == ask.key }
        val merged = if (before == null) ask else ask.copy(write = before.write || ask.write, times = before.times + ask.times)
        return file.copy(asks = (listOf(merged) + file.asks.filter { it.key != ask.key }).take(KEPT))
    }

    /** The questions still open: those the rules answer by now are left out. */
    fun open(file: AsksFile, rules: List<AppRule>): List<AccessAsk> = file.asks.filterNot { answered(it, rules) }

    private fun answered(ask: AccessAsk, rules: List<AppRule>): Boolean {
        val rule = AccessRules.ruleFor(rules, ask.pkg, ask.place) ?: return false
        if (ask.locked) return rule.locked == LockedAccess.WRITE || (rule.locked == LockedAccess.READ && !ask.write)
        val reaches = when (rule.reach) {
            Reach.NONE -> false
            Reach.ALL -> true
            Reach.FOLDERS -> if (ask.folder.isEmpty()) rule.folders.isNotEmpty() else rule.folders.any { StoragePaths.inside(ask.folder, it) }
        }
        return reaches && (rule.write || !ask.write)
    }

    /**
     * The app's rule once you allow [ask]: its folder joins the ones it has. [write] is one switch for all of an app's
     * folders, so allowing changes here allows them in its other folders too ([widens] says when); it is never taken
     * away here.
     */
    fun allow(existing: AppRule?, ask: AccessAsk, write: Boolean): AppRule {
        require(ask.quick) { "this needs the app's own page" }
        val rule = existing ?: AppRule(ask.pkg, ask.place, ask.label)
        val folders = if (rule.reach == Reach.FOLDERS) rule.folders else emptyList()
        return rule.copy(
            reach = if (rule.reach == Reach.ALL) Reach.ALL else Reach.FOLDERS,
            folders = if (rule.reach == Reach.ALL) emptyList() else (folders + ask.folder).distinct(),
            write = write || (rule.reach != Reach.NONE && rule.write),
        )
    }

    /** What else allowing changes opens, in words; null when it is only this folder. */
    fun widens(existing: AppRule?, ask: AccessAsk): String? = when {
        existing == null || existing.write || existing.reach == Reach.NONE -> null
        existing.reach == Reach.ALL -> "It reads all ${across(ask.place)} already: it could then change all of them."
        else -> existing.folders.count { !StoragePaths.inside(it, ask.folder) }.takeIf { it > 0 }
            ?.let { "It could then change files in its other folder${if (it == 1) "" else "s"} too ($it)." }
    }

    /** "personal files" or "Vault files": the Vault keeps its capital in the middle of a sentence. */
    private fun across(place: Place): String = AccessRules.acrossName(place).let { if (it.startsWith("Vault")) it else it.lowercase() }

    /** "wanted to change files in Documents › Notes". */
    fun words(ask: AccessAsk): String {
        val across = across(ask.place)
        val verb = if (ask.write) "change" else "read"
        return when {
            ask.locked -> "wanted to $verb the Locked folder"
            ask.folder.isEmpty() -> "wanted to $verb the $across"
            else -> "wanted to $verb files in ${ask.folder.replace("/", " › ")} ($across)"
        }
    }
}
