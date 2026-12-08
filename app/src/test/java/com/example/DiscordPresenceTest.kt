package com.example

import com.example.discord.DiscordPresenceManager
import com.example.discord.DiscordPresenceSettings
import com.example.discord.DiscordPresenceStatus
import com.example.discord.EditorSnapshot
import com.example.discord.FailureKind
import com.example.discord.NativeBridge
import com.example.discord.NativePresenceBackend
import com.example.discord.PresenceActivity
import com.example.discord.PresenceActivityBuilder
import com.example.discord.PresenceBackend
import com.example.discord.PresenceResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// ----------------------------------------------------------------------------------------------
// Falsos de prueba. NUNCA se usan en la app real: simulan fallos y éxitos solo dentro de los tests.
// ----------------------------------------------------------------------------------------------

private class FakeBackend(private val nowMs: () -> Long) : PresenceBackend {
    var initCalls = 0
    var clearCalls = 0
    var shutdownCalls = 0
    var initResult: PresenceResult = PresenceResult.Success
    val publishResults = ArrayDeque<PresenceResult>()
    var throwOnPublish: Throwable? = null
    val attempts = mutableListOf<PresenceActivity>()
    val attemptTimes = mutableListOf<Long>()

    override suspend fun initialize(applicationId: Long): PresenceResult {
        initCalls++
        return initResult
    }

    override suspend fun publish(activity: PresenceActivity): PresenceResult {
        attempts += activity
        attemptTimes += nowMs()
        throwOnPublish?.let { throw it }
        return publishResults.removeFirstOrNull() ?: PresenceResult.Success
    }

    override suspend fun clear() {
        clearCalls++
    }

    override fun shutdown() {
        shutdownCalls++
    }
}

private class FakeBridge : NativeBridge {
    var available = true
    var initOk = true
    var updateOk = true
    var throwOnUpdate: Throwable? = null
    var eventsAfterUpdate: List<String> = emptyList()
    var disposeCalls = 0
    private val pending = mutableListOf<String>()

    override val isAvailable get() = available
    override fun init(applicationId: Long) = initOk
    override fun update(details: String?, state: String?, startSec: Long): Boolean {
        throwOnUpdate?.let { throw it }
        pending += eventsAfterUpdate
        return updateOk
    }

