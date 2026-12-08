package com.example.services

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.documentfile.provider.DocumentFile
import com.example.model.LanguageId
import com.example.model.ProjectInfo
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringReader
import java.nio.charset.StandardCharsets

object WebPreviewBridge {
    const val VIRTUAL_HOST = "codex.local"
    const val BASE_URL = "https://$VIRTUAL_HOST/"

    const val PREVIEW_CSP =
        "default-src 'self' https://$VIRTUAL_HOST data: blob:; " +
        "script-src 'self' https://$VIRTUAL_HOST 'unsafe-inline' blob:; " +
        "style-src 'self' https://$VIRTUAL_HOST 'unsafe-inline'; " +
        "img-src 'self' https://$VIRTUAL_HOST data: blob:; " +
        "font-src 'self' https://$VIRTUAL_HOST data:; " +
        "connect-src 'self' https://$VIRTUAL_HOST; " +
        "object-src 'none'; base-uri 'self'"

    fun buildEntryUrl(relativeHtmlPath: String): String {
        val safeSegments = relativeHtmlPath.replace('\\', '/')
            .trimStart('/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
        val clean = safeSegments.joinToString("/").ifBlank { "index.html" }
        return "$BASE_URL$clean"
    }

    fun isAllowedNavigationUrl(uri: Uri?): Boolean {
        if (uri == null) return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(VIRTUAL_HOST, ignoreCase = true)
    }

    fun interceptRequest(
        context: Context,
        project: ProjectInfo?,
        request: WebResourceRequest?,
        unsavedOverrides: Map<String, String>,
        onBlocked: ((String) -> Unit)? = null
    ): WebResourceResponse? {
        val uri = request?.url ?: run {
            onBlocked?.invoke("Recurso sin URI bloqueado en WebView.")
            return textResponse(403, "text/plain", "Solicitud bloqueada por seguridad.")
        }

        // Allow only self-contained subresources (data:/blob:) inside a frame; block all external hosts and file/content URIs
        val scheme = uri.scheme?.lowercase().orEmpty()
        if ((scheme == "data" || scheme == "blob") && request.isForMainFrame == false) {
            return null
        }

        if (!isAllowedNavigationUrl(uri)) {
            onBlocked?.invoke("Recurso externo o esquema no permitido bloqueado: $uri")
            return textResponse(403, "text/plain", "Recurso externo bloqueado por seguridad: $uri")
        }

        val rawPath = (uri.path ?: "/").trimStart('/').ifBlank { "index.html" }
        val normalizedSegments = rawPath.split('/').filter { it.isNotBlank() && it != "." }
        if (normalizedSegments.any { it == ".." }) {
            onBlocked?.invoke("Ruta traversal bloqueada: $uri")
            return textResponse(403, "text/plain", "Ruta bloqueada por seguridad.")
        }

        val relPath = normalizedSegments.joinToString("/")
        if (project == null) {
            return textResponse(404, "text/plain", "No hay proyecto abierto.")
        }

        // Check in-memory unsaved editor buffers first so preview reflects live edits immediately!
        val projectRootPrefix = if (!project.isSafTreeUri) {
            project.rootPathOrUri.trimEnd('/') + "/"
        } else {
            ""
        }
        val matchingOverride = unsavedOverrides[relPath] ?: unsavedOverrides.entries.firstOrNull { (key, _) ->
            when {
                projectRootPrefix.isNotEmpty() && key.startsWith(projectRootPrefix) -> {
                    key.removePrefix(projectRootPrefix) == relPath
                }
                key.startsWith("content://") -> {
                    val decoded = Uri.decode(key).replace('\\', '/')
                    val docSuffix = decoded.substringAfterLast("/document/", decoded)
                        .substringAfter(':', decoded)
                        .trimStart('/')
                    docSuffix == relPath || decoded.endsWith("/$relPath")
                }
                else -> {
                    key.replace('\\', '/').trimStart('/') == relPath
                }
            }
        }?.value

        val mime = guessMimeType(relPath)
        val securityHeaders = buildMap {
            put("Cache-Control", "no-store")
            put("X-Content-Type-Options", "nosniff")
            if (mime == "text/html") {
                put("Content-Security-Policy", PREVIEW_CSP)
            }
        }
        if (matchingOverride != null) {
            return WebResourceResponse(
                mime,
                "UTF-8",
                200,
                "OK",
                securityHeaders,
                ByteArrayInputStream(matchingOverride.toByteArray(StandardCharsets.UTF_8))
            )
        }

        return if (project.isSafTreeUri) {
            val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(project.rootPathOrUri))
                ?: return textResponse(404, "text/plain", "Proyecto SAF no disponible.")
            var current: DocumentFile? = rootDoc
            for (segment in normalizedSegments) {
                current = current?.findFile(segment)
                if (current == null) break
            }
            if (current == null || !current.isFile) {
                return textResponse(404, "text/plain", "Recurso no encontrado: $relPath")
            }
            val stream = context.contentResolver.openInputStream(current.uri)
                ?: return textResponse(500, "text/plain", "Error abriendo recurso: $relPath")
            WebResourceResponse(mime, "UTF-8", 200, "OK", securityHeaders, stream)
        } else {
            val rootDir = File(project.rootPathOrUri)
            val target = File(rootDir, relPath)
            val rootCanonical = rootDir.canonicalPath + File.separator
            if (!target.canonicalPath.startsWith(rootCanonical) || !target.exists() || !target.isFile) {
                return textResponse(404, "text/plain", "Recurso no encontrado: $relPath")
            }
            WebResourceResponse(mime, "UTF-8", 200, "OK", securityHeaders, target.inputStream())
        }
    }

