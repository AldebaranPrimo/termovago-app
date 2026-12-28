// The watch module (Wear OS): a tile with the same lines as the permanent notification, the temperature alone for the watch face
// and a small screen with the same lines. It shows only what the phone sends; it has no thermometer and no position of its own.
// Same package name and same keys as the phone app: Google's Data Layer only connects the two if both match, and the Play Store
// puts it on the same listing. Libraries checked on Google's maven-metadata on 28 December 2026, latest stable: Tiles 1.6.2 (with
// ProtoLayout 1.4.2 and concurrent-futures 1.3.0, which it already brings along and are named here because the code uses them),
// complications 1.3.0, play-services-wearable 20.0.1 for the Data Layer.
import java.util.Properties

plugins {
    id("com.android.application")
}

// Upload key for Google Play, the same file as the phone app (see app/build.gradle.kts).
val playFile = rootProject.file("../segreti/firma-play.properties")
val playKey = Properties().apply { if (playFile.exists()) playFile.inputStream().use { load(it) } }

android {
    namespace = "it.marcopreti.termovago.wear"
    compileSdk = 37

    defaultConfig {
        applicationId = "it.marcopreti.termovago"
        // 33 = Wear OS 4, as on the phone: older watches do not receive it.
        minSdk = 33
        targetSdk = 37
        // Its own range, far from the phone's: on the Play Store every package of the same app needs a code never used before,
        // and the phone has already used the small ones.
        versionCode = 1_000_001
        versionName = "1.0.0"
    }

    androidResources {
        generateLocaleConfig = true
    }

    signingConfigs {
        if (playFile.exists()) create("play") {
            storeFile = playFile.resolveSibling(playKey.getProperty("storeFile"))
            storePassword = playKey.getProperty("password")
            keyAlias = playKey.getProperty("keyAlias")
            keyPassword = playKey.getProperty("password")
        }
    }

    // The same three as the phone: "debug" pairs with «Termovago prova», "release" and "play" with the real app.
    buildTypes {
        debug {
            applicationIdSuffix = ".prova"
        }
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
        create("play") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.findByName("play")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.concurrent:concurrent-futures:1.3.0")
    implementation("androidx.wear.watchface:watchface-complications-data-source:1.3.0")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    testImplementation("junit:junit:4.13.2")
}