    override fun runCallbacks() = Unit
    override fun drainEvents(): List<String> = pending.toList().also { pending.clear() }
    override fun clearAndDispose() {
        disposeCalls++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordPresenceTest {

    private val kotlinSnapshot = EditorSnapshot(projectName = "Demo", fileName = "Main.kt", languageName = "Kotlin")

    private class Harness(
        val testScope: TestScope,
        val backend: FakeBackend,
        val manager: DiscordPresenceManager,
        val settings: MutableStateFlow<DiscordPresenceSettings>,
        val snapshot: MutableStateFlow<EditorSnapshot>,
        val closed: () -> Boolean
    )

    private fun TestScope.harness(
        appId: Long? = 1234567890123456789L,
        installed: Boolean = true,
        minPublishIntervalMs: Long = 0L,
        initial: EditorSnapshot,
        startSettings: DiscordPresenceSettings = DiscordPresenceSettings()
    ): Harness {
        val backend = FakeBackend { testScheduler.currentTime }
        val settings = MutableStateFlow(startSettings)
        val snapshot = MutableStateFlow(initial)
        var closed = false
        val manager = DiscordPresenceManager(
            scope = backgroundScope,
            backend = backend,
            workDispatcher = StandardTestDispatcher(testScheduler),
            applicationId = appId,
            isDiscordInstalled = { installed },
            clockMs = { testScheduler.currentTime },
            minPublishIntervalMs = minPublishIntervalMs,
            backgroundGraceMs = 1_000L,
            retryDelaysMs = listOf(1_000L, 2_000L, 4_000L),
            onClosed = { closed = true }
        )
        manager.start(settings, snapshot)
        return Harness(this, backend, manager, settings, snapshot) { closed }
    }

    // ------------------------------------------------------------------ privacidad (función pura)

    @Test
    fun `hidden project name is never part of the activity`() {
        val settings = DiscordPresenceSettings(showProjectName = false, showFileName = true, showLanguage = true)
        val activity = PresenceActivityBuilder.build(kotlinSnapshot, settings, 10L)!!
        val all = "${activity.details} ${activity.state}"
        assertFalse(all.contains("Demo"))
        assertTrue(all.contains("Main.kt"))
        assertTrue(all.contains("Kotlin"))
    }

    @Test
    fun `hidden file name is never part of the activity`() {
        val settings = DiscordPresenceSettings(showProjectName = true, showFileName = false, showLanguage = true)
        val activity = PresenceActivityBuilder.build(kotlinSnapshot, settings, 10L)!!
        val all = "${activity.details} ${activity.state}"
        assertFalse(all.contains("Main.kt"))
        assertTrue(all.contains("Demo"))
    }

    @Test
    fun `hidden language is never part of the activity`() {
        val settings = DiscordPresenceSettings(showProjectName = true, showFileName = true, showLanguage = false)
        val activity = PresenceActivityBuilder.build(kotlinSnapshot, settings, 10L)!!
        assertFalse("${activity.details} ${activity.state}".contains("Kotlin"))
    }

    @Test
    fun `everything hidden sends only a generic activity`() {
        val settings = DiscordPresenceSettings(showProjectName = false, showFileName = false, showLanguage = false)
        val activity = PresenceActivityBuilder.build(kotlinSnapshot, settings, 10L)!!
        assertEquals("Editando código", activity.details)
        assertNull(activity.state)
    }

    @Test
    fun `disabled integration builds nothing`() {
        assertNull(PresenceActivityBuilder.build(kotlinSnapshot, DiscordPresenceSettings(enabled = false), 10L))
    }

    @Test
    fun `file names are reduced to the base name and never expose paths`() {
        val s = DiscordPresenceSettings(showFileName = true)
        fun details(raw: String) = PresenceActivityBuilder.build(kotlinSnapshot.copy(fileName = raw), s, 1L)!!.details
        assertEquals("Editando Main.kt", details("/storage/emulated/0/Documents/secreto/Main.kt"))
        assertEquals("Editando a.lua", details("C:\\Users\\yo\\a.lua"))
        assertEquals("Editando main.kt", details("primary%3AProj%2Fsrc%2Fmain.kt"))
        // Una URI completa no es un nombre de archivo: se descarta y queda el texto genérico.
        assertEquals("Editando código", details("content://com.android.externalstorage.documents/tree/primary%3AProj"))
    }

    @Test
    fun `fields are sanitized and truncated to Discord limits`() {
        val s = DiscordPresenceSettings(showFileName = true, showProjectName = true)
        val activity = PresenceActivityBuilder.build(
            kotlinSnapshot.copy(fileName = "a\u0000b\nc.kt", projectName = "P".repeat(500)),
            s,
            1L
        )!!
        assertEquals("Editando abc.kt", activity.details)
        assertTrue(activity.state!!.length <= PresenceActivityBuilder.MAX_FIELD_LENGTH)
    }

    @Test
    fun `no open file shows a generic line and no language`() {
        val activity = PresenceActivityBuilder.build(
            EditorSnapshot(projectName = "Demo"),
            DiscordPresenceSettings(showProjectName = true, showLanguage = true),
            1L
        )!!
        assertEquals("En CodeX IDE", activity.details)
        assertEquals("Proyecto: Demo", activity.state)
    }

    @Test
    fun `snapshot type has no field able to carry code content or full paths`() {
        val names = EditorSnapshot::class.java.declaredFields.map { it.name }.toSet()
        assertEquals(setOf("projectName", "fileName", "languageName"), names)
    }

    // ------------------------------------------------------------------ gestor (ciclo de vida)

    @Test
    fun `publishes with privacy defaults when app is in foreground`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.manager.setForeground(true)
        runCurrent()

        assertEquals(1, h.backend.attempts.size)
        val sent = h.backend.attempts.single()
        assertEquals("Editando código", sent.details)
        assertEquals("Kotlin", sent.state)
        assertEquals(DiscordPresenceStatus.Connected, h.manager.status.value)
    }

    @Test
    fun `does nothing and never touches the backend while disabled`() = runTest {
        val h = harness(initial = kotlinSnapshot, startSettings = DiscordPresenceSettings(enabled = false))
        h.manager.setForeground(true)
        advanceTimeBy(60_000)

        assertEquals(0, h.backend.initCalls)
        assertTrue(h.backend.attempts.isEmpty())
        assertEquals(DiscordPresenceStatus.Disabled, h.manager.status.value)
    }

    @Test
    fun `missing application id reports not configured without calling the backend`() = runTest {
        val h = harness(appId = null, initial = kotlinSnapshot)
        h.manager.setForeground(true)
        advanceTimeBy(60_000)

        assertEquals(0, h.backend.initCalls)
        assertEquals(DiscordPresenceStatus.NotConfigured, h.manager.status.value)
    }

    @Test
    fun `updates when the active file or project changes`() = runTest {
        val h = harness(initial = kotlinSnapshot, startSettings = DiscordPresenceSettings(showProjectName = true))
        h.manager.setForeground(true)
        runCurrent()
        assertEquals("Proyecto: Demo · Kotlin", h.backend.attempts.last().state)

        h.snapshot.value = EditorSnapshot("Demo", "init.lua", "Lua")
        runCurrent()
        assertEquals(2, h.backend.attempts.size)
        assertEquals("Proyecto: Demo · Lua", h.backend.attempts.last().state)

        h.snapshot.value = EditorSnapshot("Otro", "init.lua", "Lua")
        runCurrent()
        assertEquals(3, h.backend.attempts.size)
        assertEquals("Proyecto: Otro · Lua", h.backend.attempts.last().state)
    }

    @Test
    fun `changes that are invisible in Discord are not resent`() = runTest {
        val h = harness(initial = kotlinSnapshot) // proyecto y archivo ocultos por defecto
        h.manager.setForeground(true)
        runCurrent()

        h.snapshot.value = EditorSnapshot("OtroProyecto", "Otro.kt", "Kotlin")
        runCurrent()
        assertEquals(1, h.backend.attempts.size)
    }

    @Test
    fun `turning off project name republishes without it`() = runTest {
        val h = harness(initial = kotlinSnapshot, startSettings = DiscordPresenceSettings(showProjectName = true))
        h.manager.setForeground(true)
        runCurrent()
        assertTrue(h.backend.attempts.last().state!!.contains("Demo"))

        h.settings.value = h.settings.value.copy(showProjectName = false)
        runCurrent()
        assertFalse("${h.backend.attempts.last().state}".contains("Demo"))
    }

    @Test
    fun `elapsed timer start is stable across editor changes`() = runTest {
        val h = harness(initial = kotlinSnapshot, startSettings = DiscordPresenceSettings(showFileName = true))
        advanceTimeBy(5_000)
        h.manager.setForeground(true)
        runCurrent()
        h.snapshot.value = EditorSnapshot("Demo", "b.kt", "Kotlin")
        advanceTimeBy(30_000)

        val starts = h.backend.attempts.map { it.startTimestampSec }.toSet()
        assertEquals(1, starts.size)
        assertEquals(5L, starts.single())
    }

    @Test
    fun `updates are spaced by the minimum publish interval`() = runTest {
        val h = harness(initial = kotlinSnapshot, minPublishIntervalMs = 5_000L, startSettings = DiscordPresenceSettings(showFileName = true))
        h.manager.setForeground(true)
        runCurrent()
        h.snapshot.value = EditorSnapshot("Demo", "b.kt", "Kotlin")
        runCurrent()
        assertEquals(1, h.backend.attempts.size) // aún esperando

        advanceTimeBy(5_001)
        assertEquals(2, h.backend.attempts.size)
        assertTrue(h.backend.attemptTimes[1] - h.backend.attemptTimes[0] >= 5_000L)
    }

    @Test
    fun `short background keeps presence and timer`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.manager.setForeground(true)
        runCurrent()

        h.manager.setForeground(false)
        advanceTimeBy(500) // menos que el periodo de gracia (1000 ms)
        h.manager.setForeground(true)
        advanceTimeBy(5_000)

        assertEquals(0, h.backend.clearCalls)
        assertEquals(1, h.backend.attempts.size)
        assertEquals(DiscordPresenceStatus.Connected, h.manager.status.value)
    }

