package com.fsck.k9.ui.subscription

import android.net.Uri
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.helper.MailTo
import com.fsck.k9.mail.Address
import com.fsck.k9.mail.internet.AddressHeaderBuilder
import com.fsck.k9.mail.internet.MimeMessage
import com.fsck.k9.mail.internet.MimeMessageHelper
import com.fsck.k9.mail.internet.TextBody
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.feature.account.AccountIdFactory
import net.thunderbird.feature.mail.message.subscription.UnsubscribeMethod
import net.thunderbird.feature.mail.message.subscription.UnsubscribeOutcome
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Executes the selected unsubscribe method. `mailto:` is sent from the default identity of the account; a plain page
 * is returned to the caller so the UI opens it only after the user confirms.
 */
class LegacyUnsubscribeSender(
    private val accountManager: LegacyAccountManager,
    private val messagingController: MessagingController,
    private val okHttpClient: OkHttpClient = defaultHttpClient(),
) : UnsubscribeSender {

    override suspend fun send(accountId: String, method: UnsubscribeMethod): UnsubscribeOutcome =
        withContext(Dispatchers.IO) {
            when (method) {
                is UnsubscribeMethod.OneClick -> sendOneClick(method.url)
                is UnsubscribeMethod.Mailto -> sendMail(accountId, method.uri)
                is UnsubscribeMethod.Link -> UnsubscribeOutcome.OpenLink(method.url)
            }
        }

    private fun sendOneClick(url: String): UnsubscribeOutcome {
        val body = ONE_CLICK_BODY.toRequestBody(FORM_MEDIA_TYPE)
        val request = runCatching {
            Request.Builder()
                .url(url)
                .post(body)
                .header("Content-Type", FORM_CONTENT_TYPE)
                .build()
        }.getOrNull() ?: return UnsubscribeOutcome.Failed

        return runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) UnsubscribeOutcome.Done else UnsubscribeOutcome.Failed
            }
        }.getOrDefault(UnsubscribeOutcome.Failed)
    }

    @Suppress("ReturnCount")
    private fun sendMail(accountId: String, mailtoUri: String): UnsubscribeOutcome {
        return runCatching {
            val account = accountManager.findById(AccountIdFactory.of(accountId)) ?: return UnsubscribeOutcome.Failed
            val identity = account.identities.firstOrNull { it.email != null } ?: return UnsubscribeOutcome.Failed
            val identityEmail = identity.email ?: return UnsubscribeOutcome.Failed
            val mailTo = MailTo.parse(Uri.parse(mailtoUri))
            val subject = mailTo.subject?.takeIf { it.isNotBlank() } ?: DEFAULT_SUBJECT
            val body = mailTo.body?.takeIf { it.isNotBlank() } ?: DEFAULT_BODY

            val message = MimeMessage.create()
            MimeMessageHelper.setBody(message, TextBody(body))
            message.subject = subject
            message.setFrom(Address(identityEmail, identity.name))
            message.setHeader("To", AddressHeaderBuilder.createHeaderValue(mailTo.to))
            if (mailTo.cc.isNotEmpty()) {
                message.setHeader("Cc", AddressHeaderBuilder.createHeaderValue(mailTo.cc))
            }
            val now = Date()
            message.addSentDate(now, false)
            message.internalDate = now
            message.setFlag(Flag.X_DOWNLOADED_FULL, true)

            messagingController.sendMessageBlocking(account.id, message)
            UnsubscribeOutcome.Done
        }.getOrDefault(UnsubscribeOutcome.Failed)
    }

    private companion object {
        const val ONE_CLICK_BODY = "List-Unsubscribe=One-Click"
        const val FORM_CONTENT_TYPE = "application/x-www-form-urlencoded"
        const val DEFAULT_SUBJECT = "unsubscribe"
        const val DEFAULT_BODY = "Please unsubscribe me from this mailing list."
        val FORM_MEDIA_TYPE = FORM_CONTENT_TYPE.toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
