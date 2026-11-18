package net.thunderbird.feature.ai.internal.calendar

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import java.time.ZoneId
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Effect
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Event
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Notice
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import org.koin.compose.viewmodel.koinViewModel

/**
 * "Add to calendar": the AI finds the next date in the message and the calendar app opens pre-filled with it. The
 * calendar app does the saving, so MandAI needs no calendar permission and the user picks the calendar there.
 */
@Composable
internal fun AiCalendarAction(
    accountId: String,
    messageKey: String,
    subject: String?,
    textProvider: () -> String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel: AiCalendarContract.ViewModel = koinViewModel<AiCalendarViewModel>(key = "calendar-$messageKey")
    lateinit var dispatchEvent: (Event) -> Unit
    val (stateHolder, dispatch) = viewModel.observe { effect ->
        when (effect) {
            is Effect.OpenCalendar -> if (!openCalendar(context, effect.event, effect.description)) {
                dispatchEvent(Event.OnCalendarAppMissing)
            }
        }
    }
    dispatchEvent = dispatch
    val state = stateHolder.value
    if (!state.isAvailable) return

    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier.padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half),
    ) {
        ButtonOutlined(
            text = stringResource(
                if (state.isWorking) R.string.ai_internal_calendar_working else R.string.ai_internal_calendar_action,
            ),
            onClick = { dispatch(Event.OnAddToCalendarClick(accountId, subject, textProvider)) },
            enabled = !state.isWorking,
            icon = ImageVector.vectorResource(R.drawable.ai_internal_ic_calendar),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(AiCalendarTestTags.ADD),
        )
        state.notice?.let { notice ->
            TextBodyMedium(
                text = when (notice) {
                    Notice.NotFound -> stringResource(R.string.ai_internal_calendar_not_found)
                    Notice.NoCalendarApp -> stringResource(R.string.ai_internal_calendar_no_app)
                    is Notice.Failed -> aiErrorMessage(notice.error)
                },
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { dispatch(Event.OnConsentAccept) },
            onDismissRequest = { dispatch(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { dispatch(Event.OnConsentDecline) },
        )
    }
}

/** Opens the calendar app's "new event" screen pre-filled. Returns `false` if no calendar app can handle it. */
private fun openCalendar(context: Context, event: ExtractedEvent, description: String?): Boolean {
    val zone = ZoneId.systemDefault()
    val intent = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, event.title)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.start.atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end.atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, event.isAllDay)
    event.location?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
    description?.takeIf { it.isNotBlank() }?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }

    return try {
        context.startActivity(intent)
        true
    } catch (expected: ActivityNotFoundException) {
        // No calendar app on the device; the caller shows a notice instead.
        false
    }
}

internal object AiCalendarTestTags {
    const val ADD = "AiCalendarAdd"
}
