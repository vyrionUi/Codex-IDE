package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.LanguageId
import com.example.model.PersistedTabRef
import com.example.model.ProjectInfo
import com.example.model.ProjectTemplate
import com.example.ui.components.CodeXLogo
import com.example.ui.components.LanguageBadge
import com.example.ui.theme.LocalCodeXColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    activeProject: ProjectInfo?,
    recentProjects: List<ProjectInfo>,
    recentFiles: List<PersistedTabRef>,
    onOpenEditor: () -> Unit,
    onOpenProjects: () -> Unit,
    onCreateFromTemplate: (ProjectTemplate) -> Unit,
    onOpenSafFolder: () -> Unit,
    onImportZip: () -> Unit,
    onSelectProject: (ProjectInfo) -> Unit,
    onSelectRecentFile: (PersistedTabRef) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenServers: () -> Unit = {}
) {
    val colors = LocalCodeXColors.current
    val dateFmt = androidx.compose.runtime.remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Acceso a la pestaña «Servidores» (hubs de Vyrion), arriba a la izquierda.
                    OutlinedButton(
                        onClick = onOpenServers,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0xFF48CAE4)),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                        modifier = Modifier.size(44.dp).testTag("home_servers_btn")
                    ) {
                        Icon(
                            Icons.Filled.Dns,
                            contentDescription = "Servidores",
                            tint = androidx.compose.ui.graphics.Color(0xFF48CAE4),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    CodeXLogo(size = 40.dp, accentColor = colors.accent, foregroundColor = colors.textPrimary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CodeX IDE",
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Entorno de desarrollo nativo para Android",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("home_settings_btn")
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Configuración", modifier = Modifier.size(18.dp))
                    }
                    OutlinedButton(
                        onClick = onOpenAbout,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("home_about_btn")
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = "Acerca de CodeX", modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Active project quick resume banner
            if (activeProject != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.panel)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PROYECTO ACTIVO",
                                color = colors.accent,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = activeProject.name,
                                color = colors.textPrimary,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${activeProject.fileCount} archivo(s) · ${activeProject.primaryLanguageName}",
                                color = colors.textSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = onOpenEditor,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("home_resume_editor_btn")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Abrir Editor")
                        }
                    }
                }
            }

            // Primary Workspace Actions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "INICIO RÁPIDO",
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionButton(
                            icon = Icons.Filled.Add,
                            title = "Nuevo proyecto",
                            subtitle = "Desde plantilla",
                            testTag = "home_new_project_btn",
                            onClick = onOpenProjects
                        )
                        QuickActionButton(
                            icon = Icons.Filled.FolderOpen,
                            title = "Abrir carpeta",
                            subtitle = "Almacenamiento SAF",
                            testTag = "home_open_folder_btn",
                            onClick = onOpenSafFolder
                        )
                        QuickActionButton(
                            icon = Icons.Filled.Archive,
                            title = "Importar ZIP",
                            subtitle = "Proyecto comprimido",
                            testTag = "home_import_zip_btn",
                            onClick = onImportZip
                        )
                        QuickActionButton(
                            icon = Icons.Filled.Code,
                            title = "Ir al editor",
                            subtitle = "Espacio de trabajo",
                            testTag = "home_goto_editor_btn",
                            onClick = onOpenEditor
                        )
                    }
                }
            }

            // Starter Templates
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "PLANTILLAS INICIALES",
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProjectTemplate.entries.forEach { template ->
                            Row(
                                modifier = Modifier
                                    .widthIn(min = 160.dp, max = 280.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.panel)
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .clickable { onCreateFromTemplate(template) }
                                    .padding(12.dp)
                                    .testTag("home_template_${template.name}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LanguageBadge(template.primaryLanguage)
                                Column {
                                    Text(
                                        text = template.title,
                                        color = colors.textPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = template.subtitle,
                                        color = colors.textSecondary,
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

            // Recent Projects
            if (recentProjects.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "PROYECTOS RECIENTES",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.labelMedium
                        )
                        recentProjects.take(5).forEach { project ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.panel)
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .clickable { onSelectProject(project) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = project.name,
                                        color = colors.textPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${project.primaryLanguageName} · ${project.fileCount} archivos · ${dateFmt.format(Date(project.lastModified))}",
                                        color = colors.textSecondary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (project.isSafTreeUri) {
                                    Text(
                                        text = "SAF",
                                        color = colors.accent,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recent Files
            if (recentFiles.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ARCHIVOS RECIENTES",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.labelMedium
                        )
                        recentFiles.take(5).forEach { ref ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.panel)
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .clickable { onSelectRecentFile(ref) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.History, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                LanguageBadge(LanguageId.fromFileName(ref.fileName))
                                Text(
                                    text = ref.fileName,
                                    color = colors.textPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Row(
        modifier = Modifier
            .widthIn(min = 155.dp, max = 220.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panelSecondary)
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = title, tint = colors.accent, modifier = Modifier.size(20.dp))
        Column {
            Text(
                text = title,
                color = colors.textPrimary,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1
            )
        }
    }
}
