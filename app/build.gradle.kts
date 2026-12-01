plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// Semantic version — see /version.properties at repo root
fun readVersionProp(key: String, fallback: String): String {
    val f = rootProject.file("version.properties")
    if (!f.exists()) return fallback
    return f.readLines()
        .map { it.trim() }
        .firstOrNull { it.startsWith("$key=") }
        ?.substringAfter("=")?.trim()
        ?: fallback
}
val vMajor = readVersionProp("major", "1")
val vMinor = readVersionProp("minor", "0")

android {
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/keystore/mariaplayer.jks"
            val ksFile = file(ksPath)
            val ksPassFile = file("${rootDir}/keystore/mariaplayer-keystore-password.txt")
            val ksPass = System.getenv("KEYSTORE_PASS")?.takeIf { it.isNotBlank() }
                ?: if (ksPassFile.exists()) ksPassFile.readText().trim() else null
            if (ksFile.exists() && !ksPass.isNullOrBlank()) {
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "mariaplayer"
                keyPassword = System.getenv("KEY_PASS")?.takeIf { it.isNotBlank() } ?: ksPass
            }
        }
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    namespace = "ir.mariaplayer"
    compileSdk = 36
    defaultConfig {
        applicationId = "ir.mariaplayer"
        minSdk = 26
        targetSdk = 36
        val vc = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionCode = vc
        versionName = "$vMajor.$vMinor.$vc"
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }
    splits {
        abi {
            isEnable = false
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// C54: unique versionCode per ABI so Cafe Bazaar accepts all 4 split APKs.
// base * 10 + abi_offset  ->  1 = arm64-v8a, 2 = armeabi-v7a, 3 = x86, 4 = x86_64
androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters
                .find { it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI }
                ?.identifier
            // Cafe Bazaar / Play Store ABI rule:
            //   universal/AAB(ALL) < armeabi-v7a(ARM32) < arm64-v8a(ARM64)
            // AAB has no ABI filter so it lands in the "null" slot (same as
            // universal.apk). That collision is harmless — a store accepts
            // either an AAB or APKs, never both.
            val offset = when (abi) {
                null          -> 1  // universal APK or AAB
                "armeabi-v7a" -> 2  // ARM32
                "arm64-v8a"   -> 3  // ARM64 — highest among ARM
                "x86"         -> 4
                "x86_64"      -> 5
                else          -> 6
            }
            val base = output.versionCode.orNull ?: return@forEach
            output.versionCode.set(base * 10 + offset)
        }
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.material3:material3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
