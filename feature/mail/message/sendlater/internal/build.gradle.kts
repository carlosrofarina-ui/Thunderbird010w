plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.sendlater.internal"
}

dependencies {
    implementation(projects.feature.mail.message.sendlater.api)

    implementation(projects.core.configstore.api)

    testImplementation(projects.core.configstore.testing)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
