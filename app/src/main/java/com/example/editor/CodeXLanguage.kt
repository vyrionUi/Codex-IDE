package com.example.editor

import android.os.Bundle
import com.example.model.LanguageId
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.StyleReceiver
import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.lang.format.Formatter
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandleResult
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler
import io.github.rosemoe.sora.lang.styling.CodeBlock
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.SpanFactory
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CodeXLanguage(
    private val languageId: LanguageId,
    private val tabWidth: Int
) : Language {

    private val profile = LanguageProfiles.forLanguage(languageId)
    private val analyzer = CodeXAnalyzeManager(languageId, profile)

    private val symbolPairs = SymbolPairMatch.DefaultSymbolPairs().apply {
        if (profile.isTagLanguage) {
            putPair('<', SymbolPairMatch.SymbolPair("<", ">"))
        }
        putPair('`', SymbolPairMatch.SymbolPair("`", "`"))
    }

    private val newlineHandlers: Array<NewlineHandler> = arrayOf(CodeXNewlineHandler(profile, tabWidth))

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getInterruptionLevel(): Int = Language.INTERRUPTION_LEVEL_STRONG

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
        if (!languageId.hasAutocomplete) return
        val prefix = CompletionHelper.computePrefix(content, position) { ch ->
            ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '@' || ch == '#' || ch == '<' || ch == '$'
        }
        if (prefix.isEmpty()) return
        val lowerPrefix = prefix.lowercase()

        val addedLabels = HashSet<String>()
        profile.completions.forEach { item ->
            if (item.label.lowercase().startsWith(lowerPrefix) && addedLabels.add(item.label)) {
                publisher.addItem(
                    SimpleCompletionItem(
                        item.label,
                        item.description,
                        prefix.length,
                        item.insertText
                    )
                )
            }
        }
        profile.keywords.forEach { kw ->
            if (kw.lowercase().startsWith(lowerPrefix) && addedLabels.add(kw)) {
                publisher.addItem(
                    SimpleCompletionItem(kw, "Palabra clave (${languageId.displayName})", prefix.length, kw)
                )
            }
        }
        profile.typesAndBuiltins.forEach { sym ->
            if (sym.lowercase().startsWith(lowerPrefix) && addedLabels.add(sym)) {
                publisher.addItem(
                    SimpleCompletionItem(sym, "Símbolo / Tipo", prefix.length, sym)
                )
            }
        }
    }

    override fun getIndentAdvance(content: ContentReference, line: Int, column: Int): Int {
        val lineText = content.getLine(line)
        val beforeCursor = lineText.substring(0, column.coerceAtMost(lineText.length)).trimEnd()
        return if (beforeCursor.endsWith("{") || beforeCursor.endsWith(":") || beforeCursor.endsWith("(")) {
            tabWidth
        } else {
            0
        }
    }

    override fun useTab(): Boolean = false

    override fun getFormatter(): Formatter = EmptyLanguage.EmptyFormatter.INSTANCE

    override fun getSymbolPairs(): SymbolPairMatch = symbolPairs

    override fun getNewlineHandlers(): Array<NewlineHandler> = newlineHandlers

    override fun destroy() {
        analyzer.destroy()
    }
}

private class CodeXNewlineHandler(
    private val profile: LanguageProfile,
    private val tabWidth: Int
) : NewlineHandler {

    override fun matchesRequirement(
        text: io.github.rosemoe.sora.text.Content,
        position: CharPosition,
        style: Styles?
    ): Boolean = true

    override fun handleNewline(
        text: io.github.rosemoe.sora.text.Content,
        position: CharPosition,
        style: Styles?,
        tabSize: Int
    ): NewlineHandleResult {
        val lineStr = text.getLineString(position.line)
        val col = position.column.coerceAtMost(lineStr.length)
        val before = lineStr.substring(0, col)
        val after = lineStr.substring(col)

        val currentIndent = before.takeWhile { it == ' ' || it == '\t' }
        val trimmedBefore = before.trimEnd()
        val trimmedAfter = after.trimStart()
        val unit = " ".repeat(tabWidth.coerceAtLeast(2))

        val opensBlock = trimmedBefore.endsWith("{") ||
            trimmedBefore.endsWith("[") ||
            trimmedBefore.endsWith("(") ||
            (profile.supportsHashComment && trimmedBefore.endsWith(":")) ||
            (profile.isLua && opensLuaBlock(trimmedBefore)) ||
            (profile.isTagLanguage && trimmedBefore.endsWith(">") && !trimmedBefore.endsWith("/>") && !trimmedBefore.contains("</"))

        val closesBlockRightAfter = (trimmedBefore.endsWith("{") && trimmedAfter.startsWith("}")) ||
            (trimmedBefore.endsWith("[") && trimmedAfter.startsWith("]")) ||
            (trimmedBefore.endsWith("(") && trimmedAfter.startsWith(")"))

        return if (closesBlockRightAfter) {
            val inner = "\n$currentIndent$unit\n$currentIndent"
            NewlineHandleResult(inner, currentIndent.length + 1)
        } else if (opensBlock) {
            NewlineHandleResult("\n$currentIndent$unit", 0)
        } else {
            NewlineHandleResult("\n$currentIndent", 0)
        }
    }
}

