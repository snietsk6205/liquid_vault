package dev.liquid.vault.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val rules = RulesFile(
        savedAt = 5,
        rules = listOf(
            AppRule("org.example.gallery", Place.VAULT, "Gallery", own = OwnFiles.MEDIA, reach = Reach.FOLDERS, folders = listOf("DCIM/Camera")),
            AppRule("org.example.notes", Place.PERSONAL, "Notes", reach = Reach.ALL, write = true),
        ),
    )

    @Test
    fun aBackupKeepsSettingsAndRules() {
        val text = VaultBackup.write(mapOf("look.glass" to "frosted", "motion.speed" to 150), rules, "0.5.0", 1234)
        val c = VaultBackup.read(text).getOrThrow()
        assertEquals(mapOf("look.glass" to "frosted", "motion.speed" to 150), c.settings)
        assertEquals(rules.rules, c.rules?.rules)
        assertEquals("0.5.0", c.app)
        assertEquals(1234L, c.savedAt)
        assertTrue(c.refused.isEmpty())
        assertTrue(VaultBackup.describe(c, 3).contains("2 settings set as in the backup"))
        assertTrue(VaultBackup.describe(c, 3).contains("your 3 access rules replaced by its 2"))
    }

    @Test
    fun anOldRulesBackupStillRestoresItsRules() {
        val c = VaultBackup.read(AccessRules.export(rules)).getOrThrow()
        assertNull(c.settings)
        assertEquals(2, c.rules?.rules?.size)
    }

    @Test
    fun badFilesAreRefusedWithAReason() {
        assertTrue(VaultBackup.read("not json at all").exceptionOrNull()!!.message!!.contains("not a Liquid Vault backup"))
        assertTrue(VaultBackup.read("""{"kind":"something-else"}""").isFailure)
        assertTrue(VaultBackup.read("""{"kind":"liquid-vault-backup","version":99}""").exceptionOrNull()!!.message!!.contains("newer"))
        // An unknown setting is skipped and named, the rest is kept.
        val c = VaultBackup.read("""{"kind":"liquid-vault-backup","version":1,"settings":{"look.glass":"tint","look.sparkles":true}}""").getOrThrow()
        assertEquals(mapOf("look.glass" to "tint"), c.settings)
        assertEquals(listOf("look.sparkles"), c.refused)
        assertNull(c.rules)
        // Rules that would leave the storage are refused.
        val bad = """{"kind":"liquid-vault-backup","version":1,"rules":{"version":1,"rules":[{"pkg":"org.example.x","place":"VAULT","reach":"FOLDERS","folders":["../../data"]}]}}"""
        assertTrue(VaultBackup.read(bad).isFailure)
    }
}
