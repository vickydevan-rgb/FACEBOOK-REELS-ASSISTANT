package com.vickydevan.fbreelsassistant.automation

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ReelsDetectorDiagnosticsTest {

    @Test
    fun `missing active window is reported`() {
        val detection = ReelsDetector.diagnose(null)

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.NO_ACTIVE_WINDOW, detection.reason)
    }

    @Test
    fun `non facebook package is rejected before any node heuristic`() {
        val detection = ReelsDetector.diagnose(
            ReelsTestTrees.reelsTreeWithoutReelIds(packageName = "com.example.other")
        )

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.NOT_FACEBOOK_WINDOW, detection.reason)
    }

    @Test
    fun `facebook window without like and comment controls is reported`() {
        val plain = ReelsTestTrees.node(
            bounds = Rect(0, 0, ReelsTestTrees.SCREEN_WIDTH, ReelsTestTrees.SCREEN_HEIGHT),
            children = listOf(ReelsTestTrees.node(text = "Facebook", bounds = Rect(0, 0, 200, 100))),
        )

        val detection = ReelsDetector.diagnose(plain)

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.MISSING_LIKE_AND_COMMENT, detection.reason)
    }

    @Test
    fun `missing like or missing comment is distinguished`() {
        assertEquals(
            ReelsDetectionReason.MISSING_LIKE,
            ReelsDetector.diagnose(ReelsTestTrees.reelsTree(withLike = false)).reason,
        )
        assertEquals(
            ReelsDetectionReason.MISSING_COMMENT,
            ReelsDetector.diagnose(ReelsTestTrees.reelsTree(withComment = false)).reason,
        )
    }

    @Test
    fun `feed composer rejects the screen with its own reason`() {
        val detection = ReelsDetector.diagnose(
            ReelsTestTrees.feedTree(withFeedNav = false, withComposerHint = true)
        )

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.FEED_COMPOSER_VISIBLE, detection.reason)
    }

    @Test
    fun `bottom feed navigation rejects a horizontal action row`() {
        val detection = ReelsDetector.diagnose(ReelsTestTrees.feedTree())

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.FEED_NAVIGATION_VISIBLE, detection.reason)
    }

    @Test
    fun `horizontal like and comment without navigation is reported as a feed row`() {
        val detection = ReelsDetector.diagnose(ReelsTestTrees.screenWithSinglePost())

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.HORIZONTAL_ACTION_ROW, detection.reason)
    }

    @Test
    fun `vertical right rail is the strongest accepted reason`() {
        val detection = ReelsDetector.diagnose(ReelsTestTrees.reelsTree())

        assertTrue(detection.isReels)
        assertEquals(ReelsDetectionReason.VERTICAL_ACTION_RAIL, detection.reason)
    }

    @Test
    fun `reel label without a rail is accepted`() {
        val tree = ReelsTestTrees.node(
            bounds = Rect(0, 0, ReelsTestTrees.SCREEN_WIDTH, ReelsTestTrees.SCREEN_HEIGHT),
            children = listOf(
                ReelsTestTrees.node(text = "Reels", bounds = Rect(40, 40, 240, 120)),
                ReelsTestTrees.likeButton(x = 100),
                ReelsTestTrees.commentButton(x = 100),
            ),
        )

        val detection = ReelsDetector.diagnose(tree)

        assertTrue(detection.isReels)
        assertEquals(ReelsDetectionReason.REEL_SIGNAL_PRESENT, detection.reason)
    }

    @Test
    fun `no reel label and no rail reports a missing signal`() {
        val tree = ReelsTestTrees.node(
            bounds = Rect(0, 0, ReelsTestTrees.SCREEN_WIDTH, ReelsTestTrees.SCREEN_HEIGHT),
            children = listOf(
                ReelsTestTrees.likeButton(x = 100),
                ReelsTestTrees.commentButton(x = 100),
            ),
        )

        val detection = ReelsDetector.diagnose(tree)

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.REEL_SIGNAL_MISSING, detection.reason)
    }

    @Test
    fun `clickable text labels are accepted when facebook omits content descriptions`() {
        val tree = ReelsTestTrees.node(
            bounds = Rect(0, 0, ReelsTestTrees.SCREEN_WIDTH, ReelsTestTrees.SCREEN_HEIGHT),
            children = listOf(
                ReelsTestTrees.node(
                    text = "Like",
                    bounds = Rect(960, 800, 1040, 880),
                    clickable = true,
                ),
                ReelsTestTrees.node(
                    text = "Comment",
                    bounds = Rect(960, 940, 1020, 1020),
                    clickable = true,
                ),
            ),
        )

        val detection = ReelsDetector.diagnose(tree)

        assertTrue(detection.isReels)
        assertEquals(ReelsDetectionReason.VERTICAL_ACTION_RAIL, detection.reason)
    }

    @Test
    fun `detection diagnostic constants are present`() {
        val diagnostics = listOf(
            ReelsDetectionReason.FACEBOOK_PACKAGE_MATCH,
            ReelsDetectionReason.FACEBOOK_WINDOW_DETECTED,
            ReelsDetectionReason.REELS_HEADER_DETECTED,
            ReelsDetectionReason.ACTION_RAIL_DETECTED,
            ReelsDetectionReason.REELS_CONFIRMED,
            ReelsDetectionReason.REELS_REJECTED_REASON,
        )
        assertEquals(6, diagnostics.size)
        diagnostics.forEach {
            assertFalse(it.label.isBlank())
        }
    }

    @Test
    fun `non clickable caption text is not mistaken for an action button`() {
        val tree = ReelsTestTrees.node(
            bounds = Rect(0, 0, ReelsTestTrees.SCREEN_WIDTH, ReelsTestTrees.SCREEN_HEIGHT),
            children = listOf(
                ReelsTestTrees.node(text = "Like", bounds = Rect(40, 800, 300, 880)),
                ReelsTestTrees.node(text = "Comment", bounds = Rect(40, 940, 300, 1020)),
            ),
        )

        val detection = ReelsDetector.diagnose(tree)

        assertFalse(detection.isReels)
        assertEquals(ReelsDetectionReason.MISSING_LIKE_AND_COMMENT, detection.reason)
    }
}
