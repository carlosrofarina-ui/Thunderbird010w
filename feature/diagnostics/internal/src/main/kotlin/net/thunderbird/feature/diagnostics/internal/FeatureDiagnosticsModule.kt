package net.thunderbird.feature.diagnostics.internal

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.diagnostics.DiagnosticsRecorder
import net.thunderbird.feature.diagnostics.internal.navigation.DefaultDiagnosticsNavigation
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsStorage
import net.thunderbird.feature.diagnostics.internal.storage.FileDiagnosticsStorage
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsViewModel
import net.thunderbird.feature.diagnostics.navigation.DiagnosticsNavigation
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private const val DIAGNOSTICS_DIRECTORY = "diagnostics"

val featureDiagnosticsModule: Module = module {
    single<DiagnosticsStorage> {
        FileDiagnosticsStorage(directory = File(get<Context>().filesDir, DIAGNOSTICS_DIRECTORY))
    }
    single<DiagnosticsRepository> {
        val context = get<Context>()
        DefaultDiagnosticsRepository(
            storage = get(),
            exportDirectory = File(context.cacheDir, DIAGNOSTICS_DIRECTORY),
            appVersion = appVersion(context),
        )
    }
    single<DiagnosticsRecorder> {
        val featureFlagProvider = get<FeatureFlagProvider>()
        DefaultDiagnosticsRecorder(
            repository = get(),
            isEnabled = {
                featureFlagProvider.provide(GeneratedFeatureFlagKey.DIAGNOSTICS).isEnabled()
            },
        )
    }

    single<DiagnosticsNavigation> { DefaultDiagnosticsNavigation() }
    viewModel {
        DiagnosticsViewModel(repository = get(), backgroundDispatcher = Dispatchers.IO)
    }
}

@Suppress("DEPRECATION")
private fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
