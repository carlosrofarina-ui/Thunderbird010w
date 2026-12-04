package net.thunderbird.feature.widget.mandai

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.components.core.logging.Logger
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.widget.mandai.ui.MandaiWidgetContent
import net.thunderbird.feature.widget.mandai.ui.MandaiWidgetDisabledContent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val TAG = "MandaiWidget"

internal class MandaiWidget : GlanceAppWidget(), KoinComponent {

    private val mailbox: CopilotMailbox by inject()
    private val entryStore: AutoCalendarEntryStore by inject()
    private val taskStore: EmailTaskStore by inject()
    private val featureFlagProvider: FeatureFlagProvider by inject()
    private val logger: Logger by inject()
    private val focusController: FocusController by inject()

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.HOME_WIDGET).isEnabled()) {
            provideContent { MandaiWidgetDisabledContent() }
            return
        }

        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val snapshot = loadSnapshot(now, zone)
        val greeting = Greeting.of(now.atZone(zone).hour)
        val focusLabel = focusLabel(context, now)
        val today = now.atZone(zone).toLocalDate()
        provideContent {
            MandaiWidgetContent(
                snapshot = snapshot,
                greeting = greeting,
                today = today,
                focusLabel = focusLabel,
            )
        }
    }

    @Suppress("TooGenericExceptionCaught")
    @Suppress("SwallowedException")
    private suspend fun focusLabel(context: Context, now: Instant): String? {
        if (!featureFlagProvider.provide(GeneratedFeatureFlagKey.FOCUS_MODE).isEnabled()) return null
        return try {
            val end = focusController.effectiveEndMillis(now.toEpochMilli())
            when {
                end == FocusController.NOT_ACTIVE -> null

                end == null -> context.getString(R.string.mandai_widget_focus_manual)

                else -> context.getString(
                    R.string.mandai_widget_focus_until,
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(end)),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun loadSnapshot(now: Instant, zone: ZoneId): MandaiWidgetSnapshot = withContext(Dispatchers.IO) {
        try {
            val importantUnread = mailbox.findImportantUnread(IMPORTANT_UNREAD_LIMIT)
            MandaiWidgetContentBuilder.build(
                today = now.atZone(zone).toLocalDate(),
                entries = entryStore.getAll(),
                importantUnreadCount = importantUnread.size,
                tasks = taskStore.getAll(),
                importantUnreadLimit = IMPORTANT_UNREAD_LIMIT,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The widget must never crash the launcher. Only the exception class is logged.
            logger.warn(TAG) { "Could not load the widget data: ${e.javaClass.simpleName}" }
            MandaiWidgetContentBuilder.build(
                today = now.atZone(zone).toLocalDate(),
                entries = emptyList(),
                importantUnreadCount = 0,
                tasks = emptyList(),
                importantUnreadLimit = IMPORTANT_UNREAD_LIMIT,
            )
        }
    }

    companion object {
        const val IMPORTANT_UNREAD_LIMIT = 20
    }
}
