@file:Suppress("TooManyFunctions")

package net.thunderbird.feature.widget.mandai.ui

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.k9mail.feature.launcher.FeatureLauncherActivity
import app.k9mail.feature.launcher.FeatureLauncherTarget
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import java.text.DateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import net.thunderbird.feature.widget.mandai.Greeting
import net.thunderbird.feature.widget.mandai.MandaiWidgetSnapshot
import net.thunderbird.feature.widget.mandai.R
import net.thunderbird.feature.widget.mandai.WidgetMeeting
import net.thunderbird.feature.widget.mandai.WidgetTask

private const val EXPANDED_HEIGHT_DP = 180
private const val BRAND_BLUE_DAY_COLOR = 0xFF0F48A1
private const val BRAND_BLUE_NIGHT_COLOR = 0xFF9CC3FF
private const val BRAND_CYAN_COLOR = 0xFF00B0FE

private val BrandBlue = ColorProvider(
    day = Color(BRAND_BLUE_DAY_COLOR),
    night = Color(BRAND_BLUE_NIGHT_COLOR),
)
private val BrandCyan = ColorProvider(
    day = Color(BRAND_CYAN_COLOR),
    night = Color(BRAND_CYAN_COLOR),
)
private val ExpandedThreshold = EXPANDED_HEIGHT_DP.dp

