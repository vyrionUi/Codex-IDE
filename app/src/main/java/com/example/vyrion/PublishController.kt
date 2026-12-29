package com.example.vyrion

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Une el almacén, el publicador y las acciones de la pantalla de Ajustes → Publicar. */
class PublishController(
    context: Context,
    private val scope: CoroutineScope,
    files: ProjectFiles,
    private val connection: VyrionConnection,
) {
    val store = PublishStore(context)
    val publisher = Publisher(
        store = store,
        files = files,
        backendConnected = { connection.state.value.isConnected },
        backendPublish = { filename, content -> connection.publishHub(filename, content) },
    )
    val state: StateFlow<PublishUiState> = store.state

    private val ownerRepo = Regex("^[A-Za-z0-9._-]*$")
    private val branchName = Regex("^[A-Za-z0-9._/-]+$")

    fun publishFile(path: String, content: String, target: PublishTarget) {
        if (store.state.value.busyId != null) return
        store.setBusy(target.id)
        store.setMessage(null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching { publisher.publishOpenFile(path, content, target.id) }
            store.setMessage(result.getOrElse { it.message ?: "No se pudo publicar." })
            store.setBusy(null)
        }
    }

    fun handle(action: PublishAction) {
        when (action) {
            is PublishAction.SetAllowClaude -> store.setAllowClaude(action.value)
            is PublishAction.SaveGithub -> {
                val owner = action.owner.trim()
                val repo = action.repo.trim()
                val branch = action.branch.trim().ifEmpty { "main" }
                if (!ownerRepo.matches(owner) || !ownerRepo.matches(repo) || !branchName.matches(branch)) {
                    store.setMessage("Usuario, repositorio o rama no válidos (solo letras, números, . _ - y / en la rama).")
                } else {
                    store.saveGithub(action.token, owner, repo, branch)
                    store.setMessage("Ajustes de GitHub guardados.")
                }
            }
            PublishAction.ClearGithubToken -> { store.clearGithubToken(); store.setMessage("Token de GitHub eliminado.") }
            is PublishAction.SavePastefy -> {
                if (action.key.isNullOrBlank()) store.setMessage("Escribe la API key de Pastefy.")
                else { store.savePastefy(action.key); store.setMessage("API key de Pastefy guardada.") }
            }
            PublishAction.ClearPastefyKey -> { store.clearPastefyKey(); store.setMessage("API key de Pastefy eliminada.") }
            is PublishAction.Remove -> store.remove(action.id)
            is PublishAction.Republish -> {
                if (store.state.value.busyId != null) return
                scope.launch(Dispatchers.IO) {
                    store.setBusy(action.id)
                    store.setMessage(null)
                    val result = runCatching { publisher.republish(action.id) }
                    store.setMessage(
                        result.fold(
                            onSuccess = { it.lineSequence().firstOrNull().orEmpty() },
                            onFailure = { it.message ?: "No se pudo actualizar." },
                        )
                    )
                    store.setBusy(null)
                }
            }
        }
    }
}
