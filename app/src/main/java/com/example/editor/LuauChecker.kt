package com.example.editor

/** Errores de sintaxis Lua/Luau con el parser oficial de Luau. No ejecuta el código. */
object LuauChecker {
    private val available = runCatching { System.loadLibrary("codexluau") }.isSuccess

    private external fun parse(source: ByteArray): ByteArray

    /** null si la librería nativa no está disponible en este dispositivo. */
    fun check(source: String): List<String>? {
        if (!available) return null
        return parse(source.toByteArray()).decodeToString()
            .lines()
            .filter { it.isNotBlank() }
            .map {
                val (line, column, message) = it.split(":", limit = 3)
                "Línea $line, col $column: $message"
            }
    }
}
