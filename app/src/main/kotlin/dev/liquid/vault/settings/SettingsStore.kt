package dev.liquid.vault.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.liquid.vault.core.common.BoolSetting
import dev.liquid.vault.core.common.ChoiceSetting
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.IntSetting
import dev.liquid.vault.core.common.ListSetting
import dev.liquid.vault.core.common.Setting
import dev.liquid.vault.core.common.SettingsIo
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.Motion
import dev.liquid.vault.core.designsystem.MotionScale
import dev.liquid.vault.diag.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * The values of [VaultSettings] (liquid-android settings.md §2, Phase 4, D72): reads from an in-memory map (instant,
 * any thread), writes to the map at once and to the app's preferences file in the background. Only values that differ
 * from the default are stored, so a better default reaches everyone who never changed it. It is the same file the boot
 * options were kept in since 0.2.0, under the same keys: nothing you set is lost.
 */
object SettingsStore {
    private val _values = MutableStateFlow<Map<String, Any>>(emptyMap())
    val values: StateFlow<Map<String, Any>> = _values
    @Volatile private var prefs: SharedPreferences? = null
    private const val RECENT = "state.recentlyChanged"

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = Prefs.of(context)
        prefs = p
        val map = mutableMapOf<String, Any>()
        for (s in VaultSettings.all) {
            if (!p.contains(s.key)) continue
            val v: Any? = runCatching {
                when (s) {
                    is BoolSetting -> p.getBoolean(s.key, s.default)
                    is IntSetting -> p.getInt(s.key, s.default).takeIf { s.valid(it) }
                    is ChoiceSetting -> p.getString(s.key, s.default)?.takeIf { s.valid(it) }
                    is ListSetting -> p.getString(s.key, null)?.let(s::decode)?.takeIf { s.valid(it) }
                }
            }.getOrNull()
            if (v != null && v != s.default) map[s.key] = v
        }
        _values.value = map
        applyMotion()
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(s: Setting<T>): T = decode(s, _values.value)

    @Suppress("UNCHECKED_CAST")
    private fun <T> decode(s: Setting<T>, values: Map<String, Any>): T = (values[s.key] as? T) ?: s.default

    /** Different from its default (a dot on its row; "Reset" offered). */
    fun isChanged(s: Setting<*>, values: Map<String, Any> = _values.value): Boolean = values[s.key]?.let { it != s.default } ?: false

    /** Sets [s] to [value]; [note] puts it first in "Recently changed" (a restore does not). */
    fun <T> set(s: Setting<T>, value: T, note: Boolean = true) {
        val p = prefs ?: return
        if (note) noteRecent(s)
        if (value == s.default) {
            reset(s)
            return
        }
        _values.update { it + (s.key to (value as Any)) }
        p.edit().apply {
            when (value) {
                is Boolean -> putBoolean(s.key, value)
                is Int -> putInt(s.key, value)
                is List<*> -> putString(s.key, value.joinToString(","))
                else -> putString(s.key, value.toString())
            }
        }.apply()
        applyMotion()
    }

    fun reset(s: Setting<*>) {
        _values.update { it - s.key }
        prefs?.edit()?.remove(s.key)?.apply()
        applyMotion()
    }

    /** Every option back to its default (after you type RESET); "Recently changed" starts again. */
    fun resetAll() {
        val changed = _values.value.size
        _values.value = emptyMap()
        prefs?.edit()?.apply { VaultSettings.all.forEach { remove(it.key) } }?.remove(RECENT)?.apply()
        applyMotion()
        DebugLog.event("Settings", "every setting back to its default ($changed had been changed)")
    }

    /** The last eight options changed, newest first. */
    fun recent(): List<Setting<*>> = recentKeys().mapNotNull { VaultSettings.byKey(it) }.filter { !it.hidden }

    private fun recentKeys(): List<String> = (prefs?.getString(RECENT, "") ?: "").split(',').filter { it.isNotBlank() }

    private fun noteRecent(s: Setting<*>) {
        val now = (listOf(s.key) + recentKeys()).distinct().take(8)
        prefs?.edit()?.putString(RECENT, now.joinToString(","))?.apply()
    }

    fun exportText(): String = SettingsIo.exportText(_values.value)

    /** Applies values read by [SettingsIo]: every option not in them goes back to its default. */
    fun replaceAll(values: Map<String, Any>) {
        for (s in VaultSettings.all.filter { !it.hidden }) {
            @Suppress("UNCHECKED_CAST")
            (s as Setting<Any>).let { set(it, values[it.key] ?: it.default, note = false) }
        }
        DebugLog.event("Settings", "settings replaced from a backup: ${values.size} changed from their defaults")
    }

    /** Keeps the kit's motion in step with Motion and feel (liquid-android settings.md §2). */
    private fun applyMotion() {
        Motion.style = get(VaultSettings.Feel)
        MotionScale.speed = get(VaultSettings.Speed) / 100f
        Haptics.enabled = get(VaultSettings.HapticsOn)
    }
}

/** A setting's value as Compose state: the screen recomposes when it changes. */
@Composable
fun <T> observe(s: Setting<T>): T {
    val values by SettingsStore.values.collectAsState()
    @Suppress("UNCHECKED_CAST")
    return (values[s.key] as? T) ?: s.default
}
