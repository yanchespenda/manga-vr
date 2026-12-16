plugins {
    id("mangavr.android-library")
}

android { namespace = "app.mangavr.platform" }

dependencies {
    implementation(project(":core"))
    implementation(libs.spatial.sdk)
    implementation(libs.spatial.sdk.toolkit)
    implementation(libs.spatial.sdk.vr)
}
