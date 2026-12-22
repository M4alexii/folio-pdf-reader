// Versions checked against the official release pages in December 2026.
// The Android Gradle plugin 9 compiles Kotlin by itself; the Compose plugin version sets the Kotlin version.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
