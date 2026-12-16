plugins {
    id("mangavr.kotlin-jvm")
    alias(libs.plugins.apollo)
}

apollo {
    service("suwayomi") {
        packageName.set("app.mangavr.infra")
        generateAsInternal.set(true)
    }
}

dependencies {
    api(project(":core"))
    implementation(libs.androidx.datastore.preferences.core)
    implementation(libs.apollo.runtime)
    implementation(libs.okhttp)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockwebserver)
    testRuntimeOnly(libs.junit.platform.launcher)
}
