package com.example.editor

import com.example.model.LanguageId

data class CompletionSuggestion(
    val label: String,
    val description: String,
    val insertText: String = label
)

data class LanguageProfile(
    val keywords: Set<String>,
    val typesAndBuiltins: Set<String>,
    val completions: List<CompletionSuggestion>,
    val singleLineComments: List<String>,
    val supportsHashComment: Boolean = false,
    val supportsSlashComments: Boolean = false,
    val supportsDashDashComment: Boolean = false,
    val isTagLanguage: Boolean = false,
    val isCss: Boolean = false,
    val isJson: Boolean = false,
    val isYaml: Boolean = false,
    val isMarkdown: Boolean = false,
    val isLua: Boolean = false,
    val caseInsensitiveKeywords: Boolean = false
)

object LanguageProfiles {

    fun forLanguage(language: LanguageId): LanguageProfile = when (language) {
        LanguageId.HTML -> LanguageProfile(
            keywords = setOf("DOCTYPE", "html", "head", "body", "meta", "link", "title", "script", "style", "div", "span", "main", "header", "footer", "section", "article", "nav", "aside", "h1", "h2", "h3", "h4", "p", "a", "img", "ul", "ol", "li", "button", "input", "form", "label", "table", "thead", "tbody", "tr", "td", "th", "canvas", "svg", "pre", "code", "strong", "em"),
            typesAndBuiltins = setOf("class", "id", "href", "src", "alt", "type", "name", "value", "placeholder", "rel", "charset", "content", "lang", "style", "target", "onclick"),
            completions = listOf(
                CompletionSuggestion("html5", "Plantilla HTML5 completa", "<!DOCTYPE html>\n<html lang=\"es\">\n<head>\n    <meta charset=\"UTF-8\" />\n    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />\n    <title>Documento</title>\n</head>\n<body>\n    \n</body>\n</html>"),
                CompletionSuggestion("div", "Contenedor bloque", "<div></div>"),
                CompletionSuggestion("section", "Sección semántica", "<section></section>"),
                CompletionSuggestion("button", "Botón HTML", "<button type=\"button\"></button>"),
                CompletionSuggestion("script", "Etiqueta script", "<script src=\"\"></script>"),
                CompletionSuggestion("link", "Hoja de estilos CSS", "<link rel=\"stylesheet\" href=\"\" />"),
                CompletionSuggestion("a", "Enlace", "<a href=\"\"></a>"),
                CompletionSuggestion("img", "Imagen", "<img src=\"\" alt=\"\" />"),
                CompletionSuggestion("input", "Campo de entrada", "<input type=\"text\" placeholder=\"\" />"),
                CompletionSuggestion("class", "Atributo class", "class=\"\"")
            ),
            singleLineComments = emptyList(),
            isTagLanguage = true
        )

        LanguageId.CSS -> LanguageProfile(
            keywords = setOf("important", "media", "keyframes", "import", "from", "to", "root", "hover", "focus", "active", "before", "after", "nth-child"),
            typesAndBuiltins = setOf("display", "flex-direction", "justify-content", "align-items", "gap", "grid-template-columns", "background", "background-color", "color", "font-family", "font-size", "font-weight", "margin", "padding", "border", "border-radius", "width", "height", "max-width", "position", "top", "left", "right", "bottom", "z-index", "box-sizing", "cursor", "transition", "var", "rgb", "rgba", "flex", "grid", "block", "none", "relative", "absolute", "fixed"),
            completions = listOf(
                CompletionSuggestion("display: flex;", "Contenedor Flexbox"),
                CompletionSuggestion("display: grid;", "Contenedor CSS Grid"),
                CompletionSuggestion("background-color", "Color de fondo", "background-color: "),
                CompletionSuggestion("border-radius", "Esquinas redondeadas", "border-radius: 8px;"),
                CompletionSuggestion("justify-content", "Alineación principal", "justify-content: center;"),
                CompletionSuggestion("align-items", "Alineación cruzada", "align-items: center;"),
                CompletionSuggestion("@media", "Media query responsive", "@media (max-width: 768px) {\n    \n}")
            ),
            singleLineComments = emptyList(),
            supportsSlashComments = true,
            isCss = true
        )

        LanguageId.JAVASCRIPT -> LanguageProfile(
            keywords = setOf("const", "let", "var", "function", "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "try", "catch", "finally", "throw", "async", "await", "import", "export", "from", "class", "extends", "new", "this", "super", "typeof", "instanceof", "true", "false", "null", "undefined"),
            typesAndBuiltins = setOf("console", "document", "window", "Array", "Object", "String", "Number", "Promise", "Map", "Set", "JSON", "Math", "Date", "fetch", "setTimeout", "setInterval", "addEventListener", "querySelector", "getElementById"),
            completions = listOf(
                CompletionSuggestion("console.log", "Imprimir en consola", "console.log();"),
                CompletionSuggestion("function", "Declarar función", "function name(params) {\n    \n}"),
                CompletionSuggestion("async function", "Función asíncrona", "async function name(params) {\n    \n}"),
                CompletionSuggestion("const", "Constante", "const "),
                CompletionSuggestion("document.querySelector", "Seleccionar elemento DOM", "document.querySelector(\"\")"),
                CompletionSuggestion("addEventListener", "Escuchar evento DOM", "addEventListener(\"click\", (event) => {\n    \n});"),
                CompletionSuggestion("fetch", "Petición HTTP", "fetch(url).then(res => res.json())")
            ),
            singleLineComments = listOf("//"),
            supportsSlashComments = true
        )

        LanguageId.TYPESCRIPT -> LanguageProfile(
            keywords = setOf("const", "let", "var", "function", "return", "if", "else", "for", "while", "switch", "case", "break", "try", "catch", "async", "await", "import", "export", "from", "class", "interface", "type", "enum", "implements", "extends", "public", "private", "protected", "readonly", "new", "this", "as", "is", "keyof", "typeof", "true", "false", "null", "undefined"),
            typesAndBuiltins = setOf("string", "number", "boolean", "void", "any", "unknown", "never", "Record", "Partial", "Readonly", "Promise", "Array", "console", "JSON", "Map", "Set"),
            completions = listOf(
                CompletionSuggestion("interface", "Definir interfaz TS", "interface Name {\n    \n}"),
                CompletionSuggestion("type", "Alias de tipo", "type Name = "),
                CompletionSuggestion("enum", "Enumeración", "enum Name {\n    \n}"),
                CompletionSuggestion("const", "Constante tipada", "const name: string = \"\";"),
                CompletionSuggestion("console.log", "Salida en consola", "console.log();")
            ),
            singleLineComments = listOf("//"),
            supportsSlashComments = true
        )

        LanguageId.JSON -> LanguageProfile(
            keywords = setOf("true", "false", "null"),
            typesAndBuiltins = emptySet(),
            completions = listOf(
                CompletionSuggestion("\"key\": \"value\"", "Par clave-valor string"),
                CompletionSuggestion("true", "Booleano verdadero"),
                CompletionSuggestion("false", "Booleano falso"),
                CompletionSuggestion("null", "Valor nulo")
            ),
            singleLineComments = emptyList(),
            isJson = true
        )

        LanguageId.XML -> LanguageProfile(
            keywords = setOf("xml", "version", "encoding", "xmlns", "android", "manifest", "application", "resources", "string", "color", "style", "item", "vector", "path"),
            typesAndBuiltins = setOf("utf-8", "true", "false", "match_parent", "wrap_content"),
            completions = listOf(
                CompletionSuggestion("<?xml", "Cabecera XML", "<?xml version=\"1.0\" encoding=\"utf-8\"?>"),
                CompletionSuggestion("resources", "Bloque resources", "<resources>\n    \n</resources>"),
                CompletionSuggestion("string", "Recurso string", "<string name=\"\"></string>")
            ),
            singleLineComments = emptyList(),
            isTagLanguage = true
        )

        LanguageId.KOTLIN -> LanguageProfile(
            keywords = setOf("package", "import", "fun", "val", "var", "class", "data", "sealed", "enum", "object", "interface", "override", "open", "abstract", "private", "internal", "public", "protected", "if", "else", "when", "for", "while", "do", "return", "break", "continue", "try", "catch", "finally", "throw", "suspend", "inline", "companion", "init", "this", "super", "is", "in", "as", "true", "false", "null", "by", "lateinit"),
            typesAndBuiltins = setOf("Int", "Long", "Double", "Float", "Boolean", "String", "Unit", "Any", "Nothing", "List", "MutableList", "Map", "Set", "Result", "StateFlow", "MutableStateFlow", "println", "listOf", "mutableListOf", "mapOf", "let", "apply", "also", "run", "with"),
            completions = listOf(
                CompletionSuggestion("fun", "Declarar función", "fun name() {\n    \n}"),
                CompletionSuggestion("data class", "Clase de datos", "data class Name(\n    val id: String\n)"),
                CompletionSuggestion("when", "Expresión when", "when (value) {\n    else -> Unit\n}"),
                CompletionSuggestion("println", "Imprimir línea", "println()"),
                CompletionSuggestion("val", "Propiedad inmutable", "val "),
                CompletionSuggestion("suspend fun", "Función suspend", "suspend fun name() {\n    \n}")
            ),
            singleLineComments = listOf("//"),
            supportsSlashComments = true
        )

        LanguageId.JAVA -> LanguageProfile(
            keywords = setOf("package", "import", "public", "private", "protected", "class", "interface", "enum", "extends", "implements", "static", "final", "abstract", "void", "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "try", "catch", "finally", "throw", "throws", "new", "this", "super", "instanceof", "true", "false", "null"),
            typesAndBuiltins = setOf("int", "long", "double", "float", "boolean", "char", "byte", "String", "Object", "List", "ArrayList", "Map", "HashMap", "System", "Override"),
            completions = listOf(
                CompletionSuggestion("public class", "Clase pública", "public class Main {\n    \n}"),
                CompletionSuggestion("psvm", "Método main", "public static void main(String[] args) {\n    \n}"),
                CompletionSuggestion("System.out.println", "Imprimir consola", "System.out.println();")
            ),
            singleLineComments = listOf("//"),
            supportsSlashComments = true
        )

        LanguageId.PYTHON -> LanguageProfile(
            keywords = setOf("def", "class", "return", "if", "elif", "else", "for", "while", "break", "continue", "pass", "try", "except", "finally", "raise", "with", "as", "import", "from", "lambda", "yield", "async", "await", "in", "is", "not", "and", "or", "global", "nonlocal", "True", "False", "None"),
            typesAndBuiltins = setOf("int", "float", "str", "bool", "list", "dict", "set", "tuple", "print", "len", "range", "enumerate", "zip", "open", "isinstance", "super", "self"),
            completions = listOf(
                CompletionSuggestion("def", "Definir función", "def function_name():\n    pass"),
                CompletionSuggestion("if __name__", "Punto de entrada Python", "if __name__ == \"__main__\":\n    main()"),
                CompletionSuggestion("class", "Definir clase", "class MyClass:\n    def __init__(self):\n        pass"),
                CompletionSuggestion("print", "Imprimir salida", "print()"),
                CompletionSuggestion("for", "Bucle for", "for item in items:\n    ")
            ),
            singleLineComments = listOf("#"),
            supportsHashComment = true
        )

        LanguageId.C -> LanguageProfile(
            keywords = setOf("auto", "break", "case", "char", "const", "continue", "default", "do", "double", "else", "enum", "extern", "float", "for", "goto", "if", "inline", "int", "long", "register", "restrict", "return", "short", "signed", "sizeof", "static", "struct", "switch", "typedef", "union", "unsigned", "void", "volatile", "while", "#include", "#define", "#ifdef", "#ifndef", "#endif", "#pragma"),
            typesAndBuiltins = setOf("size_t", "uint8_t", "uint32_t", "int32_t", "FILE", "NULL", "printf", "scanf", "malloc", "free", "strlen", "memcpy"),
            completions = listOf(
                CompletionSuggestion("#include <stdio.h>", "Cabecera E/S estándar"),
                CompletionSuggestion("int main", "Función principal C", "int main(void) {\n    return 0;\n}"),
                CompletionSuggestion("printf", "Imprimir formateado", "printf(\"\\n\");"),
                CompletionSuggestion("struct", "Estructura C", "typedef struct {\n    \n} Name;")
            ),
            singleLineComments = listOf("//"),
            supportsSlashComments = true
        )

        LanguageId.CPP -> LanguageProfile(
            keywords = setOf("alignas", "alignof", "auto", "bool", "break", "case", "catch", "char", "class", "const", "constexpr", "continue", "default", "delete", "do", "double", "else", "enum", "explicit", "export", "extern", "false", "float", "for", "friend", "if", "inline", "int", "long", "mutable", "namespace", "new", "noexcept", "nullptr", "operator", "override", "private", "protected", "public", "return", "short", "signed", "sizeof", "static", "struct", "switch", "template", "this", "throw", "true", "try", "typedef", "typename", "using", "virtual", "void", "while", "#include", "#define", "#pragma"),
            typesAndBuiltins = setOf("std", "string", "vector", "map", "unordered_map", "unique_ptr", "shared_ptr", "cout", "cin", "endl", "size_t", "move"),
            completions = listOf(
                CompletionSuggestion("#include <iostream>", "Cabecera C++ iostream"),
                CompletionSuggestion("std::cout", "Salida estándar", "std::cout <<  << std::endl;"),
                CompletionSuggestion("int main", "Función principal C++", "int main() {\n    return 0;\n}"),
                CompletionSuggestion("class", "Clase C++", "class Name {\npublic:\n    \n};")
            ),
            singleLineComments = listOf("//"),
            supportsSlashComments = true
        )

        LanguageId.SQL -> LanguageProfile(
            keywords = setOf("SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE", "TABLE", "ALTER", "DROP", "JOIN", "INNER", "LEFT", "RIGHT", "ON", "GROUP", "BY", "HAVING", "ORDER", "ASC", "DESC", "LIMIT", "OFFSET", "AS", "AND", "OR", "NOT", "NULL", "IS", "IN", "LIKE", "DISTINCT", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "INDEX", "BEGIN", "COMMIT", "ROLLBACK"),
            typesAndBuiltins = setOf("INTEGER", "INT", "TEXT", "VARCHAR", "BOOLEAN", "REAL", "NUMERIC", "DATE", "TIMESTAMP", "COUNT", "SUM", "AVG", "MIN", "MAX", "COALESCE"),
            completions = listOf(
                CompletionSuggestion("SELECT", "Consulta SELECT", "SELECT * FROM table_name WHERE ;"),
                CompletionSuggestion("CREATE TABLE", "Crear tabla", "CREATE TABLE table_name (\n    id INTEGER PRIMARY KEY\n);"),
                CompletionSuggestion("INSERT INTO", "Insertar registro", "INSERT INTO table_name () VALUES ();"),
                CompletionSuggestion("INNER JOIN", "Unión interna", "INNER JOIN other_table ON ")
            ),
            singleLineComments = listOf("--"),
            supportsDashDashComment = true,
            supportsSlashComments = true,
            caseInsensitiveKeywords = true
        )

        LanguageId.MARKDOWN -> LanguageProfile(
            keywords = emptySet(),
            typesAndBuiltins = emptySet(),
            completions = listOf(
                CompletionSuggestion("# Título", "Encabezado nivel 1", "# "),
                CompletionSuggestion("## Subtítulo", "Encabezado nivel 2", "## "),
                CompletionSuggestion("```kotlin", "Bloque de código", "```kotlin\n\n```"),
                CompletionSuggestion("- [ ] Tarea", "Lista de verificación", "- [ ] ")
            ),
            singleLineComments = emptyList(),
            isMarkdown = true
        )

        LanguageId.YAML -> LanguageProfile(
            keywords = setOf("true", "false", "null", "yes", "no"),
            typesAndBuiltins = emptySet(),
            completions = listOf(
                CompletionSuggestion("name:", "Clave YAML", "name: "),
                CompletionSuggestion("version:", "Versión", "version: 1.0.0"),
                CompletionSuggestion("- item", "Elemento de lista", "- ")
            ),
            singleLineComments = listOf("#"),
            supportsHashComment = true,
            isYaml = true
        )

        LanguageId.PHP -> LanguageProfile(
            keywords = setOf("<?php", "?>", "echo", "print", "function", "return", "if", "elseif", "else", "for", "foreach", "while", "do", "switch", "case", "default", "break", "continue", "try", "catch", "finally", "throw", "class", "interface", "trait", "extends", "implements", "public", "private", "protected", "static", "final", "namespace", "use", "new", "as", "true", "false", "null", "array"),
            typesAndBuiltins = setOf("string", "int", "float", "bool", "void", "mixed", "isset", "empty", "count", "strlen", "json_encode", "json_decode", "var_dump"),
            completions = listOf(
                CompletionSuggestion("<?php", "Apertura PHP", "<?php\n\n"),
                CompletionSuggestion("function", "Función PHP", "function name(): void {\n    \n}"),
                CompletionSuggestion("echo", "Imprimir en PHP", "echo \"\";")
            ),
            singleLineComments = listOf("//", "#"),
            supportsSlashComments = true,
            supportsHashComment = true
        )

        LanguageId.LUA -> LanguageProfile(
            keywords = setOf("and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while"),
            typesAndBuiltins = setOf("print", "pairs", "ipairs", "next", "type", "tostring", "tonumber", "select", "assert", "error", "pcall", "xpcall", "require", "setmetatable", "getmetatable", "rawget", "rawset", "rawequal", "rawlen", "unpack", "table", "string", "math", "os", "io", "coroutine", "utf8", "debug", "_G", "_VERSION", "self"),
            completions = listOf(
                CompletionSuggestion("function", "Declarar función", "function name(args)\n    \nend"),
                CompletionSuggestion("local function", "Función local", "local function name(args)\n    \nend"),
                CompletionSuggestion("local", "Variable local", "local name = "),
                CompletionSuggestion("if", "Condicional if", "if condition then\n    \nend"),
                CompletionSuggestion("ifelse", "if / else", "if condition then\n    \nelse\n    \nend"),
                CompletionSuggestion("elseif", "Rama elseif", "elseif condition then\n    "),
                CompletionSuggestion("for", "Bucle for numérico", "for i = 1, 10 do\n    \nend"),
                CompletionSuggestion("forin", "Bucle for con pairs", "for key, value in pairs(tbl) do\n    \nend"),
                CompletionSuggestion("fori", "Bucle for con ipairs", "for index, value in ipairs(list) do\n    \nend"),
                CompletionSuggestion("while", "Bucle while", "while condition do\n    \nend"),
                CompletionSuggestion("repeat", "Bucle repeat-until", "repeat\n    \nuntil condition"),
                CompletionSuggestion("pcall", "Llamada protegida", "local ok, err = pcall(function()\n    \nend)"),
                CompletionSuggestion("require", "Cargar módulo", "local module = require()"),
                CompletionSuggestion("setmetatable", "Clase con metatabla", "local Class = {}\nClass.__index = Class\n\nfunction Class.new()\n    return setmetatable({}, Class)\nend"),
                CompletionSuggestion("print", "Imprimir salida", "print()"),
                CompletionSuggestion("return", "Devolver módulo", "return M")
            ),
            singleLineComments = listOf("--"),
            supportsDashDashComment = true,
            isLua = true
        )

        LanguageId.LUAU -> LanguageProfile(
            keywords = setOf("and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto", "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while", "continue", "export", "type", "typeof"),
            typesAndBuiltins = setOf("print", "pairs", "ipairs", "next", "type", "tostring", "tonumber", "select", "assert", "error", "pcall", "xpcall", "require", "setmetatable", "getmetatable", "rawget", "rawset", "rawequal", "rawlen", "unpack", "table", "string", "math", "os", "io", "coroutine", "utf8", "debug", "_G", "_VERSION", "self", "buffer", "bit32", "vector", "task", "game", "workspace", "script", "Instance", "Vector3", "Vector2", "CFrame", "Color3", "UDim2", "Enum", "warn", "wait", "spawn", "delay", "tick", "time", "shared", "any", "never", "unknown", "number", "string", "boolean", "thread"),
            completions = listOf(
                CompletionSuggestion("type", "Alias de tipo Luau", "type Name = {\n    field: string,\n}"),
                CompletionSuggestion("export type", "Tipo exportado Luau", "export type Name = {\n    field: string,\n}"),
                CompletionSuggestion("continue", "Saltar a la siguiente iteración"),
                CompletionSuggestion("typeof", "Tipo en tiempo de ejecución", "typeof()"),
                CompletionSuggestion("--!strict", "Modo estricto Luau", "--!strict"),
                CompletionSuggestion("task.wait", "Esperar (Roblox)", "task.wait()"),
                CompletionSuggestion("task.spawn", "Ejecutar en hilo nuevo", "task.spawn(function()\n    \nend)"),
                CompletionSuggestion("game:GetService", "Obtener servicio (Roblox)", "game:GetService(\"\")"),
                CompletionSuggestion("function", "Declarar función", "function name(args)\n    \nend"),
                CompletionSuggestion("local function", "Función local", "local function name(args)\n    \nend"),
                CompletionSuggestion("local", "Variable local", "local name = "),
                CompletionSuggestion("if", "Condicional if", "if condition then\n    \nend"),
                CompletionSuggestion("ifelse", "if / else", "if condition then\n    \nelse\n    \nend"),
                CompletionSuggestion("elseif", "Rama elseif", "elseif condition then\n    "),
                CompletionSuggestion("for", "Bucle for numérico", "for i = 1, 10 do\n    \nend"),
                CompletionSuggestion("forin", "Bucle for con pairs", "for key, value in pairs(tbl) do\n    \nend"),
                CompletionSuggestion("fori", "Bucle for con ipairs", "for index, value in ipairs(list) do\n    \nend"),
                CompletionSuggestion("while", "Bucle while", "while condition do\n    \nend"),
                CompletionSuggestion("repeat", "Bucle repeat-until", "repeat\n    \nuntil condition"),
                CompletionSuggestion("pcall", "Llamada protegida", "local ok, err = pcall(function()\n    \nend)"),
                CompletionSuggestion("require", "Cargar módulo", "local module = require()"),
                CompletionSuggestion("setmetatable", "Clase con metatabla", "local Class = {}\nClass.__index = Class\n\nfunction Class.new()\n    return setmetatable({}, Class)\nend"),
                CompletionSuggestion("print", "Imprimir salida", "print()"),
                CompletionSuggestion("return", "Devolver módulo", "return M")
            ),
            singleLineComments = listOf("--"),
            supportsDashDashComment = true,
            isLua = true
        )

        LanguageId.PLAIN_TEXT -> LanguageProfile(
            keywords = emptySet(),
            typesAndBuiltins = emptySet(),
            completions = emptyList(),
            singleLineComments = emptyList()
        )
    }
}
