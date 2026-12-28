package com.example.viewmodel

import com.example.editor.LuauChecker
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.discord.DiscordAccountManager
import com.example.discord.DiscordAccountState
import com.example.discord.DiscordPresenceFactory
import com.example.discord.DiscordPresenceManager
import com.example.discord.DiscordPresenceStatus
import com.example.discord.EditorSnapshot
import com.example.discord.discordSettings
import com.example.editor.EditorController
import com.example.files.FileStorageService
import com.example.model.AppThemeMode
import com.example.model.ClipboardFileOp
import com.example.model.ConsoleEntry
import com.example.model.ConsoleLevel
import com.example.model.EditorFontFamily
import com.example.model.EditorTab
import com.example.model.EditorThemePreset
import com.example.model.ExecutionCapability
import com.example.model.FileNode
import com.example.model.IdePreferences
import com.example.model.LanguageId
import com.example.model.PersistedTabRef
import com.example.model.ProjectInfo
import com.example.model.ProjectTemplate
import com.example.model.SaveState
import com.example.model.SearchMatch
import com.example.preferences.PreferencesRepository
import com.example.services.CodeFormatter
import com.example.services.CodeValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import com.example.vyrion.ClaudeBridgeController
import com.example.vyrion.ClaudeBridgeState
import com.example.vyrion.PublishController
import com.example.vyrion.HubEvent
import com.example.vyrion.ProjectFilesAdapter
import com.example.vyrion.VyrionConflictException
import com.example.vyrion.VyrionElevationRequiredException
import com.example.vyrion.VyrionConnection
import com.example.vyrion.VyrionState
import com.example.vyrion.VyrionUri
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Un guardado remoto fue rechazado porque otro editor cambió el hub antes. */
data class VyrionConflict(
    val tabId: String,
    val filename: String,
    val serverVersion: Long,
    val serverContent: String,
    val message: String
)

/** Resultado de una operación administrativa sobre un hub remoto. */
sealed interface VyrionAdminResult {
    data class Ok(val message: String) : VyrionAdminResult
    /** Hay que activar el modo administrador del IDE y reintentar. */
    data object NeedsElevation : VyrionAdminResult
    data class Failed(val message: String) : VyrionAdminResult
}

data class IdeUiState(
    val projects: List<ProjectInfo> = emptyList(),
    val activeProject: ProjectInfo? = null,
    val fileTree: List<FileNode> = emptyList(),
    val openTabs: List<EditorTab> = emptyList(),
    val activeTabId: String? = null,
    val saveState: SaveState = SaveState.SAVED,
    val clipboardFileOp: ClipboardFileOp? = null,
    val consoleEntries: List<ConsoleEntry> = emptyList(),
    val isConsoleDrawerOpen: Boolean = false,
    val isExplorerVisible: Boolean = true,
    val isInFileSearchVisible: Boolean = false,
    val projectSearchQuery: String = "",
    val projectReplaceQuery: String = "",
    val projectSearchMatches: List<SearchMatch> = emptyList(),
    val isSearchingProject: Boolean = false,
    val pendingJumpLine: Int? = null,
    val pendingJumpColumn: Int = 1,
    val webPreviewEntryRelativePath: String = "index.html",
    val webPreviewReloadNonce: Int = 0,
    val isInitialized: Boolean = false
) {
    val activeTab: EditorTab?
        get() = openTabs.firstOrNull { it.id == activeTabId }
}

