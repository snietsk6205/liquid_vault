package dev.liquid.vault.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.liquid.vault.Env
import dev.liquid.vault.control.Outcome
import dev.liquid.vault.control.VaultControl
import dev.liquid.vault.core.common.BoolSetting
import dev.liquid.vault.core.common.ChoiceSetting
import dev.liquid.vault.core.common.DebugLog
import dev.liquid.vault.core.common.IntSetting
import dev.liquid.vault.core.common.ListSetting
import dev.liquid.vault.core.common.Setting
import dev.liquid.vault.core.common.SettingsSearch
import dev.liquid.vault.core.common.VaultBackup
import dev.liquid.vault.core.common.VaultSettings
import dev.liquid.vault.core.common.asEvidence
import dev.liquid.vault.core.designsystem.GlassQuality
import dev.liquid.vault.core.designsystem.Haptics
import dev.liquid.vault.core.designsystem.KitChips
import dev.liquid.vault.core.designsystem.KitCrumb
import dev.liquid.vault.core.designsystem.KitGroup
import dev.liquid.vault.core.designsystem.KitNavRow
import dev.liquid.vault.core.designsystem.KitScaffold
import dev.liquid.vault.core.designsystem.KitScreenInfo
import dev.liquid.vault.core.designsystem.KitSection
import dev.liquid.vault.core.designsystem.KitSegments
import dev.liquid.vault.core.designsystem.KitSlider
import dev.liquid.vault.core.designsystem.LauncherIcon
import dev.liquid.vault.core.designsystem.LauncherIcons
import dev.liquid.vault.core.designsystem.LocalKitScreen
import dev.liquid.vault.core.designsystem.Motion
import dev.liquid.vault.core.designsystem.kitAccent
import dev.liquid.vault.core.designsystem.kitLoneCard
import dev.liquid.vault.core.designsystem.kitStaggerIn
import dev.liquid.vault.core.designsystem.liquidGlass
import dev.liquid.vault.diag.Host
import dev.liquid.vault.rules.RulesStore
import dev.liquid.vault.settings.SettingsStore
import dev.liquid.vault.settings.observe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Settings (Phase 4, D72), in WM Keyboard's style (liquid-android design.md §5): every row is generated from the
 * registry ([VaultSettings]); search, the "changed" dots, Reset, "Recently changed" and the backup come with it.
 */

/** The back-stack place of a page of Settings ("settings-look"…). */
fun settingsPageScreen(pageId: String): Screen? = Screen.of("settings-$pageId")

private fun pageIcon(name: String): Int = when (name) {
    "palette" -> LauncherIcons.Palette
    "sparkle" -> LauncherIcons.Sparkle
    "folder" -> LauncherIcons.Folder
    "work" -> LauncherIcons.Work
    "save" -> LauncherIcons.Save
    "widgets" -> LauncherIcons.Widgets
    else -> LauncherIcons.Settings
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
}

