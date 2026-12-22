plugins { id("com.android.application") }

val ksFile = System.getenv("GHORFA_KEYSTORE") ?: ""
val ksPass = System.getenv("GHORFA_STORE_PASS") ?: ""
val ksAlias = System.getenv("GHORFA_KEY_ALIAS") ?: "ghorfa"
val ksKeyPass = System.getenv("GHORFA_KEY_PASS") ?: ksPass
val hasReleaseKey = ksFile.isNotEmpty() && file(ksFile).exists() && ksPass.isNotEmpty()

android {
    namespace = "eg.ghorfa.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "eg.ghorfa.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 5
        versionName = "1.4"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(ksFile)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.fragment:fragment:1.6.2")
    implementation("androidx.biometric:biometric:1.1.0")
}
