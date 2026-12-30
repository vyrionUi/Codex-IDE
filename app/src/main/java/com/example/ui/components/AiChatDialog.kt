package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiChatDialog(fileName: String?, fileContent: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AiSettings(context) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(AiProvider.CLAUDE) }
    var key by remember(provider) { mutableStateOf(settings.key(provider)) }
    var model by remember(provider) { mutableStateOf(settings.model(provider)) }
    var models by remember(provider) { mutableStateOf(emptyList<String>()) }
    var keyInput by remember(provider) { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var attach by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    LaunchedEffect(AiChatSession.messages.size) {
        if (AiChatSession.messages.isNotEmpty()) listState.animateScrollToItem(AiChatSession.messages.lastIndex)
    }

    fun loadModels() {
        val current = key ?: return
        val asked = provider
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AiClient.models(asked, current) } }
                .onSuccess { if (asked == provider) { models = it; menu = true } }
                .onFailure { AiChatSession.error = it.message }
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding().imePadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Chat con IA", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { AiChatSession.messages.clear() }, enabled = !AiChatSession.busy) { Text("Borrar") }
                    TextButton(onClick = onClose) { Text("Cerrar") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiProvider.entries.forEach {
                        FilterChip(selected = it == provider, onClick = { provider = it }, label = { Text(it.label) })
                    }
                }
                if (key == null) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("API key de ${provider.label}") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(enabled = keyInput.isNotBlank(), onClick = {
                        settings.saveKey(provider, keyInput)
                        key = keyInput.trim()
                        keyInput = ""
                        loadModels()
                    }) { Text("Guardar clave") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(onClick = { if (models.isEmpty()) loadModels() else menu = true }) {
                                Text(model.ifEmpty { "Elegir modelo" }, maxLines = 1)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                models.forEach { name ->
                                    DropdownMenuItem(text = { Text(name) }, onClick = {
                                        model = name
                                        settings.saveModel(provider, name)
                                        menu = false
                                    })
                                }
                            }
                        }
                        TextButton(onClick = { settings.removeKey(provider); key = null }) { Text("Quitar clave") }
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AiChatSession.messages) { message ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text(if (message.fromUser) "Tú" else "IA", style = MaterialTheme.typography.labelSmall)
                                SelectionContainer { Text(message.text) }
                                if (!message.fromUser) {
                                    val code = Regex("```[^\\n]*\\n([\\s\\S]*?)```").findAll(message.text)
                                        .joinToString("\n") { it.groupValues[1] }
                                    TextButton(onClick = { clipboard.setText(AnnotatedString(code.ifEmpty { message.text })) }) {
                                        Text(if (code.isEmpty()) "Copiar" else "Copiar código")
                                    }
                                }
                            }
                        }
                    }
                }
                if (AiChatSession.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                AiChatSession.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (fileName != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = attach, onCheckedChange = { attach = it })
                        Text("Enviar $fileName", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Escribe tu pregunta") },
                        maxLines = 4,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        enabled = key != null && model.isNotEmpty() && input.isNotBlank() && !AiChatSession.busy,
                        onClick = {
                            val file = if (attach && fileName != null && fileContent != null) fileName to fileContent else null
                            if (file != null && file.second.length > 200_000) {
                                AiChatSession.error = "El archivo es demasiado grande para enviarlo."
                            } else {
                                AiChatSession.send(provider, key!!, model, input.trim(), file)
                                input = ""
                                attach = false
                            }
                        }
                    ) { Text("Enviar") }
                }
            }
        }
    }
}
