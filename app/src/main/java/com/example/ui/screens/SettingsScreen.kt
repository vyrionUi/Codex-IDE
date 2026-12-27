package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.example.vyrion.ClaudeBridgeState
import com.example.vyrion.Publication
import com.example.vyrion.PublishAction
import com.example.vyrion.PublishUiState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.discord.DiscordAccountState
import com.example.discord.DiscordPresenceStatus
import com.example.ui.components.toDiscordProfile
import com.example.discord.EditorSnapshot
import com.example.discord.PresenceActivityBuilder
import com.example.discord.discordSettings
import com.example.ui.components.CodeXLogo
import com.example.ui.components.DiscordAvatar
import com.example.ui.components.DiscordStatusPill
import com.example.model.AppThemeMode
import com.example.model.EditorFontFamily
import com.example.model.EditorThemePreset
import com.example.model.IdePreferences
import com.example.ui.theme.LocalCodeXColors
import com.example.ui.theme.toComposeFontFamily
import com.example.vyrion.VyrionState
import com.example.vyrion.VyrionStatus
import kotlin.math.roundToInt

private val AccentOptions = listOf(
    "#4F8CFF" to "Azul CodeX",
    "#3FB950" to "Verde Esmeralda",
    "#A371F7" to "Violeta",
    "#F0883E" to "Ámbar",
    "#58A6FF" to "Cian"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: IdePreferences,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetEditorTheme: (EditorThemePreset) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onSetFontFamily: (EditorFontFamily) -> Unit,
    onSetLineSpacing: (Float) -> Unit,
    onSetTabWidth: (Int) -> Unit,
    onSetWordWrap: (Boolean) -> Unit,
    onSetShowLineNumbers: (Boolean) -> Unit,
    onSetHighlightCurrentLine: (Boolean) -> Unit,
    onSetIndentGuides: (Boolean) -> Unit,
    onSetAutoSave: (Boolean) -> Unit,
    onSetCodingKeyboardBar: (Boolean) -> Unit,
    onSetHighlightColorHex: (String) -> Unit,
    modifier: Modifier = Modifier,
    discordStatus: DiscordPresenceStatus = DiscordPresenceStatus.Disabled,
    discordAccount: DiscordAccountState = DiscordAccountState.SignedOut,
    onDiscordSignIn: () -> Unit = {},
    onDiscordSignOut: () -> Unit = {},
    onSetDiscordEnabled: (Boolean) -> Unit = {},
    onSetDiscordShowProject: (Boolean) -> Unit = {},
    onSetDiscordShowLanguage: (Boolean) -> Unit = {},
    onSetDiscordShowFileName: (Boolean) -> Unit = {},
    vyrionState: VyrionState = VyrionState(),
    onVyrionConnect: (url: String, token: String, remember: Boolean) -> Unit = { _, _, _ -> },
    onVyrionDisconnect: (forgetToken: Boolean) -> Unit = {},
    onVyrionAutoPush: (Boolean) -> Unit = {},
    onVyrionOpenHubs: () -> Unit = {},
    claudeBridge: ClaudeBridgeState = ClaudeBridgeState(),
    onSetClaudeBridgeEnabled: (Boolean) -> Unit = {},
    onSetClaudeBridgeAllowWrites: (Boolean) -> Unit = {},
    publish: PublishUiState = PublishUiState(),
    onPublishAction: (PublishAction) -> Unit = {}
) {
    val colors = LocalCodeXColors.current

    val pagerState = rememberPagerState(pageCount = { SettingsTab.entries.size })
    val scope = rememberCoroutineScope()
    // Punto verde en las pestañas con una conexión activa: el estado se ve sin entrar.
    val activeTabs = buildSet {
        if (vyrionState.status == VyrionStatus.CONNECTED) add(SettingsTab.SERVIDOR)
        if (claudeBridge.enabled) add(SettingsTab.CLAUDE)
        if (discordStatus == DiscordPresenceStatus.Connected) add(SettingsTab.DISCORD)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("settings_screen")
    ) {
        Text(
            text = "Configuración",
            color = colors.textPrimary,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
        )

        SettingsTabBar(
            selectedIndex = pagerState.currentPage,
            activeTabs = activeTabs,
            onSelect = { index -> scope.launch { pagerState.animateScrollToPage(index) } }
        )
        HorizontalDivider(color = colors.border)

        HorizontalPager(
            state = pagerState,
            // Todas las páginas quedan compuestas: deslizar no borra lo escrito en los campos.
            beyondViewportPageCount = SettingsTab.entries.size - 1,
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (SettingsTab.entries[page]) {
                        SettingsTab.APARIENCIA -> {
                        item {
                            SettingsSection(title = "TEMA DE LA INTERFAZ") {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AppThemeMode.entries.forEach { mode ->
                                        SelectablePill(
                                            label = mode.label,
                                            selected = preferences.themeMode == mode,
                                            testTag = "setting_theme_${mode.name}",
                                            onClick = { onSetThemeMode(mode) }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            SettingsSection(title = "TEMA DE SINTAXIS DEL EDITOR") {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    EditorThemePreset.entries.forEach { preset ->
                                        SelectablePill(
                                            label = preset.label,
                                            selected = preferences.editorTheme == preset,
                                            testTag = "setting_syntax_${preset.name}",
                                            onClick = { onSetEditorTheme(preset) }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Color de resaltado y cursor",
                                    color = colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AccentOptions.forEach { (hex, label) ->
                                        val swatchColor = Color(AndroidColor.parseColor(hex))
                                        val selected = preferences.highlightColorHex.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(swatchColor)
                                                .border(
                                                    width = if (selected) 3.dp else 1.dp,
                                                    color = if (selected) colors.textPrimary else colors.border,
                                                    shape = CircleShape
                                                )
                                                .clickable { onSetHighlightColorHex(hex) }
                                                .testTag("setting_accent_$label")
                                        )
                                    }
                                }
                            }
                        }
                        }
                        SettingsTab.EDITOR -> {
                        item {
                            SettingsSection(title = "TIPOGRAFÍA Y FORMATO") {
                                Text(
                                    text = "Familia tipográfica",
                                    color = colors.textPrimary,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    EditorFontFamily.entries.forEach { family ->
                                        SelectablePill(
                                            label = family.label,
                                            selected = preferences.fontFamily == family,
                                            testTag = "setting_font_${family.name}",
                                            onClick = { onSetFontFamily(family) }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Vista previa: fun codex() = \"${preferences.fontSizeSp.roundToInt()}sp\"",
                                    color = colors.accent,
                                    fontFamily = preferences.fontFamily.toComposeFontFamily(),
                                    fontSize = preferences.fontSizeSp.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.background)
                                        .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                                        .padding(10.dp)
                                )

                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Tamaño de fuente: ${preferences.fontSizeSp.roundToInt()} sp",
                                    color = colors.textPrimary,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Slider(
                                    value = preferences.fontSizeSp,
                                    onValueChange = { onSetFontSize(it.roundToInt().toFloat()) },
                                    valueRange = 10f..24f,
                                    steps = 13,
                                    modifier = Modifier.testTag("setting_font_size_slider")
                                )

                                Text(
                                    text = "Espaciado de líneas: ${"%.2f".format(preferences.lineSpacingMultiplier)}x",
                                    color = colors.textPrimary,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Slider(
                                    value = preferences.lineSpacingMultiplier,
                                    onValueChange = { onSetLineSpacing((it * 20).roundToInt() / 20f) },
                                    valueRange = 1.0f..1.9f,
                                    modifier = Modifier.testTag("setting_line_spacing_slider")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Tabulación (espacios)", color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SelectablePill("2", preferences.tabWidth == 2, "setting_tab_2") { onSetTabWidth(2) }
                                        SelectablePill("4", preferences.tabWidth == 4, "setting_tab_4") { onSetTabWidth(4) }
                                    }
                                }
                            }
                        }

                        item {
                            SettingsSection(title = "PREFERENCIAS DEL EDITOR") {
                                SettingSwitchRow(
                                    title = "Ajuste automático de líneas (Word Wrap)",
                                    subtitle = "Ajusta líneas largas al ancho visible",
                                    checked = preferences.wordWrap,
                                    testTag = "setting_word_wrap",
                                    onCheckedChange = onSetWordWrap
                                )
                                HorizontalDivider(color = colors.border)
                                SettingSwitchRow(
                                    title = "Mostrar números de línea",
                                    subtitle = "Muestra el margen numérico a la izquierda",
                                    checked = preferences.showLineNumbers,
                                    testTag = "setting_line_numbers",
                                    onCheckedChange = onSetShowLineNumbers
                                )
                                HorizontalDivider(color = colors.border)
                                SettingSwitchRow(
                                    title = "Resaltar línea actual",
                                    subtitle = "Destaca visualmente la línea donde está el cursor",
                                    checked = preferences.highlightCurrentLine,
                                    testTag = "setting_highlight_line",
                                    onCheckedChange = onSetHighlightCurrentLine
                                )
                                HorizontalDivider(color = colors.border)
                                SettingSwitchRow(
                                    title = "Guías de indentación",
                                    subtitle = "Dibuja líneas verticales para bloques de código",
                                    checked = preferences.indentGuidesEnabled,
                                    testTag = "setting_indent_guides",
                                    onCheckedChange = onSetIndentGuides
                                )
                                HorizontalDivider(color = colors.border)
                                SettingSwitchRow(
                                    title = "Guardado automático",
                                    subtitle = "Guarda los cambios automáticamente tras dejar de escribir",
                                    checked = preferences.autoSaveEnabled,
                                    testTag = "setting_auto_save",
                                    onCheckedChange = onSetAutoSave
                                )
                                HorizontalDivider(color = colors.border)
                                SettingSwitchRow(
                                    title = "Barra auxiliar para programar",
                                    subtitle = "Muestra símbolos rápidos y flechas sobre el teclado",
                                    checked = preferences.showCodingKeyboardBar,
                                    testTag = "setting_coding_bar",
                                    onCheckedChange = onSetCodingKeyboardBar
                                )
                            }
                        }
                        }
                        SettingsTab.SERVIDOR -> {
                        item {
                            VyrionSection(
                                state = vyrionState,
                                onConnect = onVyrionConnect,
                                onDisconnect = onVyrionDisconnect,
                                onAutoPush = onVyrionAutoPush,
                                onOpenHubs = onVyrionOpenHubs
                            )
                        }
                        }
                        SettingsTab.CLAUDE -> {
                        item {
                            ClaudeBridgeSection(
                                state = claudeBridge,
                                onSetEnabled = onSetClaudeBridgeEnabled,
                                onSetAllowWrites = onSetClaudeBridgeAllowWrites
                            )
                        }
                        }
                        SettingsTab.PUBLICAR -> {
                        item {
                            PublishSection(state = publish, onAction = onPublishAction)
                        }
                        }
                        SettingsTab.DISCORD -> {
                        item {
                            DiscordIntegrationSection(
                                preferences = preferences,
                                status = discordStatus,
                                account = discordAccount,
                                onSignIn = onDiscordSignIn,
                                onSignOut = onDiscordSignOut,
                                onSetEnabled = onSetDiscordEnabled,
                                onSetShowProject = onSetDiscordShowProject,
                                onSetShowLanguage = onSetDiscordShowLanguage,
                                onSetShowFileName = onSetDiscordShowFileName
                            )
                        }
                        }
                    }
                }
            }
        }
    }
}

private enum class SettingsTab(val label: String, val icon: ImageVector) {
    APARIENCIA("Apariencia", Icons.Outlined.Palette),
    EDITOR("Editor", Icons.Outlined.Code),
    SERVIDOR("Servidor", Icons.Outlined.Dns),
    CLAUDE("Claude", Icons.Outlined.AutoAwesome),
    PUBLICAR("Publicar", Icons.Outlined.CloudUpload),
    DISCORD("Discord", Icons.Outlined.Forum)
}

/** Barra de sub-pestañas desplazable; la seleccionada se rellena con el color de acento. */
@Composable
private fun SettingsTabBar(
    selectedIndex: Int,
    activeTabs: Set<SettingsTab>,
    onSelect: (Int) -> Unit
) {
    val colors = LocalCodeXColors.current
    ScrollableTabRow(
        selectedTabIndex = selectedIndex,
        containerColor = colors.background,
        edgePadding = 12.dp,
        indicator = {},
        divider = {}
    ) {
        SettingsTab.entries.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            val background by animateColorAsState(
                if (selected) colors.accent.copy(alpha = 0.18f) else Color.Transparent,
                label = "tabBackground"
            )
            val tint by animateColorAsState(
                if (selected) colors.accent else colors.textSecondary,
                label = "tabTint"
            )
            Tab(
                selected = selected,
                onClick = { onSelect(index) },
                modifier = Modifier.testTag("settings_tab_${tab.name}")
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 3.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(background)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(tab.label, color = tint, style = MaterialTheme.typography.labelLarge)
                    if (tab in activeTabs) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF3FB950))
                        )
                    }
                }
            }
        }
    }
}

