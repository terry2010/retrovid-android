package com.terry2010.retrovid.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.data.db.AppDatabase
import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.presets.PresetRegistry
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.model.CustomSubtitleStyle
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.PresetLoadResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class DataLayerTest {
    private fun tempDir(): File = Files.createTempDirectory("data-test").toFile()

    @Test
    fun roomJobCrudMappingAndResetRunning() =
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val db = AppDatabase.inMemory(ctx)
            val store = RoomJobStore(db.jobDao())
            val job =
                Job(
                    kind = JobKind.REMOTE,
                    displayName = "Title",
                    sourceKey = "bilibili:BV1",
                    remoteSite = "bilibili",
                    remoteVid = "BV1",
                    remotePageUrl = "https://www.bilibili.com/video/BV1",
                    remoteUploader = "UP",
                    remoteDurationSecs = 123,
                    presetId = "psp",
                    subtitleSource = "external:/tmp/a.srt",
                    subtitleMode = "mux",
                    subtitleStyleJson = "{\"fontSize\":30}",
                    audioTrackIndex = 1,
                    input3d = "sbs_half",
                    output3d = "mono2d",
                    status = JobStatus.RUNNING,
                    interrupted = false,
                    progress = 0.5f,
                    detected3d = "sbs",
                    detectSource = "pixel",
                    remoteRvJson = "{}",
                    seekSecs = 12.5,
                    durationSecs = 10.0,
                    orderKey = 77,
                    demo = true,
                )
            val id = store.insert(job)
            assertTrue(id > 0)
            val fetched = store.get(id)!!
            assertEquals(JobKind.REMOTE, fetched.kind)
            assertEquals("Title", fetched.displayName)
            assertEquals("bilibili:BV1", fetched.sourceKey)
            assertEquals(123L, fetched.remoteDurationSecs)
            assertEquals(1, fetched.audioTrackIndex)
            assertEquals("sbs_half", fetched.input3d)
            assertEquals("mono2d", fetched.output3d)
            assertEquals(JobStatus.RUNNING, fetched.status)
            assertEquals("sbs", fetched.detected3d)
            assertEquals("pixel", fetched.detectSource)
            assertEquals(12.5, fetched.seekSecs!!, 0.001)
            assertEquals(10.0, fetched.durationSecs!!, 0.001)
            assertTrue(fetched.demo)
            assertEquals(job.copy(id = id).displayName, fetched.copy(createdAt = 0, finishedAt = null).displayName)
            assertEquals(77L, store.maxOrderKey())
            val remote = store.findBySourceKey("bilibili:BV1")!!
            assertEquals(id, remote.id)
            assertNull(store.findBySourceKey("nope"))
            store.update(fetched.copy(displayName = "Changed", status = JobStatus.DONE, progress = 1f))
            assertEquals("Changed", store.get(id)!!.displayName)
            store.updateStatus(id, JobStatus.QUEUED, null)
            assertEquals(JobStatus.QUEUED, store.get(id)!!.status)
            // reset running
            store.updateStatus(id, JobStatus.RUNNING, null)
            val id2 = store.insert(job.copy(sourceKey = "bilibili:BV2", status = JobStatus.QUEUED, orderKey = 78, remoteVid = "BV2"))
            store.resetRunningToQueued()
            assertEquals(JobStatus.QUEUED, store.get(id)!!.status)
            assertTrue(store.get(id)!!.interrupted)
            assertFalse(store.get(id2)!!.interrupted)
            assertEquals(listOf(id, id2), store.list().map { it.id })
            store.delete(id)
            assertNull(store.get(id))
            db.close()
        }

    @Test
    fun settingsRepositoryDefaultsPersistenceAndRoundtrip() =
        runBlocking {
            val dir = tempDir()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val repo = SettingsRepository.forFile(File(dir, "settings.preferences_pb"), scope)
                val def = repo.load()
                assertEquals("auto", def.language)
                assertEquals("system", def.theme)
                assertEquals("3ds-sbs", def.defaultPreset)
                assertEquals(8741, def.lanPort)
                assertFalse(def.lanServer)
                assertEquals("auto", def.proxyYoutube)
                assertEquals("direct", def.proxyBilibili)
                assertTrue(def.quickTermsYoutube.isEmpty())
                assertEquals(8L * 1024 * 1024 * 1024, def.streamCacheCapBytes)
                val iid = repo.ensureInstallId()
                assertTrue(iid.isNotEmpty())
                assertEquals(iid, repo.ensureInstallId())
                repo.update {
                    it.copy(
                        language = "ja",
                        theme = "dark",
                        defaultPreset = "psp",
                        lanPort = 9999,
                        lanServer = true,
                        proxyYoutube = "http://127.0.0.1:7890",
                        proxyBilibili = "direct",
                        quickTermsYoutube = listOf("a", "b"),
                        quickTermsBilibili = listOf("c"),
                        customSubtitleStyles = listOf(CustomSubtitleStyle("Warm", "&H0000FFFF", "&H00101010")),
                        updateLastAttemptDay = "2026-12-26",
                        updateSkipVersion = "2.0.0",
                        diagnosticsEnabled = true,
                    )
                }
                scope.cancel()
                val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val repo2 = SettingsRepository.forFile(File(dir, "settings.preferences_pb"), scope2)
                val loaded = repo2.load()
                assertEquals("ja", loaded.language)
                assertEquals("dark", loaded.theme)
                assertEquals("psp", loaded.defaultPreset)
                assertEquals(9999, loaded.lanPort)
                assertTrue(loaded.lanServer)
                assertEquals("http://127.0.0.1:7890", loaded.proxyYoutube)
                assertEquals(listOf("a", "b"), loaded.quickTermsYoutube)
                assertEquals(listOf("c"), loaded.quickTermsBilibili)
                assertEquals(1, loaded.customSubtitleStyles.size)
                assertEquals("Warm", loaded.customSubtitleStyles[0].name)
                assertEquals("2026-12-26", loaded.updateLastAttemptDay)
                assertEquals("2.0.0", loaded.updateSkipVersion)
                assertTrue(loaded.diagnosticsEnabled)
                assertEquals(iid, loaded.installId)
                val reset = repo2.resetInstallId()
                assertFalse(reset == iid)
                assertEquals(reset, repo2.load().installId)
                scope2.cancel()
                val scope3 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val repo3 = SettingsRepository.create(ApplicationProvider.getApplicationContext())
                assertEquals(8741, repo3.load().lanPort)
                scope3.cancel()
            } finally {
                scope.cancel()
                dir.deleteRecursively()
            }
        }

    @Test
    fun installIdDerivedFromDeviceSeedIsStableAcrossUninstallReinstall() =
        runBlocking {
            val dir = tempDir()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val seed = "android-id-test-seed-123"
                val expected = SettingsRepository.deriveInstallId(seed)
                assertTrue(expected.matches(Regex("[0-9a-f-]{36}")))
                val repo1 =
                    SettingsRepository.forFile(
                        File(dir, "settings.preferences_pb"),
                        scope,
                        deviceSeed = seed,
                    )
                assertEquals(expected, repo1.ensureInstallId())
                // Simulate uninstall+reinstall: fresh settings + fresh install_id file,
                // same device seed should derive the exact same id.
                val repo2 =
                    SettingsRepository.forFile(
                        File(dir, "reinstalled.preferences_pb"),
                        scope,
                        deviceSeed = seed,
                    )
                assertEquals(expected, repo2.ensureInstallId())
                assertEquals(expected, repo2.load().installId)
                // Reset cannot break deterministic id stability.
                assertEquals(expected, repo2.resetInstallId())
                // Different device seed must produce a different id.
                val other =
                    SettingsRepository.forFile(
                        File(dir, "other.preferences_pb"),
                        scope,
                        deviceSeed = "android-id-other-device",
                    )
                assertFalse(expected == other.ensureInstallId())
            } finally {
                scope.cancel()
                dir.deleteRecursively()
            }
        }

    @Test
    fun installIdSurvivesSettingsLossViaDedicatedBackupFile() =
        runBlocking {
            val dir = tempDir()
            val settingsFile = File(dir, "settings.preferences_pb")
            val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val iid = SettingsRepository.forFile(settingsFile, scope1).ensureInstallId()
                assertTrue(File(dir, "install_id.txt").isFile)
                // Simulate uninstall + Auto Backup restore of only install_id.txt:
                // a fresh settings DataStore exists, the dedicated file carries the id.
                val restoredFile = File(dir, "settings_restored.preferences_pb")
                val restored = SettingsRepository.forFile(restoredFile, scope2)
                assertEquals(iid, restored.ensureInstallId())
                assertEquals(iid, restored.load().installId)
            } finally {
                scope1.cancel()
                scope2.cancel()
                dir.deleteRecursively()
            }
        }

    @Test
    fun presetRegistryBuiltinsOverrideImportAndValidation() {
        val root = tempDir()
        val userDir = File(root, "presets")
        val reg = PresetRegistry(userDir)
        val assetDir = File("../../app/src/main/assets/presets")
        val builtIns =
            assetDir
                .listFiles { f -> f.name.endsWith(".toml") }!!
                .sortedBy { it.name }
                .map { it.name to it.readText() }
        assertEquals(7, builtIns.size)
        reg.loadBuiltIns(builtIns)
        assertTrue(reg.warnings.isEmpty())
        assertEquals(7, reg.list().size)
        assertEquals("3DS (SBS 3D)", reg.get("3ds-sbs")!!.meta.name)
        assertFalse(reg.isUserPreset("3ds-sbs"))

        val custom =
            """
            [meta]
            id = "custom"
            name = "Custom Preset"
            [video]
            codec = "libx264"
            crf = 22
            fps = 25
            width = 640
            height = 360
            [audio]
            codec = "aac"
            bitrate = "96k"
            [container]
            format = "mp4"
            extension = "mp4"
            [output]
            subdir = "Custom/"
            """.trimIndent()
        val imported = reg.importToml(custom)
        assertTrue(imported is PresetLoadResult.Ok)
        assertEquals(8, reg.list().size)
        assertTrue(reg.isUserPreset("custom"))
        assertTrue(File(userDir, "custom.toml").exists())
        // Override built-in same id
        val override = custom.replace("id = \"custom\"", "id = \"psp\"").replace("640", "500")
        val ov = reg.importToml(override)
        assertTrue(ov is PresetLoadResult.Ok)
        assertEquals(8, reg.list().size)
        assertEquals(500, reg.get("psp")!!.video.width)
        assertTrue(reg.get("psp")!!.isUser)
        // Pathological preset rejected and not written
        val bad = custom.replace("id = \"custom\"", "id = \"evil\"").replace("Custom/", "../evil/")
        assertTrue(reg.importToml(bad) is PresetLoadResult.Err)
        assertFalse(File(userDir, "evil.toml").exists())
        // Delete override restores builtin
        assertTrue(reg.deleteUser("psp"))
        assertFalse(File(userDir, "psp.toml").exists())
        assertEquals("PSP (PlayStation Portable)", reg.get("psp")!!.meta.name)
        assertFalse(reg.get("psp")!!.isUser)
        // Reload user presets from disk
        val reg2 = PresetRegistry(userDir)
        reg2.loadBuiltIns(builtIns)
        reg2.loadUser()
        assertNotNull(reg2.get("custom"))
        assertTrue(reg2.isUserPreset("custom"))
        assertTrue(reg2.rawText("3ds-sbs")!!.contains("filter_complex"))
        assertTrue(reg2.rawText("custom")!!.contains("Custom/"))
        root.deleteRecursively()
    }
}
