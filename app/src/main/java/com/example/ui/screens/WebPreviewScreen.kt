package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Build
import android.os.Message
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.ConsoleLevel
import com.example.model.EditorTab
import com.example.model.FileNode
import com.example.model.ProjectInfo
import com.example.services.WebPreviewBridge
import com.example.ui.theme.LocalCodeXColors

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPreviewScreen(
    activeProject: ProjectInfo?,
    fileTree: List<FileNode>,
    openTabs: List<EditorTab>,
    entryRelativePath: String,
    reloadNonce: Int,
    onSelectEntryHtml: (String) -> Unit,
    onReload: () -> Unit,
    onBackToEditor: () -> Unit,
    onConsoleLog: (ConsoleLevel, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalCodeXColors.current
    val currentProject by rememberUpdatedState(activeProject)
    val currentTabs by rememberUpdatedState(openTabs)
    val currentLog by rememberUpdatedState(onConsoleLog)

    var lastError by remember { mutableStateOf<String?>(null) }
    var isMobileViewport by remember { mutableStateOf(false) }
    var htmlMenuOpen by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedNonce by remember { mutableIntStateOf(-1) }
    var lastLoadedEntry by remember { mutableStateOf("") }
    var lastLoadedProjectId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val htmlFiles = remember(fileTree, activeProject?.id) {
        val list = mutableListOf<String>()
        fun walk(nodes: List<FileNode>, prefix: String) {
            for (n in nodes) {
                val rel = if (prefix.isEmpty()) n.name else "$prefix/${n.name}"
                if (n.isDirectory) walk(n.children, rel)
                else if (n.name.endsWith(".html", ignoreCase = true) || n.name.endsWith(".htm", ignoreCase = true)) {
                    list.add(rel)
                }
            }
        }
        walk(fileTree, "")
        list.ifEmpty { listOf("index.html") }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .testTag("web_preview_screen")
    ) {
        // Preview Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panel)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onBackToEditor,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.testTag("preview_back_to_editor_btn")
            ) {
                Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Editor", style = MaterialTheme.typography.labelLarge)
            }

            Box(modifier = Modifier.weight(1f)) {
                OutlinedButton(
                    onClick = { htmlMenuOpen = true },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = entryRelativePath,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                DropdownMenu(expanded = htmlMenuOpen, onDismissRequest = { htmlMenuOpen = false }) {
                    htmlFiles.forEach { rel ->
                        DropdownMenuItem(
                            text = { Text(rel) },
                            onClick = {
                                htmlMenuOpen = false
                                onSelectEntryHtml(rel)
                            }
                        )
                    }
                }
            }

            IconButton(
                onClick = { isMobileViewport = !isMobileViewport },
                modifier = Modifier.testTag("preview_viewport_toggle_btn")
            ) {
                Icon(
                    imageVector = if (isMobileViewport) Icons.Filled.PhoneAndroid else Icons.Filled.Laptop,
                    contentDescription = "Alternar tamaño de vista previa",
                    tint = colors.accent
                )
            }

            IconButton(
                onClick = {
                    lastError = null
                    onReload()
                },
                modifier = Modifier.testTag("preview_reload_btn")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Recargar vista previa", tint = colors.textPrimary)
            }
        }

        lastError?.let { err ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.error.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = err,
                    color = colors.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        HorizontalDivider(color = colors.border, thickness = 1.dp)

        // Secure WebView Container
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(colors.background),
            contentAlignment = Alignment.TopCenter
        ) {
            if (activeProject == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Abre un proyecto con archivos HTML para previsualizar.", color = colors.textSecondary)
                }
            } else {
                val frameModifier = if (isMobileViewport) {
                    Modifier
                        .widthIn(max = 390.dp)
                        .fillMaxSize()
                        .padding(12.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                } else {
                    Modifier.fillMaxSize()
                }

                AndroidView(
                    modifier = frameModifier.testTag("preview_webview"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // Secure sandbox restrictions: disable file/content access, popups, mixed content, and external caching
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.databaseEnabled = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                settings.safeBrowsingEnabled = true
                            }
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = false
                            @Suppress("DEPRECATION")
                            settings.setGeolocationEnabled(false)

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUri = request?.url
                                    if (!WebPreviewBridge.isAllowedNavigationUrl(targetUri)) {
                                        val msg = "Navegación/redirección bloqueada: ${targetUri ?: "URI vacía"}"
                                        currentLog(ConsoleLevel.WARN, "WebView", msg)
                                        if (request?.isForMainFrame == true) {
                                            lastError = msg
                                        }
                                        return true
                                    }
                                    return false
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val overrides = currentTabs.associate { it.relativePath to it.content }
                                    return WebPreviewBridge.interceptRequest(
                                        context = ctx,
                                        project = currentProject,
                                        request = request,
                                        unsavedOverrides = overrides,
                                        onBlocked = { blockedMsg ->
                                            currentLog(ConsoleLevel.WARN, "WebView", blockedMsg)
                                        }
                                    )
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    lastError = null
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?
                                ) {
                                    val code = errorResponse?.statusCode ?: return
                                    if (code >= 400) {
                                        val path = request?.url?.path ?: ""
                                        currentLog(ConsoleLevel.WARN, "WebView", "HTTP $code al cargar $path")
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        val msg = "Error WebView: ${error?.description ?: "No se pudo cargar la página"}"
                                        lastError = msg
                                        currentLog(ConsoleLevel.ERROR, "WebView", msg)
                                    }
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?
                                ): Boolean = false

                                override fun onGeolocationPermissionsShowPrompt(
                                    origin: String?,
                                    callback: GeolocationPermissions.Callback?
                                ) {
                                    callback?.invoke(origin, false, false)
                                }

                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                    if (consoleMessage != null) {
                                        val level = when (consoleMessage.messageLevel()) {
                                            ConsoleMessage.MessageLevel.ERROR -> ConsoleLevel.ERROR
                                            ConsoleMessage.MessageLevel.WARNING -> ConsoleLevel.WARN
                                            else -> ConsoleLevel.INFO
                                        }
                                        currentLog(
                                            level,
                                            "JS:${consoleMessage.lineNumber()}",
                                            consoleMessage.message()
                                        )
                                    }
                                    return true
                                }
                            }

                            webViewRef = this
                        }
                    },
                    update = { webView ->
                        val projId = activeProject.id
                        if (lastLoadedNonce != reloadNonce ||
                            lastLoadedEntry != entryRelativePath ||
                            lastLoadedProjectId != projId
                        ) {
                            lastLoadedNonce = reloadNonce
                            lastLoadedEntry = entryRelativePath
                            lastLoadedProjectId = projId
                            webView.loadUrl(WebPreviewBridge.buildEntryUrl(entryRelativePath))
                        }
                    }
                )
            }
        }
    }
}
