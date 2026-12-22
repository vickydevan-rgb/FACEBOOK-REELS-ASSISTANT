package com.vickydevan.fbreelsassistant.automation

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import org.robolectric.Shadows.shadowOf

/**
 * Builds small deterministic accessibility trees for unit tests. Real Android
 * nodes are used so the detector and scroller exercise the same traversal and
 * visibility checks as on a device.
 */
internal object ReelsTestTrees {

    const val PACKAGE = ReelsDetector.FACEBOOK_PACKAGE
    const val SCREEN_WIDTH = 1080
    const val SCREEN_HEIGHT = 1920

    fun node(
        id: String? = null,
        description: String? = null,
        text: String? = null,
        bounds: Rect = Rect(0, 0, 100, 100),
        clickable: Boolean = false,
        scrollable: Boolean = false,
        visible: Boolean = true,
        enabled: Boolean = true,
        editable: Boolean = false,
        className: String = "android.view.View",
        packageName: String = PACKAGE,
        children: List<AccessibilityNodeInfo> = emptyList(),
    ): AccessibilityNodeInfo {
        val node = AccessibilityNodeInfo.obtain()
        node.packageName = packageName
        node.className = className
        node.viewIdResourceName = id
        node.contentDescription = description
        node.text = text
        node.setBoundsInScreen(bounds)
        node.isClickable = clickable
        node.isScrollable = scrollable
        node.isVisibleToUser = visible
        node.isEnabled = enabled
        node.isEditable = editable
        children.forEach { shadowOf(node).addChild(it) }
        return node
    }

    private fun screenRoot(children: List<AccessibilityNodeInfo>): AccessibilityNodeInfo =
        node(
            bounds = Rect(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT),
            children = children,
        )

    fun likeButton(y: Int = 800, x: Int = 960): AccessibilityNodeInfo =
        node(
            description = "Like",
            bounds = Rect(x, y, x + 80, y + 80),
            clickable = true,
        )

    fun commentButton(y: Int = 940, x: Int = 960): AccessibilityNodeInfo =
        node(
            description = "Comment",
            bounds = Rect(x, y, x + 80, y + 80),
            clickable = true,
        )

    fun scrollableNode(
        scrollable: Boolean = true,
        bounds: Rect = Rect(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT),
        className: String = "androidx.viewpager2.widget.ViewPager2",
    ): AccessibilityNodeInfo {
        val node = node(
            id = "com.facebook.katana:id/reels_viewer_pager",
            bounds = bounds,
            scrollable = scrollable,
            className = className,
        )
        if (scrollable) {
            node.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        }
        return node
    }

    fun reelsTree(
        caption: String = "Video pantai indah",
        withScrollable: Boolean = true,
        withExplicitReelLabel: Boolean = true,
        withLike: Boolean = true,
        withComment: Boolean = true,
        withCommentsPanel: Boolean = false,
        likeNode: AccessibilityNodeInfo = likeButton(),
        commentNode: AccessibilityNodeInfo = commentButton(),
        scrollableNode: AccessibilityNodeInfo? = scrollableNode(),
        extraChildren: List<AccessibilityNodeInfo> = emptyList(),
    ): AccessibilityNodeInfo {
        val children = mutableListOf<AccessibilityNodeInfo>()
        if (withExplicitReelLabel) {
            children += node(
                text = "Reels",
                bounds = Rect(40, 40, 240, 120),
                visible = true,
            )
        }
        children += node(
            id = "com.facebook.katana:id/reel_caption",
            text = caption,
            bounds = Rect(40, 1500, 900, 1600),
            visible = true,
        )
        if (withLike) children += likeNode
        if (withComment) children += commentNode
        if (withScrollable && scrollableNode != null) children += scrollableNode
        if (withCommentsPanel) {
            children += node(
                id = "com.facebook.katana:id/comment_composer",
                className = "android.widget.EditText",
                editable = true,
                bounds = Rect(40, 1700, 1040, 1800),
            )
        }
        children += extraChildren
        return screenRoot(children)
    }

    fun feedTree(
        postText: String = "Video keren di feed",
        withFeedNav: Boolean = true,
        withHorizontalLikeComment: Boolean = true,
        withReelDescriptionOnPost: Boolean = false,
        withComposerHint: Boolean = false,
        withScrollable: Boolean = true,
    ): AccessibilityNodeInfo {
        val children = mutableListOf<AccessibilityNodeInfo>()
        children += node(
            text = postText,
            bounds = Rect(40, 900, 900, 1000),
            visible = true,
        )
        if (withReelDescriptionOnPost) {
            children += node(
                description = "Reels",
                bounds = Rect(40, 1100, 1040, 1400),
                visible = true,
            )
        }
        if (withHorizontalLikeComment) {
            children += likeButton(y = 1120, x = 100)
            children += commentButton(y = 1120, x = 300)
        }
        if (withComposerHint) {
            children += node(
                text = "What's on your mind?",
                bounds = Rect(40, 160, 1040, 260),
                clickable = true,
            )
        }
        if (withFeedNav) {
            children += node(
                text = "Home",
                bounds = Rect(20, 1760, 180, 1900),
                clickable = true,
            )
            children += node(
                text = "Friends",
                bounds = Rect(240, 1760, 400, 1900),
                clickable = true,
            )
            children += node(
                text = "Notifications",
                bounds = Rect(700, 1760, 860, 1900),
                clickable = true,
            )
        }
        if (withScrollable) {
            children += node(
                id = "com.facebook.katana:id/feed_recycler_view",
                bounds = Rect(0, 140, SCREEN_WIDTH, 1740),
                scrollable = true,
                className = "androidx.recyclerview.widget.RecyclerView",
            )
        }
        return screenRoot(children)
    }

    fun reelsTreeWithoutReelIds(
        caption: String = "Video pantai indah",
        packageName: String = PACKAGE,
    ): AccessibilityNodeInfo {
        val root = screenRoot(
            listOf(
                node(
                    text = caption,
                    bounds = Rect(40, 1500, 900, 1600),
                ),
                likeButton(),
                commentButton(),
            ),
        )
        if (packageName != PACKAGE) root.packageName = packageName
        return root
    }

    fun screenWithSinglePost(): AccessibilityNodeInfo = screenRoot(
        listOf(
            node(
                text = "Video keren di feed",
                bounds = Rect(40, 900, 900, 1000),
            ),
            likeButton(y = 1120, x = 100),
            commentButton(y = 1120, x = 300),
        ),
    )

    fun nonReelsAppTree(): AccessibilityNodeInfo = screenRoot(
        listOf(
            node(
                description = "Like",
                bounds = Rect(960, 800, 1040, 880),
                clickable = true,
            ),
            node(
                description = "Comment",
                bounds = Rect(960, 940, 1020, 1020),
                clickable = true,
            ),
            node(
                text = "Reels",
                bounds = Rect(40, 40, 240, 120),
            ),
        )
    )

    fun attachScrollListener(
        node: AccessibilityNodeInfo,
        listener: (action: Int) -> Boolean,
    ) {
        shadowOf(node).setOnPerformActionListener { action, _ -> listener(action) }
    }
}
