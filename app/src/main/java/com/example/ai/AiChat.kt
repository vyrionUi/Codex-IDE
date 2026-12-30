package com.example.ai

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.vyrion.SecretBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

enum class AiProvider(val label: String, val base: String) {
    CLAUDE("Claude", "https://api.anthropic.com/v1"),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta"),
    OPENAI("ChatGPT", "https://api.openai.com/v1"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com")
}

data class ChatMessage(val fromUser: Boolean, val text: String)

/** Claves cifradas y modelo elegido por proveedor. */
class AiSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ai_chat", Context.MODE_PRIVATE)
    fun key(p: AiProvider): String? = prefs.getString("key_${p.name}", null)?.let { SecretBox.decrypt(it) }
    fun saveKey(p: AiProvider, key: String) = prefs.edit().putString("key_${p.name}", SecretBox.encrypt(key.trim())).apply()
    fun removeKey(p: AiProvider) = prefs.edit().remove("key_${p.name}").apply()
    fun model(p: AiProvider): String = prefs.getString("model_${p.name}", "") ?: ""
    fun saveModel(p: AiProvider, model: String) = prefs.edit().putString("model_${p.name}", model).apply()
}

/** Conversación en memoria: sigue aunque se cierre la ventana. */
object AiChatSession {
    val messages = mutableStateListOf<ChatMessage>()
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    private val scope = MainScope()

    fun send(provider: AiProvider, key: String, model: String, text: String, file: Pair<String, String>?) {
        if (busy) return
        busy = true
        error = null
        messages.add(ChatMessage(true, text))
        val history = messages.toList().toMutableList()
        if (file != null) {
            history[history.lastIndex] = ChatMessage(true, "$text\n\nArchivo ${file.first}:\n```\n${file.second}\n```")
        }
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AiClient.reply(provider, key, model, history) } }
                .onSuccess { messages.add(ChatMessage(false, it)) }
                .onFailure {
                    // Se quita la pregunta sin respuesta para que el historial siga alternando.
                    messages.removeAt(messages.lastIndex)
                    error = it.message ?: "No se pudo conectar."
                }
            busy = false
        }
    }
}

object AiClient {
    /** Pregunta al proveedor qué modelos puede usar esta clave. */
    fun models(p: AiProvider, key: String): List<String> {
        val suffix = when (p) { AiProvider.CLAUDE -> "?limit=100"; AiProvider.GEMINI -> "?pageSize=200"; else -> "" }
        val json = request(p, key, "${p.base}/models$suffix", null)
        if (p == AiProvider.GEMINI) {
            return json.getJSONArray("models").objects()
                .filter { it.optJSONArray("supportedGenerationMethods")?.toString()?.contains("generateContent") == true }
                .map { it.getString("name").removePrefix("models/") }
        }
        val ids = json.getJSONArray("data").objects().map { it.getString("id") }
        return if (p == AiProvider.OPENAI) ids.filter { it.startsWith("gpt") || Regex("^o\\d.*").matches(it) }.sorted() else ids
    }

    fun reply(p: AiProvider, key: String, model: String, history: List<ChatMessage>): String {
        val role = { m: ChatMessage -> if (m.fromUser) "user" else if (p == AiProvider.GEMINI) "model" else "assistant" }
        val list = JSONArray()
        history.forEach {
            val item = JSONObject().put("role", role(it))
            if (p == AiProvider.GEMINI) item.put("parts", JSONArray().put(JSONObject().put("text", it.text)))
            else item.put("content", it.text)
            list.put(item)
        }
        return when (p) {
            AiProvider.CLAUDE -> {
                val body = JSONObject().put("model", model).put("max_tokens", 8192).put("messages", list)
                val json = request(p, key, "${p.base}/messages", body)
                val text = json.getJSONArray("content").objects()
                    .filter { it.optString("type") == "text" }.joinToString("") { it.getString("text") }
                if (json.optString("stop_reason") == "max_tokens") "$text\n\n[Respuesta cortada por longitud]" else text
            }
            AiProvider.GEMINI -> {
                val json = request(p, key, "${p.base}/models/$model:generateContent", JSONObject().put("contents", list))
                json.getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
                    .getJSONArray("parts").objects().joinToString("") { it.optString("text") }
            }
            else -> {
                val body = JSONObject().put("model", model).put("messages", list)
                request(p, key, "${p.base}/chat/completions", body)
                    .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            }
        }.ifBlank { "(Respuesta vacía)" }
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun request(p: AiProvider, key: String, url: String, body: JSONObject?): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000
            c.readTimeout = 180_000
            when (p) {
                AiProvider.CLAUDE -> {
                    c.setRequestProperty("x-api-key", key)
                    c.setRequestProperty("anthropic-version", "2023-06-01")
                }
                AiProvider.GEMINI -> c.setRequestProperty("x-goog-api-key", key)
                else -> c.setRequestProperty("Authorization", "Bearer $key")
            }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val ok = c.responseCode in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) {
                val detail = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrDefault("")
                error("${p.label} respondió ${c.responseCode}. $detail")
            }
            return JSONObject(text)
        } finally {
            c.disconnect()
        }
    }
}
