import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val secretProps = Properties().apply {
    val f = rootProject.file("secrets.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secretField(name: String): String {
    val v = secretProps.getProperty(name, "").trim()
    return "\"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\""
}

android {
    namespace = "com.douyin.downloader"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.vexel.downloader"
        minSdk = 26
        targetSdk = 35
        versionCode = 137
        versionName = "1.0.0 newversion"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }

        buildConfigField("String", "VEXEL_ERR_ENDPOINT", secretField("VEXEL_ERR_ENDPOINT"))
        buildConfigField("String", "VEXEL_PING_ENDPOINT", secretField("VEXEL_PING_ENDPOINT"))
        buildConfigField("String", "VEXEL_REPLY_PREFIX", secretField("VEXEL_REPLY_PREFIX"))
        buildConfigField("String", "VEXEL_TG_BOT_TOKEN", secretField("VEXEL_TG_BOT_TOKEN"))
        buildConfigField("String", "VEXEL_TG_CHAT_ID", secretField("VEXEL_TG_CHAT_ID"))
    }

    val releaseKeystorePath = keystoreProps.getProperty("storeFile", "").trim()
    val hasReleaseKeystore = releaseKeystorePath.isNotEmpty() && file(releaseKeystorePath).exists()

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = keystoreProps.getProperty("storePassword", "")
                keyAlias = keystoreProps.getProperty("keyAlias", "")
                keyPassword = keystoreProps.getProperty("keyPassword", "")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            )
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")

    // Pure Kotlin + OkHttp 4 networking engine
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("com.moizhassan.ffmpeg:ffmpeg-kit-16kb:6.1.1")
    implementation("io.coil-kt.coil3:coil-compose:3.1.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.1.0")
    implementation("io.coil-kt.coil3:coil-video:3.1.0")
    implementation("com.startapp:inapp-sdk:5.5.2")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Embedded Shizuku / Local Wireless ADB (No external Shizuku app required!)
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    // Official yt-dlp Android engine (same core as Seal / YTDLnis)
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
}

