package com.example.discord

/**
 * Construye la actividad que se enviará a Discord aplicando las preferencias de privacidad.
 * Es una función pura: lo que no sale de aquí, no sale del teléfono.
 */
object PresenceActivityBuilder {

    const val MAX_FIELD_LENGTH = 128
    private const val MIN_FIELD_LENGTH = 2

    fun build(
        snapshot: EditorSnapshot,
        settings: DiscordPresenceSettings,
        startTimestampSec: Long
    ): PresenceActivity? {
        if (!settings.enabled) return null

        val fileName = if (settings.showFileName) sanitizeFileName(snapshot.fileName) else null
        val project = if (settings.showProjectName) sanitizeText(snapshot.projectName) else null
        val language = if (settings.showLanguage) sanitizeText(snapshot.languageName) else null

        val details = when {
            !snapshot.hasOpenFile -> "En CodeX IDE"
            fileName != null -> "Editando $fileName"
            else -> "Editando código"
        }

        val stateParts = buildList {
            if (project != null) add("Proyecto: $project")
            if (language != null && snapshot.hasOpenFile) add(language)
        }

        return PresenceActivity(
            details = finalize(details),
            state = finalize(stateParts.joinToString(" · ")),
            startTimestampSec = startTimestampSec
        )
    }

    /** Solo el nombre base: nunca rutas, nunca URIs de SAF. */
    internal fun sanitizeFileName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var name = raw.trim()
        if (name.contains("://")) return null // es una URI completa, no un nombre
        // Rutas con separadores normales, de Windows o codificados (%2F de URIs content://)
        name = name.substringAfterLast('/').substringAfterLast('\\')
        val encoded = name.lowercase().lastIndexOf("%2f")
        if (encoded >= 0) name = name.substring(encoded + 3)
        return sanitizeText(name)
    }

    internal fun sanitizeText(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw.filter { !it.isISOControl() }.trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun finalize(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.length < MIN_FIELD_LENGTH) return null
        return if (trimmed.length > MAX_FIELD_LENGTH) trimmed.take(MAX_FIELD_LENGTH - 1) + "…" else trimmed
    }
}
