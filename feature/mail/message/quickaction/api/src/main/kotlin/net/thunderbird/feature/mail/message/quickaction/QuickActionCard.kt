package net.thunderbird.feature.mail.message.quickaction

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilledTonal
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme

/** Card with a button that opens the main link of a system e-mail in the browser. */
@Composable
fun QuickActionCard(
    action: PrimaryAction,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    CardOutlined(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.message_quickaction_title))
            ButtonFilledTonal(
                text = stringResource(R.string.message_quickaction_open, action.label),
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.url))
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                    try {
                        context.startActivity(intent)
                    } catch (expected: ActivityNotFoundException) {
                        Toast.makeText(context, R.string.message_quickaction_no_browser, Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }
}
