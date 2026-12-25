package dev.liquid.vault.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.7.0's rules: refused apps you can allow, twin folders, files sent in, names in reports. */
class SevenTest {
    private val own = "dev.liquid.vault"
    private val pickers = setOf("com.android.documentsui")

    private fun ask(action: BridgeAction, path: String, pkg: String? = "org.app", locked: Boolean = false) =
        AccessAsks.of(pkg, Place.VAULT, action, path, locked, own, pickers, now = 5)

    @Test
    fun aRefusalAsksForTheFolderOfTheFile() {
        assertEquals("Documents/Notes", ask(BridgeAction.READ, "Documents/Notes/a.txt")!!.folder)
        assertEquals("Documents/Notes", ask(BridgeAction.LIST, "Documents/Notes")!!.folder)
        assertEquals("Documents/Notes", ask(BridgeAction.DETAILS, "Documents/Notes/a.txt")!!.folder)
        assertEquals("Documents/Notes", ask(BridgeAction.DETAILS, "Documents/Notes")!!.folder)
        assertEquals("Download", ask(BridgeAction.CREATE, "Download/new.pdf")!!.folder)
        assertTrue(ask(BridgeAction.CREATE, "Download/new.pdf")!!.write)
    }

    @Test
    fun oneTapNeverAllowsEverything() {
        for (a in listOf(ask(BridgeAction.LIST, "")!!, ask(BridgeAction.READ, "a.txt")!!, ask(BridgeAction.READ, "Private/a.txt", locked = true)!!, ask(BridgeAction.READ, "../a.txt")!!)) {
            assertFalse(a.quick)
            assertThrows(IllegalArgumentException::class.java) { AccessAsks.allow(null, a, write = false) }
        }
    }

    @Test
    fun nobodyIsAskedAboutThePickerOrLiquidVault() {
        assertNull(ask(BridgeAction.LIST, "Documents", pkg = "com.android.documentsui"))
        assertNull(ask(BridgeAction.LIST, "Documents", pkg = own))
        assertNull(ask(BridgeAction.LIST, "Documents", pkg = null))
    }

    @Test
    fun theSameQuestionIsCountedAndQuietAppsAreNotAsked() {
        var f = AsksFile()
        f = AccessAsks.add(f, ask(BridgeAction.READ, "Documents/a.txt")!!)
        f = AccessAsks.add(f, ask(BridgeAction.LIST, "Download")!!)
        f = AccessAsks.add(f, ask(BridgeAction.WRITE, "Documents/b.txt")!!)
        assertEquals(listOf("Documents", "Download"), f.asks.map { it.folder })
        assertEquals(2, f.asks[0].times)
        assertTrue(f.asks[0].write)
        // Reading again does not forget that it wanted to change something.
        f = AccessAsks.add(f, ask(BridgeAction.READ, "Documents/a.txt")!!)
        assertTrue(f.asks[0].write)
        val quiet = AsksFile(quiet = listOf(AccessAsks.quietKey(Place.VAULT, "org.app")))
        assertEquals(quiet, AccessAsks.add(quiet, ask(BridgeAction.LIST, "Download")!!))
        var many = AsksFile()
        repeat(50) { many = AccessAsks.add(many, ask(BridgeAction.LIST, "Documents/$it")!!) }
        assertEquals(AccessAsks.KEPT, many.asks.size)
        assertEquals("Documents/49", many.asks[0].folder)
    }

    @Test
    fun allowingMakesARuleTheBridgeAccepts() {
        val a = ask(BridgeAction.WRITE, "Download/a.pdf")!!
        val rules = AccessRules.put(emptyList(), AccessAsks.allow(null, a, write = true))
        val d = AccessRules.decide(rules, Place.VAULT, "org.app", BridgeAction.WRITE, "Download/a.pdf", own, pickers)
        assertTrue(d is BridgeDecision.Allowed)
        assertTrue(AccessRules.decide(rules, Place.VAULT, "org.app", BridgeAction.READ, "Documents/x", own, pickers) is BridgeDecision.Refused)
        assertTrue(AccessAsks.open(AsksFile(asks = listOf(a)), rules).isEmpty())
        // Read-only does not answer a question about changing files.
        val readOnly = AccessRules.put(emptyList(), AccessAsks.allow(null, a, write = false))
        assertEquals(listOf(a), AccessAsks.open(AsksFile(asks = listOf(a)), readOnly))
    }

    @Test
    fun allowingKeepsWhatTheAppHad() {
        val had = AppRule("org.app", Place.VAULT, own = OwnFiles.MEDIA, reach = Reach.FOLDERS, folders = listOf("DCIM"), locked = LockedAccess.READ)
        val next = AccessAsks.allow(had, ask(BridgeAction.READ, "Download/a.pdf")!!, write = false)
        assertEquals(listOf("DCIM", "Download"), next.folders)
        assertEquals(OwnFiles.MEDIA, next.own)
        assertEquals(LockedAccess.READ, next.locked)
        assertFalse(next.write)
        // Changing files is one switch for all of an app's folders: it is said before, and never taken away.
        val ask = ask(BridgeAction.WRITE, "Download/a.pdf")!!
        assertNotNull(AccessAsks.widens(had, ask))
        assertNull(AccessAsks.widens(null, ask))
        assertNull(AccessAsks.widens(had.copy(folders = listOf("Download")), ask))
        assertTrue(AccessAsks.allow(had.copy(write = true), ask, write = false).write)
        val all = AccessAsks.allow(had.copy(reach = Reach.ALL, folders = emptyList()), ask, write = true)
        assertEquals(Reach.ALL, all.reach)
        assertTrue(all.write)
    }

