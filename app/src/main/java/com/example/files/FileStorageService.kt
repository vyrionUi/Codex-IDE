package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileNode
import com.example.model.LanguageId
import com.example.model.ProjectInfo
import com.example.model.ProjectTemplate
import com.example.model.SearchMatch
import com.example.vyrion.RemoteHubSource
import com.example.vyrion.VyrionUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class FileReadResult(
    val content: String,
    val isLargeFile: Boolean
)

class FileStorageService(private val context: Context) {

    /** Fuente de los hubs remotos de Vyrion (`vyrion://hubs/...`). La asigna el ViewModel. */
    @Volatile
    var remoteHubs: RemoteHubSource? = null

    private fun remoteUnavailable(): Throwable =
        IllegalStateException("Vyrion no está conectado. Conéctalo en Ajustes.")

    private fun remoteBlocked(action: String): Nothing =
        error("No se puede $action en los hubs remotos desde el explorador. Hazlo desde el panel web de Vyrion.")

    companion object {
        private const val PROJECTS_DIR_NAME = "codex_projects"
        private const val LARGE_FILE_THRESHOLD_BYTES = 256 * 1024L // 256 KB
        private const val MAX_EDITABLE_FILE_BYTES = 8 * 1024 * 1024L // 8 MB safety limit
        const val MAX_ZIP_ENTRY_BYTES = 16 * 1024 * 1024L // 16 MB per entry
        const val MAX_ZIP_TOTAL_BYTES = 64 * 1024 * 1024L // 64 MB cumulative archive limit
        const val MAX_ZIP_FILES = 1500
        private val HEAVY_DIRS = setOf("node_modules", ".git", "build", "dist", ".gradle", ".idea", "__pycache__")
        private const val MAX_STATS_ENTRIES = 5000
    }

