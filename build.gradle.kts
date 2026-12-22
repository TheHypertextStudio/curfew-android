// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.compose.screenshot") version "0.0.1-alpha16" apply false
    id("com.android.application") version "9.5.2" apply false
    id("com.android.library") version "9.5.2" apply false
    id("com.android.test") version "9.5.2" apply false
    id("androidx.baselineprofile") version "1.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.14" apply false
    id("androidx.room") version "2.8.5" apply false
    id("com.github.jk1.dependency-license-report") version "3.1.5" apply false
    id("com.google.dagger.hilt.android") version "2.61" apply false
}

allprojects {
    configurations.all {
        resolutionStrategy {
            force("org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21")
            force("org.jetbrains.kotlinx:kotlinx-metadata-jvm:0.9.0")
        }
    }
}
