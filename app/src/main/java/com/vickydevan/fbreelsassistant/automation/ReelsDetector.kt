package com.vickydevan.fbreelsassistant.automation

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** Why the Reels heuristic accepted or rejected the current window. */
enum class ReelsDetectionReason(val label: String) {
    NO_ACTIVE_WINDOW("window aktif tidak tersedia"),
    NOT_FACEBOOK_WINDOW("bukan package Facebook"),
    MISSING_LIKE_AND_COMMENT("tombol Like dan Komentar tidak ditemukan"),
    MISSING_LIKE("tombol Like tidak ditemukan"),
    MISSING_COMMENT("tombol Komentar tidak ditemukan"),
    FEED_COMPOSER_VISIBLE("composer feed terlihat"),
    VERTICAL_ACTION_RAIL("rail aksi vertikal Like/Komentar"),
    FEED_NAVIGATION_VISIBLE("navigasi bawah feed terlihat"),
    HORIZONTAL_ACTION_ROW("baris aksi Like/Komentar horizontal"),
    REEL_SIGNAL_MISSING("sinyal Reels tidak ditemukan"),
    REEL_SIGNAL_PRESENT("label Reels ditemukan"),

    // Diagnostik tambahan yang melengkapi laporan deteksi tanpa mengubah
    // keputusan terminal [diagnose] (validasi feed-bukan-Reels tetap dipertahankan).
    FACEBOOK_PACKAGE_MATCH("package Facebook cocok"),
    FACEBOOK_WINDOW_DETECTED("jendela Facebook terdeteksi"),
    REELS_HEADER_DETECTED("header Reels terdeteksi"),
    ACTION_RAIL_DETECTED("rail aksi vertikal terdeteksi"),
    REELS_CONFIRMED("Reels dikonfirmasi"),
    REELS_REJECTED_REASON("alasan penolakan Reels"),
}

