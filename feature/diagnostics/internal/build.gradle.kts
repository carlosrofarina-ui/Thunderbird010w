plugins {
    id(ThunderbirdPlugins.Library.androidCompose)
}

android {
    namespace = "net.thunderbird.feature.diagnostics.internal"
    resourcePrefix = "diagnostics_internal_"

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.feature.diagnostics.api)

    implementation(projects.core.featureflag)
    implementation(projects.core.ui.compose.common)
    implementation(projects.core.ui.contract)
    implementation(projects.core.ui.navigation)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.core.ui.compose.testing)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
