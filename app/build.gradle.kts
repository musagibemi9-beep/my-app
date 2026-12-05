import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Configuration resolution order (first non-blank wins):
 *   1. Gradle property  -PARSTARCOM_BASE_URL=...
 *   2. Process env var  ARSTARCOM_BASE_URL=...
 *   3. .env file at repo root (KEY=VALUE, optional)
 *   4. Official production default
 * The build MUST succeed with zero local configuration on a fresh clone.
 */
val dotEnv: Map<String, String> = run {
    val file = rootProject.file(".env")
    if (!file.exists()) emptyMap() else Properties().apply {
        file.inputStream().use { load(it) }
    }.entries.associate { (k, v) -> k.toString().trim() to v.toString().trim() }
}

fun configValue(key: String, fallback: String): String {
    val fromProperty = providers.gradleProperty(key).orNull
    val fromEnv = providers.environmentVariable(key).orNull
    return sequenceOf(fromProperty, fromEnv, dotEnv[key], fallback)
        .firstOrNull { !it.isNullOrBlank() }!!
        .trim()
        .trimEnd('/')
}

val arstarcomBaseUrl = configValue("ARSTARCOM_BASE_URL", "https://arstarcom.vercel.app")
val arstarcomUpdateFeed = configValue(
    "ARSTARCOM_UPDATE_FEED_URL",
    "https://api.github.com/repos/musagibemi9-beep/my-app/releases/latest"
)

android {
    namespace = "com.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aistudio.arstarcom.qzxvkm"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "2.0.0"

        // Every build (clean clone, laptop, CI) resolves a real base URL.
        buildConfigField("String", "ARSTARCOM_BASE_URL", "\"$arstarcomBaseUrl\"")
        buildConfigField("String", "ARSTARCOM_UPDATE_FEED_URL", "\"$arstarcomUpdateFeed\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    /**
     * Release signing is supplied by CI (or a local dev) through environment variables:
     *   ARSTARCOM_KEYSTORE_PATH / ARSTARCOM_KEYSTORE_PASSWORD / ARSTARCOM_KEY_ALIAS / ARSTARCOM_KEY_PASSWORD
     * When absent (e.g. a contributor clone) the release variant stays unsigned instead of failing,
     * while the debug variant is always signed with AGP's auto-generated debug keystore.
     */
    signingConfigs {
        val keystorePath = System.getenv("ARSTARCOM_KEYSTORE_PATH")
        if (!keystorePath.isNullOrBlank() && file(keystorePath).exists()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ARSTARCOM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ARSTARCOM_KEY_ALIAS") ?: "arstarcom"
                keyPassword = System.getenv("ARSTARCOM_KEY_PASSWORD")
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // minSdk 24: java.time (timestamp parsing + schedule formatting) needs
        // core library desugaring instead of a silent API-26 requirement.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { task ->
            task.useJUnit()
            task.systemProperty("runLiveContracts", providers.gradleProperty("runLiveContracts").getOrElse("false"))
            task.systemProperty(
                "runAuthenticatedE2e",
                providers.gradleProperty("runAuthenticatedE2e").getOrElse("false")
            )
            task.systemProperty("arstarcom.live.baseUrl", arstarcomBaseUrl)
            task.maxHeapSize = "2g"
            task.testLogging {
                events("passed", "failed", "skipped")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }

    lint {
        // Lint is a mandatory CI gate: -PciLintGate=true makes errors fatal.
        abortOnError = providers.gradleProperty("ciLintGate").getOrElse("false").toBoolean()
        warningsAsErrors = false
        checkReleaseBuilds = false
        disable += setOf(
            // The console WebView intentionally enables JS; documented and reviewed.
            "SetJavaScriptEnabled",
            // minSdk 24 backs up via data_extraction_rules; lint prefers allowBackup=true.
            "DataExtractionRules",
            "UnusedResources"
        )
        htmlReport = true
        xmlReport = true
    }

    packaging {
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*", "META-INF/NOTICE*")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.kotlinx.serialization.json)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
