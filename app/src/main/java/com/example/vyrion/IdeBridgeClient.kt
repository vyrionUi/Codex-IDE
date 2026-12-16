package com.example.vyrion

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Operaciones sobre los archivos del proyecto abierto en el Explorer. Implementa esta interfaz con
 * tu modelo de archivos. Todas las rutas llegan YA validadas (relativas, sin ".." ni barras invertidas).
 * Lanza IllegalArgumentException con un mensaje legible si algo no se puede hacer.
 */
interface ProjectFiles {
    /** Nombre del proyecto abierto, o null si no hay ninguno. */
    fun activeProjectName(): String?
    fun listFiles(path: String, maxDepth: Int): String
    fun readFile(path: String, startLine: Int?, endLine: Int?): String
    /** Contenido completo y sin numerar (para publicar). */
    fun readPlain(path: String): String
    fun searchFiles(query: String, caseSensitive: Boolean): String
    fun editFile(path: String, oldText: String, newText: String, replaceAll: Boolean): String
    fun writeFile(path: String, content: String, overwrite: Boolean): String
    fun createDirectory(path: String): String
    fun renamePath(path: String, newName: String): String
}

/** Mismas reglas que el servidor (mcpRelay.ts). Defensa en profundidad: el teléfono no confía en el backend. */
object BridgeGuard {
    private const val BAD_PATH = "Ruta no válida: debe ser relativa al proyecto, sin \"..\" ni barras invertidas."
    private val protectedName = Regex("^keysystem(_obfuscated)?\\.lua$")
    private val windowsDrive = Regex("^[A-Za-z]:")

    fun safePath(p: String, allowEmpty: Boolean = false): String {
        if (p.isEmpty()) {
            if (allowEmpty) return ""
            throw IllegalArgumentException("Falta la ruta.")
        }
        if (p.length > 260 || p.any { it.code < 0x20 || it == '\\' } || p.startsWith("/") || windowsDrive.containsMatchIn(p)) {
            throw IllegalArgumentException(BAD_PATH)
        }
        val parts = p.split("/").filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.any { it == "." || it == ".." }) throw IllegalArgumentException(BAD_PATH)
        return parts.joinToString("/")
    }

    /** Los nombres del loader no se escriben, editan, renombran ni se crean como carpeta desde Claude. */
    fun assertWritable(path: String) {
        val base = path.substringAfterLast('/').lowercase()
        val normalized = if (base.endsWith(".lua")) base else "$base.lua"
        if (protectedName.matches(normalized)) {
            throw IllegalArgumentException("Este archivo es de solo lectura para CodeX IDE (loader).")
        }
    }
}

/**
 * Puente MCP del teléfono: abre un SSE de salida al backend, recibe "tool-request" y responde
 * con POST /api/ide/bridge/respond. Reconecta solo con backoff; si caduca la sesión IDE, la renueva.
 *
 * @param session devuelve un Bearer de sesión IDE válido (p. ej. el ensureSession de VyrionHubClient).
 * @param allowWrites se consulta en cada conexión: si es false, el puente se abre en modo solo lectura.
 */
