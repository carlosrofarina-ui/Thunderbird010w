plugins {
    id(ThunderbirdPlugins.Library.android)
    alias(libs.plugins.compose)
}

android {
    buildFeatures {
        compose = true
    }
    namespace = "net.thunderbird.feature.widget.mandai"
}

dependencies {
    implementation(projects.legacy.core)
    implementation(projects.legacy.logging)
    implementation(projects.legacy.ui.base)
    implementation(projects.legacy.ui.legacy)

    implementation(projects.core.featureflag)
    implementation(projects.feature.account.api)
    implementation(projects.feature.ai.api)
    implementation(projects.feature.focus.api)
    implementation(projects.feature.launcher)
    implementation(projects.feature.mail.message.autocalendar.api)

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.work.runtime)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
