plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.senderlogo.internal"
}

dependencies {
    implementation(projects.feature.mail.message.senderlogo.api)

    implementation(projects.core.featureflag)
    implementation(libs.okhttp)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
