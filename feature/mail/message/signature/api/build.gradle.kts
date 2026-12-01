plugins {
    id(ThunderbirdPlugins.Library.androidCompose)
}

android {
    namespace = "net.thunderbird.feature.mail.message.signature"
    resourcePrefix = "signature_"
}

dependencies {
    api(projects.core.ui.navigation)

    implementation(libs.kotlinx.serialization.json)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
