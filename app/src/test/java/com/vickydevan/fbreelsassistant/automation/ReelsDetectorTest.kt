package com.vickydevan.fbreelsassistant.automation

import android.view.accessibility.AccessibilityNodeInfo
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
class ReelsDetectorTest {

    @Test
    fun `facebook feed is not detected as reels`() {
        val feed = ReelsTestTrees.feedTree()
        assertFalse(ReelsDetector.isFacebookReels(feed))
    }

    @Test
    fun `feed with a reels label on a post and horizontal actions is still rejected`() {
        val feed = ReelsTestTrees.feedTree(withReelDescriptionOnPost = true)
        assertFalse(ReelsDetector.isFacebookReels(feed))
    }

    @Test
    fun `post with a reels label and horizontal actions is rejected even without bottom nav`() {
        val feed = ReelsTestTrees.feedTree(
            withFeedNav = false,
            withReelDescriptionOnPost = true,
        )
        assertFalse(ReelsDetector.isFacebookReels(feed))
    }

    @Test
    fun `reels viewer with a vertical rail is detected even if bottom nav remains visible`() {
        val reels = ReelsTestTrees.reelsTree(
            extraChildren = listOf(
                ReelsTestTrees.node(
                    text = "Home",
                    bounds = android.graphics.Rect(20, 1760, 180, 1900),
                    clickable = true,
                ),
                ReelsTestTrees.node(
                    text = "Friends",
                    bounds = android.graphics.Rect(240, 1760, 400, 1900),
                    clickable = true,
                ),
            ),
        )
        assertTrue(ReelsDetector.isFacebookReels(reels))
    }

    @Test
    fun `feed composer hint rejects the screen`() {
        val feed = ReelsTestTrees.feedTree(withFeedNav = false, withComposerHint = true)
        assertFalse(ReelsDetector.isFacebookReels(feed))
    }

    @Test
    fun `regular post without feed nav but horizontal actions is not reels`() {
        val post = ReelsTestTrees.screenWithSinglePost()
        assertFalse(ReelsDetector.isFacebookReels(post))
    }

    @Test
    fun `reels viewer is detected`() {
        val reels = ReelsTestTrees.reelsTree()
        assertTrue(ReelsDetector.isFacebookReels(reels))
    }

    @Test
    fun `reels viewer is detected without a scrollable accessibility node`() {
        val reels = ReelsTestTrees.reelsTree(withScrollable = false)
        assertTrue(ReelsDetector.isFacebookReels(reels))
    }

    @Test
    fun `reels viewer is detected from the right action rail when header and ids are missing`() {
        val reels = ReelsTestTrees.reelsTree(
            withExplicitReelLabel = false,
            withScrollable = false,
        )
        // Remove the reel id from the caption by rebuilding with a plain caption node.
        val withoutIds = ReelsTestTrees.reelsTreeWithoutReelIds()
        assertTrue(ReelsDetector.isFacebookReels(reels))
        assertTrue(ReelsDetector.isFacebookReels(withoutIds))
    }

    @Test
    fun `reels viewer needs both like and comment controls`() {
        assertFalse(
            ReelsDetector.isFacebookReels(
                ReelsTestTrees.reelsTree(withLike = false)
            )
        )
        assertFalse(
            ReelsDetector.isFacebookReels(
                ReelsTestTrees.reelsTree(withComment = false)
            )
        )
    }

    @Test
    fun `other packages are never treated as facebook reels`() {
        assertFalse(ReelsDetector.isFacebookReels(null))
        val wrongPackage = ReelsTestTrees.reelsTreeWithoutReelIds(
            packageName = "com.example.other",
        )
        assertFalse(ReelsDetector.isFacebookReels(wrongPackage))
    }

    @Test
    fun `user text mentioning reels at the bottom is not a header signal`() {
        val tree = ReelsTestTrees.feedTree(
            postText = "Reels",
            withFeedNav = false,
            withHorizontalLikeComment = true,
        )
        assertFalse(ReelsDetector.isFacebookReels(tree))
    }

    @Test
    fun `invisible controls do not prove a reels viewer`() {
        val reels = ReelsTestTrees.reelsTreeWithoutReelIds()
        val children = mutableListOf<AccessibilityNodeInfo>()
        // Build a screen with only invisible like/comment nodes plus a reels header.
        children += ReelsTestTrees.node(text = "Reels", bounds = android.graphics.Rect(40, 40, 240, 120))
        children += ReelsTestTrees.node(
            description = "Like",
            bounds = android.graphics.Rect(960, 800, 1040, 880),
            clickable = true,
            visible = false,
        )
        children += ReelsTestTrees.node(
            description = "Comment",
            bounds = android.graphics.Rect(960, 940, 1020, 1020),
            clickable = true,
            visible = false,
        )
        val invisibleOnly = ReelsTestTrees.node(
            bounds = android.graphics.Rect(0, 0, ReelsTestTrees.SCREEN_WIDTH, ReelsTestTrees.SCREEN_HEIGHT),
            children = children,
        )
        assertFalse(ReelsDetector.isFacebookReels(invisibleOnly))
        assertTrue(ReelsDetector.isFacebookReels(reels))
    }
}
