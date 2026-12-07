import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val playApplicationId = providers.gradleProperty("playApplicationId").orNull
require(playApplicationId == null || playApplicationId == "cloud.kluth.kiloquest") {
    "Unexpected Play application ID: $playApplicationId"
}

android {
    namespace = "app.kiloquest"
    compileSdk = 36

    val local = Properties().apply {
        rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    val developmentToken = if (project.findProperty("embedToken") == "true") {
        local.getProperty("valhalla.token", "")
    } else {
        ""
    }

    defaultConfig {
        applicationId = playApplicationId ?: "app.kiloquest"
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 36
        // Release: -PversionCode=N -PversionName=x.y.z (Play verlangt je Upload einen hoeheren versionCode)
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.0"

        // Server-Zugang kommt aus local.properties (nicht im Repo): valhalla.url / valhalla.token
        buildConfigField("String", "VALHALLA_URL", "\"${local.getProperty("valhalla.url", "")}\"")
        // Tokens remain blank in all release variants, even with -PembedToken=true.
        buildConfigField("String", "VALHALLA_TOKEN", "\"\"")
    }

    // Upload-Schluessel NIE ins Repo: nur aus Umgebungsvariablen (siehe docs/release/PLAY_TEST.md). Ohne sie entsteht ein unsigniertes Release.
    val keystorePath = System.getenv("KILO_KEYSTORE_FILE")
    signingConfigs {
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KILO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KILO_KEY_ALIAS")
                keyPassword = System.getenv("KILO_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            buildConfigField("String", "VALHALLA_TOKEN", "\"$developmentToken\"")
        }
        release {
            if (!keystorePath.isNullOrBlank()) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions { jvmTarget = "21" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
    lint {
        // i18n von Tag 1: harte Strings sind Fehler
        error += "HardcodedText"
    }
}

dependencies {
    implementation(project(":game-engine"))
    implementation(project(":nav-core"))
    implementation(project(":link-core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.maplibre)
    implementation(libs.androidx.car.app)
    implementation(libs.androidx.work) // Apache-2.0: Erinnerungen vor Reisebeginn
    implementation(libs.androidx.camera.core) // Apache-2.0: Roadtrip-Fotostory (beide Kameras)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    // Layout-Pruefung ohne Geraet: Compose-Screenshots in Robolectric (nur Test, siehe app/src/test)
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform(libs.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
