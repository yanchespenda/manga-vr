plugins {
    id("mangavr.android-library")
}

android { namespace = "app.mangavr.ui" }

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.coil.compose)
    implementation(libs.spatial.sdk.uiset)
}
