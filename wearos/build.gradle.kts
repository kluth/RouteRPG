plugins { id("com.android.application") version "8.11.1" }

val wearJava = layout.buildDirectory.dir("generated/wear-java")
val stageWearJava by tasks.registering(Sync::class) {
    from("WearActivity.java", "PausePlan.java", "PauseReminder.java")
    into(wearJava)
}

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
        versionCode = 4
        versionName = "0.1.0-wear"
    }
    buildTypes.named("debug") { applicationIdSuffix = ".wear.debug" }
    sourceSets.named("main") {
        manifest.srcFile("AndroidManifest.xml")
        java.setSrcDirs(listOf(wearJava.get().asFile))
        res.setSrcDirs(listOf(wearResources.get().asFile))
    }
}
tasks.named("preBuild").configure { dependsOn(stageWearJava, stageWearResources) }
