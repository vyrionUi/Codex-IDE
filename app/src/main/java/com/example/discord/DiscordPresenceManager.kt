package com.example.discord

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Orquesta el ciclo de vida de la presencia: conecta, publica, actualiza ante cambios,
 * se pausa en segundo plano y reintenta con espera creciente si Discord falla.
 *
 * Reglas clave:
 *  - Nada bloquea el hilo principal: las llamadas al backend corren en [workDispatcher].
 *  - Ningún error escapa (incluidos UnsatisfiedLinkError): se convierte en [DiscordPresenceStatus].
 *  - Si Discord no está disponible, la app sigue funcionando; solo cambia el estado.
 */
class DiscordPresenceManager(
    private val scope: CoroutineScope,
    private val backend: PresenceBackend,
    private val workDispatcher: CoroutineDispatcher,
    private val applicationId: Long?,
    private val isDiscordInstalled: () -> Boolean = { true },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val minPublishIntervalMs: Long = 5_000L,
    private val backgroundGraceMs: Long = 20_000L,
    private val retryDelaysMs: List<Long> = listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L),
    private val onClosed: () -> Unit = {}
) {
    private data class Session(val active: Boolean, val startSec: Long)
    private data class Desired(
        val settings: DiscordPresenceSettings,
        val snapshot: EditorSnapshot,
        val session: Session
    )

    private val _status = MutableStateFlow<DiscordPresenceStatus>(DiscordPresenceStatus.Disabled)
    val status: StateFlow<DiscordPresenceStatus> = _status.asStateFlow()

    private val foreground = MutableStateFlow(false)
    private var job: Job? = null

    // Estado confinado a la corrutina colectora (collectLatest procesa de uno en uno).
    private var initialized = false
    private var lastPublishAtMs: Long? = null
    private var lastPublished: PresenceActivity? = null
    private var sessionStartSec = 0L
    private var sessionActive = false

    fun start(settings: Flow<DiscordPresenceSettings>, snapshots: Flow<EditorSnapshot>) {
        if (job != null) return
        job = scope.launch {
            combine(
                settings.distinctUntilChanged(),
                snapshots.distinctUntilChanged(),
                sessionFlow()
            ) { s, snap, session -> Desired(s, snap, session) }
                .distinctUntilChanged()
                .collectLatest { desired -> apply(desired) }
        }
    }

    /** true al volver a primer plano (ON_START); false al pasar a segundo plano (ON_STOP). */
    fun setForeground(isForeground: Boolean) {
        foreground.value = isForeground
    }

    /** App cerrada: detiene todo y libera el SDK sin bloquear el hilo llamador. */
    fun shutdown() {
        job?.cancel()
        job = null
        _status.value = DiscordPresenceStatus.Disabled
        workDispatcher.dispatch(EmptyCoroutineContext, Runnable {
            runCatching { backend.shutdown() }
            runCatching { onClosed() }
        })
    }

    /**
     * Un cambio breve a segundo plano (selector de archivos, compartir…) no borra la presencia
     * ni reinicia el cronómetro: solo se pausa pasado [backgroundGraceMs].
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun sessionFlow(): Flow<Session> = foreground.transformLatest { isForeground ->
        if (isForeground) {
            if (!sessionActive) {
                sessionStartSec = clockMs() / 1000
                sessionActive = true
            }
            emit(Session(true, sessionStartSec))
        } else {
            if (sessionActive) delay(backgroundGraceMs)
            sessionActive = false
            emit(Session(false, 0L))
        }
    }

    private suspend fun apply(desired: Desired) {
        val settings = desired.settings
        when {
            !settings.enabled -> goOff(DiscordPresenceStatus.Disabled)
            applicationId == null -> _status.value = DiscordPresenceStatus.NotConfigured
            !desired.session.active -> goOff(DiscordPresenceStatus.Paused)
            else -> {
                val activity = PresenceActivityBuilder.build(
                    desired.snapshot, settings, desired.session.startSec
                ) ?: return
                // Si lo que se vería en Discord no cambió (p. ej. cambió el proyecto pero su nombre
                // está oculto), no se reenvía nada.
                if (activity == lastPublished && _status.value == DiscordPresenceStatus.Connected) return
                publishWithRetry(applicationId, activity)
            }
        }
    }

    private suspend fun goOff(newStatus: DiscordPresenceStatus) {
        withContext(NonCancellable) {
            if (initialized) {
                guardedCall { backend.clear(); PresenceResult.Success }
                initialized = false
                lastPublishAtMs = null
            }
            lastPublished = null
            _status.value = newStatus
        }
    }

    private suspend fun publishWithRetry(appId: Long, activity: PresenceActivity) {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            if (_status.value != DiscordPresenceStatus.Connected) {
                _status.value = DiscordPresenceStatus.Connecting
            }

            if (!initialized) {
                val init = guardedCall { backend.initialize(appId) }
                if (init is PresenceResult.Failure) {
                    if (handleFailure(init)) return
                    delay(nextRetryDelay(attempt++))
                    continue
                }
                initialized = true
            }

            lastPublishAtMs?.let { last ->
                val wait = last + minPublishIntervalMs - clockMs()
                if (wait > 0) delay(wait)
            }

            val result = guardedCall { backend.publish(activity) }
            lastPublishAtMs = clockMs()
            when (result) {
                PresenceResult.Success -> {
                    lastPublished = activity
                    _status.value = DiscordPresenceStatus.Connected
                    return
                }
                is PresenceResult.Failure -> {
                    initialized = false // fuerza un cliente nuevo en el reintento
                    lastPublished = null
                    if (handleFailure(result)) return
                    delay(nextRetryDelay(attempt++))
                }
            }
        }
    }

    /** @return true si el fallo es permanente (no tiene sentido reintentar). */
    private fun handleFailure(failure: PresenceResult.Failure): Boolean {
        val kind = if (
            (failure.kind == FailureKind.CONNECTION_ERROR || failure.kind == FailureKind.DISCONNECTED) &&
            !safeIsInstalled()
        ) FailureKind.DISCORD_NOT_INSTALLED else failure.kind

        _status.value = when (kind) {
            FailureKind.SDK_UNAVAILABLE -> DiscordPresenceStatus.SdkUnavailable
            FailureKind.NOT_CONFIGURED -> DiscordPresenceStatus.NotConfigured
            FailureKind.DISCORD_NOT_INSTALLED -> DiscordPresenceStatus.DiscordNotInstalled
            FailureKind.DISCONNECTED -> DiscordPresenceStatus.Disconnected(failure.message)
            FailureKind.CONNECTION_ERROR, FailureKind.UNKNOWN -> DiscordPresenceStatus.Error(failure.message)
        }
        return kind == FailureKind.SDK_UNAVAILABLE || kind == FailureKind.NOT_CONFIGURED
    }

    private fun safeIsInstalled(): Boolean = runCatching { isDiscordInstalled() }.getOrDefault(true)

    private fun nextRetryDelay(attempt: Int): Long =
        retryDelaysMs[attempt.coerceAtMost(retryDelaysMs.lastIndex)]

    private suspend fun guardedCall(block: suspend () -> PresenceResult): PresenceResult =
        try {
            withContext(workDispatcher) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            PresenceResult.Failure(FailureKind.UNKNOWN, t.message ?: t.javaClass.simpleName)
        }
}
