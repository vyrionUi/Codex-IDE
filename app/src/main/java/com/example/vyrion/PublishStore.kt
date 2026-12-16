package com.example.vyrion

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Destinos donde se puede publicar un archivo como enlace raw. */
enum class PublishTarget(val id: String, val label: String) {
    GITHUB_REPO("github_repo", "GitHub (repositorio)"),
    GITHUB_GIST("github_gist", "GitHub Gist (secreto)"),
    PASTEFY("pastefy", "Pastefy (no listado)"),
    BACKEND("backend", "Backend Vyrion");

    companion object {
        fun from(id: String?): PublishTarget? {
            val wanted = id?.trim()?.lowercase()
            return entries.firstOrNull { it.id == wanted }
        }
    }
}

/** Un archivo publicado: permite actualizarlo en el mismo enlace y copiar raw / loadstring con un toque. */
data class Publication(
    val id: String,
    val target: PublishTarget,
    val project: String,
    val path: String,
    val name: String,
    val remoteId: String,
    val rawUrl: String,
    val webUrl: String,
    val updatedAt: Long,
) {
    val loadstring: String get() = "loadstring(game:HttpGet(\"$rawUrl\"))()"
}

data class PublishUiState(
    val allowClaude: Boolean = false,
    val githubTokenSet: Boolean = false,
    val githubOwner: String = "",
    val githubRepo: String = "",
    val githubBranch: String = "main",
    val pastefyKeySet: Boolean = false,
    val publications: List<Publication> = emptyList(),
    /** Publicación que se está actualizando desde la UI. */
    val busyId: String? = null,
    val message: String? = null,
)

sealed interface PublishAction {
    data class SetAllowClaude(val value: Boolean) : PublishAction
    /** token null o vacío = conservar el guardado. */
    data class SaveGithub(val token: String?, val owner: String, val repo: String, val branch: String) : PublishAction
    data object ClearGithubToken : PublishAction
    data class SavePastefy(val key: String?) : PublishAction
    data object ClearPastefyKey : PublishAction
    data class Remove(val id: String) : PublishAction
    data class Republish(val id: String) : PublishAction
}

/**
 * Ajustes y lista de publicaciones. Los tokens (GitHub, Pastefy) se guardan cifrados con el Keystore
 * y nunca salen del teléfono: Claude solo recibe el enlace resultante.
 */
class PublishStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("codex_publish", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<PublishUiState> = _state.asStateFlow()

    private fun load() = PublishUiState(
        allowClaude = sp.getBoolean(K_ALLOW, false),
        githubTokenSet = sp.contains(K_GH_TOKEN),
        githubOwner = sp.getString(K_GH_OWNER, "") ?: "",
        githubRepo = sp.getString(K_GH_REPO, "") ?: "",
        githubBranch = sp.getString(K_GH_BRANCH, "main") ?: "main",
        pastefyKeySet = sp.contains(K_PF_KEY),
        publications = readPublications(),
    )

    fun githubToken(): String? = sp.getString(K_GH_TOKEN, null)?.let { SecretBox.decrypt(it) }
    fun pastefyKey(): String? = sp.getString(K_PF_KEY, null)?.let { SecretBox.decrypt(it) }

    fun setAllowClaude(value: Boolean) {
        sp.edit().putBoolean(K_ALLOW, value).apply()
        _state.update { it.copy(allowClaude = value) }
    }

    fun saveGithub(token: String?, owner: String, repo: String, branch: String) {
        val e = sp.edit()
            .putString(K_GH_OWNER, owner)
            .putString(K_GH_REPO, repo)
            .putString(K_GH_BRANCH, branch)
        if (!token.isNullOrBlank()) e.putString(K_GH_TOKEN, SecretBox.encrypt(token.trim()))
        e.apply()
        _state.update {
            it.copy(
                githubOwner = owner, githubRepo = repo, githubBranch = branch,
                githubTokenSet = sp.contains(K_GH_TOKEN),
            )
        }
    }

    fun clearGithubToken() {
        sp.edit().remove(K_GH_TOKEN).apply()
        _state.update { it.copy(githubTokenSet = false) }
    }

    fun savePastefy(key: String?) {
        if (!key.isNullOrBlank()) sp.edit().putString(K_PF_KEY, SecretBox.encrypt(key.trim())).apply()
        _state.update { it.copy(pastefyKeySet = sp.contains(K_PF_KEY)) }
    }

    fun clearPastefyKey() {
        sp.edit().remove(K_PF_KEY).apply()
        _state.update { it.copy(pastefyKeySet = false) }
    }

    fun publications(): List<Publication> = _state.value.publications

    fun find(target: PublishTarget, project: String, path: String, name: String): Publication? =
        _state.value.publications.firstOrNull {
            it.target == target && it.project == project && it.path == path && it.name == name
        }

    fun upsert(p: Publication) {
        val list = _state.value.publications.filterNot { it.id == p.id } + p
        persist(list.sortedByDescending { it.updatedAt })
    }

    fun remove(id: String) = persist(_state.value.publications.filterNot { it.id == id })

    fun setBusy(id: String?) = _state.update { it.copy(busyId = id) }
    fun setMessage(text: String?) = _state.update { it.copy(message = text) }

    private fun persist(list: List<Publication>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id).put("target", p.target.id).put("project", p.project)
                    .put("path", p.path).put("name", p.name).put("remoteId", p.remoteId)
                    .put("rawUrl", p.rawUrl).put("webUrl", p.webUrl).put("updatedAt", p.updatedAt)
            )
        }
        sp.edit().putString(K_PUBS, arr.toString()).apply()
        _state.update { it.copy(publications = list) }
    }

    private fun readPublications(): List<Publication> {
        val raw = sp.getString(K_PUBS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val target = PublishTarget.from(o.optString("target")) ?: return@mapNotNull null
                Publication(
                    id = o.optString("id"), target = target, project = o.optString("project"),
                    path = o.optString("path"), name = o.optString("name"), remoteId = o.optString("remoteId"),
                    rawUrl = o.optString("rawUrl"), webUrl = o.optString("webUrl"), updatedAt = o.optLong("updatedAt"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val K_ALLOW = "allow_claude"
        const val K_GH_TOKEN = "gh_token_enc"
        const val K_GH_OWNER = "gh_owner"
        const val K_GH_REPO = "gh_repo"
        const val K_GH_BRANCH = "gh_branch"
        const val K_PF_KEY = "pf_key_enc"
        const val K_PUBS = "publications"
    }
}
