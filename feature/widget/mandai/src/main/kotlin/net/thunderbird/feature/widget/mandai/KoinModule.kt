package net.thunderbird.feature.widget.mandai

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.WorkerParameters
import net.thunderbird.app.common.widget.MandaiWidgetRefreshWorker
import org.koin.dsl.module

val featureWidgetMandaiModule = module {
    single {
        MandaiWidgetUpdater(
            context = get(),
            logger = get(),
        )
    }
    single {
        MandaiWidgetUpdateListener(
            updater = get(),
        )
    }
    single { MandaiWidgetFocusObserver(updater = get(), focusStore = get()) }
    single {
        MandaiWidgetScheduler(
            workManager = get(),
            featureFlagProvider = get(),
            instanceCount = {
                val context: Context = get()
                AppWidgetManager.getInstance(context)
                    .getAppWidgetIds(ComponentName(context, MandaiWidgetReceiver::class.java))
                    .size
            },
        )
    }
    factory { (parameters: WorkerParameters) ->
        MandaiWidgetRefreshWorker(
            context = get(),
            parameters = parameters,
        )
    }
}
