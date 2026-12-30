package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.EditorTab
import com.example.model.FileNode
import com.example.model.IdePreferences
import com.example.model.PersistedTabRef
import com.example.model.SaveState
import com.example.services.CodeFormatter
import com.example.ui.components.CodeXLogo
import com.example.ui.components.CodingAccessoryBar
import com.example.ui.components.ConsolePanel
import com.example.ui.components.FileExplorerPanel
import com.example.ui.components.LanguageBadge
import com.example.ui.components.SoraEditorView
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalCodeXColors
import com.example.viewmodel.IdeUiState
import kotlinx.coroutines.launch

@Composable
fun EditorScreen(
    onConsoleEntryClick: (com.example.model.ConsoleEntry) -> Unit = {},
    onPublishFile: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    uiState: IdeUiState,
    preferences: IdePreferences,
    isExpandedWidth: Boolean,
    controller: com.example.editor.EditorController,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onTextChanged: (String, String) -> Unit,
    onCursorChanged: (String, Int, Int) -> Unit,
    onSave: () -> Unit,
    onToggleExplorer: () -> Unit,
    onToggleInFileSearch: () -> Unit,
    onToggleConsole: () -> Unit,
    onJumpHandled: () -> Unit,
    onSelectFile: (FileNode, Int?, Int) -> Unit,
    onSelectRecentFile: (PersistedTabRef) -> Unit,
    onCreateFile: (FileNode?, String) -> Unit,
    onCreateFolder: (FileNode?, String) -> Unit,
    onRenameNode: (FileNode, String) -> Unit,
    onDeleteNode: (FileNode) -> Unit,
    onCopyNode: (FileNode) -> Unit,
    onCutNode: (FileNode) -> Unit,
    onPasteInto: (FileNode?) -> Unit,
    onRefreshExplorer: () -> Unit,
    onOpenSafFolder: () -> Unit,
    onImportFile: () -> Unit,
    onExportZip: () -> Unit,
    onFormatCode: () -> Unit,
    onRunOrValidate: () -> Unit,
    onClearConsole: () -> Unit,
    onSearchProject: (String, Boolean) -> Unit,
    onReplaceInProject: (String, String, Boolean) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSetTabWidth: (Int) -> Unit,
    onToggleWordWrap: () -> Unit,
    onToggleLineNumbers: () -> Unit,
    onOpenProjects: () -> Unit,
    discordStatus: com.example.discord.DiscordPresenceStatus = com.example.discord.DiscordPresenceStatus.Disabled,
    discordAccount: com.example.discord.DiscordAccountState = com.example.discord.DiscordAccountState.SignedOut,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    BackHandler(
        enabled = drawerState.isOpen || uiState.isInFileSearchVisible || uiState.isConsoleDrawerOpen
    ) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            uiState.isInFileSearchVisible -> onToggleInFileSearch()
            uiState.isConsoleDrawerOpen -> onToggleConsole()
        }
    }

    var toolsMenuOpen by remember { mutableStateOf(false) }
    var showGoToLineDialog by remember { mutableStateOf(false) }
    var showProjectSearchDialog by remember { mutableStateOf(false) }
    var showQuickOpenDialog by remember { mutableStateOf(false) }
    var goToLineInput by remember { mutableStateOf("") }

    var inFileQuery by remember { mutableStateOf("") }
    var inFileReplace by remember { mutableStateOf("") }
    var inFileCaseSensitive by remember { mutableStateOf(false) }

    val activeTab = uiState.activeTab

    // Re-apply or clear in-file search when visibility or active tab changes
    LaunchedEffect(uiState.isInFileSearchVisible, activeTab?.id) {
        if (uiState.isInFileSearchVisible && activeTab != null && inFileQuery.isNotEmpty()) {
            controller.search(inFileQuery, inFileCaseSensitive)
        } else if (!uiState.isInFileSearchVisible) {
            controller.stopSearch()
        }
    }

    // Close drawer automatically on tablet wide switch
    LaunchedEffect(isExpandedWidth) {
        if (isExpandedWidth && drawerState.isOpen) drawerState.close()
    }

    val explorerContent: @Composable () -> Unit = {
        FileExplorerPanel(
            activeProject = uiState.activeProject,
            fileTree = uiState.fileTree,
            recentFiles = preferences.recentFilePaths,
            activeFilePath = activeTab?.filePathOrUri,
            clipboardOp = uiState.clipboardFileOp,
            onSelectFile = { node ->
                onSelectFile(node, null, 1)
                if (!isExpandedWidth) scope.launch { drawerState.close() }
            },
            onSelectRecentFile = { ref ->
                onSelectRecentFile(ref)
                if (!isExpandedWidth) scope.launch { drawerState.close() }
            },
            onCreateFile = onCreateFile,
            onCreateFolder = onCreateFolder,
            onRenameNode = onRenameNode,
            onDeleteNode = onDeleteNode,
            onCopyNode = onCopyNode,
            onCutNode = onCutNode,
            onPasteInto = onPasteInto,
            onRefresh = onRefreshExplorer,
            onOpenSafFolder = onOpenSafFolder,
            onImportFile = onImportFile,
            discordStatus = discordStatus,
            discordAccount = discordAccount
        )
    }

    val mainWorkspace: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .imePadding()
                .testTag("editor_screen")
        ) {
            // A. TOP BAR
            EditorTopBar(
                projectName = uiState.activeProject?.name ?: "CodeX IDE",
                saveState = uiState.saveState,
                hasActiveTab = activeTab != null,
                onToggleExplorer = {
                    if (isExpandedWidth) onToggleExplorer()
                    else scope.launch {
                        if (drawerState.isOpen) drawerState.close() else drawerState.open()
                    }
                },
                onSave = onSave,
                onUndo = { controller.undo() },
                onRedo = { controller.redo() },
                onToggleSearch = onToggleInFileSearch,
                onRun = onRunOrValidate,
                toolsMenuOpen = toolsMenuOpen,
                onOpenToolsMenu = { toolsMenuOpen = true },
                onDismissToolsMenu = { toolsMenuOpen = false },
                toolsMenuContent = {
                    DropdownMenuItem(
                        text = { Text("Chat con IA...") },
                        onClick = { toolsMenuOpen = false; onOpenChat() }
                    )
                    DropdownMenuItem(
                        text = { Text("Publicar en GitHub / Pastefy...") },
                        onClick = { toolsMenuOpen = false; onPublishFile() }
                    )
                    DropdownMenuItem(
                        text = { Text("Buscar archivo rápido...") },
                        onClick = { toolsMenuOpen = false; showQuickOpenDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Buscar / Reemplazar en proyecto...") },
                        onClick = { toolsMenuOpen = false; showProjectSearchDialog = true }
                    )
                    if (activeTab != null) {
                        DropdownMenuItem(
                            text = { Text("Ir a línea...") },
                            onClick = { toolsMenuOpen = false; goToLineInput = ""; showGoToLineDialog = true }
                        )
                        if (CodeFormatter.canFormat(activeTab.language)) {
                            DropdownMenuItem(
                                text = { Text("Formatear código") },
                                onClick = { toolsMenuOpen = false; onFormatCode() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Duplicar línea") },
                            onClick = { toolsMenuOpen = false; controller.duplicateCurrentLine() }
                        )
                        DropdownMenuItem(
                            text = { Text("Comentar / Descomentar línea") },
                            onClick = { toolsMenuOpen = false; controller.toggleCommentLine(activeTab.language) }
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar línea") },
                            onClick = { toolsMenuOpen = false; controller.deleteCurrentLine() }
                        )
                        DropdownMenuItem(
                            text = { Text("Seleccionar todo") },
                            onClick = { toolsMenuOpen = false; controller.selectAll() }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Fuente + (actual: ${preferences.fontSizeSp.toInt()}sp)") },
                        onClick = { toolsMenuOpen = false; onAdjustFontSize(preferences.fontSizeSp + 1f) }
                    )
                    DropdownMenuItem(
                        text = { Text("Fuente -") },
                        onClick = { toolsMenuOpen = false; onAdjustFontSize(preferences.fontSizeSp - 1f) }
                    )
                    DropdownMenuItem(
                        text = { Text("Tabulación: ${if (preferences.tabWidth == 4) "Cambiar a 2" else "Cambiar a 4"}") },
                        onClick = { toolsMenuOpen = false; onSetTabWidth(if (preferences.tabWidth == 4) 2 else 4) }
                    )
                    DropdownMenuItem(
                        text = { Text(if (preferences.wordWrap) "Desactivar ajuste de líneas" else "Activar ajuste de líneas") },
                        onClick = { toolsMenuOpen = false; onToggleWordWrap() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (preferences.showLineNumbers) "Ocultar números de línea" else "Mostrar números de línea") },
                        onClick = { toolsMenuOpen = false; onToggleLineNumbers() }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(if (uiState.isConsoleDrawerOpen) "Ocultar consola" else "Abrir consola") },
                        onClick = { toolsMenuOpen = false; onToggleConsole() }
                    )
                    if (uiState.activeProject != null) {
                        DropdownMenuItem(
                            text = { Text("Exportar proyecto a ZIP") },
                            onClick = { toolsMenuOpen = false; onExportZip() }
                        )
                    }
                }
            )

            HorizontalDivider(color = colors.border, thickness = 1.dp)

            // BODY: Side Explorer (tablet) + Central Editor + Console
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isExpandedWidth && uiState.isExplorerVisible) {
                    Box(modifier = Modifier.width(260.dp).fillMaxHeight()) {
                        explorerContent()
                    }
                    VerticalDivider(color = colors.border, thickness = 1.dp)
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // D. TAB BAR
                    if (uiState.openTabs.isNotEmpty()) {
                        EditorTabStrip(
                            tabs = uiState.openTabs,
                            activeTabId = uiState.activeTabId,
                            onSelectTab = onSelectTab,
                            onCloseTab = onCloseTab
                        )
                        HorizontalDivider(color = colors.border, thickness = 1.dp)
                    }

                    // IN-FILE SEARCH & REPLACE BAR
                    AnimatedVisibility(visible = uiState.isInFileSearchVisible && activeTab != null) {
                        InFileSearchBar(
                            query = inFileQuery,
                            replaceText = inFileReplace,
                            caseSensitive = inFileCaseSensitive,
                            onQueryChange = {
                                inFileQuery = it
                                controller.search(it, inFileCaseSensitive)
                            },
                            onReplaceChange = { inFileReplace = it },
                            onToggleCase = {
                                inFileCaseSensitive = !inFileCaseSensitive
                                controller.search(inFileQuery, inFileCaseSensitive)
                            },
                            onPrev = { controller.gotoPreviousMatch() },
                            onNext = { controller.gotoNextMatch() },
                            onReplaceOne = { controller.replaceCurrentMatch(inFileReplace) },
                            onReplaceAll = { controller.replaceAllMatches(inFileReplace) },
                            onClose = onToggleInFileSearch
                        )
                    }

                    // C. CENTRAL SORA EDITOR
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (activeTab == null) {
                            EmptyEditorPlaceholder(
                                hasProject = uiState.activeProject != null,
                                onOpenExplorer = {
                                    if (isExpandedWidth) onToggleExplorer()
                                    else scope.launch { drawerState.open() }
                                },
                                onOpenProjects = onOpenProjects
                            )
                        } else {
                            SoraEditorView(
                                tab = activeTab,
                                preferences = preferences,
                                controller = controller,
                                pendingJumpLine = uiState.pendingJumpLine,
                                pendingJumpColumn = uiState.pendingJumpColumn,
                                onJumpHandled = onJumpHandled,
                                onTextChanged = onTextChanged,
                                onCursorChanged = onCursorChanged,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Dockable Bottom Console Panel
                    AnimatedVisibility(visible = uiState.isConsoleDrawerOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                        ) {
                            HorizontalDivider(color = colors.border, thickness = 1.dp)
                            ConsolePanel(
                                entries = uiState.consoleEntries,
                                activeTab = activeTab,
                                onRunOrValidate = onRunOrValidate,
                                onClear = onClearConsole,
                                onClose = onToggleConsole,
                                onEntryClick = onConsoleEntryClick
                            )
                        }
                    }

                    // Compact Status Strip
                    if (activeTab != null) {
                        HorizontalDivider(color = colors.border, thickness = 1.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.panel)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Ln ${activeTab.cursorLine + 1}, Col ${activeTab.cursorColumn + 1}",
                                    color = colors.textSecondary,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clickable { goToLineInput = ""; showGoToLineDialog = true }
                                        .testTag("status_cursor_pos")
                                )
                                Text(
                                    text = activeTab.language.displayName,
                                    color = colors.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (activeTab.isLargeFile) {
                                    Text(
                                        text = "Archivo grande",
                                        color = colors.warning,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Espacios: ${preferences.tabWidth}",
                                    color = colors.textSecondary,
                                    fontSize = 11.sp
                                )
                                Row(
                                    modifier = Modifier
                                        .clickable(onClick = onToggleConsole)
                                        .testTag("status_console_toggle"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Terminal, contentDescription = "Consola", tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                                    Text("Consola", color = colors.textSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    // Programmer Keyboard Accessory Bar
                    if (activeTab != null && preferences.showCodingKeyboardBar) {
                        CodingAccessoryBar(
                            controller = controller,
                            tabWidth = preferences.tabWidth
                        )
                    }
                }
            }
        }
    }

    if (isExpandedWidth) {
        Box(modifier = modifier.fillMaxSize()) {
            mainWorkspace()
        }
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier.width(290.dp),
                    drawerContainerColor = colors.panel
                ) {
                    explorerContent()
                }
            },
            modifier = modifier
        ) {
            mainWorkspace()
        }
    }

    // Dialog: Go To Line
    if (showGoToLineDialog && activeTab != null) {
        AlertDialog(
            onDismissRequest = { showGoToLineDialog = false },
            title = { Text("Ir a línea") },
            text = {
                OutlinedTextField(
                    value = goToLineInput,
                    onValueChange = { goToLineInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Número de línea (1..N)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("goto_line_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val lineNum = goToLineInput.toIntOrNull()
                        if (lineNum != null && lineNum >= 1) {
                            controller.goToLine(lineNum)
                        }
                        showGoToLineDialog = false
                    },
                    modifier = Modifier.testTag("goto_line_confirm_btn")
                ) { Text("Ir") }
            },
            dismissButton = {
                TextButton(onClick = { showGoToLineDialog = false }) { Text("Cancelar") }
            }
        )
    }

    // Dialog: Quick Find Files in Project
    if (showQuickOpenDialog) {
        QuickOpenFileDialog(
            fileTree = uiState.fileTree,
            onSelectFile = { node ->
                showQuickOpenDialog = false
                onSelectFile(node, null, 1)
            },
            onDismiss = { showQuickOpenDialog = false }
        )
    }

    // Dialog: Search & Replace Across Project
    if (showProjectSearchDialog) {
        ProjectSearchReplaceDialog(
            uiState = uiState,
            onSearch = onSearchProject,
            onReplaceAll = onReplaceInProject,
            onJumpToMatch = { match ->
                showProjectSearchDialog = false
                onSelectFile(
                    FileNode(
                        name = match.fileName,
                        pathOrUri = match.filePathOrUri,
                        parentPathOrUri = "",
                        isDirectory = false,
                        isSafUri = match.isSafUri,
                        sizeBytes = 0L,
                        lastModified = 0L
                    ),
                    match.lineNumber,
                    match.column
                )
            },
            onDismiss = { showProjectSearchDialog = false }
        )
    }
}

@Composable
private fun EditorTopBar(
    projectName: String,
    saveState: SaveState,
    hasActiveTab: Boolean,
    onToggleExplorer: () -> Unit,
    onSave: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleSearch: () -> Unit,
    onRun: () -> Unit,
    toolsMenuOpen: Boolean,
    onOpenToolsMenu: () -> Unit,
    onDismissToolsMenu: () -> Unit,
    toolsMenuContent: @Composable () -> Unit
) {
    val colors = LocalCodeXColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.panel)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggleExplorer, modifier = Modifier.testTag("topbar_explorer_btn")) {
            Icon(Icons.Filled.Menu, contentDescription = "Alternar explorador", tint = colors.textPrimary)
        }
        CodeXLogo(size = 24.dp, accentColor = colors.accent, foregroundColor = colors.textPrimary)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = projectName,
                color = colors.textPrimary,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val (statusColor, statusLabel) = when (saveState) {
                    SaveState.SAVED -> colors.success to "Guardado"
                    SaveState.UNSAVED -> colors.warning to "Sin guardar"
                    SaveState.SAVING -> colors.info to "Guardando..."
                    SaveState.ERROR -> colors.error to "Error"
                }
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = statusLabel,
                    color = statusColor,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.testTag("topbar_save_status")
                )
            }
        }

        if (hasActiveTab) {
            IconButton(onClick = onUndo, modifier = Modifier.size(38.dp).testTag("topbar_undo_btn")) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Deshacer", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onRedo, modifier = Modifier.size(38.dp).testTag("topbar_redo_btn")) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Rehacer", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onSave, modifier = Modifier.size(38.dp).testTag("topbar_save_btn")) {
                Icon(
                    Icons.Filled.Save,
                    contentDescription = "Guardar archivo",
                    tint = if (saveState == SaveState.UNSAVED) colors.warning else colors.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onToggleSearch, modifier = Modifier.size(38.dp).testTag("topbar_search_btn")) {
                Icon(Icons.Filled.Search, contentDescription = "Buscar en archivo", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onRun, modifier = Modifier.size(38.dp).testTag("topbar_run_btn")) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Ejecutar o validar", tint = colors.success, modifier = Modifier.size(22.dp))
            }
        }

        Box {
            IconButton(onClick = onOpenToolsMenu, modifier = Modifier.size(38.dp).testTag("topbar_options_btn")) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Menú de opciones y herramientas", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = toolsMenuOpen, onDismissRequest = onDismissToolsMenu) {
                toolsMenuContent()
            }
        }
    }
}

