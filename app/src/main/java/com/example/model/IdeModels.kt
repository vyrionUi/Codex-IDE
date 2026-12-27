package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.BadgeC
import com.example.ui.theme.BadgeCpp
import com.example.ui.theme.BadgeCss
import com.example.ui.theme.BadgeHtml
import com.example.ui.theme.BadgeJava
import com.example.ui.theme.BadgeJs
import com.example.ui.theme.BadgeJson
import com.example.ui.theme.BadgeKotlin
import com.example.ui.theme.BadgeMarkdown
import com.example.ui.theme.BadgePhp
import com.example.ui.theme.BadgePython
import com.example.ui.theme.BadgeLua
import com.example.ui.theme.BadgeLuau
import com.example.ui.theme.BadgeSql
import com.example.ui.theme.BadgeTs
import com.example.ui.theme.BadgeXml
import com.example.ui.theme.BadgeYaml
import com.example.ui.theme.CodexDarkTextSecondary
import kotlinx.serialization.Serializable

@Serializable
enum class AppThemeMode(val label: String) {
    DARK("Oscuro profesional"),
    LIGHT("Claro"),
    SYSTEM("Sistema")
}

@Serializable
enum class EditorThemePreset(val label: String) {
    CODEX_DARK("CodeX Dark"),
    NORD_NIGHT("Nord Night"),
    MONOKAI_SLATE("Monokai Slate"),
    CODEX_LIGHT("CodeX Light"),
    HIGH_CONTRAST("Alto contraste")
}

@Serializable
enum class EditorFontFamily(val label: String) {
    JETBRAINS_MONO("JetBrains Mono"),
    FIRA_CODE("Fira Code"),
    ROBOTO_MONO("Roboto Mono"),
    SOURCE_CODE_PRO("Source Code Pro"),
    SYSTEM_MONO("Monoespaciada del sistema")
}

enum class ExecutionCapability(val label: String, val detail: String) {
    WEB_PREVIEW(
        label = "Ejecución web en WebView",
        detail = "Renderizado HTML/CSS y motor JavaScript integrado en Vista Previa Web."
    ),
    LOCAL_VALIDATION(
        label = "Validación estructural local",
        detail = "Verificación sintáctica real (JSON/XML) sin compilador externo."
    ),
    EXTERNAL_TOOLCHAIN_REQUIRED(
        label = "Requiere entorno externo",
        detail = "Resaltado, indentación y autocompletado nativos. La compilación/ejecución requiere SDK o runtime externo."
    )
}

