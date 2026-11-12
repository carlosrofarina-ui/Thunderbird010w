plugins {
<<<<<<< HEAD
    id(ThunderbirdPlugins.Library.androidCompose)
=======
    id(ThunderbirdPlugins.Library.android)
>>>>>>> origin/develop
}

android {
    namespace = "net.thunderbird.feature.ai"
<<<<<<< HEAD
    resourcePrefix = "ai_"
}

dependencies {
    api(projects.core.ui.navigation)

    implementation(libs.kotlinx.serialization.json)
=======
>>>>>>> origin/develop
}

codeCoverage {
    branchCoverage = 0
    lineCoverage = 0
}
