package com.example.vyrion

import com.example.files.FileStorageService
import com.example.model.FileNode
import com.example.model.ProjectInfo
import kotlinx.coroutines.runBlocking

/**
 * Implementa [ProjectFiles] sobre FileStorageService para el proyecto activo (local o SAF).
 * Se llama desde el hilo de red del puente MCP, por eso usa runBlocking (nunca en el hilo principal).
 * Nunca borra, y no comparte archivos de claves ni .env. Los proyectos remotos (hubs de Vyrion) se rechazan.
 */
class ProjectFilesAdapter(
    private val storage: FileStorageService,
    private val activeProject: () -> ProjectInfo?,
    /** Se invoca tras cada cambio: rutas de archivos tocados y si cambió la estructura (crear/renombrar). */
    private val onChanged: (paths: List<String>, structureChanged: Boolean) -> Unit,
) : ProjectFiles {

    private data class Dir(val pathOrUri: String, val isSafUri: Boolean)

    private val secretName = Regex("^(\\.env(\\..*)?|.*\\.(jks|keystore|p12|pem|key))$", RegexOption.IGNORE_CASE)

    override fun activeProjectName(): String? = activeProject()?.name

    private fun denySecret(path: String) {
        if (secretName.matches(path.substringAfterLast('/'))) {
            throw IllegalArgumentException("Por seguridad, CodeX IDE no comparte archivos de claves ni variables de entorno con Claude.")
        }
    }

    private fun project(): ProjectInfo {
        val p = activeProject() ?: throw IllegalArgumentException("No hay ningún proyecto abierto en CodeX IDE.")
        if (VyrionUri.isRemote(p.rootPathOrUri)) {
            throw IllegalArgumentException("El proyecto abierto son los hubs de Vyrion (remoto). Abre un proyecto local para compartirlo con Claude.")
        }
        return p
    }

    private fun tree(p: ProjectInfo): List<FileNode> =
        runBlocking { storage.buildFileTree(p) }.getOrElse {
            throw IllegalArgumentException(it.message ?: "No se pudo leer el proyecto.")
        }

    private fun find(nodes: List<FileNode>, rel: String): FileNode? {
        var level = nodes
        var cur: FileNode? = null
        for (part in rel.split("/")) {
            cur = level.firstOrNull { it.name == part } ?: return null
            level = cur.children
        }
        return cur
    }

    private fun fileNode(p: ProjectInfo, path: String): FileNode {
        val node = find(tree(p), path) ?: throw IllegalArgumentException("No existe: $path")
        require(!node.isDirectory) { "$path es una carpeta. Usa list_files." }
        return node
    }

    private fun readText(node: FileNode): String =
        runBlocking { storage.readFileContent(node.pathOrUri, node.isSafUri) }.getOrElse {
            throw IllegalArgumentException("No se pudo leer ${node.name}: ${it.message}")
        }.content

    private fun writeText(node: FileNode, content: String) {
        runBlocking { storage.writeFileContent(node.pathOrUri, node.isSafUri, content) }.getOrElse {
            throw IllegalArgumentException("No se pudo guardar ${node.name}: ${it.message}")
        }
    }

    override fun listFiles(path: String, maxDepth: Int): String {
        val p = project()
        val roots = tree(p)
        val start: List<FileNode> = if (path.isEmpty()) roots else {
            val n = find(roots, path) ?: throw IllegalArgumentException("No existe la ruta: $path")
            require(n.isDirectory) { "$path es un archivo, no una carpeta." }
            n.children
        }
        val sb = StringBuilder()
        var lines = 0
        fun walk(nodes: List<FileNode>, depth: Int) {
            for (n in nodes) {
                if (lines >= MAX_LIST_LINES) return
                if (secretName.matches(n.name)) continue
                sb.append("  ".repeat(depth)).append(n.name)
                if (n.isDirectory) sb.append('/') else sb.append("  (").append(n.sizeBytes).append(" B)")
                sb.append('\n')
                lines++
                if (n.isDirectory && depth + 1 < maxDepth) walk(n.children, depth + 1)
            }
        }
        walk(start, 0)
        val header = "Proyecto: ${p.name}" + (if (path.isNotEmpty()) " · $path" else "") + "\n"
        if (sb.isEmpty()) return header + "(vacío)"
        return header + sb.toString().trimEnd() + (if (lines >= MAX_LIST_LINES) "\n…[lista recortada]" else "")
    }

    override fun readFile(path: String, startLine: Int?, endLine: Int?): String {
        denySecret(path)
        val node = fileNode(project(), path)
        val result = runBlocking { storage.readFileContent(node.pathOrUri, node.isSafUri) }.getOrElse {
            throw IllegalArgumentException("No se pudo leer $path: ${it.message}")
        }
        val lines = result.content.split("\n")
        val from = (startLine ?: 1).coerceAtLeast(1)
        val to = (endLine ?: lines.size).coerceAtMost(lines.size)
        require(from <= lines.size) { "start_line ($from) supera el total de líneas (${lines.size})." }
        val width = to.toString().length
        val body = (from..to).joinToString("\n") { i -> i.toString().padStart(width) + "| " + lines[i - 1].removeSuffix("\r") }
        val note = if (result.isLargeFile) "\n[Aviso: archivo grande; puede estar recortado.]" else ""
        return "$path (${lines.size} líneas)\n$body$note"
    }

    override fun readPlain(path: String): String {
        denySecret(path)
        return readText(fileNode(project(), path))
    }

    override fun searchFiles(query: String, caseSensitive: Boolean): String {
        val p = project()
        val matches = runBlocking { storage.searchInProject(p, query, caseSensitive) }
        val rel = HashMap<String, String>()
        fun index(nodes: List<FileNode>, prefix: String) {
            for (n in nodes) {
                val r = if (prefix.isEmpty()) n.name else "$prefix/${n.name}"
                rel[n.pathOrUri] = r
                if (n.isDirectory) index(n.children, r)
            }
        }
        index(tree(p), "")
        val out = matches.asSequence()
            .map { m -> (rel[m.filePathOrUri] ?: m.fileName) to m }
            .filterNot { (path, _) -> secretName.matches(path.substringAfterLast('/')) }
            .take(MAX_SEARCH_LINES)
            .map { (path, m) -> "$path:${m.lineNumber}: ${m.linePreview.trim().take(200)}" }
            .toList()
        return if (out.isEmpty()) "Sin resultados para «$query»." else out.joinToString("\n")
    }

    private fun occurrences(text: String, needle: String): Int {
        var count = 0
        var idx = text.indexOf(needle)
        while (idx >= 0) {
            count++
            idx = text.indexOf(needle, idx + needle.length)
        }
        return count
    }

    override fun editFile(path: String, oldText: String, newText: String, replaceAll: Boolean): String {
        denySecret(path)
        val node = fileNode(project(), path)
        val content = readText(node)
        var needle = oldText
        var replacement = newText
        var count = occurrences(content, needle)
        if (count == 0 && content.contains("\r\n") && !needle.contains("\r\n")) {
            // Archivo con saltos CRLF: Claude manda LF. Reintenta con CRLF.
            needle = needle.replace("\n", "\r\n")
            if (!replacement.contains("\r\n")) replacement = replacement.replace("\n", "\r\n")
            count = occurrences(content, needle)
        }
        require(count > 0) { "old_text no aparece en $path. Copia el fragmento exacto (espacios y saltos incluidos) o vuelve a leer el archivo." }
        require(count == 1 || replaceAll) { "old_text aparece $count veces en $path. Añade contexto para que sea único o usa replace_all." }
        writeText(node, content.replace(needle, replacement))
        onChanged(listOf(node.pathOrUri), false)
        return "OK: $count reemplazo(s) en $path"
    }

    override fun writeFile(path: String, content: String, overwrite: Boolean): String {
        denySecret(path)
        require(content.length <= MAX_WRITE_CHARS) { "Contenido demasiado grande (máximo $MAX_WRITE_CHARS caracteres)." }
        val p = project()
        val existing = find(tree(p), path)
        if (existing != null) {
            require(!existing.isDirectory) { "$path es una carpeta." }
            require(overwrite) { "$path ya existe. Usa edit_file para cambios parciales u overwrite=true para reemplazarlo entero." }
            writeText(existing, content)
            onChanged(listOf(existing.pathOrUri), false)
            return "OK: $path sobrescrito (${content.length} caracteres)"
        }
        val parent = ensureDir(p, path.substringBeforeLast('/', ""))
        val created = runBlocking {
            storage.createFile(parent.pathOrUri, parent.isSafUri, path.substringAfterLast('/'), content, p.rootPathOrUri)
        }.getOrElse { throw IllegalArgumentException("No se pudo crear $path: ${it.message}") }
        onChanged(listOf(created.pathOrUri), true)
        return "OK: $path creado (${content.length} caracteres)"
    }

    override fun createDirectory(path: String): String {
        val p = project()
        val existing = find(tree(p), path)
        if (existing != null) {
            require(existing.isDirectory) { "$path ya existe y es un archivo." }
            return "La carpeta $path ya existe."
        }
        ensureDir(p, path)
        onChanged(emptyList(), true)
        return "OK: carpeta $path creada"
    }

    override fun renamePath(path: String, newName: String): String {
        denySecret(path)
        denySecret(newName)
        val p = project()
        val node = find(tree(p), path) ?: throw IllegalArgumentException("No existe: $path")
        runBlocking { storage.renameNode(node, newName, p.rootPathOrUri) }.getOrElse {
            throw IllegalArgumentException("No se pudo renombrar $path: ${it.message}")
        }
        onChanged(listOf(node.pathOrUri), true)
        return "OK: $path → $newName"
    }

    /** Devuelve la carpeta [rel] (relativa a la raíz del proyecto), creando las que falten. */
    private fun ensureDir(p: ProjectInfo, rel: String): Dir {
        var cur = Dir(p.rootPathOrUri, p.isSafTreeUri)
        if (rel.isEmpty()) return cur
        var level: List<FileNode>? = tree(p)
        for (part in rel.split("/")) {
            val existing = level?.firstOrNull { it.name == part }
            if (existing != null) {
                require(existing.isDirectory) { "$part existe y es un archivo." }
                cur = Dir(existing.pathOrUri, existing.isSafUri)
                level = existing.children
            } else {
                val node = runBlocking { storage.createDirectory(cur.pathOrUri, cur.isSafUri, part, p.rootPathOrUri) }
                    .getOrElse { throw IllegalArgumentException("No se pudo crear la carpeta $part: ${it.message}") }
                cur = Dir(node.pathOrUri, node.isSafUri)
                level = null
            }
        }
        return cur
    }

    private companion object {
        const val MAX_LIST_LINES = 1500
        const val MAX_SEARCH_LINES = 200
        const val MAX_WRITE_CHARS = 1_500_000
    }
}
