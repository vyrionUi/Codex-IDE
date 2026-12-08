package com.example.discord

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Backend real: usa Discord Social SDK (Rich Presence vía RPC, sin autenticación) mediante
 * [NativeBridge]. No simula éxito: si el SDK no está o Discord no responde, devuelve Failure.
 */
class NativePresenceBackend(
    private val bridge: NativeBridge,
    private val resultTimeoutMs: Long = 8_000L,
    private val pollIntervalMs: Long = 100L
) : PresenceBackend {

    private var initialized = false

    override suspend fun initialize(applicationId: Long): PresenceResult = guarded {
        if (!bridge.isAvailable) {
            return@guarded PresenceResult.Failure(
                FailureKind.SDK_UNAVAILABLE,
                "Este APK se compiló sin el Discord Social SDK."
            )
        }
        initialized = bridge.init(applicationId)
        if (initialized) PresenceResult.Success
        else PresenceResult.Failure(FailureKind.CONNECTION_ERROR, "No se pudo crear el cliente de Discord.")
    }

    override suspend fun publish(activity: PresenceActivity): PresenceResult = guarded {
        if (!initialized) {
            return@guarded PresenceResult.Failure(FailureKind.DISCONNECTED, "Cliente de Discord no inicializado.")
        }
        bridge.drainEvents() // descarta resultados antiguos
        if (!bridge.update(activity.details, activity.state, activity.startTimestampSec)) {
            return@guarded PresenceResult.Failure(FailureKind.CONNECTION_ERROR, "El SDK rechazó la actualización.")
        }
        var waited = 0L
        while (waited <= resultTimeoutMs) {
            bridge.runCallbacks()
            val outcome = bridge.drainEvents().lastOrNull { it == EVENT_OK || it.startsWith(EVENT_ERR) }
            if (outcome != null) {
                return@guarded if (outcome == EVENT_OK) {
                    PresenceResult.Success
                } else {
                    PresenceResult.Failure(
                        FailureKind.CONNECTION_ERROR,
                        outcome.removePrefix(EVENT_ERR).take(200).ifBlank { "Error desconocido de Discord." }
                    )
                }
            }
            delay(pollIntervalMs)
            waited += pollIntervalMs
        }
        PresenceResult.Failure(FailureKind.DISCONNECTED, "Discord no respondió (¿app cerrada o sin sesión?).")
    }

    override suspend fun clear() {
        runCatching { bridge.clearAndDispose() }
        initialized = false
    }

    override fun shutdown() {
        runCatching { bridge.clearAndDispose() }
        initialized = false
    }

    private suspend fun guarded(block: suspend () -> PresenceResult): PresenceResult =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            PresenceResult.Failure(FailureKind.UNKNOWN, t.message ?: t.javaClass.simpleName)
        }

    private companion object {
        const val EVENT_OK = "ok"
        const val EVENT_ERR = "err:"
    }
}