/** The first screen of Settings: its pages on hue tiles, what you changed lately, and a search pill under your thumb. */
@Composable
fun SettingsScreen(open: (Screen) -> Unit, onBack: () -> Unit) {
    val values by SettingsStore.values.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var confirmReset by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalKitScreen provides KitScreenInfo(accent = MaterialTheme.colorScheme.primary, icon = LauncherIcons.Settings)) {
            KitScaffold(title = "Settings", onBack = onBack) {
                if (query.isNotBlank()) {
                    val hits = remember(query) { SettingsSearch.find(query) }
                    KitSection(if (hits.isEmpty()) "Nothing found" else if (hits.size == 1) "1 setting" else "${hits.size} settings")
                    if (hits.isEmpty()) Hint("No setting matches \"${query.trim()}\". Try another word, like dark, blur or vibration.")
                    hits.forEach { hit -> SettingRow(hit.setting, values, path = hit.path) }
                } else {
                    val recent = remember(values) { SettingsStore.recent().take(3) }
                    if (recent.isNotEmpty()) {
                        KitSection("Recently changed")
                        recent.forEach { s -> SettingRow(s, values, path = SettingsSearch.pathOf(s)) }
                    }
                    KitSection("Settings")
                    KitGroup {
                        VaultSettings.pages.forEachIndexed { i, page ->
                            val changed = VaultSettings.onPage(page.id).count { SettingsStore.isChanged(it, values) }
                            Box(Modifier.kitStaggerIn(i)) {
                                KitNavRow(
                                    title = page.title,
                                    summary = page.summary,
                                    icon = pageIcon(page.icon),
                                    accent = Color(page.hue),
                                    value = if (changed > 0) "$changed changed" else null,
                                    flightKey = "settings-${page.id}",
                                ) { settingsPageScreen(page.id)?.let(open) }
                            }
                        }
                    }
                    if (values.isNotEmpty()) {
                        KitSection("Start again")
                        KitNavRow(
                            title = "Reset every setting",
                            summary = "${values.size} differ from Liquid Vault's defaults; you type RESET first",
                            icon = LauncherIcons.Undo,
                            accent = MaterialTheme.colorScheme.error,
                        ) { confirmReset = true }
                    }
                }
                // Room for the search pill, so the last row can scroll above it.
                Spacer(Modifier.height(88.dp))
            }
        }
        SearchPill(query, onChange = { query = it }, modifier = Modifier.align(Alignment.BottomCenter))
    }
    if (confirmReset) {
        TypedConfirm(
            title = "Reset every setting?",
            text = "Every setting goes back to Liquid Vault's default: the look, motion, Files and the boot options. Your access rules, files and apps are not touched.",
            phrase = "RESET",
            confirmLabel = "Reset",
            onDismiss = { confirmReset = false },
        ) {
            confirmReset = false
            SettingsStore.resetAll()
        }
    }
}

/** The search field, floating in glass at the bottom (thumb first); it rides on the keyboard while you type. */
@Composable
private fun SearchPill(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            // Above the navigation bar, or on the keyboard while you type (the larger of the two, not both).
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .height(56.dp)
            .floatingGlass(shape)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LauncherIcon(LauncherIcons.Search, contentDescription = null, tint = scheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            modifier = Modifier.weight(1f).semantics { contentDescription = "Search settings" },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search settings", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onChange("") }) { LauncherIcon(LauncherIcons.Close, contentDescription = "Clear the search") }
        }
    }
}

