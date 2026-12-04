package com.fsck.k9.ui.contact

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.feature.ai.contact.AiContactPanel
import net.thunderbird.feature.mail.message.senderlogo.SenderLogoProvider
import net.thunderbird.feature.search.legacy.LocalMessageSearch
import net.thunderbird.feature.search.legacy.api.MessageSearchField
import net.thunderbird.feature.search.legacy.api.SearchAttribute
import net.thunderbird.feature.search.legacy.api.SearchCondition
import org.koin.compose.koinInject

/** The sender whose "Contact" panel is open. */
data class ContactTarget(val address: String, val displayName: String, val accountId: String)

/** Shows the AI module's contact panel and carries out its quick actions. */
@Composable
fun ContactPanelHost(target: ContactTarget, context: Context, onDismiss: () -> Unit) {
    val logoProvider = koinInject<SenderLogoProvider>()
    val logo by produceState<android.graphics.Bitmap?>(initialValue = null, target.address) {
        value = withContext(Dispatchers.IO) {
            runCatching { logoProvider.loadLogo(target.address, LOGO_SIZE) }.getOrNull()
        }
    }
    koinInject<AiContactPanel>().Content(
        address = target.address,
        displayName = target.displayName,
        logo = logo,
        onDismiss = onDismiss,
        onCompose = {
            onDismiss()
            context.startActivity(composeIntent(context, target))
        },
        onSearch = {
            onDismiss()
            MessageHomeActivity.actionDisplaySearch(
                context = context,
                search = searchFor(target.address),
                noThreading = true,
                newTask = false,
            )
        },
        onAddToContacts = {
            onDismiss()
            context.startActivity(addToContactsIntent(target))
        },
    )
}

private const val LOGO_SIZE = 128

internal fun composeIntent(context: Context, target: ContactTarget): Intent =
    Intent(context, MessageCompose::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.fromParts("mailto", target.address, null)
        putExtra(MessageCompose.EXTRA_ACCOUNT, target.accountId)
    }

/** Needs no permission: the system contacts app shows the form with the data filled in. */
internal fun addToContactsIntent(target: ContactTarget): Intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
    type = ContactsContract.RawContacts.CONTENT_TYPE
    putExtra(ContactsContract.Intents.Insert.EMAIL, target.address)
    if (target.displayName.isNotBlank() && target.displayName != target.address) {
        putExtra(ContactsContract.Intents.Insert.NAME, target.displayName)
    }
}

/** Every message sent by or to [address], in all accounts. */
internal fun searchFor(address: String): LocalMessageSearch = LocalMessageSearch().apply {
    isManualSearch = true
    listOf(MessageSearchField.SENDER, MessageSearchField.TO, MessageSearchField.CC, MessageSearchField.BCC)
        .forEach { field -> or(SearchCondition(field, SearchAttribute.CONTAINS, address)) }
}
