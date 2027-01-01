import com.github.jk1.license.License
import com.github.jk1.license.PomData
import com.github.jk1.license.filter.DependencyFilter
import groovy.json.JsonSlurper
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.compose.screenshot")
    id("com.android.application")
    id("androidx.baselineprofile")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("androidx.room")
    id("com.github.jk1.dependency-license-report")
    id("com.google.dagger.hilt.android")
}

group = "studio.hypertext.curfew"

/** The names the Baseline Profile plugin gives the builds it records and measures. */
val profilingBuildTypes = listOf("nonMinifiedRelease", "benchmarkRelease")

fun applyStagingEnvironment(
    placeholders: MutableMap<String, Any>,
    resValueFn: (String, String, String) -> Unit,
    buildConfigFn: (String, String, String) -> Unit,
) = applyCurfewEnvironment(
    environment = "staging",
    appId = "studio.hypertext.curfew.staging",
    accountOrigin = "https://account-staging.thecurfew.app",
    syncOrigin = "https://sync-staging.thecurfew.app",
    syncSocketOrigin = "wss://sync-staging.thecurfew.app",
    accountPortalUrl = "https://staging.thecurfew.app/account",
    portalHostLabel = "staging.thecurfew.app",
    signInEnabled = true,
    placeholders = placeholders,
    resValueFn = resValueFn,
    buildConfigFn = buildConfigFn,
)

fun applyCurfewEnvironment(
    environment: String,
    appId: String,
    accountOrigin: String,
    syncOrigin: String,
    syncSocketOrigin: String,
    accountPortalUrl: String,
    portalHostLabel: String,
    signInEnabled: Boolean,
    placeholders: MutableMap<String, Any>,
    resValueFn: (String, String, String) -> Unit,
    buildConfigFn: (String, String, String) -> Unit,
) {
    placeholders["oauthCallbackHost"] =
        requireNotNull(URI(accountOrigin).host) {
            "ACCOUNT_ORIGIN must include a host"
        }
    val docketWebOrigin =
        if (environment == "production") {
            "https://clearthedocket.com"
        } else {
            "https://docket-staging.hypertext.studio"
        }
    placeholders["docketCallbackHost"] =
        requireNotNull(URI(docketWebOrigin).host) {
            "docketWebOrigin must include a host"
        }
    placeholders["syncAuthorityWake"] = "$appId.sync.wake"
    placeholders["actionSystemAddAccount"] = "$appId.action.SYSTEM_ADD_ACCOUNT"
    placeholders["actionOpenAccountSettings"] = "$appId.action.OPEN_ACCOUNT_SETTINGS"
    placeholders["actionOpenRecoveryKey"] = "$appId.action.OPEN_RECOVERY_KEY"
    placeholders["actionOpenAccountPortal"] = "$appId.action.OPEN_ACCOUNT_PORTAL"
    resValueFn("string", "curfew_application_id", appId)
    resValueFn("string", "curfew_account_type", "$appId.account")
    resValueFn("string", "curfew_sync_authority_wake", "$appId.sync.wake")
    resValueFn("string", "curfew_action_system_add_account", "$appId.action.SYSTEM_ADD_ACCOUNT")
    resValueFn("string", "curfew_action_open_account_settings", "$appId.action.OPEN_ACCOUNT_SETTINGS")
    resValueFn("string", "curfew_action_open_recovery_key", "$appId.action.OPEN_RECOVERY_KEY")
    resValueFn("string", "curfew_action_open_account_portal", "$appId.action.OPEN_ACCOUNT_PORTAL")
    resValueFn("string", "account_settings_portal_summary", "Open $portalHostLabel in your browser")
    buildConfigFn("String", "CURFEW_ENVIRONMENT", "\"$environment\"")
    buildConfigFn("String", "ACCOUNT_ORIGIN", "\"$accountOrigin\"")
    buildConfigFn("String", "SYNC_ORIGIN", "\"$syncOrigin\"")
    buildConfigFn("String", "SYNC_SOCKET_ORIGIN", "\"$syncSocketOrigin\"")
    buildConfigFn("String", "ACCOUNT_PORTAL_URL", "\"$accountPortalUrl\"")
    buildConfigFn("boolean", "ACCOUNT_SIGN_IN_ENABLED", signInEnabled.toString())
}

