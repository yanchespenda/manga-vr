plugins {
    id("mangavr.android-application")
}

android {
    namespace = "app.mangavr.quest"
    defaultConfig {
        applicationId = "app.mangavr.quest"
        versionCode = 1
        versionName = "0.1.0"
        // The Spatial SDK ships arm64 only.
        ndk { abiFilters += "arm64-v8a" }
    }
}

dependencies {
    implementation(project(":infra"))
    implementation(project(":platform"))
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
}
