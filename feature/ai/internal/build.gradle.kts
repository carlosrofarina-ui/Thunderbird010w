plugins {
    id(ThunderbirdPlugins.Library.androidCompose)
}

android {
    namespace = "net.thunderbird.feature.ai.internal"
    resourcePrefix = "ai_internal_"

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.feature.ai.api)
    implementation(projects.feature.mail.message.autocalendar.api)
    implementation(projects.feature.mail.message.rule.api)
    implementation(projects.feature.focus.api)
    implementation(projects.feature.mail.message.replytemplate.api)
    implementation(projects.feature.mail.message.followup.api)
    implementation(projects.feature.mail.message.signature.api)
    implementation(projects.feature.mail.message.subscription.api)

    implementation(projects.core.configstore.api)
    implementation(projects.core.featureflag)
    implementation(projects.core.ui.compose.common)
    implementation(projects.core.ui.contract)
    implementation(projects.core.ui.navigation)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.pdfbox.android)

    testImplementation(projects.core.configstore.testing)
    testImplementation(projects.core.ui.compose.testing)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
