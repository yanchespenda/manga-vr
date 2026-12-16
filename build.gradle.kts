// Loads the convention plugins once, so every module shares the same Kotlin and Android plugins.
plugins {
    id("mangavr.android-application") apply false
    id("mangavr.android-library") apply false
    id("mangavr.kotlin-jvm") apply false
}
