plugins {
    id(ThunderbirdPlugins.Library.androidCompose)
}

android {
    namespace = "net.thunderbird.feature.mail.message.quickaction"
    resourcePrefix = "message_quickaction_"
}

dependencies {
    implementation(projects.core.ui.compose.common)
    implementation(libs.jsoup)
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