/** One page of Settings, its rows generated from the registry, with its live preview where it has one. */
@Composable
fun SettingsPageScreen(host: Host, pageId: String, depth: Int, onBack: () -> Unit) {
    val page = VaultSettings.page(pageId) ?: return
    val values by SettingsStore.values.collectAsState()
    CompositionLocalProvider(
        LocalKitScreen provides KitScreenInfo(
            accent = Color(page.hue),
            icon = pageIcon(page.icon),
            crumbs = listOf(KitCrumb("Settings", depth - 1), KitCrumb(page.title, depth)),
            flightKey = "settings-${page.id}",
        ),
    ) {
        KitScaffold(title = page.title, onBack = onBack) {
            when (page.id) {
                "look" -> LookPage(values)
                "motion" -> {
                    MotionPreview()
                    Rows(VaultSettings.onPage("motion"), values)
                }
                "vault" -> VaultAndShellPage(host, values)
                "backup" -> BackupPage()
                "pills" -> PillsPage(values)
                else -> Rows(VaultSettings.onPage(page.id), values)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Rows(settings: List<Setting<*>>, values: Map<String, Any>) {
    settings.forEachIndexed { i, s -> Box(Modifier.kitStaggerIn(i)) { SettingRow(s, values) } }
}

/**
 * One option as a row: a switch, segments (or chips when there are more than three choices) or a slider, a dot when it
 * differs from its default, and Reset. [path] (in search results and "Recently changed") says where it lives.
 */
@Composable
fun SettingRow(s: Setting<*>, values: Map<String, Any>, path: String? = null, enabled: Boolean = usable(s)) {
    val view = LocalView.current
    val context = LocalContext.current
    val changed = SettingsStore.isChanged(s, values)
    fun <T : Any> put(setting: Setting<T>, value: T) {
        if (!enabled) return
        SettingsStore.set(setting, value)
        Haptics.tick(view)
        afterSet(context, setting, value)
    }
    fun reset() {
        SettingsStore.reset(s)
        Haptics.tick(view)
    }
    when (s) {
        is BoolSetting -> {
            val on = values[s.key] as? Boolean ?: s.default
            Row(
                Modifier
                    .fillMaxWidth()
                    .kitLoneCard()
                    .clickable(enabled = enabled) { put(s, !on) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) { RowHead(s, path, changed, enabled) }
                Spacer(Modifier.width(12.dp))
                Switch(checked = on, enabled = enabled, onCheckedChange = { put(s, it) })
            }
        }
        is ChoiceSetting -> {
            val current = values[s.key] as? String ?: s.default
            Column(Modifier.fillMaxWidth().kitLoneCard().padding(vertical = 12.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { RowHead(s, path, changed, enabled) }
                    if (changed) TextButton(onClick = ::reset) { Text("Reset") }
                }
                Spacer(Modifier.height(4.dp))
                if (s.options.size <= 3) {
                    KitSegments(labels = s.options.map { it.second }, selected = s.options.indexOfFirst { it.first == current }.coerceAtLeast(0)) { i ->
                        put(s, s.options[i].first)
                    }
                } else {
                    KitChips(s.options, selected = { it == current }, modifier = Modifier.padding(horizontal = 16.dp), enabled = enabled) { put(s, it) }
                }
            }
        }
        is ListSetting -> {
            val current = (values[s.key] as? List<*>)?.filterIsInstance<String>() ?: s.default
            Column(Modifier.fillMaxWidth().kitLoneCard().padding(vertical = 12.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { RowHead(s, path, changed, enabled) }
                    if (changed) TextButton(onClick = ::reset) { Text("Reset") }
                }
                Spacer(Modifier.height(8.dp))
                ListEditor(s, current, enabled) { put(s, it) }
            }
        }
        is IntSetting -> {
            val current = values[s.key] as? Int ?: s.default
            // The slider follows the finger; the setting (and every preview) moves step by step.
            var dragging by remember(s.key) { mutableStateOf<Float?>(null) }
            Column(Modifier.fillMaxWidth().kitLoneCard().padding(vertical = 12.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { RowHead(s, path, changed, enabled) }
                    Text(s.label(current), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = kitAccent())
                    if (changed) TextButton(onClick = ::reset) { Text("Reset") }
                }
                KitSlider(
                    value = dragging ?: current.toFloat(),
                    onValueChange = { f ->
                        dragging = f
                        val snapped = (((f - s.min) / s.step).roundToInt() * s.step + s.min).coerceIn(s.min, s.max)
                        if (snapped != (SettingsStore.get(s))) put(s, snapped)
                    },
                    onValueChangeFinished = { dragging = null },
                    valueRange = s.min.toFloat()..s.max.toFloat(),
                    enabled = enabled,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

/**
 * An ordered list (Home's buttons): what is in it, in order, each with − to take it off, then what can be added. The
 * order is changed where it shows: hold Home's bottom pill and drag.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ListEditor(s: ListSetting, current: List<String>, enabled: Boolean, onChange: (List<String>) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val accent = kitAccent()
    val canRemove = enabled && current.size > s.minSize
    val canAdd = enabled && current.size < s.maxSize
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        current.forEachIndexed { i, key ->
            ListChip(
                label = "${i + 1}  ${s.labelOf(key)}",
                icon = listIcon(s, key),
                trailing = LauncherIcons.Close,
                on = true,
                enabled = canRemove,
                accent = accent,
                description = "Take ${s.labelOf(key)} off",
            ) { onChange(current - key) }
        }
    }
    val rest = s.options.filter { it.first !in current }
    if (rest.isNotEmpty()) {
        Text(
            if (canAdd) "Add" else "Up to ${s.maxSize}: take one off to add another",
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
        )
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rest.forEach { (key, label) ->
                ListChip(label, listIcon(s, key), LauncherIcons.Add, on = false, enabled = canAdd, accent = accent, description = "Add $label") { onChange(current + key) }
            }
        }
    }
}

private fun listIcon(s: ListSetting, key: String): Int? = if (s == VaultSettings.HomeButtons) homeButtonIcon(key, paused = false) else null

@Composable
private fun ListChip(label: String, icon: Int?, trailing: Int, on: Boolean, enabled: Boolean, accent: Color, description: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (on) accent.copy(alpha = 0.2f) else Color.Transparent)
            .border(1.dp, if (on) accent.copy(alpha = 0.55f) else scheme.outlineVariant, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(start = 10.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (enabled || on) scheme.onSurface else scheme.onSurface.copy(alpha = 0.45f)
        if (icon != null) {
            LauncherIcon(icon, contentDescription = null, tint = ink, size = 18.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
        Spacer(Modifier.width(6.dp))
        LauncherIcon(trailing, contentDescription = null, tint = if (enabled) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.35f), size = 16.dp)
    }
}

// ---- Pills ----

@Composable
private fun PillsPage(values: Map<String, Any>) {
    Hint("You can also change them where they are: hold Home's bottom pill to move its buttons, hold a top pill to choose what it shows.")
    KitSection("Home's bottom pill")
    SettingRow(VaultSettings.HomeButtons, values)
    SettingRow(VaultSettings.HomeNames, values)
    SettingRow(VaultSettings.HomePlace, values)
    KitSection("Home's top pill shows")
    KitGroup {
        SettingRow(VaultSettings.TopState, values)
        SettingRow(VaultSettings.TopLock, values)
        SettingRow(VaultSettings.TopShell, values)
        SettingRow(VaultSettings.TopCount, values)
    }
    KitSection("Files' top pill shows")
    KitGroup {
        SettingRow(VaultSettings.FilesCount, values)
        SettingRow(VaultSettings.FilesFree, values)
    }
}

/** Whether an option can do anything on this phone now (the same wherever its row is: its page, search, recent). */
@Composable
private fun usable(s: Setting<*>): Boolean = when (s) {
    VaultSettings.BootWirelessDebugging ->
        LocalContext.current.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    else -> true
}

/** What an option needs once it is on: the reminder needs Android's permission to post notifications. */
private fun afterSet(context: Context, s: Setting<*>, value: Any) {
    if ((s == VaultSettings.BootRemindShell || s == VaultSettings.AskRefused) && value == true &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        (context as? android.app.Activity)?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7301)
    }
}

@Composable
private fun RowHead(s: Setting<*>, path: String?, changed: Boolean, enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    if (path != null) {
        val hue = VaultSettings.page(s.page)?.hue?.let { Color(it) } ?: kitAccent()
        Text(path, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = hue)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(s.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.5f))
        if (changed) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(7.dp).clip(CircleShape).background(kitAccent()).semantics { contentDescription = "changed" })
        }
    }
    if (s.summary.isNotEmpty()) Text(s.summary, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
}

// ---- Look ----

@Composable
private fun LookPage(values: Map<String, Any>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode = observe(VaultSettings.Background)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            BackgroundPicture.set(context, uri).fold(
                { SettingsStore.set(VaultSettings.Background, "picture"); context.say(Outcome(true, "Your picture is the background")) },
                { context.say(Outcome(false, "Not used: ${it.message}")) },
            )
        }
    }
    LookPreview()
    KitSection("Background")
    SettingRow(VaultSettings.Background, values)
    if (mode == "picture") {
        val has = remember(BackgroundPicture.version) { BackgroundPicture.exists(context) }
        InfoCard(
            if (has) "Your picture" else "No picture yet",
            listOf(if (has) "Liquid Vault keeps its own smaller copy; the original stays where it was." else "Choose one from your files: Liquid Vault keeps its own smaller copy."),
        ) {
            Button(onClick = { picker.launch(arrayOf("image/*")) }) { Text(if (has) "Choose another" else "Choose a picture") }
            if (has) OutlinedButton(onClick = { BackgroundPicture.remove(context) }) { Text("Remove it") }
        }
        SettingRow(VaultSettings.Blur, values)
        SettingRow(VaultSettings.Dim, values)
    }
    KitSection("Glass and colours")
    SettingRow(VaultSettings.Glass, values)
    if (mode == "plain") Hint("On a plain background there is nothing to bend: the glass is a see-through colour.")
    SettingRow(VaultSettings.Theme, values)
    SettingRow(VaultSettings.SideColours, values)
}

/**
 * The Look page's live preview: the background you chose, the two sides' colours and a glass bar like Home's, drawn
 * the way the screens draw them (its own copy of the background, for its own glass to bend).
 */
@Composable
private fun LookPreview() {
    val mode = observe(VaultSettings.Background)
    val glassMode = observe(VaultSettings.Glass)
    val quality = if (mode == "plain") GlassQuality.Tint else GlassQuality.fromSetting(glassMode)
    val backdrop = rememberLayerBackdrop()
    val shape = RoundedCornerShape(24.dp)
    val scheme = MaterialTheme.colorScheme
    val vault = vaultColor()
    val personal = personalColor()
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(236.dp)
            .clip(shape)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.6f), shape)
            .semantics { contentDescription = "Preview of the look" },
    ) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { BackgroundLayer(mode, modifier = Modifier.fillMaxSize()) }
        Column(Modifier.padding(16.dp)) {
            Text("Liquid Vault", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
            Text("How every screen looks", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SideChip("The Vault", vault)
                SideChip("Personal", personal)
            }
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
                .fillMaxWidth()
                .height(60.dp)
                .liquidGlass(backdrop, RoundedCornerShape(30.dp), AppGlass(backdrop, quality).floatingStyle()),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PreviewButton(LauncherIcons.Folder, "Files", personal)
            PreviewButton(LauncherIcons.Work, "Apps", vault)
            PreviewButton(LauncherIcons.Lock, "Lock now", vault)
        }
    }
}

@Composable
private fun SideChip(label: String, color: Color) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.6f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PreviewButton(icon: Int, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LauncherIcon(icon, contentDescription = null, tint = color, size = 22.dp)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

// ---- Motion and feel ----

/** Motion's live preview: a drop that crosses the card with your Feel and Speed (tap to play). */
@Composable
private fun MotionPreview() {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    var right by remember { mutableStateOf(false) }
    val accent = kitAccent()
    Column(
        Modifier
            .fillMaxWidth()
            .kitLoneCard()
            .clickable {
                right = !right
                scope.launch {
                    x.animateTo(if (right) 1f else 0f, Motion.enter())
                    Haptics.tick(view)
                }
            }
            .padding(16.dp),
    ) {
        Text("Try it", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        Text("Tap here: the drop moves the way everything moves, with your Feel and Speed.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp)) {
            val travel = with(LocalDensity.current) { (maxWidth - 44.dp).toPx() }
            // Read while drawing, so the drop moves without recomposing the page.
            Box(Modifier.graphicsLayer { translationX = x.value * travel }.size(44.dp).clip(CircleShape).background(accent))
        }
    }
}

// ---- Vault and shell ----

@Composable
private fun VaultAndShellPage(host: Host, values: Map<String, Any>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var local by remember { mutableIntStateOf(0) }
    val vaultState by produceState<VaultControl.State?>(null, local) { value = VaultControl.state() }
    val canWriteSecure = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    val grant = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
    KitSection("The Vault")
    SwitchRow(
        "Show Liquid Vault in the Work tab",
        "Its own copy inside the Vault, with the work badge. You rarely need it: you control the Vault from here.",
        vaultState?.iconVisible ?: false,
        enabled = vaultState != null,
    ) { on -> scope.launch { context.say(VaultControl.setIconVisible(on)); local++ } }
    if (vaultState == null) Hint("The Vault copy does not answer: there is no Vault yet, or it is paused.")
    KitSection("When an app is refused")
    SettingRow(VaultSettings.AskRefused, values)
    KitSection("When the phone starts")
    SettingRow(VaultSettings.BootWirelessDebugging, values)
    if (!canWriteSecure) {
        Hint("It needs a one-time permission. On your PC: $grant")
        Row(Modifier.padding(horizontal = 24.dp)) {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", grant))
                context.say(Outcome(true, "command copied"))
            }) { Text("Copy the command") }
        }
    }
    SettingRow(VaultSettings.BootRemindShell, values)
}

// ---- Backup ----

@Composable
private fun BackupPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoring by remember { mutableStateOf<VaultBackup.Contents?>(null) }
    remember { RulesStore.load(context) }
    val rules by RulesStore.file.collectAsState()
    val values by SettingsStore.values.collectAsState()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { context.say(saveBackup(context, uri)) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull() }
            VaultBackup.read(text ?: "").fold({ restoring = it }, { context.say(Outcome(false, "Not restored: ${it.message}")) })
        }
    }
    Hint("A backup is how Liquid Vault is set up: your settings (${values.size} changed) and your access rules (${rules.rules.size}). It holds no files and no apps.")
    KitGroup {
        Box(Modifier.kitStaggerIn(0)) {
            KitNavRow("Save a backup", "One file, in a folder you choose", icon = LauncherIcons.Save) {
                save.launch("liquid-vault-backup-${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())}.json")
            }
        }
        Box(Modifier.kitStaggerIn(1)) {
            KitNavRow("Restore a backup", "Replaces your settings and rules; you type REPLACE first", icon = LauncherIcons.Undo) {
                open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
        Box(Modifier.kitStaggerIn(2)) {
            KitNavRow("Copy the settings as text", "Only what differs from the defaults, to paste in a message", icon = LauncherIcons.Paste) {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Liquid Vault settings", SettingsStore.exportText()))
                context.say(Outcome(true, "settings copied"))
            }
        }
    }
    Hint("A rules backup from 0.3.0 or 0.4.0 also restores here (its rules only).")
    restoring?.let { backup ->
        TypedConfirm(
            title = "Restore this backup?",
            text = VaultBackup.describe(backup, rules.rules.size) + (backup.app?.let { " It was saved by Liquid Vault $it." } ?: ""),
            phrase = "REPLACE",
            confirmLabel = "Restore",
            onDismiss = { restoring = null },
        ) {
            restoring = null
            scope.launch {
                backup.settings?.let { SettingsStore.replaceAll(it) }
                val r = backup.rules?.let {
                    if (Env.isVaultSide) Outcome(false, "rules are restored in the personal copy") else RulesStore.replaceAll(context, it)
                }
                val words = listOfNotNull(backup.settings?.let { "settings restored" }, r?.message)
                context.say(Outcome(r?.ok ?: true, words.joinToString(" · ")))
            }
        }
    }
}

private suspend fun saveBackup(context: Context, uri: Uri): Outcome = withContext(Dispatchers.IO) {
    runCatching {
        RulesStore.load(context)
        val settings = SettingsStore.values.value
        val rules = RulesStore.file.value
        val text = VaultBackup.write(settings, rules, Env.versionName(), System.currentTimeMillis())
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("could not open the file")
        DebugLog.event("Settings", "backup saved: ${settings.size} settings changed, ${rules.rules.size} rules")
        Outcome(true, "Backup saved: ${settings.size} settings, ${rules.rules.size} rules")
    }.getOrElse { Outcome(false, "Not saved: ${it.asEvidence()}") }
}
