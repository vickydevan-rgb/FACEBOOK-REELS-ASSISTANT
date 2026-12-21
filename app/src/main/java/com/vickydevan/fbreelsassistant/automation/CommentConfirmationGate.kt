package com.vickydevan.fbreelsassistant.automation

import android.content.Context
import com.vickydevan.fbreelsassistant.util.NotificationHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Bridges the accessibility service and the confirmation notification.
 *
 * The service suspends until the user taps "Send" or "Cancel" (or the timeout
 * expires). STOP completes the pending decision with `false`, so nothing is
 * ever sent after the user stopped the automation.
 */
object CommentConfirmationGate {

    private const val TIMEOUT_MS = 90_000L

    private val lock = Any()
    private var pending: CompletableDeferred<Boolean>? = null

    fun approve() = complete(true)

    fun reject() = complete(false)

    /** Called on STOP: resolves any waiter with "do not send". */
    fun cancelPending() = complete(false)

    private fun complete(value: Boolean) {
        val deferred = synchronized(lock) {
            pending.also { pending = null }
        }
        deferred?.complete(value)
    }

    suspend fun awaitDecision(context: Context, commentText: String): Boolean {
        if (!NotificationHelper.canPostNotifications(context)) {
            AutomationLog.warn("Izin notifikasi tidak aktif - konfirmasi komentar dilewati")
            return false
        }

        val deferred = CompletableDeferred<Boolean>()
        synchronized(lock) { pending = deferred }

        NotificationHelper.showCommentConfirmation(context, commentText)
        return try {
            withTimeoutOrNull(TIMEOUT_MS) { deferred.await() } ?: false
        } finally {
            synchronized(lock) {
                if (pending === deferred) pending = null
            }
            NotificationHelper.cancelCommentConfirmation(context)
        }
    }
}
