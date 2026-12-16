package com.example.vyrion

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ClaudeBridgeState(
    val enabled: Boolean = false,
    val allowWrites: Boolean = false,
    val status: String = "Apagado",
    /** URL del conector para pegar en claude.ai (vacía si aún no hay servidor guardado). */
    val connectorUrl: String = "",
    val vyrionConnected: Boolean = false,
)

/**
 * Arranca y detiene el puente MCP según dos condiciones: el usuario lo activó y hay conexión con el
 * servidor Vyrion. Reutiliza la sesión IDE de VyrionConnection (no guarda ningún token nuevo).
 * Apagado y solo lectura por defecto.
 */
class ClaudeBridgeController(
    context: Context,
    private val scope: CoroutineScope,
    private val connection: VyrionConnection,
    private val files: ProjectFiles,
    private val publisher: PublishTools? = null,
    private val allowPublish: () -> Boolean = { false },
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        ClaudeBridgeState(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            allowWrites = prefs.getBoolean(KEY_WRITES, false),
        )
    )
    val state: StateFlow<ClaudeBridgeState> = _state.asStateFlow()

    private var client: IdeBridgeClient? = null
    private var runningKey: String? = null

    init {
        scope.launch {
            connection.state
                .map { it.isConnected to it.savedUrl }
                .distinctUntilChanged()
                .collect { (connected, url) ->
                    _state.update {
                        it.copy(
                            vyrionConnected = connected,
                            connectorUrl = if (url.isBlank()) "" else url.trimEnd('/') + "/mcp",
                        )
                    }
                    reconcile()
                }
        }
    }

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        _state.update { it.copy(enabled = value) }
        reconcile()
    }

    fun setAllowWrites(value: Boolean) {
        prefs.edit().putBoolean(KEY_WRITES, value).apply()
        _state.update { it.copy(allowWrites = value) }
        reconcile() // el modo se anuncia al servidor al abrir la conexión: reabrir con el modo nuevo
    }

    private fun setStatus(text: String) {
        _state.update { it.copy(status = text) }
    }

    private fun reconcile() {
        val s = _state.value
        val url = connection.state.value.savedUrl.trimEnd('/')
        val shouldRun = s.enabled && s.vyrionConnected && url.isNotBlank()
        val key = if (shouldRun) "$url|${s.allowWrites}" else null
        if (key == runningKey) {
            if (!shouldRun) setStatus(idleStatus(s))
            return
        }
        client?.stop()
        client = null
        runningKey = null
        if (!shouldRun) {
            setStatus(idleStatus(s))
            return
        }
        val c = IdeBridgeClient(
            baseUrl = url,
            session = { connection.bridgeBearer() },
            renew = { connection.bridgeRenewBearer() },
            files = files,
            allowWrites = { _state.value.allowWrites },
            publisher = publisher,
            allowPublish = allowPublish,
            onStatus = { msg -> setStatus(msg) },
        )
        client = c
        runningKey = key
        setStatus("Conectando con el servidor…")
        c.start(scope)
    }

    private fun idleStatus(s: ClaudeBridgeState): String = when {
        !s.enabled -> "Apagado"
        !s.vyrionConnected -> "Esperando la conexión con tu servidor Vyrion."
        else -> "Apagado"
    }

    private companion object {
        const val PREFS = "codex_claude_bridge"
        const val KEY_ENABLED = "enabled"
        const val KEY_WRITES = "allow_writes"
    }
}
