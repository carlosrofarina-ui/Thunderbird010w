package net.thunderbird.feature.ai.contact

import android.graphics.Bitmap
import androidx.compose.runtime.Composable

/**
 * The "Contact" bottom sheet opened from the sender avatar in the message view: who the person is, the history with
 * them and, on request, an AI summary of the relationship.
 */
interface AiContactPanel {
    /**
     * @param logo the logo of the sender's organisation, or `null` when there is none.
     * @param onCompose writes a new message to the contact.
     * @param onSearch lists every message to or from the contact.
     * @param onAddToContacts opens the system "add contact" screen with the address filled in.
     */
    @Composable
    @Suppress("LongParameterList")
    fun Content(
        address: String,
        displayName: String,
        logo: Bitmap?,
        onDismiss: () -> Unit,
        onCompose: () -> Unit,
        onSearch: () -> Unit,
        onAddToContacts: () -> Unit,
    )
}
