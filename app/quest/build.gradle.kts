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
    buildTypes {
        release {
            // Only for sideloading: Compose is much slower in a debug build, and one key lets either replace the other.
            signingConfig = signingConfigs["debug"]
        }
    }
}

dependencies {
    implementation(project(":infra"))
    implementation(project(":platform"))
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
}
