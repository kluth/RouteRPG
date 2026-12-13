plugins { id("com.android.application") version "8.11.1" }

dependencies {
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.concurrent:concurrent-futures:1.3.0")
    implementation("androidx.wear.watchface:watchface-complications-data-source:1.3.0")
    testImplementation("junit:junit:4.13.2")
}

val wearResources = layout.buildDirectory.dir("generated/wear-res")
val stageWearResources by tasks.registering(Sync::class) {
    into(wearResources)
    from("strings-en.xml") { into("values"); rename { "strings.xml" } }
    from("strings-de.xml") { into("values-de"); rename { "strings.xml" } }
    from("wear-locales.xml") { into("xml"); rename { "wear_locales.xml" } }
    from("ic_watch.xml") { into("drawable") }
    from("tile-previews")
    from("complication-res")
}
android {
    namespace = "app.kiloquest.wear"
    compileSdk = 36
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    defaultConfig {
        applicationId = "cloud.kluth.kiloquest"
        minSdk = 30
        targetSdk = 36
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 20
        versionName = providers.gradleProperty("versionName").orNull ?: "0.1.7-wear"
    }
    // Both app languages must already be on the watch for an offline switch.
    bundle { language { enableSplit = false } }
    buildTypes.named("debug") { applicationIdSuffix = ".wear.debug" }
    sourceSets.named("main") {
        manifest.srcFile("AndroidManifest.xml")
        res.setSrcDirs(listOf(wearResources.get().asFile))
    }
}
tasks.named("preBuild").configure { dependsOn(stageWearResources) }