enum class LanguageId(
    val displayName: String,
    val extensions: List<String>,
    val badgeText: String,
    val badgeColor: Color,
    val lineComment: String?,
    val blockCommentStart: String?,
    val blockCommentEnd: String?,
    val hasSyntaxHighlighting: Boolean,
    val hasAutocomplete: Boolean,
    val executionCapability: ExecutionCapability
) {
    HTML(
        displayName = "HTML",
        extensions = listOf("html", "htm"),
        badgeText = "HTM",
        badgeColor = BadgeHtml,
        lineComment = null,
        blockCommentStart = "<!--",
        blockCommentEnd = "-->",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.WEB_PREVIEW
    ),
    CSS(
        displayName = "CSS",
        extensions = listOf("css"),
        badgeText = "CSS",
        badgeColor = BadgeCss,
        lineComment = null,
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.WEB_PREVIEW
    ),
    JAVASCRIPT(
        displayName = "JavaScript",
        extensions = listOf("js", "mjs", "cjs"),
        badgeText = "JS",
        badgeColor = BadgeJs,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.WEB_PREVIEW
    ),
    TYPESCRIPT(
        displayName = "TypeScript",
        extensions = listOf("ts", "tsx"),
        badgeText = "TS",
        badgeColor = BadgeTs,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    JSON(
        displayName = "JSON",
        extensions = listOf("json"),
        badgeText = "{ }",
        badgeColor = BadgeJson,
        lineComment = null,
        blockCommentStart = null,
        blockCommentEnd = null,
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.LOCAL_VALIDATION
    ),
    XML(
        displayName = "XML",
        extensions = listOf("xml", "svg"),
        badgeText = "XML",
        badgeColor = BadgeXml,
        lineComment = null,
        blockCommentStart = "<!--",
        blockCommentEnd = "-->",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.LOCAL_VALIDATION
    ),
    KOTLIN(
        displayName = "Kotlin",
        extensions = listOf("kt", "kts"),
        badgeText = "KT",
        badgeColor = BadgeKotlin,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    JAVA(
        displayName = "Java",
        extensions = listOf("java"),
        badgeText = "JAV",
        badgeColor = BadgeJava,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    PYTHON(
        displayName = "Python",
        extensions = listOf("py"),
        badgeText = "PY",
        badgeColor = BadgePython,
        lineComment = "#",
        blockCommentStart = null,
        blockCommentEnd = null,
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    C(
        displayName = "C",
        extensions = listOf("c", "h"),
        badgeText = "C",
        badgeColor = BadgeC,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    CPP(
        displayName = "C++",
        extensions = listOf("cpp", "cc", "cxx", "hpp"),
        badgeText = "C++",
        badgeColor = BadgeCpp,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    SQL(
        displayName = "SQL",
        extensions = listOf("sql"),
        badgeText = "SQL",
        badgeColor = BadgeSql,
        lineComment = "--",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    MARKDOWN(
        displayName = "Markdown",
        extensions = listOf("md", "markdown"),
        badgeText = "MD",
        badgeColor = BadgeMarkdown,
        lineComment = null,
        blockCommentStart = "<!--",
        blockCommentEnd = "-->",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.LOCAL_VALIDATION
    ),
    YAML(
        displayName = "YAML",
        extensions = listOf("yml", "yaml"),
        badgeText = "YML",
        badgeColor = BadgeYaml,
        lineComment = "#",
        blockCommentStart = null,
        blockCommentEnd = null,
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    PHP(
        displayName = "PHP",
        extensions = listOf("php"),
        badgeText = "PHP",
        badgeColor = BadgePhp,
        lineComment = "//",
        blockCommentStart = "/*",
        blockCommentEnd = "*/",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    LUA(
        displayName = "Lua",
        extensions = listOf("lua"),
        badgeText = "LUA",
        badgeColor = BadgeLua,
        lineComment = "--",
        blockCommentStart = "--[[",
        blockCommentEnd = "]]",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    LUAU(
        displayName = "Luau",
        extensions = listOf("luau"),
        badgeText = "LUAU",
        badgeColor = BadgeLuau,
        lineComment = "--",
        blockCommentStart = "--[[",
        blockCommentEnd = "]]",
        hasSyntaxHighlighting = true,
        hasAutocomplete = true,
        executionCapability = ExecutionCapability.EXTERNAL_TOOLCHAIN_REQUIRED
    ),
    PLAIN_TEXT(
        displayName = "Texto plano",
        extensions = listOf("txt", "log", "env", "gitignore", "properties"),
        badgeText = "TXT",
        badgeColor = CodexDarkTextSecondary,
        lineComment = "#",
        blockCommentStart = null,
        blockCommentEnd = null,
        hasSyntaxHighlighting = false,
        hasAutocomplete = false,
        executionCapability = ExecutionCapability.LOCAL_VALIDATION
    );

    companion object {
        fun fromFileName(fileName: String): LanguageId {
            val lower = fileName.lowercase()
            val ext = lower.substringAfterLast('.', "")
            if (ext.isEmpty()) return PLAIN_TEXT
            return entries.firstOrNull { ext in it.extensions } ?: PLAIN_TEXT
        }

        val supportedProgrammingLanguages: List<LanguageId>
            get() = entries.filter { it != PLAIN_TEXT }
    }
}

enum class ProjectTemplate(
    val title: String,
    val subtitle: String,
    val primaryLanguage: LanguageId
) {
    HTML_BASIC("HTML básico", "Página HTML5 lista para vista previa", LanguageId.HTML),
    HTML_CSS_JS("HTML + CSS + JavaScript", "Proyecto web completo interactivo", LanguageId.HTML),
    JAVASCRIPT("Proyecto JavaScript", "Módulo JS moderno y pruebas en WebView", LanguageId.JAVASCRIPT),
    PYTHON("Proyecto Python", "Estructura Python con módulo principal y JSON", LanguageId.PYTHON),
    KOTLIN("Proyecto Kotlin", "Código Kotlin idiomático con paquete y README", LanguageId.KOTLIN),
    CPP("Proyecto C++", "Estructura C++17 con cabecera y fuente", LanguageId.CPP),
    LUA("Proyecto Lua", "Módulos Lua con tablas, closures y metatablas", LanguageId.LUA),
    LUAU("Proyecto Luau", "Luau tipado (Roblox) con módulos y anotaciones", LanguageId.LUAU)
}

@Serializable
data class ProjectInfo(
    val id: String,
    val name: String,
    val rootPathOrUri: String,
    val isSafTreeUri: Boolean,
    val lastModified: Long,
    val fileCount: Int = 0,
    val primaryLanguageName: String = "HTML"
)

data class FileNode(
    val name: String,
    val pathOrUri: String,
    val parentPathOrUri: String,
    val isDirectory: Boolean,
    val isSafUri: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val depth: Int = 0,
    val isExpanded: Boolean = false,
    val children: List<FileNode> = emptyList()
) {
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
    val language: LanguageId get() = if (isDirectory) LanguageId.PLAIN_TEXT else LanguageId.fromFileName(name)
}

data class EditorTab(
    val id: String,
    val filePathOrUri: String,
    val isSafUri: Boolean,
    val fileName: String,
    val relativePath: String = fileName,
    val language: LanguageId,
    val content: String,
    val savedContent: String,
    val cursorLine: Int = 0,
    val cursorColumn: Int = 0,
    val isLargeFile: Boolean = false,
    val externalRevision: Long = 0L
) {
    val isDirty: Boolean get() = content != savedContent
}

enum class SaveState {
    SAVED,
    UNSAVED,
    SAVING,
    ERROR
}

enum class ConsoleLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR
}

data class ConsoleEntry(
    val id: Long,
    val timestamp: String,
    val level: ConsoleLevel,
    val source: String,
    val message: String,
    val tabId: String? = null
)

data class SearchMatch(
    val filePathOrUri: String,
    val isSafUri: Boolean,
    val fileName: String,
    val lineNumber: Int,
    val column: Int,
    val linePreview: String
)

data class ClipboardFileOp(
    val node: FileNode,
    val isCut: Boolean
)

@Serializable
data class PersistedTabRef(
    val filePathOrUri: String,
    val isSafUri: Boolean,
    val fileName: String,
    val cursorLine: Int = 0,
    val cursorColumn: Int = 0,
    val draftContent: String? = null
)

@Serializable
data class IdePreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val editorTheme: EditorThemePreset = EditorThemePreset.CODEX_DARK,
    val fontSizeSp: Float = 14f,
    val fontFamily: EditorFontFamily = EditorFontFamily.JETBRAINS_MONO,
    val lineSpacingMultiplier: Float = 1.35f,
    val tabWidth: Int = 4,
    val wordWrap: Boolean = false,
    val showLineNumbers: Boolean = true,
    val highlightCurrentLine: Boolean = true,
    val indentGuidesEnabled: Boolean = true,
    val autoSaveEnabled: Boolean = true,
    val showCodingKeyboardBar: Boolean = true,
    val highlightColorHex: String = "#4F8CFF",
    val activeProjectId: String? = null,
    val recentProjects: List<ProjectInfo> = emptyList(),
    val recentFilePaths: List<PersistedTabRef> = emptyList(),
    val openTabs: List<PersistedTabRef> = emptyList(),
    val activeTabPath: String? = null,
    // Discord Rich Presence (privacidad por defecto: no se envía proyecto ni archivo)
    val discordPresenceEnabled: Boolean = true,
    val discordShowProjectName: Boolean = false,
    val discordShowLanguage: Boolean = true,
    val discordShowFileName: Boolean = false
)

// Type-safe Navigation Compose routes
sealed interface IdeRoute {
    @Serializable data object Home : IdeRoute
    @Serializable data object Projects : IdeRoute
    @Serializable data object Editor : IdeRoute
    @Serializable data object WebPreview : IdeRoute
    @Serializable data object Console : IdeRoute
    @Serializable data object Settings : IdeRoute
    @Serializable data object About : IdeRoute
    @Serializable data object Servers : IdeRoute
}
