package net.thunderbird.feature.mail.message.senderlogo

import android.graphics.Bitmap

/**
 * Finds the logo of the organisation behind a sender address, taken from the icons published on the website of the
 * sender's domain. Addresses of free email providers (Gmail, Outlook.com, …) never get a logo.
 */
interface SenderLogoProvider {
    /**
     * Returns a square bitmap of [sizeInPx] with the logo centered on a white background, or `null` if there is no
     * logo or the feature is disabled.
     *
     * Blocking: may access the network and the disk. Never call it on the main thread.
     */
    fun loadLogo(emailAddress: String, sizeInPx: Int): Bitmap?
}
