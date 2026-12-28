package com.example.ui.components

import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.editor.LuauChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun GuiPreviewDialog(
    source: String,
    onResult: (logs: List<String>, error: String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val html by produceState<String?>(null, source) {
        value = withContext(Dispatchers.Default) {
            fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
            val json = LuauChecker.preview(asset("gui_mock.lua"), source)
            val data = JSONObject(json)
            val logs = data.optJSONArray("logs")
            val lines = List(logs?.length() ?: 0) { logs!!.getString(it) }
            withContext(Dispatchers.Main) { onResult(lines, data.optString("error")) }
            if (data.has("tree")) asset("gui_preview.html").replace("/*DATA*/null", json.replace("</", "<\\/")) else null
        }
    }
    // Horizontal mientras está abierta, como un juego de Roblox; al cerrar se restaura.
    DisposableEffect(Unit) {
        var current = context
        while (current !is Activity && current is ContextWrapper) current = current.baseContext
        val activity = current as? Activity
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity?.requestedOrientation = previous }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color(0xFF202632))) {
            val page = html
            if (page == null) {
                Text("Generando…", color = Color.White, modifier = Modifier.align(Alignment.Center))
            } else {
                AndroidView(
                    factory = {
                        WebView(it).apply {
                            settings.javaScriptEnabled = true
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = {
                        // Solo recarga si cambió, para no perder la pestaña elegida.
                        if (it.tag != page) {
                            it.tag = page
                            it.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                Text("✕ Cerrar", color = Color.White)
            }
        }
    }
}
