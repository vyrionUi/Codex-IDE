package com.example.services

import com.example.model.LanguageId
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.w3c.dom.Comment
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.ProcessingInstruction
import org.w3c.dom.Text
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

object CodeFormatters {

    fun canFormat(language: LanguageId): Boolean = when (language) {
        LanguageId.JSON,
        LanguageId.XML,
        LanguageId.HTML,
        LanguageId.CSS,
        LanguageId.JAVASCRIPT -> true
        else -> false
    }

    fun format(language: LanguageId, content: String, tabWidth: Int): Result<String> {
        val safeTabWidth = tabWidth.coerceIn(2, 8)
        return when (language) {
            LanguageId.JSON -> formatJson(content, safeTabWidth)
            LanguageId.XML -> formatXml(content, safeTabWidth)
            LanguageId.HTML -> formatHtml(content, safeTabWidth)
            LanguageId.CSS -> formatCss(content, safeTabWidth)
            LanguageId.JAVASCRIPT -> formatJavaScript(content, safeTabWidth)
            else -> Result.failure(
                UnsupportedOperationException(
                    "El formateado automático está deshabilitado para ${language.displayName} porque requiere un parser específico de ese lenguaje."
                )
            )
        }
    }

    // -------------------------------------------------------------------------
    // 1. JSON Formatter (strict single root token check via JSONTokener)
    // -------------------------------------------------------------------------
    private fun formatJson(content: String, tabWidth: Int): Result<String> = runCatching {
        val trimmed = content.trim()
        require(trimmed.isNotEmpty()) { "Documento JSON vacío." }
        val tokener = JSONTokener(trimmed)
        val parsed = tokener.nextValue()
        val trailing = tokener.nextClean()
        require(trailing == '\u0000') {
            "Contenido inesperado después de la raíz JSON ('$trailing')."
        }
        when (parsed) {
            is JSONObject -> parsed.toString(tabWidth)
            is JSONArray -> parsed.toString(tabWidth)
            else -> error("La raíz JSON debe ser un objeto {} o un arreglo [].")
        }
    }

