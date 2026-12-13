plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 공용 릴리스 서명: ~/.android/signing/signing.properties (레포 밖, 모든 프로젝트 공용)
// 없으면 release가 unsigned로 빌드된다. 다른 프로젝트에도 이 블록을 그대로 복사해 쓴다.
val releaseSigningPropsFile =
    file("${System.getProperty("user.home")}/.android/signing/signing.properties")
val releaseSigningProps: Map<String, String> =
    if (releaseSigningPropsFile.exists()) {
        releaseSigningPropsFile.readLines()
            .filter { it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    } else {
        emptyMap()
    }
val hasReleaseSigning = releaseSigningPropsFile.exists()
if (!hasReleaseSigning) {
    logger.warn("릴리스 서명 없음(${releaseSigningPropsFile}) - unsigned로 빌드됩니다")
}

android {
    namespace = "dev.imdeo.adb_tcpip"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "dev.imdeo.adb_tcpip"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseSigningProps.getValue("storeFile"))
                storePassword = releaseSigningProps.getValue("storePassword")
                keyAlias = releaseSigningProps.getValue("keyAlias")
                keyPassword = releaseSigningProps.getValue("keyPassword")
                storeType = releaseSigningProps["storeType"] ?: "pkcs12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
