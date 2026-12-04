package com.fsck.k9.ui.messageview

interface MessageHeaderClickListener {
    fun onParticipantsContainerClick()
    /** Returns `false` when the contact panel is not available, so the click opens the message details instead. */
    fun onContactClick(address: String, displayName: String): Boolean
    fun onMenuItemClick(itemId: Int)
    fun onViewAllAttachmentsClick()
}
