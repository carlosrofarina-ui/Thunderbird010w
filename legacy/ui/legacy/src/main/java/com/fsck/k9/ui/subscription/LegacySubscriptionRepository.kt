package com.fsck.k9.ui.subscription

import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.mail.Header
import com.fsck.k9.mailstore.MessageColumns
import com.fsck.k9.mailstore.MessageRepository
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.account.AccountIdFactory
import net.thunderbird.feature.mail.message.subscription.ListUnsubscribeParser
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey
import net.thunderbird.feature.mail.message.subscription.SubscriptionMessage
import net.thunderbird.feature.mail.message.subscription.SubscriptionRepository
import net.thunderbird.feature.mail.message.subscription.SubscriptionSender
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod

/**
 * Reads mailing-list senders from the Inbox of every account. Only local headers are read; no message body is touched.
 */
class LegacySubscriptionRepository(
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
    private val messageRepository: MessageRepository,
    private val messagingController: MessagingController,
    private val historyStore: SubscriptionHistoryStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : SubscriptionRepository {

    private val referencesBySender = ConcurrentHashMap<String, List<MessageReference>>()

    override suspend fun findSenders(): List<SubscriptionSender> = withContext(Dispatchers.IO) {
        referencesBySender.clear()
        val since = clock() - LOOK_BACK_MILLIS
        val cancelledKeys = historyStore.all().map { it.key }.toSet()

        accountManager.findAll()
            .flatMap { account -> findSenders(account, since, cancelledKeys) }
            .sortedWith(
                compareByDescending<SubscriptionSender> { it.messageCount }
                    .thenByDescending { it.lastMessageDateMillis },
            )
            .take(MAX_SENDERS)
    }

    override suspend fun moveSenderMessagesToTrash(accountId: String, address: String) = withContext(Dispatchers.IO) {
        val account = runCatching { accountManager.findById(AccountIdFactory.of(accountId)) }.getOrNull() ?: return@withContext
        val trashFolderId = account.trashFolderId ?: return@withContext
        val references = referencesBySender[SubscriptionKey.of(accountId, address)].orEmpty()

        references.groupBy { it.folderId }.forEach { (folderId, folderReferences) ->
            runCatching {
                messagingController.moveMessages(account.id, folderId, folderReferences, trashFolderId)
            }
        }
    }

    private fun findSenders(
        account: LegacyAccount,
        since: Long,
        cancelledKeys: Set<String>,
    ): List<SubscriptionSender> {
        val inboxFolderId = account.inboxFolderId ?: return emptyList()

        val loaded = runCatching {
            messageListRepository.getMessages(
                accountId = account.id,
                selection = "${MessageColumns.FOLDER_ID} = ?",
                selectionArgs = arrayOf(inboxFolderId.toString()),
                sortOrder = "${MessageColumns.DATE} DESC, ${MessageColumns.ID} DESC LIMIT $MAX_MESSAGES_PER_ACCOUNT",
            ) { message ->
                val from = message.fromAddresses.firstOrNull()
                LoadedMessage(
                    sender = SubscriptionMessage(
                        key = MessageReference(account.id, message.folderId, message.messageServerId)
                            .toIdentityString(),
                        accountId = account.id.toString(),
                        address = from?.address.orEmpty(),
                        name = from?.personal,
                        dateMillis = message.messageDate,
                    ),
                    reference = MessageReference(account.id, message.folderId, message.messageServerId),
                )
            }
        }.getOrDefault(emptyList())

        val allByAddress = loaded
            .filter { it.sender.address.isNotBlank() }
            .groupBy { it.sender.address.lowercase() }
        val recentByAddress = allByAddress.mapValues { (_, messages) ->
            messages.filter { it.sender.dateMillis >= since }
        }.filterValues { it.isNotEmpty() }

        return recentByAddress.entries
            .sortedByDescending { it.value.size }
            .take(MAX_HEADER_LOOKUPS)
            .mapNotNull { (address, recent) ->
                val key = SubscriptionKey.of(account.id.toString(), address)
                if (key in cancelledKeys) return@mapNotNull null

                val latest = recent.maxBy { it.sender.dateMillis }
                val method = runCatching {
                    SubscriptionHeaders.methodOf(messageRepository.getHeaders(latest.reference))
                }.getOrNull() ?: return@mapNotNull null

                referencesBySender[key] = allByAddress[address].orEmpty().map { it.reference }
                SubscriptionSender(
                    accountId = account.id.toString(),
                    address = address,
                    name = latest.sender.name?.takeIf { it.isNotBlank() },
                    messageCount = recent.size,
                    lastMessageDateMillis = latest.sender.dateMillis,
                    method = method,
                )
            }
    }

    private data class LoadedMessage(
        val sender: SubscriptionMessage,
        val reference: MessageReference,
    )

    private companion object {
        const val LOOK_BACK_MILLIS = 30L * 24 * 60 * 60 * 1000
        const val MAX_MESSAGES_PER_ACCOUNT = 1000
        const val MAX_HEADER_LOOKUPS = 80
        const val MAX_SENDERS = 100
    }
}

internal object SubscriptionHeaders {
    private const val LIST_UNSUBSCRIBE = "List-Unsubscribe"
    private const val LIST_UNSUBSCRIBE_POST = "List-Unsubscribe-Post"

    fun methodOf(headers: List<Header>): UnsubscribeMethod? = ListUnsubscribeParser.parse(
        listUnsubscribe = headers.valuesOf(LIST_UNSUBSCRIBE),
        listUnsubscribePost = headers.valuesOf(LIST_UNSUBSCRIBE_POST),
    )

    private fun List<Header>.valuesOf(name: String): List<String> = filter { it.name.equals(name, ignoreCase = true) }
        .map { it.value }
}
