package net.thunderbird.feature.mail.message.invite

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilledTonal
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme

/** Shows a meeting invitation found in the message, with a button that adds it to the calendar app. */
@Composable
fun InviteCard(
    invite: CalendarInvite,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    CardOutlined(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.message_invite_title, invite.summary))
            TextBodyMedium(text = formatWhen(invite))
            invite.location?.let { TextBodyMedium(text = stringResource(R.string.message_invite_location, it)) }
            invite.organizer?.let { TextBodyMedium(text = stringResource(R.string.message_invite_organizer, it)) }
            ButtonFilledTonal(
                text = stringResource(R.string.message_invite_add),
                onClick = {
                    if (!CalendarIntents.insertEvent(context, invite)) {
                        Toast.makeText(context, R.string.message_invite_no_calendar_app, Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }
}

private fun formatWhen(invite: CalendarInvite): String {
    return if (invite.isAllDay) {
        val lastDay = invite.end.toLocalDate().minusDays(1)
        val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        val first = dateFormat.format(invite.start.toLocalDate())
        if (lastDay.isAfter(invite.start.toLocalDate())) "$first – ${dateFormat.format(lastDay)}" else first
    } else {
        val dateTimeFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val endText = if (invite.end.toLocalDate() == invite.start.toLocalDate()) {
            timeFormat.format(invite.end)
        } else {
            dateTimeFormat.format(invite.end)
        }
        "${dateTimeFormat.format(invite.start)} – $endText"
    }
}

/** Opens the calendar app's "new event" screen pre-filled; the calendar app does the saving. */
object CalendarIntents {
    fun insertEvent(context: Context, invite: CalendarInvite): Boolean {
        val zone = ZoneId.systemDefault()
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, invite.summary)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, invite.start.atZone(zone).toInstant().toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, invite.end.atZone(zone).toInstant().toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, invite.isAllDay)
        invite.location?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        invite.description?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }

        return try {
            context.startActivity(intent)
            true
        } catch (expected: ActivityNotFoundException) {
            // No calendar app installed: the caller shows a message instead.
            false
        }
    }
}
