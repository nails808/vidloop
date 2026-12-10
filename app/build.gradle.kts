plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val releaseKeystoreFile = providers.environmentVariable("ANDROID_KEYSTORE_FILE").orNull
val releaseKeystorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull
val releaseKeystoreType = providers.environmentVariable("ANDROID_KEYSTORE_TYPE").orNull
    ?.takeIf { it.isNotBlank() } ?: "PKCS12"

android {
    namespace = "com.loopvid.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.loopvid.tv"
        minSdk = 23
        targetSdk = 35
        versionCode = providers.environmentVariable("VERSION_CODE").orElse("1").get().toInt()
        versionName = providers.environmentVariable("VERSION_NAME").orElse("1.0").get()
    }

    signingConfigs {
        create("release") {
            if (
                releaseKeystoreFile != null &&
                releaseKeystorePassword != null &&
                releaseKeyAlias != null &&
                releaseKeyPassword != null
            ) {
                storeFile = file(releaseKeystoreFile)
                storeType = releaseKeystoreType
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

tasks.configureEach {
    if (name.contains("Release", ignoreCase = true) && name.startsWith("assemble")) {
        doFirst {
            val missing = listOf(
                "ANDROID_KEYSTORE_FILE" to releaseKeystoreFile,
                "ANDROID_KEYSTORE_PASSWORD" to releaseKeystorePassword,
                "ANDROID_KEY_ALIAS" to releaseKeyAlias,
                "ANDROID_KEY_PASSWORD" to releaseKeyPassword,
            ).filter { (_, value) -> value.isNullOrBlank() }.map { (name, _) -> name }
            check(missing.isEmpty()) {
                "Cannot build a signed release APK: missing ${missing.joinToString()} environment variable(s)."
            }
            check(releaseKeystoreFile?.let { file(it).isFile } == true) {
                "Cannot build a signed release APK: the configured keystore file is unavailable."
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    testImplementation(libs.junit)
}
