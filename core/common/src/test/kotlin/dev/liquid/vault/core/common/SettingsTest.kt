package dev.liquid.vault.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    @Test
    fun everyOptionIsOnAPageAndKeysAreUnique() {
        val pages = VaultSettings.pages.map { it.id }.toSet()
        VaultSettings.all.forEach { assertTrue("${it.key} has no page", it.page in pages) }
        assertEquals(VaultSettings.all.size, VaultSettings.all.map { it.key }.toSet().size)
        // Every default is a value the option can take.
        VaultSettings.all.forEach {
            @Suppress("UNCHECKED_CAST")
            assertTrue("${it.key}'s default", (it as Setting<Any?>).valid(it.default))
        }
        // Hues: neighbours never share one.
        VaultSettings.pages.zipWithNext().forEach { (a, b) -> assertTrue(a.hue != b.hue) }
    }

    @Test
    fun theBootOptionsKeepTheirKeys() {
        // Stored since 0.2.0: a new key would lose what you set.
        assertEquals("opt_boot_wireless_debugging", VaultSettings.BootWirelessDebugging.key)
        assertEquals("opt_boot_remind_shell", VaultSettings.BootRemindShell.key)
    }

    @Test
    fun searchFindsByTitleWordsAndForgivesATypo() {
        assertEquals("Look › Glass", SettingsSearch.find("glass").first().path)
        assertTrue(SettingsSearch.find("vibration").any { it.setting == VaultSettings.HapticsOn })
        assertTrue(SettingsSearch.find("fingerprint").any { it.setting == VaultSettings.LockAfter })
        assertTrue(SettingsSearch.find("wallpapr").any { it.setting == VaultSettings.Background })
        assertTrue(SettingsSearch.find("zzzz").isEmpty())
        assertTrue(SettingsSearch.find("  ").isEmpty())
        // Title matches first.
        val hits = SettingsSearch.find("picture")
        assertTrue(hits.first().titleMatch)
        assertTrue(SettingsSearch.near("haptics", "haptic"))
        assertFalse(SettingsSearch.near("glass", "grass2"))
    }

    @Test
    fun exportAndImportKeepOnlyWhatIsValid() {
        val text = SettingsIo.exportText(mapOf("look.glass" to "frosted", "motion.speed" to 150, "motion.haptics" to false))
        val (values, refused) = SettingsIo.readText(text)
        assertEquals(mapOf("look.glass" to "frosted", "motion.speed" to 150, "motion.haptics" to false), values)
        assertTrue(refused.isEmpty())
        val (bad, why) = SettingsIo.readText("""{"look.glass":"shiny","motion.speed":999,"unknown.key":true,"motion.haptics":"yes"}""")
        assertTrue(bad.isEmpty())
        assertEquals(listOf("look.glass", "motion.speed", "unknown.key", "motion.haptics"), why)
    }

    @Test
    fun homeButtonsAreAnOrderedListOfTwoToFive() {
        val b = VaultSettings.HomeButtons
        assertTrue(b.valid(listOf("lock", "files")))
        assertFalse("one is too few", b.valid(listOf("files")))
        assertFalse("six are too many", b.valid(listOf("files", "apps", "pause", "lock", "mine", "rules")))
        assertFalse("each once", b.valid(listOf("files", "files")))
        assertFalse("only known buttons", b.valid(listOf("files", "coffee")))
        // Exported as an array, in order; read back the same; a comma-separated text is read too.
        val text = SettingsIo.exportText(mapOf(b.key to listOf("vpn", "files", "lock")))
        assertTrue(text.contains("["))
        assertEquals(mapOf(b.key to listOf("vpn", "files", "lock")), SettingsIo.readText(text).first)
        assertEquals(listOf("rules", "apps"), SettingsIo.readText("""{"pills.homeButtons":"rules,apps"}""").first[b.key])
        assertEquals(listOf(b.key), SettingsIo.readText("""{"pills.homeButtons":["files"]}""").second)
        assertEquals("files,apps", b.encode(listOf("files", "apps")))
        assertEquals(listOf("files", "apps"), b.decode(" files, apps ,"))
        // Found by search, on the Pills page.
        assertTrue(SettingsSearch.find("buttons").any { it.setting == b && it.path == "Pills › Home's buttons" })
        assertTrue(SettingsSearch.find("free space").any { it.setting == VaultSettings.FilesFree })
    }
}