    val projectsRootDir: File
        get() = File(context.filesDir, PROJECTS_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    suspend fun listLocalProjects(): List<ProjectInfo> = withContext(Dispatchers.IO) {
        val root = projectsRootDir
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: emptyList()
        dirs.map { dir -> buildLocalProjectInfo(dir) }
            .sortedByDescending { it.lastModified }
    }

    suspend fun createProjectFromTemplate(
        rawName: String,
        template: ProjectTemplate?
    ): Result<ProjectInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(rawName).ifBlank { "Proyecto_${System.currentTimeMillis()}" }
            var targetDir = File(projectsRootDir, safeName)
            var suffix = 1
            while (targetDir.exists()) {
                targetDir = File(projectsRootDir, "${safeName}_$suffix")
                suffix++
            }
            if (!targetDir.mkdirs()) {
                error("No se pudo crear el directorio del proyecto.")
            }
            // Sin plantilla el proyecto se crea vacío.
            template?.let { ProjectTemplateGenerator.generateFiles(targetDir.name, it) }?.forEach { (relPath, content) ->
                val outFile = File(targetDir, relPath)
                outFile.parentFile?.mkdirs()
                outFile.writeText(content, StandardCharsets.UTF_8)
            }
            buildLocalProjectInfo(targetDir)
        }
    }

    suspend fun openSafTreeProject(treeUri: Uri): Result<ProjectInfo> = withContext(Dispatchers.IO) {
        runCatching {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val docDir = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("No se pudo acceder a la carpeta seleccionada.")
            val name = docDir.name ?: "Carpeta externa"
            val stats = collectSafStats(treeUri)
            ProjectInfo(
                id = treeUri.toString(),
                name = name,
                rootPathOrUri = treeUri.toString(),
                isSafTreeUri = true,
                lastModified = docDir.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(),
                fileCount = stats.first,
                primaryLanguageName = stats.second.displayName
            )
        }
    }

    /**
     * [withStats] = false evita recorrer toda la carpeta SAF solo para contar archivos
     * (en el arranque eso costaba segundos); conserva el recuento anterior.
     */
    suspend fun refreshProjectInfo(project: ProjectInfo, withStats: Boolean = true): ProjectInfo? = withContext(Dispatchers.IO) {
        if (VyrionUri.isRemote(project.rootPathOrUri)) return@withContext project
        if (project.isSafTreeUri) {
            val doc = DocumentFile.fromTreeUri(context, Uri.parse(project.rootPathOrUri))
            if (doc == null || !doc.exists() || !doc.isDirectory) return@withContext null
            if (!withStats) {
                return@withContext project.copy(name = doc.name ?: project.name)
            }
            val stats = collectSafStats(Uri.parse(project.rootPathOrUri))
            project.copy(
                name = doc.name ?: project.name,
                lastModified = doc.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(),
                fileCount = stats.first,
                primaryLanguageName = stats.second.displayName
            )
        } else {
            val dir = File(project.rootPathOrUri)
            if (!dir.exists() || !dir.isDirectory) return@withContext null
            buildLocalProjectInfo(dir)
        }
    }

    suspend fun deleteLocalProject(project: ProjectInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (project.isSafTreeUri) {
                error("Por seguridad, las carpetas externas del dispositivo no se eliminan desde la lista de proyectos.")
            }
            val dir = File(project.rootPathOrUri)
            if (dir.exists() && dir.canonicalPath.startsWith(projectsRootDir.canonicalPath)) {
                if (!dir.deleteRecursively()) {
                    error("No se pudo eliminar el proyecto.")
                }
            }
        }
    }

    suspend fun buildFileTree(project: ProjectInfo): Result<List<FileNode>> = withContext(Dispatchers.IO) {
        if (VyrionUri.isRemote(project.rootPathOrUri)) {
            return@withContext remoteHubs?.tree() ?: Result.failure(remoteUnavailable())
        }
        runCatching {
            if (project.isSafTreeUri) {
                val treeUri = Uri.parse(project.rootPathOrUri)
                if (DocumentFile.fromTreeUri(context, treeUri) == null) {
                    error("Permiso perdido o carpeta externa no disponible.")
                }
                buildSafChildren(treeUri, rootDocumentId(treeUri), parentUri = project.rootPathOrUri, depth = 0)
            } else {
                val rootDir = File(project.rootPathOrUri)
                if (!rootDir.exists() || !rootDir.isDirectory) {
                    error("La carpeta del proyecto ya no existe.")
                }
                buildLocalChildren(rootDir, depth = 0)
            }
        }
    }

    suspend fun readFileContent(pathOrUri: String, isSafUri: Boolean): Result<FileReadResult> =
        withContext(Dispatchers.IO) {
            if (VyrionUri.isRemote(pathOrUri)) {
                return@withContext remoteHubs?.read(VyrionUri.hubName(pathOrUri))
                    ?: Result.failure(remoteUnavailable())
            }
            runCatching {
                if (isSafUri) {
                    val uri = Uri.parse(pathOrUri)
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    val size = doc?.length() ?: 0L
                    if (size > MAX_EDITABLE_FILE_BYTES) {
                        error("El archivo supera el límite seguro de 8 MB (${size / (1024 * 1024)} MB).")
                    }
                    val text = context.contentResolver.openInputStream(uri)?.use { input ->
                        BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).readText()
                    } ?: error("No se pudo abrir el flujo de lectura del archivo.")
                    FileReadResult(
                        content = text,
                        isLargeFile = size >= LARGE_FILE_THRESHOLD_BYTES || text.length >= LARGE_FILE_THRESHOLD_BYTES
                    )
                } else {
                    val file = File(pathOrUri)
                    if (!file.exists() || !file.isFile) {
                        error("El archivo no existe: ${file.name}")
                    }
                    val size = file.length()
                    if (size > MAX_EDITABLE_FILE_BYTES) {
                        error("El archivo supera el límite seguro de 8 MB (${size / (1024 * 1024)} MB).")
                    }
                    val text = file.readText(StandardCharsets.UTF_8)
                    FileReadResult(
                        content = text,
                        isLargeFile = size >= LARGE_FILE_THRESHOLD_BYTES
                    )
                }
            }
        }

    suspend fun writeFileContent(
        pathOrUri: String,
        isSafUri: Boolean,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (VyrionUri.isRemote(pathOrUri)) {
            return@withContext remoteHubs?.write(VyrionUri.hubName(pathOrUri), content)
                ?: Result.failure(remoteUnavailable())
        }
        runCatching {
            if (isSafUri) {
                val uri = Uri.parse(pathOrUri)
                val stream = try {
                    context.contentResolver.openOutputStream(uri, "wt")
                } catch (_: Exception) {
                    context.contentResolver.openOutputStream(uri, "w")
                } ?: error("No se pudo abrir el archivo para escritura.")
                stream.use { out ->
                    out.write(content.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
            } else {
                val file = File(pathOrUri)
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, ".${file.name}.${UUID.randomUUID()}.tmp")
                tmp.writeText(content, StandardCharsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(content, StandardCharsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    suspend fun createFile(
        parentPathOrUri: String,
        isSafUri: Boolean,
        rawFileName: String,
        initialContent: String = "",
        projectRootPathOrUri: String? = null
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        runCatching {
            if (VyrionUri.isRemote(parentPathOrUri)) remoteBlocked("crear archivos")
            val fileName = sanitizeFileName(rawFileName)
            require(fileName.isNotBlank()) { "El nombre del archivo no puede estar vacío." }
            if (isSafUri) {
                val parentDoc = resolveSafDirectory(parentPathOrUri, projectRootPathOrUri)
                    ?: error("Directorio destino no accesible.")
                if (parentDoc.findFile(fileName) != null) {
                    error("Ya existe un elemento llamado $fileName.")
                }
                val created = parentDoc.createFile(mimeTypeForFileName(fileName), fileName)
                    ?: error("No se pudo crear el archivo en SAF.")
                if (initialContent.isNotEmpty()) {
                    val out = try {
                        context.contentResolver.openOutputStream(created.uri, "wt")
                    } catch (_: Exception) {
                        context.contentResolver.openOutputStream(created.uri, "w")
                    }
                    out?.use {
                        it.write(initialContent.toByteArray(StandardCharsets.UTF_8))
                    }
                }
                FileNode(
                    name = created.name ?: fileName,
                    pathOrUri = created.uri.toString(),
                    parentPathOrUri = parentPathOrUri,
                    isDirectory = false,
                    isSafUri = true,
                    sizeBytes = initialContent.length.toLong(),
                    lastModified = System.currentTimeMillis()
                )
            } else {
                val parentDir = File(parentPathOrUri)
                if (!parentDir.exists()) parentDir.mkdirs()
                val target = File(parentDir, fileName)
                if (target.exists()) error("Ya existe un elemento llamado $fileName.")
                target.writeText(initialContent, StandardCharsets.UTF_8)
                FileNode(
                    name = target.name,
                    pathOrUri = target.absolutePath,
                    parentPathOrUri = parentDir.absolutePath,
                    isDirectory = false,
                    isSafUri = false,
                    sizeBytes = target.length(),
                    lastModified = target.lastModified()
                )
            }
        }
    }

    suspend fun createDirectory(
        parentPathOrUri: String,
        isSafUri: Boolean,
        rawDirName: String,
        projectRootPathOrUri: String? = null
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        runCatching {
            if (VyrionUri.isRemote(parentPathOrUri)) remoteBlocked("crear carpetas")
            val dirName = sanitizeFileName(rawDirName)
            require(dirName.isNotBlank()) { "El nombre de la carpeta no puede estar vacío." }
            if (isSafUri) {
                val parentDoc = resolveSafDirectory(parentPathOrUri, projectRootPathOrUri)
                    ?: error("Directorio destino no accesible.")
                if (parentDoc.findFile(dirName) != null) {
                    error("Ya existe una carpeta o archivo llamado $dirName.")
                }
                val created = parentDoc.createDirectory(dirName)
                    ?: error("No se pudo crear la carpeta.")
                FileNode(
                    name = created.name ?: dirName,
                    pathOrUri = created.uri.toString(),
                    parentPathOrUri = parentPathOrUri,
                    isDirectory = true,
                    isSafUri = true,
                    sizeBytes = 0L,
                    lastModified = System.currentTimeMillis()
                )
            } else {
                val parentDir = File(parentPathOrUri)
                val target = File(parentDir, dirName)
                if (target.exists()) error("Ya existe un elemento llamado $dirName.")
                if (!target.mkdirs()) error("No se pudo crear la carpeta $dirName.")
                FileNode(
                    name = target.name,
                    pathOrUri = target.absolutePath,
                    parentPathOrUri = parentDir.absolutePath,
                    isDirectory = true,
                    isSafUri = false,
                    sizeBytes = 0L,
                    lastModified = target.lastModified()
                )
            }
        }
    }

    suspend fun renameNode(
        node: FileNode,
        rawNewName: String,
        projectRootPathOrUri: String? = null
    ): Result<FileNode> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (VyrionUri.isRemote(node.pathOrUri)) remoteBlocked("renombrar")
                val newName = sanitizeFileName(rawNewName)
                require(newName.isNotBlank()) { "El nombre no puede estar vacío." }
                if (node.isSafUri) {
                    val parentDoc = resolveSafDirectory(node.parentPathOrUri, projectRootPathOrUri)
                    val doc = parentDoc?.findFile(node.name)
                        ?: DocumentFile.fromSingleUri(context, Uri.parse(node.pathOrUri))
                        ?: error("No se pudo localizar el archivo SAF.")
                    if (!doc.renameTo(newName)) {
                        error("El proveedor de almacenamiento rechazó el cambio de nombre.")
                    }
                    val updatedDoc = parentDoc?.findFile(newName) ?: doc
                    node.copy(name = updatedDoc.name ?: newName, pathOrUri = updatedDoc.uri.toString())
                } else {
                    val file = File(node.pathOrUri)
                    val dest = File(file.parentFile, newName)
                    if (dest.exists()) error("Ya existe un archivo o carpeta con ese nombre.")
                    if (!file.renameTo(dest)) error("No se pudo renombrar ${node.name}.")
                    node.copy(
                        name = dest.name,
                        pathOrUri = dest.absolutePath,
                        lastModified = dest.lastModified()
                    )
                }
            }
        }

    suspend fun deleteNode(node: FileNode, projectRootPathOrUri: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (VyrionUri.isRemote(node.pathOrUri)) remoteBlocked("eliminar")
            if (node.isSafUri) {
                val parentDoc = resolveSafDirectory(node.parentPathOrUri, projectRootPathOrUri)
                val doc = parentDoc?.findFile(node.name)
                    ?: DocumentFile.fromSingleUri(context, Uri.parse(node.pathOrUri))
                    ?: DocumentFile.fromTreeUri(context, Uri.parse(node.pathOrUri))
                    ?: error("Elemento no encontrado.")
                if (!doc.delete()) error("No se pudo eliminar ${node.name}.")
            } else {
                val file = File(node.pathOrUri)
                if (!file.exists()) error("El elemento ya no existe.")
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (!ok) error("No se pudo eliminar ${node.name}.")
            }
        }
    }

    suspend fun copyOrMoveNode(
        source: FileNode,
        targetDirPathOrUri: String,
        targetIsSaf: Boolean,
        isMove: Boolean,
        projectRootPathOrUri: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (VyrionUri.isRemote(source.pathOrUri) || VyrionUri.isRemote(targetDirPathOrUri)) remoteBlocked("copiar o mover")
            if (!source.isSafUri && !targetIsSaf) {
                val srcFile = File(source.pathOrUri)
                val dstDir = File(targetDirPathOrUri)
                if (!dstDir.exists() || !dstDir.isDirectory) error("Carpeta destino inválida.")
                if (srcFile.isDirectory && dstDir.canonicalPath.startsWith(srcFile.canonicalPath)) {
                    error("No puedes mover o copiar una carpeta dentro de sí misma.")
                }
                val dstFile = resolveUniqueLocalTarget(dstDir, srcFile.name)
                if (isMove) {
                    if (!srcFile.renameTo(dstFile)) {
                        srcFile.copyRecursively(dstFile, overwrite = false)
                        srcFile.deleteRecursively()
                    }
                } else {
                    srcFile.copyRecursively(dstFile, overwrite = false)
                }
            } else {
                // Cross-boundary or SAF copy/move
                copyRecursiveGeneric(source, targetDirPathOrUri, targetIsSaf, projectRootPathOrUri)
                if (isMove) {
                    deleteNode(source, projectRootPathOrUri).getOrThrow()
                }
            }
            Unit
        }
    }

    suspend fun importSingleFileIntoDir(
        sourceUri: Uri,
        targetDirPathOrUri: String,
        targetIsSaf: Boolean,
        projectRootPathOrUri: String? = null
    ): Result<FileNode> = withContext(Dispatchers.IO) {
        runCatching {
            if (VyrionUri.isRemote(targetDirPathOrUri)) remoteBlocked("importar archivos")
            val sourceDoc = DocumentFile.fromSingleUri(context, sourceUri)
            val rawName = sourceDoc?.name ?: "archivo_importado.txt"
            val name = sanitizeFileName(rawName)
            val bytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: error("No se pudo leer el archivo seleccionado.")
            if (bytes.size > MAX_EDITABLE_FILE_BYTES) {
                error("El archivo supera el límite de 8 MB.")
            }
            if (targetIsSaf) {
                val parent = resolveSafDirectory(targetDirPathOrUri, projectRootPathOrUri)
                    ?: error("Directorio SAF inválido.")
                val uniqueName = resolveUniqueSafName(parent, name)
                val created = parent.createFile(mimeTypeForFileName(uniqueName), uniqueName)
                    ?: error("No se pudo crear el archivo destino.")
                context.contentResolver.openOutputStream(created.uri, "wt")?.use { it.write(bytes) }
                FileNode(
                    name = uniqueName,
                    pathOrUri = created.uri.toString(),
                    parentPathOrUri = targetDirPathOrUri,
                    isDirectory = false,
                    isSafUri = true,
                    sizeBytes = bytes.size.toLong(),
                    lastModified = System.currentTimeMillis()
                )
            } else {
                val dstDir = File(targetDirPathOrUri)
                val dstFile = resolveUniqueLocalTarget(dstDir, name)
                dstFile.writeBytes(bytes)
                FileNode(
                    name = dstFile.name,
                    pathOrUri = dstFile.absolutePath,
                    parentPathOrUri = dstDir.absolutePath,
                    isDirectory = false,
                    isSafUri = false,
                    sizeBytes = dstFile.length(),
                    lastModified = dstFile.lastModified()
                )
            }
        }
    }

    suspend fun importZipProject(zipUri: Uri, rawProjectName: String?): Result<ProjectInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val doc = DocumentFile.fromSingleUri(context, zipUri)
                val baseName = rawProjectName?.takeIf { it.isNotBlank() }
                    ?: doc?.name?.removeSuffix(".zip")?.removeSuffix(".ZIP")
                    ?: "Proyecto_Importado"
                val safeName = sanitizeFileName(baseName).ifBlank { "Proyecto_Importado" }

                var targetDir = File(projectsRootDir, safeName)
                var idx = 1
                while (targetDir.exists()) {
                    targetDir = File(projectsRootDir, "${safeName}_$idx")
                    idx++
                }
                if (!targetDir.mkdirs()) error("No se pudo crear la carpeta del proyecto.")

                val rootCanonical = targetDir.canonicalPath + File.separator
                var fileCount = 0
                var totalArchiveBytes = 0L

                try {
                    context.contentResolver.openInputStream(zipUri)?.use { rawStream ->
                        ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                            var entry: ZipEntry? = zis.nextEntry
                            val buffer = ByteArray(8192)
                            while (entry != null) {
                                fileCount++
                                if (fileCount > MAX_ZIP_FILES) {
                                    error("El archivo ZIP supera el límite de $MAX_ZIP_FILES entradas.")
                                }
                                val entryName = entry.name.trimStart('/')
                                if (entryName.isNotEmpty()) {
                                    val outFile = File(targetDir, entryName)
                                    val outCanonical = outFile.canonicalPath
                                    // Strict Zip Slip protection
                                    if (!outCanonical.startsWith(rootCanonical) && outCanonical != targetDir.canonicalPath) {
                                        error("Archivo ZIP inválido: ruta no segura (${entry.name}).")
                                    }
                                    if (entry.isDirectory) {
                                        outFile.mkdirs()
                                    } else {
                                        outFile.parentFile?.mkdirs()
                                        var entryBytes = 0L
                                        FileOutputStream(outFile).use { fos ->
                                            while (true) {
                                                val count = zis.read(buffer)
                                                if (count <= 0) break
                                                entryBytes += count
                                                totalArchiveBytes += count
                                                if (entryBytes > MAX_ZIP_ENTRY_BYTES) {
                                                    error("Un archivo dentro del ZIP excede el límite individual de 16 MB.")
                                                }
                                                if (totalArchiveBytes > MAX_ZIP_TOTAL_BYTES) {
                                                    error("El tamaño total descomprimido del ZIP excede el límite de 64 MB.")
                                                }
                                                fos.write(buffer, 0, count)
                                            }
                                        }
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    } ?: error("No se pudo abrir el archivo ZIP seleccionado.")
                } catch (t: Throwable) {
                    targetDir.deleteRecursively()
                    throw t
                }

                // Unwrap single top-level folder safely without colliding when a subfolder has the same name
                val topChildren = targetDir.listFiles() ?: emptyArray()
                if (topChildren.size == 1 && topChildren[0].isDirectory) {
                    val innerDir = topChildren[0]
                    val tempInner = File(targetDir, ".__unwrap_tmp_${UUID.randomUUID()}")
                    if (innerDir.renameTo(tempInner)) {
                        tempInner.listFiles()?.forEach { child ->
                            val dest = File(targetDir, child.name)
                            if (!child.renameTo(dest)) {
                                child.copyRecursively(dest, overwrite = true)
                                child.deleteRecursively()
                            }
                        }
                        tempInner.deleteRecursively()
                    }
                }

                buildLocalProjectInfo(targetDir)
            }
        }

    suspend fun exportProjectToZip(project: ProjectInfo, destinationZipUri: Uri): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var exportedCount = 0
                context.contentResolver.openOutputStream(destinationZipUri, "wt")?.use { out ->
                    ZipOutputStream(BufferedOutputStream(out)).use { zos ->
                        if (project.isSafTreeUri) {
                            val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(project.rootPathOrUri))
                                ?: error("Carpeta SAF inaccesible.")
                            exportedCount = zipSafFolder(rootDoc, "", zos)
                        } else {
                            val rootDir = File(project.rootPathOrUri)
                            if (!rootDir.exists()) error("Carpeta del proyecto no encontrada.")
                            exportedCount = zipLocalFolder(rootDir, rootDir, zos)
                        }
                    }
                } ?: error("No se pudo abrir el destino ZIP para escritura.")
                exportedCount
            }
        }

    suspend fun searchInProject(
        project: ProjectInfo,
        query: String,
        caseSensitive: Boolean
    ): List<SearchMatch> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val matches = mutableListOf<SearchMatch>()
        val files = collectEditableFiles(project)
        for (node in files) {
            if (matches.size >= 400) break
            val content = readFileContent(node.pathOrUri, node.isSafUri).getOrNull()?.content ?: continue
            val lines = content.lines()
            lines.forEachIndexed { lineIdx, lineText ->
                if (matches.size >= 400) return@forEachIndexed
                val col = lineText.indexOf(query, ignoreCase = !caseSensitive)
                if (col >= 0) {
                    matches.add(
                        SearchMatch(
                            filePathOrUri = node.pathOrUri,
                            isSafUri = node.isSafUri,
                            fileName = node.name,
                            lineNumber = lineIdx + 1,
                            column = col + 1,
                            linePreview = lineText.trim().take(120)
                        )
                    )
                }
            }
        }
        matches
    }

    suspend fun replaceInProject(
        project: ProjectInfo,
        query: String,
        replacement: String,
        caseSensitive: Boolean
    ): Result<Pair<Int, List<String>>> = withContext(Dispatchers.IO) {
        runCatching {
            if (query.isEmpty()) return@runCatching 0 to emptyList()
            if (VyrionUri.isRemote(project.rootPathOrUri)) remoteBlocked("reemplazar en todos los archivos")
            val files = collectEditableFiles(project)
            var totalReplacements = 0
            val modifiedPaths = mutableListOf<String>()

            for (node in files) {
                val content = readFileContent(node.pathOrUri, node.isSafUri).getOrNull()?.content ?: continue
                val regex = Regex(Regex.escape(query), if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE))
                val matchCount = regex.findAll(content).count()
                if (matchCount > 0) {
                    val updated = regex.replace(content, Regex.escapeReplacement(replacement))
                    writeFileContent(node.pathOrUri, node.isSafUri, updated).getOrThrow()
                    totalReplacements += matchCount
                    modifiedPaths.add(node.pathOrUri)
                }
            }
            totalReplacements to modifiedPaths
        }
    }

    suspend fun collectEditableFiles(project: ProjectInfo): List<FileNode> = withContext(Dispatchers.IO) {
        editableFilesFrom(buildFileTree(project).getOrDefault(emptyList()))
    }

    /** Aplana un árbol ya construido (evita volver a recorrer el disco/SAF). */
    fun editableFilesFrom(tree: List<FileNode>): List<FileNode> {
        val result = mutableListOf<FileNode>()
        fun walk(nodes: List<FileNode>) {
            for (n in nodes) {
                if (n.isDirectory) walk(n.children)
                else if (n.sizeBytes <= MAX_EDITABLE_FILE_BYTES) result.add(n)
            }
        }
        walk(tree)
        return result
    }

    private fun buildLocalProjectInfo(dir: File): ProjectInfo {
        var count = 0
        val langCounts = mutableMapOf<LanguageId, Int>()
        dir.walkTopDown()
            .onEnter { it == dir || it.name !in HEAVY_DIRS }
            .take(MAX_STATS_ENTRIES)
            .forEach { f ->
            if (f.isFile && !f.name.startsWith(".")) {
                count++
                val lang = LanguageId.fromFileName(f.name)
                if (lang != LanguageId.PLAIN_TEXT) {
                    langCounts[lang] = (langCounts[lang] ?: 0) + 1
                }
            }
        }
        val primary = langCounts.maxByOrNull { it.value }?.key ?: LanguageId.HTML
        return ProjectInfo(
            id = dir.absolutePath,
            name = dir.name,
            rootPathOrUri = dir.absolutePath,
            isSafTreeUri = false,
            lastModified = dir.lastModified(),
            fileCount = count,
            primaryLanguageName = primary.displayName
        )
    }

    private data class SafEntry(
        val uri: Uri,
        val docId: String,
        val name: String,
        val isDir: Boolean,
        val size: Long,
        val lastModified: Long
    )

    private fun rootDocumentId(treeUri: Uri): String =
        if (DocumentsContract.isDocumentUri(context, treeUri)) DocumentsContract.getDocumentId(treeUri)
        else DocumentsContract.getTreeDocumentId(treeUri)

    /**
     * UNA consulta por carpeta (nombre, tipo, tamaño y fecha juntos). `DocumentFile.name/length/
     * isDirectory/lastModified` hace una consulta al proveedor por cada propiedad y por cada
     * archivo: era la causa principal de que abrir carpetas externas tardara muchos segundos.
     */
    private fun querySafChildren(treeUri: Uri, parentDocId: String): List<SafEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val out = ArrayList<SafEntry>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    out.add(
                        SafEntry(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                            docId = id,
                            name = c.getString(1) ?: "sin_nombre",
                            isDir = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                            size = if (c.isNull(3)) 0L else c.getLong(3),
                            lastModified = if (c.isNull(4)) 0L else c.getLong(4)
                        )
                    )
                }
            }
        }
        return out
    }

    private fun collectSafStats(treeUri: Uri): Pair<Int, LanguageId> {
        var count = 0
        val langCounts = mutableMapOf<LanguageId, Int>()
        fun walk(docId: String, depth: Int) {
            if (depth > 4 || count >= MAX_STATS_ENTRIES) return
            for (child in querySafChildren(treeUri, docId)) {
                if (child.isDir) {
                    walk(child.docId, depth + 1)
                } else {
                    count++
                    val lang = LanguageId.fromFileName(child.name)
                    if (lang != LanguageId.PLAIN_TEXT) langCounts[lang] = (langCounts[lang] ?: 0) + 1
                }
            }
        }
        walk(rootDocumentId(treeUri), 0)
        val primary = langCounts.maxByOrNull { it.value }?.key ?: LanguageId.HTML
        return count to primary
    }

    private fun buildLocalChildren(dir: File, depth: Int): List<FileNode> {
        val children = dir.listFiles()
            ?.filter { !it.name.startsWith(".") || it.name == ".gitignore" || it.name == ".env" }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            ?: return emptyList()

        return children.map { f ->
            FileNode(
                name = f.name,
                pathOrUri = f.absolutePath,
                parentPathOrUri = dir.absolutePath,
                isDirectory = f.isDirectory,
                isSafUri = false,
                sizeBytes = if (f.isDirectory) 0L else f.length(),
                lastModified = f.lastModified(),
                depth = depth,
                isExpanded = depth == 0,
                children = if (f.isDirectory && depth < 6 && f.name != "node_modules") buildLocalChildren(f, depth + 1) else emptyList()
            )
        }
    }

    private fun buildSafChildren(treeUri: Uri, parentDocId: String, parentUri: String, depth: Int): List<FileNode> {
        val children = querySafChildren(treeUri, parentDocId)
            .sortedWith(compareBy<SafEntry> { !it.isDir }.thenBy { it.name.lowercase() })
        return children.map { e ->
            val docUri = e.uri.toString()
            FileNode(
                name = e.name,
                pathOrUri = docUri,
                parentPathOrUri = parentUri,
                isDirectory = e.isDir,
                isSafUri = true,
                sizeBytes = if (e.isDir) 0L else e.size,
                lastModified = e.lastModified,
                depth = depth,
                isExpanded = depth == 0,
                children = if (e.isDir && depth < 5) buildSafChildren(treeUri, e.docId, docUri, depth + 1) else emptyList()
            )
        }
    }

    private suspend fun copyRecursiveGeneric(
        source: FileNode,
        targetDirPathOrUri: String,
        targetIsSaf: Boolean,
        projectRootPathOrUri: String? = null
    ) {
        if (source.isDirectory) {
            val conflictName = resolveConflictName(source.name, targetDirPathOrUri, targetIsSaf, projectRootPathOrUri)
            val createdDir = createDirectory(targetDirPathOrUri, targetIsSaf, conflictName, projectRootPathOrUri).getOrThrow()
            source.children.forEach { child ->
                copyRecursiveGeneric(child, createdDir.pathOrUri, targetIsSaf, projectRootPathOrUri)
            }
        } else {
            val bytes = readBytes(source.pathOrUri, source.isSafUri)
            val newName = resolveConflictName(source.name, targetDirPathOrUri, targetIsSaf, projectRootPathOrUri)
            if (targetIsSaf) {
                val parentDoc = resolveSafDirectory(targetDirPathOrUri, projectRootPathOrUri)
                    ?: error("Carpeta SAF destino inaccesible.")
                val created = parentDoc.createFile(mimeTypeForFileName(newName), newName)
                    ?: error("No se pudo crear archivo en SAF.")
                context.contentResolver.openOutputStream(created.uri, "wt")?.use { it.write(bytes) }
            } else {
                val dstFile = File(targetDirPathOrUri, newName)
                dstFile.writeBytes(bytes)
            }
        }
    }

    private fun readBytes(pathOrUri: String, isSafUri: Boolean): ByteArray {
        return if (isSafUri) {
            context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { it.readBytes() }
                ?: ByteArray(0)
        } else {
            File(pathOrUri).readBytes()
        }
    }

    private fun resolveSafDirectory(targetUriStr: String, projectRootUriStr: String?): DocumentFile? {
        val rootUriStr = projectRootUriStr ?: targetUriStr
        val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(rootUriStr)) ?: return null
        if (targetUriStr == rootUriStr || rootDoc.uri.toString() == targetUriStr) {
            return rootDoc
        }
        val queue = ArrayDeque<DocumentFile>()
        queue.add(rootDoc)
        var visited = 0
        while (queue.isNotEmpty() && visited < 1000) {
            val current = queue.removeFirst()
            visited++
            if (current.uri.toString() == targetUriStr && current.isDirectory) {
                return current
            }
            if (current.isDirectory) {
                current.listFiles().forEach { child ->
                    if (child.isDirectory) {
                        if (child.uri.toString() == targetUriStr) return child
                        queue.addLast(child)
                    }
                }
            }
        }
        return DocumentFile.fromTreeUri(context, Uri.parse(targetUriStr))
    }

    private fun mimeTypeForFileName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun resolveConflictName(
        name: String,
        targetDirPathOrUri: String,
        targetIsSaf: Boolean,
        projectRootPathOrUri: String? = null
    ): String {
        if (targetIsSaf) {
            val parent = resolveSafDirectory(targetDirPathOrUri, projectRootPathOrUri) ?: return name
            return resolveUniqueSafName(parent, name)
        } else {
            return resolveUniqueLocalTarget(File(targetDirPathOrUri), name).name
        }
    }

    private fun resolveUniqueLocalTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_copia$i$ext")
            i++
        }
        return candidate
    }

    private fun resolveUniqueSafName(parent: DocumentFile, name: String): String {
        if (parent.findFile(name) == null) return name
        val base = name.substringBeforeLast('.', name)
        val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
        var i = 1
        while (parent.findFile("${base}_copia$i$ext") != null) {
            i++
        }
        return "${base}_copia$i$ext"
    }

    private fun zipLocalFolder(rootDir: File, current: File, zos: ZipOutputStream): Int {
        var count = 0
        current.listFiles()?.forEach { file ->
            val relPath = rootDir.toURI().relativize(file.toURI()).path
            if (file.isDirectory) {
                zos.putNextEntry(ZipEntry(if (relPath.endsWith("/")) relPath else "$relPath/"))
                zos.closeEntry()
                count += zipLocalFolder(rootDir, file, zos)
            } else {
                zos.putNextEntry(ZipEntry(relPath))
                FileInputStream(file).use { fis -> fis.copyTo(zos) }
                zos.closeEntry()
                count++
            }
        }
        return count
    }

    private fun zipSafFolder(dir: DocumentFile, prefix: String, zos: ZipOutputStream): Int {
        var count = 0
        dir.listFiles().forEach { child ->
            val name = child.name ?: return@forEach
            val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
            if (child.isDirectory) {
                zos.putNextEntry(ZipEntry("$relPath/"))
                zos.closeEntry()
                count += zipSafFolder(child, relPath, zos)
            } else {
                zos.putNextEntry(ZipEntry(relPath))
                context.contentResolver.openInputStream(child.uri)?.use { it.copyTo(zos) }
                zos.closeEntry()
                count++
            }
        }
        return count
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.trim()
            .replace("/", "_")
            .replace("\\", "_")
            .replace("..", "")
            .replace("\u0000", "")
    }
}
