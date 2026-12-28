// The app module: only Java, MapLibre for the map (13.8.0 = latest stable on 15 December 2026) and two libraries for the watch:
// play-services-wearable to send it the temperature (20.0.1, the same as :wear) and wear-remote-interactions to open the Play Store
// on it (1.2.0; both latest stable on 28 December 2026).
// MapLibre already brings along androidx.core, which is named here, in the same version, to use its FileProvider in "Share the
// files". JUnit is needed only for the tests of the pure logic (decoding, files, colours, times). minSdk 33 (Android 13): below it
// other code would be needed, for permissions and for the choice of language.
import java.util.Properties

plugins {
    id("com.android.application")
}

// Upload key for Google Play, in segreti/ ("secrets", excluded from git). Without that file "play" is not signed.
val playFile = rootProject.file("../segreti/firma-play.properties")
val playKey = Properties().apply { if (playFile.exists()) playFile.inputStream().use { load(it) } }

android {
    namespace = "it.marcopreti.termovago"
    compileSdk = 37

    defaultConfig {
        applicationId = "it.marcopreti.termovago"
        minSdk = 33
        targetSdk = 37
        versionCode = 21
        versionName = "0.18.0"

        buildConfigField("String", "PAGE", "\"https://termovago.tomita.it\"")

        // MapLibre brings native code for four types of processor: only the phone's one is kept.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // The list of languages in Android's settings, where the one for Termovago alone can be chosen. For this reason every phone
    // receives them all, and not only its own: they weigh a few kB.
    androidResources {
        generateLocaleConfig = true
    }
    bundle {
        language {
            enableSplit = false
        }
    }

    signingConfigs {
        if (playFile.exists()) create("play") {
            storeFile = playFile.resolveSibling(playKey.getProperty("storeFile"))
            storePassword = playKey.getProperty("password")
            keyAlias = playKey.getProperty("keyAlias")
            keyPassword = playKey.getProperty("password")
        }
    }

    buildTypes {
        // The test app, with a package name of its own: it installs alongside the real one and does not touch its recordings.
        debug {
            applicationIdSuffix = ".prova"
            // To try the links with the server on the PC: -PtestPage=http://localhost:8797, with "adb reverse tcp:8797 tcp:8797" (README).
            findProperty("testPage")?.let {
                buildConfigField("String", "PAGE", "\"$it\"")
            }
        }
        // The real app, installed from the PC: it is signed with this machine's development key, the same as ever.
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
        // Package for the Play Store (bundlePlay), which rejects the development key. Google signs it again with its own: an app
        // installed from the PC is not updated by the Play Store, it must be uninstalled first.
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
    implementation("org.maplibre.gl:android-sdk:13.8.0")
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("androidx.wear:wear-remote-interactions:1.2.0")
    testImplementation("junit:junit:4.13.2")
}
