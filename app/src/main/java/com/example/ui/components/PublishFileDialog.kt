package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.vyrion.PublishTarget
import com.example.vyrion.PublishUiState

/** Publica el archivo abierto en GitHub o Pastefy, o actualiza el mismo enlace. */
@Composable
fun PublishFileDialog(
    fileName: String,
    path: String,
    project: String?,
    state: PublishUiState,
    onPublish: (PublishTarget) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val targets = buildList {
        if (state.githubTokenSet && state.githubOwner.isNotBlank() && state.githubRepo.isNotBlank()) add(PublishTarget.GITHUB_REPO)
        if (state.githubTokenSet) add(PublishTarget.GITHUB_GIST)
        if (state.pastefyKeySet) add(PublishTarget.PASTEFY)
    }
    val published = state.publications.filter { it.project == project && it.path == path }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Publicar $fileName") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Cualquiera con el enlace podrá ver el código: revisa que no lleve claves ni webhooks. " +
                        "En el repositorio, un archivo con el mismo nombre se sobrescribe.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (targets.isEmpty()) Text("Primero guarda tu token de GitHub o tu clave de Pastefy en Ajustes → Publicar.")
                targets.forEach { target ->
                    val exists = published.any { it.target == target }
                    Button(
                        onClick = { onPublish(target) },
                        enabled = state.busyId == null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text((if (exists) "Actualizar en " else "Publicar en ") + target.label) }
                }
                if (state.busyId != null) Text("Publicando…")
                state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                published.forEach { p ->
                    TextButton(onClick = { clipboard.setText(AnnotatedString(p.loadstring)) }) {
                        Text("Copiar loadstring · ${p.target.label}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = onOpenSettings) { Text("Ajustes") } }
    )
}
