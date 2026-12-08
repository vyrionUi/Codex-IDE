package com.example.editor

import com.example.model.LanguageId
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher

class EditorController {
    var editor: CodeEditor? = null
        internal set

    var fallbackCanUndo: (() -> Boolean)? = null
    var fallbackCanRedo: (() -> Boolean)? = null
    var fallbackUndo: (() -> Boolean)? = null
    var fallbackRedo: (() -> Boolean)? = null

    fun canUndo(): Boolean = (editor?.canUndo() == true) || (fallbackCanUndo?.invoke() == true)
    fun canRedo(): Boolean = (editor?.canRedo() == true) || (fallbackCanRedo?.invoke() == true)

    fun undo(): Boolean {
        val ed = editor
        if (ed != null && ed.canUndo()) {
            ed.undo()
            return true
        }
        return fallbackUndo?.invoke() ?: false
    }

    fun redo(): Boolean {
        val ed = editor
        if (ed != null && ed.canRedo()) {
            ed.redo()
            return true
        }
        return fallbackRedo?.invoke() ?: false
    }

    fun replaceAllTextPreservingUndo(newText: String): Boolean {
        val ed = editor ?: return false
        val text = ed.text
        val lastLine = (text.lineCount - 1).coerceAtLeast(0)
        val lastCol = text.getColumnCount(lastLine).coerceAtLeast(0)
        text.beginBatchEdit()
        try {
            text.replace(0, 0, lastLine, lastCol, newText)
        } finally {
            text.endBatchEdit()
        }
        return true
    }

    fun selectAll() {
        editor?.selectAll()
    }

    fun copy() {
        editor?.copyText()
    }

    fun cut() {
        editor?.cutText()
    }

    fun paste() {
        editor?.pasteText()
    }

    fun insertText(text: String, moveBackChars: Int = 0) {
        val ed = editor ?: return
        ed.insertText(text, text.length)
        if (moveBackChars > 0) {
            repeat(moveBackChars) { moveLeft() }
        }
    }

    fun moveLeft() {
        val ed = editor ?: return
        val line = ed.cursor.leftLine
        val col = ed.cursor.leftColumn
        if (col > 0) {
            ed.setSelection(line, col - 1, true)
        } else if (line > 0) {
            val prevCol = ed.text.getColumnCount(line - 1).coerceAtLeast(0)
            ed.setSelection(line - 1, prevCol, true)
        }
    }

    fun moveRight() {
        val ed = editor ?: return
        val line = ed.cursor.rightLine
        val col = ed.cursor.rightColumn
        val maxCol = ed.text.getColumnCount(line).coerceAtLeast(0)
        if (col < maxCol) {
            ed.setSelection(line, col + 1, true)
        } else if (line < ed.text.lineCount - 1) {
            ed.setSelection(line + 1, 0, true)
        }
    }

    fun moveUp() {
        val ed = editor ?: return
        val line = ed.cursor.leftLine
        if (line > 0) {
            val col = ed.cursor.leftColumn.coerceAtMost(ed.text.getColumnCount(line - 1).coerceAtLeast(0))
            ed.setSelection(line - 1, col, true)
        }
    }

    fun moveDown() {
        val ed = editor ?: return
        val line = ed.cursor.leftLine
        if (line < ed.text.lineCount - 1) {
            val col = ed.cursor.leftColumn.coerceAtMost(ed.text.getColumnCount(line + 1).coerceAtLeast(0))
            ed.setSelection(line + 1, col, true)
        }
    }

    fun goToLine(lineOneBased: Int, columnOneBased: Int = 1) {
        val ed = editor ?: return
        val maxLine = (ed.text.lineCount - 1).coerceAtLeast(0)
        val targetLine = (lineOneBased - 1).coerceIn(0, maxLine)
        val maxCol = ed.text.getColumnCount(targetLine).coerceAtLeast(0)
        val targetCol = (columnOneBased - 1).coerceIn(0, maxCol)
        ed.setSelection(targetLine, targetCol, true)
    }

