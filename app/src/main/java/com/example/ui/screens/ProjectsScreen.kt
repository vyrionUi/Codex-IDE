package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ProjectInfo
import com.example.model.ProjectTemplate
import com.example.ui.components.LanguageBadge
import com.example.ui.theme.LocalCodeXColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectsScreen(
    projects: List<ProjectInfo>,
    activeProject: ProjectInfo?,
    onCreateProject: (String, ProjectTemplate?) -> Unit,
    onOpenProject: (ProjectInfo) -> Unit,
    onOpenSafFolder: () -> Unit,
    onImportZip: () -> Unit,
    onExportProjectZip: (ProjectInfo) -> Unit,
    onDeleteProject: (ProjectInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    val dateFmt = SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault())

    var showCreateDialog by remember { mutableStateOf(false) }
    var projectToDelete by remember { mutableStateOf<ProjectInfo?>(null) }
    var newName by remember { mutableStateOf("") }
    var useTemplate by remember { mutableStateOf(false) }
    var selectedTemplate by remember { mutableStateOf(ProjectTemplate.HTML_CSS_JS) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Proyectos",
                        color = colors.textPrimary,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "${projects.size} proyecto(s) disponibles",
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(
                    onClick = {
                        newName = ""
                        selectedTemplate = ProjectTemplate.HTML_CSS_JS
                        useTemplate = false
                        showCreateDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("projects_new_btn")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nuevo")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenSafFolder,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).testTag("projects_open_saf_btn")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir carpeta")
                }
                OutlinedButton(
                    onClick = onImportZip,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).testTag("projects_import_zip_btn")
                ) {
                    Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Importar ZIP")
                }
            }

            HorizontalDivider(color = colors.border, thickness = 1.dp)

            if (projects.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Aún no tienes proyectos. Crea uno desde una plantilla o importa un ZIP.",
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(projects, key = { it.id }) { project ->
                        val isActive = project.id == activeProject?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.panel)
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) colors.accent else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onOpenProject(project) }
                                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
                                .testTag("project_card_${project.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (project.isSafTreeUri) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                                contentDescription = null,
                                tint = if (isActive) colors.accent else colors.textSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = project.name,
                                        color = colors.textPrimary,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isActive) {
                                        Text(
                                            text = "ACTIVO",
                                            color = colors.accent,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (project.isSafTreeUri) {
                                        Text(
                                            text = "SAF",
                                            color = colors.info,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${project.primaryLanguageName} · ${project.fileCount} archivo(s)\n${dateFmt.format(Date(project.lastModified))}",
                                    color = colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Box {
                                var menuOpen by remember { mutableStateOf(false) }
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.testTag("project_menu_${project.name}")
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Opciones de ${project.name}", tint = colors.textSecondary)
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Exportar ZIP") },
                                        leadingIcon = { Icon(Icons.Filled.FileDownload, contentDescription = null) },
                                        onClick = { menuOpen = false; onExportProjectZip(project) },
                                        modifier = Modifier.testTag("export_zip_${project.name}")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (project.isSafTreeUri) "Desvincular" else "Eliminar", color = colors.error) },
                                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.error) },
                                        onClick = { menuOpen = false; projectToDelete = project },
                                        modifier = Modifier.testTag("delete_project_${project.name}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Nuevo Proyecto") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Nombre del proyecto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_project_name_input")
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Usar plantilla", style = MaterialTheme.typography.labelLarge)
                            Text(
                                if (useTemplate) selectedTemplate.subtitle else "Se creará un proyecto vacío",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                        Switch(
                            checked = useTemplate,
                            onCheckedChange = { useTemplate = it },
                            modifier = Modifier.testTag("use_template_switch")
                        )
                    }
                    if (useTemplate) {
                        ProjectTemplate.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { template ->
                                    val selected = selectedTemplate == template
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                if (selected) 2.dp else 1.dp,
                                                if (selected) colors.accent else colors.border,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .selectable(selected = selected, onClick = { selectedTemplate = template })
                                            .padding(vertical = 8.dp, horizontal = 4.dp)
                                            .testTag("template_option_${template.name}"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        LanguageBadge(template.primaryLanguage)
                                        Text(
                                            text = when (template) {
                                                ProjectTemplate.HTML_CSS_JS -> "Web completa"
                                                else -> template.title.removePrefix("Proyecto ")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalName = newName.trim().ifBlank { if (useTemplate) "Proyecto_${selectedTemplate.primaryLanguage.badgeText}" else "Proyecto" }
                        onCreateProject(finalName, if (useTemplate) selectedTemplate else null)
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_project_btn")
                ) { Text("Crear y abrir") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancelar") }
            }
        )
    }

    projectToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectToDelete = null },
            title = { Text(if (target.isSafTreeUri) "Desvincular carpeta" else "Eliminar proyecto") },
            text = {
                Text(
                    if (target.isSafTreeUri) {
                        "Se quitará '${target.name}' de la lista de recientes sin borrar tus archivos del dispositivo."
                    } else {
                        "¿Eliminar '${target.name}' y todos sus archivos internos?"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(target)
                        projectToDelete = null
                    }
                ) { Text("Confirmar", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { projectToDelete = null }) { Text("Cancelar") }
            }
        )
    }
}
