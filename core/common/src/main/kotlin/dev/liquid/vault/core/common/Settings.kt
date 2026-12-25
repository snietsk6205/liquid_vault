package dev.liquid.vault.core.common

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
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

/**
 * An ordered list of values from [options] (0.6.0: Home's buttons), between [minSize] and [maxSize] long, each once.
 * Stored as the values joined by commas; exported as a JSON array.
 */
class ListSetting(
    key: String,
    default: List<String>,
    /** value to label */
    val options: List<Pair<String, String>>,
    val minSize: Int,
    val maxSize: Int,
    title: String,
    summary: String = "",
    page: String,
    keywords: String = "",
    hidden: Boolean = false,
) : Setting<List<String>>(key, default, title, summary, page, keywords, hidden) {
    override fun valid(value: List<String>) =
        value.size in minSize..maxSize && value.toSet().size == value.size && value.all { v -> options.any { it.first == v } }

    fun labelOf(value: String): String = options.firstOrNull { it.first == value }?.second ?: value

    fun encode(value: List<String>): String = value.joinToString(",")

    fun decode(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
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
        SettingsPage("pills", "Pills", "Home's buttons, and what the top pills show", 0xFFFFA726, "widgets"),
        SettingsPage("motion", "Motion and feel", "How things move, how fast, haptics", 0xFF00ACC1, "sparkle"),
        SettingsPage("files", "Files", "Hidden files, order, the Locked folder, names in reports", 0xFF42A5F5, "folder"),
        SettingsPage("vault", "Vault and shell", "Refused apps, Liquid Vault in the Work tab, boot", 0xFF7E57C2, "work"),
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

    // ---- Pills (0.6.0, Med's redesign: a small pill at the top, a floating pill at the bottom; hold one to change it) ----
    /** What each of Home's buttons is called where you choose them. */
    val homeButtonOptions = listOf(
        "files" to "Files",
        "apps" to "Apps",
        "pause" to "Pause or resume",
        "lock" to "Lock now",
        "mine" to "My apps",
        "rules" to "Rules",
        "twins" to "Twins",
        "vpn" to "VPN",
        "settings" to "Settings",
        "checks" to "Checks",
    )
    val HomeButtons = ListSetting(
        "pills.homeButtons", listOf("files", "apps", "pause", "lock"), homeButtonOptions, minSize = 2, maxSize = 5,
        title = "Home's buttons",
        summary = "The buttons of Home's bottom pill, in order. Hold the pill on Home to move them, add some or take some off",
        page = "pills", keywords = "bottom pill bar buttons home order shortcuts dock add remove move",
    )
    val HomeNames = BoolSetting(
        "pills.homeNames", true, "Names under Home's buttons", "Off: only their icons, a little bigger", "pills",
        "names labels text icons bottom pill bar",
    )
    val HomePlace = ChoiceSetting(
        "pills.homePlace", "wide",
        listOf("wide" to "Wide", "left" to "Left", "right" to "Right"),
        "Wide, left or right", "Home's bottom pill as wide as the screen, or only as wide as its buttons, on the side of the hand you hold the phone with",
        "pills", "bottom pill bar place left right one hand width narrow",
    )
    val TopState = BoolSetting("pills.topState", true, "Running or paused", "Home's top pill: a dot and the Vault's state", "pills", "top pill state status running paused dot")
    val TopLock = BoolSetting("pills.topLock", true, "Locked or open", "Home's top pill: the Vault's lock", "pills", "top pill lock locked open")
    val TopShell = BoolSetting("pills.topShell", true, "Shell connected", "Home's top pill: whether Shevery is connected", "pills", "top pill shell shevery connected")
    val TopCount = BoolSetting("pills.topCount", false, "How many Vault apps", "Home's top pill", "pills", "top pill count number apps")
    val FilesCount = BoolSetting("pills.filesCount", true, "How many items", "Files' top pill: how many are in the folder", "pills", "files top pill count number items")
    val FilesFree = BoolSetting("pills.filesFree", false, "Free space", "Files' top pill: how much room the phone has left", "pills", "files top pill free space storage room left")

    // ---- Motion and feel ----
    val Feel = ChoiceSetting(
        "motion.feel", "liquid",
        listOf("calm" to "Calm", "liquid" to "Liquid", "lively" to "Lively"),
        "Feel", "How things move: Calm without overshoot, Liquid with a soft one, Lively with a bounce", "motion",
        "animation spring bounce overshoot motion feel",
    )
    val Speed = IntSetting("motion.speed", 100, 50, 200, 10, " %", "Speed", "Every animation's speed; above 100 % is quicker", "motion", "speed fast slow animation duration")
    val Wave = BoolSetting(
        "motion.wave", true, "The wave when the Vault pauses",
        "A ring runs out of your finger across the background: the colour freezes when the Vault pauses and comes back when it resumes",
        "motion", "wave ripple ring freeze pause resume animation background",
    )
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

    val ReportNames = BoolSetting(
        "files.reportNames", false, "File names in reports",
        "Off: Copy report writes ••• instead of your files' and folders' names, so you can send it to anyone", "files",
        "report privacy private names hide copy share diagnostics log",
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

    val AskRefused = BoolSetting(
        "vault.askRefused", true, "Tell me when an app is refused",
        "A notification when the access rules stop an app, with Allow on it. Home shows it too, with this on or off", "vault",
        "refused allow ask notification access rules app blocked",
    )

    val all: List<Setting<*>> = listOf(
        Background, Blur, Dim, Glass, Theme, SideColours,
        HomeButtons, HomeNames, HomePlace, TopState, TopLock, TopShell, TopCount, FilesCount, FilesFree,
        Feel, Speed, Wave, HapticsOn, ShowHidden, Sort, LockAfter, ReportNames, AskRefused, BootWirelessDebugging, BootRemindShell,
    )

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
                is List<*> -> JsonArray(v.map { JsonPrimitive(it.toString()) })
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
                // An array of values; a comma-separated text is read too (the emulator test sets it that way).
                is ListSetting -> (runCatching { element.jsonArray }.getOrNull()?.map { e -> runCatching { e.jsonPrimitive.content }.getOrNull() ?: "" }
                    ?: p?.takeIf { it.isString }?.content?.let(setting::decode))?.takeIf { setting.valid(it) }
                null -> null
            }
            if (setting == null || setting.hidden || value == null) refused += key else ok[key] = value
        }
        return ok to refused
    }

    fun readText(text: String): Pair<Map<String, Any>, List<String>> = read(Json.parseToJsonElement(text).jsonObject)
}
