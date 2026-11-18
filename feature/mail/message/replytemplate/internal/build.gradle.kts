plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.replytemplate.internal"
}

dependencies {
    implementation(projects.feature.mail.message.replytemplate.api)

    implementation(projects.core.configstore.api)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.core.configstore.testing)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
