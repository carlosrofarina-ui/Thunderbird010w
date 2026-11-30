package com.fsck.k9.ui.autocalendar

import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.crypto.MessageCryptoStructureDetector
import com.fsck.k9.message.extractors.MessageFulltextCreator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.feature.mail.message.autocalendar.BillMessage
import net.thunderbird.feature.mail.message.autocalendar.BillMessageLoad
import net.thunderbird.feature.mail.message.autocalendar.BillMessageSource

/**
 * Loads the body of a message from the local database. Encrypted and signed messages are reported as protected and
 * their text is never read.
 */
class LegacyBillMessageSource(
    private val messagingController: MessagingController,
) : BillMessageSource {

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    override suspend fun load(accountUuid: String, messageId: String): BillMessageLoad = withContext(Dispatchers.IO) {
        val reference = MessageReference.parse(messageId) ?: return@withContext BillMessageLoad.Unavailable
        try {
            val message = messagingController.loadMessage(reference.accountId, reference.folderId, reference.uid)
            if (MessageCryptoStructureDetector.findPrimaryEncryptedOrSignedPart(message, mutableListOf()) != null) {
                return@withContext BillMessageLoad.Protected
            }
            val text = MessageFulltextCreator.newInstance().createFulltext(message)?.trim()
            if (text.isNullOrEmpty()) {
                BillMessageLoad.Unavailable
            } else {
                val sender = message.from.firstOrNull()
                BillMessageLoad.Loaded(
                    BillMessage(
                        sender = sender?.let { it.personal?.takeIf { name -> name.isNotBlank() } ?: it.address }
                            .orEmpty(),
                        subject = message.subject.orEmpty(),
                        text = text,
                    ),
                )
            }
        } catch (e: Exception) {
            BillMessageLoad.Unavailable
        }
    }
}
