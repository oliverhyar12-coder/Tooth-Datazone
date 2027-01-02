import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

val releaseMetadata = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

val updateFeed = providers.gradleProperty("tdzUpdateFeed").orElse("").get()
require(updateFeed.isEmpty() || updateFeed.matches(Regex("https://[a-zA-Z0-9.-]+/[a-zA-Z0-9._/-]+"))) {
    "tdzUpdateFeed must be an HTTPS URL without credentials, a query or a fragment."
}
val otaEnabled = updateFeed.isNotEmpty()

android {
    namespace = "com.datazone.tooth"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.datazone.tooth"
        minSdk = 26
        targetSdk = 36
        versionCode = releaseMetadata.getProperty("versionCode").toInt()
        versionName = releaseMetadata.getProperty("versionName")
        buildConfigField("String", "UPDATE_FEED", "\"$updateFeed\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets["test"].resources.srcDir("schemas")
    sourceSets["androidTest"].assets.srcDir("schemas")
    sourceSets["test"].java.srcDir("src/sharedTest/java")
    sourceSets["androidTest"].java.srcDir("src/sharedTest/java")

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        create("evaluation") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".evaluation"
            matchingFallbacks += "debug"
        }
        release {
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    sourceSets["debug"].java.srcDir("src/offline/java")
    sourceSets["evaluation"].java.srcDir("src/offline/java")
    sourceSets["release"].apply {
        java.srcDir(if (otaEnabled) "src/ota/java" else "src/offline/java")
        if (otaEnabled) manifest.srcFile("src/ota/AndroidManifest.xml")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1536m"
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}
kotlin { jvmToolchain(17) }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":domain"))
    if (otaEnabled) "releaseImplementation"("androidx.work:work-runtime-ktx:2.11.1")
    val compose = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(compose)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("com.google.dagger:hilt-android:2.57.2")
    ksp("com.google.dagger:hilt-compiler:2.57.2")
    implementation("androidx.room:room-runtime:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("androidx.sqlite:sqlite-ktx:2.7.0")
    implementation("net.zetetic:sqlcipher-android:4.22.0")
    // Streaming AES ZIP output for documents that leave the clinic.
    implementation("net.lingala.zip4j:zip4j:2.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}

tasks.register("releaseInventory") {
    val inventory = layout.buildDirectory.file("reports/release-maven.txt")
    doLast {
        val components = configurations.getByName("releaseRuntimeClasspath").incoming.resolutionResult.allComponents
        val ids = components.mapNotNull { it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier }
        val file = inventory.get().asFile
        file.parentFile.mkdirs()
        file.writeText(ids.map { "${it.group}:${it.module}:${it.version}" }.distinct().sorted().joinToString("\n", postfix = "\n"))
    }
}
