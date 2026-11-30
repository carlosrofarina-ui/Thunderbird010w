plugins {
    id(ThunderbirdPlugins.Library.androidCompose)
}

android {
    namespace = "net.thunderbird.feature.mail.message.phishing"
    resourcePrefix = "message_phishing_"
}

dependencies {
    implementation(projects.core.ui.compose.common)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