/** Result of [ReelsDetector.diagnose]; [reason] is meant for the activity log. */
data class ReelsDetection(
    val isReels: Boolean,
    val reason: ReelsDetectionReason,
)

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
    private const val MIN_GRID_TILES = 3
    private const val MIN_TILE_PX = 32
    private const val MIN_FEED_NAV_LABELS = 2
    private const val RAIL_RIGHT_FRACTION = 0.60f
    private const val REEL_HEADER_TOP_FRACTION = 0.25f

    // ---------------------------------------------------------------- context

    /**
     * True only when the current window looks like the Facebook Reels viewer.
     *
     * The viewer is identified with several independent signals instead of a
     * single view id / content description:
     *  - a Reels context label (view id, chrome description or top header),
     *  - both the Like and Comment controls being visible,
     *  - and a vertical action rail on the right edge (Like above Comment).
     *
     * Feed chrome (bottom navigation / feed composer) always rejects the
     * screen, and a missing scrollable node no longer rejects a Reels screen:
     * Facebook frequently exposes Reels through a pager whose accessibility
     * node is not marked scrollable.
     */
    fun isFacebookReels(root: AccessibilityNodeInfo?): Boolean = diagnose(root).isReels

    /**
     * Same decision as [isFacebookReels], but also reports which condition
     * decided it. The reason is logged (throttled) by the automation engine, so
     * a "Reels not detected" report can be traced without dumping the tree.
     */
    fun diagnose(root: AccessibilityNodeInfo?): ReelsDetection {
        root ?: return ReelsDetection(false, ReelsDetectionReason.NO_ACTIVE_WINDOW)
        if (!isFacebookWindow(root)) {
            return ReelsDetection(false, ReelsDetectionReason.NOT_FACEBOOK_WINDOW)
        }

        val rootRect = Rect().also { root.getBoundsInScreen(it) }
        val rootHeight = max(1, rootRect.height())

        var reelSignal = false
        var feedComposerSignal = false
        val feedNavLabels = mutableSetOf<String>()
        val likeRects = mutableListOf<Rect>()
        val commentRects = mutableListOf<Rect>()

        walk(root, limit = MAX_CONTEXT_NODES) { node ->
            if (!node.isVisibleToUser) return@walk
            val id = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val description = descriptionOf(node)
            val text = node.text?.toString()?.lowercase(Locale.ROOT)?.trim().orEmpty()
            val bounds = Rect().also { node.getBoundsInScreen(it) }

            if (id.contains("reel") || id.contains("clips") ||
                matchesReelDescription(description) ||
                isReelHeaderText(text, bounds, rootRect, rootHeight)
            ) {
                reelSignal = true
            }

            val clickable = clickableSelfOrAncestor(node)
            if (clickable != null) {
                val clickableRect = Rect().also { clickable.getBoundsInScreen(it) }
                if (!clickableRect.isEmpty) {
                    // Some Facebook builds expose the action captions as text
                    // on the clickable button instead of a content description.
                    // Only the button itself is trusted, never a caption node.
                    val likeLabel = matchesLikeLabel(description) ||
                        (node.isClickable && matchesLikeLabel(text))
                    val commentLabel = matchesCommentLabel(description) ||
                        (node.isClickable && matchesCommentLabel(text))
                    if (likeLabel) likeRects += clickableRect
                    if (commentLabel) commentRects += clickableRect
                }
                if (matchesFeedNavLabel(text) || matchesFeedNavLabel(description)) {
                    feedNavLabels += feedNavKey(text.ifEmpty { description })
                }
                if (matchesFeedComposerLabel(text) || matchesFeedComposerLabel(description)) {
                    feedComposerSignal = true
                }
            }
        }

        if (likeRects.isEmpty() && commentRects.isEmpty()) {
            return ReelsDetection(false, ReelsDetectionReason.MISSING_LIKE_AND_COMMENT)
        }
        if (likeRects.isEmpty()) {
            return ReelsDetection(false, ReelsDetectionReason.MISSING_LIKE)
        }
        if (commentRects.isEmpty()) {
            return ReelsDetection(false, ReelsDetectionReason.MISSING_COMMENT)
        }

        // Feed composer is never part of the full-screen Reels viewer.
        if (feedComposerSignal) {
            return ReelsDetection(false, ReelsDetectionReason.FEED_COMPOSER_VISIBLE)
        }

        if (hasVerticalActionRail(likeRects, commentRects, rootRect)) {
            // Strongest structural signal: right-edge vertical action rail.
            // It wins even if Facebook keeps the bottom navigation visible.
            return ReelsDetection(true, ReelsDetectionReason.VERTICAL_ACTION_RAIL)
        }

        // Without the rail, require a Reels label and explicit absence of feed
        // chrome / horizontal post action rows.
        if (feedNavLabels.size >= MIN_FEED_NAV_LABELS) {
            return ReelsDetection(false, ReelsDetectionReason.FEED_NAVIGATION_VISIBLE)
        }
        if (hasHorizontalActionRow(likeRects, commentRects, rootRect)) {
            return ReelsDetection(false, ReelsDetectionReason.HORIZONTAL_ACTION_ROW)
        }
        return if (reelSignal) {
            ReelsDetection(true, ReelsDetectionReason.REEL_SIGNAL_PRESENT)
        } else {
            ReelsDetection(false, ReelsDetectionReason.REEL_SIGNAL_MISSING)
        }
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

    // ------------------------------------------------------------ image attach

    /**
     * Photo / attachment button of the comment composer. The composer's own
     * container rows are searched first, then candidates in the same vertical
     * band (the Reels screen has unrelated image buttons elsewhere).
     */
    fun findAttachImageButton(
        root: AccessibilityNodeInfo?,
        composer: AccessibilityNodeInfo,
    ): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null

        var ancestor = composer.parent
        var depth = 0
        while (ancestor != null && depth < 2) {
            findClickable(ancestor) { matchesAttachLabel(descriptionOf(it)) }?.let { return it }
            ancestor = ancestor.parent
            depth++
        }

        val composerRect = Rect().also { composer.getBoundsInScreen(it) }
        var best: AccessibilityNodeInfo? = null
        var bestDistance = Int.MAX_VALUE

        walk(root, limit = MAX_NODES) { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@walk
            if (!matchesAttachLabel(descriptionOf(node))) return@walk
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

    /**
     * First (top-left) tile of the in-app media picker.
     *
     * Facebook's picker exposes no content URI per tile, so the tile cannot be
     * matched against the URI selected in the assistant. To stay fail-safe the
     * function only returns a tile when at least [MIN_GRID_TILES] similarly
     * sized image tiles are visible (i.e. this really looks like a grid) and
     * never returns toolbar / confirm buttons.
     */
    fun findFirstMediaTile(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null

        val tiles = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        walk(root, limit = MAX_NODES) { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@walk
            val description = descriptionOf(node)
            if (matchesPickerConfirmLabel(description) || matchesBackLabel(description)) return@walk
            val className = node.className?.toString().orEmpty()
            if (!className.contains("ImageView") && !matchesMediaTileLabel(description)) return@walk
            val target = clickableSelfOrAncestor(node) ?: return@walk
            val rect = Rect().also { target.getBoundsInScreen(it) }
            if (rect.width() < MIN_TILE_PX || rect.height() < MIN_TILE_PX) return@walk
            tiles += target to rect
        }
        if (tiles.isEmpty()) return null

        val grid = tiles
            .distinctBy { "${it.second.left},${it.second.top},${it.second.width()},${it.second.height()}" }
            .groupBy { (it.second.width() / 8) to (it.second.height() / 8) }
            .values
            .filter { it.size >= MIN_GRID_TILES }
            .maxByOrNull { it.size } ?: return null
        return grid.minWithOrNull(compareBy({ it.second.top }, { it.second.left }))?.first
    }

    /** Confirm ("Done"/"Next"/"Add") button of the in-app media picker. */
    fun findPickerConfirmButton(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (!isFacebookWindow(root)) return null
        return findClickable(root) { matchesPickerConfirmLabel(descriptionOf(it)) }
    }

    /** True when the composer area shows a removable image attachment control. */
    fun hasAttachedImagePreview(
        root: AccessibilityNodeInfo?,
        composer: AccessibilityNodeInfo,
    ): Boolean {
        root ?: return false
        if (!isFacebookWindow(root)) return false
        var ancestor = composer.parent
        var depth = 0
        var found = false
        while (ancestor != null && depth < 3 && !found) {
            walk(ancestor, limit = 150) { node ->
                if (!found && node.isVisibleToUser && matchesAttachedPreviewLabel(descriptionOf(node))) {
                    found = true
                }
            }
            ancestor = ancestor.parent
            depth++
        }
        return found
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

    private fun matchesReelDescription(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "reel" || description == "reels" ||
            description.startsWith("reel ") || description.startsWith("reel,") ||
            description.startsWith("reels ") || description.startsWith("reels,") ||
            description.startsWith("reel by ") || description.startsWith("reels by ")
    }

    private fun isReelHeaderText(
        text: String,
        bounds: Rect,
        rootRect: Rect,
        rootHeight: Int,
    ): Boolean {
        if (text != "reel" && text != "reels") return false
        val headerLimit = rootRect.top + (rootHeight * REEL_HEADER_TOP_FRACTION).toInt()
        return bounds.centerY() <= headerLimit
    }

    private fun matchesFeedNavLabel(label: String): Boolean {
        if (label.isEmpty()) return false
        val head = label.substringBefore(',').trim()
        return head == "home" || head == "beranda" ||
            head == "friends" || head == "teman" ||
            head == "notifications" || head == "notifikasi" ||
            head == "menu" || head == "profil" || head == "profile"
    }

    private fun feedNavKey(label: String): String {
        val head = label.substringBefore(',').trim()
        return when (head) {
            "beranda" -> "home"
            "teman" -> "friends"
            "notifikasi" -> "notifications"
            "profil" -> "profile"
            else -> head
        }
    }

    private fun matchesFeedComposerLabel(label: String): Boolean {
        if (label.isEmpty()) return false
        return label.contains("what's on your mind") ||
            label.contains("apa yang anda pikirkan") ||
            label == "create post" || label == "buat postingan"
    }

    /**
     * Reels place Like and Comment vertically along the right edge, while a
     * feed post places them next to each other in a horizontal action row.
     */
    private fun hasVerticalActionRail(
        likeRects: List<Rect>,
        commentRects: List<Rect>,
        rootRect: Rect,
    ): Boolean {
        val width = rootRect.width().toFloat()
        val height = rootRect.height().toFloat()
        if (width <= 0f) return false
        val rightEdge = rootRect.left + width * RAIL_RIGHT_FRACTION
        val minVerticalGap = max(24f, height * 0.02f)
        for (like in likeRects) {
            if (like.centerX() < rightEdge) continue
            for (comment in commentRects) {
                if (comment.centerX() < rightEdge) continue
                val dx = abs(like.centerX() - comment.centerX()).toFloat()
                val dy = abs(like.centerY() - comment.centerY()).toFloat()
                if (dy >= minVerticalGap && dy > dx) return true
            }
        }
        return false
    }

    private fun hasHorizontalActionRow(
        likeRects: List<Rect>,
        commentRects: List<Rect>,
        rootRect: Rect,
    ): Boolean {
        val minHorizontalGap = max(24f, rootRect.width() * 0.03f)
        for (like in likeRects) {
            for (comment in commentRects) {
                val dx = abs(like.centerX() - comment.centerX()).toFloat()
                val dy = abs(like.centerY() - comment.centerY()).toFloat()
                if (dx >= minHorizontalGap && dx > dy) return true
            }
        }
        return false
    }

    private fun matchesSendLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "send" || description == "post" ||
            description == "kirim" || description == "kirimkan" ||
            description == "post comment" || description == "kirim komentar" ||
            description.startsWith("send") || description.startsWith("kirim") ||
            description.startsWith("post comment")
    }

    /** Public for unit tests: composer attachment button labels. */
    fun matchesAttachLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        // Avatars are clickable too; never treat them as the photo button.
        if (description.startsWith("foto profil") || description.startsWith("profile photo")) {
            return false
        }
        return description == "photo" || description == "foto" || description == "image" ||
            description == "gambar" || description == "media" || description == "attach" ||
            description == "lampiran" || description == "gallery" || description == "galeri" ||
            description.startsWith("photo ") || description.startsWith("photo,") ||
            description.startsWith("add photo") || description.startsWith("tambah foto") ||
            description.startsWith("add image") || description.startsWith("tambah gambar") ||
            description.startsWith("attach ") || description.startsWith("lampirkan") ||
            description.startsWith("image,") || description.startsWith("gambar ") ||
            description.startsWith("foto ") || description.startsWith("media ")
    }

    /** Public for unit tests: media picker confirm button labels. */
    fun matchesPickerConfirmLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "done" || description == "next" || description == "add" ||
            description == "ok" || description == "selesai" || description == "berikutnya" ||
            description == "tambah" || description == "kirim" || description == "send" ||
            description == "post" || description == "unggah" || description == "upload" ||
            description.startsWith("done") || description.startsWith("selesai") ||
            description.startsWith("next") || description.startsWith("berikutnya")
    }

    /** Public for unit tests: media picker tile labels. */
    fun matchesMediaTileLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description == "photo" || description == "image" || description == "foto" ||
            description == "gambar" || description.startsWith("photo ") ||
            description.startsWith("image ") || description.startsWith("foto ") ||
            description.startsWith("gambar ") || description.contains("thumbnail")
    }

    /** Public for unit tests: controls that prove an image is attached. */
    fun matchesAttachedPreviewLabel(description: String): Boolean {
        if (description.isEmpty()) return false
        return description.contains("remove photo") || description.contains("remove image") ||
            description.contains("hapus foto") || description.contains("hapus gambar") ||
            description.contains("photo attached") || description.contains("image attached") ||
            description.contains("gambar terlampir") || description.contains("foto terlampir")
    }

    private fun matchesBackLabel(description: String): Boolean =
        description == "back" || description == "kembali" || description == "close" ||
            description == "tutup" || description.startsWith("navigate up")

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