    private fun f(size: Long, modified: Long, dir: Boolean = false) = FileItem("a", "a", dir, size, modified, "x/y")

    @Test
    fun twinsCopyOnlyWhatIsNewOrNewer() {
        assertEquals(TwinStep.NEW, TwinRules.step(f(1, 0), null))
        assertEquals(TwinStep.NEWER, TwinRules.step(f(1, 100_000), f(1, 50_000)))
        // A copy made by hand before has a later time and the same size.
        assertEquals(TwinStep.SAME, TwinRules.step(f(7, 50_000), f(7, 100_000)))
        assertEquals(TwinStep.SAME, TwinRules.step(f(7, 50_900), f(7, 50_000)))
        // Edited over there since: left alone.
        assertEquals(TwinStep.LEFT, TwinRules.step(f(7, 50_000), f(9, 100_000)))
        assertEquals(TwinStep.LEFT, TwinRules.step(f(7, 900_000), f(0, 0, dir = true)))
        assertEquals(TwinStep.SAME, TwinRules.step(f(0, 900_000, dir = true), f(0, 0, dir = true)))
    }

    @Test
    fun twinsThatMakeNoSenseAreRefused() {
        assertNull(TwinRules.problem(FileSide.PERSONAL, "Documents", FileSide.VAULT, "Documents"))
        assertNotNull(TwinRules.problem(FileSide.PERSONAL, "", FileSide.VAULT, "Documents"))
        assertNotNull(TwinRules.problem(FileSide.PERSONAL, "Documents", FileSide.PERSONAL, "Documents/Backup"))
        assertNotNull(TwinRules.problem(FileSide.PERSONAL, "Documents/Backup", FileSide.PERSONAL, "Documents"))
        assertNotNull(TwinRules.problem(FileSide.LOCKED, "a", FileSide.VAULT, "b"))
        assertNotNull(TwinRules.problem(FileSide.PERSONAL, "Documents", FileSide.VAULT, "Documents", listOf(Twin("1", FileSide.PERSONAL, "Documents", FileSide.VAULT, "Documents"))))
    }

    @Test
    fun twinWords() {
        assertEquals("essay (before 25 Dec).pdf", TwinRules.olderName("essay.pdf", "25 Dec"))
        assertEquals("notes (before 25 Dec)", TwinRules.olderName("notes", "25 Dec"))
        assertEquals("3 new, 1 newer brought over · 47 the same · 2 left alone (changed there)", TwinRules.words(3, 1, 47, 2))
        assertEquals("all 51 the same already", TwinRules.words(0, 0, 51, 0))
        assertEquals("nothing in the folder", TwinRules.words(0, 0, 0, 0))
    }

    @Test
    fun onlyLinksOfOtherAppsComeIn() {
        assertTrue(IncomingRules.acceptable("content", "media", own))
        assertTrue(IncomingRules.acceptable("content", "dev.liquid.vaultish.files", own))
        assertFalse(IncomingRules.acceptable("file", "", own))
        assertFalse(IncomingRules.acceptable("content", null, own))
        for (mine in listOf("$own.share", "$own.channel", "10@$own.channel", "0@$own.bridge.personal")) assertFalse(mine, IncomingRules.acceptable("content", mine, own))
        assertEquals(".._.._x.txt", IncomingRules.name("../../x.txt"))
        assertEquals("imported file", IncomingRules.name(".."))
        assertEquals("imported file", IncomingRules.name(null))
        assertEquals(listOf("b", "a", "c"), IncomingRules.recent(listOf("a", "b", "c"), "b"))
    }

    @Test
    fun reportsHideNames() {
        assertEquals("Documents/•••/•••.pdf", Names.hidePath("Documents/School/my essay.pdf"))
        assertEquals("Locked folder: •••/•••.jpg", Names.hidePath("Locked folder: Private/me.jpg"))
        assertEquals("Vault › Documents › •••", Names.hidePath("Vault › Documents › School"))
        val line = "Copied 3 files (1 MB) to ${Names.mark("Vault › Documents › School")}"
        assertEquals("Copied 3 files (1 MB) to Vault › Documents › •••", Names.hide(line))
        assertEquals("Copied 3 files (1 MB) to Vault › Documents › School", Names.show(line))
        assertEquals("plain", Names.hide("plain"))
    }

    @Test
    fun linesOfOlderVersionsAreHiddenToo() {
        assertEquals(
            "[V] org.app (user 10) read Download/•••.pdf: REFUSED (org.app may reach only its chosen folders: •••)",
            Names.hide("[V] org.app (user 10) read Download/my: odd name.pdf: REFUSED (org.app may reach only its chosen folders: Documents/School, X)"),
        )
        assertEquals("Files: Copied 46 files (12.0 MB) to Vault › Documents › •••", Names.hide("Files: Copied 46 files (12.0 MB) to Vault › Documents › School"))
        assertEquals("open /storage/emulated/0/•••", Names.hide("open /storage/emulated/0/Documents/it's me.pdf: failed (No such file)"))
        assertEquals("kept content://10@dev.liquid.vault.channel/•••", Names.hide("kept content://10@dev.liquid.vault.channel/store/School"))
    }

    @Test
    fun theAccessLogOfAReportHidesNames() {
        val e = AccessEntry(0, "V", "org.app", 10, "read", "Documents/School/essay.pdf", false, "org.app may reach only its chosen folders: Music/Mine")
        val hidden = Report.accessSummary(listOf(e), names = false).joinToString("\n")
        assertFalse(hidden.contains("School") || hidden.contains("essay") || hidden.contains("Mine"))
        assertTrue(hidden.contains("Documents/•••/•••.pdf"))
        assertTrue(Report.accessSummary(listOf(e)).joinToString("\n").contains("essay.pdf"))
    }
}
