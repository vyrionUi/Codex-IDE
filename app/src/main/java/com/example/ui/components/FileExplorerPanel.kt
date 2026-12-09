package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.sp
import com.example.model.ClipboardFileOp
import com.example.model.FileNode
import com.example.model.LanguageId
import com.example.model.PersistedTabRef
import com.example.model.ProjectInfo
import com.example.ui.theme.LocalCodeXColors

private enum class ExplorerDialogMode {
    CREATE_FILE, CREATE_FOLDER, RENAME, DELETE
}

@Composable
fun FileExplorerPanel(
    activeProject: ProjectInfo?,
    fileTree: List<FileNode>,
    recentFiles: List<PersistedTabRef>,
    activeFilePath: String?,
    clipboardOp: ClipboardFileOp?,
    onSelectFile: (FileNode) -> Unit,
    onSelectRecentFile: (PersistedTabRef) -> Unit,
    onCreateFile: (FileNode?, String) -> Unit,
    onCreateFolder: (FileNode?, String) -> Unit,
    onRenameNode: (FileNode, String) -> Unit,
    onDeleteNode: (FileNode) -> Unit,
    onCopyNode: (FileNode) -> Unit,
    onCutNode: (FileNode) -> Unit,
    onPasteInto: (FileNode?) -> Unit,
    onRefresh: () -> Unit,
    onOpenSafFolder: () -> Unit,
    onImportFile: () -> Unit,
    discordStatus: com.example.discord.DiscordPresenceStatus? = null,
    discordAccount: com.example.discord.DiscordAccountState = com.example.discord.DiscordAccountState.SignedOut,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    val expandedDirs = remember(activeProject?.id) { mutableStateMapOf<String, Boolean>() }
    var showRecent by remember { mutableStateOf(false) }

    var dialogMode by remember { mutableStateOf<ExplorerDialogMode?>(null) }
    var targetNode by remember { mutableStateOf<FileNode?>(null) }
    var inputText by remember { mutableStateOf("") }

    val flattenedNodes = remember(fileTree, expandedDirs.toMap()) {
        val list = mutableListOf<FileNode>()
        fun walk(nodes: List<FileNode>) {
            for (node in nodes) {
                list.add(node)
                if (node.isDirectory && (expandedDirs[node.pathOrUri] ?: (node.depth == 0))) {
                    walk(node.children)
                }
            }
        }
        walk(fileTree)
        list
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.panel)
            .testTag("file_explorer_panel")
    ) {
        // Explorer Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "EXPLORADOR",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = activeProject?.name ?: "Sin proyecto",
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (activeProject != null) {
                IconButton(
                    onClick = {
                        targetNode = null
                        inputText = ""
                        dialogMode = ExplorerDialogMode.CREATE_FILE
                    },
                    modifier = Modifier.size(34.dp).testTag("explorer_new_file_btn")
                ) {
                    Icon(Icons.Filled.NoteAdd, contentDescription = "Nuevo archivo", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        targetNode = null
                        inputText = ""
                        dialogMode = ExplorerDialogMode.CREATE_FOLDER
                    },
                    modifier = Modifier.size(34.dp).testTag("explorer_new_folder_btn")
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = "Nueva carpeta", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onImportFile,
                    modifier = Modifier.size(34.dp).testTag("explorer_import_file_btn")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = "Importar archivo", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(
                onClick = onOpenSafFolder,
                modifier = Modifier.size(34.dp).testTag("explorer_open_folder_btn")
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = "Abrir carpeta del dispositivo", tint = colors.accent, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.size(34.dp).testTag("explorer_refresh_btn")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Actualizar árbol", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }

        if (clipboardOp != null && activeProject != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panelSecondary)
                    .clickable { onPasteInto(null) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                Text(
                    text = "Pegar '${clipboardOp.node.name}' en raíz",
                    color = colors.accent,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        HorizontalDivider(color = colors.border, thickness = 1.dp)

        // File Tree
        if (activeProject == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Abre un proyecto o carpeta del dispositivo para explorar archivos.",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                items(flattenedNodes, key = { it.pathOrUri }) { node ->
                    val isExpanded = expandedDirs[node.pathOrUri] ?: (node.depth == 0)
                    ExplorerNodeRow(
                        node = node,
                        isExpanded = isExpanded,
                        isSelected = node.pathOrUri == activeFilePath,
                        hasClipboard = clipboardOp != null,
                        onClick = {
                            if (node.isDirectory) {
                                expandedDirs[node.pathOrUri] = !isExpanded
                            } else {
                                onSelectFile(node)
                            }
                        },
                        onNewFileHere = {
                            targetNode = node
                            inputText = ""
                            dialogMode = ExplorerDialogMode.CREATE_FILE
                        },
                        onNewFolderHere = {
                            targetNode = node
                            inputText = ""
                            dialogMode = ExplorerDialogMode.CREATE_FOLDER
                        },
                        onRename = {
                            targetNode = node
                            inputText = node.name
                            dialogMode = ExplorerDialogMode.RENAME
                        },
                        onCopy = { onCopyNode(node) },
                        onCut = { onCutNode(node) },
                        onPasteHere = { onPasteInto(node) },
                        onDelete = {
                            targetNode = node
                            dialogMode = ExplorerDialogMode.DELETE
                        }
                    )
                }

                if (flattenedNodes.isEmpty()) {
                    item {
                        Text(
                            text = "Carpeta vacía. Usa + para crear un archivo.",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }

        // Perfil de Discord (solo icono, usuario y estado)
        if (discordStatus != null) {
            HorizontalDivider(color = colors.border, thickness = 1.dp)
            DiscordProfileRow(status = discordStatus, profile = discordAccount.toDiscordProfile())
        }

        // Recent Files Collapsible Section
        if (recentFiles.isNotEmpty()) {
            HorizontalDivider(color = colors.border, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showRecent = !showRecent }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (showRecent) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Icon(Icons.Filled.History, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(15.dp))
                Text(
                    text = "ARCHIVOS RECIENTES (${recentFiles.size})",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            if (showRecent) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    recentFiles.take(5).forEach { ref ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectRecentFile(ref) }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LanguageBadge(LanguageId.fromFileName(ref.fileName))
                            Text(
                                text = ref.fileName,
                                color = colors.textPrimary,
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

    // Dialogs for file/folder operations
    when (dialogMode) {
        ExplorerDialogMode.CREATE_FILE -> {
            AlertDialog(
                onDismissRequest = { dialogMode = null },
                title = { Text("Nuevo archivo") },
                text = {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        label = { Text("Nombre (ej. app.js, Main.kt)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dialog_file_name_input")
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onCreateFile(targetNode, inputText.trim())
                                dialogMode = null
                            }
                        },
                        modifier = Modifier.testTag("dialog_confirm_btn")
                    ) { Text("Crear") }
                },
                dismissButton = {
                    TextButton(onClick = { dialogMode = null }) { Text("Cancelar") }
                }
            )
        }
        ExplorerDialogMode.CREATE_FOLDER -> {
            AlertDialog(
                onDismissRequest = { dialogMode = null },
                title = { Text("Nueva carpeta") },
                text = {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        label = { Text("Nombre de la carpeta") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dialog_folder_name_input")
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onCreateFolder(targetNode, inputText.trim())
                                dialogMode = null
                            }
                        },
                        modifier = Modifier.testTag("dialog_confirm_btn")
                    ) { Text("Crear") }
                },
                dismissButton = {
                    TextButton(onClick = { dialogMode = null }) { Text("Cancelar") }
                }
            )
        }
        ExplorerDialogMode.RENAME -> {
            val node = targetNode
            if (node != null) {
                AlertDialog(
                    onDismissRequest = { dialogMode = null },
                    title = { Text("Renombrar ${node.name}") },
                    text = {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            label = { Text("Nuevo nombre") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("dialog_rename_input")
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    onRenameNode(node, inputText.trim())
                                    dialogMode = null
                                }
                            },
                            modifier = Modifier.testTag("dialog_confirm_btn")
                        ) { Text("Renombrar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { dialogMode = null }) { Text("Cancelar") }
                    }
                )
            }
        }
        ExplorerDialogMode.DELETE -> {
            val node = targetNode
            if (node != null) {
                AlertDialog(
                    onDismissRequest = { dialogMode = null },
                    title = { Text("Eliminar ${node.name}") },
                    text = {
                        Text(
                            if (node.isDirectory) "Se eliminará la carpeta y todo su contenido de forma permanente."
                            else "¿Deseas eliminar '${node.name}'?"
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                onDeleteNode(node)
                                dialogMode = null
                            },
                            modifier = Modifier.testTag("dialog_confirm_btn")
                        ) { Text("Eliminar", color = colors.error) }
                    },
                    dismissButton = {
                        TextButton(onClick = { dialogMode = null }) { Text("Cancelar") }
                    }
                )
            }
        }
        null -> Unit
    }
}

@Composable
private fun ExplorerNodeRow(
    node: FileNode,
    isExpanded: Boolean,
    isSelected: Boolean,
    hasClipboard: Boolean,
    onClick: () -> Unit,
    onNewFileHere: () -> Unit,
    onNewFolderHere: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onPasteHere: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalCodeXColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isSelected) colors.accent.copy(alpha = 0.16f) else colors.panel)
            .clickable(onClick = onClick)
            .padding(start = (8 + node.depth * 14).dp, end = 4.dp, top = 5.dp, bottom = 5.dp)
            .testTag("explorer_node_${node.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (node.isDirectory) {
            Icon(
                imageVector = if (isExpanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Icon(
                imageVector = if (isExpanded) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                contentDescription = "Carpeta",
                tint = colors.accent,
                modifier = Modifier.size(17.dp)
            )
        } else {
            Spacer(modifier = Modifier.width(4.dp))
            LanguageBadge(language = node.language)
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = node.name,
            color = if (isSelected) colors.textPrimary else colors.textPrimary.copy(alpha = 0.92f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(28.dp).testTag("node_menu_${node.name}")
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Opciones de ${node.name}",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (node.isDirectory) {
                    DropdownMenuItem(
                        text = { Text("Nuevo archivo aquí") },
                        onClick = { menuOpen = false; onNewFileHere() }
                    )
                    DropdownMenuItem(
                        text = { Text("Nueva carpeta aquí") },
                        onClick = { menuOpen = false; onNewFolderHere() }
                    )
                    if (hasClipboard) {
                        DropdownMenuItem(
                            text = { Text("Pegar aquí") },
                            onClick = { menuOpen = false; onPasteHere() }
                        )
                    }
                }
                DropdownMenuItem(
                    text = { Text("Renombrar") },
                    onClick = { menuOpen = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Copiar") },
                    onClick = { menuOpen = false; onCopy() }
                )
                DropdownMenuItem(
                    text = { Text("Cortar / Mover") },
                    onClick = { menuOpen = false; onCut() }
                )
                DropdownMenuItem(
                    text = { Text("Eliminar", color = colors.error) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}
