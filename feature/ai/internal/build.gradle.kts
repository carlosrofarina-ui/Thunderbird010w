plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.ai.internal"
}

dependencies {
    implementation(projects.feature.ai.api)

    implementation(projects.core.featureflag)
}