@Composable
private fun EditorTabStrip(
    tabs: List<EditorTab>,
    activeTabId: String?,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit
) {
    val colors = LocalCodeXColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { tab ->
            val selected = tab.id == activeTabId
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) colors.panelSecondary else colors.panel)
                    .border(
                        width = 1.dp,
                        color = if (selected) colors.accent.copy(alpha = 0.7f) else colors.border.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelectTab(tab.id) }
                    .padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("editor_tab_${tab.fileName}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LanguageBadge(tab.language)
                Text(
                    text = tab.fileName,
                    color = if (selected) colors.textPrimary else colors.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
                if (tab.isDirty) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.warning)
                            .testTag("tab_dirty_${tab.fileName}")
                    )
                }
                IconButton(
                    onClick = { onCloseTab(tab.id) },
                    modifier = Modifier.size(22.dp).testTag("close_tab_${tab.fileName}")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar ${tab.fileName}", tint = colors.textSecondary, modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}

@Composable
private fun InFileSearchBar(
    query: String,
    replaceText: String,
    caseSensitive: Boolean,
    onQueryChange: (String) -> Unit,
    onReplaceChange: (String) -> Unit,
    onToggleCase: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.panelSecondary)
            .padding(8.dp)
            .testTag("in_file_search_bar"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Buscar...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("in_file_search_input")
            )
            TextButton(onClick = onToggleCase, modifier = Modifier.testTag("in_file_case_btn")) {
                Text("Aa", color = if (caseSensitive) colors.accent else colors.textSecondary, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onPrev, modifier = Modifier.size(34.dp).testTag("in_file_prev_btn")) {
                Icon(Icons.Filled.ArrowUpward, contentDescription = "Anterior", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onNext, modifier = Modifier.size(34.dp).testTag("in_file_next_btn")) {
                Icon(Icons.Filled.ArrowDownward, contentDescription = "Siguiente", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(34.dp).testTag("in_file_close_btn")) {
                Icon(Icons.Filled.Close, contentDescription = "Cerrar búsqueda", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = replaceText,
                onValueChange = onReplaceChange,
                placeholder = { Text("Reemplazar con...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("in_file_replace_input")
            )
            TextButton(onClick = onReplaceOne, modifier = Modifier.testTag("in_file_replace_one_btn")) {
                Text("Reemp.", fontSize = 12.sp)
            }
            TextButton(onClick = onReplaceAll, modifier = Modifier.testTag("in_file_replace_all_btn")) {
                Text("Todos", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun EmptyEditorPlaceholder(
    hasProject: Boolean,
    onOpenExplorer: () -> Unit,
    onOpenProjects: () -> Unit
) {
    val colors = LocalCodeXColors.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CodeXLogo(size = 56.dp, accentColor = colors.accent.copy(alpha = 0.85f), foregroundColor = colors.textPrimary)
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (hasProject) "Selecciona un archivo para editar" else "Sin proyecto abierto",
            color = colors.textPrimary,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (hasProject) "Abre el explorador lateral para seleccionar o crear archivos." else "Abre o crea un proyecto desde el Explorador de Proyectos.",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hasProject) {
                Button(onClick = onOpenExplorer) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir explorador")
                }
            } else {
                Button(onClick = onOpenProjects) { Text("Ir a Proyectos") }
            }
        }
    }
}

@Composable
private fun QuickOpenFileDialog(
    fileTree: List<FileNode>,
    onSelectFile: (FileNode) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalCodeXColors.current
    var query by remember { mutableStateOf("") }
    val allFiles = remember(fileTree) {
        val list = mutableListOf<FileNode>()
        fun walk(nodes: List<FileNode>) {
            for (n in nodes) {
                if (n.isDirectory) walk(n.children) else list.add(n)
            }
        }
        walk(fileTree)
        list
    }
    val filtered = remember(allFiles, query) {
        if (query.isBlank()) allFiles
        else allFiles.filter { it.name.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buscar archivos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Nombre de archivo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items(filtered, key = { it.pathOrUri }) { node ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectFile(node) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LanguageBadge(node.language)
                            Text(node.name, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}

@Composable
private fun ProjectSearchReplaceDialog(
    uiState: IdeUiState,
    onSearch: (String, Boolean) -> Unit,
    onReplaceAll: (String, String, Boolean) -> Unit,
    onJumpToMatch: (com.example.model.SearchMatch) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalCodeXColors.current
    var query by remember { mutableStateOf(uiState.projectSearchQuery) }
    var replace by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buscar y reemplazar en proyecto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Texto a buscar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("project_search_input")
                )
                OutlinedTextField(
                    value = replace,
                    onValueChange = { replace = it },
                    label = { Text("Reemplazar por") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("project_replace_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = caseSensitive, onCheckedChange = { caseSensitive = it })
                    Text("Distinguir mayúsculas", style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = { onSearch(query, caseSensitive) },
                        modifier = Modifier.testTag("project_search_btn")
                    ) { Text("Buscar") }
                }
                if (replace.isNotEmpty() && query.isNotEmpty()) {
                    TextButton(
                        onClick = { onReplaceAll(query, replace, caseSensitive) },
                        modifier = Modifier.testTag("project_replace_all_btn")
                    ) {
                        Text("Reemplazar todo en proyecto", color = colors.warning)
                    }
                }
                HorizontalDivider(color = colors.border)
                LazyColumn(modifier = Modifier.height(200.dp)) {
                    items(uiState.projectSearchMatches) { match ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToMatch(match) }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = "${match.fileName}:${match.lineNumber}",
                                color = colors.accent,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = match.linePreview,
                                color = colors.textSecondary,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}
