package net.thunderbird.feature.ai.share

import android.content.Intent

/**
 * Builds the "share to WhatsApp" intent.
 *
 * The package is set explicitly so the send goes to WhatsApp instead of opening a generic share sheet. Callers must
 * handle [android.content.ActivityNotFoundException] when WhatsApp is not installed.
 */
object WhatsAppShare {
    const val WHATSAPP_PACKAGE = "com.whatsapp"

    fun createIntent(text: String): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        setPackage(WHATSAPP_PACKAGE)
    }
}