android {
    experimentalProperties["android.experimental.enableScreenshotTest"] = true
    namespace = "studio.hypertext.curfew"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "studio.hypertext.curfew"
        applyCurfewEnvironment(
            environment = "production",
            appId = "studio.hypertext.curfew",
            accountOrigin = "https://account.thecurfew.app",
            syncOrigin = "https://sync.thecurfew.app",
            syncSocketOrigin = "wss://sync.thecurfew.app",
            accountPortalUrl = "https://thecurfew.app/account",
            portalHostLabel = "thecurfew.app",
            signInEnabled = true,
            placeholders = manifestPlaceholders,
            resValueFn = ::resValue,
            buildConfigFn = ::buildConfigField,
        )
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseStoreFile = providers.environmentVariable("CURFEW_ANDROID_KEYSTORE").orNull
    val releaseStorePassword = providers.environmentVariable("CURFEW_ANDROID_STORE_PASSWORD").orNull
    val releaseKeyAlias = providers.environmentVariable("CURFEW_ANDROID_KEY_ALIAS").orNull
    val releaseKeyPassword = providers.environmentVariable("CURFEW_ANDROID_KEY_PASSWORD").orNull
    val hasReleaseSigning =
        listOf(
            releaseStoreFile,
            releaseStorePassword,
            releaseKeyAlias,
            releaseKeyPassword,
        ).all { !it.isNullOrBlank() }
    signingConfigs {
        create("curfewRelease") {
            if (hasReleaseSigning) {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    packaging {
        jniLibs {
            // llama.cpp picks the CPU build for this phone by listing the app's native library
            // folder, which Android leaves empty unless it extracts the libraries at install.
            useLegacyPackaging = true
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("plain") {
            dimension = "distribution"
        }
        create("gms") {
            dimension = "distribution"
        }
    }

    val useAcceptance = providers.gradleProperty("curfew.acceptance").orNull == "true"
    val requestedEnvironment = providers.gradleProperty("curfew.environment").orNull

    buildTypes {
        val baseDebug = getByName("debug")
        create("staging") {
            initWith(baseDebug)
            matchingFallbacks += listOf("debug")
            applicationIdSuffix = ".staging"
            resValue("string", "app_name", "Curfew Staging")
            applyStagingEnvironment(manifestPlaceholders, ::resValue, ::buildConfigField)
        }
        debug {
            if (useAcceptance) {
                applicationIdSuffix = ".acceptance"
                resValue("string", "app_name", "Curfew Test")
                applyCurfewEnvironment(
                    environment = "acceptance",
                    appId = "studio.hypertext.curfew.acceptance",
                    accountOrigin = "https://account.thecurfew.app",
                    syncOrigin = "https://sync.thecurfew.app",
                    syncSocketOrigin = "wss://sync.thecurfew.app",
                    accountPortalUrl = "https://thecurfew.app/account",
                    portalHostLabel = "thecurfew.app",
                    signInEnabled = false,
                    placeholders = manifestPlaceholders,
                    resValueFn = ::resValue,
                    buildConfigFn = ::buildConfigField,
                )
            } else if (requestedEnvironment == "staging") {
                applicationIdSuffix = ".staging"
                resValue("string", "app_name", "Curfew Staging")
                applyStagingEnvironment(manifestPlaceholders, ::resValue, ::buildConfigField)
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            applyCurfewEnvironment(
                environment = "production",
                appId = "studio.hypertext.curfew",
                accountOrigin = "https://account.thecurfew.app",
                syncOrigin = "https://sync.thecurfew.app",
                syncSocketOrigin = "wss://sync.thecurfew.app",
                accountPortalUrl = "https://thecurfew.app/account",
                portalHostLabel = "thecurfew.app",
                signInEnabled = true,
                placeholders = manifestPlaceholders,
                resValueFn = ::resValue,
                buildConfigFn = ::buildConfigField,
            )
            // Production injects the single protected Curfew signing lineage shared by
            // both distributions. Without it the release stays UNSIGNED rather than
            // falling back to the debug key: a debug-signed release installs and runs
            // like a real build, so the mistake only surfaces when an update refuses to
            // install over it against the wrong lineage. Unsigned fails immediately and
            // unmistakably, and still lets CI assemble the variant to exercise R8.
            signingConfig = signingConfigs.getByName("curfewRelease").takeIf { hasReleaseSigning }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // The builds that record and measure the Baseline Profile. They never ship: src/profiling
        // finishes setup with a made-up alarm.
        profilingBuildTypes.forEach { name ->
            create(name) {
                initWith(getByName("release"))
                matchingFallbacks += "release"
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
    profilingBuildTypes.forEach { name ->
        sourceSets.getByName(name) {
            kotlin.directories.add("$projectDir/src/profiling/java")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
        compose = true
        resValues = true
    }
}

kotlin {
    compilerOptions {
        optIn.add("kotlin.concurrent.atomics.ExperimentalAtomicApi")
    }
}

// A manifest set on these build types' source sets never reaches the build, so theirs is added here.
androidComponents {
    profilingBuildTypes.forEach { name ->
        onVariants(selector().withBuildType(name)) { variant ->
            variant.sources.manifests.addStaticManifestFile("src/profiling/AndroidManifest.xml")
        }
    }
}

// Every build reads the one committed profile, whichever command starts it.
baselineProfile {
    mergeIntoMain = true
}

dependencies {
    baselineProfile(project(":benchmark:app"))
    implementation(project(":llm"))
    "screenshotTestImplementation"(libs.screenshot.validation.api)
    "screenshotTestImplementation"(libs.androidx.compose.ui.tooling)
    constraints {
        add("gmsImplementation", libs.androidx.fragment.get()) {
            because("Firebase's legacy Fragment dependency cannot dispatch activity-result callbacks safely")
        }
    }
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.browser)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.client.websockets)
    implementation(libs.oidc.core)
    implementation(libs.curfew.protocols)
    ksp(libs.androidx.room.compiler)
    "gmsImplementation"(libs.firebase.messaging)
    "gmsImplementation"(libs.mlkit.genai.prompt)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.ktor.client.mock)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.work.testing)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

room {
    schemaDirectory("$projectDir/schemas")
}

licenseReport {
    configurations = arrayOf("plainReleaseRuntimeClasspath", "gmsReleaseRuntimeClasspath")
    allowedLicensesFile = layout.projectDirectory.file("../config/allowed-licenses.json")
    excludeOwnGroup = true
    // :llm is Curfew's own code. Its Android variants leave the plugin's plain classpath
    // resolution ambiguous, and it carries no third-party license of its own.
    excludes = arrayOf("Curfew:llm")
    val metadataFile = layout.projectDirectory.file("../config/license-metadata.json").asFile
    val metadata = JsonSlurper().parse(metadataFile) as Map<*, *>
    val modules = (metadata["modules"] as List<*>).map { it as Map<*, *> }
    // The normalizer only transforms existing licenses; these resolved modules have none.
    // Supply the licenses verified in their exact Google Maven POMs without allowing unknowns.
    filters =
        arrayOf(
            DependencyFilter { data ->
                data.configurations.flatMap { it.dependencies }.forEach { dependency ->
                    val verified =
                        modules.singleOrNull {
                            it["group"] == dependency.group && it["name"] == dependency.name &&
                                it["version"] == dependency.version
                        }
                    if (verified != null && dependency.poms.all { it.licenses.isEmpty() } &&
                        dependency.manifests.all { it.licenses.isEmpty() } && dependency.licenseFiles.isEmpty()
                    ) {
                        dependency.poms.add(
                            PomData().apply {
                                name = dependency.name
                                projectUrl = verified["sourcePom"] as String
                                licenses =
                                    mutableSetOf(
                                        License(verified["license"] as String, verified["licenseUrl"] as String),
                                    )
                            },
                        )
                    }
                }
                data
            },
        )
}

/**
 * The external modules in a release dependency graph. Reading the graph instead of its artifacts
 * keeps local Android library modules such as :llm, whose several artifact variants a plain
 * artifact query cannot choose between, out of the question.
 */
fun Project.externalModules(configurationName: String): List<ModuleComponentIdentifier> =
    configurations
        .getByName(configurationName)
        .incoming.resolutionResult.allComponents
        .mapNotNull { it.id as? ModuleComponentIdentifier }

tasks.register("verifyPlainRuntimeIsolation") {
    group = "verification"
    description = "Rejects Google Play Services and Firebase from the plain runtime graph."
    notCompatibleWithConfigurationCache(
        "The verification resolves the plain release dependency graph during execution.",
    )
    doLast {
        val forbiddenPrefixes = listOf("com.google.android.gms", "com.google.firebase")
        val forbidden =
            externalModules("plainReleaseRuntimeClasspath")
                .map { "${it.group}:${it.module}:${it.version}" }
                .filter { coordinate -> forbiddenPrefixes.any { coordinate.startsWith(it) } }
        check(forbidden.isEmpty()) {
            "plain runtime includes forbidden Google dependencies: ${forbidden.joinToString()}"
        }
    }
}

tasks.register("generateCurfewSbom") {
    group = "distribution"
    description = "Writes a CycloneDX-compatible component inventory for both release variants."
    notCompatibleWithConfigurationCache(
        "The report resolves two release dependency graphs during execution.",
    )
    val output = layout.buildDirectory.file("reports/sbom/curfew-android.cdx.json")
    outputs.file(output)
    doLast {
        val configurations = listOf("plainReleaseRuntimeClasspath", "gmsReleaseRuntimeClasspath")
        val components =
            configurations
                .flatMap { configurationName ->
                    externalModules(configurationName).map { Triple(it.group, it.module, it.version) }
                }.distinct()
                .sortedWith(compareBy({ it.first }, { it.second }, { it.third }))
        val componentJson =
            components.joinToString(",\n") { (group, name, version) ->
                """    {"type":"library","group":"$group","name":"$name","version":"$version","purl":"pkg:maven/$group/$name@$version"}"""
            }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(
                """{"bomFormat":"CycloneDX","specVersion":"1.6","version":1,""" +
                    """"metadata":{"component":{"type":"application","group":"studio.hypertext.curfew",""" +
                    """"name":"curfew-android","version":"${android.defaultConfig.versionName}"}},""" +
                    """"components":[$componentJson]}""" +
                    "\n",
            )
        }
    }
}

tasks.register("writeReleaseChecksums") {
    group = "distribution"
    description = "Writes SHA-256 checksums for signed APKs and bundles."
    notCompatibleWithConfigurationCache(
        "The report discovers release artifacts after its dependent builds finish.",
    )
    dependsOn("assemblePlainRelease", "assembleGmsRelease", "bundleGmsRelease")
    val output = layout.buildDirectory.file("reports/checksums/SHA256SUMS")
    outputs.file(output)
    doLast {
        val artifacts =
            fileTree(layout.buildDirectory.dir("outputs")) {
                include("**/*.apk", "**/*.aab")
            }.files.sortedBy { it.absolutePath }
        check(artifacts.isNotEmpty()) { "no release artifacts were produced" }
        val lines =
            artifacts.joinToString("\n") { artifact ->
                val digest =
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(artifact.readBytes())
                        .joinToString("") { "%02x".format(it) }
                "$digest  ${artifact.relativeTo(projectDir).path}"
            }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText("$lines\n")
        }
    }
}

tasks.register("writeBuildProvenance") {
    group = "distribution"
    description = "Records reproducible build inputs without embedding secrets."
    notCompatibleWithConfigurationCache(
        "The report reads the CI source revision at execution time.",
    )
    val output = layout.buildDirectory.file("reports/provenance/curfew-android.json")
    val versionName = android.defaultConfig.versionName ?: "unknown"
    outputs.file(output)
    doLast {
        val sourceRevision = providers.environmentVariable("GITHUB_SHA").orNull ?: "local"
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(
                """{"schemaVersion":1,"applicationId":"studio.hypertext.curfew","versionName":"$versionName",""" +
                    """"sourceRevision":"$sourceRevision",""" +
                    """"protocolRevision":"764ec480a5e5424856150be767a33a8ab022ae08",""" +
                    """"compileSdk":37,"targetSdk":36,"variants":["plainRelease","gmsRelease"]}""" +
                    "\n",
            )
        }
    }
}

// Catalog captures are disposable build outputs, never approved regression references.
// Pin the official plugin above: this task API is part of its alpha integration.
if (providers.gradleProperty("curfewScreenshotCatalog").orNull == "true") {
    // The plugin configures its engine input from Android's onVariants callback.
    // Append our override after that callback so its default cannot replace it.
    afterEvaluate {
        tasks.withType<com.android.compose.screenshot.tasks.PreviewScreenshotUpdateTask>().configureEach {
            val batch = providers.gradleProperty("curfewScreenshotCatalogBatch").orNull
            require(batch == null || batch.matches(Regex("[0-9]{4}"))) { "Invalid screenshot batch identifier" }
            val directory = if (batch == null) "screenshot-catalog/raw" else "screenshot-catalog/raw/batch-$batch"
            testEngineInput.referenceImageDir.set(layout.buildDirectory.dir(directory))
        }
    }
}

val generateScreenshotCatalogPreviews by tasks.registering(Exec::class) {
    group = "verification"
    description = "Generate official Compose preview tests from the screenshot catalog matrix."
    workingDir(rootProject.projectDir)
    // `check` validates one phone screen of every state; the catalog script
    // renders all devices in batches and sets the batch property to get them.
    val catalogBatch = providers.gradleProperty("curfewScreenshotCatalogBatch").orNull
    val gate = if (catalogBatch == null) listOf("--device", "phone_portrait") else emptyList()
    commandLine(listOf("python3", "scripts/screenshot_catalog.py", "--generate-only") + gate)
    inputs.property("catalogGate", gate)
    inputs.files(
        rootProject.file("config/screenshots/matrix.json"),
        rootProject.file("config/screenshots/coverage.json"),
        rootProject.file("scripts/screenshot_catalog.py"),
    )
    outputs.file("src/screenshotTest/kotlin/studio/hypertext/curfew/screenshots/CatalogPreviews.kt")
}

tasks.matching { it.name.matches(Regex("(compile|ksp).*ScreenshotTestKotlin")) }.configureEach {
    dependsOn(generateScreenshotCatalogPreviews)
}

val checkSourceFileLimits by tasks.registering {
    group = "verification"
    description = "Fails when any authored Kotlin source or test file exceeds 500 lines."
    val sourceRoot = layout.projectDirectory.dir("src")
    // The screenshot catalog generates its preview source into src; the limit
    // applies only to authored files, so that output stays out of the check.
    val generated = "screenshotTest/kotlin/studio/hypertext/curfew/screenshots/CatalogPreviews.kt"
    inputs.files(fileTree(sourceRoot) { exclude(generated) })
    doLast {
        val limit = 500
        val root = sourceRoot.asFile
        val oversized =
            root
                .walkTopDown()
                .filter {
                    it.isFile && it.extension == "kt" && it.relativeTo(root).invariantSeparatorsPath != generated
                }.map { it to it.useLines { lines -> lines.count() } }
                .filter { (_, count) -> count > limit }
                .map { (file, count) -> "${file.relativeTo(root)}: $count lines" }
                .toList()
        check(oversized.isEmpty()) {
            "Source files over $limit lines. Split by responsibility and compose screen-scoped state:\n" +
                oversized.joinToString("\n")
        }
    }
}

val checkSqliteQueries by tasks.registering(Exec::class) {
    group = "verification"
    description = "Runs every Room query on small and large made-up databases and fails on whole-table reads."
    commandLine("python3", rootProject.file("scripts/check_sqlite_queries.py").absolutePath)
}

// The license report plugin keeps the Project in its tasks, which the
// configuration cache cannot store, so those tasks run outside it.
tasks
    .matching { it.name in setOf("checkLicensePreparation", "checkLicense", "generateLicenseReport") }
    .configureEach {
        notCompatibleWithConfigurationCache("The license report plugin holds the Project at execution.")
    }

// The shared pipeline runs only `check`, so every verification this app relies on
// hangs off it. The isolation task opts out of the configuration cache itself.
tasks.named("check") {
    dependsOn(checkSourceFileLimits, checkSqliteQueries, "verifyPlainRuntimeIsolation", "checkLicense")
}
