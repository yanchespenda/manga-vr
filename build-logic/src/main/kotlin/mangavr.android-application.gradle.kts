plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    compileSdk {
        version = release(BuildConstants.COMPILE_SDK) { minorApiLevel = BuildConstants.COMPILE_SDK_MINOR }
    }
    defaultConfig {
        minSdk = BuildConstants.MIN_SDK
        targetSdk = BuildConstants.TARGET_SDK
    }
    buildFeatures { compose = true }
}

kotlin {
    jvmToolchain(BuildConstants.JVM_TOOLCHAIN)
}