private val LUA_BLOCK_OPENER = Regex("""(^|[\s;)])(then|do|else|repeat)$""")
private val LUA_END_WORD = Regex("""\bend\b""")
private val LUA_FUNCTION_HEADER = Regex("""(^|[\s=({,])function\b[^\n]*\)(\s*:\s*[^\n]+)?$""")

internal fun opensLuaBlock(trimmedLine: String): Boolean {
    // Quita un comentario de línea final (--) para evaluar el código real
    val code = trimmedLine.substringBefore("--").trimEnd()
    if (code.isEmpty()) return false
    if (LUA_BLOCK_OPENER.containsMatchIn(code)) return true
    if (LUA_FUNCTION_HEADER.containsMatchIn(code) && !LUA_END_WORD.containsMatchIn(code)) return true
    return false
}

internal class CodeXAnalyzeManager(
    private val languageId: LanguageId,
    private val profile: LanguageProfile
) : AnalyzeManager {

    companion object {
        private const val SYNC_RESET_MAX_LINES = 80
        private const val SYNC_RESET_MAX_CHARS = 4_000
        private const val TYPING_DEBOUNCE_MS = 45L
        private const val CODE_BLOCK_MAX_CHARS = 200_000
    }

    private var receiver: StyleReceiver? = null
    private var contentRef: ContentReference? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null

    override fun setReceiver(receiver: StyleReceiver?) {
        this.receiver = receiver
    }

    override fun reset(content: ContentReference, extraArguments: Bundle) {
        this.contentRef = content
        activeJob?.cancel()
        val lineCount = content.lineCount.coerceAtLeast(1)
        val length = content.length
        if (lineCount <= SYNC_RESET_MAX_LINES && length <= SYNC_RESET_MAX_CHARS) {
            val snapshot = content.reference.toString()
            val styles = tokenize(snapshot) { true }
            if (styles != null) {
                receiver?.setStyles(this@CodeXAnalyzeManager, styles)
            }
        } else {
            // Emit instant O(lineCount) baseline spans so typing/opening remains non-blocking
            receiver?.setStyles(this@CodeXAnalyzeManager, buildBaselineStyles(lineCount))
            scheduleAnalysis(immediate = true)
        }
    }

    override fun insert(start: CharPosition, end: CharPosition, insertedContent: CharSequence) {
        scheduleAnalysis(immediate = false)
    }

    override fun delete(start: CharPosition, end: CharPosition, deletedContent: CharSequence) {
        scheduleAnalysis(immediate = false)
    }

    override fun rerun() {
        scheduleAnalysis(immediate = true)
    }

    override fun destroy() {
        activeJob?.cancel()
        scope.cancel()
        receiver = null
        contentRef = null
    }

    private fun scheduleAnalysis(immediate: Boolean) {
        val ref = contentRef ?: return
        activeJob?.cancel()
        activeJob = scope.launch {
            if (!immediate) delay(TYPING_DEBOUNCE_MS)
            if (!isActive) return@launch
            val snapshot = runCatching { ref.reference.toString() }.getOrNull() ?: return@launch
            val styles = tokenize(snapshot) { isActive } ?: return@launch
            if (isActive) {
                receiver?.setStyles(this@CodeXAnalyzeManager, styles)
            }
        }
    }

    private fun buildBaselineStyles(lineCount: Int): Styles {
        val styles = Styles()
        val builder = MappedSpans.Builder(lineCount)
        val normalStyle = TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
        for (lineIdx in 0 until lineCount) {
            builder.determine(lineIdx)
            builder.add(lineIdx, SpanFactory.obtain(0, normalStyle))
        }
        builder.addNormalIfNull()
        styles.spans = builder.build()
        return styles
    }

    internal fun tokenize(text: String, checkActive: () -> Boolean): Styles? {
        val styles = Styles()
        var lineCount = 1
        for (idx in 0 until text.length) {
            if (text[idx] == '\n') lineCount++
        }
        val spansBuilder = MappedSpans.Builder(lineCount)

        if (!languageId.hasSyntaxHighlighting) {
            val normalStyle = TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
            for (lineIndex in 0 until lineCount) {
                if ((lineIndex and 0xFF) == 0 && !checkActive()) return null
                spansBuilder.determine(lineIndex)
                spansBuilder.add(lineIndex, SpanFactory.obtain(0, normalStyle))
            }
            spansBuilder.addNormalIfNull()
            styles.spans = spansBuilder.build()
            return styles
        }

        val trackCodeBlocks = text.length <= CODE_BLOCK_MAX_CHARS
        val supportsTemplateString = languageId == LanguageId.JAVASCRIPT || languageId == LanguageId.TYPESCRIPT
        val supportsTripleDouble = languageId == LanguageId.KOTLIN || languageId == LanguageId.PYTHON
        val supportsTripleSingle = languageId == LanguageId.PYTHON

        val blockStack = ArrayDeque<Pair<Int, Int>>() // (line, column)
        var inBlockComment = false
        var inHtmlComment = false
        var inTripleDoubleQuote = false
        var inTripleSingleQuote = false
        var inTemplateLiteral = false
        var luaLongLevel = -1            // -1 = fuera; >=0 = nivel de [=*[ abierto
        var luaLongIsComment = false     // true si es --[[ ... ]], false si es string [[ ... ]]

        var lineIdx = 0
        var lineStart = 0
        val totalLen = text.length

        while (lineStart <= totalLen) {
            if ((lineIdx and 0x7F) == 0 && !checkActive()) return null

            val nlPos = text.indexOf('\n', lineStart)
            val lineEnd = if (nlPos < 0) totalLen else nlPos
            val lineLen = lineEnd - lineStart

            spansBuilder.determine(lineIdx)

            if (lineLen == 0) {
                val color = when {
                    luaLongLevel >= 0 -> if (luaLongIsComment) EditorColorScheme.COMMENT else EditorColorScheme.LITERAL
                    inBlockComment || inHtmlComment -> EditorColorScheme.COMMENT
                    inTripleDoubleQuote || inTripleSingleQuote || inTemplateLiteral -> EditorColorScheme.LITERAL
                    else -> EditorColorScheme.TEXT_NORMAL
                }
                spansBuilder.add(lineIdx, SpanFactory.obtain(0, TextStyle.makeStyle(color)))
                if (nlPos < 0) break
                lineStart = nlPos + 1
                lineIdx++
                continue
            }

            if (profile.isMarkdown) {
                tokenizeMarkdownLine(text.substring(lineStart, lineEnd), lineIdx, spansBuilder)
                if (nlPos < 0) break
                lineStart = nlPos + 1
                lineIdx++
                continue
            }

            var i = 0
            while (i < lineLen) {
                val abs = lineStart + i

                if (luaLongLevel >= 0) {
                    val closer = "]" + "=".repeat(luaLongLevel) + "]"
                    val endAbs = indexOfInRange(text, closer, abs, lineEnd)
                    val longColor = if (luaLongIsComment) EditorColorScheme.COMMENT else EditorColorScheme.LITERAL
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(longColor)))
                    if (endAbs >= 0) {
                        luaLongLevel = -1
                        i = (endAbs - lineStart) + closer.length
                    } else {
                        i = lineLen
                    }
                    continue
                }

                if (inHtmlComment) {
                    val endAbs = indexOfInRange(text, "-->", abs, lineEnd)
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
                    if (endAbs >= 0) {
                        inHtmlComment = false
                        i = (endAbs - lineStart) + 3
                    } else {
                        i = lineLen
                    }
                    continue
                }

                if (inBlockComment) {
                    val endAbs = indexOfInRange(text, "*/", abs, lineEnd)
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
                    if (endAbs >= 0) {
                        inBlockComment = false
                        i = (endAbs - lineStart) + 2
                    } else {
                        i = lineLen
                    }
                    continue
                }

                if (inTripleDoubleQuote) {
                    val endAbs = indexOfInRange(text, "\"\"\"", abs, lineEnd)
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.LITERAL)))
                    if (endAbs >= 0) {
                        inTripleDoubleQuote = false
                        i = (endAbs - lineStart) + 3
                    } else {
                        i = lineLen
                    }
                    continue
                }

                if (inTripleSingleQuote) {
                    val endAbs = indexOfInRange(text, "'''", abs, lineEnd)
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.LITERAL)))
                    if (endAbs >= 0) {
                        inTripleSingleQuote = false
                        i = (endAbs - lineStart) + 3
                    } else {
                        i = lineLen
                    }
                    continue
                }

                if (inTemplateLiteral) {
                    val startCol = i
                    while (i < lineLen) {
                        val c = text[lineStart + i]
                        if (c == '\\' && i + 1 < lineLen) {
                            i += 2
                            continue
                        }
                        if (c == '`') {
                            inTemplateLiteral = false
                            i++
                            break
                        }
                        i++
                    }
                    spansBuilder.add(lineIdx, SpanFactory.obtain(startCol, TextStyle.makeStyle(EditorColorScheme.LITERAL)))
                    continue
                }

                val ch = text[abs]

                // Whitespace
                if (ch.isWhitespace()) {
                    val start = i
                    while (i < lineLen && text[lineStart + i].isWhitespace()) i++
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)))
                    continue
                }

                // HTML/XML comment <!-- ... -->
                if (profile.isTagLanguage && startsWithInRange(text, "<!--", abs, lineEnd)) {
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
                    val endAbs = indexOfInRange(text, "-->", abs + 4, lineEnd)
                    if (endAbs >= 0) {
                        i = (endAbs - lineStart) + 3
                    } else {
                        inHtmlComment = true
                        i = lineLen
                    }
                    continue
                }

                // Block comment /* ... */
                if ((profile.supportsSlashComments || profile.isCss) && startsWithInRange(text, "/*", abs, lineEnd)) {
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
                    val endAbs = indexOfInRange(text, "*/", abs + 2, lineEnd)
                    if (endAbs >= 0) {
                        i = (endAbs - lineStart) + 2
                    } else {
                        inBlockComment = true
                        i = lineLen
                    }
                    continue
                }

                // Lua / Luau: comentarios largos --[[ ]], --[==[ ]==] y strings largos [[ ]]
                if (profile.isLua) {
                    if (startsWithInRange(text, "--", abs, lineEnd)) {
                        val level = luaLongBracketLevel(text, abs + 2, lineEnd)
                        if (level >= 0) {
                            val openLen = level + 2
                            val closer = "]" + "=".repeat(level) + "]"
                            val endAbs = indexOfInRange(text, closer, abs + 2 + openLen, lineEnd)
                            spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
                            if (endAbs >= 0) {
                                i = (endAbs - lineStart) + closer.length
                            } else {
                                luaLongLevel = level
                                luaLongIsComment = true
                                i = lineLen
                            }
                            continue
                        }
                        // comentario de una línea (también cubre --!strict de Luau): se resuelve abajo
                    } else if (ch == '[') {
                        val level = luaLongBracketLevel(text, abs, lineEnd)
                        if (level >= 0) {
                            val openLen = level + 2
                            val closer = "]" + "=".repeat(level) + "]"
                            val endAbs = indexOfInRange(text, closer, abs + openLen, lineEnd)
                            val start = i
                            if (endAbs >= 0) {
                                i = (endAbs - lineStart) + closer.length
                            } else {
                                luaLongLevel = level
                                luaLongIsComment = false
                                i = lineLen
                            }
                            spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.LITERAL)))
                            continue
                        }
                    }
                }

                // Single-line comments (//, #, --)
                if ((profile.supportsSlashComments && startsWithInRange(text, "//", abs, lineEnd)) ||
                    (profile.supportsHashComment && ch == '#') ||
                    (profile.supportsDashDashComment && startsWithInRange(text, "--", abs, lineEnd))
                ) {
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
                    i = lineLen
                    continue
                }

                // C/C++ preprocessor directives (#include, #define)
                if ((languageId == LanguageId.C || languageId == LanguageId.CPP) && ch == '#') {
                    val start = i
                    i++
                    while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '_')) i++
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.KEYWORD)))
                    continue
                }

                // Annotations / decorators / CSS @rules (@Composable, @Override, @media)
                if (ch == '@' && i + 1 < lineLen && text[lineStart + i + 1].isLetter()) {
                    val start = i
                    i++
                    while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '_' || text[lineStart + i] == '-')) {
                        i++
                    }
                    val color = if (profile.isCss) EditorColorScheme.KEYWORD else EditorColorScheme.ATTRIBUTE_NAME
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(color)))
                    continue
                }

                // Triple-quoted strings (Kotlin / Python)
                if (supportsTripleDouble && startsWithInRange(text, "\"\"\"", abs, lineEnd)) {
                    val start = i
                    val endAbs = indexOfInRange(text, "\"\"\"", abs + 3, lineEnd)
                    if (endAbs >= 0) {
                        i = (endAbs - lineStart) + 3
                    } else {
                        inTripleDoubleQuote = true
                        i = lineLen
                    }
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.LITERAL)))
                    continue
                }

                if (supportsTripleSingle && startsWithInRange(text, "'''", abs, lineEnd)) {
                    val start = i
                    val endAbs = indexOfInRange(text, "'''", abs + 3, lineEnd)
                    if (endAbs >= 0) {
                        i = (endAbs - lineStart) + 3
                    } else {
                        inTripleSingleQuote = true
                        i = lineLen
                    }
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.LITERAL)))
                    continue
                }

                // Strings ("...", '...', `...`)
                if (ch == '"' || ch == '\'' || ch == '`') {
                    val quote = ch
                    val start = i
                    i++
                    var closed = false
                    while (i < lineLen) {
                        val c = text[lineStart + i]
                        if (c == '\\' && i + 1 < lineLen) {
                            i += 2
                            continue
                        }
                        if (c == quote) {
                            i++
                            closed = true
                            break
                        }
                        i++
                    }
                    if (!closed && quote == '`' && supportsTemplateString) {
                        inTemplateLiteral = true
                    }
                    val color = if (profile.isJson && nextNonWhitespaceInRange(text, lineStart + i, lineEnd) == ':') {
                        EditorColorScheme.ATTRIBUTE_NAME
                    } else {
                        EditorColorScheme.LITERAL
                    }
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(color)))
                    continue
                }

                // Numbers
                if (ch.isDigit() || (ch == '.' && i + 1 < lineLen && text[lineStart + i + 1].isDigit())) {
                    val start = i
                    while (i < lineLen && (text[lineStart + i].isLetterOrDigit() || text[lineStart + i] == '.' || text[lineStart + i] == '_')) i++
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.IDENTIFIER_VAR)))
                    continue
                }

                // HTML / XML tags
                if (profile.isTagLanguage && ch == '<') {
                    spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.OPERATOR)))
                    i++
                    if (i < lineLen && (text[lineStart + i] == '/' || text[lineStart + i] == '!' || text[lineStart + i] == '?')) i++
                    val tagStart = i
                    while (i < lineLen) {
                        val tc = text[lineStart + i]
                        if (tc.isLetterOrDigit() || tc == '-' || tc == '_' || tc == ':') i++ else break
                    }
                    if (i > tagStart) {
                        spansBuilder.add(lineIdx, SpanFactory.obtain(tagStart, TextStyle.makeStyle(EditorColorScheme.HTML_TAG)))
                    }
                    continue
                }

                // YAML keys (key:)
                if (profile.isYaml && (ch.isLetterOrDigit() || ch == '_' || ch == '-')) {
                    val start = i
                    while (i < lineLen) {
                        val yc = text[lineStart + i]
                        if (yc.isLetterOrDigit() || yc == '_' || yc == '-') i++ else break
                    }
                    if (i < lineLen && text[lineStart + i] == ':') {
                        spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(EditorColorScheme.ATTRIBUTE_NAME)))
                    } else {
                        val word = text.substring(lineStart + start, lineStart + i)
                        val color = if (word in profile.keywords) EditorColorScheme.KEYWORD else EditorColorScheme.TEXT_NORMAL
                        spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(color)))
                    }
                    continue
                }

                // Identifiers & keywords
                if (ch.isLetter() || ch == '_' || ch == '$') {
                    val start = i
                    while (i < lineLen) {
                        val ic = text[lineStart + i]
                        if (ic.isLetterOrDigit() || ic == '_' || (ic == '-' && (profile.isCss || profile.isTagLanguage))) {
                            i++
                        } else {
                            break
                        }
                    }
                    val token = text.substring(lineStart + start, lineStart + i)
                    val matchedKeyword = if (profile.caseInsensitiveKeywords) {
                        token.uppercase() in profile.keywords
                    } else {
                        token in profile.keywords
                    }
                    val matchedType = if (profile.caseInsensitiveKeywords) {
                        token.uppercase() in profile.typesAndBuiltins
                    } else {
                        token in profile.typesAndBuiltins
                    }
                    val nextChar = if (i < lineLen) text[lineStart + i] else null
                    val color = when {
                        matchedKeyword -> EditorColorScheme.KEYWORD
                        matchedType -> EditorColorScheme.FUNCTION_NAME
                        profile.isTagLanguage && nextChar == '=' -> EditorColorScheme.ATTRIBUTE_NAME
                        nextChar == '(' -> EditorColorScheme.FUNCTION_NAME
                        ch == '$' -> EditorColorScheme.IDENTIFIER_VAR
                        else -> EditorColorScheme.TEXT_NORMAL
                    }
                    spansBuilder.add(lineIdx, SpanFactory.obtain(start, TextStyle.makeStyle(color)))
                    continue
                }

                // Track braces for indentation guides
                if (trackCodeBlocks) {
                    if (ch == '{' && blockStack.size < 256) {
                        blockStack.addLast(lineIdx to i)
                    } else if (ch == '}' && blockStack.isNotEmpty()) {
                        val open = blockStack.removeLast()
                        if (lineIdx > open.first) {
                            styles.addCodeBlock(
                                CodeBlock().apply {
                                    startLine = open.first
                                    startColumn = open.second
                                    endLine = lineIdx
                                    endColumn = i
                                }
                            )
                        }
                    }
                }

                // Operators / punctuation
                spansBuilder.add(lineIdx, SpanFactory.obtain(i, TextStyle.makeStyle(EditorColorScheme.OPERATOR)))
                i++
            }

            if (nlPos < 0) break
            lineStart = nlPos + 1
            lineIdx++
        }

        spansBuilder.addNormalIfNull()
        styles.spans = spansBuilder.build()
        return styles
    }

    /** Si en [pos] empieza `[` `=`* `[`, devuelve el número de `=`; si no, -1. */
    private fun luaLongBracketLevel(text: String, pos: Int, endIndex: Int): Int {
        if (pos >= endIndex || text[pos] != '[') return -1
        var k = pos + 1
        var level = 0
        while (k < endIndex && text[k] == '=') {
            level++
            k++
        }
        return if (k < endIndex && text[k] == '[') level else -1
    }

    private fun indexOfInRange(text: String, needle: String, startIndex: Int, endIndex: Int): Int {
        val found = text.indexOf(needle, startIndex)
        return if (found in startIndex..(endIndex - needle.length)) found else -1
    }

    private fun startsWithInRange(text: String, prefix: String, startIndex: Int, endIndex: Int): Boolean {
        if (startIndex + prefix.length > endIndex) return false
        return text.startsWith(prefix, startIndex)
    }

    private fun nextNonWhitespaceInRange(text: String, startIndex: Int, endIndex: Int): Char? {
        for (k in startIndex until endIndex) {
            val c = text[k]
            if (!c.isWhitespace()) return c
        }
        return null
    }

    private fun tokenizeMarkdownLine(
        line: String,
        lineIdx: Int,
        spansBuilder: MappedSpans.Builder
    ) {
        val trimmed = line.trimStart()
        when {
            trimmed.startsWith("#") -> {
                spansBuilder.add(lineIdx, SpanFactory.obtain(0, TextStyle.makeStyle(EditorColorScheme.KEYWORD, 0, true, false, false, false)))
            }
            trimmed.startsWith("```") -> {
                spansBuilder.add(lineIdx, SpanFactory.obtain(0, TextStyle.makeStyle(EditorColorScheme.FUNCTION_NAME)))
            }
            trimmed.startsWith(">") -> {
                spansBuilder.add(lineIdx, SpanFactory.obtain(0, TextStyle.makeStyle(EditorColorScheme.COMMENT)))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                val bulletIdx = line.indexOfFirst { it == '-' || it == '*' }
                spansBuilder.add(lineIdx, SpanFactory.obtain(0, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)))
                if (bulletIdx >= 0) {
                    spansBuilder.add(lineIdx, SpanFactory.obtain(bulletIdx, TextStyle.makeStyle(EditorColorScheme.KEYWORD)))
                    if (bulletIdx + 1 < line.length) {
                        spansBuilder.add(lineIdx, SpanFactory.obtain(bulletIdx + 1, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)))
                    }
                }
            }
            else -> {
                spansBuilder.add(lineIdx, SpanFactory.obtain(0, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)))
            }
        }
    }
}
