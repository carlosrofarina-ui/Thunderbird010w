package net.thunderbird.feature.ai.internal

import net.thunderbird.feature.ai.AiFeatureAvailability
import org.koin.dsl.module

val featureAiModule = module {
    factory<AiFeatureAvailability> {
        DefaultAiFeatureAvailability(featureFlagProvider = get())
    }
}
