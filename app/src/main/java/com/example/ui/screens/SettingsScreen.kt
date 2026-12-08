package com.example.ui.screens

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
import com.example.discord.DiscordPresenceStatus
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
    onSetDiscordEnabled: (Boolean) -> Unit = {},
    onSetDiscordShowProject: (Boolean) -> Unit = {},
    onSetDiscordShowLanguage: (Boolean) -> Unit = {},
    onSetDiscordShowFileName: (Boolean) -> Unit = {},
    vyrionState: VyrionState = VyrionState(),
    onVyrionConnect: (url: String, token: String, remember: Boolean) -> Unit = { _, _, _ -> },
    onVyrionDisconnect: (forgetToken: Boolean) -> Unit = {},
    onVyrionAutoPush: (Boolean) -> Unit = {},
    onVyrionOpenHubs: () -> Unit = {}
) {
    val colors = LocalCodeXColors.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Configuración",
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Todas las preferencias se guardan localmente de forma automática.",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Apariencia de la App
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

            // Tema de sintaxis del editor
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

            // Tipografía del editor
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
                        Text("Tabulación (espacios)", color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectablePill("2 espacios", preferences.tabWidth == 2, "setting_tab_2") { onSetTabWidth(2) }
                            SelectablePill("4 espacios", preferences.tabWidth == 4, "setting_tab_4") { onSetTabWidth(4) }
                        }
                    }
                }
            }

            // Comportamiento del editor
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

            // Vyrion backend
            item {
                VyrionSection(
                    state = vyrionState,
                    onConnect = onVyrionConnect,
                    onDisconnect = onVyrionDisconnect,
                    onAutoPush = onVyrionAutoPush,
                    onOpenHubs = onVyrionOpenHubs
                )
            }

            // Discord Rich Presence
            item {
                SettingsSection(title = "DISCORD RICH PRESENCE") {
                    SettingSwitchRow(
                        title = "Mostrar actividad en Discord",
                        subtitle = "Requiere la app de Discord instalada y con sesión iniciada",
                        checked = preferences.discordPresenceEnabled,
                        testTag = "setting_discord_enabled",
                        onCheckedChange = onSetDiscordEnabled
                    )
                    HorizontalDivider(color = colors.border)
                    SettingSwitchRow(
                        title = "Mostrar nombre del proyecto",
                        subtitle = "Si lo desactivas, el nombre no se envía a Discord",
                        checked = preferences.discordShowProjectName,
                        testTag = "setting_discord_project",
                        onCheckedChange = onSetDiscordShowProject
                    )
                    HorizontalDivider(color = colors.border)
                    SettingSwitchRow(
                        title = "Mostrar lenguaje",
                        subtitle = "Por ejemplo: Kotlin, Lua o Python",
                        checked = preferences.discordShowLanguage,
                        testTag = "setting_discord_language",
                        onCheckedChange = onSetDiscordShowLanguage
                    )
                    HorizontalDivider(color = colors.border)
                    SettingSwitchRow(
                        title = "Mostrar nombre del archivo",
                        subtitle = "Solo el nombre, nunca rutas ni el contenido del código",
                        checked = preferences.discordShowFileName,
                        testTag = "setting_discord_file",
                        onCheckedChange = onSetDiscordShowFileName
                    )
                    HorizontalDivider(color = colors.border)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Estado: " + discordStatusLabel(discordStatus),
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("setting_discord_status")
                    )
                }
            }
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
                label = { Text(if (state.hasSavedToken) "Token de admin (vacío = usar el guardado)" else "Token de admin (VYRION_ADMIN_TOKEN)") },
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
