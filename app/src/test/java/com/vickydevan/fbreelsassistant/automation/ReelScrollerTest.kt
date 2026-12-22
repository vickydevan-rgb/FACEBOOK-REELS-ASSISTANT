package com.vickydevan.fbreelsassistant.automation

import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ReelScrollerTest {

    private var currentRoot: AccessibilityNodeInfo? = null
    private var nodeActions = 0
    private var gestures = 0

    @Before
    fun setUp() {
        AutomationController.resetForTesting()
        currentRoot = null
        nodeActions = 0
        gestures = 0
    }

    @After
    fun tearDown() {
        AutomationController.resetForTesting()
    }

    private fun start(): Long {
        AutomationController.start()
        return AutomationController.currentGeneration
    }

    private fun scroller(
        settleTimeoutMs: Long = 40,
        pollIntervalMs: Long = 10,
    ) = ReelScroller(
        rootProvider = { currentRoot },
        swipeDispatcher = {
            gestures++
            true
        },
        settleTimeoutMs = settleTimeoutMs,
        pollIntervalMs = pollIntervalMs,
    )

    @Test
    fun `scrollable node is used when available and a changed reel is verified`() = runBlocking {
        val before = ReelsTestTrees.reelsTree(caption = "Video pantai indah")
        val after = ReelsTestTrees.reelsTree(caption = "Resep nasi goreng")
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                nodeActions++
                currentRoot = after
                true
            } else {
                false
            }
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            scrollableNode = scrollable,
        )
        val generation = start()

        val outcome = scroller().scrollForward(generation)

        assertEquals(ScrollOutcome.SUCCESS, outcome)
        assertEquals(1, nodeActions)
        assertEquals(0, gestures)
    }

    @Test
    fun `gesture fallback runs when no scrollable node is available`() = runBlocking {
        val before = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            withScrollable = false,
        )
        val after = ReelsTestTrees.reelsTree(
            caption = "Resep nasi goreng",
            withScrollable = false,
        )
        currentRoot = before
        val generation = start()
        val activeScroller = ReelScroller(
            rootProvider = { currentRoot },
            swipeDispatcher = {
                gestures++
                currentRoot = after
                true
            },
            settleTimeoutMs = 40,
            pollIntervalMs = 10,
        )

        val outcome = activeScroller.scrollForward(generation)

        assertEquals(ScrollOutcome.SUCCESS, outcome)
        assertEquals(0, nodeActions)
        assertEquals(1, gestures)
    }

    @Test
    fun `gesture fallback runs when ACTION_SCROLL_FORWARD fails`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                nodeActions++
                false
            } else {
                false
            }
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            scrollableNode = scrollable,
        )
        val generation = start()
        val activeScroller = ReelScroller(
            rootProvider = { currentRoot },
            swipeDispatcher = {
                gestures++
                currentRoot = ReelsTestTrees.reelsTree(caption = "Resep nasi goreng")
                true
            },
            settleTimeoutMs = 40,
            pollIntervalMs = 10,
        )

        val outcome = activeScroller.scrollForward(generation)

        assertEquals(ScrollOutcome.SUCCESS, outcome)
        assertEquals(1, nodeActions)
        assertEquals(1, gestures)
    }

    @Test
    fun `node scroll returning true without moving the reel is not treated as success`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                nodeActions++
                true
            } else {
                false
            }
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            scrollableNode = scrollable,
        )
        val generation = start()
        val activeScroller = ReelScroller(
            rootProvider = { currentRoot },
            swipeDispatcher = {
                gestures++
                currentRoot = ReelsTestTrees.reelsTree(caption = "Resep nasi goreng")
                true
            },
            settleTimeoutMs = 40,
            pollIntervalMs = 10,
        )

        val outcome = activeScroller.scrollForward(generation)

        assertEquals(ScrollOutcome.SUCCESS, outcome)
        assertEquals(1, nodeActions)
        assertEquals(1, gestures)
    }

    @Test
    fun `reel that does not move after the gesture fails without repeated gestures`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                nodeActions++
                true
            } else {
                false
            }
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            scrollableNode = scrollable,
        )
        val generation = start()
        val activeScroller = ReelScroller(
            rootProvider = { currentRoot },
            swipeDispatcher = {
                gestures++
                true // dispatch accepted, but the UI never changed
            },
            settleTimeoutMs = 40,
            pollIntervalMs = 10,
        )

        val outcome = activeScroller.scrollForward(generation)

        assertEquals(ScrollOutcome.FAILED, outcome)
        assertEquals(1, nodeActions)
        assertEquals(1, gestures)
    }

    @Test
    fun `reel is not scrolled while the comment composer is open`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) nodeActions++
            true
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            withCommentsPanel = true,
            scrollableNode = scrollable,
        )
        val generation = start()

        val outcome = scroller().scrollForward(generation)

        assertEquals(ScrollOutcome.COMMENTS_OPEN, outcome)
        assertEquals(0, nodeActions)
        assertEquals(0, gestures)
    }

    @Test
    fun `scroll is cancelled while automation is paused and no gesture is sent`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                nodeActions++
                AutomationController.pause()
                true
            } else {
                false
            }
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            scrollableNode = scrollable,
        )
        val generation = start()
        val activeScroller = ReelScroller(
            rootProvider = { currentRoot },
            swipeDispatcher = {
                gestures++
                currentRoot = ReelsTestTrees.reelsTree(caption = "Resep nasi goreng")
                true
            },
            settleTimeoutMs = 60,
            pollIntervalMs = 10,
        )
        var outcome: ScrollOutcome? = null

        withTimeout(2_000) {
            val job = launch {
                outcome = activeScroller.scrollForward(generation)
            }
            delay(50)
            assertEquals(1, nodeActions)
            assertEquals(0, gestures)
            assertEquals(AutomationStatus.PAUSED, AutomationController.status.value)

            AutomationController.start() // resume
            job.join()
        }

        assertEquals(ScrollOutcome.SUCCESS, outcome)
        assertEquals(1, nodeActions)
        assertEquals(1, gestures)
    }

    @Test
    fun `scroll is cancelled while automation is stopped and no further action runs`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                nodeActions++
                AutomationController.stop()
                true
            } else {
                false
            }
        }
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            scrollableNode = scrollable,
        )
        val generation = start()

        val outcome = scroller(settleTimeoutMs = 100).scrollForward(generation)

        assertEquals(ScrollOutcome.CANCELLED, outcome)
        assertEquals(1, nodeActions)
        assertEquals(0, gestures)
    }

    @Test
    fun `scroll does nothing when automation is paused or stopped before the action`() = runBlocking {
        val scrollable = ReelsTestTrees.scrollableNode()
        ReelsTestTrees.attachScrollListener(scrollable) { action ->
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) nodeActions++
            true
        }
        currentRoot = ReelsTestTrees.reelsTree(scrollableNode = scrollable)

        val generation = start()
        AutomationController.pause()
        assertEquals(ScrollOutcome.CANCELLED, scroller().scrollForward(generation))

        AutomationController.start()
        AutomationController.stop()
        assertEquals(ScrollOutcome.CANCELLED, scroller().scrollForward(generation))
        assertEquals(0, nodeActions)
        assertEquals(0, gestures)
    }

    @Test
    fun `non reels screen is not scrolled`() = runBlocking {
        currentRoot = ReelsTestTrees.feedTree()
        val generation = start()

        val outcome = scroller().scrollForward(generation)

        assertEquals(ScrollOutcome.FAILED, outcome)
        assertEquals(0, nodeActions)
        assertEquals(0, gestures)
    }

    @Test
    fun `failed gesture dispatch is reported as failure`() = runBlocking {
        currentRoot = ReelsTestTrees.reelsTree(
            caption = "Video pantai indah",
            withScrollable = false,
        )
        val generation = start()
        val activeScroller = ReelScroller(
            rootProvider = { currentRoot },
            swipeDispatcher = {
                gestures++
                false
            },
            settleTimeoutMs = 40,
            pollIntervalMs = 10,
        )

        val outcome = activeScroller.scrollForward(generation)

        assertEquals(ScrollOutcome.FAILED, outcome)
        assertEquals(1, gestures)
    }
}
