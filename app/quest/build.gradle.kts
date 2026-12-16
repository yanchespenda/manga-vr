plugins {
    id("mangavr.android-application")
}

/** Only set where releases are built. Everything else is signed with the debug key. */
val releaseKeystore = providers.environmentVariable("RELEASE_KEYSTORE_FILE").orNull

android {
    namespace = "app.mangavr.quest"
    defaultConfig {
        applicationId = "app.mangavr.quest"
        versionCode = 1
        versionName = "0.1.0"
        // The Spatial SDK ships arm64 only.
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("RELEASE_PASSWORD").get()
                keyAlias = "manga-vr"
                keyPassword = storePassword
            }
        }
    }
    buildTypes {
        release {
            // Compose is much slower in a debug build, so a headset gets this one during development too.
            signingConfig = signingConfigs[if (releaseKeystore != null) "release" else "debug"]
        }
    }
}

dependencies {
    implementation(project(":infra"))
    implementation(project(":platform"))
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
}
