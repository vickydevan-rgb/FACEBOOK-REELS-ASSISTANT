package com.vickydevan.fbreelsassistant.automation

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * All heuristics that read the Facebook accessibility tree live here.
 *
 * Facebook ships obfuscated view ids that may change with any app update, so
 * every lookup is defensive: when a signal is missing the caller does nothing.
 * Doing nothing is always preferred over acting on a screen we do not
 * understand.
 */
object ReelsDetector {

    const val FACEBOOK_PACKAGE = "com.facebook.katana"

    private const val MAX_NODES = 600
    private const val MAX_CONTEXT_NODES = 400

    // ---------------------------------------------------------------- context

    /** True only when the current window looks like the Facebook Reels viewer. */
    fun isFacebookReels(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        if (root.packageName?.toString() != FACEBOOK_PACKAGE) return false

        val container = findScrollable(root) ?: return false
        var reelSignal = false
        var interactionSignal = false

        walk(container, limit = MAX_CONTEXT_NODES) { node ->
            val id = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val description = node.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            val text = node.text?.toString()?.lowercase(Locale.ROOT).orEmpty()

            if (id.contains("reel") || id.contains("clips") ||
                description == "reel" || description == "reels" ||
                text == "reel" || text == "reels"
            ) {
                reelSignal = true
            }
            if (matchesLikeLabel(description) || matchesCommentLabel(description)) {
                interactionSignal = true
            }
        }
        return reelSignal && interactionSignal
    }

    // ------------------------------------------------------------- fingerprint

    /** Visible text of the current Reel used for duplicate detection. */
    fun reelTokens(root: AccessibilityNodeInfo?): Set<String> {
        root ?: return emptySet()
        val texts = mutableListOf<String>()
        walk(root, limit = MAX_CONTEXT_NODES) { node ->
            if (!node.isVisibleToUser) return@walk
            val text = node.text?.toString()
            if (!text.isNullOrBlank()) texts += text
        }
        return ReelSignature.tokens(texts)
    }

    // -------------------------------------------------------------- find nodes

    fun findLikeButton(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null
        return findClickable(root) { matchesLikeLabel(descriptionOf(it)) }
    }

    fun findCommentButton(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null
        return findClickable(root) { matchesCommentLabel(descriptionOf(it)) }
    }

    /** Finds the comment input field if one is visible. */
    fun findComposer(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null
        var best: AccessibilityNodeInfo? = null
        var bestScore = Int.MIN_VALUE
        walk(root, limit = MAX_NODES) { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@walk
            val className = node.className?.toString().orEmpty()
            val isTextField = node.isEditable || className.contains("EditText")
            if (!isTextField) return@walk
            var score = 1
            if (node.isFocused) score += 3
            val id = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            if (id.contains("comment") || id.contains("composer")) score += 3
            if (score > bestScore) {
                bestScore = score
                best = node
            }
        }
        return best
    }

    fun isCommentComposerVisible(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        if (!isFacebookWindow(root)) return false
        return findComposer(root) != null
    }

    /**
     * Finds the send/post button of the comment composer. The Reels screen also
     * has a share ("Send") button on the right rail, so the composer's ancestor
     * containers are searched first and a whole-screen fallback only accepts
     * candidates in the same vertical band as the composer.
     */
    fun findSendButton(
        root: AccessibilityNodeInfo?,
        composer: AccessibilityNodeInfo,
    ): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null

        var ancestor = composer.parent
        var depth = 0
        while (ancestor != null && depth < 2) {
            findClickable(ancestor) { matchesSendLabel(descriptionOf(it)) }?.let { return it }
            ancestor = ancestor.parent
            depth++
        }

        val composerRect = Rect().also { composer.getBoundsInScreen(it) }
        var best: AccessibilityNodeInfo? = null
        var bestDistance = Int.MAX_VALUE

        walk(root, limit = MAX_NODES) { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@walk
            if (!matchesSendLabel(descriptionOf(node))) return@walk
            val clickable = clickableSelfOrAncestor(node) ?: return@walk
            val rect = Rect().also { clickable.getBoundsInScreen(it) }
            val sameRow = rect.top <= composerRect.bottom && rect.bottom >= composerRect.top
            if (!sameRow) return@walk
            val distance = abs(rect.centerY() - composerRect.centerY())
            if (distance < bestDistance) {
                bestDistance = distance
                best = clickable
            }
        }
        return best
    }

    /** Largest / most Reel-like scrollable container on screen. */
    fun findScrollable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null
        val rootRect = Rect().also { root.getBoundsInScreen(it) }
        val rootArea = max(1, rootRect.width() * rootRect.height())

        var best: AccessibilityNodeInfo? = null
        var bestScore = Int.MIN_VALUE

        walk(root, limit = MAX_NODES) { node ->
            if (!node.isScrollable || !node.isVisibleToUser) return@walk
            val rect = Rect().also { node.getBoundsInScreen(it) }
            val area = rect.width() * rect.height()
            if (area <= 0) return@walk

            var score = 0
            val coverage = area.toDouble() / rootArea
            if (coverage >= 0.5) score += 3 else if (coverage >= 0.25) score += 1
            val className = node.className?.toString().orEmpty()
            if (className.contains("ViewPager") || className.contains("RecyclerView")) score += 2
            if (node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }) score += 1
            if (score > bestScore) {
                bestScore = score
                best = node
            }
        }
        return best
    }

    // ---------------------------------------------------------------- helpers

    private fun isFacebookWindow(root: AccessibilityNodeInfo): Boolean =
        root.packageName?.toString() == FACEBOOK_PACKAGE

    private fun descriptionOf(node: AccessibilityNodeInfo): String =
        node.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()

    private fun matchesLikeLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "like" || description == "unlike" ||
            description == "liked" || description == "suka" ||
            description == "batal suka" || description.contains("remove like") ||
            description.startsWith("like ") || description.startsWith("like,") ||
            description.startsWith("suka ") || description.startsWith("suka,")
    }

    private fun matchesCommentLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "comment" || description == "komentar" ||
            description.startsWith("comment ") || description.startsWith("comment,") ||
            description.startsWith("komentar ") || description.startsWith("komentar,")
    }

    private fun matchesSendLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "send" || description == "post" ||
            description == "kirim" || description == "kirimkan" ||
            description == "post comment" || description == "kirim komentar" ||
            description.startsWith("send") || description.startsWith("kirim") ||
            description.startsWith("post comment")
    }

    private fun findClickable(
        root: AccessibilityNodeInfo?,
        matcher: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        root ?: return null
        var result: AccessibilityNodeInfo? = null
        walkUntil(root, limit = MAX_NODES) { node ->
            if (matcher(node)) {
                val target = clickableSelfOrAncestor(node)
                if (target != null) {
                    result = target
                    return@walkUntil true
                }
            }
            false
        }
        return result
    }

    private fun clickableSelfOrAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable && current.isEnabled) return current
            current = current.parent
            depth++
        }
        return null
    }

    private inline fun walk(
        root: AccessibilityNodeInfo,
        limit: Int,
        action: (AccessibilityNodeInfo) -> Unit,
    ) {
        walkUntil(root, limit) { node ->
            action(node)
            false
        }
    }

    private inline fun walkUntil(
        root: AccessibilityNodeInfo,
        limit: Int,
        action: (AccessibilityNodeInfo) -> Boolean,
    ) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < limit) {
            val node = queue.removeFirst()
            visited++
            if (action(node)) return
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                queue.addLast(child)
            }
        }
    }
}
