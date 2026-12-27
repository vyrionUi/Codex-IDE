package com.example.editor

/** Errores de sintaxis Lua/Luau con el parser oficial de Luau. No ejecuta el código. */
object LuauChecker {
    private val available = runCatching { System.loadLibrary("codexluau") }.isSuccess

    private external fun parse(source: ByteArray): ByteArray

    private external fun run(prelude: ByteArray, script: ByteArray): ByteArray

    /** JSON con la interfaz creada por el script en un Roblox simulado. */
    fun preview(mock: String, script: String): String =
        if (available) run(mock.toByteArray(), script.toByteArray()).decodeToString()
        else """{"error":"Vista previa no disponible en este dispositivo"}"""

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
