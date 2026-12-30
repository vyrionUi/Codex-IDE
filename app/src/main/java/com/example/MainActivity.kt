package com.example

import androidx.compose.runtime.collectAsState
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.discord.DiscordSdkBootstrap
import com.example.model.IdeRoute
import com.example.ui.screens.ServersScreen
import com.example.model.ProjectInfo
import com.example.ui.components.CodeXLogo
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ConsoleScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WebPreviewScreen
import com.example.ui.theme.CodeXTheme
import com.example.ui.theme.LocalCodeXColors
import com.example.viewmodel.IdeViewModel

private data class NavItem(
    val route: IdeRoute,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

private val PrimaryNavItems = listOf(
    NavItem(IdeRoute.Home, "Inicio", Icons.Filled.Home, "nav_home"),
    NavItem(IdeRoute.Projects, "Proyectos", Icons.Filled.Folder, "nav_projects"),
    NavItem(IdeRoute.Editor, "Editor", Icons.Filled.Code, "nav_editor"),
    NavItem(IdeRoute.WebPreview, "Web", Icons.Filled.Preview, "nav_preview"),
    NavItem(IdeRoute.Console, "Consola", Icons.Filled.Terminal, "nav_console"),
    NavItem(IdeRoute.Settings, "Ajustes", Icons.Filled.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {
    private val ideViewModel: IdeViewModel by viewModels()

    /** «Abrir con» / «Compartir» desde otras apps: abre el archivo recibido en el editor. */
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> intent.data
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            else -> null
        }
        if (uri != null) ideViewModel.openExternalFile(uri)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Solo en un arranque nuevo: al rotar la pantalla el mismo intent no debe reabrir el archivo.
        if (savedInstanceState == null) handleIncomingIntent(intent)
        DiscordSdkBootstrap.attachActivity(this)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val isExpandedWidth = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            CodeXIdeApp(isExpandedWidth = isExpandedWidth)
        }
    }
}

