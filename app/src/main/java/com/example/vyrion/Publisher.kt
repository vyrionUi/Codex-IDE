package com.example.vyrion

import android.util.Base64
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/** Lo que el puente MCP expone a Claude para publicar (ver IdeBridgeClient). */
interface PublishTools {
    fun publish(path: String, target: String?, name: String?): String
    fun listPublications(): String
}

/**
 * Publica archivos del proyecto como enlace raw y los actualiza en el mismo enlace.
 * Todas las llamadas son bloqueantes: usar solo desde hilos de IO (el puente y los botones ya lo hacen).
 * Los tokens se leen del almacén cifrado y no aparecen en ningún mensaje ni log.
 */
class Publisher(
    private val store: PublishStore,
    private val files: ProjectFiles,
    private val backendConnected: () -> Boolean,
    private val backendPublish: suspend (filename: String, content: String) -> String,
) : PublishTools {

    private class Http(val code: Int, val body: String)
    private class Outcome(val remoteId: String, val rawUrl: String, val webUrl: String, val warning: String?)
    private class Published(val publication: Publication, val created: Boolean, val warning: String?)

    override fun listPublications(): String {
        val all = store.publications()
        if (all.isEmpty()) return "No hay publicaciones todavía."
        return all.joinToString("\n") { p ->
            "- ${p.name} · ${p.target.label} · ${p.project}/${p.path}\n  raw: ${p.rawUrl}"
        }
    }

    override fun publish(path: String, target: String?, name: String?): String {
        val project = files.activeProjectName()
            ?: throw IllegalArgumentException("No hay ningún proyecto abierto en CodeX IDE.")
        return describe(publishContent(project, path, files.readPlain(path), target, name))
    }

    fun currentProject(): String? = files.activeProjectName()

    /** Botón «Publicar» del editor: usa el texto abierto, aunque no esté guardado. */
    fun publishOpenFile(path: String, content: String, target: String): String {
        val project = currentProject() ?: throw IllegalArgumentException("No hay ningún proyecto abierto.")
        return describe(publishContent(project, path, content, target, null))
    }

    /** Botón «Actualizar» de la UI: vuelve a leer el archivo y actualiza el mismo enlace. */
    fun republish(id: String): String {
        val p = store.publications().firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("La publicación ya no existe.")
        require(files.activeProjectName() == p.project) { "Abre el proyecto «${p.project}» para actualizar esta publicación." }
        return describe(publishContent(p.project, p.path, files.readPlain(p.path), p.target.id, p.name))
    }

    private fun describe(r: Published): String {
        val p = r.publication
        val lines = mutableListOf(
            "${if (r.created) "Publicado" else "Actualizado"} en ${p.target.label}: ${p.name}",
            "Raw: ${p.rawUrl}",
            "Loadstring: ${p.loadstring}",
            "Enlace web: ${p.webUrl}",
        )
        r.warning?.let { lines += "Aviso: $it" }
        return lines.joinToString("\n")
    }

    private fun publishContent(project: String, path: String, content: String, targetId: String?, nameParam: String?): Published {
        require(content.isNotBlank()) { "El archivo está vacío." }
        require(content.length <= MAX_CHARS) { "El archivo supera 1 MB; no se publica." }
        val target = resolveTarget(targetId)
        val name = cleanName(nameParam ?: path.substringAfterLast('/'), target)
        val existing = store.find(target, project, path, name)
        val out = when (target) {
            PublishTarget.GITHUB_REPO -> githubRepo(name, content)
            PublishTarget.GITHUB_GIST -> gist(name, content, existing)
            PublishTarget.PASTEFY -> pastefy(name, content, existing)
            PublishTarget.BACKEND -> backend(name, content)
        }
        val publication = Publication(
            id = existing?.id ?: UUID.randomUUID().toString(),
            target = target, project = project, path = path, name = name,
            remoteId = out.remoteId, rawUrl = out.rawUrl, webUrl = out.webUrl, updatedAt = System.currentTimeMillis(),
        )
        store.upsert(publication)
        return Published(publication, created = existing == null, warning = out.warning)
    }

    // ---------------------------------------------------------------- destinos

    private fun configured(): List<PublishTarget> {
        val s = store.state.value
        val gh = s.githubTokenSet
        return buildList {
            if (gh && s.githubOwner.isNotBlank() && s.githubRepo.isNotBlank()) add(PublishTarget.GITHUB_REPO)
            if (gh) add(PublishTarget.GITHUB_GIST)
            if (s.pastefyKeySet) add(PublishTarget.PASTEFY)
            if (backendConnected()) add(PublishTarget.BACKEND)
        }
    }

    private fun resolveTarget(id: String?): PublishTarget {
        val ok = configured()
        if (id.isNullOrBlank()) {
            if (ok.size == 1) return ok[0]
            throw IllegalArgumentException(
                if (ok.isEmpty()) "No hay ningún destino configurado. Configura GitHub o Pastefy en Ajustes → Publicar, o conecta con tu servidor Vyrion."
                else "Indica target. Disponibles: ${ok.joinToString { it.id }}."
            )
        }
        val t = PublishTarget.from(id)
            ?: throw IllegalArgumentException("target no válido. Opciones: ${PublishTarget.entries.joinToString { it.id }}.")
        if (t !in ok) {
            throw IllegalArgumentException(
                "El destino ${t.id} no está configurado en CodeX IDE (Ajustes → Publicar)." +
                    if (ok.isEmpty()) "" else " Disponibles: ${ok.joinToString { it.id }}."
            )
        }
        return t
    }

    private fun cleanName(raw: String, target: PublishTarget): String {
        val n = raw.trim()
        val pattern = when (target) {
            PublishTarget.GITHUB_REPO -> Regex("^[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*$")
            PublishTarget.BACKEND -> Regex("^[A-Za-z0-9 _.-]+$")
            else -> Regex("^[A-Za-z0-9_.-]+$")
        }
        require(n.length in 1..100 && pattern.matches(n) && !n.contains("..") && !n.startsWith(".") && !n.startsWith("/")) {
            "Nombre no válido «$raw»: usa letras, números, punto, guion o guion bajo (máximo 100 caracteres)."
        }
        return n
    }

    private fun githubRepo(name: String, content: String): Outcome {
        val token = store.githubToken() ?: throw IllegalArgumentException("Falta el token de GitHub (Ajustes → Publicar).")
        val s = store.state.value
        val owner = s.githubOwner.trim()
        val repo = s.githubRepo.trim()
        val branch = s.githubBranch.trim().ifEmpty { "main" }
        val h = ghHeaders(token)
        val apiBase = "https://api.github.com/repos/${enc(owner)}/${enc(repo)}"
        val filePath = name.split('/').joinToString("/") { enc(it) }
        val url = "$apiBase/contents/$filePath"

        fun currentSha(): String? {
            val r = request("GET", "$url?ref=${enc(branch)}", h)
            return when (r.code) {
                200 -> JSONObject(r.body).optString("sha").ifEmpty { null }
                404 -> null
                else -> throw ghError(r)
            }
        }
        fun body(sha: String?): String = JSONObject()
            .put("message", "Publicado desde CodeX IDE: $name")
            .put("content", Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            .put("branch", branch)
            .also { if (sha != null) it.put("sha", sha) }
            .toString()

        var r = request("PUT", url, h, body(currentSha()))
        if (r.code == 409 || r.code == 422) r = request("PUT", url, h, body(currentSha())) // la rama cambió entre medias
        if (r.code != 200 && r.code != 201) throw ghError(r)

        val isPrivate = runCatching { JSONObject(request("GET", apiBase, h).body).optBoolean("private") }.getOrDefault(false)
        val warning = if (isPrivate) "El repositorio es privado: el enlace raw no es accesible sin token y el loadstring no funcionará."
        else "GitHub cachea los enlaces raw unos 5 minutos tras cada actualización."
        return Outcome(
            remoteId = name,
            rawUrl = "https://raw.githubusercontent.com/$owner/$repo/$branch/$name",
            webUrl = "https://github.com/$owner/$repo/blob/$branch/$name",
            warning = warning,
        )
    }

    private fun gist(name: String, content: String, existing: Publication?): Outcome {
        val token = store.githubToken() ?: throw IllegalArgumentException("Falta el token de GitHub (Ajustes → Publicar).")
        val h = ghHeaders(token)
        fun filesJson() = JSONObject().put(name, JSONObject().put("content", content))
        if (existing != null) {
            val r = request("PATCH", "https://api.github.com/gists/${enc(existing.remoteId)}", h, JSONObject().put("files", filesJson()).toString())
            if (r.code == 200 || r.code == 201) {
                return Outcome(existing.remoteId, existing.rawUrl, existing.webUrl, "GitHub cachea los enlaces raw unos minutos tras actualizar.")
            }
            if (r.code != 404) throw ghError(r) // 404: el gist se borró; se crea uno nuevo
        }
        val r = request(
            "POST", "https://api.github.com/gists", h,
            JSONObject().put("description", "Publicado desde CodeX IDE").put("public", false).put("files", filesJson()).toString(),
        )
        if (r.code != 200 && r.code != 201) throw ghError(r)
        val j = JSONObject(r.body)
        val id = j.getString("id")
        val login = j.optJSONObject("owner")?.optString("login").orEmpty()
        return Outcome(
            remoteId = id,
            rawUrl = "https://gist.githubusercontent.com/$login/$id/raw/${enc(name)}",
            webUrl = j.optString("html_url"),
            warning = "Gist secreto: no sale en listados, pero cualquiera con el enlace puede verlo.",
        )
    }

    private fun pastefy(name: String, content: String, existing: Publication?): Outcome {
        val key = store.pastefyKey() ?: throw IllegalArgumentException("Falta la API key de Pastefy (Ajustes → Publicar).")
        val h = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json")
        if (existing != null) {
            val r = request("PUT", "https://pastefy.app/api/v2/paste/${enc(existing.remoteId)}", h, JSONObject().put("title", name).put("content", content).toString())
            if (r.code in 200..299) return Outcome(existing.remoteId, existing.rawUrl, existing.webUrl, null)
            if (r.code == 401 || r.code == 403) throw IllegalArgumentException("Pastefy rechazó la API key (${r.code}).")
            if (r.code != 404) throw IllegalArgumentException("Pastefy respondió ${r.code} al actualizar.")
            // 404: el paste se borró; se crea uno nuevo
        }
        val r = request(
            "POST", "https://pastefy.app/api/v2/paste", h,
            JSONObject().put("title", name).put("content", content).put("visibility", "UNLISTED").toString(),
        )
        if (r.code == 401 || r.code == 403) throw IllegalArgumentException("Pastefy rechazó la API key (${r.code}).")
        if (r.code !in 200..299) throw IllegalArgumentException("Pastefy respondió ${r.code} al crear.")
        val obj = JSONObject(r.body)
        val paste = obj.optJSONObject("paste") ?: obj
        val id = paste.optString("id").ifEmpty { throw IllegalArgumentException("Pastefy no devolvió el id del paste.") }
        return Outcome(id, "https://pastefy.app/$id/raw", "https://pastefy.app/$id", "Paste no listado: solo accede quien tenga el enlace.")
    }

    private fun backend(name: String, content: String): Outcome {
        if (!backendConnected()) throw IllegalArgumentException("No hay conexión con tu servidor Vyrion.")
        val filename = if (name.endsWith(".lua", ignoreCase = true)) name else "$name.lua"
        val raw = runBlocking { backendPublish(filename, content) }
        val warning = when (val status = probe(raw)) {
            200 -> null
            401, 403, 404 -> "El hub está guardado en el servidor, pero /raw responde $status: según VYRION_RAW_MODE los hubs solo se entregan por el loader con key, así que este enlace no es público."
            else -> "El hub está guardado, pero no se pudo comprobar el enlace raw (código $status)."
        }
        return Outcome(filename, raw, raw, warning)
    }

    // ---------------------------------------------------------------- HTTP

    private fun ghHeaders(token: String) = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to "application/vnd.github+json",
        "X-GitHub-Api-Version" to "2022-11-28",
    )

    private fun ghError(r: Http): IllegalArgumentException {
        val msg = runCatching { JSONObject(r.body).optString("message") }.getOrDefault("")
        return IllegalArgumentException(
            when (r.code) {
                401 -> "GitHub rechazó el token (401). Revísalo en Ajustes → Publicar."
                403 -> "GitHub denegó el acceso (403): $msg. El token necesita permiso de escritura (Contents para repositorios, Gists para gists)."
                404 -> "GitHub no encontró el recurso (404). Revisa usuario, repositorio y que el token tenga acceso."
                else -> "GitHub respondió ${r.code}: ${msg.ifEmpty { "error" }}"
            }
        )
    }

    private fun probe(url: String): Int = runCatching { request("HEAD", url, emptyMap()).code }.getOrDefault(-1)

    private fun request(method: String, url: String, headers: Map<String, String>, body: String? = null): Http {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "CodeX-IDE")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = if (method == "HEAD") "" else stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Http(code, text)
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private companion object {
        const val MAX_CHARS = 1_000_000
    }
}
