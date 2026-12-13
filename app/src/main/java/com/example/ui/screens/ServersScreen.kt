package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.viewmodel.VyrionAdminResult
import com.example.vyrion.HubMeta
import com.example.vyrion.VyrionState
import com.example.vyrion.VyrionStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

// Paleta «océano»: negro abisal → azul profundo → azul océano → celeste.
private val Abyss = Color(0xFF020B14)
private val Deep = Color(0xFF04223A)
private val Ocean = Color(0xFF0077B6)
private val Sky = Color(0xFF48CAE4)
private val SkyLight = Color(0xFF90E0EF)
private val Foam = Color(0xFFE6F6FB)
private val Mist = Color(0xFF8FB4C7)
private val Coral = Color(0xFFFF6B6B)
private val Amber = Color(0xFFFFB703)
private val DialogBg = Color(0xFF06192B)

private val READ_ONLY_HUBS = setOf("keysystem.lua", "keysystem_obfuscated.lua")
private val HUB_NAME_RE = Regex("^[A-Za-z0-9][A-Za-z0-9 _.\\-]{0,99}$")
private const val MAX_PUBLISH_BYTES = 2_000_000

private fun formatBytes(n: Long): String = when {
    n < 1024 -> "$n B"
    n < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", n / 1024.0)
    else -> String.format(Locale.US, "%.2f MB", n / (1024.0 * 1024.0))
}

@Composable
fun ServersScreen(
    state: VyrionState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onOpenHub: (String) -> Unit,
    onCreate: (String, String, (VyrionAdminResult) -> Unit) -> Unit,
    onDelete: (String, (VyrionAdminResult) -> Unit) -> Unit,
    onSetProtected: (String, Boolean, (VyrionAdminResult) -> Unit) -> Unit,
    onElevate: (String, (VyrionAdminResult) -> Unit) -> Unit,
    onLeaveElevation: () -> Unit,
    onReadFile: (Uri, (String?, String?) -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPublish by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<HubMeta?>(null) }
    var unprotectTarget by remember { mutableStateOf<HubMeta?>(null) }
    var showElevate by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val now by produceState(System.currentTimeMillis(), state.elevatedUntil) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val remainingMs = (state.elevatedUntil - now).coerceAtLeast(0L)
    val elevated = remainingMs > 0L

    fun handle(result: VyrionAdminResult, retry: () -> Unit) {
        if (result is VyrionAdminResult.NeedsElevation) {
            pendingAction = retry
            showElevate = true
        }
    }

    fun doDelete(hub: HubMeta) {
        onDelete(hub.filename) { r -> handle(r) { doDelete(hub) } }
    }

    fun doSetProtected(hub: HubMeta, protect: Boolean) {
        onSetProtected(hub.filename, protect) { r -> handle(r) { doSetProtected(hub, protect) } }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Black, Abyss, Deep)))
    ) {
        // Resplandor celeste en la parte superior (efecto «superficie del océano»).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(Brush.radialGradient(listOf(Sky.copy(alpha = 0.22f), Color.Transparent)))
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("servers_back")) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Volver", tint = SkyLight)
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(Ocean, Sky))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Dns, contentDescription = null, tint = Color.Black, modifier = Modifier.size(24.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Servidores", color = Foam, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Vyrion · hubs en tiempo real", color = Mist, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = onRefresh, enabled = state.isConnected) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Actualizar", tint = if (state.isConnected) SkyLight else Mist.copy(alpha = 0.4f))
                    }
                }
            }

            item { ConnectionCard(state, elevated, remainingMs, onOpenSettings, onActivate = { showElevate = true }, onLeave = onLeaveElevation) }

            if (state.isConnected) {
                item { StatsRow(state.hubs) }

                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Hubs",
                            color = Foam,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { showPublish = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Sky, contentColor = Color.Black),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("servers_publish")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Publicar hub")
                        }
                    }
                }

                if (state.hubs.isEmpty()) {
                    item { Text("Todavía no hay hubs en el servidor.", color = Mist, style = MaterialTheme.typography.bodyMedium) }
                }

                items(state.hubs, key = { it.filename }) { hub ->
                    HubCard(
                        hub = hub,
                        editors = state.otherEditors[hub.filename].orEmpty(),
                        onOpen = { onOpenHub(hub.filename) },
                        onToggleProtect = {
                            if (hub.isProtected) unprotectTarget = hub else doSetProtected(hub, true)
                        },
                        onDelete = { deleteTarget = hub }
                    )
                }
            }
        }
    }

    // ---- Diálogos ----------------------------------------------------------------------------

    if (showPublish) {
        PublishDialog(
            existing = state.hubs.map { it.filename.lowercase() }.toSet(),
            onReadFile = onReadFile,
            onDismiss = { showPublish = false },
            onPublish = { name, content ->
                showPublish = false
                onCreate(name, content) { /* el mensaje lo muestra el ViewModel */ }
            }
        )
    }

    deleteTarget?.let { hub ->
        var typed by remember(hub.filename) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = DialogBg,
            titleContentColor = Foam,
            textContentColor = Mist,
            title = { Text("Eliminar ${hub.filename}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Se elimina de forma DEFINITIVA del servidor (también de Firestore) y deja de entregarse a quien lo use. No se puede deshacer.")
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        label = { Text("Escribe ${hub.filename} para confirmar") },
                        singleLine = true,
                        colors = oceanFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("servers_delete_confirm_field")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { deleteTarget = null; doDelete(hub) },
                    enabled = typed == hub.filename
                ) { Text("Eliminar", color = if (typed == hub.filename) Coral else Mist.copy(alpha = 0.4f)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancelar", color = SkyLight) } }
        )
    }

    unprotectTarget?.let { hub ->
        AlertDialog(
            onDismissRequest = { unprotectTarget = null },
            containerColor = DialogBg,
            titleContentColor = Foam,
            textContentColor = Mist,
            title = { Text("Quitar protección") },
            text = { Text("${hub.filename} dejará de estar protegido. Según la configuración del servidor (VYRION_RAW_MODE) podría volver a poder descargarse directamente por /raw. ¿Continuar?") },
            confirmButton = {
                TextButton(onClick = { unprotectTarget = null; doSetProtected(hub, false) }) { Text("Quitar", color = Amber) }
            },
            dismissButton = { TextButton(onClick = { unprotectTarget = null }) { Text("Cancelar", color = SkyLight) } }
        )
    }

    if (showElevate) {
        var token by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        val errorText = error
        AlertDialog(
            onDismissRequest = { if (!busy) { showElevate = false; pendingAction = null } },
            containerColor = DialogBg,
            titleContentColor = Foam,
            textContentColor = Mist,
            title = { Text("Modo administrador") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Borrar y proteger hubs exige el token de administración del IDE (VYRION_IDE_ADMIN_TOKEN). Dura unos minutos y no se guarda en el teléfono.")
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it; error = null },
                        label = { Text("Token de administración del IDE") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = error != null,
                        supportingText = if (errorText != null) { { Text(errorText, color = Coral) } } else null,
                        colors = oceanFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("servers_elevate_field")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = token.isNotBlank() && !busy,
                    onClick = {
                        busy = true
                        onElevate(token) { r ->
                            busy = false
                            when (r) {
                                is VyrionAdminResult.Ok -> {
                                    showElevate = false
                                    val retry = pendingAction
                                    pendingAction = null
                                    retry?.invoke()
                                }
                                is VyrionAdminResult.Failed -> error = r.message
                                VyrionAdminResult.NeedsElevation -> Unit
                            }
                        }
                    }
                ) { Text(if (busy) "Activando…" else "Activar", color = Sky) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showElevate = false; pendingAction = null }) { Text("Cancelar", color = SkyLight) }
            }
        )
    }
}

