package com.vickydevan.fbreelsassistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.vickydevan.fbreelsassistant.data.AppSettings
import com.vickydevan.fbreelsassistant.data.CommentMode
import com.vickydevan.fbreelsassistant.data.CommentTemplateRepository
import com.vickydevan.fbreelsassistant.data.ReelHistoryStore
import com.vickydevan.fbreelsassistant.data.SettingsRepository
import com.vickydevan.fbreelsassistant.util.NotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Runs the Reel loop while [AutomationController] is RUNNING.
 *
 * STOP semantics: every suspension point checks the run generation, so a STOP
 * aborts the loop, pending delays, a pending confirmation and any queued node
 * lookup before another accessibility action can happen.
 */
class ReelsAutomationEngine(
    private val service: AccessibilityService,
    private val scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val templateRepository: CommentTemplateRepository,
    private val historyStore: ReelHistoryStore,
) {

    private val history = ReelHistory().apply { load(historyStore.load()) }
    private val eventSignal = ReelsEventSignal()
    private var loopJob: Job? = null
    private var collectorJob: Job? = null
    private var lastNotice: String? = null
    private var lastDetectionNotice: String? = null
    private var lastFailureNotice: String? = null
    private var reelsNoticeLogged = false
    private var lastLoggedReel: Set<String> = emptySet()
    private var lastCycleAtMs = 0L
    /** True once "Reels Detection Started" has been logged for the current Facebook-window session. */
    private var detectionStartedLogged = false

    /**
     * Called by the accessibility service for Facebook window/content/scroll
     * events. It only publishes a coalesced wake-up; no tree is read here.
     */
    fun onFacebookAccessibilityEvent() {
        eventSignal.publish()
    }

    fun attach() {
        if (collectorJob?.isActive == true) return
        collectorJob = scope.launch {
            AutomationController.status.collect { status ->
                when (status) {
                    AutomationStatus.RUNNING -> ensureLoop()
                    AutomationStatus.PAUSED -> Unit // the running loop waits
                    AutomationStatus.IDLE -> stopLoop()
                }
            }
        }
    }

    fun detach() {
        collectorJob?.cancel()
        collectorJob = null
        loopJob?.cancel()
        loopJob = null
        eventSignal.clear()
        CommentConfirmationGate.cancelPending()
        NotificationHelper.cancelCommentConfirmation(service)
    }

    private fun stopLoop() {
        loopJob?.cancel()
        loopJob = null
        lastNotice = null
        lastDetectionNotice = null
        reelsNoticeLogged = false
        lastLoggedReel = emptySet()
        eventSignal.clear()
        CommentConfirmationGate.cancelPending()
        NotificationHelper.cancelCommentConfirmation(service)
    }

    private fun ensureLoop() {
        if (loopJob?.isActive == true) return
        val generation = AutomationController.currentGeneration
        loopJob = scope.launch {
            AutomationLog.info("Otomatisasi berjalan")
            try {
                while (isActive && AutomationController.isGenerationCurrent(generation)) {
                    when (AutomationController.status.value) {
                        AutomationStatus.PAUSED -> {
                            delay(PAUSE_POLL_MS)
                            continue
                        }
                        AutomationStatus.IDLE -> break
                        AutomationStatus.RUNNING -> Unit
                    }

                    try {
                        runCycle(generation)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        AutomationLog.error(
                            "Kesalahan siklus: ${throwable.message ?: throwable.javaClass.simpleName}"
                        )
                    }
                    lastCycleAtMs = SystemClock.uptimeMillis()
                    awaitNextCycle(generation)
                }
            } finally {
                AutomationLog.info("Loop otomatisasi selesai")
            }
        }
    }

    private suspend fun runCycle(generation: Long) {
        val settings = settingsRepository.settings.value

        // All AccessibilityNodeInfo tree reads run on a background worker so the
        // accessibility callback thread (and the UI) never block while Facebook's
        // tree is traversed. Actions (click/scroll/gesture) run on the caller's
        // thread after this block returns.
        val ctx = withContext(Dispatchers.Default) {
            val root = service.rootInActiveWindow
            if (root == null) return@withContext null
            DetectionContext(
                detection = ReelsDetector.diagnose(root),
                tokens = ReelsDetector.reelTokens(root),
                composerVisible = ReelsDetector.isCommentComposerVisible(root),
            )
        }

        val detection = ctx ?: run {
            detectionStartedLogged = false
            noticeDetection("Menunggu window Facebook...")
            return
        }
        if (!detectionStartedLogged) {
            detectionStartedLogged = true
            AutomationLog.info("Reels Detection Started")
        }

        if (!detection.detection.isReels) {
            reelsNoticeLogged = false
            lastNotice = null
            noticeFailure("Reels Detection Failed: ${detection.detection.reason.label}")
            return
        }

        noticeReelsDetected(detection.detection, detection.tokens)

        if (detection.composerVisible) {
            noticeDetection("Reels terdeteksi - kolom komentar terbuka")
            return
        }

        val tokens = detection.tokens
        if (tokens.isEmpty()) {
            notice("Reel tidak dapat diidentifikasi - Like/Komentar dilewati")
        } else if (!history.isKnown(tokens)) {
            history.remember(tokens)
            historyStore.save(history.snapshot())
            AutomationController.incrementReels()

            if (settings.autoLikeEnabled) handleAutoLike(generation)
            if (settings.commentsEnabled) {
                delayWhileRunning(settings.commentDelaySeconds * 1000L, generation)
                val keepComposerOpen = handleComment(settings, generation)
                if (keepComposerOpen) return
            }
        }

        if (settings.autoScrollEnabled) {
            if (!AutomationController.isGenerationCurrent(generation)) return
            when (scrollForward(generation)) {
                ScrollOutcome.SUCCESS -> Unit
                ScrollOutcome.COMMENTS_OPEN ->
                    notice("Kolom komentar terbuka - menunggu tindakan pengguna")
                ScrollOutcome.CANCELLED -> return
                ScrollOutcome.FAILED -> notice("Tidak dapat menggulir Reel")
            }
            delayWhileRunning(settings.scrollIntervalSeconds * 1000L, generation)
        }
    }

    private fun handleAutoLike(generation: Long) {
        if (!AutomationController.isGenerationCurrent(generation)) return
        val root = service.rootInActiveWindow ?: return
        if (!isFacebookReelsWindow(root)) return
        val likeButton = ReelsDetector.findLikeButton(root)
        if (likeButton == null) {
            notice("Tombol Like tidak ditemukan - dilewati")
            return
        }

        val stateDescription =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                likeButton.stateDescription?.toString()
            } else {
                null
            }
        val state = LikeStateResolver.resolve(
            contentDescription = likeButton.contentDescription?.toString(),
            stateDescription = stateDescription,
            isChecked = likeButton.isChecked,
            isSelected = likeButton.isSelected,
        )

        when (state) {
            LikeState.LIKED ->
                notice("Reel sudah disukai - tidak ada tindakan")
            LikeState.NOT_LIKED -> {
                if (likeButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    AutomationController.incrementLikes()
                    AutomationLog.info("Like diberikan")
                } else {
                    notice("Gagal menekan Like - dilewati")
                }
            }
            LikeState.UNKNOWN ->
                notice("Status Like tidak dapat dipastikan - Reel dilewati")
        }
    }

    /**
     * @return true when the comment composer is intentionally left open
     * (manual mode), so the caller must not scroll away.
     */
    private suspend fun handleComment(settings: AppSettings, generation: Long): Boolean {
        if (!AutomationController.isGenerationCurrent(generation)) return false
        val template = templateRepository.find(settings.selectedTemplateId)
        if (template == null || template.text.isBlank()) {
            notice("Template komentar belum dipilih - komentar dilewati")
            return false
        }

        val root = service.rootInActiveWindow ?: return false
        val commentButton = ReelsDetector.findCommentButton(root)
        if (commentButton == null) {
            notice("Tombol komentar tidak ditemukan - dilewati")
            return false
        }
        if (!commentButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            notice("Gagal membuka kolom komentar")
            return false
        }

        val composer = waitForNode(generation, COMPOSER_TIMEOUT_MS) {
            ReelsDetector.findComposer(it)
        }
        if (composer == null) {
            notice("Kolom komentar tidak terdeteksi - dibatalkan")
            return false
        }
        if (!setText(composer, template.text)) {
            notice("Gagal mengisi komentar - dibatalkan")
            return false
        }

        val hasImage = !settings.selectedImageUri.isNullOrBlank()
        val composerAfterImage = if (hasImage) attachSelectedImage(generation, composer) else composer
        val imageAttached = !hasImage || composerAfterImage != null
        val readyComposer = composerAfterImage ?: composer

        when (settings.commentMode) {
            CommentMode.MANUAL -> {
                notice(
                    if (hasImage && !imageAttached) {
                        "Komentar diisi (mode manual) - gambar tidak dapat dilampirkan otomatis"
                    } else {
                        "Komentar diisi (mode manual) - silakan kirim sendiri"
                    }
                )
                return true
            }
            CommentMode.CONFIRM -> {
                if (!imageAttached) {
                    notice("Gambar gagal dilampirkan - komentar tidak dikirim")
                    closeCommentSheet()
                    return false
                }
                val confirmationText = if (hasImage) "[Gambar] ${template.text}" else template.text
                val approved = CommentConfirmationGate.awaitDecision(service, confirmationText)
                if (!approved || !AutomationController.isGenerationCurrent(generation)) {
                    notice("Komentar tidak dikirim")
                    closeCommentSheet()
                    return false
                }
                sendComment(generation, readyComposer)
                closeCommentSheet()
            }
            CommentMode.AUTO -> {
                if (!imageAttached) {
                    notice("Gambar gagal dilampirkan - komentar tidak dikirim")
                    closeCommentSheet()
                    return false
                }
                sendComment(generation, readyComposer)
                closeCommentSheet()
            }
        }
        return false
    }

    /**
     * Best effort attachment of the selected image.
     *
     * Facebook's in-app picker exposes no content URI per tile, so the
     * assistant can only pick the first (newest) tile, which matches the
     * "Gambar Pertama" option. Every step is verified; when a step cannot be
     * performed the picker is closed and null is returned so the caller does
     * not send a comment the user expected to contain an image.
     *
     * @return the composer node after the picker closed, or null on failure.
     */
    private suspend fun attachSelectedImage(
        generation: Long,
        composer: AccessibilityNodeInfo,
    ): AccessibilityNodeInfo? {
        if (!AutomationController.isGenerationCurrent(generation)) return null
        val root = service.rootInActiveWindow ?: return null
        val attachButton = ReelsDetector.findAttachImageButton(root, composer)
        if (attachButton == null) {
            notice("Tombol lampiran gambar tidak ditemukan")
            return null
        }
        if (!attachButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            notice("Gagal membuka pemilih gambar")
            return null
        }

        val tile = waitForNode(generation, PICKER_TIMEOUT_MS) { ReelsDetector.findFirstMediaTile(it) }
        if (tile == null) {
            notice("Pemilih gambar tidak terdeteksi")
            closePicker()
            return null
        }
        if (!tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            notice("Gagal memilih gambar")
            closePicker()
            return null
        }

        val confirm = waitForNode(generation, PICKER_CONFIRM_TIMEOUT_MS) {
            ReelsDetector.findPickerConfirmButton(it)
        }
        if (confirm != null && !confirm.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            notice("Gagal mengonfirmasi gambar")
            closePicker()
            return null
        }

        val composerBack = waitForNode(generation, COMPOSER_TIMEOUT_MS) { root ->
            ReelsDetector.findComposer(root)
        }
        if (composerBack == null) {
            notice("Kolom komentar tidak kembali setelah memilih gambar")
            closePicker()
            return null
        }
        if (ReelsDetector.hasAttachedImagePreview(service.rootInActiveWindow, composerBack)) {
            AutomationLog.info("Gambar dilampirkan pada komentar")
        } else {
            // Some Facebook builds render the thumbnail without an accessible
            // label; the picker flow succeeded, so only record the uncertainty.
            AutomationLog.warn("Gambar dipilih, pratinjau lampiran tidak terdeteksi")
        }
        return composerBack
    }

    private suspend fun closePicker() {
        delay(300)
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        delay(300)
    }

    private suspend fun sendComment(generation: Long, composer: AccessibilityNodeInfo) {
        val sendButton = waitForNode(generation, SEND_TIMEOUT_MS) { root ->
            ReelsDetector.findSendButton(root, composer)
        }
        if (sendButton == null) {
            notice("Tombol kirim tidak ditemukan - komentar tidak dikirim")
            return
        }
        if (sendButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            AutomationController.incrementComments()
            AutomationLog.info("Komentar terkirim")
            delay(800)
        } else {
            notice("Gagal mengirim komentar")
        }
    }

    private suspend fun closeCommentSheet() {
        delay(400)
        val root = service.rootInActiveWindow ?: return
        if (ReelsDetector.isCommentComposerVisible(root)) {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            delay(400)
        }
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        if (!isFacebookReelsWindow(node)) return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    private suspend fun waitForNode(
        generation: Long,
        timeoutMs: Long,
        finder: (AccessibilityNodeInfo) -> AccessibilityNodeInfo?,
    ): AccessibilityNodeInfo? {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (!AutomationController.isGenerationCurrent(generation)) return null
            if (AutomationController.status.value == AutomationStatus.PAUSED) {
                delay(PAUSE_POLL_MS)
                continue
            }
            val root = service.rootInActiveWindow
            if (root != null && isFacebookReelsWindow(root)) {
                finder(root)?.let { return it }
            }
            delay(NODE_POLL_MS)
        }
        return null
    }

    private suspend fun delayWhileRunning(ms: Long, generation: Long) {
        var remaining = ms
        while (remaining > 0) {
            when (AutomationController.status.value) {
                AutomationStatus.IDLE -> throw CancellationException("Automation stopped")
                AutomationStatus.PAUSED -> {
                    delay(PAUSE_POLL_MS)
                    continue
                }
                AutomationStatus.RUNNING -> Unit
            }
            if (!AutomationController.isGenerationCurrent(generation)) {
                throw CancellationException("Automation stopped")
            }
            val step = minOf(remaining, STEP_MS)
            delay(step)
            remaining -= step
        }
    }

    /**
     * Waits for the next polling tick or a coalesced Facebook accessibility
     * event, whichever comes first. Events short-circuit the tick wait but
     * never bypass PAUSE/STOP, and a minimum gap keeps Facebook's frequent
     * content-changed events from re-running detection back to back.
     */
    private suspend fun awaitNextCycle(generation: Long) {
        var remaining = TICK_MS
        while (remaining > 0) {
            when (AutomationController.status.value) {
                AutomationStatus.IDLE -> throw CancellationException("Automation stopped")
                AutomationStatus.PAUSED -> {
                    delay(PAUSE_POLL_MS)
                    continue
                }
                AutomationStatus.RUNNING -> Unit
            }
            if (!AutomationController.isGenerationCurrent(generation)) {
                throw CancellationException("Automation stopped")
            }
            val step = minOf(remaining, STEP_MS)
            val eventReceived = eventSignal.await(step)
            remaining -= step
            if (eventReceived) {
                val sinceCycle = SystemClock.uptimeMillis() - lastCycleAtMs
                val gap = (MIN_EVENT_GAP_MS - sinceCycle).coerceAtLeast(0L)
                if (gap > 0) delayWhileRunning(gap, generation)
                return
            }
        }
    }

    private suspend fun scrollForward(generation: Long): ScrollOutcome {
        val root = service.rootInActiveWindow ?: return ScrollOutcome.FAILED
        if (!isFacebookReelsWindow(root)) return ScrollOutcome.FAILED
        if (ReelsDetector.isCommentComposerVisible(root)) return ScrollOutcome.COMMENTS_OPEN
        val scroller = ReelScroller(
            rootProvider = { service.rootInActiveWindow },
            swipeDispatcher = { swipeUp() },
        )
        return scroller.scrollForward(generation)
    }

    /**
     * Fallback only. Node based scrolling is the primary method; a gesture is
     * used when Facebook exposes no usable scrollable node or its
     * ACTION_SCROLL_FORWARD does not move the Reel. The result is the gesture
     * completion callback, not the dispatch return value.
     */
    private suspend fun swipeUp(): Boolean {
        val metrics = service.resources.displayMetrics
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        if (width <= 0f || height <= 0f) return false
        val path = Path().apply {
            moveTo(width / 2f, height * 0.72f)
            lineTo(width / 2f, height * 0.28f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, SWIPE_DURATION_MS))
            .build()
        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val callback = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
                val accepted = try {
                    service.dispatchGesture(gesture, callback, null)
                } catch (throwable: Throwable) {
                    false
                }
                if (!accepted && continuation.isActive) continuation.resume(false)
            }
        } ?: false
    }

    private fun notice(message: String) {
        if (lastNotice == message) return
        lastNotice = message
        AutomationLog.info(message)
    }

    /** Logs a detection reason only when it changes, so it cannot flood the panel. */
    private fun noticeDetection(message: String) {
        if (lastDetectionNotice == message) return
        lastDetectionNotice = message
        AutomationLog.info(message)
    }

    /** Logs a detection failure (reason) only when it changes, so it cannot flood the panel. */
    private fun noticeFailure(message: String) {
        if (lastFailureNotice == message) return
        lastFailureNotice = message
        AutomationLog.warn(message)
    }

    /** Logs the first confirmed Reel and every Reel whose fingerprint changes. */
    private fun noticeReelsDetected(detection: ReelsDetection, tokens: Set<String>) {
        lastDetectionNotice = null
        val sameReel = reelsNoticeLogged && tokens.isNotEmpty() &&
            ReelSignature.isSameReel(lastLoggedReel, tokens)
        if (reelsNoticeLogged && (tokens.isEmpty() || sameReel)) return
        AutomationLog.success("Facebook Reels Detected")
        reelsNoticeLogged = true
        lastLoggedReel = tokens
        // A new Reel may legitimately produce the same action notice again.
        lastNotice = null
    }

    private fun isFacebookReelsWindow(node: AccessibilityNodeInfo): Boolean =
        node.packageName?.toString() == ReelsDetector.FACEBOOK_PACKAGE

    private companion object {
        const val TICK_MS = 1_000L
        const val PAUSE_POLL_MS = 250L
        const val STEP_MS = 100L
        const val MIN_EVENT_GAP_MS = 500L
        const val NODE_POLL_MS = 300L
        const val COMPOSER_TIMEOUT_MS = 6_000L
        const val SEND_TIMEOUT_MS = 4_000L
        const val PICKER_TIMEOUT_MS = 6_000L
        const val PICKER_CONFIRM_TIMEOUT_MS = 3_000L
        const val SWIPE_DURATION_MS = 300L
        const val GESTURE_TIMEOUT_MS = 2_000L
    }
}

