package dev.liquid.vault.core.common

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One backup file for Settings › Backup (Phase 4, D76): your settings (only what differs from the defaults) and your
 * access rules, in one JSON file you keep where you like. Restoring replaces both, after you type REPLACE. A file with
 * only rules (the rules backup of 0.3.0 and 0.4.0) still restores its rules.
 */
object VaultBackup {
    const val KIND = "liquid-vault-backup"
    const val VERSION = 1
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    /** What a backup file holds, read and checked: settings refused by [SettingsIo] are named in [refused]. */
    data class Contents(
        val settings: Map<String, Any>?,
        val refused: List<String>,
        val rules: RulesFile?,
        val app: String?,
        val savedAt: Long,
    )

    fun write(settings: Map<String, Any>, rules: RulesFile, app: String, savedAt: Long): String {
        val obj = JsonObject(
            mapOf(
                "kind" to JsonPrimitive(KIND),
                "version" to JsonPrimitive(VERSION),
                "app" to JsonPrimitive(app),
                "savedAt" to JsonPrimitive(savedAt),
                "settings" to SettingsIo.export(settings),
                "rules" to json.parseToJsonElement(AccessRules.export(rules)),
            ),
        )
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun read(text: String): Result<Contents> = runCatching {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { error("this file is not a Liquid Vault backup (not JSON)") }
        val kind = obj["kind"]?.jsonPrimitive?.contentOrNull
        if (kind == null) {
            // A rules backup from 0.3.0 or 0.4.0: rules only.
            val rules = AccessRules.import(text).getOrElse { error("this file is not a Liquid Vault backup (${it.message})") }
            return@runCatching Contents(settings = null, refused = emptyList(), rules = rules, app = null, savedAt = rules.savedAt)
        }
        require(kind == KIND) { "this file is not a Liquid Vault backup" }
        val version = obj["version"]?.jsonPrimitive?.intOrNull ?: 0
        require(version in 1..VERSION) { "this backup is from a newer Liquid Vault (format $version)" }
        val (settings, refused) = (obj["settings"] as? JsonObject)?.let { SettingsIo.read(it) } ?: (null to emptyList())
        val rules = obj["rules"]?.let { AccessRules.import(it.toString()).getOrElse { e -> error("its rules cannot be used: ${e.message}") } }
        Contents(
            settings = settings,
            refused = refused,
            rules = rules,
            app = obj["app"]?.jsonPrimitive?.contentOrNull,
            savedAt = obj["savedAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
        )
    }

    /** One line saying what restoring [c] does, for the typed confirmation. */
    fun describe(c: Contents, currentRules: Int): String = buildList {
        c.settings?.let { add(if (it.isEmpty()) "every setting goes back to its default" else "${it.size} setting${if (it.size == 1) "" else "s"} set as in the backup, the others back to their defaults") }
        if (c.refused.isNotEmpty()) add("${c.refused.size} unknown or invalid setting${if (c.refused.size == 1) "" else "s"} skipped (${c.refused.joinToString()})")
        c.rules?.let { add("your $currentRules access rule${if (currentRules == 1) "" else "s"} replaced by its ${it.rules.size}") }
    }.joinToString("; ").replaceFirstChar { it.uppercase() } + "."
}
