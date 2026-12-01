package net.thunderbird.feature.widget.mandai

import app.k9mail.legacy.message.controller.SimpleMessagingListener
import com.fsck.k9.mail.Message
import net.thunderbird.feature.account.AccountId

/**
 * Refreshes the widget when new mail arrives or the mailbox changes. The update only reads local data.
 */
class MandaiWidgetUpdateListener internal constructor(
    private val updater: MandaiWidgetUpdater,
) : SimpleMessagingListener() {

    override fun synchronizeMailboxNewMessage(accountId: AccountId, folderServerId: String, message: Message) {
        updater.requestUpdate()
    }

    override fun synchronizeMailboxRemovedMessage(
        accountId: AccountId,
        folderServerId: String,
        messageServerId: String,
    ) {
        updater.requestUpdate()
    }

    override fun folderStatusChanged(accountId: AccountId, folderId: Long) {
        updater.requestUpdate()
    }
}
