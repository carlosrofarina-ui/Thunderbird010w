package net.thunderbird.feature.widget.mandai

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import org.koin.core.context.GlobalContext

class MandaiWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MandaiWidget()

    // The periodic refresh only runs while at least one widget exists: start it with the first one...
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        reschedule()
    }

    // ...and cancel it when the last one is removed.
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        reschedule()
    }

    private fun reschedule() {
        GlobalContext.getOrNull()?.get<MandaiWidgetScheduler>()?.start()
    }
}
