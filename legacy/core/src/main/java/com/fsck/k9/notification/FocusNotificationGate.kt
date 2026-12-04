package com.fsck.k9.notification

import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.mailstore.LocalMessage
import net.thunderbird.feature.account.AccountId

/**
 * Optional hook of the focus mode. While focus is active the implementation holds the notification of a new
 * message (and later lets an urgent one through by calling the notification controller itself).
 */
interface FocusNotificationGate {
    /** Returns true when the notification of [message] must not be created now. */
    fun shouldHold(accountId: AccountId, message: LocalMessage): Boolean

    /** The message was read, moved or deleted, so it no longer counts as held. */
    fun onMessageRemoved(accountId: AccountId, messageReference: MessageReference)

    companion object {
        val None = object : FocusNotificationGate {
            override fun shouldHold(accountId: AccountId, message: LocalMessage): Boolean = false

            override fun onMessageRemoved(accountId: AccountId, messageReference: MessageReference) = Unit
        }
    }
}
