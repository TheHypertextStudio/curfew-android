plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

// `./run baseline-profile` supplies the device and the profile settings every Studio app shares.
android {
    namespace = "studio.hypertext.curfew.benchmark"
    compileSdk { version = release(37) }
    targetProjectPath = ":app"

    defaultConfig {
        minSdk = 33
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Clearing the shader cache wakes the app just before a cold start. Android 15 and later then
        // send it BOOT_COMPLETED, which can start it again and fail the measurement.
        testInstrumentationRunnerArguments["androidx.benchmark.dropShaders.enable"] = "false"
    }
    // The app's own flavors, so each distribution is recorded.
    flavorDimensions += "distribution"
    productFlavors {
        create("plain") { dimension = "distribution" }
        create("gms") { dimension = "distribution" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.junit)
    implementation(libs.androidx.uiautomator)
}