internal enum class ScrollOutcome { SUCCESS, FAILED, COMMENTS_OPEN, CANCELLED }

/** Snapshot of the heavy tree reads performed once per detection cycle. */
private data class DetectionContext(
    val detection: ReelsDetection,
    val tokens: Set<String>,
    val composerVisible: Boolean,
)

/**
 * Conflated wake-up signal between the accessibility callback and the single
 * automation loop. Any number of events that arrive while the loop is busy
 * collapse into exactly one wake-up, so an event burst can never start two
 * cycles (and therefore two Like/Comment actions) for the same Reel.
 */
internal class ReelsEventSignal {

    private val channel = Channel<Unit>(Channel.CONFLATED)

    fun publish() {
        channel.trySend(Unit)
    }

    fun clear() {
        while (channel.tryReceive().isSuccess) {
            // Drain pending wake-ups.
        }
    }

    /** @return true when an event arrived before [timeoutMs] elapsed. */
    suspend fun await(timeoutMs: Long): Boolean =
        withTimeoutOrNull(timeoutMs) { channel.receive() } != null
}

/**
 * Performs one verified Reel scroll: primary node scroll, then at most one
 * gesture fallback. Each action is validated against the Reel fingerprint
 * (`ReelsDetector.reelTokens`) after a settle window, and every wait honours
 * PAUSE and the generation token used by STOP.
 */
