package com.example.ui.components

import android.graphics.Typeface
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.editor.CodeXColorSchemes
import com.example.editor.CodeXLanguage
import com.example.editor.EditorController
import com.example.model.EditorFontFamily
import com.example.model.EditorTab
import com.example.model.EditorThemePreset
import com.example.model.IdePreferences
import com.example.model.LanguageId
import com.example.ui.theme.toAndroidTypeface
import com.example.editor.VyrionCodeEditor
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion

@Composable
fun SoraEditorView(
    tab: EditorTab,
    preferences: IdePreferences,
    controller: EditorController,
    pendingJumpLine: Int?,
    pendingJumpColumn: Int,
    onJumpHandled: () -> Unit,
    onTextChanged: (String, String) -> Unit,
    onCursorChanged: (String, Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentTab by rememberUpdatedState(tab)
    val currentOnTextChanged by rememberUpdatedState(onTextChanged)
    val currentOnCursorChanged by rememberUpdatedState(onCursorChanged)

    val cachedScheme = remember(preferences.editorTheme, preferences.highlightColorHex) {
        CodeXColorSchemes.createScheme(preferences.editorTheme, preferences.highlightColorHex)
    }
    val cachedTypeface = remember(preferences.fontFamily) {
        preferences.fontFamily.toAndroidTypeface(context)
    }

    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }
    var activeLanguageId by remember { mutableStateOf<LanguageId?>(null) }
    var activeTabWidthApplied by remember { mutableStateOf<Int?>(null) }
    var activeBoundTabId by remember { mutableStateOf<String?>(null) }
    var activeBoundRevision by remember { mutableLongStateOf(-1L) }

    var appliedThemeKey by remember { mutableStateOf<Pair<EditorThemePreset, String>?>(null) }
    var appliedFontFamily by remember { mutableStateOf<EditorFontFamily?>(null) }
    var appliedFontSize by remember { mutableStateOf<Float?>(null) }
    var appliedLineSpacing by remember { mutableStateOf<Float?>(null) }
    var appliedWordWrap by remember { mutableStateOf<Boolean?>(null) }
    var appliedLineNumbers by remember { mutableStateOf<Boolean?>(null) }
    var appliedHighlightLine by remember { mutableStateOf<Boolean?>(null) }
    var appliedIndentGuides by remember { mutableStateOf<Boolean?>(null) }

    var isProgrammaticUpdate by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            editorRef?.release()
            controller.editor = null
        }
    }

    AndroidView(
        modifier = modifier.testTag("sora_code_editor"),
        factory = { ctx ->
            VyrionCodeEditor(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                isFocusable = true
                isFocusableInTouchMode = true
                props.symbolPairAutoCompletion = true
                props.autoIndent = true
                props.deleteEmptyLineFast = false
                props.useICULibToSelectWords = true
                props.clipboardTextLengthLimit = Int.MAX_VALUE
                getComponent(EditorAutoCompletion::class.java).isEnabled = true

                subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                    if (!isProgrammaticUpdate) {
                        val t = currentTab
                        currentOnTextChanged(t.id, text.toString())
                    }
                }
                subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
                    if (!isProgrammaticUpdate) {
                        val t = currentTab
                        currentOnCursorChanged(t.id, event.left.line, event.left.column)
                    }
                }

                controller.editor = this
                editorRef = this
            }
        },
        update = { editor ->
            controller.editor = editor

            // 1. Apply preferences only when changed to avoid redrawing/re-parsing on keystrokes
            val themeKey = preferences.editorTheme to preferences.highlightColorHex
            if (appliedThemeKey != themeKey) {
                editor.colorScheme = cachedScheme
                appliedThemeKey = themeKey
            }
            if (appliedFontFamily != preferences.fontFamily) {
                val tf: Typeface = cachedTypeface
                editor.typefaceText = tf
                editor.typefaceLineNumber = tf
                appliedFontFamily = preferences.fontFamily
            }
            if (appliedFontSize != preferences.fontSizeSp) {
                editor.setTextSize(preferences.fontSizeSp)
                appliedFontSize = preferences.fontSizeSp
            }
            if (appliedLineSpacing != preferences.lineSpacingMultiplier) {
                editor.setLineSpacing(0f, preferences.lineSpacingMultiplier)
                appliedLineSpacing = preferences.lineSpacingMultiplier
            }
            if (activeTabWidthApplied != preferences.tabWidth) {
                editor.tabWidth = preferences.tabWidth
            }
            if (appliedWordWrap != preferences.wordWrap) {
                editor.isWordwrap = preferences.wordWrap
                appliedWordWrap = preferences.wordWrap
            }
            if (appliedLineNumbers != preferences.showLineNumbers) {
                editor.isLineNumberEnabled = preferences.showLineNumbers
                appliedLineNumbers = preferences.showLineNumbers
            }
            if (appliedHighlightLine != preferences.highlightCurrentLine) {
                editor.isHighlightCurrentLine = preferences.highlightCurrentLine
                appliedHighlightLine = preferences.highlightCurrentLine
            }
            if (appliedIndentGuides != preferences.indentGuidesEnabled) {
                editor.isBlockLineEnabled = preferences.indentGuidesEnabled
                appliedIndentGuides = preferences.indentGuidesEnabled
            }

            // 2. Apply Language if changed or tabWidth changed
            if (activeLanguageId != tab.language || activeTabWidthApplied != preferences.tabWidth) {
                editor.setEditorLanguage(CodeXLanguage(tab.language, preferences.tabWidth))
                activeLanguageId = tab.language
                activeTabWidthApplied = preferences.tabWidth
            }

            // 3. Synchronize buffer ONLY when switching tabs or on explicit external mutation
            if (activeBoundTabId != tab.id || activeBoundRevision != tab.externalRevision) {
                isProgrammaticUpdate = true
                editor.setText(tab.content)
                val targetLine = tab.cursorLine.coerceIn(0, (editor.text.lineCount - 1).coerceAtLeast(0))
                val targetCol = tab.cursorColumn.coerceIn(0, editor.text.getColumnCount(targetLine).coerceAtLeast(0))
                editor.setSelection(targetLine, targetCol, false)
                activeBoundTabId = tab.id
                activeBoundRevision = tab.externalRevision
                isProgrammaticUpdate = false
            }
        }
    )

    LaunchedEffect(pendingJumpLine, pendingJumpColumn, tab.id, editorRef) {
        val jumpLine = pendingJumpLine ?: return@LaunchedEffect
        val ed = editorRef ?: return@LaunchedEffect
        controller.goToLine(jumpLine, pendingJumpColumn)
        ed.requestFocus()
        onJumpHandled()
    }
}
