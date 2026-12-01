plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.rule"
}

dependencies {
    implementation(projects.feature.mail.message.autocalendar.api)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
