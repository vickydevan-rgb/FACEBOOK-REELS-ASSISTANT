package com.vickydevan.fbreelsassistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
    private var loopJob: Job? = null
    private var collectorJob: Job? = null
    private var lastNotice: String? = null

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
        CommentConfirmationGate.cancelPending()
        NotificationHelper.cancelCommentConfirmation(service)
    }

    private fun stopLoop() {
        loopJob?.cancel()
        loopJob = null
        lastNotice = null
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
                    delayWhileRunning(TICK_MS, generation)
                }
            } finally {
                AutomationLog.info("Loop otomatisasi selesai")
            }
        }
    }

    private suspend fun runCycle(generation: Long) {
        val settings = settingsRepository.settings.value
        val root = service.rootInActiveWindow
        if (root == null || !ReelsDetector.isFacebookReels(root)) {
            notice("Menunggu layar Facebook Reels...")
            return
        }
        lastNotice = null

        if (ReelsDetector.isCommentComposerVisible(root)) {
            notice("Kolom komentar terbuka - menunggu tindakan pengguna")
            return
        }

        val tokens = ReelsDetector.reelTokens(root)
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
            if (!scrollForward()) notice("Tidak dapat menggulir Reel")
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

    private fun scrollForward(): Boolean {
        val root = service.rootInActiveWindow ?: return false
        if (!isFacebookReelsWindow(root)) return false
        val scrollable = ReelsDetector.findScrollable(root)
        if (scrollable != null &&
            scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        ) {
            return true
        }
        return swipeUp()
    }

    /**
     * Fallback only. Node based scrolling is the primary method; a gesture is
     * used when Facebook exposes no scrollable node.
     */
    private fun swipeUp(): Boolean {
        val metrics = service.resources.displayMetrics
        val width = metrics.widthPixels.toFloat()
        val height = metrics.heightPixels.toFloat()
        val path = Path().apply {
            moveTo(width / 2f, height * 0.75f)
            lineTo(width / 2f, height * 0.30f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 350))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }

    private fun notice(message: String) {
        if (lastNotice == message) return
        lastNotice = message
        AutomationLog.info(message)
    }

    private fun isFacebookReelsWindow(node: AccessibilityNodeInfo): Boolean =
        node.packageName?.toString() == ReelsDetector.FACEBOOK_PACKAGE

    private companion object {
        const val TICK_MS = 1_000L
        const val PAUSE_POLL_MS = 250L
        const val STEP_MS = 100L
        const val NODE_POLL_MS = 300L
        const val COMPOSER_TIMEOUT_MS = 6_000L
        const val SEND_TIMEOUT_MS = 4_000L
        const val PICKER_TIMEOUT_MS = 6_000L
        const val PICKER_CONFIRM_TIMEOUT_MS = 3_000L
    }
}
