plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.followup"
    resourcePrefix = "message_followup_"
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
