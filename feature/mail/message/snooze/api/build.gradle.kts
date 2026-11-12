plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.snooze"
    resourcePrefix = "message_snooze_"
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
