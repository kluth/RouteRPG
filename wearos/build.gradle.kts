plugins { id("com.android.application") version "8.11.1" }

val wearResources = layout.buildDirectory.dir("generated/wear-res")
val stageWearResources by tasks.registering(Sync::class) {
    into(wearResources)
    from("strings-en.xml") { into("values"); rename { "strings.xml" } }
    from("strings-de.xml") { into("values-de"); rename { "strings.xml" } }
    from("ic_watch.xml") { into("drawable") }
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
        versionCode = 12
        versionName = "0.1.4-wear"
    }
    buildTypes.named("debug") { applicationIdSuffix = ".wear.debug" }
    sourceSets.named("main") {
        manifest.srcFile("AndroidManifest.xml")
        res.setSrcDirs(listOf(wearResources.get().asFile))
    }
}
tasks.named("preBuild").configure { dependsOn(stageWearResources) }
