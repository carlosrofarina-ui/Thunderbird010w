package com.fsck.k9.ui.focus

import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.mailstore.LocalMessage
import com.fsck.k9.notification.FocusNotificationGate
import com.fsck.k9.notification.NotificationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusDecision
import net.thunderbird.feature.focus.FocusPolicy
import net.thunderbird.feature.focus.FocusStore
import net.thunderbird.feature.focus.FocusUrgencyClassifier
import net.thunderbird.feature.focus.HeldMessage

/**
 * Holds the notification of a new message while focus is active, unless the sender is a VIP. A held message is
 * recorded for the exit summary and, in the background, sent to the AI to check for urgency (sender, subject and a
 * short snippet only). If it is urgent, its notification is created then.
 *
 * Reminders of the automatic calendar and follow-ups use their own channels and never come through here.
 */
internal class DefaultFocusNotificationGate(
    private val featureFlagProvider: FeatureFlagProvider,
    private val controller: FocusController,
    private val store: FocusStore,
    private val classifier: FocusUrgencyClassifier,
    private val exitNotifier: FocusExitNotifier,
    private val notificationController: Lazy<NotificationController>,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) : FocusNotificationGate {

    @Suppress("ReturnCount")
    override fun shouldHold(accountId: AccountId, message: LocalMessage): Boolean {
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.FOCUS_MODE).isEnabled()) return false

        val now = clock()
        val (active, vips) = runBlocking { controller.isActive(now) to store.get().vips }
        if (!active) {
            scope.launch { exitNotifier.notifyIfEnded(now) }
            return false
        }

        val sender = message.from?.firstOrNull()
        val address = sender?.address.orEmpty()
        if (FocusPolicy.decide(address, vips, focusActive = true) == FocusDecision.Deliver) return false

        val reference = message.makeMessageReference()
        scope.launch { holdAndClassify(accountId, message, reference, address, sender?.personal.orEmpty(), now) }
        return true
    }

    override fun onMessageRemoved(accountId: AccountId, messageReference: MessageReference) {
        scope.launch { controller.removeHeld(accountId.toString(), messageReference.toIdentityString()) }
    }

    private suspend fun holdAndClassify(
        accountId: AccountId,
        message: LocalMessage,
        reference: MessageReference,
        address: String,
        name: String,
        now: Long,
    ) {
        val account = accountId.toString()
        val id = reference.toIdentityString()
        controller.addHeld(HeldMessage(account, id, address, receivedAtMillis = now))

        val urgent = runCatching {
            classifier.isUrgent(account, name, address, message.subject.orEmpty(), message.preview.orEmpty())
        }.getOrDefault(false)

        if (urgent && controller.isActive(clock())) {
            controller.markUrgent(account, id)
            notificationController.value.addNewMailNotification(accountId, message, silent = false)
        }
    }
}