    // -------------------------------------------------------------------------
    // 2. XML Formatter (hardened DOM parser + recursive deterministic serializer)
    // -------------------------------------------------------------------------
    private fun formatXml(content: String, tabWidth: Int): Result<String> = runCatching {
        val trimmed = content.trim()
        require(trimmed.isNotEmpty()) { "Documento XML vacío." }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        val builder = factory.newDocumentBuilder()
        // Suppress default System.err parser noise
        builder.setErrorHandler(null)
        val document: Document = builder.parse(InputSource(StringReader(trimmed)))
        val indentUnit = " ".repeat(tabWidth)

        val sb = StringBuilder()
        val xmlDeclMatch = Regex("^<\\?xml\\s+[^>]*\\?>", RegexOption.IGNORE_CASE).find(trimmed)
        if (xmlDeclMatch != null) {
            sb.append(xmlDeclMatch.value.trim()).append('\n')
        } else if (document.xmlVersion != null) {
            val enc = document.xmlEncoding ?: "utf-8"
            sb.append("<?xml version=\"${document.xmlVersion}\" encoding=\"$enc\"?>\n")
        }

        val children = document.childNodes
        var firstRootNode = true
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.DOCUMENT_TYPE_NODE) continue
            if (!firstRootNode) sb.append('\n')
            appendXmlNode(sb, node, depth = 0, indentUnit = indentUnit)
            firstRootNode = false
        }
        sb.toString().trimEnd()
    }

    private fun appendXmlNode(sb: StringBuilder, node: Node, depth: Int, indentUnit: String) {
        val indent = indentUnit.repeat(depth)
        when (node.nodeType) {
            Node.COMMENT_NODE -> {
                val comment = (node as Comment).data.trim()
                sb.append(indent).append("<!-- ").append(comment).append(" -->")
            }
            Node.PROCESSING_INSTRUCTION_NODE -> {
                val pi = node as ProcessingInstruction
                sb.append(indent).append("<?").append(pi.target)
                if (!pi.data.isNullOrBlank()) sb.append(' ').append(pi.data.trim())
                sb.append("?>")
            }
            Node.CDATA_SECTION_NODE -> {
                sb.append(indent).append("<![CDATA[").append(node.nodeValue.orEmpty()).append("]]>")
            }
            Node.TEXT_NODE -> {
                val text = (node as Text).data
                if (text.isNotBlank()) {
                    sb.append(indent).append(escapeXmlText(text.trim()))
                }
            }
            Node.ELEMENT_NODE -> {
                val el = node as Element
                sb.append(indent).append('<').append(el.tagName)
                val attrs = el.attributes
                for (a in 0 until attrs.length) {
                    val attr = attrs.item(a)
                    sb.append(' ')
                        .append(attr.nodeName)
                        .append("=\"")
                        .append(escapeXmlAttr(attr.nodeValue.orEmpty()))
                        .append('"')
                }

                val childList = mutableListOf<Node>()
                val rawChildren = el.childNodes
                for (i in 0 until rawChildren.length) {
                    val c = rawChildren.item(i)
                    if (c.nodeType == Node.TEXT_NODE && c.nodeValue.isNullOrBlank()) continue
                    childList.add(c)
                }

                when {
                    childList.isEmpty() -> {
                        sb.append(" />")
                    }
                    childList.size == 1 && childList[0].nodeType == Node.TEXT_NODE -> {
                        val inline = childList[0].nodeValue.orEmpty().trim()
                        if (!inline.contains('\n') && inline.length <= 100) {
                            sb.append('>').append(escapeXmlText(inline)).append("</").append(el.tagName).append('>')
                        } else {
                            sb.append(">\n")
                            sb.append(indentUnit.repeat(depth + 1)).append(escapeXmlText(inline)).append('\n')
                            sb.append(indent).append("</").append(el.tagName).append('>')
                        }
                    }
                    childList.any { it.nodeType == Node.TEXT_NODE } -> {
                        // Mixed content (inline spans + text): preserve children inline so text isn't corrupted
                        sb.append('>')
                        for (c in childList) {
                            when (c.nodeType) {
                                Node.TEXT_NODE -> sb.append(escapeXmlText(c.nodeValue.orEmpty()))
                                Node.CDATA_SECTION_NODE -> sb.append("<![CDATA[").append(c.nodeValue.orEmpty()).append("]]>")
                                else -> appendXmlNode(sb, c, depth = 0, indentUnit = "")
                            }
                        }
                        sb.append("</").append(el.tagName).append('>')
                    }
                    else -> {
                        sb.append(">\n")
                        childList.forEachIndexed { idx, child ->
                            appendXmlNode(sb, child, depth + 1, indentUnit)
                            if (idx < childList.lastIndex) sb.append('\n')
                        }
                        sb.append('\n').append(indent).append("</").append(el.tagName).append('>')
                    }
                }
            }
        }
    }

    private fun escapeXmlText(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(ch)
            }
        }
    }

    private fun escapeXmlAttr(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(ch)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. CSS Formatter (lexical tokenizer handling strings, url(), comments, @rules)
    // -------------------------------------------------------------------------
    private sealed interface CssItem {
        data class Comment(val text: String) : CssItem
        data class BlockOpen(val header: String) : CssItem
        data object BlockClose : CssItem
        data class Statement(val text: String) : CssItem
    }

    private fun formatCss(content: String, tabWidth: Int): Result<String> = runCatching {
        val src = content.replace("\r\n", "\n")
        val items = tokenizeCss(src)
        val indentUnit = " ".repeat(tabWidth)
        val out = StringBuilder()
        var depth = 0

        items.forEachIndexed { idx, item ->
            when (item) {
                is CssItem.Comment -> {
                    if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                    out.append(indentUnit.repeat(depth)).append(item.text).append('\n')
                }
                is CssItem.BlockOpen -> {
                    if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                    if (depth == 0 && out.isNotEmpty() && !out.endsWith("\n\n")) {
                        // Add visual separation between top-level CSS blocks unless preceded directly by a comment
                        val prev = items.getOrNull(idx - 1)
                        if (prev != null && prev !is CssItem.Comment) {
                            out.append('\n')
                        }
                    }
                    out.append(indentUnit.repeat(depth))
                        .append(normalizeCssHeader(item.header))
                        .append(" {\n")
                    depth++
                }
                is CssItem.BlockClose -> {
                    depth = (depth - 1).coerceAtLeast(0)
                    if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                    out.append(indentUnit.repeat(depth)).append("}\n")
                }
                is CssItem.Statement -> {
                    if (out.isNotEmpty() && !out.endsWith("\n")) out.append('\n')
                    out.append(indentUnit.repeat(depth))
                        .append(normalizeCssStatement(item.text))
                        .append('\n')
                }
            }
        }
        out.toString().trimEnd()
    }

    private fun tokenizeCss(src: String): List<CssItem> {
        val items = mutableListOf<CssItem>()
        val buf = StringBuilder()
        val n = src.length
        var i = 0
        var braceDepth = 0
        var parenDepth = 0

        while (i < n) {
            val ch = src[i]
            // Comment /* ... */
            if (ch == '/' && i + 1 < n && src[i + 1] == '*') {
                val end = src.indexOf("*/", i + 2)
                require(end >= 0) { "Comentario CSS /* sin cerrar." }
                val comment = src.substring(i, end + 2)
                if (buf.isNotBlank() && parenDepth == 0) {
                    // Preserve inline comments attached before statement end when inside value; emit standalone when empty
                    buf.append(' ').append(comment)
                } else if (buf.isBlank()) {
                    items.add(CssItem.Comment(comment))
                } else {
                    buf.append(comment)
                }
                i = end + 2
                continue
            }

            // String '...' or "..."
            if (ch == '"' || ch == '\'') {
                val start = i
                i++
                while (i < n) {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (src[i] == ch) {
                        i++
                        break
                    }
                    i++
                }
                require(i <= n && (i > start + 1 && src[i - 1] == ch)) {
                    "Cadena CSS sin cerrar."
                }
                buf.append(src, start, i)
                continue
            }

            if (ch == '(') parenDepth++
            else if (ch == ')') parenDepth = (parenDepth - 1).coerceAtLeast(0)

            if (parenDepth == 0) {
                when (ch) {
                    '{' -> {
                        braceDepth++
                        val header = buf.toString().trim()
                        buf.clear()
                        items.add(CssItem.BlockOpen(header))
                        i++
                        continue
                    }
                    '}' -> {
                        braceDepth--
                        require(braceDepth >= 0) { "Llave de cierre '}' inesperada en CSS." }
                        val leftover = buf.toString().trim()
                        buf.clear()
                        if (leftover.isNotEmpty()) {
                            items.add(CssItem.Statement(leftover.trimEnd(';') + ";"))
                        }
                        items.add(CssItem.BlockClose)
                        i++
                        continue
                    }
                    ';' -> {
                        val stmt = buf.toString().trim()
                        buf.clear()
                        if (stmt.isNotEmpty()) {
                            items.add(CssItem.Statement("$stmt;"))
                        }
                        i++
                        continue
                    }
                }
            }

            buf.append(ch)
            i++
        }

        require(braceDepth == 0) { "Faltan ${braceDepth} llave(s) de cierre '}' en CSS." }
        val trailing = buf.toString().trim()
        if (trailing.isNotEmpty()) {
            items.add(CssItem.Statement(trailing))
        }
        return items
    }

    private fun normalizeCssHeader(raw: String): String {
        return collapseCssWhitespaceOutsideStrings(raw)
            .replace(Regex("\\s*,\\s*"), ", ")
            .trim()
    }

    private fun normalizeCssStatement(raw: String): String {
        val trimmed = raw.trim()
        val hasSemi = trimmed.endsWith(";")
        val body = if (hasSemi) trimmed.dropLast(1).trim() else trimmed
        val colonIdx = findTopLevelCharOutsideParensAndStrings(body, ':')
        val formattedBody = if (colonIdx > 0 && !body.startsWith("@")) {
            val prop = body.substring(0, colonIdx).trim()
            val value = collapseCssWhitespaceOutsideStrings(body.substring(colonIdx + 1).trim())
            "$prop: $value"
        } else {
            collapseCssWhitespaceOutsideStrings(body)
        }
        return if (hasSemi) "$formattedBody;" else formattedBody
    }

    private fun findTopLevelCharOutsideParensAndStrings(text: String, target: Char): Int {
        var i = 0
        var paren = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '"' || c == '\'') {
                val q = c
                i++
                while (i < text.length) {
                    if (text[i] == '\\' && i + 1 < text.length) {
                        i += 2
                        continue
                    }
                    if (text[i] == q) break
                    i++
                }
            } else if (c == '(') {
                paren++
            } else if (c == ')') {
                paren = (paren - 1).coerceAtLeast(0)
            } else if (c == target && paren == 0) {
                return i
            }
            i++
        }
        return -1
    }

    private fun collapseCssWhitespaceOutsideStrings(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        var pendingSpace = false
        while (i < input.length) {
            val c = input[i]
            if (c == '"' || c == '\'') {
                if (pendingSpace && sb.isNotEmpty()) sb.append(' ')
                pendingSpace = false
                val start = i
                i++
                while (i < input.length) {
                    if (input[i] == '\\' && i + 1 < input.length) {
                        i += 2
                        continue
                    }
                    if (input[i] == c) {
                        i++
                        break
                    }
                    i++
                }
                sb.append(input, start, i)
                continue
            }
            if (c.isWhitespace()) {
                pendingSpace = true
                i++
                continue
            }
            if (pendingSpace && sb.isNotEmpty() && c != ',' && c != ')') {
                val last = sb.last()
                if (last != '(') sb.append(' ')
            }
            pendingSpace = false
            sb.append(c)
            i++
        }
        return sb.toString().trim()
    }

    // -------------------------------------------------------------------------
    // 4. JavaScript Formatter (real lexer: strings, templates, regexes, comments, parenDepth)
    // -------------------------------------------------------------------------
    private enum class JsTokType {
        WORD, NUMBER, STRING, TEMPLATE, REGEX, LINE_COMMENT, BLOCK_COMMENT, PUNCT, NEWLINE
    }

    private data class JsToken(
        val type: JsTokType,
        val text: String,
        val newlineCount: Int = 0
    )

    private fun formatJavaScript(content: String, tabWidth: Int): Result<String> = runCatching {
        val src = content.replace("\r\n", "\n")
        val tokens = tokenizeJavaScript(src)
        validateJsDelimiters(tokens)

        val indentUnit = " ".repeat(tabWidth)
        val out = StringBuilder()
        var indentLevel = 0
        var parenDepth = 0
        var bracketDepth = 0
        var atLineStart = true
        var lastSig: JsToken? = null
        var blankPending = false

        fun writeIndent() {
            if (atLineStart) {
                if (blankPending && out.isNotEmpty()) {
                    out.append('\n')
                }
                blankPending = false
                out.append(indentUnit.repeat(indentLevel))
                atLineStart = false
            }
        }

        fun newLine(extraBlank: Boolean = false) {
            if (!atLineStart) {
                out.append('\n')
                atLineStart = true
            }
            if (extraBlank && out.isNotEmpty()) {
                blankPending = true
            }
        }

        fun needsSpaceBefore(prev: JsToken?, curr: JsToken): Boolean {
            if (prev == null || atLineStart) return false
            val p = prev.text
            val c = curr.text

            // No space right after unary/opening tokens
            if (p == "(" || p == "[" || p == "." || p == "?." || p == "...") return false
            // No space before closing/separator punctuation
            if (c == ")" || c == "]" || c == ";" || c == "," || c == "." || c == "?.") return false

            // Increment/decrement
            if (c == "++" || c == "--") {
                return prev.type != JsTokType.WORD && prev.type != JsTokType.NUMBER && p != ")" && p != "]"
            }
            if (p == "++" || p == "--") {
                return curr.type == JsTokType.WORD || curr.type == JsTokType.NUMBER
            }

            // Function/call parentheses: space after control keywords, none after identifier/expression
            if (c == "(") {
                return p in CONTROL_KEYWORDS_WITH_PAREN || p == "=>" || p == ":" || p == "=" || p == "return" ||
                    p == "throw" || p == "await" || p == "typeof" || p == "new" || p == "case" ||
                    isBinaryJsOperator(p)
            }
            if (c == "[") {
                return p in CONTROL_KEYWORDS_WITH_PAREN || p == "=" || p == ":" || p == "return" ||
                    p == "," || isBinaryJsOperator(p)
            }
            if (c == ":") return false
            if (p == ":") return true
            if (p == "," || p == ";") return true

            // Unary !, ~, +, - when at expression start
            if (p == "!" || p == "~") return false

            if (c == "{" || p == "=>") return true
            if (isBinaryJsOperator(p) || isBinaryJsOperator(c)) return true
            if ((prev.type == JsTokType.WORD || prev.type == JsTokType.NUMBER || prev.type == JsTokType.STRING ||
                    prev.type == JsTokType.TEMPLATE || prev.type == JsTokType.REGEX || p == ")" || p == "]") &&
                (curr.type == JsTokType.WORD || curr.type == JsTokType.NUMBER || curr.type == JsTokType.STRING ||
                    curr.type == JsTokType.TEMPLATE || curr.type == JsTokType.REGEX)
            ) {
                return true
            }
            if (p == "}") return c != "," && c != ";" && c != ")" && c != "]"
            return false
        }

        var idx = 0
        while (idx < tokens.size) {
            val tok = tokens[idx]
            when (tok.type) {
                JsTokType.NEWLINE -> {
                    if (parenDepth == 0 && bracketDepth == 0) {
                        if (!atLineStart) newLine(extraBlank = tok.newlineCount >= 2)
                        else if (tok.newlineCount >= 2 && out.isNotEmpty()) blankPending = true
                    } else if (!atLineStart && lastSig != null && lastSig.text !in listOf("(", "[", ",")) {
                        // Preserve compact line inside parens cleanly with space when appropriate
                    }
                }
                JsTokType.LINE_COMMENT -> {
                    if (!atLineStart) {
                        out.append(' ')
                    } else {
                        writeIndent()
                    }
                    out.append(tok.text)
                    newLine()
                }
                JsTokType.BLOCK_COMMENT -> {
                    if (tok.text.contains('\n')) {
                        newLine()
                        val lines = tok.text.split('\n')
                        lines.forEachIndexed { li, line ->
                            if (li > 0) out.append('\n')
                            out.append(indentUnit.repeat(indentLevel))
                            val t = line.trim()
                            if (t.startsWith("*")) out.append(' ').append(t) else out.append(t)
                        }
                        atLineStart = false
                        newLine()
                    } else {
                        if (!atLineStart) out.append(' ') else writeIndent()
                        out.append(tok.text)
                    }
                }
                JsTokType.PUNCT -> {
                    when (tok.text) {
                        "{" -> {
                            if (needsSpaceBefore(lastSig, tok)) out.append(' ')
                            writeIndent()
                            out.append('{')
                            val nextNonNl = nextSignificantJsToken(tokens, idx + 1)
                            if (nextNonNl?.text == "}") {
                                // Keep empty {} compact on same line
                                idx = tokens.indexOfFirstFrom(idx + 1) { it === nextNonNl }
                                out.append('}')
                                lastSig = nextNonNl
                            } else {
                                indentLevel++
                                newLine()
                                lastSig = tok
                            }
                        }
                        "}" -> {
                            indentLevel = (indentLevel - 1).coerceAtLeast(0)
                            newLine()
                            blankPending = false
                            writeIndent()
                            out.append('}')
                            lastSig = tok
                            val nextSig = nextSignificantJsToken(tokens, idx + 1)
                            val staysInlineAfterClose = nextSig?.text in listOf("else", "catch", "finally", ")", "]", ",", ";", ".")
                            if (!staysInlineAfterClose) {
                                newLine()
                            }
                        }
                        ";" -> {
                            writeIndent()
                            out.append(';')
                            lastSig = tok
                            if (parenDepth == 0 && bracketDepth == 0) {
                                val nextSameLine = nextSameLineJsToken(tokens, idx + 1)
                                if (nextSameLine?.type != JsTokType.LINE_COMMENT) {
                                    newLine()
                                }
                            }
                        }
                        "(" -> {
                            if (needsSpaceBefore(lastSig, tok)) out.append(' ')
                            writeIndent()
                            out.append('(')
                            parenDepth++
                            lastSig = tok
                        }
                        ")" -> {
                            parenDepth = (parenDepth - 1).coerceAtLeast(0)
                            writeIndent()
                            out.append(')')
                            lastSig = tok
                        }
                        "[" -> {
                            if (needsSpaceBefore(lastSig, tok)) out.append(' ')
                            writeIndent()
                            out.append('[')
                            bracketDepth++
                            lastSig = tok
                        }
                        "]" -> {
                            bracketDepth = (bracketDepth - 1).coerceAtLeast(0)
                            writeIndent()
                            out.append(']')
                            lastSig = tok
                        }
                        else -> {
                            if (needsSpaceBefore(lastSig, tok)) out.append(' ')
                            writeIndent()
                            out.append(tok.text)
                            lastSig = tok
                        }
                    }
                }
                else -> {
                    if (needsSpaceBefore(lastSig, tok)) out.append(' ')
                    writeIndent()
                    out.append(tok.text)
                    lastSig = tok
                }
            }
            idx++
        }

        out.toString().trimEnd()
    }

    private val CONTROL_KEYWORDS_WITH_PAREN = setOf(
        "if", "for", "while", "switch", "catch", "with"
    )

    private val JS_REGEX_PRECEDING_KEYWORDS = setOf(
        "return", "throw", "case", "else", "do", "yield", "await", "typeof",
        "void", "delete", "in", "instanceof", "of", "new", "export", "default"
    )

    private val MULTI_CHAR_JS_OPS = listOf(
        "===", "!==", ">>>=", ">>>", ">>=", "<<=", "**=", "&&=", "||=", "??=",
        "=>", "?.", "??", "&&", "||", "==", "!=", "<=", ">=", "++", "--",
        "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<", ">>", "**", "..."
    )

    private fun isBinaryJsOperator(s: String): Boolean = s in setOf(
        "=", "+=", "-=", "*=", "/=", "%=", "**=", "&&=", "||=", "??=", "&=", "|=", "^=", "<<=", ">>=", ">>>=",
        "+", "-", "*", "/", "%", "**", "==", "===", "!=", "!==", "<", "<=", ">", ">=",
        "&&", "||", "??", "&", "|", "^", "<<", ">>", ">>>", "=>", "?",
        "in", "instanceof", "of"
    )

    private fun tokenizeJavaScript(src: String): List<JsToken> {
        val tokens = mutableListOf<JsToken>()
        var i = 0
        val n = src.length
        var lastSig: JsToken? = null

        fun canStartRegex(): Boolean {
            val prev = lastSig ?: return true
            if (prev.type == JsTokType.WORD) return prev.text in JS_REGEX_PRECEDING_KEYWORDS
            if (prev.type == JsTokType.PUNCT) {
                return prev.text != ")" && prev.text != "]" && prev.text != "++" && prev.text != "--"
            }
            return false
        }

        while (i < n) {
            val ch = src[i]
            if (ch == '\n') {
                var nlCount = 0
                while (i < n && (src[i] == '\n' || src[i] == ' ' || src[i] == '\t')) {
                    if (src[i] == '\n') nlCount++
                    i++
                }
                tokens.add(JsToken(JsTokType.NEWLINE, "\n", nlCount))
                continue
            }
            if (ch == ' ' || ch == '\t') {
                i++
                continue
            }

            // Line comment
            if (ch == '/' && i + 1 < n && src[i + 1] == '/') {
                val end = src.indexOf('\n', i + 2).let { if (it < 0) n else it }
                tokens.add(JsToken(JsTokType.LINE_COMMENT, src.substring(i, end)))
                i = end
                continue
            }

            // Block comment
            if (ch == '/' && i + 1 < n && src[i + 1] == '*') {
                val end = src.indexOf("*/", i + 2)
                require(end >= 0) { "Comentario JS /* sin cerrar." }
                tokens.add(JsToken(JsTokType.BLOCK_COMMENT, src.substring(i, end + 2)))
                i = end + 2
                continue
            }

            // Regex literal /.../flags
            if (ch == '/' && canStartRegex()) {
                val start = i
                i++
                var inCharClass = false
                var closed = false
                while (i < n && src[i] != '\n') {
                    val rc = src[i]
                    if (rc == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (rc == '[') inCharClass = true
                    else if (rc == ']') inCharClass = false
                    else if (rc == '/' && !inCharClass) {
                        i++
                        closed = true
                        break
                    }
                    i++
                }
                if (closed) {
                    while (i < n && src[i].isLetter()) i++
                    val tok = JsToken(JsTokType.REGEX, src.substring(start, i))
                    tokens.add(tok)
                    lastSig = tok
                    continue
                } else {
                    // Fallback to division operator if not actually a closed regex
                    i = start
                }
            }

            // Template literal `...${...}...`
            if (ch == '`') {
                val start = i
                i++
                var closed = false
                while (i < n) {
                    val tc = src[i]
                    if (tc == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (tc == '$' && i + 1 < n && src[i + 1] == '{') {
                        i += 2
                        var depth = 1
                        while (i < n && depth > 0) {
                            val ic = src[i]
                            when (ic) {
                                '\\' -> i += if (i + 1 < n) 2 else 1
                                '"', '\'', '`' -> {
                                    // Skip quoted string inside interpolation
                                    val q = ic
                                    i++
                                    while (i < n) {
                                        if (src[i] == '\\' && i + 1 < n) {
                                            i += 2
                                            continue
                                        }
                                        if (src[i] == q) {
                                            i++
                                            break
                                        }
                                        i++
                                    }
                                }
                                '{' -> {
                                    depth++
                                    i++
                                }
                                '}' -> {
                                    depth--
                                    i++
                                }
                                else -> i++
                            }
                        }
                        continue
                    }
                    if (tc == '`') {
                        i++
                        closed = true
                        break
                    }
                    i++
                }
                require(closed) { "Template literal `...` sin cerrar en JavaScript." }
                val tok = JsToken(JsTokType.TEMPLATE, src.substring(start, i))
                tokens.add(tok)
                lastSig = tok
                continue
            }

            // Strings "..." / '...'
            if (ch == '"' || ch == '\'') {
                val start = i
                i++
                var closed = false
                while (i < n && src[i] != '\n') {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                        continue
                    }
                    if (src[i] == ch) {
                        i++
                        closed = true
                        break
                    }
                    i++
                }
                require(closed) { "Cadena JavaScript sin cerrar." }
                val tok = JsToken(JsTokType.STRING, src.substring(start, i))
                tokens.add(tok)
                lastSig = tok
                continue
            }

            // Numbers
            if (ch.isDigit() || (ch == '.' && i + 1 < n && src[i + 1].isDigit())) {
                val start = i
                while (i < n && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '.')) i++
                val tok = JsToken(JsTokType.NUMBER, src.substring(start, i))
                tokens.add(tok)
                lastSig = tok
                continue
            }

            // Identifiers / Keywords
            if (ch.isLetter() || ch == '_' || ch == '$') {
                val start = i
                while (i < n && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '$')) i++
                val tok = JsToken(JsTokType.WORD, src.substring(start, i))
                tokens.add(tok)
                lastSig = tok
                continue
            }

            // Multi-char operators
            val multiOp = MULTI_CHAR_JS_OPS.firstOrNull { src.startsWith(it, i) }
            if (multiOp != null) {
                val tok = JsToken(JsTokType.PUNCT, multiOp)
                tokens.add(tok)
                lastSig = tok
                i += multiOp.length
                continue
            }

            val tok = JsToken(JsTokType.PUNCT, ch.toString())
            tokens.add(tok)
            lastSig = tok
            i++
        }
        return tokens
    }

    private fun validateJsDelimiters(tokens: List<JsToken>) {
        val stack = ArrayDeque<Char>()
        for (tok in tokens) {
            if (tok.type != JsTokType.PUNCT) continue
            when (tok.text) {
                "{", "(", "[" -> stack.addLast(tok.text[0])
                "}", ")", "]" -> {
                    val expected = when (tok.text) {
                        "}" -> '{'
                        ")" -> '('
                        else -> '['
                    }
                    require(stack.isNotEmpty() && stack.last() == expected) {
                        "Error de sintaxis JS: delimitador '${tok.text}' desbalanceado."
                    }
                    stack.removeLast()
                }
            }
        }
        require(stack.isEmpty()) {
            "Error de sintaxis JS: delimitador '${stack.last()}' sin cerrar."
        }
    }

    private fun nextSignificantJsToken(tokens: List<JsToken>, startIdx: Int): JsToken? {
        for (i in startIdx until tokens.size) {
            val t = tokens[i]
            if (t.type != JsTokType.NEWLINE && t.type != JsTokType.LINE_COMMENT && t.type != JsTokType.BLOCK_COMMENT) {
                return t
            }
        }
        return null
    }

    private fun nextSameLineJsToken(tokens: List<JsToken>, startIdx: Int): JsToken? {
        for (i in startIdx until tokens.size) {
            val t = tokens[i]
            if (t.type == JsTokType.NEWLINE) return null
            return t
        }
        return null
    }

    private inline fun List<JsToken>.indexOfFirstFrom(startIdx: Int, predicate: (JsToken) -> Boolean): Int {
        for (i in startIdx until size) {
            if (predicate(this[i])) return i
        }
        return startIdx
    }

    // -------------------------------------------------------------------------
    // 5. HTML5 Formatter (real tag tokenizer + void tags + embedded CSS/JS)
    // -------------------------------------------------------------------------
    private sealed interface HtmlTok {
        data class Doctype(val raw: String) : HtmlTok
        data class Comment(val raw: String) : HtmlTok
        data class OpenTag(val name: String, val raw: String, val selfClosing: Boolean) : HtmlTok
        data class CloseTag(val name: String) : HtmlTok
        data class Text(val raw: String) : HtmlTok
        data class RawBlock(val openRaw: String, val tagName: String, val body: String, val closeRaw: String) : HtmlTok
    }

    private val HTML_VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    private val HTML_RAW_PRESERVE_TAGS = setOf("pre", "textarea")

    private fun formatHtml(content: String, tabWidth: Int): Result<String> = runCatching {
        val tokens = tokenizeHtml(content.replace("\r\n", "\n"))
        val indentUnit = " ".repeat(tabWidth)
        val out = StringBuilder()
        val openStack = ArrayDeque<String>()

        var i = 0
        while (i < tokens.size) {
            when (val tok = tokens[i]) {
                is HtmlTok.Doctype -> {
                    appendHtmlLine(out, indentUnit.repeat(openStack.size), tok.raw.trim())
                }
                is HtmlTok.Comment -> {
                    appendHtmlLine(out, indentUnit.repeat(openStack.size), tok.raw.trim())
                }
                is HtmlTok.RawBlock -> {
                    val indent = indentUnit.repeat(openStack.size)
                    val innerIndent = indentUnit.repeat(openStack.size + 1)
                    when {
                        tok.tagName in HTML_RAW_PRESERVE_TAGS -> {
                            appendHtmlLine(out, indent, "${tok.openRaw}${tok.body}${tok.closeRaw}")
                        }
                        tok.body.isBlank() -> {
                            appendHtmlLine(out, indent, "${tok.openRaw}${tok.closeRaw}")
                        }
                        tok.tagName == "style" -> {
                            val formattedCss = formatCss(tok.body, tabWidth).getOrElse { tok.body.trim() }
                            appendHtmlLine(out, indent, tok.openRaw)
                            formattedCss.lines().forEach { line ->
                                if (line.isBlank()) out.append('\n')
                                else appendHtmlLine(out, innerIndent, line)
                            }
                            appendHtmlLine(out, indent, tok.closeRaw)
                        }
                        tok.tagName == "script" -> {
                            val formattedJs = formatJavaScript(tok.body, tabWidth).getOrElse { tok.body.trim() }
                            appendHtmlLine(out, indent, tok.openRaw)
                            formattedJs.lines().forEach { line ->
                                if (line.isBlank()) out.append('\n')
                                else appendHtmlLine(out, innerIndent, line)
                            }
                            appendHtmlLine(out, indent, tok.closeRaw)
                        }
                        else -> {
                            appendHtmlLine(out, indent, "${tok.openRaw}${tok.body}${tok.closeRaw}")
                        }
                    }
                }
                is HtmlTok.OpenTag -> {
                    val indent = indentUnit.repeat(openStack.size)
                    val next1 = tokens.getOrNull(i + 1)
                    val next2 = tokens.getOrNull(i + 2)
                    // Keep compact <tag>single short text</tag> on one line
                    if (!tok.selfClosing &&
                        tok.name.lowercase() !in HTML_VOID_TAGS &&
                        next1 is HtmlTok.Text &&
                        next2 is HtmlTok.CloseTag &&
                        next2.name.equals(tok.name, ignoreCase = true) &&
                        !next1.raw.contains('\n') &&
                        next1.raw.trim().length <= 80
                    ) {
                        appendHtmlLine(
                            out,
                            indent,
                            "${tok.raw.trim()}${next1.raw.trim()}</${next2.name}>"
                        )
                        i += 3
                        continue
                    }

                    appendHtmlLine(out, indent, tok.raw.trim())
                    if (!tok.selfClosing && tok.name.lowercase() !in HTML_VOID_TAGS) {
                        openStack.addLast(tok.name.lowercase())
                    }
                }
                is HtmlTok.CloseTag -> {
                    val lower = tok.name.lowercase()
                    if (openStack.contains(lower)) {
                        while (openStack.isNotEmpty()) {
                            val popped = openStack.removeLast()
                            if (popped == lower) break
                        }
                    }
                    appendHtmlLine(out, indentUnit.repeat(openStack.size), "</${tok.name}>")
                }
                is HtmlTok.Text -> {
                    val trimmed = tok.raw.trim()
                    if (trimmed.isNotEmpty()) {
                        val lines = trimmed.lines()
                        val indent = indentUnit.repeat(openStack.size)
                        lines.forEach { l ->
                            val clean = l.trim()
                            if (clean.isNotEmpty()) appendHtmlLine(out, indent, clean)
                        }
                    }
                }
            }
            i++
        }
        out.toString().trimEnd()
    }

    private fun appendHtmlLine(sb: StringBuilder, indent: String, content: String) {
        if (sb.isNotEmpty()) sb.append('\n')
        sb.append(indent).append(content)
    }

    private fun tokenizeHtml(src: String): List<HtmlTok> {
        val tokens = mutableListOf<HtmlTok>()
        val n = src.length
        var i = 0

        while (i < n) {
            val lt = src.indexOf('<', i)
            if (lt < 0) {
                val tail = src.substring(i)
                if (tail.isNotBlank()) tokens.add(HtmlTok.Text(tail))
                break
            }
            if (lt > i) {
                val text = src.substring(i, lt)
                if (text.isNotBlank()) tokens.add(HtmlTok.Text(text))
            }

            // Comment <!-- ... -->
            if (src.startsWith("<!--", lt)) {
                val end = src.indexOf("-->", lt + 4)
                val closeAt = if (end >= 0) end + 3 else n
                tokens.add(HtmlTok.Comment(src.substring(lt, closeAt)))
                i = closeAt
                continue
            }

            // Doctype / Processing instruction
            if (src.startsWith("<!", lt) || src.startsWith("<?", lt)) {
                val gt = findHtmlTagClose(src, lt + 2)
                val closeAt = if (gt >= 0) gt + 1 else n
                tokens.add(HtmlTok.Doctype(src.substring(lt, closeAt)))
                i = closeAt
                continue
            }

            // Closing tag </...>
            if (src.startsWith("</", lt)) {
                val gt = findHtmlTagClose(src, lt + 2)
                if (gt < 0) {
                    tokens.add(HtmlTok.Text(src.substring(lt)))
                    break
                }
                val name = src.substring(lt + 2, gt).trim()
                tokens.add(HtmlTok.CloseTag(name))
                i = gt + 1
                continue
            }

            // Opening tag <tag ...>
            val gt = findHtmlTagClose(src, lt + 1)
            if (gt < 0) {
                tokens.add(HtmlTok.Text(src.substring(lt)))
                break
            }
            val rawTag = src.substring(lt, gt + 1)
            val inner = src.substring(lt + 1, gt).trim()
            val selfClosing = inner.endsWith("/")
            val tagName = inner.trimEnd('/').trim().takeWhile { !it.isWhitespace() && it != '/' }
            val lowerTag = tagName.lowercase()

            if (!selfClosing && (lowerTag == "script" || lowerTag == "style" || lowerTag in HTML_RAW_PRESERVE_TAGS)) {
                val closeRegex = Regex("</$lowerTag\\s*>", RegexOption.IGNORE_CASE)
                val match = closeRegex.find(src, gt + 1)
                if (match != null) {
                    val body = src.substring(gt + 1, match.range.first)
                    tokens.add(HtmlTok.RawBlock(rawTag, lowerTag, body, match.value))
                    i = match.range.last + 1
                    continue
                }
            }

            tokens.add(HtmlTok.OpenTag(tagName, rawTag, selfClosing))
            i = gt + 1
        }
        return tokens
    }

    private fun findHtmlTagClose(src: String, startIdx: Int): Int {
        var i = startIdx
        while (i < src.length) {
            val ch = src[i]
            if (ch == '"' || ch == '\'') {
                val q = ch
                i++
                while (i < src.length && src[i] != q) i++
            } else if (ch == '>') {
                return i
            }
            i++
        }
        return -1
    }
}