class IdeViewModel(
    application: Application,
    private val fileStorage: FileStorageService,
    private val prefsRepo: PreferencesRepository,
    presenceManagerFactory: (CoroutineScope) -> DiscordPresenceManager = {
        DiscordPresenceFactory.create(application, it)
    },
    vyrionFactory: (CoroutineScope) -> VyrionConnection = { VyrionConnection(application, it) },
    accountFactory: (CoroutineScope) -> DiscordAccountManager = { DiscordAccountManager(application, it) }
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        fileStorage = FileStorageService(application),
        prefsRepo = PreferencesRepository(application)
    )

    val editorController = EditorController()

    /** Discord Rich Presence: opcional; si Discord no está disponible la app funciona igual. */
    private val discordPresence: DiscordPresenceManager = presenceManagerFactory(viewModelScope)
    val discordStatus: StateFlow<DiscordPresenceStatus> get() = discordPresence.status

    /** Cuenta de Discord (inicio de sesión OAuth): nombre de usuario, handle y avatar. */
    private val discordAccount: DiscordAccountManager = accountFactory(viewModelScope)
    val discordAccountState: StateFlow<DiscordAccountState> get() = discordAccount.state
    fun signInDiscord() = discordAccount.signIn()
    fun signOutDiscord() = discordAccount.signOut()

    /** Conexión con el backend Vyrion (hubs remotos en tiempo real). */
    private val vyrion: VyrionConnection = vyrionFactory(viewModelScope)
    val vyrionState: StateFlow<VyrionState> get() = vyrion.state

    /** Puente MCP para claude.ai (apagado y solo lectura por defecto). Se crea al primer acceso. */
    private val projectFiles: ProjectFilesAdapter by lazy {
        ProjectFilesAdapter(
            storage = fileStorage,
            activeProject = { _uiState.value.activeProject },
            onChanged = { paths, structureChanged -> onClaudeFilesChanged(paths, structureChanged) },
        )
    }

    /** Publicar archivos como enlace raw (GitHub, Gist, Pastefy, backend). La UI y Claude lo comparten. */
    val publishController: PublishController by lazy {
        PublishController(context = application, scope = viewModelScope, files = projectFiles, connection = vyrion)
    }

    private val claudeBridge: ClaudeBridgeController by lazy {
        ClaudeBridgeController(
            context = application,
            scope = viewModelScope,
            connection = vyrion,
            files = projectFiles,
            publisher = publishController.publisher,
            allowPublish = { publishController.state.value.allowClaude },
        )
    }
    val claudeBridgeState: StateFlow<ClaudeBridgeState> get() = claudeBridge.state
    fun setClaudeBridgeEnabled(value: Boolean) = claudeBridge.setEnabled(value)
    fun setClaudeBridgeAllowWrites(value: Boolean) = claudeBridge.setAllowWrites(value)

    /** Claude cambió archivos del proyecto: refresca el árbol y las pestañas abiertas sin cambios pendientes. */
    private fun onClaudeFilesChanged(paths: List<String>, structureChanged: Boolean) {
        viewModelScope.launch {
            if (structureChanged) refreshProjectsAndTree()
            for (path in paths) {
                val tab = _uiState.value.openTabs.firstOrNull { it.filePathOrUri == path } ?: continue
                if (tab.isDirty) {
                    _statusMessages.emit("Claude modificó ${tab.fileName}, pero tienes cambios sin guardar en esa pestaña. Revísalos antes de guardar.")
                    continue
                }
                fileStorage.readFileContent(tab.filePathOrUri, tab.isSafUri).onSuccess { fresh ->
                    val current = _uiState.value.openTabs.firstOrNull { it.id == tab.id }
                    if (current != null && !current.isDirty && current.content != fresh.content) {
                        applyRemoteContentToTab(tab.id, fresh.content)
                        _statusMessages.emit("${tab.fileName} actualizado por Claude")
                    }
                }
            }
        }
    }
    private val vyrionForeground = MutableStateFlow(true)
    /** Se completa cuando termina la restauración inicial de proyectos y pestañas. */
    private val bootstrapDone = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val _vyrionConflict = MutableStateFlow<VyrionConflict?>(null)
    val vyrionConflict: StateFlow<VyrionConflict?> = _vyrionConflict.asStateFlow()

    private val _uiState = MutableStateFlow(IdeUiState())
    val uiState: StateFlow<IdeUiState> = _uiState.asStateFlow()

    private val _preferences = MutableStateFlow(IdePreferences())
    val preferences: StateFlow<IdePreferences> = _preferences.asStateFlow()

    private val _statusMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val statusMessages: SharedFlow<String> = _statusMessages.asSharedFlow()

    private class TabEditHistory(initialContent: String) {
        private val snapshots = ArrayDeque<String>().apply { addLast(initialContent) }
        private var index = 0

        fun record(text: String) {
            val current = snapshots.elementAtOrNull(index)
            if (current == text) return
            if (index > 0 && snapshots.elementAtOrNull(index - 1) == text) {
                index--
                return
            }
            if (index + 1 < snapshots.size && snapshots.elementAtOrNull(index + 1) == text) {
                index++
                return
            }
            while (snapshots.size - 1 > index) {
                snapshots.removeLast()
            }
            snapshots.addLast(text)
            if (snapshots.size > 60) {
                snapshots.removeFirst()
            } else {
                index++
            }
            index = snapshots.size - 1
        }

        fun canUndo(): Boolean = index > 0
        fun canRedo(): Boolean = index < snapshots.size - 1

        fun undo(): String? {
            if (!canUndo()) return null
            index--
            return snapshots[index]
        }

        fun redo(): String? {
            if (!canRedo()) return null
            index++
            return snapshots[index]
        }
    }

    private val autoSaveJobs = mutableMapOf<String, Job>()
    private var snapshotPersistJob: Job? = null
    private var cursorPersistJob: Job? = null
    private val tabHistories = mutableMapOf<String, TabEditHistory>()
    private var consoleIdCounter = 0L
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    init {
        editorController.fallbackCanUndo = {
            val id = _uiState.value.activeTabId
            id != null && (tabHistories[id]?.canUndo() == true)
        }
        editorController.fallbackCanRedo = {
            val id = _uiState.value.activeTabId
            id != null && (tabHistories[id]?.canRedo() == true)
        }
        editorController.fallbackUndo = {
            val id = _uiState.value.activeTabId
            val previous = id?.let { tabHistories[it]?.undo() }
            if (id != null && previous != null) {
                applyExternalContentToTab(id, previous)
                true
            } else {
                false
            }
        }
        editorController.fallbackRedo = {
            val id = _uiState.value.activeTabId
            val next = id?.let { tabHistories[it]?.redo() }
            if (id != null && next != null) {
                applyExternalContentToTab(id, next)
                true
            } else {
                false
            }
        }

        viewModelScope.launch {
            prefsRepo.preferencesFlow.collect { prefs ->
                _preferences.value = prefs
            }
        }
        fileStorage.remoteHubs = vyrion
        discordAccount.restore()
        startVyrionCollectors()
        bootstrapWorkspace()

        // Solo nombre de proyecto, nombre de archivo y lenguaje: nunca rutas ni contenido.
        discordPresence.start(
            settings = _preferences.map { it.discordSettings() },
            snapshots = _uiState.map { state ->
                EditorSnapshot(
                    projectName = state.activeProject?.name,
                    fileName = state.activeTab?.fileName,
                    languageName = state.activeTab?.language?.displayName
                )
            }
        )
    }

    private fun bootstrapWorkspace() {
        viewModelScope.launch {
            val savedPrefs = prefsRepo.preferencesFlow.first()
            _preferences.value = savedPrefs

            val localProjects = fileStorage.listLocalProjects().toMutableList()
            val safProjects = savedPrefs.recentProjects
                .filter { it.isSafTreeUri }
                .mapNotNull { fileStorage.refreshProjectInfo(it, withStats = false) }

            val allProjects = (localProjects + safProjects).distinctBy { it.id }.toMutableList()
            if (allProjects.isEmpty()) {
                fileStorage.createProjectFromTemplate("MiProyectoWeb", ProjectTemplate.HTML_CSS_JS)
                    .onSuccess { created -> allProjects.add(created) }
            }

            val selectedProject = allProjects.firstOrNull { it.id == savedPrefs.activeProjectId }
                ?: allProjects.firstOrNull()

            // La pantalla de inicio ya puede mostrarse; el árbol se carga después y UNA sola vez.
            _uiState.update {
                it.copy(
                    projects = allProjects,
                    activeProject = selectedProject,
                    isInitialized = true
                )
            }

            var projectTree: List<FileNode> = emptyList()
            if (selectedProject != null) {
                val treeResult = fileStorage.buildFileTree(selectedProject)
                projectTree = treeResult.getOrDefault(emptyList())
                val entryHtml = findFirstHtmlRelativePath(projectTree, "") ?: "index.html"
                _uiState.update { it.copy(webPreviewEntryRelativePath = entryHtml) }
                treeResult
                    .onSuccess { applyProjectTree(selectedProject, it) }
                    .onFailure { err ->
                        logConsole(ConsoleLevel.ERROR, "Explorador", err.message ?: "Error cargando árbol de archivos.")
                    }
            }

            // Si había pestañas de hubs remotos, hay que reconectar antes de restaurarlas.
            if (savedPrefs.openTabs.any { VyrionUri.isRemote(it.filePathOrUri) }) {
                withTimeoutOrNull(8_000L) { vyrion.autoConnectIfSaved() }
            }

            // Restore previously open tabs sequentially so activeTabId, cursors, and unsaved drafts resolve deterministically
            if (savedPrefs.openTabs.isNotEmpty()) {
                val validRefs = mutableListOf<PersistedTabRef>()
                for (ref in savedPrefs.openTabs) {
                    val opened = openFileInternal(
                        pathOrUri = ref.filePathOrUri,
                        isSafUri = ref.isSafUri,
                        fileName = ref.fileName,
                        jumpToLine = null,
                        jumpToCol = 1,
                        persistTabs = false,
                        silentOnFailure = true,
                        restoredCursorLine = ref.cursorLine,
                        restoredCursorColumn = ref.cursorColumn,
                        restoredDraft = ref.draftContent
                    )
                    if (opened) validRefs.add(ref)
                }
                val targetId = savedPrefs.activeTabPath
                val resolvedActiveId = if (targetId != null && _uiState.value.openTabs.any { it.id == targetId }) {
                    targetId
                } else {
                    _uiState.value.openTabs.firstOrNull()?.id
                }
                val activeTab = _uiState.value.openTabs.firstOrNull { it.id == resolvedActiveId }
                _uiState.update {
                    it.copy(
                        activeTabId = resolvedActiveId,
                        saveState = if (activeTab?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED
                    )
                }
                if (validRefs.size != savedPrefs.openTabs.size || resolvedActiveId != savedPrefs.activeTabPath) {
                    prefsRepo.updatePreferences { prefs ->
                        prefs.copy(openTabs = validRefs, activeTabPath = resolvedActiveId)
                    }
                }
            }

            if (_uiState.value.openTabs.isEmpty() && selectedProject != null) {
                val files = fileStorage.editableFilesFrom(projectTree)
                val firstEditable = files.firstOrNull { it.name.equals("index.html", ignoreCase = true) }
                    ?: files.firstOrNull()
                if (firstEditable != null) {
                    openFileInternal(
                        pathOrUri = firstEditable.pathOrUri,
                        isSafUri = firstEditable.isSafUri,
                        fileName = firstEditable.name,
                        jumpToLine = null,
                        jumpToCol = 1,
                        persistTabs = true
                    )
                }
            }

            // Keep recentProjects and activeProjectId synchronized with existing projects on disk
            val validIds = allProjects.map { it.id }.toSet()
            val syncedRecent = savedPrefs.recentProjects
                .filter { it.id in validIds }
                .map { old -> allProjects.firstOrNull { it.id == old.id } ?: old }
                .ifEmpty { allProjects.take(12) }
            val resolvedActiveProjectId = selectedProject?.id
            if (syncedRecent != savedPrefs.recentProjects || resolvedActiveProjectId != savedPrefs.activeProjectId) {
                prefsRepo.updatePreferences {
                    it.copy(
                        activeProjectId = resolvedActiveProjectId,
                        recentProjects = syncedRecent
                    )
                }
            }

            logConsole(ConsoleLevel.INFO, "CodeX", "Entorno CodeX IDE listo (${allProjects.size} proyecto(s)).")

            bootstrapDone.complete(Unit)

            // Reconexión automática con Vyrion (en segundo plano, sin retrasar la interfaz).
            if (!vyrion.state.value.isConnected) vyrion.autoConnectIfSaved()
        }
    }

    fun refreshProjectsAndTree() {
        viewModelScope.launch {
            val local = fileStorage.listLocalProjects()
            val saf = _preferences.value.recentProjects
                .filter { it.isSafTreeUri }
                .mapNotNull { fileStorage.refreshProjectInfo(it) }
            val remote = if (vyrion.state.value.isConnected) listOf(vyrionProject()) else emptyList()
            val merged = (local + saf + remote).distinctBy { it.id }
            val currentActive = _uiState.value.activeProject?.let { act ->
                merged.firstOrNull { it.id == act.id }
            } ?: merged.firstOrNull()

            _uiState.update { it.copy(projects = merged, activeProject = currentActive) }
            if (currentActive != null) {
                loadProjectTree(currentActive)
            } else {
                _uiState.update { it.copy(fileTree = emptyList()) }
            }
        }
    }

    fun createProject(name: String, template: ProjectTemplate?, onOpened: () -> Unit = {}) {
        viewModelScope.launch {
            fileStorage.createProjectFromTemplate(name, template)
                .onSuccess { project ->
                    logConsole(ConsoleLevel.SUCCESS, "Proyecto", "Creado '${project.name}' (${template?.title ?: "sin plantilla"}).")
                    openProjectInternal(project, closeExistingTabs = true)
                    onOpened()
                }
                .onFailure { err ->
                    notifyError("Error al crear proyecto", err)
                }
        }
    }

    fun openProject(project: ProjectInfo, closeExistingTabs: Boolean = true) {
        viewModelScope.launch {
            openProjectInternal(project, closeExistingTabs)
        }
    }

    private suspend fun openProjectInternal(project: ProjectInfo, closeExistingTabs: Boolean) {
        val refreshed = fileStorage.refreshProjectInfo(project, withStats = false) ?: project
        val treeResult = fileStorage.buildFileTree(refreshed)
        val tree = treeResult.getOrDefault(emptyList())
        val entryHtml = findFirstHtmlRelativePath(tree, "") ?: "index.html"

        if (closeExistingTabs) {
            cancelAllAutoSaves()
            tabHistories.clear()
            _uiState.update {
                val updatedList = (listOf(refreshed) + it.projects.filterNot { p -> p.id == refreshed.id })
                    .sortedByDescending { p -> p.lastModified }
                it.copy(
                    projects = updatedList,
                    activeProject = refreshed,
                    openTabs = emptyList(),
                    activeTabId = null,
                    saveState = SaveState.SAVED,
                    clipboardFileOp = null,
                    webPreviewEntryRelativePath = entryHtml,
                    webPreviewReloadNonce = it.webPreviewReloadNonce + 1
                )
            }
        } else {
            _uiState.update {
                val updatedList = (listOf(refreshed) + it.projects.filterNot { p -> p.id == refreshed.id })
                    .sortedByDescending { p -> p.lastModified }
                it.copy(
                    projects = updatedList,
                    activeProject = refreshed,
                    webPreviewEntryRelativePath = entryHtml,
                    webPreviewReloadNonce = it.webPreviewReloadNonce + 1
                )
            }
        }

        if (!VyrionUri.isRemote(refreshed.rootPathOrUri)) updateRecentProjects(refreshed)
        treeResult
            .onSuccess { applyProjectTree(refreshed, it) }
            .onFailure { err ->
                logConsole(ConsoleLevel.ERROR, "Explorador", err.message ?: "Error cargando árbol de archivos.")
            }

        val files = fileStorage.editableFilesFrom(tree)
        // En Vyrion no se abre ningún hub por sorpresa (son scripts en producción y pueden pesar cientos de KB).
        val preferredEntry = if (VyrionUri.isRemote(refreshed.rootPathOrUri)) null
        else files.firstOrNull { it.name.equals("index.html", ignoreCase = true) } ?: files.firstOrNull()
        if (preferredEntry != null) {
            openFileInternal(
                pathOrUri = preferredEntry.pathOrUri,
                isSafUri = preferredEntry.isSafUri,
                fileName = preferredEntry.name,
                jumpToLine = null,
                jumpToCol = 1,
                persistTabs = true
            )
        } else if (closeExistingTabs) {
            prefsRepo.updatePreferences { prefs ->
                prefs.copy(openTabs = emptyList(), activeTabPath = null)
            }
        }
        logConsole(ConsoleLevel.INFO, "Proyecto", "Proyecto abierto: ${refreshed.name}")
    }

    fun openSafDirectory(treeUri: Uri, onOpened: () -> Unit = {}) {
        viewModelScope.launch {
            fileStorage.openSafTreeProject(treeUri)
                .onSuccess { project ->
                    logConsole(ConsoleLevel.SUCCESS, "SAF", "Carpeta del dispositivo abierta: ${project.name}")
                    openProjectInternal(project, closeExistingTabs = true)
                    onOpened()
                }
                .onFailure { err ->
                    notifyError("No se pudo abrir la carpeta", err)
                }
        }
    }

    fun importZipProject(zipUri: Uri, customName: String? = null, onOpened: () -> Unit = {}) {
        viewModelScope.launch {
            fileStorage.importZipProject(zipUri, customName)
                .onSuccess { project ->
                    logConsole(ConsoleLevel.SUCCESS, "ZIP", "Proyecto importado: ${project.name} (${project.fileCount} archivos).")
                    openProjectInternal(project, closeExistingTabs = true)
                    onOpened()
                }
                .onFailure { err ->
                    notifyError("Error al importar ZIP", err)
                }
        }
    }

    fun exportActiveProjectToZip(destinationUri: Uri) {
        val project = _uiState.value.activeProject ?: return
        exportProjectToZip(project, destinationUri)
    }

    fun exportProjectToZip(project: ProjectInfo, destinationUri: Uri) {
        viewModelScope.launch {
            fileStorage.exportProjectToZip(project, destinationUri)
                .onSuccess { count ->
                    logConsole(ConsoleLevel.SUCCESS, "ZIP", "Exportado '${project.name}' ($count archivos).")
                    _statusMessages.emit("Proyecto exportado ($count archivos)")
                }
                .onFailure { err ->
                    notifyError("Error al exportar ZIP", err)
                }
        }
    }

    fun deleteProject(project: ProjectInfo) {
        if (VyrionUri.isRemote(project.rootPathOrUri)) {
            viewModelScope.launch { _statusMessages.emit("Los hubs remotos no se eliminan desde aquí. Usa Ajustes → Desconectar.") }
            return
        }
        viewModelScope.launch {
            val isDeletingActive = _uiState.value.activeProject?.id == project.id
            if (isDeletingActive) {
                cancelAllAutoSaves()
                tabHistories.clear()
            }
            if (project.isSafTreeUri) {
                prefsRepo.updatePreferences { prefs ->
                    prefs.copy(
                        recentProjects = prefs.recentProjects.filterNot { it.id == project.id },
                        openTabs = if (isDeletingActive) emptyList() else prefs.openTabs,
                        activeTabPath = if (isDeletingActive) null else prefs.activeTabPath
                    )
                }
                if (isDeletingActive) {
                    _uiState.update { it.copy(activeProject = null, fileTree = emptyList(), openTabs = emptyList(), activeTabId = null) }
                }
                refreshProjectsAndTree()
                logConsole(ConsoleLevel.INFO, "Proyecto", "Acceso SAF desvinculado: ${project.name}")
            } else {
                fileStorage.deleteLocalProject(project)
                    .onSuccess {
                        if (isDeletingActive) {
                            _uiState.update { it.copy(activeProject = null, fileTree = emptyList(), openTabs = emptyList(), activeTabId = null) }
                        }
                        prefsRepo.updatePreferences { prefs ->
                            prefs.copy(
                                recentProjects = prefs.recentProjects.filterNot { it.id == project.id },
                                openTabs = if (isDeletingActive) emptyList() else prefs.openTabs,
                                activeTabPath = if (isDeletingActive) null else prefs.activeTabPath
                            )
                        }
                        refreshProjectsAndTree()
                        logConsole(ConsoleLevel.INFO, "Proyecto", "Proyecto eliminado: ${project.name}")
                    }
                    .onFailure { err -> notifyError("Error eliminando proyecto", err) }
            }
        }
    }

    private suspend fun loadProjectTree(project: ProjectInfo) {
        fileStorage.buildFileTree(project)
            .onSuccess { tree -> applyProjectTree(project, tree) }
            .onFailure { err ->
                logConsole(ConsoleLevel.ERROR, "Explorador", err.message ?: "Error cargando árbol de archivos.")
            }
    }

    private fun applyProjectTree(project: ProjectInfo, tree: List<FileNode>) {
        _uiState.update { state ->
            val updatedTabs = state.openTabs.map { tab ->
                val resolvedRel = resolveRelativePath(tab.filePathOrUri, tab.fileName, project, tree)
                if (resolvedRel != tab.relativePath) tab.copy(relativePath = resolvedRel) else tab
            }
            state.copy(fileTree = tree, openTabs = updatedTabs)
        }
    }

    fun openFile(node: FileNode, jumpToLine: Int? = null, jumpToCol: Int = 1) {
        if (node.isDirectory) return
        openFileByPath(
            pathOrUri = node.pathOrUri,
            isSafUri = node.isSafUri,
            fileName = node.name,
            jumpToLine = jumpToLine,
            jumpToCol = jumpToCol
        )
    }

    fun openFileByPath(
        pathOrUri: String,
        isSafUri: Boolean,
        fileName: String,
        jumpToLine: Int? = null,
        jumpToCol: Int = 1,
        persistTabs: Boolean = true
    ) {
        viewModelScope.launch {
            openFileInternal(
                pathOrUri = pathOrUri,
                isSafUri = isSafUri,
                fileName = fileName,
                jumpToLine = jumpToLine,
                jumpToCol = jumpToCol,
                persistTabs = persistTabs
            )
        }
    }

    private suspend fun openFileInternal(
        pathOrUri: String,
        isSafUri: Boolean,
        fileName: String,
        jumpToLine: Int?,
        jumpToCol: Int,
        persistTabs: Boolean,
        silentOnFailure: Boolean = false,
        restoredCursorLine: Int = 0,
        restoredCursorColumn: Int = 0,
        restoredDraft: String? = null
    ): Boolean {
        val existing = _uiState.value.openTabs.firstOrNull { it.filePathOrUri == pathOrUri }
        if (existing != null) {
            _uiState.update {
                it.copy(
                    activeTabId = existing.id,
                    pendingJumpLine = jumpToLine,
                    pendingJumpColumn = jumpToCol,
                    saveState = if (existing.isDirty) SaveState.UNSAVED else SaveState.SAVED
                )
            }
            if (persistTabs) persistOpenTabsAndRecent(existing)
            return true
        }

        val result = fileStorage.readFileContent(pathOrUri, isSafUri)
        return result.fold(
            onSuccess = { readResult ->
                val stateSnapshot = _uiState.value
                val relPath = resolveRelativePath(
                    pathOrUri = pathOrUri,
                    fileName = fileName,
                    project = stateSnapshot.activeProject,
                    tree = stateSnapshot.fileTree
                )
                val language = LanguageId.fromFileName(fileName)
                val effectiveContent = restoredDraft ?: readResult.content
                val clampedLine = restoredCursorLine.coerceAtLeast(0)
                val clampedCol = restoredCursorColumn.coerceAtLeast(0)
                val newTab = EditorTab(
                    id = pathOrUri,
                    filePathOrUri = pathOrUri,
                    isSafUri = isSafUri,
                    fileName = fileName,
                    relativePath = relPath,
                    language = language,
                    content = effectiveContent,
                    savedContent = readResult.content,
                    cursorLine = clampedLine,
                    cursorColumn = clampedCol,
                    isLargeFile = readResult.isLargeFile
                )
                tabHistories[newTab.id] = TabEditHistory(readResult.content).apply {
                    if (effectiveContent != readResult.content) {
                        record(effectiveContent)
                    }
                }
                _uiState.update { state ->
                    val updatedTabs = state.openTabs + newTab
                    state.copy(
                        openTabs = updatedTabs,
                        activeTabId = newTab.id,
                        pendingJumpLine = jumpToLine,
                        pendingJumpColumn = jumpToCol,
                        saveState = if (newTab.isDirty) SaveState.UNSAVED else SaveState.SAVED
                    )
                }
                if (persistTabs) persistOpenTabsAndRecent(newTab)
                true
            },
            onFailure = { err ->
                if (!silentOnFailure) {
                    notifyError("No se pudo abrir $fileName", err)
                    prefsRepo.updatePreferences { prefs ->
                        prefs.copy(recentFilePaths = prefs.recentFilePaths.filterNot { it.filePathOrUri == pathOrUri })
                    }
                }
                false
            }
        )
    }

    fun clearPendingJump() {
        _uiState.update { it.copy(pendingJumpLine = null) }
    }

    fun selectTab(tabId: String) {
        val tab = _uiState.value.openTabs.firstOrNull { it.id == tabId } ?: return
        _uiState.update {
            it.copy(
                activeTabId = tabId,
                saveState = if (tab.isDirty) SaveState.UNSAVED else SaveState.SAVED
            )
        }
        viewModelScope.launch {
            prefsRepo.updatePreferences { it.copy(activeTabPath = tabId) }
        }
    }

    fun closeTab(tabId: String) {
        autoSaveJobs.remove(tabId)?.cancel()
        tabHistories.remove(tabId)
        _uiState.update { state ->
            val idx = state.openTabs.indexOfFirst { it.id == tabId }
            if (idx < 0) return@update state
            val updated = state.openTabs.filterNot { it.id == tabId }
            val nextActive = when {
                state.activeTabId != tabId -> state.activeTabId
                updated.isEmpty() -> null
                idx < updated.size -> updated[idx].id
                else -> updated.last().id
            }
            val nextTab = updated.firstOrNull { it.id == nextActive }
            state.copy(
                openTabs = updated,
                activeTabId = nextActive,
                saveState = if (nextTab?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED
            )
        }
        viewModelScope.launch {
            persistCurrentOpenTabsSnapshot()
        }
    }

    fun onEditorTextChanged(tabId: String, newText: String) {
        var changed = false
        _uiState.update { state ->
            val updated = state.openTabs.map { tab ->
                if (tab.id == tabId && tab.content != newText) {
                    changed = true
                    tab.copy(content = newText)
                } else {
                    tab
                }
            }
            if (!changed) return@update state
            val active = updated.firstOrNull { it.id == state.activeTabId }
            state.copy(
                openTabs = updated,
                saveState = if (active?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED
            )
        }

        if (changed) {
            tabHistories[tabId]?.record(newText)
            if (canAutoSave(tabId)) {
                autoSaveJobs.remove(tabId)?.cancel()
                autoSaveJobs[tabId] = viewModelScope.launch {
                    delay(1200L)
                    saveTab(tabId, silent = true)
                }
            } else {
                scheduleSnapshotPersistence()
            }
        }
    }

    private fun applyExternalContentToTab(tabId: String, newText: String) {
        _uiState.update { state ->
            val updated = state.openTabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(content = newText, externalRevision = tab.externalRevision + 1)
                } else {
                    tab
                }
            }
            val active = updated.firstOrNull { it.id == state.activeTabId }
            state.copy(
                openTabs = updated,
                saveState = if (active?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED
            )
        }
        if (canAutoSave(tabId)) {
            autoSaveJobs.remove(tabId)?.cancel()
            autoSaveJobs[tabId] = viewModelScope.launch {
                delay(1200L)
                saveTab(tabId, silent = true)
            }
        } else {
            scheduleSnapshotPersistence()
        }
    }

    fun onCursorPositionChanged(tabId: String, lineZeroBased: Int, colZeroBased: Int) {
        var updatedCursor = false
        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map {
                    if (it.id == tabId && (it.cursorLine != lineZeroBased || it.cursorColumn != colZeroBased)) {
                        updatedCursor = true
                        it.copy(cursorLine = lineZeroBased, cursorColumn = colZeroBased)
                    } else {
                        it
                    }
                }
            )
        }
        if (updatedCursor) {
            cursorPersistJob?.cancel()
            cursorPersistJob = viewModelScope.launch {
                delay(600L)
                persistCurrentOpenTabsSnapshot()
            }
        }
    }

    fun onAppForegrounded() {
        discordPresence.setForeground(true)
        discordAccount.restore()
        vyrionForeground.value = true
    }

    override fun onCleared() {
        discordPresence.shutdown()
        super.onCleared()
    }

    fun onAppBackgrounded(): Job {
        discordPresence.setForeground(false)
        vyrionForeground.value = false
        cancelAllAutoSaves()
        snapshotPersistJob?.cancel()
        cursorPersistJob?.cancel()
        return viewModelScope.launch {
            withContext(NonCancellable) {
                if (_preferences.value.autoSaveEnabled) {
                    val dirtyTabs = _uiState.value.openTabs.filter { it.isDirty && canAutoSave(it.id) }
                    for (tab in dirtyTabs) {
                        saveTab(tab.id, silent = true)
                    }
                }
                persistCurrentOpenTabsSnapshot()
            }
        }
    }

    private fun scheduleSnapshotPersistence() {
        snapshotPersistJob?.cancel()
        snapshotPersistJob = viewModelScope.launch {
            delay(500L)
            persistCurrentOpenTabsSnapshot()
        }
    }

    fun saveActiveTab() {
        val tabId = _uiState.value.activeTabId ?: return
        autoSaveJobs.remove(tabId)?.cancel()
        viewModelScope.launch { saveTab(tabId, silent = false) }
    }

    fun saveAllDirtyTabs() {
        viewModelScope.launch {
            val dirty = _uiState.value.openTabs.filter { it.isDirty }
            dirty.forEach {
                autoSaveJobs.remove(it.id)?.cancel()
                saveTab(it.id, silent = true)
            }
            if (dirty.isNotEmpty()) {
                _statusMessages.emit("Guardados ${dirty.size} archivo(s)")
            }
        }
    }

    private suspend fun saveTab(tabId: String, silent: Boolean) {
        val tab = _uiState.value.openTabs.firstOrNull { it.id == tabId } ?: return
        _uiState.update { it.copy(saveState = SaveState.SAVING) }
        val contentToSave = tab.content
        fileStorage.writeFileContent(tab.filePathOrUri, tab.isSafUri, contentToSave)
            .onSuccess {
                _uiState.update { state ->
                    val updatedTabs = state.openTabs.map {
                        if (it.id == tabId) it.copy(savedContent = contentToSave) else it
                    }
                    val active = updatedTabs.firstOrNull { it.id == state.activeTabId }
                    state.copy(
                        openTabs = updatedTabs,
                        saveState = if (active?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED,
                        webPreviewReloadNonce = state.webPreviewReloadNonce + 1
                    )
                }
                persistCurrentOpenTabsSnapshot()
                if (!silent) {
                    logConsole(ConsoleLevel.SUCCESS, "Archivo", "Guardado: ${tab.fileName}")
                    _statusMessages.emit("Guardado: ${tab.fileName}")
                }
            }
            .onFailure { err ->
                _uiState.update { it.copy(saveState = SaveState.ERROR) }
                if (err is VyrionConflictException) {
                    _vyrionConflict.value = VyrionConflict(
                        tabId = tabId,
                        filename = err.filename,
                        serverVersion = err.serverVersion,
                        serverContent = err.serverContent,
                        message = err.message ?: "El hub cambió en el servidor."
                    )
                } else {
                    notifyError("Error guardando ${tab.fileName}", err)
                }
            }
    }

    fun createFileInProject(parentDir: FileNode?, fileName: String) {
        val project = _uiState.value.activeProject ?: return
        val parentPath = parentDir?.takeIf { it.isDirectory }?.pathOrUri ?: project.rootPathOrUri
        val isSaf = parentDir?.isSafUri ?: project.isSafTreeUri

        viewModelScope.launch {
            fileStorage.createFile(parentPath, isSaf, fileName, projectRootPathOrUri = project.rootPathOrUri)
                .onSuccess { created ->
                    loadProjectTree(project)
                    openFileInternal(created.pathOrUri, created.isSafUri, created.name, null, 1, persistTabs = true)
                    logConsole(ConsoleLevel.SUCCESS, "Archivo", "Creado: ${created.name}")
                }
                .onFailure { err -> notifyError("No se pudo crear archivo", err) }
        }
    }

    fun createFolderInProject(parentDir: FileNode?, folderName: String) {
        val project = _uiState.value.activeProject ?: return
        val parentPath = parentDir?.takeIf { it.isDirectory }?.pathOrUri ?: project.rootPathOrUri
        val isSaf = parentDir?.isSafUri ?: project.isSafTreeUri

        viewModelScope.launch {
            fileStorage.createDirectory(parentPath, isSaf, folderName, projectRootPathOrUri = project.rootPathOrUri)
                .onSuccess { created ->
                    loadProjectTree(project)
                    logConsole(ConsoleLevel.SUCCESS, "Carpeta", "Carpeta creada: ${created.name}")
                }
                .onFailure { err -> notifyError("No se pudo crear carpeta", err) }
        }
    }

    fun renameNode(node: FileNode, newName: String) {
        val project = _uiState.value.activeProject ?: return
        viewModelScope.launch {
            fileStorage.renameNode(node, newName, projectRootPathOrUri = project.rootPathOrUri)
                .onSuccess { renamed ->
                    val oldPath = node.pathOrUri
                    val newPath = renamed.pathOrUri
                    val oldPrefix = oldPath.trimEnd('/') + java.io.File.separator
                    val newPrefix = newPath.trimEnd('/') + java.io.File.separator

                    _uiState.update { state ->
                        var nextActive = state.activeTabId
                        val updatedTabs = state.openTabs.map { tab ->
                            when {
                                !node.isDirectory && tab.filePathOrUri == oldPath -> {
                                    autoSaveJobs.remove(oldPath)?.cancel()
                                    tabHistories.remove(oldPath)?.let { tabHistories[newPath] = it }
                                    if (nextActive == oldPath) nextActive = newPath
                                    tab.copy(
                                        id = newPath,
                                        filePathOrUri = newPath,
                                        fileName = renamed.name,
                                        language = LanguageId.fromFileName(renamed.name)
                                    )
                                }
                                node.isDirectory && !node.isSafUri && tab.filePathOrUri.startsWith(oldPrefix) -> {
                                    val updatedFilePath = newPrefix + tab.filePathOrUri.removePrefix(oldPrefix)
                                    autoSaveJobs.remove(tab.id)?.cancel()
                                    tabHistories.remove(tab.id)?.let { tabHistories[updatedFilePath] = it }
                                    if (nextActive == tab.id) nextActive = updatedFilePath
                                    tab.copy(
                                        id = updatedFilePath,
                                        filePathOrUri = updatedFilePath
                                    )
                                }
                                else -> tab
                            }
                        }
                        state.copy(openTabs = updatedTabs, activeTabId = nextActive)
                    }
                    prefsRepo.updatePreferences { prefs ->
                        val updatedRecents = prefs.recentFilePaths.map { ref ->
                            when {
                                !node.isDirectory && ref.filePathOrUri == oldPath ->
                                    ref.copy(filePathOrUri = newPath, fileName = renamed.name)
                                node.isDirectory && !node.isSafUri && ref.filePathOrUri.startsWith(oldPrefix) ->
                                    ref.copy(filePathOrUri = newPrefix + ref.filePathOrUri.removePrefix(oldPrefix))
                                else -> ref
                            }
                        }
                        val state = _uiState.value
                        prefs.copy(
                            recentFilePaths = updatedRecents,
                            openTabs = state.openTabs.map { it.toPersistedRef() },
                            activeTabPath = state.activeTabId
                        )
                    }
                    loadProjectTree(project)
                    logConsole(ConsoleLevel.INFO, "Archivo", "Renombrado ${node.name} -> ${renamed.name}")
                }
                .onFailure { err -> notifyError("Error al renombrar", err) }
        }
    }

    fun deleteNode(node: FileNode) {
        val project = _uiState.value.activeProject ?: return
        val affectedPaths = collectSubtreePaths(node)
        val localDirPrefix = if (node.isDirectory && !node.isSafUri) {
            node.pathOrUri.trimEnd('/') + java.io.File.separator
        } else null

        affectedPaths.forEach { autoSaveJobs.remove(it)?.cancel() }
        if (localDirPrefix != null) {
            _uiState.value.openTabs
                .filter { it.filePathOrUri.startsWith(localDirPrefix) }
                .forEach { autoSaveJobs.remove(it.id)?.cancel() }
        }

        viewModelScope.launch {
            fileStorage.deleteNode(node, projectRootPathOrUri = project.rootPathOrUri)
                .onSuccess {
                    _uiState.update { state ->
                        val updatedTabs = state.openTabs.filterNot { tab ->
                            tab.filePathOrUri in affectedPaths ||
                                (localDirPrefix != null && tab.filePathOrUri.startsWith(localDirPrefix))
                        }
                        val removedIds = state.openTabs.map { it.id }.toSet() - updatedTabs.map { it.id }.toSet()
                        removedIds.forEach { tabHistories.remove(it) }

                        val nextActive = if (state.activeTabId != null && updatedTabs.any { it.id == state.activeTabId }) {
                            state.activeTabId
                        } else {
                            updatedTabs.lastOrNull()?.id
                        }
                        val nextTab = updatedTabs.firstOrNull { it.id == nextActive }
                        val clip = state.clipboardFileOp
                        val clearClipboard = clip != null && (
                            clip.node.pathOrUri in affectedPaths ||
                                (localDirPrefix != null && clip.node.pathOrUri.startsWith(localDirPrefix))
                            )
                        state.copy(
                            openTabs = updatedTabs,
                            activeTabId = nextActive,
                            saveState = if (nextTab?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED,
                            clipboardFileOp = if (clearClipboard) null else clip
                        )
                    }
                    prefsRepo.updatePreferences { prefs ->
                        val state = _uiState.value
                        prefs.copy(
                            recentFilePaths = prefs.recentFilePaths.filterNot { ref ->
                                ref.filePathOrUri in affectedPaths ||
                                    (localDirPrefix != null && ref.filePathOrUri.startsWith(localDirPrefix))
                            },
                            openTabs = state.openTabs.map { it.toPersistedRef() },
                            activeTabPath = state.activeTabId
                        )
                    }
                    loadProjectTree(project)
                    logConsole(ConsoleLevel.INFO, "Archivo", "Eliminado: ${node.name}")
                }
                .onFailure { err -> notifyError("Error al eliminar", err) }
        }
    }

    fun setClipboard(node: FileNode, isCut: Boolean) {
        _uiState.update { it.copy(clipboardFileOp = ClipboardFileOp(node, isCut)) }
        viewModelScope.launch {
            val action = if (isCut) "Cortado" else "Copiado"
            _statusMessages.emit("$action: ${node.name}")
        }
    }

    fun pasteInto(targetDir: FileNode?) {
        val clip = _uiState.value.clipboardFileOp ?: return
        val project = _uiState.value.activeProject ?: return
        val dstPath = targetDir?.takeIf { it.isDirectory }?.pathOrUri ?: project.rootPathOrUri
        val dstSaf = targetDir?.isSafUri ?: project.isSafTreeUri

        viewModelScope.launch {
            fileStorage.copyOrMoveNode(
                source = clip.node,
                targetDirPathOrUri = dstPath,
                targetIsSaf = dstSaf,
                isMove = clip.isCut,
                projectRootPathOrUri = project.rootPathOrUri
            )
                .onSuccess {
                    if (clip.isCut) {
                        val movedPaths = collectSubtreePaths(clip.node)
                        val localPrefix = if (clip.node.isDirectory && !clip.node.isSafUri) {
                            clip.node.pathOrUri.trimEnd('/') + java.io.File.separator
                        } else null
                        _uiState.update { state ->
                            val updatedTabs = state.openTabs.filterNot { tab ->
                                tab.filePathOrUri in movedPaths ||
                                    (localPrefix != null && tab.filePathOrUri.startsWith(localPrefix))
                            }
                            val nextActive = if (state.activeTabId != null && updatedTabs.any { it.id == state.activeTabId }) {
                                state.activeTabId
                            } else {
                                updatedTabs.lastOrNull()?.id
                            }
                            state.copy(
                                openTabs = updatedTabs,
                                activeTabId = nextActive,
                                clipboardFileOp = null
                            )
                        }
                        persistCurrentOpenTabsSnapshot()
                    }
                    loadProjectTree(project)
                    logConsole(ConsoleLevel.SUCCESS, "Explorador", "Pegado: ${clip.node.name}")
                }
                .onFailure { err -> notifyError("Error al pegar", err) }
        }
    }

    fun importFileIntoProject(sourceUri: Uri, targetDir: FileNode? = null) {
        val project = _uiState.value.activeProject ?: return
        val dstPath = targetDir?.takeIf { it.isDirectory }?.pathOrUri ?: project.rootPathOrUri
        val dstSaf = targetDir?.isSafUri ?: project.isSafTreeUri

        viewModelScope.launch {
            fileStorage.importSingleFileIntoDir(sourceUri, dstPath, dstSaf, projectRootPathOrUri = project.rootPathOrUri)
                .onSuccess { node ->
                    loadProjectTree(project)
                    openFileInternal(node.pathOrUri, node.isSafUri, node.name, null, 1, persistTabs = true)
                    logConsole(ConsoleLevel.SUCCESS, "Importar", "Archivo importado: ${node.name}")
                }
                .onFailure { err -> notifyError("Error al importar archivo", err) }
        }
    }

    fun searchProject(query: String, caseSensitive: Boolean) {
        val project = _uiState.value.activeProject ?: return
        _uiState.update { it.copy(projectSearchQuery = query, isSearchingProject = true) }
        viewModelScope.launch {
            val results = fileStorage.searchInProject(project, query, caseSensitive)
            _uiState.update { it.copy(projectSearchMatches = results, isSearchingProject = false) }
        }
    }

    fun replaceInProject(query: String, replacement: String, caseSensitive: Boolean) {
        val project = _uiState.value.activeProject ?: return
        viewModelScope.launch {
            fileStorage.replaceInProject(project, query, replacement, caseSensitive)
                .onSuccess { (count, modifiedPaths) ->
                    modifiedPaths.forEach { path ->
                        val tab = _uiState.value.openTabs.firstOrNull { it.filePathOrUri == path }
                        if (tab != null) {
                            fileStorage.readFileContent(path, tab.isSafUri).onSuccess { res ->
                                tabHistories[tab.id]?.record(res.content)
                                _uiState.update { state ->
                                    state.copy(
                                        openTabs = state.openTabs.map {
                                            if (it.filePathOrUri == path) {
                                                it.copy(
                                                    content = res.content,
                                                    savedContent = res.content,
                                                    externalRevision = it.externalRevision + 1
                                                )
                                            } else it
                                        }
                                    )
                                }
                            }
                        }
                    }
                    searchProject(query, caseSensitive)
                    logConsole(ConsoleLevel.SUCCESS, "Reemplazar", "$count coincidencia(s) reemplazada(s) en ${modifiedPaths.size} archivo(s).")
                    _statusMessages.emit("$count reemplazo(s) completados")
                }
                .onFailure { err -> notifyError("Error al reemplazar en proyecto", err) }
        }
    }

    fun formatActiveFile() {
        val tab = _uiState.value.activeTab ?: return
        if (!CodeFormatter.canFormat(tab.language)) {
            logConsole(ConsoleLevel.WARN, "Formateador", "No hay formateador automático disponible para ${tab.language.displayName}.")
            return
        }
        CodeFormatter.format(tab.language, tab.content, _preferences.value.tabWidth)
            .onSuccess { formatted ->
                if (!editorController.replaceAllTextPreservingUndo(formatted)) {
                    tabHistories[tab.id]?.record(formatted)
                    applyExternalContentToTab(tab.id, formatted)
                }
                logConsole(ConsoleLevel.SUCCESS, "Formateador", "Código formateado (${tab.fileName}).")
            }
            .onFailure { err ->
                logConsole(ConsoleLevel.ERROR, "Formateador", err.message ?: "Error de formato.")
            }
    }

    fun runOrValidateActiveFile(onNavigateToPreview: () -> Unit) {
        val tab = _uiState.value.activeTab
        if (tab == null) {
            logConsole(ConsoleLevel.WARN, "Ejecución", "Abre un archivo primero.")
            return
        }
        when (tab.language.executionCapability) {
            ExecutionCapability.WEB_PREVIEW -> {
                val entryHtml = resolveWebPreviewEntry(tab)
                _uiState.update {
                    it.copy(
                        webPreviewEntryRelativePath = entryHtml,
                        webPreviewReloadNonce = it.webPreviewReloadNonce + 1
                    )
                }
                logConsole(ConsoleLevel.INFO, "WebView", "Ejecutando vista previa web: $entryHtml")
                onNavigateToPreview()
            }
            ExecutionCapability.LOCAL_VALIDATION -> {
                val report = CodeValidator.validate(tab.language, tab.content)
                val level = if (report.isSuccess) ConsoleLevel.SUCCESS else ConsoleLevel.WARN
                logConsole(level, "Validador", report.summary)
                report.details.forEach { detail -> logConsole(ConsoleLevel.WARN, "Validador", detail) }
                setConsoleDrawerOpen(true)
            }
            ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED -> {
                if (tab.language == LanguageId.LUA || tab.language == LanguageId.LUAU) {
                    checkLuau(tab)
                    return
                }
                val report = CodeValidator.validate(tab.language, tab.content)
                logConsole(
                    if (report.isSuccess) ConsoleLevel.INFO else ConsoleLevel.WARN,
                    "Diagnóstico",
                    report.summary
                )
                logConsole(
                    ConsoleLevel.WARN,
                    "Entorno",
                    "${tab.language.displayName}: ${tab.language.executionCapability.detail}"
                )
                setConsoleDrawerOpen(true)
            }
        }
    }

    private fun checkLuau(tab: EditorTab) {
        setConsoleDrawerOpen(true)
        // Quita los resultados anteriores para no mezclar errores ya corregidos.
        _uiState.update { s -> s.copy(consoleEntries = s.consoleEntries.filterNot { it.source == "Luau" }) }
        viewModelScope.launch {
            val errors = withContext(Dispatchers.Default) { LuauChecker.check(tab.content) }
            when {
                errors == null -> logConsole(ConsoleLevel.ERROR, "Luau", "El analizador no está disponible en este dispositivo.")
                errors.isEmpty() -> {
                    logConsole(ConsoleLevel.SUCCESS, "Luau", "Sin errores de sintaxis.")
                    if ("Instance.new" in tab.content || tab.content.contains("rayfield", ignoreCase = true) || tab.content.contains("vyrion", ignoreCase = true)) guiPreviewTab.value = tab
                }
                else -> {
                    logConsole(ConsoleLevel.ERROR, "Luau", "${errors.size} error(es) de sintaxis")
                    errors.take(50).forEach { logConsole(ConsoleLevel.ERROR, "Luau", it, tab.id) }
                }
            }
        }
    }

    val guiPreviewTab = kotlinx.coroutines.flow.MutableStateFlow<EditorTab?>(null)

    fun onPreviewResult(tab: EditorTab, logs: List<String>, error: String) {
        logs.forEach { logConsole(ConsoleLevel.INFO, "Luau", it) }
        if (error.isBlank()) return
        val match = Regex("^script:(\\d+): (.*)", RegexOption.DOT_MATCHES_ALL).find(error)
        if (match == null) logConsole(ConsoleLevel.ERROR, "Luau", error)
        else logConsole(ConsoleLevel.ERROR, "Luau", "Línea ${match.groupValues[1]}, col 1: ${match.groupValues[2]}", tab.id)
    }

    /** Activa la pestaña del error y coloca el cursor en su línea. */
    fun openError(entry: ConsoleEntry): Boolean {
        val match = Regex("^Línea (\\d+), col (\\d+)").find(entry.message) ?: return false
        if (_uiState.value.openTabs.none { it.id == entry.tabId }) {
            logConsole(ConsoleLevel.WARN, "Consola", "Ese archivo ya no está abierto.")
            return false
        }
        _uiState.update {
            it.copy(
                activeTabId = entry.tabId,
                pendingJumpLine = match.groupValues[1].toInt(),
                pendingJumpColumn = match.groupValues[2].toInt()
            )
        }
        return true
    }

    private fun resolveWebPreviewEntry(tab: EditorTab): String {
        if (tab.language == LanguageId.HTML) {
            return tab.relativePath
        }
        val htmlInTree = findFirstHtmlRelativePath(_uiState.value.fileTree, "")
        return htmlInTree ?: "index.html"
    }

    private suspend fun findInitialWebEntry(project: ProjectInfo): String {
        val tree = fileStorage.buildFileTree(project).getOrDefault(emptyList())
        return findFirstHtmlRelativePath(tree, "") ?: "index.html"
    }

    private fun findFirstHtmlRelativePath(nodes: List<FileNode>, prefix: String): String? {
        var firstFallback: String? = null
        for (n in nodes) {
            val rel = if (prefix.isEmpty()) n.name else "$prefix/${n.name}"
            if (n.isDirectory) {
                val childHtml = findFirstHtmlRelativePath(n.children, rel)
                if (childHtml != null && childHtml.equals("index.html", ignoreCase = true)) {
                    return childHtml
                }
                if (firstFallback == null) firstFallback = childHtml
            } else if (n.name.endsWith(".html", ignoreCase = true) || n.name.endsWith(".htm", ignoreCase = true)) {
                if (rel.equals("index.html", ignoreCase = true)) return rel
                if (firstFallback == null) firstFallback = rel
            }
        }
        return firstFallback
    }

    private fun resolveRelativePath(
        pathOrUri: String,
        fileName: String,
        project: ProjectInfo?,
        tree: List<FileNode>
    ): String {
        fun search(nodes: List<FileNode>, prefix: String): String? {
            for (n in nodes) {
                val rel = if (prefix.isEmpty()) n.name else "$prefix/${n.name}"
                if (n.pathOrUri == pathOrUri) return rel
                if (n.isDirectory) {
                    val found = search(n.children, rel)
                    if (found != null) return found
                }
            }
            return null
        }
        val fromTree = search(tree, "")
        if (fromTree != null) return fromTree

        if (project != null && !project.isSafTreeUri && !VyrionUri.isRemote(project.rootPathOrUri)) {
            val root = java.io.File(project.rootPathOrUri).canonicalPath.trimEnd('/') + "/"
            val filePath = runCatching { java.io.File(pathOrUri).canonicalPath }.getOrNull()
            if (filePath != null && filePath.startsWith(root)) {
                return filePath.removePrefix(root)
            }
        }
        return fileName
    }

    private fun collectSubtreePaths(node: FileNode): Set<String> {
        val set = HashSet<String>()
        fun walk(n: FileNode) {
            set.add(n.pathOrUri)
            n.children.forEach { walk(it) }
        }
        walk(node)
        return set
    }

    private fun cancelAllAutoSaves() {
        autoSaveJobs.values.forEach { it.cancel() }
        autoSaveJobs.clear()
    }

    fun setWebPreviewEntry(relativePath: String) {
        _uiState.update {
            it.copy(
                webPreviewEntryRelativePath = relativePath,
                webPreviewReloadNonce = it.webPreviewReloadNonce + 1
            )
        }
    }

    fun triggerWebPreviewReload() {
        _uiState.update { it.copy(webPreviewReloadNonce = it.webPreviewReloadNonce + 1) }
    }

    fun toggleExplorerVisible() {
        _uiState.update { it.copy(isExplorerVisible = !it.isExplorerVisible) }
    }

    fun setExplorerVisible(visible: Boolean) {
        _uiState.update { it.copy(isExplorerVisible = visible) }
    }

    fun setConsoleDrawerOpen(open: Boolean) {
        _uiState.update { it.copy(isConsoleDrawerOpen = open) }
    }

    fun setInFileSearchVisible(visible: Boolean) {
        _uiState.update { it.copy(isInFileSearchVisible = visible) }
        if (!visible) editorController.stopSearch()
    }

    fun logConsole(level: ConsoleLevel, source: String, message: String, tabId: String? = null) {
        val entry = ConsoleEntry(
            id = ++consoleIdCounter,
            timestamp = timeFormat.format(Date()),
            level = level,
            source = source,
            message = message,
            tabId = tabId
        )
        _uiState.update { state ->
            val capped = (state.consoleEntries + entry).takeLast(500)
            state.copy(consoleEntries = capped)
        }
    }

    fun clearConsole() {
        _uiState.update { it.copy(consoleEntries = emptyList()) }
    }

    // Settings updates
    fun setThemeMode(mode: AppThemeMode) = updatePref { it.copy(themeMode = mode) }
    fun setEditorTheme(preset: EditorThemePreset) = updatePref { it.copy(editorTheme = preset) }
    fun setFontSize(sizeSp: Float) = updatePref { it.copy(fontSizeSp = sizeSp.coerceIn(10f, 26f)) }
    fun setFontFamily(family: EditorFontFamily) = updatePref { it.copy(fontFamily = family) }
    fun setLineSpacing(multiplier: Float) = updatePref { it.copy(lineSpacingMultiplier = multiplier.coerceIn(1.0f, 2.0f)) }
    fun setTabWidth(width: Int) = updatePref { it.copy(tabWidth = if (width == 2) 2 else 4) }
    fun setWordWrap(enabled: Boolean) = updatePref { it.copy(wordWrap = enabled) }
    fun setShowLineNumbers(enabled: Boolean) = updatePref { it.copy(showLineNumbers = enabled) }
    fun setHighlightCurrentLine(enabled: Boolean) = updatePref { it.copy(highlightCurrentLine = enabled) }
    fun setIndentGuidesEnabled(enabled: Boolean) = updatePref { it.copy(indentGuidesEnabled = enabled) }
    fun setAutoSaveEnabled(enabled: Boolean) = updatePref { it.copy(autoSaveEnabled = enabled) }
    fun setShowCodingKeyboardBar(enabled: Boolean) = updatePref { it.copy(showCodingKeyboardBar = enabled) }
    fun setHighlightColorHex(hex: String) = updatePref { it.copy(highlightColorHex = hex) }
    fun setDiscordPresenceEnabled(enabled: Boolean) = updatePref { it.copy(discordPresenceEnabled = enabled) }
    fun setDiscordShowProjectName(show: Boolean) = updatePref { it.copy(discordShowProjectName = show) }
    fun setDiscordShowLanguage(show: Boolean) = updatePref { it.copy(discordShowLanguage = show) }
    fun setDiscordShowFileName(show: Boolean) = updatePref { it.copy(discordShowFileName = show) }

    private fun updatePref(block: (IdePreferences) -> IdePreferences) {
        viewModelScope.launch { prefsRepo.updatePreferences(block) }
    }

    private suspend fun updateRecentProjects(project: ProjectInfo) {
        prefsRepo.updatePreferences { prefs ->
            val filtered = prefs.recentProjects.filterNot { it.id == project.id }
            prefs.copy(
                activeProjectId = project.id,
                recentProjects = (listOf(project) + filtered).take(12)
            )
        }
    }

    private fun EditorTab.toPersistedRef(): PersistedTabRef {
        val draft = if (isDirty && content.length <= 512_000) content else null
        return PersistedTabRef(
            filePathOrUri = filePathOrUri,
            isSafUri = isSafUri,
            fileName = fileName,
            cursorLine = cursorLine,
            cursorColumn = cursorColumn,
            draftContent = draft
        )
    }

    private suspend fun persistOpenTabsAndRecent(openedTab: EditorTab) {
        val state = _uiState.value
        val recentRef = PersistedTabRef(openedTab.filePathOrUri, openedTab.isSafUri, openedTab.fileName)
        prefsRepo.updatePreferences { prefs ->
            val recent = (listOf(recentRef) + prefs.recentFilePaths.filterNot { it.filePathOrUri == recentRef.filePathOrUri })
                .take(15)
            prefs.copy(
                activeProjectId = state.activeProject?.id ?: prefs.activeProjectId,
                recentFilePaths = recent,
                openTabs = state.openTabs.map { it.toPersistedRef() },
                activeTabPath = state.activeTabId
            )
        }
    }

    private suspend fun persistCurrentOpenTabsSnapshot() {
        val state = _uiState.value
        prefsRepo.updatePreferences { prefs ->
            prefs.copy(
                activeProjectId = state.activeProject?.id ?: prefs.activeProjectId,
                openTabs = state.openTabs.map { it.toPersistedRef() },
                activeTabPath = state.activeTabId
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Vyrion: hubs remotos en tiempo real
    // ---------------------------------------------------------------------------------------------

    /** Los hubs remotos son scripts en producción: solo se publican solos si lo activas en Ajustes. */
    private fun canAutoSave(tabId: String): Boolean =
        _preferences.value.autoSaveEnabled && (!VyrionUri.isRemote(tabId) || vyrion.autoPush)

    private fun vyrionProject() = ProjectInfo(
        id = VyrionUri.ROOT,
        name = "Vyrion Hubs (remoto)",
        rootPathOrUri = VyrionUri.ROOT,
        isSafTreeUri = false,
        lastModified = System.currentTimeMillis(),
        fileCount = vyrion.state.value.hubs.size,
        primaryLanguageName = LanguageId.LUA.displayName
    )

    private fun startVyrionCollectors() {
        // Aparece/desaparece el proyecto remoto y se refresca su árbol cuando cambia la lista.
        viewModelScope.launch {
            vyrion.state
                .map { st -> st.isConnected to st.hubs.joinToString("|") { h -> "${h.filename}:${h.size}" } }
                .distinctUntilChanged()
                .collect { (connected, _) -> onVyrionListChanged(connected) }
        }
        // Cambios hechos por otros editores sobre hubs que tienes abiertos.
        viewModelScope.launch {
            vyrion.events.collect { ev ->
                if (ev is HubEvent.Updated) onRemoteHubUpdated(ev)
            }
        }
        // Presencia: avisa a los demás de qué hub estás editando.
        viewModelScope.launch {
            combine(
                _uiState
                    .map { st -> st.activeTab?.filePathOrUri?.takeIf { VyrionUri.isRemote(it) }?.let { VyrionUri.hubName(it) } }
                    .distinctUntilChanged(),
                vyrionForeground,
                vyrion.state.map { it.isConnected }.distinctUntilChanged()
            ) { hub, foreground, connected -> if (foreground && connected) hub else null }
                .distinctUntilChanged()
                .collect { vyrion.setActiveHub(it) }
        }
    }

    private suspend fun onVyrionListChanged(connected: Boolean) {
        if (connected) {
            val project = vyrionProject()
            _uiState.update { s ->
                s.copy(projects = s.projects.filterNot { VyrionUri.isRemote(it.rootPathOrUri) } + project)
            }
            val active = _uiState.value.activeProject
            if (active != null && VyrionUri.isRemote(active.rootPathOrUri)) {
                _uiState.update { it.copy(activeProject = project) }
                loadProjectTree(project)
            }
        } else {
            _uiState.update { s ->
                val activeRemote = s.activeProject?.let { VyrionUri.isRemote(it.rootPathOrUri) } == true
                s.copy(
                    projects = s.projects.filterNot { VyrionUri.isRemote(it.rootPathOrUri) },
                    activeProject = if (activeRemote) null else s.activeProject,
                    fileTree = if (activeRemote) emptyList() else s.fileTree
                )
            }
        }
    }

    private suspend fun onRemoteHubUpdated(ev: HubEvent.Updated) {
        val id = VyrionUri.forHub(ev.filename)
        val tab = _uiState.value.openTabs.firstOrNull { it.id == id } ?: return
        val who = ev.updatedBy ?: "otro editor"
        if (tab.isDirty) {
            _statusMessages.emit("${ev.filename} cambió en el servidor ($who). Tienes cambios sin guardar: al guardar elegirás qué versión conservar.")
            return
        }
        fileStorage.readFileContent(id, false).onSuccess { fresh ->
            val current = _uiState.value.openTabs.firstOrNull { it.id == id } ?: return@onSuccess
            if (!current.isDirty && current.content != fresh.content) {
                applyRemoteContentToTab(id, fresh.content)
                _statusMessages.emit("${ev.filename} actualizado por $who")
            }
        }
    }

    /** Reemplaza el contenido de una pestaña con lo que hay en el servidor (queda sin cambios pendientes). */
    private fun applyRemoteContentToTab(tabId: String, newText: String) {
        autoSaveJobs.remove(tabId)?.cancel()
        tabHistories[tabId] = TabEditHistory(newText)
        _uiState.update { state ->
            val updated = state.openTabs.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(content = newText, savedContent = newText, externalRevision = tab.externalRevision + 1)
                } else {
                    tab
                }
            }
            val active = updated.firstOrNull { it.id == state.activeTabId }
            state.copy(
                openTabs = updated,
                saveState = if (active?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED
            )
        }
        scheduleSnapshotPersistence()
    }

    fun connectVyrion(url: String, token: String, remember: Boolean) {
        viewModelScope.launch {
            vyrion.connect(url, token, remember)
                .onSuccess {
                    val count = vyrion.state.value.hubs.size
                    logConsole(ConsoleLevel.SUCCESS, "Vyrion", "Conectado al backend ($count hubs).")
                    _statusMessages.emit("Vyrion conectado ($count hubs)")
                }
                .onFailure { err -> notifyError("No se pudo conectar a Vyrion", err) }
        }
    }

    fun disconnectVyrion(forgetToken: Boolean) {
        vyrion.disconnect(forgetToken)
        logConsole(ConsoleLevel.INFO, "Vyrion", "Desconectado del backend.")
    }

    fun setVyrionAutoPush(enabled: Boolean) = vyrion.setAutoPush(enabled)

    /** Abre el explorador sobre los hubs remotos (sin abrir ningún archivo). */
    fun openVyrionHubs(onOpened: () -> Unit = {}) {
        viewModelScope.launch {
            if (!vyrion.state.value.isConnected) {
                _statusMessages.emit("Conecta Vyrion primero en Ajustes.")
                return@launch
            }
            vyrion.refreshList()
            openProjectInternal(vyrionProject(), closeExistingTabs = false)
            onOpened()
        }
    }

    fun resolveVyrionConflictLoadServer() {
        val c = _vyrionConflict.value ?: return
        _vyrionConflict.value = null
        vyrion.acceptServerVersion(c.filename, c.serverVersion)
        applyRemoteContentToTab(c.tabId, c.serverContent)
    }

    fun resolveVyrionConflictOverwrite() {
        val c = _vyrionConflict.value ?: return
        _vyrionConflict.value = null
        viewModelScope.launch {
            val tab = _uiState.value.openTabs.firstOrNull { it.id == c.tabId } ?: return@launch
            val toSave = tab.content
            _uiState.update { it.copy(saveState = SaveState.SAVING) }
            vyrion.forceWrite(c.filename, toSave)
                .onSuccess {
                    _uiState.update { state ->
                        val tabs = state.openTabs.map { if (it.id == c.tabId) it.copy(savedContent = toSave) else it }
                        val active = tabs.firstOrNull { it.id == state.activeTabId }
                        state.copy(
                            openTabs = tabs,
                            saveState = if (active?.isDirty == true) SaveState.UNSAVED else SaveState.SAVED
                        )
                    }
                    persistCurrentOpenTabsSnapshot()
                    _statusMessages.emit("Guardado en el servidor: ${c.filename}")
                }
                .onFailure { err ->
                    _uiState.update { it.copy(saveState = SaveState.ERROR) }
                    notifyError("Error guardando ${c.filename}", err)
                }
        }
    }

    fun dismissVyrionConflict() {
        _vyrionConflict.value = null
    }

    // ---- Pantalla «Servidores»: publicar, borrar y proteger hubs ----------------------------------

    private fun runVyrionAdmin(
        okMessage: String,
        onResult: (VyrionAdminResult) -> Unit,
        block: suspend () -> Result<Unit>
    ) {
        viewModelScope.launch {
            val result = block().fold(
                onSuccess = { VyrionAdminResult.Ok(okMessage) },
                onFailure = { err ->
                    if (err is VyrionElevationRequiredException) VyrionAdminResult.NeedsElevation
                    else VyrionAdminResult.Failed(err.message ?: "Error desconocido")
                }
            )
            when (result) {
                is VyrionAdminResult.Ok -> _statusMessages.emit(result.message)
                is VyrionAdminResult.Failed -> _statusMessages.emit("Vyrion: ${result.message}")
                VyrionAdminResult.NeedsElevation -> Unit
            }
            onResult(result)
        }
    }

    fun vyrionCreateHub(name: String, content: String, onResult: (VyrionAdminResult) -> Unit) =
        runVyrionAdmin("Hub publicado: $name", onResult) { vyrion.createHub(name, content) }

    fun vyrionDeleteHub(name: String, onResult: (VyrionAdminResult) -> Unit) =
        runVyrionAdmin("Hub eliminado: $name", onResult) {
            val result = vyrion.deleteHub(name)
            if (result.isSuccess) closeTab(VyrionUri.forHub(name))
            result
        }

    fun vyrionSetProtected(name: String, protect: Boolean, onResult: (VyrionAdminResult) -> Unit) =
        runVyrionAdmin(if (protect) "Protección activada: $name" else "Protección quitada: $name", onResult) {
            vyrion.setProtected(name, protect)
        }

    fun vyrionElevate(token: String, onResult: (VyrionAdminResult) -> Unit) =
        runVyrionAdmin("Modo administrador activado", onResult) { vyrion.elevate(token) }

    fun vyrionLeaveElevation() = vyrion.leaveElevation()

    fun vyrionRefresh() {
        viewModelScope.launch { vyrion.refreshList() }
    }

    /** Lee un archivo del teléfono (para publicarlo como hub). Devuelve nombre y texto, o null si falla. */
    fun readTextFile(uri: Uri, onResult: (name: String?, text: String?) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val name = displayNameOf(uri)
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("No se pudo abrir el archivo.")
                    name to String(bytes, Charsets.UTF_8)
                }.getOrNull()
            }
            onResult(loaded?.first, loaded?.second)
        }
    }

    /** Abre un hub remoto en el editor (conectando el explorador a los hubs si hace falta). */
    fun openVyrionHub(filename: String, onOpened: () -> Unit = {}) {
        viewModelScope.launch {
            val active = _uiState.value.activeProject
            if (active == null || !VyrionUri.isRemote(active.rootPathOrUri)) {
                openProjectInternal(vyrionProject(), closeExistingTabs = false)
            }
            openFileInternal(
                pathOrUri = VyrionUri.forHub(filename),
                isSafUri = false,
                fileName = filename,
                jumpToLine = null,
                jumpToCol = 1,
                persistTabs = true
            )
            onOpened()
        }
    }

    // ---- «Abrir con» desde otras apps (txt, lua, html…) -------------------------------------------

    private val _openEditorRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** Se emite cuando otra app pide abrir un archivo: la UI debe mostrar el editor. */
    val openEditorRequests: SharedFlow<Unit> = _openEditorRequests.asSharedFlow()

    private fun displayNameOf(uri: Uri): String {
        val app = getApplication<Application>()
        val fromProvider = runCatching {
            app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }
        }.getOrNull()
        return fromProvider ?: uri.lastPathSegment?.substringAfterLast('/') ?: "archivo.txt"
    }

    fun openExternalFile(uri: Uri) {
        viewModelScope.launch {
            // Esperar a que termine la restauración inicial para que no cambie la pestaña activa después.
            withTimeoutOrNull(10_000L) { bootstrapDone.await() }
            val app = getApplication<Application>()
            val name = withContext(Dispatchers.IO) { displayNameOf(uri) }
            if (uri.scheme == "content") {
                // Si la app de origen ofrece permiso persistente, se conserva (para reabrir tras reiniciar).
                runCatching {
                    app.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
            }
            openFileInternal(
                pathOrUri = if (uri.scheme == "file") (uri.path ?: uri.toString()) else uri.toString(),
                isSafUri = uri.scheme != "file",
                fileName = name,
                jumpToLine = null,
                jumpToCol = 1,
                persistTabs = true
            )
            _openEditorRequests.emit(Unit)
        }
    }

    private fun notifyError(prefix: String, error: Throwable) {
        val msg = "$prefix: ${error.message ?: "Error desconocido"}"
        logConsole(ConsoleLevel.ERROR, "Sistema", msg)
        viewModelScope.launch { _statusMessages.emit(msg) }
    }
}
