package net.thunderbird.feature.mail.message.phishing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme

/** Discreet warning with the short list of reasons why the message may be a scam. */
@Suppress("UnstableCollections")
@Composable
fun PhishingAlertCard(
    reasons: List<PhishingReason>,
    modifier: Modifier = Modifier,
) {
    CardOutlined(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.message_phishing_title))
            reasons.forEach { reason ->
                TextBodyMedium(text = "• " + reasonText(reason))
            }
            TextBodyMedium(text = stringResource(R.string.message_phishing_advice))
        }
    }
}

@Composable
private fun reasonText(reason: PhishingReason): String = when (reason) {
    is PhishingReason.DisplayNameMismatch ->
        stringResource(R.string.message_phishing_reason_display_name, reason.shown, reason.actual)

    is PhishingReason.LinkTextMismatch ->
        stringResource(R.string.message_phishing_reason_link_text, reason.shown, reason.actual)

    is PhishingReason.ReplyToMismatch ->
        stringResource(R.string.message_phishing_reason_reply_to, reason.replyTo, reason.from)

    is PhishingReason.CredentialsLink -> stringResource(R.string.message_phishing_reason_credentials, reason.host)

    is PhishingReason.IpAddressLink -> stringResource(R.string.message_phishing_reason_ip, reason.host)

    is PhishingReason.PunycodeLink -> stringResource(R.string.message_phishing_reason_punycode, reason.host)
}
