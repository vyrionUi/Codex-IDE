package com.example.ui.components

import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Vista previa (aproximada)") },
        text = {
            val page = html
            if (page == null) Text("Generando…") else AndroidView(
                factory = { WebView(it).apply { settings.javaScriptEnabled = true } },
                update = {
                    // Solo recarga si cambió, para no perder la pestaña elegida.
                    if (it.tag != page) {
                        it.tag = page
                        it.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(260.dp)
            )
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } }
    )
}