    @Test
    fun `long background clears presence and returning republishes with a new timer`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.manager.setForeground(true)
        runCurrent()
        val firstStart = h.backend.attempts.single().startTimestampSec

        h.manager.setForeground(false)
        advanceTimeBy(1_500)
        assertEquals(1, h.backend.clearCalls)
        assertEquals(DiscordPresenceStatus.Paused, h.manager.status.value)

        advanceTimeBy(20_000)
        h.manager.setForeground(true)
        runCurrent()
        assertEquals(2, h.backend.attempts.size)
        assertEquals(2, h.backend.initCalls) // el cliente se vuelve a crear
        assertTrue(h.backend.attempts.last().startTimestampSec > firstStart)
        assertEquals(DiscordPresenceStatus.Connected, h.manager.status.value)
    }

    @Test
    fun `disabling the integration clears the presence`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.manager.setForeground(true)
        runCurrent()

        h.settings.value = h.settings.value.copy(enabled = false)
        runCurrent()
        assertEquals(1, h.backend.clearCalls)
        assertEquals(DiscordPresenceStatus.Disabled, h.manager.status.value)
    }

    @Test
    fun `shutdown releases the backend and stops further publishing`() = runTest {
        val h = harness(initial = kotlinSnapshot, startSettings = DiscordPresenceSettings(showFileName = true))
        h.manager.setForeground(true)
        runCurrent()

        h.manager.shutdown()
        runCurrent()
        assertEquals(1, h.backend.shutdownCalls)
        assertTrue(h.closed())

        h.snapshot.value = EditorSnapshot("Demo", "c.kt", "Kotlin")
        advanceTimeBy(10_000)
        assertEquals(1, h.backend.attempts.size)
    }

    // ------------------------------------------------------------------ errores de conexión

    @Test
    fun `missing sdk is permanent and is not retried`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.backend.initResult = PresenceResult.Failure(FailureKind.SDK_UNAVAILABLE, "sin sdk")
        h.manager.setForeground(true)
        advanceTimeBy(10 * 60_000L)

        assertEquals(1, h.backend.initCalls)
        assertTrue(h.backend.attempts.isEmpty())
        assertEquals(DiscordPresenceStatus.SdkUnavailable, h.manager.status.value)
    }

    @Test
    fun `connection errors retry with growing delays and then recover`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.backend.publishResults += PresenceResult.Failure(FailureKind.CONNECTION_ERROR, "boom")
        h.backend.publishResults += PresenceResult.Failure(FailureKind.DISCONNECTED, "sin sesión")
        h.manager.setForeground(true)
        runCurrent()
        assertEquals(DiscordPresenceStatus.Error("boom"), h.manager.status.value)

        // advanceTimeBy no ejecuta las tareas programadas justo en el límite: runCurrent las procesa.
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(DiscordPresenceStatus.Disconnected("sin sesión"), h.manager.status.value)

        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(DiscordPresenceStatus.Connected, h.manager.status.value)
        assertEquals(3, h.backend.attempts.size)
        assertEquals(3, h.backend.initCalls)
    }

    @Test
    fun `discord not installed is reported and retried`() = runTest {
        val h = harness(initial = kotlinSnapshot, installed = false)
        h.backend.publishResults += PresenceResult.Failure(FailureKind.CONNECTION_ERROR, "sin rpc")
        h.manager.setForeground(true)
        runCurrent()
        assertEquals(DiscordPresenceStatus.DiscordNotInstalled, h.manager.status.value)

        advanceTimeBy(1_001)
        assertEquals(2, h.backend.attempts.size)
    }

    @Test
    fun `native crashes inside the backend never escape`() = runTest {
        val h = harness(initial = kotlinSnapshot)
        h.backend.throwOnPublish = UnsatisfiedLinkError("libcodexdiscord.so")
        h.manager.setForeground(true)
        runCurrent()

        val status = h.manager.status.value
        assertTrue(status is DiscordPresenceStatus.Error)
        // Y la app sigue viva: un cambio posterior se procesa sin lanzar excepciones.
        h.backend.throwOnPublish = null
        advanceUntilIdle()
        assertEquals(DiscordPresenceStatus.Connected, h.manager.status.value)
    }

    @Test
    fun `new editor state replaces a pending retry`() = runTest {
        val h = harness(initial = kotlinSnapshot, startSettings = DiscordPresenceSettings(showFileName = true))
        h.backend.publishResults += PresenceResult.Failure(FailureKind.DISCONNECTED, "caído")
        h.manager.setForeground(true)
        runCurrent()
        h.snapshot.value = EditorSnapshot("Demo", "nuevo.kt", "Kotlin")
        runCurrent()

        assertEquals("Editando nuevo.kt", h.backend.attempts.last().details)
        assertNotEquals(DiscordPresenceStatus.Disabled, h.manager.status.value)
    }

    // ------------------------------------------------------------------ backend nativo (con puente falso)

    @Test
    fun `native backend reports missing sdk when the library is not loaded`() = runTest {
        val bridge = FakeBridge().apply { available = false }
        val r = NativePresenceBackend(bridge).initialize(1L)
        assertEquals(FailureKind.SDK_UNAVAILABLE, (r as PresenceResult.Failure).kind)
    }

    @Test
    fun `native backend maps sdk callbacks to results and never fakes success`() = runTest {
        val bridge = FakeBridge()
        val backend = NativePresenceBackend(bridge, resultTimeoutMs = 500, pollIntervalMs = 100)
        val activity = PresenceActivity("Editando código", "Lua", 100L)

        // Publicar sin inicializar no puede tener éxito
        assertEquals(FailureKind.DISCONNECTED, (backend.publish(activity) as PresenceResult.Failure).kind)

        assertEquals(PresenceResult.Success, backend.initialize(1L))

        bridge.eventsAfterUpdate = listOf("ok")
        assertEquals(PresenceResult.Success, backend.publish(activity))

        bridge.eventsAfterUpdate = listOf("err:Discord is not running")
        val err = backend.publish(activity) as PresenceResult.Failure
        assertEquals(FailureKind.CONNECTION_ERROR, err.kind)
        assertTrue(err.message.contains("not running"))

        bridge.eventsAfterUpdate = emptyList() // Discord no contesta
        assertEquals(FailureKind.DISCONNECTED, (backend.publish(activity) as PresenceResult.Failure).kind)
    }

    @Test
    fun `native backend converts bridge exceptions and clear forces re-initialization`() = runTest {
        val bridge = FakeBridge()
        val backend = NativePresenceBackend(bridge, resultTimeoutMs = 200, pollIntervalMs = 100)
        backend.initialize(1L)

        bridge.throwOnUpdate = IllegalStateException("jni")
        assertEquals(FailureKind.UNKNOWN, (backend.publish(PresenceActivity("ab", null, 1L)) as PresenceResult.Failure).kind)

        bridge.throwOnUpdate = null
        backend.clear()
        assertEquals(1, bridge.disposeCalls)
        assertEquals(FailureKind.DISCONNECTED, (backend.publish(PresenceActivity("ab", null, 1L)) as PresenceResult.Failure).kind)
    }
}
