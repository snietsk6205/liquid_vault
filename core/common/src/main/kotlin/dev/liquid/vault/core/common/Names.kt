package dev.liquid.vault.core.common

/**
 * File and folder names in reports (0.7.0, D94). A report is made to be sent to someone, and names say what you keep:
 * lines that name a file put it between two marks ([mark]); on the phone the marks are taken out ([show]), and a report
 * hides what is between them ([hide]) unless you want the names in it (Settings › Files).
 */
object Names {
    private const val OPEN = '\uE000'
    private const val CLOSE = '\uE001'
    private const val DOTS = "•••"

    /** Android's own folders say nothing about you: they stay readable, so a report still says where something was. */
    private val common = setOf(
        "Alarms", "Android", "Audiobooks", "DCIM", "Documents", "Download", "Movies", "Music", "Notifications", "Pictures",
        "Podcasts", "Recordings", "Ringtones", "Camera", "Screenshots", "data", "obb", "media", "(top)",
    )

    fun mark(path: String): String = "$OPEN$path$CLOSE"

    fun show(text: String): String = if (OPEN !in text && CLOSE !in text) text else text.filter { it != OPEN && it != CLOSE }

    /** "Documents/School/essay.pdf" → "Documents/•••/•••.pdf". */
    fun hidePath(path: String): String {
        // "Locked folder: Private/a.pdf": where it is stays, as the access log writes it.
        place.find(path)?.let { return it.value + hidePath(path.substring(it.value.length)) }
        val sep = if (" › " in path) " › " else "/"
        val parts = path.split(sep)
        return parts.mapIndexed { i, part ->
            when {
                part.isEmpty() || part in common || part == DOTS -> part
                i == 0 && FileSide.entries.any { it.label == part } -> part
                else -> DOTS + ending(part)
            }
        }.joinToString(sep)
    }

    /** ".pdf" of "essay.pdf"; nothing when what follows the last dot does not look like a file's ending. */
    private fun ending(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0) return ""
        val end = name.substring(dot + 1)
        return if (end.length in 1..5 && end.all { it.isLetterOrDigit() && it.code < 128 }) ".$end" else ""
    }

    private val place = Regex("""^(Locked folder|Personal|Vault|Locked|Raw): """)
    private val marked = Regex("$OPEN([^$CLOSE]*)$CLOSE?")
    private val refused = Regex("""(\] \S+ \(user \d+\) (?:details|list|read|write|create|delete|rename) )(.+?)(: REFUSED)""")
    private val copiedTo = Regex("""((?:Copied|Moved|Stopped|copied|moved)[^›]* to (?:Personal|Vault|Locked|Raw) › )(.+)$""")
    private val chosenFolders = Regex("""(only its chosen folders: ).+?(\)?)$""")
    private val storage = Regex("""(/storage/emulated/\d+/|/sdcard/).*$""")
    private val link = Regex("""(content://[^/\s]+/)\S+""")

    /**
     * One line of a log or a check, without names: what is marked, what older versions logged without marks (refusals,
     * copies), and any full path or content link (an error can carry one). After a full path the rest of the line goes
     * too: a name can hold any character, so there is no safe place to stop.
     */
    fun hide(line: String): String {
        var t = marked.replace(line) { hidePath(it.groupValues[1]) }
        t = refused.replace(t) { it.groupValues[1] + hidePath(it.groupValues[2]) + it.groupValues[3] }
        t = chosenFolders.replace(t) { it.groupValues[1] + DOTS + it.groupValues[2] }
        t = copiedTo.replace(t) { it.groupValues[1] + hidePath(it.groupValues[2]) }
        t = storage.replace(t) { it.groupValues[1] + DOTS }
        return link.replace(t) { it.groupValues[1] + DOTS }
    }
}
