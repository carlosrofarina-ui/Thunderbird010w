plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.sendlater"
    resourcePrefix = "message_sendlater_"
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
