package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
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

    var recentTab by rememberSaveable { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Cabecera: marca a la izquierda, accesos compactos a la derecha.
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CodeXLogo(size = 36.dp, accentColor = colors.accent, foregroundColor = colors.textPrimary)
                    Text(
                        text = "CodeX IDE",
                        color = colors.textPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    HeaderAction(Icons.Filled.Dns, "Servidores", "home_servers_btn", Color(0xFF48CAE4), onOpenServers)
                    HeaderAction(Icons.Filled.Settings, "Configuración", "home_settings_btn", colors.textSecondary, onOpenSettings)
                    HeaderAction(Icons.Filled.Info, "Acerca de CodeX", "home_about_btn", colors.textSecondary, onOpenAbout)
                }
            }

            // Proyecto activo: la acción principal de la pantalla.
            if (activeProject != null) {
                item {
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(colors.panel)
                            .background(colors.accent.copy(alpha = 0.10f))
                            .border(1.dp, colors.accent.copy(alpha = 0.40f), shape)
                            .padding(18.dp)
                    ) {
                        Text(
                            text = "Proyecto activo",
                            color = colors.accent,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = activeProject.name,
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeProject.fileCount} archivo(s) · ${activeProject.primaryLanguageName}",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onOpenEditor,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("home_resume_editor_btn")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Abrir editor")
                        }
                    }
                }
            }

            // Acciones rápidas: cuatro mosaicos del mismo ancho.
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionTile(Icons.Filled.Add, "Nuevo proyecto", "home_new_project_btn", onOpenProjects, Modifier.weight(1f))
                    QuickActionTile(Icons.Filled.FolderOpen, "Abrir carpeta", "home_open_folder_btn", onOpenSafFolder, Modifier.weight(1f))
                    QuickActionTile(Icons.Filled.Archive, "Importar ZIP", "home_import_zip_btn", onImportZip, Modifier.weight(1f))
                    QuickActionTile(Icons.Filled.Code, "Ir al editor", "home_goto_editor_btn", onOpenEditor, Modifier.weight(1f))
                }
            }

            // Recientes, con sub-pestañas como en Configuración.
            if (recentProjects.isNotEmpty() || recentFiles.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Recientes",
                                color = colors.textPrimary,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            RecentTab("Proyectos", recentTab == 0, "home_recent_projects_tab") { recentTab = 0 }
                            RecentTab("Archivos", recentTab == 1, "home_recent_files_tab") { recentTab = 1 }
                        }

                        val shape = RoundedCornerShape(14.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .clip(shape)
                                .background(colors.panel)
                                .border(1.dp, colors.border, shape)
                        ) {
                            if (recentTab == 0) {
                                if (recentProjects.isEmpty()) EmptyRecent("Abre o crea un proyecto y aparecerá aquí.")
                                recentProjects.take(5).forEachIndexed { index, project ->
                                    if (index > 0) HorizontalDivider(color = colors.border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectProject(project) }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (project.isSafTreeUri) {
                                            Text("SAF", color = colors.accent, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            } else {
                                if (recentFiles.isEmpty()) EmptyRecent("Los archivos que abras aparecerán aquí.")
                                recentFiles.take(5).forEachIndexed { index, ref ->
                                    if (index > 0) HorizontalDivider(color = colors.border)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectRecentFile(ref) }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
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

            // Plantillas en carrusel: ocupan una fila en vez de toda la pantalla.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Crear desde plantilla",
                        color = colors.textPrimary,
                        style = MaterialTheme.typography.titleMedium
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(ProjectTemplate.entries, key = { it.name }) { template ->
                            val shape = RoundedCornerShape(14.dp)
                            Column(
                                modifier = Modifier
                                    .width(156.dp)
                                    .clip(shape)
                                    .background(colors.panel)
                                    .border(1.dp, colors.border, shape)
                                    .clickable { onCreateFromTemplate(template) }
                                    .padding(14.dp)
                                    .testTag("home_template_${template.name}")
                            ) {
                                LanguageBadge(template.primaryLanguage)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = template.title,
                                    color = colors.textPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                    minLines = 2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = template.subtitle,
                                    color = colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    minLines = 2,
                                    maxLines = 2,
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
private fun HeaderAction(
    icon: ImageVector,
    description: String,
    testTag: String,
    tint: Color,
    onClick: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    title: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.panelSecondary)
            .border(1.dp, colors.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
        Text(
            text = title,
            color = colors.textPrimary,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2
        )
    }
}

@Composable
private fun RecentTab(label: String, selected: Boolean, testTag: String, onClick: () -> Unit) {
    val colors = LocalCodeXColors.current
    val background by animateColorAsState(
        if (selected) colors.accent.copy(alpha = 0.18f) else Color.Transparent,
        label = "recentTabBackground"
    )
    val tint by animateColorAsState(
        if (selected) colors.accent else colors.textSecondary,
        label = "recentTabTint"
    )
    Text(
        text = label,
        color = tint,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun EmptyRecent(message: String) {
    Text(
        text = message,
        color = LocalCodeXColors.current.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(14.dp)
    )
}
