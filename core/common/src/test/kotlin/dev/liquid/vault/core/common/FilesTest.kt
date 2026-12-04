package dev.liquid.vault.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FilesTest {
    @Test
    fun nothingIsOverwritten() {
        val taken = setOf("report.pdf", "report (1).pdf", "Photos")
        assertEquals("new.pdf", FileNames.free("new.pdf", false) { it in taken })
        assertEquals("report (2).pdf", FileNames.free("report.pdf", false) { it in taken })
        assertEquals("Photos (1)", FileNames.free("Photos", true) { it in taken })
        assertEquals(".nomedia (1)", FileNames.free(".nomedia", false) { it == ".nomedia" })
        assertEquals("archive.tar (1).gz", FileNames.free("archive.tar.gz", false) { it == "archive.tar.gz" })
    }

    @Test
    fun sizesReadWell() {
        assertEquals("12 bytes", FileNames.size(12))
        assertEquals("340 KB", FileNames.size(340L * 1024))
        assertEquals("1.5 MB", FileNames.size(1536L * 1024))
    }

    @Test
    fun transfersThatMakeNoSenseAreRefusedFirst() {
        assertNotNull(TransferRules.problem(FileSide.PERSONAL, "", true, FileSide.VAULT, "", move = false))
        assertEquals("a folder cannot go into itself", TransferRules.problem(FileSide.VAULT, "Pictures", true, FileSide.VAULT, "Pictures/Old", move = false))
        assertEquals("it is already in that folder", TransferRules.problem(FileSide.VAULT, "Pictures/a.jpg", false, FileSide.VAULT, "Pictures", move = true))
        assertNull(TransferRules.problem(FileSide.VAULT, "Pictures", true, FileSide.PERSONAL, "Pictures", move = true))
        assertNull(TransferRules.problem(FileSide.PERSONAL, "Download/a.pdf", false, FileSide.LOCKED, "", move = true))
        assertNull(TransferRules.problem(FileSide.VAULT, "Pictures", true, FileSide.VAULT, "Pictures2", move = false))
        assertNotNull(TransferRules.problem(FileSide.RAW, "/storage/emulated/0", true, FileSide.PERSONAL, "", move = true))
    }

    @Test
    fun rawPathsAreCleanAndOnlyDeepOnesChange() {
        assertEquals("/storage/emulated/0/Android/data", RawPaths.clean("/storage//emulated/0/Android/data/"))
        assertNull(RawPaths.clean("relative/path"))
        assertNull(RawPaths.clean("/storage/emulated/0/../../data"))
        assertEquals("/storage/emulated/0/Android", RawPaths.parent("/storage/emulated/0/Android/data"))
        assertEquals("/", RawPaths.parent("/storage"))
        assertEquals("/storage", RawPaths.child("/", "storage"))
        assertFalse(RawPaths.changeable("/storage/emulated/0"))
        assertTrue(RawPaths.changeable("/storage/emulated/0/Android"))
        assertTrue(RawPaths.changeable("/storage/emulated/0/Android/data/com.example"))
    }

    @Test
    fun rawListingsAreRead() {
        val out = """
            /storage/emulated/0/Android/data/com.example|3452|1795700000|directory
            /storage/emulated/0/Android/data/notes|a|b.txt|12|1795700100|regular file
            /storage/emulated/0/Android/data/empty.txt|0|1795700200|regular empty file
            find: /storage/emulated/0/Android/data/x: Permission denied
        """.trimIndent()
        val items = RawPaths.parse(out)
        assertEquals(listOf("com.example", "empty.txt", "notes|a|b.txt"), items.map { it.name })
        assertTrue(items.first().isDir)
        assertEquals(12L, items.last().size)
        assertEquals(1_795_700_100_000L, items.last().modified)
    }

    @Test
    fun rawShellCommandsTakeOnlyCleanPaths() {
        assertEquals(
            listOf("find", "/storage/emulated/0/Android/data", "-mindepth", "1", "-maxdepth", "1", "-exec", "stat", "-c", "%n|%s|%Y|%F", "{}", "+"),
            ShellCommands.rawList("/storage/emulated/0/Android/data"),
        )
        assertEquals(listOf("rm", "-rf", "/storage/emulated/0/Android/data/x"), ShellCommands.rawRemove("/storage/emulated/0/Android/data/x"))
        assertThrows(IllegalArgumentException::class.java) { ShellCommands.rawRemove("/storage/emulated/0") }
        assertThrows(IllegalArgumentException::class.java) { ShellCommands.rawRemove("/storage/emulated/0/../..") }
        assertThrows(IllegalArgumentException::class.java) { ShellCommands.rawList("Android/data") }
    }

    @Test
    fun theLockedFolderNeedsItsOwnRule() {
        val own = "dev.liquid.vault"
        val pickers = setOf("com.google.android.documentsui")
        val reader = AppRule("org.example.notes", Place.PERSONAL, locked = LockedAccess.READ)
        val rules = listOf(reader, AppRule("x.vault.app", Place.VAULT, reach = Reach.ALL, write = true))
        fun d(caller: String, action: BridgeAction, path: String, place: Place = Place.PERSONAL) =
            AccessRules.decideLocked(rules, place, caller, action, path, own, pickers)
        assertTrue(d("org.example.notes", BridgeAction.READ, "diary.txt") is BridgeDecision.Allowed)
        assertTrue(d("org.example.notes", BridgeAction.WRITE, "diary.txt") is BridgeDecision.Refused)
        assertTrue(d("org.example.other", BridgeAction.LIST, "") is BridgeDecision.Refused)
        // All files across is not the Locked folder.
        assertTrue(d("x.vault.app", BridgeAction.READ, "diary.txt", Place.VAULT) is BridgeDecision.Refused)
        assertTrue(d("com.google.android.documentsui", BridgeAction.LIST, "") is BridgeDecision.Allowed)
        assertTrue(d("com.google.android.documentsui", BridgeAction.CREATE, "new.txt") is BridgeDecision.Refused)
        assertTrue(d("com.google.android.documentsui", BridgeAction.LIST, "", Place.VAULT) is BridgeDecision.Refused)
        assertTrue(d(own, BridgeAction.DELETE, "diary.txt") is BridgeDecision.Allowed)
        assertEquals(true to false, AccessRules.lockedUnion(rules, Place.PERSONAL))
        // A rule with only Locked folder access is kept; presets that clear everything clear it.
        assertEquals(1, AccessRules.put(emptyList(), reader).size)
        assertEquals("Own side: Android decides · Vault files: none · Locked folder: read-only", reader.summary())
        assertEquals(LockedAccess.NONE, Preset.RESET.applyTo(reader).locked)
        // Rules saved by 0.3.0 have no "locked": they still read.
        val old = """{"version":1,"savedAt":0,"rules":[{"pkg":"a.b","place":"VAULT","reach":"ALL"}]}"""
        assertEquals(LockedAccess.NONE, AccessRules.import(old).getOrThrow().rules.single().locked)
    }

    @Test
    fun filesAreOrderedAsSettingsSay() {
        val items = listOf(
            FileItem("b.txt", "b.txt", false, 300, 1_000, "text/plain"),
            FileItem(".hidden", ".hidden", false, 10, 9_000, "text/plain"),
            FileItem("A.jpg", "A.jpg", false, 900, 5_000, "image/jpeg"),
            FileItem("Zed", "Zed", true, 0, 2_000, "vnd.android.document/directory"),
            FileItem(".cache", ".cache", true, 0, 3_000, "vnd.android.document/directory"),
        )
        assertEquals(listOf("Zed", "A.jpg", "b.txt"), FileOrder.apply(items, "name", showHidden = false).map { it.name })
        assertEquals(listOf(".cache", "Zed", ".hidden", "A.jpg", "b.txt"), FileOrder.apply(items, "name", showHidden = true).map { it.name })
        assertEquals(listOf("Zed", "A.jpg", "b.txt"), FileOrder.apply(items, "date", showHidden = false).map { it.name })
        assertEquals(listOf("Zed", "A.jpg", "b.txt"), FileOrder.apply(items, "size", showHidden = false).map { it.name })
        assertEquals(listOf("Zed", "b.txt", "A.jpg"), FileOrder.apply(items.map { if (it.name == "b.txt") it.copy(modified = 8_000) else it }, "date", false).map { it.name })
    }
}