/** Sección "Discord Integration": estado, vista previa de lo que se comparte y privacidad. */
@Composable
private fun DiscordIntegrationSection(
    preferences: IdePreferences,
    status: DiscordPresenceStatus,
    account: DiscordAccountState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetShowProject: (Boolean) -> Unit,
    onSetShowLanguage: (Boolean) -> Unit,
    onSetShowFileName: (Boolean) -> Unit
) {
    val colors = LocalCodeXColors.current
    val shape = RoundedCornerShape(12.dp)
    // Vista previa con datos de ejemplo, pasada por el MISMO filtro de privacidad que el envío real.
    val preview = PresenceActivityBuilder.build(
        snapshot = EditorSnapshot(projectName = "MiProyecto", fileName = "main.lua", languageName = "Lua"),
        settings = preferences.discordSettings(),
        startTimestampSec = 0L
    )
    val shared = status == DiscordPresenceStatus.Connected && preview != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, colors.border, shape)
            .padding(14.dp)
    ) {
        // Cabecera: título + estado
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "DISCORD INTEGRATION",
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            DiscordStatusPill(status = status)
        }
        Spacer(modifier = Modifier.height(12.dp))

        // Cuenta
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val profile = account.toDiscordProfile()
            DiscordAvatar(size = 48.dp, avatarUrl = profile.avatarUrl)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    profile.displayName ?: "Discord",
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when (account) {
                        is DiscordAccountState.SignedIn -> profile.handle ?: ""
                        is DiscordAccountState.SigningIn -> account.step
                        is DiscordAccountState.Error -> "Error: " + account.message
                        DiscordAccountState.SignedOut ->
                            if (status == DiscordPresenceStatus.Connected) "Usa la sesión de la app de Discord"
                            else discordStatusLabel(status)
                    },
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("setting_discord_account")
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        when (account) {
            is DiscordAccountState.SignedIn -> OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().testTag("setting_discord_signout")
            ) { Text("Cerrar sesión de Discord") }
            is DiscordAccountState.SigningIn -> Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth()
            ) { Text(account.step) }
            else -> Button(
                onClick = onSignIn,
                modifier = Modifier.fillMaxWidth().testTag("setting_discord_signin")
            ) { Text("Iniciar sesión con Discord") }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = colors.border)
        Spacer(modifier = Modifier.height(12.dp))

        // Vista previa
        Text("Vista previa de Rich Presence", color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panelSecondary)
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.panel),
                    contentAlignment = Alignment.Center
                ) { CodeXLogo(size = 30.dp) }
                Column(modifier = Modifier.weight(1f)) {
                    Text("CodeX IDE", color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (preview == null) {
                        Text("Actividad desactivada", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        preview.details?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
                        preview.state?.let { Text(it, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (shared) colors.success else colors.textSecondary)
                )
                Text(
                    text = if (shared) "Actividad compartida" else "Actividad no compartida",
                    color = if (shared) colors.success else colors.textSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = colors.border)
        Spacer(modifier = Modifier.height(4.dp))

        // Privacidad
        Text("Privacidad", color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
        SettingSwitchRow(
            title = "Mostrar actividad en Discord",
            subtitle = "Requiere la app de Discord instalada y con sesión iniciada",
            checked = preferences.discordPresenceEnabled,
            testTag = "setting_discord_enabled",
            onCheckedChange = onSetEnabled
        )
        HorizontalDivider(color = colors.border)
        SettingSwitchRow(
            title = "Mostrar nombre del proyecto",
            subtitle = "Si lo desactivas, el nombre no se envía a Discord",
            checked = preferences.discordShowProjectName,
            testTag = "setting_discord_project",
            onCheckedChange = onSetShowProject
        )
        HorizontalDivider(color = colors.border)
        SettingSwitchRow(
            title = "Mostrar lenguaje",
            subtitle = "Por ejemplo: Kotlin, Lua o Python",
            checked = preferences.discordShowLanguage,
            testTag = "setting_discord_language",
            onCheckedChange = onSetShowLanguage
        )
        HorizontalDivider(color = colors.border)
        SettingSwitchRow(
            title = "Mostrar nombre del archivo",
            subtitle = "Solo el nombre, nunca rutas ni el contenido del código",
            checked = preferences.discordShowFileName,
            testTag = "setting_discord_file",
            onCheckedChange = onSetShowFileName
        )
        HorizontalDivider(color = colors.border)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Estado: " + discordStatusLabel(status),
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("setting_discord_status")
        )
    }
}

/** Sección "Claude (MCP)": comparte el proyecto activo con claude.ai a través del servidor Vyrion. */
@Composable
private fun ClaudeBridgeSection(
    state: ClaudeBridgeState,
    onSetEnabled: (Boolean) -> Unit,
    onSetAllowWrites: (Boolean) -> Unit
) {
    val colors = LocalCodeXColors.current
    val context = LocalContext.current
    SettingsSection(title = "CLAUDE (MCP)") {
        Text(
            text = "Deja que Claude (claude.ai) lea y edite los archivos del proyecto abierto. La conexión pasa por tu servidor Vyrion y la app debe estar abierta.",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingSwitchRow(
            title = "Compartir proyecto con Claude",
            subtitle = "Apagado por defecto. Solo se comparte el proyecto activo (no los hubs de Vyrion).",
            checked = state.enabled,
            testTag = "setting_claude_enabled",
            onCheckedChange = onSetEnabled
        )
        HorizontalDivider(color = colors.border)
        SettingSwitchRow(
            title = "Permitir que Claude modifique archivos",
            subtitle = "Desactivado = solo lectura. Claude nunca borra archivos ni ve claves ni .env.",
            checked = state.allowWrites,
            testTag = "setting_claude_writes",
            onCheckedChange = onSetAllowWrites
        )
        HorizontalDivider(color = colors.border)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Estado: " + state.status,
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("setting_claude_status")
        )
        if (state.enabled && !state.vyrionConnected) {
            Text(
                text = "Conecta antes con tu servidor Vyrion (sección anterior).",
                color = colors.warning,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (state.connectorUrl.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Conector para claude.ai",
                color = colors.textPrimary,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(text = state.connectorUrl, color = colors.textPrimary, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "En claude.ai añade un conector personalizado con esta URL y la cabecera Authorization: Bearer + el valor de VYRION_MCP_TOKEN de tu backend. Ese token no se guarda en esta app.",
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("URL del conector MCP", state.connectorUrl))
                Toast.makeText(context, "URL copiada", Toast.LENGTH_SHORT).show()
            }) { Text("Copiar URL") }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copiado", Toast.LENGTH_SHORT).show()
}

/** Sección "Publicar (raw)": destinos, permiso para Claude y lista de enlaces con copiado en un toque. */
@Composable
private fun PublishSection(state: PublishUiState, onAction: (PublishAction) -> Unit) {
    val colors = LocalCodeXColors.current
    var ghToken by remember { mutableStateOf("") }
    var ghOwner by remember(state.githubOwner) { mutableStateOf(state.githubOwner) }
    var ghRepo by remember(state.githubRepo) { mutableStateOf(state.githubRepo) }
    var ghBranch by remember(state.githubBranch) { mutableStateOf(state.githubBranch) }
    var pfKey by remember { mutableStateOf("") }

    SettingsSection(title = "PUBLICAR (RAW)") {
        Text(
            text = "Publica archivos del proyecto como enlace raw y actualízalos en el mismo enlace. Claude también puede hacerlo si lo permites.",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingSwitchRow(
            title = "Permitir que Claude publique",
            subtitle = "Apagado por defecto. Solo usa los destinos configurados aquí; gists y pastes son no listados, pero cualquiera con el enlace los ve.",
            checked = state.allowClaude,
            testTag = "setting_publish_claude",
            onCheckedChange = { onAction(PublishAction.SetAllowClaude(it)) }
        )
        HorizontalDivider(color = colors.border)

        Spacer(modifier = Modifier.height(8.dp))
        Text("GitHub (repositorio y gist)", color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = ghToken,
            onValueChange = { ghToken = it },
            label = { Text(if (state.githubTokenSet) "Token de GitHub (vacío = conservar)" else "Token de GitHub") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("setting_publish_gh_token")
        )
        OutlinedTextField(
            value = ghOwner, onValueChange = { ghOwner = it },
            label = { Text("Usuario u organización") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("setting_publish_gh_owner")
        )
        OutlinedTextField(
            value = ghRepo, onValueChange = { ghRepo = it },
            label = { Text("Repositorio (para publicar archivos)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("setting_publish_gh_repo")
        )
        OutlinedTextField(
            value = ghBranch, onValueChange = { ghBranch = it },
            label = { Text("Rama") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("setting_publish_gh_branch")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                onAction(PublishAction.SaveGithub(ghToken.ifBlank { null }, ghOwner, ghRepo, ghBranch))
                ghToken = ""
            }) { Text("Guardar GitHub") }
            if (state.githubTokenSet) {
                OutlinedButton(onClick = { onAction(PublishAction.ClearGithubToken) }) { Text("Quitar token") }
            }
        }
        Text(
            text = "El token necesita escritura en «Contents» del repositorio (y «Gists» para gists). Se guarda cifrado en este teléfono y nunca se envía a Claude.",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = colors.border)
        Spacer(modifier = Modifier.height(8.dp))
        Text("Pastefy", color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = pfKey,
            onValueChange = { pfKey = it },
            label = { Text(if (state.pastefyKeySet) "API key de Pastefy (vacío = conservar)" else "API key de Pastefy") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("setting_publish_pf_key")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                onAction(PublishAction.SavePastefy(pfKey.ifBlank { null }))
                pfKey = ""
            }) { Text("Guardar Pastefy") }
            if (state.pastefyKeySet) {
                OutlinedButton(onClick = { onAction(PublishAction.ClearPastefyKey) }) { Text("Quitar clave") }
            }
        }
        Text(
            text = "La API key se crea en pastefy.app/apikeys. También puedes publicar en tu backend Vyrion (sin configurar nada aquí) si estás conectado.",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = colors.border)
        Spacer(modifier = Modifier.height(8.dp))
        Text("Publicaciones", color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (state.publications.isEmpty()) {
            Text(
                text = "Aún no hay ninguna. Pídele a Claude, por ejemplo: «publica main.lua en pastefy».",
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
        state.publications.forEach { p ->
            PublicationRow(p = p, busy = state.busyId == p.id, anyBusy = state.busyId != null, onAction = onAction)
            HorizontalDivider(color = colors.border)
        }
        state.message?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = it,
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("setting_publish_message")
            )
        }
    }
}

@Composable
private fun PublicationRow(p: Publication, busy: Boolean, anyBusy: Boolean, onAction: (PublishAction) -> Unit) {
    val colors = LocalCodeXColors.current
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(p.name, color = colors.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            text = "${p.target.label} · ${p.project}/${p.path}",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { copyToClipboard(context, "Enlace raw", p.rawUrl) },
                modifier = Modifier.weight(1f).testTag("publication_copy_raw")
            ) { Text("Copiar raw", style = MaterialTheme.typography.labelMedium) }
            OutlinedButton(
                onClick = { copyToClipboard(context, "Loadstring", p.loadstring) },
                modifier = Modifier.weight(1f).testTag("publication_copy_loadstring")
            ) { Text("Copiar loadstring", style = MaterialTheme.typography.labelMedium) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onAction(PublishAction.Republish(p.id)) },
                enabled = !anyBusy,
                modifier = Modifier.weight(1f)
            ) { Text(if (busy) "Actualizando…" else "Actualizar", style = MaterialTheme.typography.labelMedium) }
            OutlinedButton(
                onClick = { onAction(PublishAction.Remove(p.id)) },
                modifier = Modifier.weight(1f)
            ) { Text("Quitar de la lista", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = LocalCodeXColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panel)
            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
            .padding(14.dp)
    ) {
        Text(
            text = title,
            color = colors.accent,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SelectablePill(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.2f) else colors.panelSecondary)
            .border(1.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = if (selected) colors.accent else colors.textPrimary,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalCodeXColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}


@Composable
private fun VyrionSection(
    state: VyrionState,
    onConnect: (String, String, Boolean) -> Unit,
    onDisconnect: (Boolean) -> Unit,
    onAutoPush: (Boolean) -> Unit,
    onOpenHubs: () -> Unit
) {
    val colors = LocalCodeXColors.current
    var url by remember(state.savedUrl) { mutableStateOf(state.savedUrl) }
    var token by remember { mutableStateOf("") }
    var rememberToken by remember { mutableStateOf(true) }
    val busy = state.status == VyrionStatus.CONNECTING

    SettingsSection(title = "VYRION BACKEND (HUBS EN TIEMPO REAL)") {
        Text(
            text = "Estado: " + vyrionStatusLabel(state),
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("setting_vyrion_status")
        )
        if (state.otherEditors.isNotEmpty()) {
            Text(
                text = "Editando ahora: " + state.otherEditors.entries.joinToString("; ") { (file, names) ->
                    "$file (${names.joinToString()})"
                },
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (!state.isConnected) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("URL del backend (https://…)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth().testTag("setting_vyrion_url")
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text(if (state.hasSavedToken) "Token de CodeX IDE (vacío = usar el guardado)" else "Token de CodeX IDE (VYRION_IDE_TOKEN)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().testTag("setting_vyrion_token")
            )
            SettingSwitchRow(
                title = "Recordar token en este dispositivo",
                subtitle = "Se guarda cifrado con el Keystore de Android y fuera de las copias de seguridad",
                checked = rememberToken,
                testTag = "setting_vyrion_remember",
                onCheckedChange = { rememberToken = it }
            )
            Button(
                onClick = { onConnect(url, token, rememberToken); token = "" },
                enabled = !busy && url.isNotBlank() && (token.isNotBlank() || state.hasSavedToken),
                modifier = Modifier.fillMaxWidth().testTag("setting_vyrion_connect")
            ) {
                Text(if (busy) "Conectando…" else "Conectar")
            }
            if (state.hasSavedToken) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { onDisconnect(true) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Olvidar token guardado") }
            }
        } else {
            SettingSwitchRow(
                title = "Guardar automáticamente en el servidor",
                subtitle = "Desactivado por defecto: los hubs son scripts en producción. Con esto activo, cada pausa al escribir publica el cambio",
                checked = state.autoPush,
                testTag = "setting_vyrion_autopush",
                onCheckedChange = onAutoPush
            )
            Button(
                onClick = onOpenHubs,
                modifier = Modifier.fillMaxWidth().testTag("setting_vyrion_open")
            ) { Text("Abrir hubs en el editor") }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = { onDisconnect(false) },
                modifier = Modifier.fillMaxWidth().testTag("setting_vyrion_disconnect")
            ) { Text("Desconectar") }
        }
    }
}

private fun vyrionStatusLabel(s: VyrionState): String = when (s.status) {
    VyrionStatus.DISCONNECTED -> "desconectado"
    VyrionStatus.CONNECTING -> "conectando…"
    VyrionStatus.CONNECTED -> "conectado · ${s.hubs.size} hubs en vivo"
    VyrionStatus.RECONNECTING -> "sin señal en tiempo real, reintentando…"
    VyrionStatus.ERROR -> "error: ${s.message ?: "desconocido"}"
}

private fun discordStatusLabel(status: DiscordPresenceStatus): String = when (status) {
    DiscordPresenceStatus.Disabled -> "desactivado"
    DiscordPresenceStatus.NotConfigured -> "falta configurar el Application ID de Discord en esta compilación"
    DiscordPresenceStatus.SdkUnavailable -> "esta compilación no incluye el Discord Social SDK"
    DiscordPresenceStatus.Paused -> "en pausa (la app está en segundo plano)"
    DiscordPresenceStatus.Connecting -> "conectando con Discord…"
    DiscordPresenceStatus.Connected -> "conectado (Discord aceptó la actividad)"
    DiscordPresenceStatus.DiscordNotInstalled -> "la app de Discord no está instalada"
    is DiscordPresenceStatus.Disconnected -> "Discord desconectado, reintentando (${status.message})"
    is DiscordPresenceStatus.Error -> "error de conexión, reintentando (${status.message})"
}
