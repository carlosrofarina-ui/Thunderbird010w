package com.fsck.k9.notification

import androidx.core.app.NotificationCompat
import app.k9mail.legacy.message.controller.MessageReference

/**
 * Lets other modules add actions to the notification of a single new message, e.g. "Summarize" from the AI
 * feature. The actions are shown first; Android shows at most three actions, so the built-in ones are cut to make
 * room.
 */
fun interface NotificationExtraActionProvider {
    fun createActions(notificationId: Int, messageReference: MessageReference): List<NotificationCompat.Action>

    companion object {
        val None = NotificationExtraActionProvider { _, _ -> emptyList() }
    }
}