@Composable
private fun oceanFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Foam,
    unfocusedTextColor = Foam,
    focusedBorderColor = Sky,
    unfocusedBorderColor = Ocean,
    focusedLabelColor = Sky,
    unfocusedLabelColor = Mist,
    cursorColor = Sky
)

@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF0B2E4A), Color(0xFF04121F))))
            .border(1.dp, Brush.linearGradient(listOf(Sky.copy(alpha = 0.55f), Ocean.copy(alpha = 0.12f))), shape)
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun ConnectionCard(
    state: VyrionState,
    elevated: Boolean,
    remainingMs: Long,
    onOpenSettings: () -> Unit,
    onActivate: () -> Unit,
    onLeave: () -> Unit
) {
    val (dot, label) = when (state.status) {
        VyrionStatus.CONNECTED -> Sky to "Conectado"
        VyrionStatus.RECONNECTING -> Amber to "Reconectando…"
        VyrionStatus.CONNECTING -> SkyLight to "Conectando…"
        VyrionStatus.ERROR -> Coral to "Error"
        VyrionStatus.DISCONNECTED -> Mist to "Sin conexión"
    }
    val host = state.savedUrl.removePrefix("https://").removePrefix("http://").ifBlank { "Sin servidor configurado" }

    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
                Column(Modifier.weight(1f)) {
                    Text(label, color = Foam, fontWeight = FontWeight.SemiBold)
                    Text(host, color = Mist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!state.isConnected) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        border = BorderStroke(1.dp, Sky),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("servers_open_settings")
                    ) { Text("Conectar", color = Sky) }
                }
            }
            if (state.status == VyrionStatus.ERROR && !state.message.isNullOrBlank()) {
                Text(state.message, color = Coral, style = MaterialTheme.typography.bodySmall)
            }
            if (state.isConnected) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        if (elevated) Icons.Filled.LockOpen else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = if (elevated) Amber else Mist,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (elevated) {
                            val s = remainingMs / 1000
                            "Modo administrador activo · %d:%02d".format(s / 60, s % 60)
                        } else {
                            "Modo administrador desactivado (necesario para borrar y proteger)"
                        },
                        color = if (elevated) Amber else Mist,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = if (elevated) onLeave else onActivate, modifier = Modifier.testTag("servers_elevate_toggle")) {
                        Text(if (elevated) "Salir" else "Activar", color = if (elevated) Amber else Sky)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsRow(hubs: List<HubMeta>) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        StatChip("Hubs", hubs.size.toString(), Modifier.weight(1f))
        StatChip("Protegidos", hubs.count { it.isProtected }.toString(), Modifier.weight(1f))
        StatChip("Tamaño", formatBytes(hubs.sumOf { it.size }), Modifier.weight(1f))
    }
}

