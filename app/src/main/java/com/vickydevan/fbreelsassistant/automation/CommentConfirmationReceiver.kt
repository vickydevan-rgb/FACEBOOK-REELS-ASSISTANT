package com.vickydevan.fbreelsassistant.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vickydevan.fbreelsassistant.util.NotificationHelper

/** Receives the "Send" / "Cancel" actions of the comment confirmation notification. */
class CommentConfirmationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            ACTION_CONFIRM -> CommentConfirmationGate.approve()
            ACTION_CANCEL -> CommentConfirmationGate.reject()
        }
        NotificationHelper.cancelCommentConfirmation(context)
    }

    companion object {
        const val ACTION_CONFIRM = "com.vickydevan.fbreelsassistant.action.CONFIRM_COMMENT"
        const val ACTION_CANCEL = "com.vickydevan.fbreelsassistant.action.CANCEL_COMMENT"
    }
}