class IdeBridgeClient(
    private val baseUrl: String,
    private val session: suspend () -> String,
    /** Sesión nueva (login) tras un 401. Por defecto, la misma que [session]. */
    private val renew: suspend () -> String = session,
    private val files: ProjectFiles,
    private val allowWrites: () -> Boolean,
    /** Publicación (raw/loadstring). Null = herramientas de publicación no disponibles. */
    private val publisher: PublishTools? = null,
    private val allowPublish: () -> Boolean = { false },
    private val onStatus: (String) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var job: Job? = null

    private val writeTools = setOf("edit_file", "write_file", "create_directory", "rename_path")

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) { runLoop() }
    }

    fun stop() {
        job?.cancel()
        job = null
        onStatus("Desconectado de Claude.")
    }

    private suspend fun runLoop() {
        var backoff = 1_000L
        var renewNext = false
        while (currentCoroutineContext().isActive) {
            try {
                val token = if (renewNext) renew() else session()
                renewNext = false
                streamOnce(token)
                backoff = 1_000L // conexión normal cerrada (p. ej. caducó la sesión): reconectar ya
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 401 = sesión IDE caducada: la próxima vez se pide una nueva.
                if (e.message?.contains("HTTP 401") == true) renewNext = true
                onStatus("Puente con Claude: ${e.message ?: "error"}. Reintentando…")
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30_000L)
            }
        }
    }

    private suspend fun streamOnce(token: String) {
        val rw = allowWrites()
        val conn = (URL("$baseUrl/api/ide/bridge/stream?mode=${if (rw) "rw" else "ro"}").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "text/event-stream")
            connectTimeout = 15_000
            readTimeout = 0 // stream largo; el servidor manda keep-alive cada 20 s
        }
        withContext(Dispatchers.IO) {
            conn.connect()
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            onStatus(if (rw) "Claude conectado (lectura y escritura)" else "Claude conectado (solo lectura)")
            conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                var event = ""
                val data = StringBuilder()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    when {
                        line.isEmpty() -> {
                            if (event == "tool-request" && data.isNotEmpty()) {
                                handleRequest(data.toString(), rw, token)
                            }
                            event = ""
                            data.setLength(0)
                        }
                        line.startsWith("event:") -> event = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> data.append(line.removePrefix("data:").trim())
                    }
                }
            }
        }
        conn.disconnect()
    }

    private suspend fun handleRequest(raw: String, rw: Boolean, token: String) {
        val msg = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        val id = msg["id"]?.jsonPrimitive?.contentOrNull ?: return
        val tool = msg["tool"]?.jsonPrimitive?.contentOrNull ?: ""
        val args = msg["args"] as? JsonObject ?: JsonObject(emptyMap())

        val reply = try {
            if (tool in writeTools && !rw) {
                throw IllegalArgumentException("CodeX IDE está en modo solo lectura: no se pueden modificar archivos desde Claude.")
            }
            buildJsonObject {
                put("id", id)
                put("ok", true)
                put("result", execute(tool, args))
            }
        } catch (e: IllegalArgumentException) {
            buildJsonObject { put("id", id); put("ok", false); put("error", e.message ?: "Petición no válida.") }
        } catch (e: Exception) {
            buildJsonObject { put("id", id); put("ok", false); put("error", "Error en el teléfono: ${e.message ?: e.javaClass.simpleName}") }
        }
        respond(token, reply.toString())
    }

    private fun execute(tool: String, a: JsonObject): String = when (tool) {
        "list_files" -> files.listFiles(
            BridgeGuard.safePath(a.str("path") ?: "", allowEmpty = true),
            a.int("max_depth")?.coerceIn(1, 8) ?: 4,
        )
        "read_file" -> {
            val s = a.int("start_line")
            val e = a.int("end_line")
            require(s == null || e == null || s <= e) { "start_line no puede ser mayor que end_line." }
            files.readFile(BridgeGuard.safePath(a.str("path") ?: ""), s, e)
        }
        "search_files" -> {
            val q = a.str("query")
            require(!q.isNullOrEmpty() && q.length <= 200) { "Búsqueda no válida (1-200 caracteres)." }
            files.searchFiles(q, a.bool("case_sensitive") == true)
        }
        "edit_file" -> {
            val p = BridgeGuard.safePath(a.str("path") ?: "")
            BridgeGuard.assertWritable(p)
            val old = a.str("old_text")
            require(!old.isNullOrEmpty()) { "old_text no válido." }
            files.editFile(p, old, a.str("new_text") ?: "", a.bool("replace_all") == true)
        }
        "write_file" -> {
            val p = BridgeGuard.safePath(a.str("path") ?: "")
            BridgeGuard.assertWritable(p)
            files.writeFile(p, a.str("content") ?: "", a.bool("overwrite") == true)
        }
        "create_directory" -> {
            val p = BridgeGuard.safePath(a.str("path") ?: "")
            BridgeGuard.assertWritable(p)
            files.createDirectory(p)
        }
        "rename_path" -> {
            val p = BridgeGuard.safePath(a.str("path") ?: "")
            BridgeGuard.assertWritable(p)
            val n = a.str("new_name")
            require(!n.isNullOrEmpty() && n.length <= 100 && n != "." && n != ".." && n.none { it == '/' || it == '\\' || it.code < 0x20 }) {
                "new_name no válido (sin / ni \\, máximo 100 caracteres)."
            }
            BridgeGuard.assertWritable(n)
            files.renamePath(p, n)
        }
        "publish_file" -> {
            require(allowPublish()) { "La publicación está desactivada. Actívala en CodeX IDE → Ajustes → Publicar." }
            val pub = publisher ?: throw IllegalArgumentException("La publicación no está disponible.")
            pub.publish(BridgeGuard.safePath(a.str("path") ?: ""), a.str("target"), a.str("name"))
        }
        "list_publications" -> publisher?.listPublications() ?: "No hay publicaciones todavía."
        else -> throw IllegalArgumentException("Herramienta desconocida.")
    }

    /** Responde con el MISMO token que abrió el stream: el servidor liga la respuesta a esa sesión. */
    private suspend fun respond(token: String, body: String) {
        withContext(Dispatchers.IO) {
            val conn = (URL("$baseUrl/api/ide/bridge/respond").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $token")
                connectTimeout = 15_000
                readTimeout = 15_000
            }
            conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            conn.responseCode // fuerza el envío; la respuesta no aporta nada más
            conn.disconnect()
        }
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
}