@Composable
internal fun MandaiWidgetContent(
    snapshot: MandaiWidgetSnapshot,
    greeting: Greeting,
    today: LocalDate,
    focusLabel: String? = null,
) {
    val context = LocalContext.current
    val expanded = LocalSize.current.height >= ExpandedThreshold

    GlanceTheme(GlanceTheme.colors) {
        Column(
            GlanceModifier.fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Header(
                context = context,
                snapshot = snapshot,
                greeting = greeting,
                today = today,
                focusLabel = focusLabel,
            )
            if (snapshot.hasBriefingLine) {
                Spacer(GlanceModifier.height(4.dp))
                BriefingLine(context = context, snapshot = snapshot)
            }

            if (expanded) {
                ExpandedContent(context = context, snapshot = snapshot)
            } else {
                CompactContent(context = context, snapshot = snapshot)
            }
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun Header(
    context: Context,
    snapshot: MandaiWidgetSnapshot,
    greeting: Greeting,
    today: LocalDate,
    focusLabel: String?,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().clickable(openInboxAction(context)),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight()) {
            Text(
                text = context.getString(greetingText(greeting)),
                style = TextStyle(
                    color = BrandBlue,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = formatDate(context, today),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
                maxLines = 1,
            )
            if (focusLabel != null) {
                Text(
                    text = focusLabel,
                    style = TextStyle(
                        color = BrandCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
        Spacer(GlanceModifier.width(8.dp))
        Column(horizontalAlignment = Alignment.Horizontal.End) {
            Box(
                GlanceModifier.background(BrandCyan)
                    .cornerRadius(8.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (snapshot.importantUnreadCapped) {
                        context.getString(R.string.mandai_widget_unread_overflow, snapshot.importantUnread)
                    } else {
                        snapshot.importantUnread.toString()
                    },
                    style = TextStyle(
                        color = BrandBlue,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
            Text(
                text = context.getString(R.string.mandai_widget_unread_label),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BriefingLine(context: Context, snapshot: MandaiWidgetSnapshot) {
    Text(
        text = context.getString(
            R.string.mandai_widget_briefing_line,
            snapshot.meetings.size,
            snapshot.importantUnread,
            snapshot.tasks.size,
        ),
        style = TextStyle(
            color = GlanceTheme.colors.onSurface,
            fontSize = 12.sp,
        ),
        maxLines = 1,
        modifier = GlanceModifier.fillMaxWidth().clickable(openBriefingAction(context)),
    )
}

@Composable
private fun ExpandedContent(context: Context, snapshot: MandaiWidgetSnapshot) {
    if (snapshot.meetings.isNotEmpty()) {
        Section(title = context.getString(R.string.mandai_widget_meetings_title)) {
            snapshot.meetings.forEach { meeting ->
                MeetingRow(context = context, meeting = meeting)
            }
        }
    }
    if (snapshot.tasks.isNotEmpty()) {
        Section(title = context.getString(R.string.mandai_widget_tasks_title)) {
            snapshot.tasks.forEach { task ->
                TaskRow(context = context, task = task)
            }
        }
    }
    if (!snapshot.hasBriefingLine) {
        Text(
            text = context.getString(R.string.mandai_widget_empty),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
        )
    }
}

@Composable
private fun CompactContent(context: Context, snapshot: MandaiWidgetSnapshot) {
    val meeting = snapshot.meetings.firstOrNull()
    val task = snapshot.tasks.firstOrNull()
    when {
        meeting != null -> MeetingRow(context = context, meeting = meeting)

        task != null -> TaskRow(context = context, task = task)

        else -> Text(
            text = context.getString(R.string.mandai_widget_empty),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
        )
    }
}

@Suppress("MultipleEmitters")
@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Spacer(GlanceModifier.height(6.dp))
    Column(GlanceModifier.fillMaxWidth()) {
        Text(
            text = title,
            style = TextStyle(
                color = BrandBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        content()
    }
}

@Composable
private fun MeetingRow(context: Context, meeting: WidgetMeeting) {
    Row(
        modifier = GlanceModifier.fillMaxWidth()
            .padding(vertical = 2.dp)
            .clickable(openMeetingAction(context, meeting)),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = formatTime(context, meeting.startTime),
            style = TextStyle(color = BrandBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = meeting.title,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
    }
}

@Composable
private fun TaskRow(context: Context, task: WidgetTask) {
    Row(
        modifier = GlanceModifier.fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(6.dp)
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .clickable(openTaskAction(context, task)),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = task.description,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        task.dueDate?.let { dueDate ->
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = context.getString(R.string.mandai_widget_task_due, formatDate(context, dueDate)),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                maxLines = 1,
            )
        }
    }
}

private fun greetingText(greeting: Greeting): Int = when (greeting) {
    Greeting.Morning -> R.string.mandai_widget_greeting_morning
    Greeting.Afternoon -> R.string.mandai_widget_greeting_afternoon
    Greeting.Evening -> R.string.mandai_widget_greeting_evening
}

private fun formatDate(context: Context, today: LocalDate): String {
    val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM, locale(context))
    val date = Date.from(today.atStartOfDay(ZoneId.systemDefault()).toInstant())
    return dateFormat.format(date)
}

private fun formatTime(context: Context, time: LocalTime): String {
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern, locale(context)).format(time)
}

private fun locale(context: Context): Locale = context.resources.configuration.locales[0]

private fun openInboxAction(context: Context): Action = actionStartActivity(inboxIntent(context))

private fun openBriefingAction(context: Context): Action = actionStartActivity(
    FeatureLauncherActivity.getIntent(context, FeatureLauncherTarget.DailyBriefing),
)

private fun openMeetingAction(context: Context, meeting: WidgetMeeting): Action {
    val eventId = meeting.eventId
    val intent = if (eventId != null) {
        Intent(
            Intent.ACTION_VIEW,
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
        )
    } else {
        FeatureLauncherActivity.getIntent(context, FeatureLauncherTarget.AutoCalendarHistory)
    }
    return actionStartActivity(intent)
}

private fun openTaskAction(context: Context, task: WidgetTask): Action {
    val reference = MessageReference.parse(task.messageId)
    val intent = if (reference != null) {
        MessageHomeActivity.actionDisplayMessageIntent(context, reference)
    } else {
        inboxIntent(context)
    }
    return actionStartActivity(intent)
}

private fun inboxIntent(context: Context): Intent = Intent(context, MessageHomeActivity::class.java).apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
}

@Composable
internal fun MandaiWidgetDisabledContent() {
    val context = LocalContext.current
    GlanceTheme(GlanceTheme.colors) {
        Column(
            GlanceModifier.fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .padding(12.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = context.getString(R.string.mandai_widget_disabled),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
            )
        }
    }
}
