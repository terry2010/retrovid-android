package com.terry2010.retrovid

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.terry2010.retrovid.UpdateUiState
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class UiRegressionTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun grantNotificationPermissionBeforeLaunch() {
            if (Build.VERSION.SDK_INT >= 33) {
                val inst = InstrumentationRegistry.getInstrumentation()
                try {
                    inst.uiAutomation.grantRuntimePermission(
                        inst.targetContext.packageName,
                        Manifest.permission.POST_NOTIFICATIONS,
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var container: AppContainer
    private var nextOrder = 10L

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<RetroVidApp>()
        container = app.container
        runBlocking {
            withTimeout(15_000) { container.ready.first { it } }
            if (container.serverStatus.value.running) container.stopServerInternal()
            container.jobStore.list().forEach { container.jobStore.delete(it.id) }
            container.settingsRepo.update {
                it.copy(language = "en", defaultPreset = "3ds-sbs", updateAutoCheck = false)
            }
            container.queueController.reload()
        }
        // The real update check launched during bootstrap may resolve to an AlertDialog
        // mid-test; wait briefly and dismiss it once so Compose has a single root.
        val deadline = System.currentTimeMillis() + 5_000
        Thread.sleep(150)
        while (System.currentTimeMillis() < deadline) {
            val st = container.updateController.state.value
            if (st is UpdateUiState.Available) {
                container.updateController.dismiss()
                break
            }
            if (st !is UpdateUiState.Checking) break
            Thread.sleep(50)
        }
        waitForText("RetroVid")
    }

    @After
    fun tearDown() {
        try {
            runBlocking {
                if (container.serverStatus.value.running) container.stopServerInternal()
                container.jobStore.list().forEach { container.jobStore.delete(it.id) }
                container.queueController.reload()
            }
        } catch (_: Exception) {
        }
    }

    private fun waitForText(text: String, timeout: Long = 8_000) {
        rule.waitUntil(timeout) {
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForNoText(text: String, timeout: Long = 8_000) {
        rule.waitUntil(timeout) {
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun insertJob(
        name: String,
        status: JobStatus = JobStatus.QUEUED,
        kind: JobKind = JobKind.LOCAL,
        input3d: String = "auto",
        detected3d: String? = "flat2d",
        output3d: String = "auto",
        errorMessage: String? = null,
        remoteSite: String? = null,
        remotePageUrl: String? = null,
    ): Long {
        val id =
            runBlocking {
                container.jobStore.insert(
                    Job(
                        kind = kind,
                        displayName = name,
                        sourceKey = "ui:${System.nanoTime()}:$name",
                        stagedPath = null,
                        sizeBytes = 1024,
                        remoteSite = remoteSite,
                        remoteVid = if (remoteSite != null) "BVui" else null,
                        remotePageUrl = remotePageUrl,
                        presetId = "3ds-sbs",
                        input3d = input3d,
                        detected3d = detected3d,
                        detectSource = if (detected3d != null) "pixel" else null,
                        output3d = output3d,
                        status = status,
                        errorMessage = errorMessage,
                        orderKey = nextOrder++,
                    ),
                )
            }
        runBlocking { container.queueController.reload() }
        return id
    }

    private fun rowBounds(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    @Test
    fun homeCardsShowLinkedFormatsConvertAndNoLegacyChrome() {
        insertJob("alpha.mp4", detected3d = "sbs_half")
        insertJob(
            "broken.mp4",
            status = JobStatus.FAILED,
            detected3d = "flat2d",
            errorMessage = "Conversion failed: boom",
        )
        waitForText("alpha.mp4")
        waitForText("broken.mp4")

        rule.onNodeWithText("Auto (3D HSBS)").assertExists()
        rule.onNodeWithText("3DS SBS").assertExists()
        rule.onNodeWithText("Auto (2D)").assertExists()
        rule.onNodeWithText("3DS 2D").assertExists()
        rule.onAllNodesWithText("Audio: Auto").fetchSemanticsNodes().let { assertTrue(it.size >= 2) }
        rule.onAllNodesWithText("Subtitles: None").fetchSemanticsNodes().let { assertTrue(it.size >= 2) }
        rule.onAllNodesWithText("Test conversion…").fetchSemanticsNodes().let { assertTrue(it.size >= 2) }
        rule.onNodeWithText("Conversion failed: boom").assertExists()
        rule.onAllNodesWithText("Convert").fetchSemanticsNodes().let { assertTrue("queued/failed cards need Convert", it.size >= 2) }
        rule.onAllNodesWithText("Queued").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onAllNodesWithText("Retry").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onAllNodesWithText("Start all").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onAllNodesWithText("Clear finished").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onAllNodesWithText("Default preset").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onAllNodesWithText("Default output").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        // Preset·size subtitle line was removed: the only dotted node would be that old subtitle.
        rule.onAllNodesWithText(" · ", substring = true).fetchSemanticsNodes().let {
            assertTrue("card preset/size subtitle should be gone", it.isEmpty())
        }

        // Top-right compact default-output selector opens the phone bottom sheet and updates
        // the default for newly added items without mutating existing jobs' linked preset.
        rule.onNode(hasText("Default output") and hasClickAction()).performClick()
        waitForText("3DS (2D)")
        rule.onAllNodes(hasText("3DS (2D)") and hasClickAction()).onFirst().performClick()
        rule.waitUntil(4_000) { container.settingsRepo.state.value.defaultPreset == "3ds-2d" }
        rule.onNodeWithText("Auto (3D HSBS)").assertExists()
        rule.onNodeWithText("3DS SBS").assertExists()
    }

    @Test
    fun swipeRevealRestoresOnBlankTapAndOtherCardTap() {
        insertJob("one.mp4")
        insertJob("two.mp4")
        waitForText("one.mp4")
        waitForText("two.mp4")

        val before = rowBounds("one.mp4")
        rule.onNodeWithText("one.mp4").performTouchInput { swipeLeft() }
        rule.waitUntil(4_000) { rowBounds("one.mp4").left < before.left - 30f }
        val openLeft = rowBounds("one.mp4").left
        assertTrue("card should shift left on swipe", openLeft < before.left - 30f)

        // Tapping blank list area closes the revealed card.
        rule.onRoot().performTouchInput {
            click(Offset(center.x, height * 0.70f))
        }
        rule.waitUntil(4_000) { abs(rowBounds("one.mp4").left - before.left) < 4f }

        // Reopen and tap another card: close first card without navigating to detail.
        rule.onNodeWithText("one.mp4").performTouchInput { swipeLeft() }
        rule.waitUntil(4_000) { rowBounds("one.mp4").left < before.left - 30f }
        rule.onNodeWithText("two.mp4").performClick()
        rule.waitUntil(4_000) { abs(rowBounds("one.mp4").left - before.left) < 4f }
        rule.onAllNodesWithText("Default output").fetchSemanticsNodes().let {
            assertTrue("tapping another card while revealed must only close it", it.isNotEmpty())
        }
        rule.onAllNodesWithText("Original video format").fetchSemanticsNodes().let {
            assertTrue("tap on other card must not navigate to detail", it.isEmpty())
        }
    }

    @Test
    fun longPressRevealsWhileHeldAndRestoresOnRelease() {
        insertJob("hold.mp4")
        waitForText("hold.mp4")
        val before = rowBounds("hold.mp4")

        rule.onNodeWithText("hold.mp4").performTouchInput { down(center) }
        Thread.sleep(700)
        rule.waitUntil(3_000) { rowBounds("hold.mp4").left < before.left - 30f }
        val heldLeft = rowBounds("hold.mp4").left
        assertTrue("long press must slide card left while finger is held", heldLeft < before.left - 30f)

        rule.onNodeWithText("hold.mp4").performTouchInput { up() }
        rule.waitUntil(4_000) { abs(rowBounds("hold.mp4").left - before.left) < 4f }
    }

    @Test
    fun partialSwipeSettlesBackCleanlyAndFullSwipeStillOpens() {
        insertJob("partial.mp4")
        waitForText("partial.mp4")
        val before = rowBounds("partial.mp4")
        val density = rule.activity.resources.displayMetrics.density
        // Halfway drag (30dp, below the 35% open threshold) must spring closed,
        // not stay half-open or oscillate between two offsets.
        rule.onNodeWithText("partial.mp4").performTouchInput {
            down(center)
            moveBy(Offset(-30f * density, 0f))
            up()
        }
        rule.waitUntil(4_000) { abs(rowBounds("partial.mp4").left - before.left) < 4f }
        rule.onNodeWithText("Default output").assertExists()

        // Past-threshold drag still snaps fully open, and blank tap closes it.
        rule.onNodeWithText("partial.mp4").performTouchInput {
            down(center)
            moveBy(Offset(-120f * density, 0f))
            up()
        }
        rule.waitUntil(4_000) { rowBounds("partial.mp4").left < before.left - 30f }
        rule.onRoot().performTouchInput { click(Offset(center.x, height * 0.70f)) }
        rule.waitUntil(4_000) { abs(rowBounds("partial.mp4").left - before.left) < 4f }
    }

    @Test
    fun swipeStartingOnOptionChipStillRevealsCardActions() {
        insertJob("chipswipe.mp4", detected3d = "sbs")
        waitForText("chipswipe.mp4")
        waitForText("Audio: Auto")
        val before = rowBounds("chipswipe.mp4")
        val density = rule.activity.resources.displayMetrics.density
        // Drag past the 35% open threshold while starting directly on a clickable chip.
        rule.onAllNodesWithText("Audio: Auto").onFirst().performTouchInput {
            down(center)
            moveBy(Offset(-120f * density, 0f))
            up()
        }
        rule.waitUntil(4_000) { rowBounds("chipswipe.mp4").left < before.left - 30f }
        rule.onRoot().performTouchInput { click(Offset(center.x, height * 0.70f)) }
        rule.waitUntil(4_000) { abs(rowBounds("chipswipe.mp4").left - before.left) < 4f }
    }

    @Test
    fun sourceLogosDistinguishLocalBilibiliAndYouTube() {
        insertJob("local-logo.mp4", detected3d = "sbs")
        insertJob("bili-logo.mp4", kind = JobKind.REMOTE, detected3d = "sbs", remoteSite = "bilibili")
        insertJob("yt-logo.mp4", kind = JobKind.REMOTE, detected3d = "sbs", remoteSite = "youtube")
        waitForText("local-logo.mp4")
        waitForText("bili-logo.mp4")
        waitForText("yt-logo.mp4")
        assertTrue(
            "Bilibili logo semantics should exist",
            rule.onAllNodes(hasContentDescription("Bilibili"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "YouTube logo semantics should exist",
            rule.onAllNodes(hasContentDescription("YouTube"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun detailSettingsManualInputLinkedOutputAndSourceButtons() {
        insertJob(
            "online.mp4",
            kind = JobKind.REMOTE,
            detected3d = "sbs_half",
            remoteSite = "bilibili",
            remotePageUrl = "https://www.bilibili.com/video/BVui",
        )
        waitForText("online.mp4")
        rule.onNodeWithText("online.mp4").performClick()
        waitForText("Original video format")

        rule.onNodeWithText("Auto-detected: 3D HSBS (pixel analysis)").assertExists()
        rule.onNodeWithText("Effective output: 3DS SBS").assertExists()
        rule.onAllNodesWithText("Output preset").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onNodeWithText("Open Bilibili").assertExists()
        rule.onNodeWithText("Copy URL").assertExists()

        // Output dropdown is linked/deduplicated: only 3DS SBS and 3DS 2D, selected shows effective output.
        rule.onNode(hasText("Output 3D format") and hasClickAction()).performScrollTo().performClick()
        waitForText("3DS 2D")
        rule.onNode(hasText("3DS 2D") and hasClickAction()).performClick()
        waitForText("Effective output: 3DS 2D")
        rule.onNodeWithText("Manual override").assertExists()
        rule.onNodeWithText("2D output keeps the left eye only.").assertExists()
        rule.onNodeWithText("Restore preset default").performScrollTo().performClick()
        waitForText("Effective output: 3DS SBS")
        rule.onNodeWithText("Follows the output preset").assertExists()

        // Manual input override for a wrong auto-detection result.
        rule.onNode(hasText("3D input format") and hasClickAction()).performScrollTo().performClick()
        waitForText("3D HSBS")
        rule.onAllNodes(hasText("3D HSBS") and hasClickAction()).onFirst().performClick()
        waitForText("Manual: 3D HSBS")
        rule.onNodeWithText("Manual: 3D HSBS").assertExists()
    }

    @Test
    fun streamPageCompactLayoutVerticalAddressesAndStructuredInstructions() {
        rule.onNode(hasText("Stream") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        waitForText("Start server")

        rule.onNodeWithText("Start the server to show the QR code and address").assertExists()
        rule.onNodeWithText("How to connect").assertExists()
        rule.onNodeWithText("1. Connect to the same network").assertExists()
        rule.onNodeWithText("2. Scan the QR code or enter the address").assertExists()
        rule.onNodeWithText("Supported handhelds").assertExists()
        rule.onNodeWithText("Nintendo 3DS: camera QR scan or Internet Browser").assertExists()
        rule.onNodeWithText("PS Vita: Browser / NetStream").assertExists()
        rule.onNodeWithText("PSP: Tilefinch browser").assertExists()
        rule.onAllNodesWithText("Tap an address above to switch the QR code").fetchSemanticsNodes().let {
            assertTrue("legacy QR switch hint must be gone", it.isEmpty())
        }
        rule.onAllNodesWithText("Connect your handheld").fetchSemanticsNodes().let {
            assertTrue("legacy mixed instruction heading must be gone", it.isEmpty())
        }

        val started = runBlocking { container.startServerInternal() }
        assertTrue("server should start on emulator test port", started)
        rule.waitUntil(5_000) { container.serverStatus.value.running }
        waitForText("Stop server")
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasContentDescription("QR content:", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("QR address").assertExists()

        val addrMatcher =
            SemanticsMatcher("address chip") { node ->
                val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()
                texts.any { it.contains("IP ·") && it.contains("(") && it.contains(")") }
            }
        val addrNodes = rule.onAllNodes(addrMatcher, useUnmergedTree = true).fetchSemanticsNodes()
        if (addrNodes.size >= 2) {
            val sorted = addrNodes.sortedBy { it.boundsInRoot.top }
            for (i in 1 until sorted.size) {
                assertTrue(
                    "address list must stack vertically, not horizontally",
                    sorted[i].boundsInRoot.top >= sorted[i - 1].boundsInRoot.bottom,
                )
                assertTrue(
                    "address chips should be aligned in one column",
                    abs(sorted[i].boundsInRoot.left - sorted[0].boundsInRoot.left) <= 2f,
                )
            }
        }
        assertTrue(
            "Copy address control should exist while running",
            rule.onAllNodes(hasContentDescription("Copy address")).fetchSemanticsNodes().isNotEmpty(),
        )

        runBlocking { container.stopServerInternal() }
        rule.waitUntil(5_000) { !container.serverStatus.value.running }
        waitForText("Start server")
        assertFalse(container.settingsRepo.state.value.lanServer)
    }

    @Test
    fun homeStreamToggleSameRowAsAddShowsQrAndStopsService() {
        insertJob("stream-src.mp4", detected3d = "sbs")
        waitForText("stream-src.mp4")
        waitForText("Add videos")
        val addBounds = rule.onNodeWithText("Add videos").fetchSemanticsNode().boundsInRoot
        val toggleBounds = rule.onNodeWithTag("home_stream_toggle").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Stream button must sit on the same row as Add videos",
            abs(addBounds.center.y - toggleBounds.center.y) < 12f,
        )
        val pasteButtonBounds = rule.onNodeWithTag("home_paste_button").fetchSemanticsNode().boundsInRoot
        val addButtonBounds = rule.onNodeWithTag("home_add_button").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Paste link button must be narrower than Add videos button",
            pasteButtonBounds.width < addButtonBounds.width,
        )
        val density = rule.activity.resources.displayMetrics.density
        assertTrue(
            "Stream button should be wide (>= 80dp), was ${toggleBounds.width / density}dp",
            toggleBounds.width / density >= 80f,
        )
        assertTrue(
            "Stream help text must be removed",
            rule.onAllNodesWithText("Stream help").fetchSemanticsNodes().isEmpty(),
        )

        rule.onNodeWithTag("home_stream_toggle").performClick()
        rule.waitUntil(8_000) { container.serverStatus.value.running }
        rule.waitUntil(8_000) {
            rule.onAllNodes(hasContentDescription("QR content:", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // QR panel sits above the job list (not as a prepended lazy item hidden
        // above the current scroll anchor), so it is visible immediately.
        waitForText("1. Connect to the same network")
        waitForText("Start hotspot")
        waitForText("2. Scan the QR code or enter the address")
        waitForText("Stop streaming")
        val addrBounds = rule.onNodeWithTag("home_stream_address_cycle").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "address switcher must be a single-line rectangle",
            addrBounds.width > addrBounds.height && addrBounds.height / density <= 34f,
        )
        assertTrue(
            "address button label must stay on one line",
            rule.onAllNodesWithText("IP · ", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        val rootHeight = rule.onRoot().fetchSemanticsNode().boundsInRoot.height
        val qrNode =
            rule.onAllNodes(hasContentDescription("QR content:", substring = true), useUnmergedTree = true)
                .onFirst()
                .fetchSemanticsNode()
        assertTrue(
            "QR must be visible inside the screen",
            qrNode.boundsInRoot.top >= 0f && qrNode.boundsInRoot.bottom <= rootHeight,
        )
        assertTrue(
            "home QR must be enlarged (>= 150dp), was ${qrNode.boundsInRoot.width / density}dp",
            qrNode.boundsInRoot.width / density >= 150f,
        )

        // Calling the same button again stops the streaming service and hides the QR panel.
        rule.onNodeWithTag("home_stream_toggle").performClick()
        rule.waitUntil(8_000) { !container.serverStatus.value.running }
        waitForNoText("Stop streaming")
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasContentDescription("QR content:", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun homeStreamQrCardSticksToTopWhileTopBarAndButtonsScrollAway() {
        repeat(6) { insertJob("sticky-src-$it.mp4", detected3d = "sbs") }
        waitForText("sticky-src-0.mp4")
        waitForText("Default output")
        waitForText("Add videos")
        rule.onNodeWithTag("home_stream_toggle").performClick()
        rule.waitUntil(8_000) { container.serverStatus.value.running }
        waitForText("Stop streaming")
        val rootHeight = rule.onRoot().fetchSemanticsNode().boundsInRoot.height
        val panelBefore = rule.onNodeWithTag("home_stream_panel").fetchSemanticsNode().boundsInRoot

        // Scroll the video list up: top bar dropdown + button row scroll away.
        rule.onNodeWithTag("home_stream_panel").performTouchInput { swipeUp() }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Add videos").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("Default output").fetchSemanticsNodes().isEmpty()
        }
        rule.waitUntil(5_000) {
            val nodes = rule.onAllNodesWithTag("home_stream_panel").fetchSemanticsNodes()
            nodes.isNotEmpty() && nodes.first().boundsInRoot.top < panelBefore.top - 20f
        }
        val panelAfter = rule.onAllNodesWithTag("home_stream_panel").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "QR card must stick at the screen top after scrolling, top=${panelAfter.top}",
            panelAfter.top <= rootHeight * 0.15f,
        )

        // Scrolling further keeps the QR card pinned while cards continue scrolling.
        rule.onAllNodesWithTag("home_stream_panel").onFirst().performTouchInput { swipeUp() }
        Thread.sleep(400)
        val panelAgain = rule.onAllNodesWithTag("home_stream_panel").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "QR card must stay pinned while the list scrolls",
            abs(panelAgain.top - panelAfter.top) <= 6f,
        )
        assertTrue(
            "Top bar must remain scrolled away",
            rule.onAllNodesWithText("Default output").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun cancelledAndFailedCardStatusesClearAfterSwitchingView() {
        insertJob("cancelled.mp4", status = JobStatus.CANCELLED)
        insertJob("failed.mp4", status = JobStatus.FAILED, errorMessage = "Conversion failed: boom")
        waitForText("cancelled.mp4")
        waitForText("Cancelled")
        waitForText("Conversion failed: boom")

        rule.onNode(hasText("Settings") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        waitForText("Language")
        rule.onNode(hasText("Queue") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        waitForText("cancelled.mp4")
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Cancelled").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("Conversion failed: boom").fetchSemanticsNodes().isEmpty()
        }
        rule.onAllNodesWithText("Convert").fetchSemanticsNodes().let {
            assertTrue("cleared cards must expose Convert", it.size >= 2)
        }
    }

    @Test
    fun pasteDialogPrefillsClipboardOnOpenFiltersAndClears() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val url = "https://youtu.be/hjWq65eqlFg?si=-xIgCXvqor2vnNbh"
        val shortUrl = "https://b23.tv/uVWAubx"
        cm.setPrimaryClip(ClipData.newPlainText("clip", "看看这个视频 $url 很好看"))
        waitForText("Paste link")
        rule.onAllNodes(hasText("Paste link") and hasClickAction()).onFirst().performClick()
        waitForText("Cancel")
        // Top button opening the dialog auto-prefills a supported clipboard link.
        rule.waitUntil(4_000) { rule.onAllNodesWithText(url).fetchSemanticsNodes().isNotEmpty() }

        val pasteBounds = rule.onNodeWithText("Paste").fetchSemanticsNode().boundsInRoot
        val cancelBounds = rule.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot
        val addBounds = rule.onNodeWithText("Add").fetchSemanticsNode().boundsInRoot
        assertTrue("Paste must be in the same row as Cancel", abs(pasteBounds.center.y - cancelBounds.center.y) < 24f)
        assertTrue("Cancel must be in the same row as Add", abs(cancelBounds.center.y - addBounds.center.y) < 24f)
        assertTrue("Paste must be left of Cancel", pasteBounds.left < cancelBounds.left)
        assertTrue("Cancel must be left of Add", cancelBounds.left < addBounds.left)

        // One-tap clear button at the trailing edge of the input.
        rule.onNode(hasContentDescription("Clear")).performClick()
        rule.waitUntil(4_000) { rule.onAllNodesWithText(url).fetchSemanticsNodes().isEmpty() }

        // Clipboard without a supported video link must not fill arbitrary text.
        cm.setPrimaryClip(ClipData.newPlainText("clip", "hello world not a link"))
        rule.onNodeWithText("Paste").performClick()
        Thread.sleep(200)
        assertTrue(rule.onAllNodesWithText("hello world not a link").fetchSemanticsNodes().isEmpty())

        // Explicit Paste button still accepts Bilibili short links.
        cm.setPrimaryClip(ClipData.newPlainText("clip", shortUrl))
        rule.onNodeWithText("Paste").performClick()
        rule.waitUntil(4_000) { rule.onAllNodesWithText(shortUrl).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Cancel").performClick()
        waitForNoText("Cancel")

        // Reopening via the top button prefills the supported clipboard link again.
        rule.onAllNodes(hasText("Paste link") and hasClickAction()).onFirst().performClick()
        waitForText("Paste")
        rule.waitUntil(4_000) { rule.onAllNodesWithText(shortUrl).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Cancel").performClick()
        waitForNoText("Cancel")

        // Plain clipboard text leaves the reopened input empty.
        cm.setPrimaryClip(ClipData.newPlainText("clip", "no link in clipboard"))
        rule.onAllNodes(hasText("Paste link") and hasClickAction()).onFirst().performClick()
        waitForText("Paste")
        Thread.sleep(200)
        assertTrue(rule.onAllNodesWithText(shortUrl).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("no link in clipboard").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Cancel").performClick()
    }

    @Test
    fun sharedVideoLinkOpensPasteDialogPrefilled() {
        waitForText("Paste link")
        val shared = "【苹果的折叠屏】 https://b23.tv/uVWAubx"
        rule.runOnUiThread { container.handleSharedText(shared) }
        waitForText("Paste")
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("https://b23.tv/uVWAubx").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Cancel").performClick()
        waitForNoText("Cancel")
    }

    @Test
    fun cardFormatPickersAudioSubtitleAndTestConversionButton() {
        val id = insertJob("pick.mp4", detected3d = "sbs", input3d = "auto", output3d = "auto")
        insertJob(
            "remote.mp4",
            kind = JobKind.REMOTE,
            detected3d = "sbs",
            remoteSite = "bilibili",
            remotePageUrl = "https://example.com/no-video",
        )
        waitForText("pick.mp4")
        waitForText("Auto (3D SBS)")
        // Card layout regression: source -> target stay on one row; audio/subtitle on next row.
        val inBounds = rule.onAllNodesWithText("Auto (3D SBS)").onFirst().fetchSemanticsNode().boundsInRoot
        val arrowBounds = rule.onAllNodes(hasContentDescription("to")).onFirst().fetchSemanticsNode().boundsInRoot
        val outBounds = rule.onAllNodesWithText("3DS SBS").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("source/target chips must share one row", abs(inBounds.center.y - outBounds.center.y) < 8f)
        assertTrue("source/target chips must not overlap", inBounds.right <= outBounds.left + 1f)
        assertTrue("arrow must sit between chips", arrowBounds.left >= inBounds.right - 1f && arrowBounds.right <= outBounds.left + 1f)
        val audioBounds = rule.onAllNodesWithText("Audio: Auto").onFirst().fetchSemanticsNode().boundsInRoot
        val subBounds = rule.onAllNodesWithText("Subtitles: None").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("audio/subtitle chips must share one row", abs(audioBounds.center.y - subBounds.center.y) < 8f)
        assertTrue("audio/subtitle row must sit below format row", audioBounds.top >= maxOf(inBounds.bottom, outBounds.bottom) - 1f)
        val density = rule.activity.resources.displayMetrics.density
        assertTrue(
            "option chips must be compact (<= 28dp tall), was ${audioBounds.height / density}dp",
            audioBounds.height / density <= 28f,
        )

        // Input format picker
        rule.onAllNodesWithText("Auto (3D SBS)").onFirst().performClick()
        waitForText("3D input format")
        rule.onNode(hasText("3D HSBS") and hasClickAction()).performClick()
        rule.waitUntil(4_000) { runBlocking { container.jobStore.get(id)?.input3d } == "sbs_half" }
        rule.onAllNodesWithText("3D HSBS").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }

        // Output format picker
        rule.onAllNodesWithText("3DS SBS").onFirst().performClick()
        waitForText("Output 3D format")
        rule.onNode(hasText("3DS 2D") and hasClickAction()).performClick()
        rule.waitUntil(4_000) { runBlocking { container.jobStore.get(id)?.output3d } == "mono2d" }
        rule.onAllNodesWithText("3DS 2D").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }

        // Audio & subtitles options on the card
        rule.onAllNodesWithText("Audio: Auto").onFirst().performClick()
        waitForText("Audio track")
        rule.onNode(hasText("Default (first track)") and hasClickAction()).performClick()
        rule.onAllNodesWithText("Subtitles: None").onFirst().performClick()
        waitForText("Subtitle source")
        rule.onNode(hasText("Subtitles: none") and hasClickAction()).performClick()

        // Bottom-right Test conversion button opens the test-conversion screen.
        rule.onAllNodesWithText("Test conversion…").onLast().performClick()
        waitForText("Start test conversion")
        rule.onNode(hasContentDescription("Back")).performClick()
        waitForText("remote.mp4")
    }
}