    private fun textResponse(code: Int, mime: String, msg: String): WebResourceResponse {
        val reason = when (code) {
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
        return WebResourceResponse(
            mime,
            "UTF-8",
            code,
            reason,
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
            ByteArrayInputStream(msg.toByteArray(StandardCharsets.UTF_8))
        )
    }

    private fun guessMimeType(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "css" -> "text/css"
            "js", "mjs", "cjs" -> "application/javascript"
            "json" -> "application/json"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            else -> "text/plain"
        }
    }
}

data class ValidationReport(
    val isSuccess: Boolean,
    val summary: String,
    val details: List<String> = emptyList()
)

object CodeValidator {
    fun validate(language: LanguageId, content: String): ValidationReport {
        return when (language) {
            LanguageId.JSON -> validateJson(content)
            LanguageId.XML -> validateXml(content)
            LanguageId.HTML -> validateHtml(content)
            LanguageId.LUA, LanguageId.LUAU -> validateLua(language, content)
            else -> validateBrackets(language, content)
        }
    }

    private fun validateJson(content: String): ValidationReport {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return ValidationReport(false, "Documento JSON vacío.")
        return try {
            val tokener = org.json.JSONTokener(trimmed)
            val parsed = tokener.nextValue()
            val trailing = tokener.nextClean()
            if (trailing != '\u0000') {
                return ValidationReport(false, "Contenido inesperado después de la raíz JSON ('$trailing').")
            }
            if (parsed !is JSONObject && parsed !is JSONArray) {
                return ValidationReport(false, "La raíz JSON debe ser un objeto {} o un arreglo [].")
            }
            ValidationReport(true, "JSON válido (estructura verificada).")
        } catch (e: Exception) {
            ValidationReport(false, "Error de sintaxis JSON: ${e.message ?: "formato inválido"}")
        }
    }

