import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val signingEnvironment = listOf("ANDROID_KEYSTORE_PATH", "ANDROID_KEYSTORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD")
    .associateWith { providers.environmentVariable(it).orNull }

val parallelInstall = providers.gradleProperty("parallelInstall").orNull == "true"

val verifyReleaseSigning by tasks.registering {
    doLast {
        val missing = signingEnvironment.filterValues { it.isNullOrBlank() }.keys
        check(missing.isEmpty()) { "Release signing requires ${missing.joinToString()}." }
        val keystore = file(signingEnvironment.getValue("ANDROID_KEYSTORE_PATH")!!)
        check(keystore.isFile && keystore.canRead()) { "The release keystore must be a readable file." }
        if (parallelInstall) {
            // Public certificate fingerprint of the installed Malysh 2 v0.3.17 APK.
            val expected = "863ede8231db4d44ab45d2ffb1a54ba67b0df05b7d5c2af4413b19c670d29dbd"
            val password = signingEnvironment.getValue("ANDROID_KEYSTORE_PASSWORD")!!.toCharArray()
            val keys = try {
                KeyStore.getInstance(keystore, password)
            } finally {
                password.fill('\u0000')
            }
            val alias = signingEnvironment.getValue("ANDROID_KEY_ALIAS")!!
            check(keys.isKeyEntry(alias)) { "Missing Malysh 2 signing entry" }
            val cert = checkNotNull(keys.getCertificate(alias)) { "Missing Malysh 2 certificate" }
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString("") { "%02x".format(it) }
            check(fingerprint == expected) { "Signing certificate does not match Malysh 2 v0.3.17" }
        }
    }
}

android {
    namespace = "ru.babycheck"
    compileSdk = 35
    defaultConfig {
        applicationId = if (parallelInstall) "ru.babycheck.parallel" else "ru.babycheck"
        resValue("string", "diary_launcher_name", if (parallelInstall) "Малыш 2" else "Дневник малыша")
        resValue("color", "diary_icon_background", if (parallelInstall) "#A8E8CE" else "#DCC9FD")
        minSdk = 26
        targetSdk = 35
        versionCode = 32
        versionName = "0.3.26"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("release") {
            storeFile = signingEnvironment["ANDROID_KEYSTORE_PATH"]?.takeIf { it.isNotBlank() }?.let { file(it) }
            storePassword = signingEnvironment["ANDROID_KEYSTORE_PASSWORD"]
            keyAlias = signingEnvironment["ANDROID_KEY_ALIAS"]
            keyPassword = signingEnvironment["ANDROID_KEY_PASSWORD"]
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.getByName("release") }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseSigning) }

dependencies {
    implementation(files("libs/tesseract4android-4.9.0.aar"))
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
