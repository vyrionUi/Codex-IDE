package com.example

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.View
import android.webkit.WebResourceRequest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.editor.CodeXColorSchemes
import com.example.editor.CodeXLanguage
import com.example.editor.EditorController
import com.example.files.FileStorageService
import com.example.model.EditorThemePreset
import com.example.model.LanguageId
import com.example.model.ProjectTemplate
import com.example.preferences.PreferencesRepository
import com.example.services.CodeFormatter
import com.example.services.CodeValidator
import com.example.services.WebPreviewBridge
import com.example.ui.components.CodingAccessoryBar
import com.example.ui.theme.CodeXTheme
import com.example.viewmodel.IdeViewModel
import io.github.rosemoe.sora.widget.CodeEditor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CodeXIdeRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun appContext(): Application = ApplicationProvider.getApplicationContext()

    private fun drainAsync() {
        repeat(8) {
            Thread.sleep(40)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `project creation file CRUD persistence and multi-tab workflow`() {
        runBlocking {
        val ctx = appContext()
        val storage = FileStorageService(ctx)
        val prefs = PreferencesRepository(ctx)
        val vm = IdeViewModel(ctx, storage, prefs)

        // 1. Create a real project from HTML_CSS_JS template
        val createdProject = storage.createProjectFromTemplate("TestWebApp", ProjectTemplate.HTML_CSS_JS)
            .getOrThrow()
        assertTrue(File(createdProject.rootPathOrUri, "index.html").exists())
        assertTrue(File(createdProject.rootPathOrUri, "styles/main.css").exists())
        assertTrue(File(createdProject.rootPathOrUri, "scripts/app.js").exists())

        // 2. Create a new Kotlin file inside the project
        val newNode = storage.createFile(
            createdProject.rootPathOrUri,
            isSafUri = false,
            rawFileName = "Utils.kt",
            initialContent = "fun greet() = \"Hola\"\n"
        ).getOrThrow()

        // 3. Open multiple tabs and verify state
        drainAsync()
        vm.openProject(createdProject, closeExistingTabs = true)
        drainAsync()
        vm.openFile(newNode)
        drainAsync()
        assertTrue(vm.uiState.value.openTabs.size >= 2)

        // 4. Write new code, save, close tab, reopen, and verify persistence
        val editedContent = "fun greet(name: String) = \"Hola \$name\"\n"
        vm.onEditorTextChanged(newNode.pathOrUri, editedContent)
        assertTrue(vm.uiState.value.openTabs.first { it.id == newNode.pathOrUri }.isDirty)

        vm.saveActiveTab()
        drainAsync()
        assertFalse(vm.uiState.value.openTabs.first { it.id == newNode.pathOrUri }.isDirty)

        vm.closeTab(newNode.pathOrUri)
        assertFalse(vm.uiState.value.openTabs.any { it.id == newNode.pathOrUri })

        vm.openFile(newNode)
        drainAsync()
        val reopened = vm.uiState.value.openTabs.first { it.id == newNode.pathOrUri }
        assertEquals(editedContent, reopened.content)

        // Cleanup
        storage.deleteLocalProject(createdProject)
        }
    }

    @Test
    fun `sora editor undo redo search replace line ops and symbol insertion`() {
        val ctx = appContext()
        val editor = CodeEditor(ctx)
        editor.colorScheme = CodeXColorSchemes.createScheme(EditorThemePreset.CODEX_DARK, "#4F8CFF")
        editor.setEditorLanguage(CodeXLanguage(LanguageId.JAVASCRIPT, 4))
        editor.setText("const a = 1;\nconst b = 2;\n")
        editor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        editor.layout(0, 0, 1080, 1920)
        drainAsync()

        val controller = EditorController().apply { this.editor = editor }

        // Move & insert text via accessory bar controller
        controller.goToLine(1, 13)
        controller.insertText(" // nota")
        assertTrue(editor.text.toString().contains("const a = 1; // nota"))

        // Undo & Redo
        assertTrue(controller.canUndo())
        controller.undo()
        assertFalse(editor.text.toString().contains("// nota"))
        assertTrue(controller.canRedo())
        controller.redo()
        assertTrue(editor.text.toString().contains("// nota"))

        // Duplicate line, comment line, delete line
        controller.goToLine(2, 1)
        controller.duplicateCurrentLine()
        assertEquals(4, editor.text.lineCount)
        controller.toggleCommentLine(LanguageId.JAVASCRIPT)
        assertTrue(editor.text.getLineString(1).trimStart().startsWith("//"))
        controller.deleteCurrentLine()
        assertEquals(3, editor.text.lineCount)

        // Search and replace all
        controller.search("const", caseSensitive = true)
        drainAsync()
        controller.replaceAllMatches("let")
        drainAsync()
        assertTrue(editor.text.toString().contains("let a = 1;"))
        assertFalse(editor.text.toString().contains("const a = 1;"))

        // Paired symbol insertion places cursor inside ()
        editor.setText("fn")
        editor.setSelection(0, 2)
        controller.insertText("()", moveBackChars = 1)
        assertEquals("fn()", editor.text.toString())
        assertEquals(3, editor.cursor.leftColumn)

        editor.release()
    }

    @Test
    fun `project zip export and import with zip slip security validation`() {
        runBlocking {
        val ctx = appContext()
        val storage = FileStorageService(ctx)

        val srcProject = storage.createProjectFromTemplate("ZipSource", ProjectTemplate.PYTHON)
            .getOrThrow()

        val zipFile = File(ctx.cacheDir, "export_test.zip")
        if (zipFile.exists()) zipFile.delete()
        val exportedCount = storage.exportProjectToZip(srcProject, Uri.fromFile(zipFile)).getOrThrow()
        assertTrue(exportedCount >= 3)
        assertTrue(zipFile.exists())

        val imported = storage.importZipProject(Uri.fromFile(zipFile), "ZipImported").getOrThrow()
        assertTrue(File(imported.rootPathOrUri, "main.py").exists())
        assertTrue(File(imported.rootPathOrUri, "utils/helpers.py").exists())

        // Zip Slip attack test
        val maliciousZip = File(ctx.cacheDir, "malicious.zip")
        ZipOutputStream(FileOutputStream(maliciousZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
        }
        val maliciousResult = storage.importZipProject(Uri.fromFile(maliciousZip), "Malicious")
        assertTrue(maliciousResult.isFailure)

        storage.deleteLocalProject(srcProject)
        storage.deleteLocalProject(imported)
        zipFile.delete()
        maliciousZip.delete()
        }
    }

    @Test
    fun `project wide search and replace`() {
        runBlocking {
        val ctx = appContext()
        val storage = FileStorageService(ctx)
        val project = storage.createProjectFromTemplate("SearchProj", ProjectTemplate.KOTLIN).getOrThrow()

        val matches = storage.searchInProject(project, "Calculator", caseSensitive = true)
        assertTrue(matches.isNotEmpty())

        val (count, modified) = storage.replaceInProject(project, "Calculator", "MathEngine", caseSensitive = true)
            .getOrThrow()
        assertTrue(count >= 2)
        assertTrue(modified.isNotEmpty())
        assertTrue(File(project.rootPathOrUri, "src/Main.kt").readText().contains("MathEngine"))

        storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `web preview bridge resolves project files and blocks traversal`() {
        runBlocking {
        val ctx = appContext()
        val storage = FileStorageService(ctx)
        val project = storage.createProjectFromTemplate("PreviewProj", ProjectTemplate.HTML_CSS_JS)
            .getOrThrow()

        fun fakeRequest(url: String): WebResourceRequest = object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)
            override fun isForMainFrame(): Boolean = true
            override fun isRedirect(): Boolean = false
            override fun hasGesture(): Boolean = false
            override fun getMethod(): String = "GET"
            override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
        }

        val htmlResp = WebPreviewBridge.interceptRequest(
            ctx, project, fakeRequest("https://codex.local/index.html"), emptyMap()
        )
        assertNotNull(htmlResp)
        assertEquals("text/html", htmlResp!!.mimeType)
        val htmlBody = htmlResp.data.bufferedReader().readText()
        assertTrue(htmlBody.contains("<html"))

        val cssResp = WebPreviewBridge.interceptRequest(
            ctx, project, fakeRequest("https://codex.local/styles/main.css"), emptyMap()
        )
        assertNotNull(cssResp)
        assertEquals("text/css", cssResp!!.mimeType)

        // Override unsaved buffer
        val overrideHtml = "<html><body>Live Edit</body></html>"
        val liveResp = WebPreviewBridge.interceptRequest(
            ctx,
            project,
            fakeRequest("https://codex.local/index.html"),
            mapOf("${project.rootPathOrUri}/index.html" to overrideHtml)
        )
        assertEquals(overrideHtml, liveResp!!.data.bufferedReader().readText())

        // Path traversal blocked
        val blockedResp = WebPreviewBridge.interceptRequest(
            ctx, project, fakeRequest("https://codex.local/../../etc/passwd"), emptyMap()
        )
        assertNotNull(blockedResp)
        assertEquals(403, blockedResp!!.statusCode)

        storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `code validator and formatter verify syntax accurately`() {
        assertTrue(CodeValidator.validate(LanguageId.JSON, "{\"ok\": true}").isSuccess)
        assertFalse(CodeValidator.validate(LanguageId.JSON, "{bad}").isSuccess)
        assertTrue(CodeValidator.validate(LanguageId.XML, "<root><item /></root>").isSuccess)
        assertFalse(CodeValidator.validate(LanguageId.KOTLIN, "fun broken() {").isSuccess)

        val formattedJson = CodeFormatter.format(LanguageId.JSON, "{\"a\":1,\"b\":[2,3]}", 2).getOrThrow()
        assertTrue(formattedJson.contains("\n"))
    }

    @Test
    fun `compose ui portrait and tablet landscape orientations and coding keyboard bar`() {
        val ctx = appContext()
        val editor = CodeEditor(ctx)
        editor.setText("let x = ")
        editor.setSelection(0, 8)
        val controller = EditorController().apply { this.editor = editor }

        // Test CodingAccessoryBar interaction directly
        composeTestRule.setContent {
            CodeXTheme {
                CodingAccessoryBar(controller = controller, tabWidth = 4)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("coding_accessory_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("key_sym_{ }").performClick()
        composeTestRule.waitForIdle()
        assertEquals("let x = {}", editor.text.toString())
        assertEquals(9, editor.cursor.leftColumn)
        editor.release()
    }

    @Test
    fun `adaptive navigation renders in compact portrait and expanded tablet widths`() {
        val ctx = appContext()
        val vm = IdeViewModel(ctx)

        composeTestRule.setContent {
            CodeXIdeApp(isExpandedWidth = false, viewModel = vm)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_projects").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("projects_new_btn").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_screen").assertIsDisplayed()
    }

    @Test
    fun `adaptive navigation renders side rail and explorer in expanded tablet landscape width`() {
        val ctx = appContext()
        val vm = IdeViewModel(ctx)

        composeTestRule.setContent {
            CodeXIdeApp(isExpandedWidth = true, viewModel = vm)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_editor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("file_explorer_panel").assertIsDisplayed()
    }

    @Test
    fun `all six project templates create valid starter projects on disk`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)

            ProjectTemplate.entries.forEach { template ->
                val proj = storage.createProjectFromTemplate("Tpl_${template.name}", template).getOrThrow()
                val files = storage.collectEditableFiles(proj)
                assertTrue("Template ${template.name} should create files", files.isNotEmpty())
                storage.deleteLocalProject(proj)
            }
        }
    }

    @Test
    fun `cold start restores previously open tabs and active tab id sequentially`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)
            val prefs = PreferencesRepository(ctx)

            val project = storage.createProjectFromTemplate("RestoreProj", ProjectTemplate.HTML_CSS_JS).getOrThrow()
            val indexNode = storage.collectEditableFiles(project).first { it.name == "index.html" }
            val cssNode = storage.collectEditableFiles(project).first { it.name == "main.css" }

            val vm1 = IdeViewModel(ctx, storage, prefs)
            drainAsync()
            vm1.openProject(project, closeExistingTabs = true)
            drainAsync()
            vm1.openFile(cssNode)
            drainAsync()
            vm1.selectTab(indexNode.pathOrUri)
            drainAsync()

            // Recreate ViewModel to simulate cold start
            val vm2 = IdeViewModel(ctx, storage, prefs)
            drainAsync()

            val restoredTabs = vm2.uiState.value.openTabs
            assertTrue(restoredTabs.any { it.filePathOrUri == indexNode.pathOrUri })
            assertTrue(restoredTabs.any { it.filePathOrUri == cssNode.pathOrUri })
            assertEquals(indexNode.pathOrUri, vm2.uiState.value.activeTabId)

            storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `cross tab undo redo fallback and directory rename delete sync open tabs`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)
            val prefs = PreferencesRepository(ctx)
            val vm = IdeViewModel(ctx, storage, prefs)
            drainAsync()

            val project = storage.createProjectFromTemplate("OpsProj", ProjectTemplate.HTML_CSS_JS).getOrThrow()
            vm.openProject(project, closeExistingTabs = true)
            drainAsync()

            val tree = vm.uiState.value.fileTree
            val stylesDir = tree.first { it.isDirectory && it.name == "styles" }
            val cssFile = stylesDir.children.first { it.name == "main.css" }
            val indexFile = tree.first { it.name == "index.html" }

            // Open CSS and make two edits, switch to index.html, switch back and verify fallback undo/redo
            vm.openFile(cssFile)
            drainAsync()
            val originalCss = vm.uiState.value.activeTab!!.content
            vm.onEditorTextChanged(cssFile.pathOrUri, "$originalCss\n/* edit 1 */")
            vm.selectTab(indexFile.pathOrUri)
            vm.selectTab(cssFile.pathOrUri)
            assertTrue(vm.editorController.canUndo())
            assertTrue(vm.editorController.undo())
            assertEquals(originalCss, vm.uiState.value.activeTab!!.content)
            assertTrue(vm.editorController.canRedo())
            assertTrue(vm.editorController.redo())
            assertTrue(vm.uiState.value.activeTab!!.content.contains("/* edit 1 */"))

            // Rename parent folder 'styles' -> 'css_assets' and verify open tab path updates
            vm.renameNode(stylesDir, "css_assets")
            drainAsync()
            assertTrue(vm.uiState.value.openTabs.any { it.filePathOrUri.contains("/css_assets/main.css") })

            // Delete renamed folder and verify open tab inside it closes automatically
            val renamedDir = vm.uiState.value.fileTree.first { it.isDirectory && it.name == "css_assets" }
            vm.deleteNode(renamedDir)
            drainAsync()
            assertFalse(vm.uiState.value.openTabs.any { it.fileName == "main.css" })

            storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `zip import safely unwraps single root folder even with matching child folder name`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)

            val zipFile = File(ctx.cacheDir, "nested_same_name.zip")
            if (zipFile.exists()) zipFile.delete()
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                zos.putNextEntry(ZipEntry("app/app/Main.kt"))
                zos.write("fun main() = println(\"OK\")\n".toByteArray())
                zos.closeEntry()
            }

            val imported = storage.importZipProject(Uri.fromFile(zipFile), "NestedSameName").getOrThrow()
            val nestedFile = File(imported.rootPathOrUri, "app/Main.kt")
            assertTrue("Unwrap must preserve inner 'app/Main.kt'", nestedFile.exists())
            assertTrue(nestedFile.readText().contains("OK"))

            storage.deleteLocalProject(imported)
            zipFile.delete()
        }
    }

    @Test
    fun `web preview bridge avoids subfolder index collision and decodes saf uris`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)
            val project = storage.createProjectFromTemplate("CollisionProj", ProjectTemplate.HTML_BASIC).getOrThrow()
            val rootFile = File(project.rootPathOrUri, "index.html")
            val subDir = File(project.rootPathOrUri, "sub").apply { mkdirs() }
            File(subDir, "index.html").writeText("<html><body>Sub</body></html>")

            fun fakeRequest(url: String): WebResourceRequest = object : WebResourceRequest {
                override fun getUrl(): Uri = Uri.parse(url)
                override fun isForMainFrame(): Boolean = true
                override fun isRedirect(): Boolean = false
                override fun hasGesture(): Boolean = false
                override fun getMethod(): String = "GET"
                override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
            }

            // Override is ONLY for sub/index.html; requesting /index.html must still return root index.html!
            val overrides = mapOf("sub/index.html" to "<html><body>Sub Live</body></html>")
            val rootResp = WebPreviewBridge.interceptRequest(
                ctx, project, fakeRequest("https://codex.local/index.html"), overrides
            )
            assertEquals(rootFile.readText(), rootResp!!.data.bufferedReader().readText())

            val subResp = WebPreviewBridge.interceptRequest(
                ctx, project, fakeRequest("https://codex.local/sub/index.html"), overrides
            )
            assertEquals("<html><body>Sub Live</body></html>", subResp!!.data.bufferedReader().readText())

            storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `empty search query operations do not crash controller and full navigation routes work`() {
        val ctx = appContext()
        val editor = CodeEditor(ctx)
        editor.setText("hello")
        val controller = EditorController().apply { this.editor = editor }
        // Guarded against IllegalStateException when no query is active
        controller.gotoNextMatch()
        controller.gotoPreviousMatch()
        controller.replaceCurrentMatch("x")
        controller.replaceAllMatches("x")
        editor.release()

        val vm = IdeViewModel(ctx)
        composeTestRule.setContent {
            CodeXIdeApp(isExpandedWidth = false, viewModel = vm)
        }
        composeTestRule.waitForIdle()

        // Navigate across every primary destination + About
        composeTestRule.onNodeWithTag("home_about_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("about_screen").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_preview").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("web_preview_screen").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_console").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("console_panel").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_editor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("editor_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("topbar_search_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("in_file_search_bar").assertIsDisplayed()
    }

    @Test
    fun `real formatters accurately format JSON XML HTML CSS JS and reject invalid syntax`() {
        // 1. JSON valid & trailing garbage rejection
        val jsonOk = CodeFormatter.format(LanguageId.JSON, "{\"z\":1,\"a\":[true,false]}", 2).getOrThrow()
        assertTrue(jsonOk.contains("\n"))
        assertTrue(CodeFormatter.format(LanguageId.JSON, "{\"a\":1} trailing_junk", 2).isFailure)

        // 2. XML valid & malformed rejection
        val xmlRaw = "<?xml version=\"1.0\" encoding=\"utf-8\"?><resources><string name=\"app\">CodeX</string><item/></resources>"
        val xmlFormatted = CodeFormatter.format(LanguageId.XML, xmlRaw, 4).getOrThrow()
        assertTrue(xmlFormatted.contains("<?xml"))
        assertTrue(xmlFormatted.contains("    <string name=\"app\">CodeX</string>"))
        assertTrue(xmlFormatted.contains("    <item />"))
        assertTrue(CodeFormatter.format(LanguageId.XML, "<root><unclosed></root>", 4).isFailure)

        // 3. HTML5 with void tags, pre block, embedded style & script
        val htmlRaw = "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><style>body{margin:0;color:#fff;}</style></head><body><h1>Hola</h1><br><pre>  keep\n  spaces</pre><script>function hi(){return 1;}</script></body></html>"
        val htmlFormatted = CodeFormatter.format(LanguageId.HTML, htmlRaw, 2).getOrThrow()
        assertTrue(htmlFormatted.contains("<!DOCTYPE html>"))
        assertTrue(htmlFormatted.contains("<meta charset=\"UTF-8\">"))
        assertTrue(htmlFormatted.contains("  <head>"))
        assertTrue(htmlFormatted.contains("<pre>  keep\n  spaces</pre>"))
        assertTrue(htmlFormatted.contains("margin: 0;"))
        assertTrue(htmlFormatted.contains("return 1;"))

        // 4. CSS preserves braces inside strings/comments and handles @media
        val cssRaw = "/* {ignore} */ @media (max-width:600px){.card::before{content:\"{ok}\";background:url(data:image/png;base64,AAA);}}"
        val cssFormatted = CodeFormatter.format(LanguageId.CSS, cssRaw, 2).getOrThrow()
        assertTrue(cssFormatted.contains("content: \"{ok}\";"))
        assertTrue(cssFormatted.contains("@media (max-width: 600px) {"))
        assertTrue(cssFormatted.contains("  .card::before {"))
        assertTrue(CodeFormatter.format(LanguageId.CSS, ".broken { color: red;", 2).isFailure)

        // 5. JavaScript handles regex, template literals, and for-loop headers without corrupting code
        val jsRaw = "function demo(arr){const re=/a\\/b[\\/]/gi;const tpl=`v=\${arr.length}`;for(let i=0;i<arr.length;i++){if(i>0){return re.test(tpl);}}return false;}"
        val jsFormatted = CodeFormatter.format(LanguageId.JAVASCRIPT, jsRaw, 2).getOrThrow()
        assertTrue(jsFormatted.contains("const re = /a\\/b[\\/]/gi;"))
        assertTrue(jsFormatted.contains("for (let i = 0; i < arr.length; i++) {"))
        assertTrue(jsFormatted.contains("const tpl = `v=\${arr.length}`;"))
        assertTrue(CodeFormatter.format(LanguageId.JAVASCRIPT, "function bad() { const x = (1 + 2; }", 2).isFailure)
    }

    @Test
    fun `unsupported languages disable formatting cleanly without mutating code`() {
        val unsupported = listOf(
            LanguageId.TYPESCRIPT,
            LanguageId.KOTLIN,
            LanguageId.JAVA,
            LanguageId.C,
            LanguageId.CPP,
            LanguageId.PHP,
            LanguageId.LUA,
            LanguageId.LUAU,
            LanguageId.PYTHON,
            LanguageId.SQL,
            LanguageId.YAML,
            LanguageId.MARKDOWN,
            LanguageId.PLAIN_TEXT
        )
        unsupported.forEach { lang ->
            assertFalse("${lang.name} should not claim formatter support", CodeFormatter.canFormat(lang))
            val res = CodeFormatter.format(lang, "sample { code }", 4)
            assertTrue("${lang.name} format() must fail instead of mangling code", res.isFailure)
            assertTrue(res.exceptionOrNull() is UnsupportedOperationException)
        }
    }

    @Test
    fun `zip import enforces cumulative decompressed size limit across multiple entries`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)
            val beforeProjects = storage.listLocalProjects().map { it.id }.toSet()

            // Create 5 entries x 14 MB each: each entry < 16 MB individual limit, total = 70 MB > 64 MB cumulative limit
            val zipBomb = File(ctx.cacheDir, "cumulative_limit_test.zip")
            if (zipBomb.exists()) zipBomb.delete()
            val chunk = ByteArray(1024 * 1024) // zeros compress down in seconds
            ZipOutputStream(FileOutputStream(zipBomb)).use { zos ->
                for (entryIdx in 1..5) {
                    zos.putNextEntry(ZipEntry("proj/part_$entryIdx.txt"))
                    repeat(14) { zos.write(chunk) }
                    zos.closeEntry()
                }
            }

            val result = storage.importZipProject(Uri.fromFile(zipBomb), "TooBigZip")
            assertTrue("Archive > 64 MB cumulative decompressed size must be rejected", result.isFailure)
            assertTrue(result.exceptionOrNull()?.message?.contains("64 MB") == true)

            // Verify partial extraction folder was cleaned up
            val afterProjects = storage.listLocalProjects().map { it.id }.toSet()
            assertEquals(beforeProjects, afterProjects)
            zipBomb.delete()
        }
    }

    @Test
    fun `web preview bridge blocks external urls redirects and file content schemes`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)
            val project = storage.createProjectFromTemplate("SecPreview", ProjectTemplate.HTML_BASIC).getOrThrow()

            fun fakeRequest(url: String, mainFrame: Boolean = false): WebResourceRequest = object : WebResourceRequest {
                override fun getUrl(): Uri = Uri.parse(url)
                override fun isForMainFrame(): Boolean = mainFrame
                override fun isRedirect(): Boolean = false
                override fun hasGesture(): Boolean = false
                override fun getMethod(): String = "GET"
                override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
            }

            // Navigation allow-list checks
            assertTrue(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("https://codex.local/index.html")))
            assertFalse(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("http://codex.local/index.html")))
            assertFalse(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("https://evil.example.com/")))
            assertFalse(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("file:///etc/passwd")))
            assertFalse(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("content://com.android.providers/1")))
            assertFalse(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("intent://scan/#Intent;end")))
            assertFalse(WebPreviewBridge.isAllowedNavigationUrl(Uri.parse("javascript:alert(1)")))

            // Sanitized entry URL prevents traversal prefixes
            assertEquals("https://codex.local/pages/about.html", WebPreviewBridge.buildEntryUrl("/../../pages/about.html"))

            // Blocked external resources must return 403 (never null, which would let WebView fetch over network)
            val blockedLogs = mutableListOf<String>()
            val externalUrls = listOf(
                "https://cdn.evil.com/payload.js",
                "http://example.com/style.css",
                "file:///data/local/tmp/secret.txt",
                "content://settings/system",
                "ws://evil.com/socket"
            )
            externalUrls.forEach { url ->
                val resp = WebPreviewBridge.interceptRequest(
                    ctx,
                    project,
                    fakeRequest(url, mainFrame = false),
                    emptyMap(),
                    onBlocked = { blockedLogs.add(it) }
                )
                assertNotNull("Expected 403 WebResourceResponse for $url", resp)
                assertEquals(403, resp!!.statusCode)
            }
            assertEquals(externalUrls.size, blockedLogs.size)

            // Valid HTML response attaches Content-Security-Policy header
            val htmlResp = WebPreviewBridge.interceptRequest(
                ctx, project, fakeRequest("https://codex.local/index.html", mainFrame = true), emptyMap()
            )
            assertNotNull(htmlResp)
            assertEquals(200, htmlResp!!.statusCode)
            assertTrue(htmlResp.responseHeaders["Content-Security-Policy"]?.contains("codex.local") == true)

            storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `syntax analyzer handles large files non-blockingly and survives rapid edits`() {
        val ctx = appContext()
        val editor = CodeEditor(ctx)
        editor.colorScheme = CodeXColorSchemes.createScheme(EditorThemePreset.CODEX_DARK, "#4F8CFF")
        editor.setEditorLanguage(CodeXLanguage(LanguageId.KOTLIN, 4))

        val bigCode = buildString {
            append("@Composable\n")
            append("val banner = \"\"\"\n  linea 1\n  linea 2\n\"\"\"\n")
            repeat(1500) { i ->
                append("fun fn$i(x: Int): Int { return x + $i }\n")
            }
        }
        val startMs = System.currentTimeMillis()
        editor.setText(bigCode)
        val elapsedMs = System.currentTimeMillis() - startMs
        // Async reset should avoid long main-thread stalls (well under 1s on Robolectric too)
        assertTrue("Setting large text blocked too long: ${elapsedMs}ms", elapsedMs < 2000L)

        // Rapid consecutive insertions to test cooperative cancellation without crashes
        for (k in 1..5) {
            editor.text.insert(0, 0, "// edit $k\n")
            shadowOf(Looper.getMainLooper()).idle()
        }
        repeat(15) {
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue(editor.text.lineCount > 6000)
        editor.release()
    }

    @Test
    fun `persistence flushes autosave on background and preserves unsaved drafts plus cursor on restart`() {
        runBlocking {
            val ctx = appContext()
            val storage = FileStorageService(ctx)
            val prefs = PreferencesRepository(ctx)

            val project = storage.createProjectFromTemplate("PersistCycle", ProjectTemplate.HTML_CSS_JS).getOrThrow()
            val indexNode = storage.collectEditableFiles(project).first { it.name == "index.html" }
            val cssNode = storage.collectEditableFiles(project).first { it.name == "main.css" }

            // Part A: autoSaveEnabled = true + ON_STOP flush before 1200ms debounce expires
            val vm1 = IdeViewModel(ctx, storage, prefs)
            drainAsync()
            vm1.setAutoSaveEnabled(true)
            vm1.openProject(project, closeExistingTabs = true)
            drainAsync()
            vm1.openFile(cssNode)
            drainAsync()

            val flushedCss = "/* Flushed on ON_STOP */\nbody { color: #4F8CFF; }\n"
            vm1.onEditorTextChanged(cssNode.pathOrUri, flushedCss)
            vm1.onCursorPositionChanged(cssNode.pathOrUri, lineZeroBased = 1, colZeroBased = 7)
            vm1.onAppBackgrounded().join()

            // Verify disk received immediate flush
            assertEquals(flushedCss, File(cssNode.pathOrUri).readText())

            // Simulate app restart
            val vm2 = IdeViewModel(ctx, storage, prefs)
            drainAsync()
            val restoredCss = vm2.uiState.value.openTabs.first { it.id == cssNode.pathOrUri }
            assertEquals(flushedCss, restoredCss.content)
            assertFalse(restoredCss.isDirty)
            assertEquals(1, restoredCss.cursorLine)
            assertEquals(7, restoredCss.cursorColumn)
            assertEquals(cssNode.pathOrUri, vm2.uiState.value.activeTabId)

            // Part B: autoSaveEnabled = false preserves manual unsaved draft across restart
            vm2.setAutoSaveEnabled(false)
            drainAsync()
            val unsavedDraft = "/* Unsaved draft kept across restart */\nbody { background: #111318; }\n"
            vm2.onEditorTextChanged(cssNode.pathOrUri, unsavedDraft)
            vm2.onCursorPositionChanged(cssNode.pathOrUri, lineZeroBased = 1, colZeroBased = 12)
            vm2.selectTab(indexNode.pathOrUri)
            vm2.onAppBackgrounded().join()

            // Disk should still retain flushedCss (not overwritten automatically!)
            assertEquals(flushedCss, File(cssNode.pathOrUri).readText())

            // Restart into vm3
            val vm3 = IdeViewModel(ctx, storage, prefs)
            drainAsync()
            assertEquals(indexNode.pathOrUri, vm3.uiState.value.activeTabId)
            val restoredDraftTab = vm3.uiState.value.openTabs.first { it.id == cssNode.pathOrUri }
            assertEquals(unsavedDraft, restoredDraftTab.content)
            assertEquals(flushedCss, restoredDraftTab.savedContent)
            assertTrue(restoredDraftTab.isDirty)
            assertEquals(1, restoredDraftTab.cursorLine)
            assertEquals(12, restoredDraftTab.cursorColumn)

            // Explicit save persists draft to disk and clears dirty state
            vm3.selectTab(cssNode.pathOrUri)
            vm3.saveActiveTab()
            drainAsync()
            assertEquals(unsavedDraft, File(cssNode.pathOrUri).readText())
            assertFalse(vm3.uiState.value.openTabs.first { it.id == cssNode.pathOrUri }.isDirty)

            storage.deleteLocalProject(project)
        }
    }

    @Test
    fun `gradle wrapper files and proguard release rules exist for android studio import`() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() }
        assertNotNull("Could not locate Gradle project root", projectRoot)
        val root = projectRoot!!
        assertTrue("gradlew missing", File(root, "gradlew").exists())
        assertTrue("gradlew.bat missing", File(root, "gradlew.bat").exists())
        assertTrue("gradle-wrapper.jar missing", File(root, "gradle/wrapper/gradle-wrapper.jar").exists())
        assertTrue("gradle-wrapper.properties missing", File(root, "gradle/wrapper/gradle-wrapper.properties").exists())

        val proguard = File(root, "app/proguard-rules.pro").readText()
        assertTrue(proguard.contains("com.example.model.**"))
        assertTrue(proguard.contains("io.github.rosemoe.sora.**"))
    }
}
