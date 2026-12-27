package com.example.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import io.github.rosemoe.sora.widget.CodeEditor

/**
 * Editor con copiar/cortar propios: envía la selección directamente al portapapeles.
 * Cubre tanto la barra de la app como el menú de selección de Sora.
 */
class VyrionCodeEditor(context: Context) : CodeEditor(context) {

    override fun copyText() {
        if (cursor.isSelected) copySelection() else super.copyText()
    }

    override fun cutText() {
        if (!cursor.isSelected) {
            super.cutText()
            return
        }
        // Solo se borra si la copia funcionó, para no perder código.
        if (copySelection()) {
            text.delete(cursor.leftLine, cursor.leftColumn, cursor.rightLine, cursor.rightColumn)
        }
    }

    private fun copySelection(): Boolean {
        val selected = text.subSequence(cursor.left, cursor.right).toString()
        return try {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("code", selected))
            toast("Copiados ${selected.length} caracteres")
            true
        } catch (e: RuntimeException) {
            toast("No se pudo copiar ${selected.length} caracteres: Android rechazó el tamaño")
            false
        }
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