@Composable
fun CodeXIdeApp(
    isExpandedWidth: Boolean,
    viewModel: IdeViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val discordStatus by viewModel.discordStatus.collectAsStateWithLifecycle()
    val discordAccount by viewModel.discordAccountState.collectAsStateWithLifecycle()
    val claudeBridge by viewModel.claudeBridgeState.collectAsStateWithLifecycle()
    val publishState by viewModel.publishController.state.collectAsStateWithLifecycle()
    var showPublish by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    val vyrionState by viewModel.vyrionState.collectAsStateWithLifecycle()
    val vyrionConflict by viewModel.vyrionConflict.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingExportProject by remember { mutableStateOf<ProjectInfo?>(null) }

    fun navigateTopLevel(route: IdeRoute) {
        // Inicio es el destino inicial: se vuelve a él sacando lo que haya encima.
        // Con navigate + restoreState se restauraba Servidores/Acerca al instante.
        if (route == IdeRoute.Home) {
            navController.popBackStack(navController.graph.findStartDestination().id, inclusive = false)
            return
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Official Storage Access Framework Launchers (Zero broad permissions)
    val openSafTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.openSafDirectory(uri) {
                navigateTopLevel(IdeRoute.Editor)
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importZipProject(uri) {
                navigateTopLevel(IdeRoute.Editor)
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importFileIntoProject(uri)
        }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val project = pendingExportProject
        if (uri != null && project != null) {
            viewModel.exportProjectToZip(project, uri)
        }
        pendingExportProject = null
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.statusMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Otra app pidió abrir un archivo («Abrir con» / «Compartir»): mostrar el editor.
    LaunchedEffect(Unit) {
        viewModel.openEditorRequests.collect { navigateTopLevel(IdeRoute.Editor) }
    }

    CodeXTheme(themeMode = preferences.themeMode) {
        val colors = LocalCodeXColors.current
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background),
            containerColor = colors.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isExpandedWidth) {
                    NavigationBar(
                        containerColor = colors.panel,
                        contentColor = colors.textPrimary,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        PrimaryNavItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpandedWidth) {
                    NavigationRail(
                        containerColor = colors.panel,
                        contentColor = colors.textPrimary,
                        header = {
                            Box(modifier = Modifier.padding(vertical = 10.dp)) {
                                CodeXLogo(size = 28.dp, accentColor = colors.accent, foregroundColor = colors.textPrimary)
                            }
                        }
                    ) {
                        PrimaryNavItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                        NavigationRailItem(
                            selected = currentDestination?.hasRoute(IdeRoute.About::class) == true,
                            onClick = { navigateTopLevel(IdeRoute.About) },
                            icon = { Icon(Icons.Filled.Info, contentDescription = "Acerca de") },
                            label = { Text("Acerca") },
                            modifier = Modifier.testTag("nav_about")
                        )
                    }
                    VerticalDivider(color = colors.border, thickness = 1.dp, modifier = Modifier.fillMaxHeight())
                }

                val activeTab = uiState.openTabs.firstOrNull { it.id == uiState.activeTabId }
                if (showChat) {
                    com.example.ui.components.AiChatDialog(
                        fileName = activeTab?.fileName,
                        fileContent = activeTab?.content,
                        onClose = { showChat = false }
                    )
                }
                if (showPublish && activeTab != null) {
                    com.example.ui.components.PublishFileDialog(
                        fileName = activeTab.fileName,
                        path = activeTab.relativePath,
                        project = viewModel.publishController.publisher.currentProject(),
                        state = publishState,
                        onPublish = { viewModel.publishController.publishFile(activeTab.relativePath, activeTab.content, it) },
                        onOpenSettings = { showPublish = false; navigateTopLevel(IdeRoute.Settings) },
                        onClose = { showPublish = false }
                    )
                }
                val previewTab by viewModel.guiPreviewTab.collectAsState()
                previewTab?.let { tab ->
                    com.example.ui.components.GuiPreviewDialog(
                        source = tab.content,
                        onResult = { logs, error -> viewModel.onPreviewResult(tab, logs, error) },
                        onClose = { viewModel.guiPreviewTab.value = null }
                    )
                }

                NavHost(
                    navController = navController,
                    startDestination = IdeRoute.Home,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    composable<IdeRoute.Home> {
                        val syncedRecentProjects = remember(preferences.recentProjects, uiState.projects) {
                            val existingById = uiState.projects.associateBy { it.id }
                            val mapped = preferences.recentProjects.mapNotNull { existingById[it.id] }
                            mapped.ifEmpty { uiState.projects }
                        }
                        HomeScreen(
                            activeProject = uiState.activeProject,
                            recentProjects = syncedRecentProjects,
                            recentFiles = preferences.recentFilePaths,
                            onOpenEditor = { navigateTopLevel(IdeRoute.Editor) },
                            onOpenProjects = { navigateTopLevel(IdeRoute.Projects) },
                            onCreateFromTemplate = { template ->
                                val base = "Proyecto_${template.primaryLanguage.badgeText.replace(" ", "")}"
                                viewModel.createProject(base, template) {
                                    navigateTopLevel(IdeRoute.Editor)
                                }
                            },
                            onOpenSafFolder = { openSafTreeLauncher.launch(null) },
                            onImportZip = { importZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            onSelectProject = { project ->
                                viewModel.openProject(project)
                                navigateTopLevel(IdeRoute.Editor)
                            },
                            onSelectRecentFile = { ref ->
                                viewModel.openFileByPath(ref.filePathOrUri, ref.isSafUri, ref.fileName)
                                navigateTopLevel(IdeRoute.Editor)
                            },
                            onOpenSettings = { navigateTopLevel(IdeRoute.Settings) },
                            onOpenAbout = { navController.navigate(IdeRoute.About) { launchSingleTop = true } },
                            onOpenServers = { navController.navigate(IdeRoute.Servers) { launchSingleTop = true } }
                        )
                    }

                    composable<IdeRoute.Projects> {
                        ProjectsScreen(
                            projects = uiState.projects,
                            activeProject = uiState.activeProject,
                            onCreateProject = { name, template ->
                                viewModel.createProject(name, template) {
                                    navigateTopLevel(IdeRoute.Editor)
                                }
                            },
                            onOpenProject = { project ->
                                viewModel.openProject(project)
                                navigateTopLevel(IdeRoute.Editor)
                            },
                            onOpenSafFolder = { openSafTreeLauncher.launch(null) },
                            onImportZip = { importZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            onExportProjectZip = { project ->
                                pendingExportProject = project
                                exportZipLauncher.launch("${project.name}.zip")
                            },
                            onDeleteProject = { project -> viewModel.deleteProject(project) }
                        )
                    }

                    composable<IdeRoute.Editor> {
                        EditorScreen(
                            onOpenChat = { showChat = true },
                            onPublishFile = { viewModel.publishController.store.setMessage(null); showPublish = true },
                            onConsoleEntryClick = { viewModel.openError(it) },
                            uiState = uiState,
                            preferences = preferences,
                            isExpandedWidth = isExpandedWidth,
                            controller = viewModel.editorController,
                            onSelectTab = viewModel::selectTab,
                            onCloseTab = viewModel::closeTab,
                            onTextChanged = viewModel::onEditorTextChanged,
                            onCursorChanged = viewModel::onCursorPositionChanged,
                            onSave = viewModel::saveActiveTab,
                            onToggleExplorer = viewModel::toggleExplorerVisible,
                            onToggleInFileSearch = { viewModel.setInFileSearchVisible(!uiState.isInFileSearchVisible) },
                            onToggleConsole = { viewModel.setConsoleDrawerOpen(!uiState.isConsoleDrawerOpen) },
                            onJumpHandled = viewModel::clearPendingJump,
                            onSelectFile = viewModel::openFile,
                            onSelectRecentFile = { ref ->
                                viewModel.openFileByPath(ref.filePathOrUri, ref.isSafUri, ref.fileName)
                            },
                            onCreateFile = viewModel::createFileInProject,
                            onCreateFolder = viewModel::createFolderInProject,
                            onRenameNode = viewModel::renameNode,
                            onDeleteNode = viewModel::deleteNode,
                            onCopyNode = { node -> viewModel.setClipboard(node, isCut = false) },
                            onCutNode = { node -> viewModel.setClipboard(node, isCut = true) },
                            onPasteInto = viewModel::pasteInto,
                            onRefreshExplorer = viewModel::refreshProjectsAndTree,
                            onOpenSafFolder = { openSafTreeLauncher.launch(null) },
                            onImportFile = { importFileLauncher.launch(arrayOf("*/*")) },
                            onExportZip = {
                                uiState.activeProject?.let { proj ->
                                    pendingExportProject = proj
                                    exportZipLauncher.launch("${proj.name}.zip")
                                }
                            },
                            onFormatCode = viewModel::formatActiveFile,
                            onRunOrValidate = {
                                viewModel.runOrValidateActiveFile {
                                    navigateTopLevel(IdeRoute.WebPreview)
                                }
                            },
                            onClearConsole = viewModel::clearConsole,
                            onSearchProject = viewModel::searchProject,
                            onReplaceInProject = viewModel::replaceInProject,
                            onAdjustFontSize = viewModel::setFontSize,
                            onSetTabWidth = viewModel::setTabWidth,
                            onToggleWordWrap = { viewModel.setWordWrap(!preferences.wordWrap) },
                            onToggleLineNumbers = { viewModel.setShowLineNumbers(!preferences.showLineNumbers) },
                            onOpenProjects = { navigateTopLevel(IdeRoute.Projects) },
                            discordStatus = discordStatus,
                            discordAccount = discordAccount
                        )
                    }

                    composable<IdeRoute.WebPreview> {
                        WebPreviewScreen(
                            activeProject = uiState.activeProject,
                            fileTree = uiState.fileTree,
                            openTabs = uiState.openTabs,
                            entryRelativePath = uiState.webPreviewEntryRelativePath,
                            reloadNonce = uiState.webPreviewReloadNonce,
                            onSelectEntryHtml = viewModel::setWebPreviewEntry,
                            onReload = viewModel::triggerWebPreviewReload,
                            onBackToEditor = { navigateTopLevel(IdeRoute.Editor) },
                            onConsoleLog = viewModel::logConsole
                        )
                    }

                    composable<IdeRoute.Console> {
                        ConsoleScreen(
                            onEntryClick = { if (viewModel.openError(it)) navigateTopLevel(IdeRoute.Editor) },
                            entries = uiState.consoleEntries,
                            activeTab = uiState.activeTab,
                            onRunOrValidate = {
                                viewModel.runOrValidateActiveFile {
                                    navigateTopLevel(IdeRoute.WebPreview)
                                }
                            },
                            onClear = viewModel::clearConsole
                        )
                    }

                    composable<IdeRoute.Settings> {
                        SettingsScreen(
                            preferences = preferences,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetEditorTheme = viewModel::setEditorTheme,
                            onSetFontSize = viewModel::setFontSize,
                            onSetFontFamily = viewModel::setFontFamily,
                            onSetLineSpacing = viewModel::setLineSpacing,
                            onSetTabWidth = viewModel::setTabWidth,
                            onSetWordWrap = viewModel::setWordWrap,
                            onSetShowLineNumbers = viewModel::setShowLineNumbers,
                            onSetHighlightCurrentLine = viewModel::setHighlightCurrentLine,
                            onSetIndentGuides = viewModel::setIndentGuidesEnabled,
                            onSetAutoSave = viewModel::setAutoSaveEnabled,
                            onSetCodingKeyboardBar = viewModel::setShowCodingKeyboardBar,
                            onSetHighlightColorHex = viewModel::setHighlightColorHex,
                            discordStatus = discordStatus,
                            discordAccount = discordAccount,
                            onDiscordSignIn = viewModel::signInDiscord,
                            onDiscordSignOut = viewModel::signOutDiscord,
                            onSetDiscordEnabled = viewModel::setDiscordPresenceEnabled,
                            onSetDiscordShowProject = viewModel::setDiscordShowProjectName,
                            onSetDiscordShowLanguage = viewModel::setDiscordShowLanguage,
                            onSetDiscordShowFileName = viewModel::setDiscordShowFileName,
                            vyrionState = vyrionState,
                            onVyrionConnect = viewModel::connectVyrion,
                            onVyrionDisconnect = viewModel::disconnectVyrion,
                            onVyrionAutoPush = viewModel::setVyrionAutoPush,
                            onVyrionOpenHubs = {
                                viewModel.openVyrionHubs { navigateTopLevel(IdeRoute.Editor) }
                            },
                            claudeBridge = claudeBridge,
                            onSetClaudeBridgeEnabled = viewModel::setClaudeBridgeEnabled,
                            onSetClaudeBridgeAllowWrites = viewModel::setClaudeBridgeAllowWrites,
                            publish = publishState,
                            onPublishAction = viewModel.publishController::handle
                        )
                    }

                    composable<IdeRoute.Servers> {
                        ServersScreen(
                            state = vyrionState,
                            onBack = { navController.popBackStack() },
                            onOpenSettings = { navigateTopLevel(IdeRoute.Settings) },
                            onRefresh = viewModel::vyrionRefresh,
                            onOpenHub = { name ->
                                viewModel.openVyrionHub(name) { navigateTopLevel(IdeRoute.Editor) }
                            },
                            onCreate = viewModel::vyrionCreateHub,
                            onDelete = viewModel::vyrionDeleteHub,
                            onSetProtected = viewModel::vyrionSetProtected,
                            onElevate = viewModel::vyrionElevate,
                            onLeaveElevation = viewModel::vyrionLeaveElevation,
                            onReadFile = viewModel::readTextFile
                        )
                    }

                    composable<IdeRoute.About> {
                        AboutScreen()
                    }
                }
            }
        }

        vyrionConflict?.let { conflict ->
            AlertDialog(
                onDismissRequest = viewModel::dismissVyrionConflict,
                title = { Text("Conflicto en ${conflict.filename}") },
                text = {
                    Text(
                        "${conflict.message}\n\n" +
                            "• Cargar servidor: descarta tus cambios locales y muestra la versión del servidor.\n" +
                            "• Sobrescribir: publica tu versión y reemplaza la del servidor."
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::resolveVyrionConflictOverwrite) { Text("Sobrescribir") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = viewModel::resolveVyrionConflictLoadServer) { Text("Cargar servidor") }
                        TextButton(onClick = viewModel::dismissVyrionConflict) { Text("Cancelar") }
                    }
                }
            )
        }
    }
}
