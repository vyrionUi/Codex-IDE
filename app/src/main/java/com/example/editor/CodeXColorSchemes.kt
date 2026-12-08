package com.example.editor

import android.graphics.Color
import com.example.model.EditorThemePreset
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

object CodeXColorSchemes {

    fun createScheme(preset: EditorThemePreset, accentHex: String): EditorColorScheme {
        val accentInt = runCatching { Color.parseColor(accentHex) }.getOrDefault(0xFF4F8CFF.toInt())
        val scheme = EditorColorScheme()

        when (preset) {
            EditorThemePreset.CODEX_DARK -> {
                scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFF111318.toInt())
                scheme.setColor(EditorColorScheme.TEXT_NORMAL, 0xFFF1F3F8.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFF14171E.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER, 0xFF5D677A.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, accentInt)
                scheme.setColor(EditorColorScheme.LINE_NUMBER_PANEL, 0xFF20242D.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_PANEL_TEXT, 0xFFF1F3F8.toInt())
                scheme.setColor(EditorColorScheme.CURRENT_LINE, 0xFF1B1F29.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_INSERT, accentInt)
                scheme.setColor(EditorColorScheme.SELECTION_HANDLE, accentInt)
                scheme.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x444F8CFF)
                scheme.setColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, 0x553FB950)
                scheme.setColor(EditorColorScheme.BLOCK_LINE, 0xFF2A303B.toInt())
                scheme.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, accentInt)
                scheme.setColor(EditorColorScheme.SIDE_BLOCK_LINE, 0xFF303641.toInt())
                scheme.setColor(EditorColorScheme.SCROLL_BAR_THUMB, 0xFF3A4252.toInt())
                scheme.setColor(EditorColorScheme.SCROLL_BAR_THUMB_PRESSED, accentInt)
                scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFF191C23.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFF303641.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFFF1F3F8.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFF9BA4B4.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFF263147.toInt())

                scheme.setColor(EditorColorScheme.KEYWORD, 0xFF79A8FF.toInt())
                scheme.setColor(EditorColorScheme.COMMENT, 0xFF6B7486.toInt())
                scheme.setColor(EditorColorScheme.LITERAL, 0xFF7EE787.toInt())
                scheme.setColor(EditorColorScheme.OPERATOR, 0xFF9BA4B4.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, 0xFFF1F3F8.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFD2A8FF.toInt())
                scheme.setColor(EditorColorScheme.FUNCTION_NAME, 0xFF79C0FF.toInt())
                scheme.setColor(EditorColorScheme.HTML_TAG, 0xFF7EE787.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFFFFB86C.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFFA5D6FF.toInt())
            }

            EditorThemePreset.NORD_NIGHT -> {
                scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFF161B22.toInt())
                scheme.setColor(EditorColorScheme.TEXT_NORMAL, 0xFFECEFF4.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFF1A2029.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER, 0xFF616E88.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, 0xFF88C0D0.toInt())
                scheme.setColor(EditorColorScheme.CURRENT_LINE, 0xFF222936.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_INSERT, 0xFF88C0D0.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_HANDLE, 0xFF88C0D0.toInt())
                scheme.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x4488C0D0)
                scheme.setColor(EditorColorScheme.BLOCK_LINE, 0xFF2E3440.toInt())
                scheme.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFF88C0D0.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFF1F2530.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFF3B4252.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFFECEFF4.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFF9BA4B4.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFF2E3440.toInt())

                scheme.setColor(EditorColorScheme.KEYWORD, 0xFF81A1C1.toInt())
                scheme.setColor(EditorColorScheme.COMMENT, 0xFF616E88.toInt())
                scheme.setColor(EditorColorScheme.LITERAL, 0xFFA3BE8C.toInt())
                scheme.setColor(EditorColorScheme.OPERATOR, 0xFF88C0D0.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, 0xFFECEFF4.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFB48EAD.toInt())
                scheme.setColor(EditorColorScheme.FUNCTION_NAME, 0xFF88C0D0.toInt())
                scheme.setColor(EditorColorScheme.HTML_TAG, 0xFF81A1C1.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFFEBCB8B.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFFA3BE8C.toInt())
            }

            EditorThemePreset.MONOKAI_SLATE -> {
                scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFF17181C.toInt())
                scheme.setColor(EditorColorScheme.TEXT_NORMAL, 0xFFF8F8F2.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFF1C1D22.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER, 0xFF6C6F7D.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, 0xFFE6DB74.toInt())
                scheme.setColor(EditorColorScheme.CURRENT_LINE, 0xFF23252C.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_INSERT, accentInt)
                scheme.setColor(EditorColorScheme.SELECTION_HANDLE, accentInt)
                scheme.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x44A6E22E)
                scheme.setColor(EditorColorScheme.BLOCK_LINE, 0xFF2E313A.toInt())
                scheme.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFFA6E22E.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFF1F2127.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFF343741.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFFF8F8F2.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFF9BA4B4.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFF2C2F3A.toInt())

                scheme.setColor(EditorColorScheme.KEYWORD, 0xFFF92672.toInt())
                scheme.setColor(EditorColorScheme.COMMENT, 0xFF75715E.toInt())
                scheme.setColor(EditorColorScheme.LITERAL, 0xFFE6DB74.toInt())
                scheme.setColor(EditorColorScheme.OPERATOR, 0xFFF8F8F2.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, 0xFFF8F8F2.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFAE81FF.toInt())
                scheme.setColor(EditorColorScheme.FUNCTION_NAME, 0xFFA6E22E.toInt())
                scheme.setColor(EditorColorScheme.HTML_TAG, 0xFFF92672.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFFA6E22E.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFFE6DB74.toInt())
            }

            EditorThemePreset.CODEX_LIGHT -> {
                scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFFFFFFFF.toInt())
                scheme.setColor(EditorColorScheme.TEXT_NORMAL, 0xFF1B1F27.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFFF4F6FA.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER, 0xFF8A94A6.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, 0xFF2E6CE6.toInt())
                scheme.setColor(EditorColorScheme.CURRENT_LINE, 0xFFF0F4FC.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_INSERT, 0xFF2E6CE6.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_HANDLE, 0xFF2E6CE6.toInt())
                scheme.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x332E6CE6)
                scheme.setColor(EditorColorScheme.BLOCK_LINE, 0xFFD9E0EC.toInt())
                scheme.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFF2E6CE6.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFFFFFFFF.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFFD0D7E3.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFF1B1F27.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFF566074.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFFE6EEFF.toInt())

                scheme.setColor(EditorColorScheme.KEYWORD, 0xFF005CC5.toInt())
                scheme.setColor(EditorColorScheme.COMMENT, 0xFF6A737D.toInt())
                scheme.setColor(EditorColorScheme.LITERAL, 0xFF22863A.toInt())
                scheme.setColor(EditorColorScheme.OPERATOR, 0xFF566074.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, 0xFF1B1F27.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFF6F42C1.toInt())
                scheme.setColor(EditorColorScheme.FUNCTION_NAME, 0xFF005CC5.toInt())
                scheme.setColor(EditorColorScheme.HTML_TAG, 0xFF22863A.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFF6F42C1.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFF032F62.toInt())
            }

            EditorThemePreset.HIGH_CONTRAST -> {
                scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, 0xFF0B0D11.toInt())
                scheme.setColor(EditorColorScheme.TEXT_NORMAL, 0xFFFFFFFF.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, 0xFF0F1218.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER, 0xFF9BA4B4.toInt())
                scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, 0xFF66B2FF.toInt())
                scheme.setColor(EditorColorScheme.CURRENT_LINE, 0xFF161B24.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_INSERT, 0xFF66B2FF.toInt())
                scheme.setColor(EditorColorScheme.SELECTION_HANDLE, 0xFF66B2FF.toInt())
                scheme.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, 0x5566B2FF)
                scheme.setColor(EditorColorScheme.BLOCK_LINE, 0xFF3E4654.toInt())
                scheme.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, 0xFF66B2FF.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, 0xFF111318.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_CORNER, 0xFF4F8CFF.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, 0xFFFFFFFF.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, 0xFFB8C2D4.toInt())
                scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, 0xFF263A5E.toInt())

                scheme.setColor(EditorColorScheme.KEYWORD, 0xFF66B2FF.toInt())
                scheme.setColor(EditorColorScheme.COMMENT, 0xFF8F9AA8.toInt())
                scheme.setColor(EditorColorScheme.LITERAL, 0xFF6EF78B.toInt())
                scheme.setColor(EditorColorScheme.OPERATOR, 0xFFE6EDF3.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, 0xFFFFFFFF.toInt())
                scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, 0xFFE2B8FF.toInt())
                scheme.setColor(EditorColorScheme.FUNCTION_NAME, 0xFF9CD4FF.toInt())
                scheme.setColor(EditorColorScheme.HTML_TAG, 0xFF6EF78B.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, 0xFFFFCA7A.toInt())
                scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, 0xFFAEE2FF.toInt())
            }
        }
        return scheme
    }
}