internal class ReelScroller(
    private val rootProvider: () -> AccessibilityNodeInfo?,
    private val swipeDispatcher: suspend () -> Boolean,
    private val settleTimeoutMs: Long = 1_500L,
    private val pollIntervalMs: Long = 200L,
) {

    suspend fun scrollForward(generation: Long): ScrollOutcome {
        if (!isRunning(generation)) return ScrollOutcome.CANCELLED

        val root = rootProvider() ?: return ScrollOutcome.FAILED
        if (!ReelsDetector.isFacebookReels(root)) return ScrollOutcome.FAILED
        if (ReelsDetector.isCommentComposerVisible(root)) return ScrollOutcome.COMMENTS_OPEN

        val before = ReelsDetector.reelTokens(root)
        if (before.isEmpty()) return ScrollOutcome.FAILED

        val scrollable = ReelsDetector.findScrollable(root)
        if (scrollable != null && isUsableScrollable(scrollable)) {
            val outcome = tryNodeScroll(generation, scrollable, before)
            if (outcome != null) return outcome
        }

        return gestureFallback(generation, before)
    }

    private suspend fun tryNodeScroll(
        generation: Long,
        node: AccessibilityNodeInfo,
        before: Set<String>,
    ): ScrollOutcome? {
        if (!isRunning(generation)) return ScrollOutcome.CANCELLED
        val currentRoot = rootProvider() ?: return ScrollOutcome.FAILED
        if (ReelsDetector.isCommentComposerVisible(currentRoot)) return ScrollOutcome.COMMENTS_OPEN

        if (!safeScrollForward(node)) return null

        return when (awaitReelChange(generation, before)) {
            ChangeOutcome.CHANGED -> ScrollOutcome.SUCCESS
            ChangeOutcome.COMMENTS_OPEN -> ScrollOutcome.COMMENTS_OPEN
            ChangeOutcome.STOPPED -> ScrollOutcome.CANCELLED
            ChangeOutcome.UNCHANGED -> null
        }
    }

    private suspend fun gestureFallback(
        generation: Long,
        before: Set<String>,
    ): ScrollOutcome {
        if (!isRunning(generation)) return ScrollOutcome.CANCELLED
        val root = rootProvider() ?: return ScrollOutcome.FAILED
        if (!ReelsDetector.isFacebookReels(root)) return ScrollOutcome.FAILED
        if (ReelsDetector.isCommentComposerVisible(root)) return ScrollOutcome.COMMENTS_OPEN

        val baseline = ReelsDetector.reelTokens(root).ifEmpty { before }
        val accepted = try {
            swipeDispatcher()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            false
        }
        if (!accepted) return ScrollOutcome.FAILED

        return when (awaitReelChange(generation, baseline)) {
            ChangeOutcome.CHANGED -> ScrollOutcome.SUCCESS
            ChangeOutcome.COMMENTS_OPEN -> ScrollOutcome.COMMENTS_OPEN
            ChangeOutcome.STOPPED -> ScrollOutcome.CANCELLED
            ChangeOutcome.UNCHANGED -> ScrollOutcome.FAILED
        }
    }

    private suspend fun awaitReelChange(
        generation: Long,
        before: Set<String>,
    ): ChangeOutcome {
        var remaining = settleTimeoutMs
        while (true) {
            if (!AutomationController.isGenerationCurrent(generation)) {
                return ChangeOutcome.STOPPED
            }
            when (AutomationController.status.value) {
                AutomationStatus.IDLE -> return ChangeOutcome.STOPPED
                AutomationStatus.PAUSED -> {
                    delay(minOf(pollIntervalMs, PAUSE_POLL_MS))
                    continue
                }
                AutomationStatus.RUNNING -> Unit
            }

            val root = rootProvider()
            if (root != null && ReelsDetector.isFacebookReels(root)) {
                if (ReelsDetector.isCommentComposerVisible(root)) {
                    return ChangeOutcome.COMMENTS_OPEN
                }
                val after = ReelsDetector.reelTokens(root)
                if (after.isNotEmpty() && !ReelSignature.isSameReel(before, after)) {
                    return ChangeOutcome.CHANGED
                }
            }

            if (remaining <= 0L) return ChangeOutcome.UNCHANGED
            val step = minOf(pollIntervalMs, remaining)
            delay(step)
            remaining -= step
        }
    }

    private fun isUsableScrollable(node: AccessibilityNodeInfo): Boolean = try {
        val rect = Rect().also { node.getBoundsInScreen(it) }
        node.packageName?.toString() == ReelsDetector.FACEBOOK_PACKAGE &&
            node.isScrollable &&
            node.isVisibleToUser &&
            node.isEnabled &&
            !rect.isEmpty
    } catch (throwable: Throwable) {
        false
    }

    private fun safeScrollForward(node: AccessibilityNodeInfo): Boolean = try {
        node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    } catch (throwable: Throwable) {
        false
    }

    private fun isRunning(generation: Long): Boolean =
        AutomationController.isGenerationCurrent(generation) &&
            AutomationController.status.value == AutomationStatus.RUNNING

    private enum class ChangeOutcome { CHANGED, UNCHANGED, STOPPED, COMMENTS_OPEN }

    private companion object {
        const val PAUSE_POLL_MS = 50L
    }
}
