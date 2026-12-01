package net.thunderbird.feature.widget.mandai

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
    single {
        MandaiWidgetScheduler(
            workManager = get(),
            featureFlagProvider = get(),
        )
    }
    factory { (parameters: WorkerParameters) ->
        MandaiWidgetRefreshWorker(
            context = get(),
            parameters = parameters,
        )
    }
}
