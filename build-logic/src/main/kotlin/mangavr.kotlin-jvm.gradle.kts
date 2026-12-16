plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(BuildConstants.JVM_TOOLCHAIN)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
