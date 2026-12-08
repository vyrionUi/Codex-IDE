package com.example

import com.example.editor.LanguageProfiles
import com.example.editor.opensLuaBlock
import com.example.files.ProjectTemplateGenerator
import com.example.model.LanguageId
import com.example.model.ProjectTemplate
import com.example.services.CodeValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LuaSupportTest {

    @Test
    fun `lua and luau extensions map to their languages`() {
        assertEquals(LanguageId.LUA, LanguageId.fromFileName("main.lua"))
        assertEquals(LanguageId.LUAU, LanguageId.fromFileName("Module.luau"))
    }

    @Test
    fun `lua profile has keywords and block completions`() {
        val lua = LanguageProfiles.forLanguage(LanguageId.LUA)
        assertTrue(lua.isLua && lua.supportsDashDashComment)
        assertTrue("elseif" in lua.keywords && "local" in lua.keywords)
        assertFalse("continue" in lua.keywords)

        val luau = LanguageProfiles.forLanguage(LanguageId.LUAU)
        assertTrue("continue" in luau.keywords && "typeof" in luau.keywords)
        assertTrue(luau.completions.any { it.label == "export type" })
    }

    @Test
    fun `newline indentation opens blocks after then do else repeat and function headers`() {
        assertTrue(opensLuaBlock("if x > 1 then"))
        assertTrue(opensLuaBlock("for i = 1, 10 do"))
        assertTrue(opensLuaBlock("else"))
        assertTrue(opensLuaBlock("repeat"))
        assertTrue(opensLuaBlock("local function foo(a, b)"))
        assertTrue(opensLuaBlock("local f = function(x): number"))
        assertTrue(opensLuaBlock("if ok then -- comentario"))
        assertFalse(opensLuaBlock("local x = 5"))
        assertFalse(opensLuaBlock("print(\"then\")"))
        assertFalse(opensLuaBlock("run(function() return 1 end)"))
    }

    @Test
    fun `validator ignores comments and strings and checks end balance`() {
        val ok = """
            -- don't panic ( [ {
            --[[ comentario largo
               con "comillas sin cerrar y ( paréntesis
            ]]
            local s = [[ texto ( largo ]]
            local function f(a)
                if a then
                    return "end ("
                end
            end
            repeat f(1) until true
        """.trimIndent()
        assertTrue(CodeValidator.validate(LanguageId.LUA, ok).isSuccess)

        val missingEnd = "local function f()\n  if true then\n    print(1)\nend\n"
        assertFalse(CodeValidator.validate(LanguageId.LUAU, missingEnd).isSuccess)

        val luauExpr = "local x = if a then 1 else 2\nif x then\n  print(x)\nend\n"
        assertTrue(CodeValidator.validate(LanguageId.LUAU, luauExpr).isSuccess)

        val badBracket = "print((1 + 2)\n"
        assertFalse(CodeValidator.validate(LanguageId.LUA, badBracket).isSuccess)
    }

    @Test
    fun `lua and luau templates generate source files`() {
        val lua = ProjectTemplateGenerator.generateFiles("Demo", ProjectTemplate.LUA)
        assertTrue(lua.keys.any { it.endsWith(".lua") })
        assertTrue(lua.values.none { it.contains("\$projectName") })

        val luau = ProjectTemplateGenerator.generateFiles("Demo", ProjectTemplate.LUAU)
        assertTrue(luau.keys.any { it.endsWith(".luau") })
        assertTrue(luau["main.luau"]!!.contains("Proyecto: Demo"))
    }
}
