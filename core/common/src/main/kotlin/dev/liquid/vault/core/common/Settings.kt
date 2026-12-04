package dev.liquid.vault.core.common

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One option, declared once (the Liquid kit's registry, liquid-android settings.md; Phase 4, D72). The settings
 * screens, search, reset, the "changed" dots, recently changed and export/import are generated from these
 * declarations. Keys never change once shipped.
 */
sealed class Setting<T>(
    val key: String,
    val default: T,
    val title: String,
    val summary: String,
    /** The page it is on (a [SettingsPage] id). */
    val page: String,
    val keywords: String,
    /** Internal state stored like a setting but never shown. */
    val hidden: Boolean,
) {
    val searchText: String get() = "$title $summary $keywords".lowercase()

    /** Whether [value] is one this option can take (import refuses the rest). */
    abstract fun valid(value: T): Boolean
}

class BoolSetting(key: String, default: Boolean, title: String, summary: String = "", page: String, keywords: String = "", hidden: Boolean = false) :
    Setting<Boolean>(key, default, title, summary, page, keywords, hidden) {
    override fun valid(value: Boolean) = true
}

class IntSetting(
    key: String,
    default: Int,
    val min: Int,
    val max: Int,
    val step: Int = 1,
    val unit: String = "",
    title: String,
    summary: String = "",
    page: String,
    keywords: String = "",
    hidden: Boolean = false,
) : Setting<Int>(key, default, title, summary, page, keywords, hidden) {
    override fun valid(value: Int) = value in min..max
    fun label(value: Int) = "$value$unit"
}

class ChoiceSetting(
    key: String,
    default: String,
    /** value to label */
    val options: List<Pair<String, String>>,
    title: String,
    summary: String = "",
    page: String,
    keywords: String = "",
    hidden: Boolean = false,
) : Setting<String>(key, default, title, summary, page, keywords, hidden) {
    override fun valid(value: String) = options.any { it.first == value }
    fun labelOf(value: String): String = options.firstOrNull { it.first == value }?.second ?: value
}

/** A page of Settings, with its hue and icon name (the first screen lists them, liquid-android design.md §5). */
data class SettingsPage(val id: String, val title: String, val summary: String, val hue: Long, val icon: String)

/**
 * Liquid Vault's options. The two boot options keep the keys they had since 0.2.0 (`opt_boot_…`), so nothing you set
 * is lost; the rest are new in 0.5.0.
 */
object VaultSettings {
    val pages = listOf(
        SettingsPage("look", "Look", "Background, glass, light or dark, the sides' colours", 0xFFEC407A, "palette"),
        SettingsPage("motion", "Motion and feel", "How things move, how fast, haptics", 0xFF00ACC1, "sparkle"),
        SettingsPage("files", "Files", "Hidden files, order, when the Locked folder locks", 0xFF42A5F5, "folder"),
        SettingsPage("vault", "Vault and shell", "Liquid Vault in the Work tab, what happens at boot", 0xFF7E57C2, "work"),
        SettingsPage("backup", "Backup", "Settings and access rules in one file", 0xFF66BB6A, "save"),
    )

    // ---- Look ----
    val Background = ChoiceSetting(
        "look.background", "wallpaper",
        listOf("wallpaper" to "Wallpaper colours", "picture" to "A picture", "plain" to "Plain"),
        "Background", "What Liquid Vault draws behind its screens; the glass bends it (Med's choice: wallpaper colours)",
        "look", "background wallpaper picture image gradient plain colour color",
    )
    val Blur = IntSetting("look.blur", 16, 0, 40, 2, " dp", "Picture blur", "How soft your picture is behind the screens", "look", "blur soft picture background")
    val Dim = IntSetting("look.dim", 30, 0, 80, 5, " %", "Picture dim", "How much darker your picture is, so text stays easy to read", "look", "dim dark picture background contrast")
    val Glass = ChoiceSetting(
        "look.glass", "full",
        listOf("full" to "Liquid", "frosted" to "Frosted", "tint" to "Tinted"),
        "Glass", "Liquid bends and blurs what is behind; Frosted only blurs; Tinted is a see-through colour (the lightest)",
        "look", "glass liquid frosted blur tint refraction transparency",
    )
    val Theme = ChoiceSetting(
        "look.theme", "system",
        listOf("system" to "Like the phone", "light" to "Light", "dark" to "Dark"),
        "Light or dark", "Like the phone follows Android's dark mode", "look", "dark light night theme mode",
    )
    val SideColours = BoolSetting(
        "look.sideColours", true, "A colour per side",
        "The Vault in purple and your personal side in blue, so you always see where you are (the rest follows your wallpaper)",
        "look", "colour color side vault personal purple blue accent",
    )

    // ---- Motion and feel ----
    val Feel = ChoiceSetting(
        "motion.feel", "liquid",
        listOf("calm" to "Calm", "liquid" to "Liquid", "lively" to "Lively"),
        "Feel", "How things move: Calm without overshoot, Liquid with a soft one, Lively with a bounce", "motion",
        "animation spring bounce overshoot motion feel",
    )
    val Speed = IntSetting("motion.speed", 100, 50, 200, 10, " %", "Speed", "Every animation's speed; above 100 % is quicker", "motion", "speed fast slow animation duration")
    val HapticsOn = BoolSetting("motion.haptics", true, "Haptics", "A light tick when something snaps, is chosen or done", "motion", "haptic vibration tick feedback")

    // ---- Files ----
    val ShowHidden = BoolSetting("files.showHidden", false, "Show hidden files", "Files and folders whose name starts with a dot", "files", "hidden dot files nomedia")
    val Sort = ChoiceSetting(
        "files.sort", "name",
        listOf("name" to "Name", "date" to "Newest first", "size" to "Largest first"),
        "Order", "How Files lists what is in a folder (folders always come first)", "files", "sort order name date size",
    )
    val LockAfter = ChoiceSetting(
        "files.lockAfter", "leave",
        listOf("leave" to "When you leave", "1m" to "1 minute after", "5m" to "5 minutes after"),
        "The Locked folder locks", "After you leave Liquid Vault; it then asks for your fingerprint or PIN again", "files",
        "locked folder lock time fingerprint pin biometric",
    )

    // ---- Vault and shell (the two boot options keep their 0.2.0 keys) ----
    val BootWirelessDebugging = BoolSetting(
        "opt_boot_wireless_debugging", false, "Turn wireless debugging on at boot",
        "So Shevery can start after a restart; needs a one-time adb permission (the page shows the command)", "vault",
        "wireless debugging adb boot restart shevery",
    )
    val BootRemindShell = BoolSetting(
        "opt_boot_remind_shell", false, "Remind me to start Shevery",
        "A notification after a restart while the shell is off", "vault", "remind notification shevery shell boot",
    )

    val all: List<Setting<*>> = listOf(Background, Blur, Dim, Glass, Theme, SideColours, Feel, Speed, HapticsOn, ShowHidden, Sort, LockAfter, BootWirelessDebugging, BootRemindShell)

    fun byKey(key: String): Setting<*>? = all.firstOrNull { it.key == key }

    fun onPage(page: String): List<Setting<*>> = all.filter { it.page == page && !it.hidden }

    fun page(id: String): SettingsPage? = pages.firstOrNull { it.id == id }
}

/** A search hit: the option and where it is ("Look › Glass"). */
data class SettingsHit(val setting: Setting<*>, val path: String, val titleMatch: Boolean)

/**
 * Settings search (liquid-android settings.md §5): title, summary, keywords and the page's name; title matches first;
 * one typing mistake forgiven in words of four letters or more.
 */
object SettingsSearch {
    fun find(query: String, settings: List<Setting<*>> = VaultSettings.all, pages: List<SettingsPage> = VaultSettings.pages): List<SettingsHit> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return settings.filter { !it.hidden }.mapNotNull { s ->
            val page = pages.firstOrNull { it.id == s.page }
            val hay = (s.searchText + " " + (page?.title ?: "")).lowercase()
            val hayWords = hay.split(' ', ',', '(', ')', ':', ';', '.').filter { it.isNotBlank() }
            if (!words.all { w -> hay.contains(w) || (w.length >= 4 && hayWords.any { near(it, w) }) }) return@mapNotNull null
            SettingsHit(s, pathOf(s, pages), words.all { s.title.lowercase().contains(it) })
        }.sortedByDescending { it.titleMatch }
    }

    /** Where an option is: "Look › Glass". */
    fun pathOf(s: Setting<*>, pages: List<SettingsPage> = VaultSettings.pages): String = "${pages.firstOrNull { it.id == s.page }?.title ?: s.page} › ${s.title}"

    /** Equal but for one letter changed, added or missing (or a word that starts with it). */
    fun near(word: String, typed: String): Boolean {
        if (word.startsWith(typed)) return true
        if (kotlin.math.abs(word.length - typed.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < word.length && j < typed.length) {
            if (word[i] == typed[j]) { i++; j++; continue }
            if (++edits > 1) return false
            when {
                word.length > typed.length -> i++
                word.length < typed.length -> j++
                else -> { i++; j++ }
            }
        }
        return edits + (word.length - i) + (typed.length - j) <= 1
    }
}

/**
 * Export and import of settings (liquid-android settings.md §6): only values that differ from the default, as JSON;
 * import takes only options it knows, with values they can take, and says what it skipped.
 */
object SettingsIo {
    private val json = Json { prettyPrint = true }

    fun export(values: Map<String, Any>): JsonObject = JsonObject(
        values.filterKeys { VaultSettings.byKey(it)?.hidden == false }.mapValues { (_, v) ->
            when (v) {
                is Boolean -> JsonPrimitive(v)
                is Int -> JsonPrimitive(v)
                else -> JsonPrimitive(v.toString())
            }
        },
    )

    fun exportText(values: Map<String, Any>): String = json.encodeToString(JsonObject.serializer(), export(values))

    /** The values to set, and the keys refused (unknown, wrong kind, out of range). */
    fun read(obj: JsonObject): Pair<Map<String, Any>, List<String>> {
        val ok = mutableMapOf<String, Any>()
        val refused = mutableListOf<String>()
        for ((key, element) in obj) {
            val setting = VaultSettings.byKey(key)
            val p = runCatching { element.jsonPrimitive }.getOrNull()
            val value: Any? = when (setting) {
                is BoolSetting -> p?.booleanOrNull
                is IntSetting -> p?.intOrNull?.takeIf { setting.valid(it) }
                is ChoiceSetting -> p?.takeIf { it.isString }?.content?.takeIf { setting.valid(it) }
                null -> null
            }
            if (setting == null || setting.hidden || value == null) refused += key else ok[key] = value
        }
        return ok to refused
    }

    fun readText(text: String): Pair<Map<String, Any>, List<String>> = read(Json.parseToJsonElement(text).jsonObject)
}
