plugins {
    id(ThunderbirdPlugins.Library.android)
}

android {
    namespace = "net.thunderbird.feature.mail.message.pin"
    resourcePrefix = "message_pin_"
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
