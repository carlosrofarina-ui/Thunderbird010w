plugins {
<<<<<<< HEAD
    id(ThunderbirdPlugins.Library.androidCompose)
=======
    id(ThunderbirdPlugins.Library.android)
>>>>>>> origin/develop
}

android {
    namespace = "net.thunderbird.feature.ai.internal"
<<<<<<< HEAD
    resourcePrefix = "ai_internal_"

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
=======
>>>>>>> origin/develop
}

dependencies {
    implementation(projects.feature.ai.api)

<<<<<<< HEAD
    implementation(projects.core.configstore.api)
    implementation(projects.core.featureflag)
    implementation(projects.core.ui.compose.common)
    implementation(projects.core.ui.contract)
    implementation(projects.core.ui.navigation)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(projects.core.configstore.testing)
    testImplementation(projects.core.ui.compose.testing)
    testImplementation(libs.okhttp.mockwebserver)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
=======
    implementation(projects.core.featureflag)
>>>>>>> origin/develop
}