    private fun validateXml(content: String): ValidationReport {
        return try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(content))
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                parser.next()
            }
            ValidationReport(true, "XML bien formado (sin errores de etiquetas).")
        } catch (e: Exception) {
            ValidationReport(false, "Error XML: ${e.message ?: "etiqueta mal cerrada"}")
        }
    }

    private fun validateHtml(content: String): ValidationReport {
        val issues = mutableListOf<String>()
        if (!content.contains("<html", ignoreCase = true)) {
            issues.add("Sugerencia: falta etiqueta raíz <html>.")
        }
        val unclosedScripts = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(content).count() -
            Regex("</script>", RegexOption.IGNORE_CASE).findAll(content).count()
        if (unclosedScripts != 0) {
            issues.add("Etiquetas <script> desbalanceadas ($unclosedScripts).")
        }
        return if (issues.isEmpty()) {
            ValidationReport(true, "HTML listo para Vista Previa Web.")
        } else {
            ValidationReport(false, "Advertencias en HTML:", issues)
        }
    }

    /** Quita comentarios (--, --[[ ]]) y strings de Lua/Luau, conservando saltos de línea. */
    internal fun stripLuaNoise(src: String): String {
        val n = src.length
        val out = StringBuilder(n)

        fun longLevel(pos: Int): Int {
            if (pos >= n || src[pos] != '[') return -1
            var k = pos + 1
            var level = 0
            while (k < n && src[k] == '=') {
                level++
                k++
            }
            return if (k < n && src[k] == '[') level else -1
        }

        fun blank(from: Int, to: Int) {
            for (k in from until to) out.append(if (src[k] == '\n') '\n' else ' ')
        }

        var i = 0
        while (i < n) {
            val c = src[i]
            if (c == '-' && i + 1 < n && src[i + 1] == '-') {
                val level = longLevel(i + 2)
                if (level >= 0) {
                    val closer = "]" + "=".repeat(level) + "]"
                    val end = src.indexOf(closer, i + 4 + level)
                    val stop = if (end < 0) n else end + closer.length
                    blank(i, stop)
                    i = stop
                } else {
                    var stop = src.indexOf('\n', i)
                    if (stop < 0) stop = n
                    blank(i, stop)
                    i = stop
                }
                continue
            }
            if (c == '[') {
                val level = longLevel(i)
                if (level >= 0) {
                    val closer = "]" + "=".repeat(level) + "]"
                    val end = src.indexOf(closer, i + 2 + level)
                    val stop = if (end < 0) n else end + closer.length
                    blank(i, stop)
                    i = stop
                    continue
                }
            }
            if (c == '"' || c == '\'' || c == '`') {
                var k = i + 1
                while (k < n && src[k] != c && src[k] != '\n') {
                    if (src[k] == '\\' && k + 1 < n) k++
                    k++
                }
                val stop = if (k < n && src[k] == c) k + 1 else k
                blank(i, stop)
                i = stop
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private val luaKeywordRegex = Regex("(?<![.:\\w])(function|if|do|end|repeat|until)\\b")

    private fun validateLua(language: LanguageId, content: String): ValidationReport {
        val clean = stripLuaNoise(content)

        val brackets = validateBrackets(language, clean)
        if (!brackets.isSuccess) return brackets

        var openers = 0
        var ends = 0
        var repeats = 0
        var untils = 0
        val statementTail = Regex("(then|else|do|repeat|end)$")
        for (m in luaKeywordRegex.findAll(clean)) {
            // Luau: `x = if c then a else b` es una expresión (sin `end`); solo cuenta el `if` de sentencia.
            if (m.value == "if" && language == LanguageId.LUAU) {
                val lineStart = clean.lastIndexOf('\n', m.range.first - 1) + 1
                val prefix = clean.substring(lineStart, m.range.first).trimEnd()
                val isStatement = prefix.isEmpty() || prefix.endsWith(";") || statementTail.containsMatchIn(prefix)
                if (!isStatement) continue
            }
            when (m.value) {
                "function", "if", "do" -> openers++
                "end" -> ends++
                "repeat" -> repeats++
                "until" -> untils++
            }
        }

        val issues = mutableListOf<String>()
        if (openers != ends) {
            issues.add("Bloques function/if/do: $openers, cierres 'end': $ends.")
        }
        if (repeats != untils) {
            issues.add("Bloques 'repeat': $repeats, cierres 'until': $untils.")
        }
        return if (issues.isEmpty()) {
            ValidationReport(true, "Bloques y delimitadores balanceados en ${language.displayName}.")
        } else {
            ValidationReport(false, "Estructura ${language.displayName} desbalanceada:", issues)
        }
    }

    private fun validateBrackets(language: LanguageId, content: String): ValidationReport {
        val stack = ArrayDeque<Pair<Char, Int>>()
        var line = 1
        var inSingle = false
        var inDouble = false
        var escaped = false

        for (ch in content) {
            if (ch == '\n') {
                line++
                escaped = false
                continue
            }
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\') {
                escaped = true
                continue
            }
            if (!inSingle && ch == '"') {
                inDouble = !inDouble
                continue
            }
            if (!inDouble && ch == '\'') {
                inSingle = !inSingle
                continue
            }
            if (inSingle || inDouble) continue

            when (ch) {
                '(', '{', '[' -> stack.addLast(ch to line)
                ')', '}', ']' -> {
                    val expected = when (ch) {
                        ')' -> '('
                        '}' -> '{'
                        else -> '['
                    }
                    if (stack.isEmpty() || stack.last().first != expected) {
                        return ValidationReport(
                            false,
                            "Delimitador '$ch' inesperado en la línea $line (${language.displayName})."
                        )
                    }
                    stack.removeLast()
                }
            }
        }
        return if (stack.isNotEmpty()) {
            val unclosed = stack.last()
            ValidationReport(
                false,
                "Delimitador '${unclosed.first}' abierto en la línea ${unclosed.second} sin cerrar."
            )
        } else {
            ValidationReport(
                true,
                "Balance de paréntesis/llaves correcto en ${language.displayName} (${line} líneas)."
            )
        }
    }
}

object CodeFormatter {
    fun canFormat(language: LanguageId): Boolean = CodeFormatters.canFormat(language)

    fun format(language: LanguageId, content: String, tabWidth: Int): Result<String> =
        CodeFormatters.format(language, content, tabWidth)
}
