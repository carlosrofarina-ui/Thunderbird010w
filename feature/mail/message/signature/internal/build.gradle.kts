plugins {
    id(ThunderbirdPlugins.Library.androidCompose)
}

android {
    namespace = "net.thunderbird.feature.mail.message.signature.internal"
    resourcePrefix = "signature_internal_"

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.feature.mail.message.signature.api)

    implementation(projects.core.configstore.api)
    implementation(projects.core.featureflag)
    implementation(projects.core.ui.compose.common)
    implementation(projects.core.ui.contract)
    implementation(projects.core.ui.navigation)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.core.configstore.testing)
    testImplementation(projects.core.ui.compose.testing)
    testImplementation(libs.kotlinx.coroutines.test)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