    fun duplicateCurrentLine() {
        val ed = editor ?: return
        val cursorLine = ed.cursor.leftLine
        val lineStr = ed.text.getLineString(cursorLine)
        val lineEndCol = ed.text.getColumnCount(cursorLine)
        ed.text.insert(cursorLine, lineEndCol, "\n$lineStr")
    }

    fun deleteCurrentLine() {
        val ed = editor ?: return
        val text = ed.text
        val line = ed.cursor.leftLine
        if (text.lineCount <= 1) {
            text.delete(0, 0, 0, text.getColumnCount(0))
            return
        }
        if (line < text.lineCount - 1) {
            text.delete(line, 0, line + 1, 0)
        } else {
            val prevEnd = text.getColumnCount(line - 1)
            text.delete(line - 1, prevEnd, line, text.getColumnCount(line))
        }
    }

    fun toggleCommentLine(language: LanguageId) {
        val ed = editor ?: return
        val text = ed.text
        val startLine = ed.cursor.leftLine
        val endLine = ed.cursor.rightLine
        val lineComment = language.lineComment

        if (lineComment != null) {
            val allCommented = (startLine..endLine).all { idx ->
                text.getLineString(idx).trimStart().startsWith(lineComment)
            }
            for (line in startLine..endLine) {
                val raw = text.getLineString(line)
                if (allCommented) {
                    val prefixIdx = raw.indexOf(lineComment)
                    if (prefixIdx >= 0) {
                        val removeLen = if (raw.length > prefixIdx + lineComment.length && raw[prefixIdx + lineComment.length] == ' ') {
                            lineComment.length + 1
                        } else {
                            lineComment.length
                        }
                        text.delete(line, prefixIdx, line, prefixIdx + removeLen)
                    }
                } else {
                    val indentLen = raw.takeWhile { it == ' ' || it == '\t' }.length
                    text.insert(line, indentLen, "$lineComment ")
                }
            }
        } else if (language.blockCommentStart != null && language.blockCommentEnd != null) {
            val open = language.blockCommentStart
            val close = language.blockCommentEnd
            val raw = text.getLineString(startLine)
            val trimmed = raw.trim()
            if (trimmed.startsWith(open) && trimmed.endsWith(close)) {
                val openIdx = raw.indexOf(open)
                text.delete(startLine, openIdx, startLine, openIdx + open.length)
                val updated = text.getLineString(startLine)
                val closeIdx = updated.lastIndexOf(close)
                if (closeIdx >= 0) {
                    text.delete(startLine, closeIdx, startLine, closeIdx + close.length)
                }
            } else {
                val indentLen = raw.takeWhile { it == ' ' || it == '\t' }.length
                text.insert(startLine, raw.length, " $close")
                text.insert(startLine, indentLen, "$open ")
            }
        }
    }

    fun search(query: String, caseSensitive: Boolean) {
        val ed = editor ?: return
        if (query.isEmpty()) {
            ed.searcher.stopSearch()
            return
        }
        ed.searcher.search(
            query,
            EditorSearcher.SearchOptions(!caseSensitive, false)
        )
    }

    fun stopSearch() {
        runCatching { editor?.searcher?.stopSearch() }
    }

    fun gotoNextMatch() {
        val searcher = editor?.searcher ?: return
        if (searcher.hasQuery()) {
            runCatching { searcher.gotoNext() }
        }
    }

    fun gotoPreviousMatch() {
        val searcher = editor?.searcher ?: return
        if (searcher.hasQuery()) {
            runCatching { searcher.gotoPrevious() }
        }
    }

    @Suppress("DEPRECATION")
    fun replaceCurrentMatch(replacement: String) {
        val searcher = editor?.searcher ?: return
        if (searcher.hasQuery()) {
            runCatching { searcher.replaceThis(replacement) }
        }
    }

    fun replaceAllMatches(replacement: String) {
        val searcher = editor?.searcher ?: return
        if (searcher.hasQuery()) {
            runCatching { searcher.replaceAll(replacement) }
        }
    }
}
