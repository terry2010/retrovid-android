package com.terry2010.retrovid

import android.app.Application
import android.app.Service
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Stream lifecycle guarantees (v1.0.0.18):
 * - UI/notification start uses foreground-service start intent;
 * - stop uses stopService on the concrete service;
 * - service is never sticky and stops on null intent / task removal;
 * - stopping clears server status and the persisted lan_server flag.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = RetroVidApp::class, sdk = [34])
class StreamLifecycleTest {
    private lateinit var app: RetroVidApp
    private lateinit var container: AppContainer

    @Before
    fun setUp() {
        runBlocking {
            app = ApplicationProvider.getApplicationContext()
            container = app.container
            withTimeout(15_000) { container.ready.first { it } }
        }
    }

    @After
    fun tearDown() {
        try {
            container.stopServerInternal()
        } catch (_: Exception) {
        }
        container.scope.cancel()
        container.ioScope.cancel()
    }

    @Test
    fun companionStartTargetsForegroundServiceAndStopTargetsService() {
        val shadow = shadowOf(app as Application)
        StreamServerService.start(app)
        val started = shadow.nextStartedService
        assertNotNull("start should issue a service intent", started)
        assertEquals(StreamServerService.ACTION_START, started.action)
        assertEquals(StreamServerService::class.java.name, started.component?.className)

        StreamServerService.stop(app)
        val stopped = shadow.nextStoppedService
        assertNotNull("stop should call stopService", stopped)
        assertEquals(StreamServerService::class.java.name, stopped.component?.className)
    }

    @Test
    fun serviceIsNeverStickyAndStopsOnNullIntent() {
        val controller = Robolectric.buildService(StreamServerService::class.java).create()
        val service = controller.get()
        val copy = Intent(app, StreamServerService::class.java).setAction(StreamServerService.ACTION_COPY_ADDRESS)
        assertEquals(Service.START_NOT_STICKY, service.onStartCommand(copy, 0, 1))

        val nullIntent = service.onStartCommand(null, 0, 2)
        assertEquals(Service.START_NOT_STICKY, nullIntent)
        assertTrue("null (sticky-restart) intent must stop the service", shadowOf(service).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun taskRemovalStopsServerAndClearsPersistedFlag() =
        runBlocking {
            container.settingsRepo.update { it.copy(lanServer = true) }
            val controller = Robolectric.buildService(StreamServerService::class.java).create()
            val service = controller.get()
            val copy = Intent(app, StreamServerService::class.java).setAction(StreamServerService.ACTION_COPY_ADDRESS)
            assertEquals(Service.START_NOT_STICKY, service.onStartCommand(copy, 0, 1))

            service.onTaskRemoved(null)
            assertTrue(shadowOf(service).isStoppedBySelf)
            withTimeout(5_000) {
                while (container.settingsRepo.state.value.lanServer) delay(10)
            }
            assertFalse(container.settingsRepo.state.value.lanServer)
            assertFalse(container.serverStatus.value.running)
            controller.destroy()
            Unit
        }

    @Test
    fun stopServerInternalClearsLanServerFlagAndStatus() =
        runBlocking {
            container.settingsRepo.update { it.copy(lanServer = true) }
            assertTrue(container.settingsRepo.state.value.lanServer)
            container.stopServerInternal()
            withTimeout(5_000) {
                while (container.settingsRepo.state.value.lanServer) delay(10)
            }
            assertFalse(container.settingsRepo.state.value.lanServer)
            assertFalse(container.serverStatus.value.running)
            Unit
        }
}