@Composable
private fun StatChip(title: String, value: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Ocean.copy(alpha = 0.18f))
            .border(1.dp, Sky.copy(alpha = 0.3f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(value, color = SkyLight, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(title, color = Mist, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Badge(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun HubCard(
    hub: HubMeta,
    editors: List<String>,
    onOpen: () -> Unit,
    onToggleProtect: () -> Unit,
    onDelete: () -> Unit
) {
    val readOnly = hub.filename.lowercase() in READ_ONLY_HUBS
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }
    GlassCard(modifier = Modifier.testTag("hub_card_${hub.filename}")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Ocean.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Description, contentDescription = null, tint = SkyLight) }
                Column(Modifier.weight(1f)) {
                    Text(hub.filename, color = Foam, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val modified = if (hub.lastModified > 0) " · ${dateFmt.format(Date(hub.lastModified))}" else ""
                    Text(
                        "${formatBytes(hub.size)} · ${hub.lines} líneas · v${hub.version}$modified",
                        color = Mist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (hub.isProtected) Badge("Protegido", Sky, Icons.Filled.Lock)
                if (readOnly) Badge("Solo lectura", Amber)
                if (editors.isNotEmpty()) Badge("Editando: ${editors.joinToString()}", SkyLight)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onOpen,
                    border = BorderStroke(1.dp, Sky),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, tint = Sky, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Abrir", color = Sky, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onToggleProtect,
                    enabled = !readOnly,
                    border = BorderStroke(1.dp, if (readOnly) Mist.copy(alpha = 0.3f) else Ocean),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        if (hub.isProtected) Icons.Filled.LockOpen else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = SkyLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(if (hub.isProtected) "Desproteger" else "Proteger", color = SkyLight, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onDelete,
                    enabled = !readOnly,
                    border = BorderStroke(1.dp, if (readOnly) Mist.copy(alpha = 0.3f) else Coral.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = Coral, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Borrar", color = Coral, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PublishDialog(
    existing: Set<String>,
    onReadFile: (Uri, (String?, String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onPublish: (String, String) -> Unit
) {
    var hubName by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var sourceLabel by remember { mutableStateOf("Hub vacío (se crea con un comentario inicial)") }
    var fileError by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            onReadFile(uri) { name, text ->
                if (text == null) {
                    fileError = "No se pudo leer el archivo."
                } else {
                    fileError = null
                    content = text
                    sourceLabel = "${name ?: "archivo"} · ${formatBytes(text.toByteArray(Charsets.UTF_8).size.toLong())}"
                    if (hubName.isBlank() && name != null) hubName = name.substringBeforeLast('.', name)
                }
            }
        }
    }

    val finalName = hubName.trim().let { if (it.isEmpty() || it.contains('.')) it else "$it.lua" }
    val bytes = remember(content) { content.toByteArray(Charsets.UTF_8).size }
    val problem: String? = when {
        finalName.isEmpty() -> null
        !HUB_NAME_RE.matches(finalName) -> "Solo letras, números, espacios, guion, guion bajo y punto."
        finalName.lowercase() in READ_ONLY_HUBS -> "Ese nombre está reservado."
        finalName.lowercase() in existing -> "Ya existe un hub con ese nombre."
        bytes > MAX_PUBLISH_BYTES -> "El archivo supera el máximo de 2 MB."
        else -> null
    }
    val canPublish = finalName.isNotEmpty() && problem == null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogBg,
        titleContentColor = Foam,
        textContentColor = Mist,
        title = { Text("Publicar hub") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = hubName,
                    onValueChange = { hubName = it },
                    label = { Text("Nombre del hub (ej. MiHub.lua)") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = if (problem != null) { { Text(problem, color = Coral) } } else null,
                    colors = oceanFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("servers_publish_name")
                )
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    border = BorderStroke(1.dp, Sky),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Elegir archivo del teléfono (.lua / .txt)", color = Sky) }
                Text(sourceLabel, color = Mist, style = MaterialTheme.typography.bodySmall)
                fileError?.let { Text(it, color = Coral, style = MaterialTheme.typography.bodySmall) }
                Text("Se publica en el servidor al instante y queda disponible en la lista de hubs.", color = Mist, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = canPublish,
                onClick = { onPublish(finalName, content.ifEmpty { "-- Vyrion hub: $finalName\n" }) }
            ) { Text("Publicar", color = if (canPublish) Sky else Mist.copy(alpha = 0.4f)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = SkyLight) } }
    )
}
