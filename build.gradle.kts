plugins {
    id("com.android.application") version "9.5.2" apply false
    // AGP 9.0+ has built-in Kotlin support; no need for kotlin-android plugin.
    // Companion plugins still required:
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.14" apply false
}
