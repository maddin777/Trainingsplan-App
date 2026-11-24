import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

/*
 * /PF2620/ Release-Signatur aus lokalen, NICHT eingecheckten Properties.
 * Standard: <Projektwurzel>/keystore.properties; anderer Ort per `-PkeystoreProperties=<Pfad>`.
 * Erwartete Schlüssel: storeFile, storePassword, keyAlias, keyPassword. Fehlt die Datei oder ein Schlüssel,
 * bleibt die Release-APK unsigniert (Build bleibt grün). Anleitung: BAU-STATUS.md „Release-Signatur".
 */
val keystorePropsFile: File = (findProperty("keystoreProperties") as String?)?.let { file(it) }
    ?: rootProject.file("keystore.properties")
val keystoreProps: Properties? = keystorePropsFile.takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}?.takeIf { p -> listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !p.getProperty(it).isNullOrBlank() } }

// /PF3010/ :app – Application, Navigation, Feature-Screens, ViewModels, Theme.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "de.martin.trainingsplan"
    compileSdk = 35 // Abweichung /PF2020/: 35 statt 36 (installiert)
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "de.martin.trainingsplan"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.8.0-m8"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps != null) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // /PF2100/ R8 + Ressourcen-Shrinking
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // /PF2620/ nur mit lokaler keystore.properties signiert (sonst app-release-unsigned.apk)
            if (keystoreProps != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        // /PF8110/ hart codierte Texte sind Fehler
        error += "HardcodedText"
        checkReleaseBuilds = false
    }
}

kotlin {
    jvmToolchain(17)
}

// /PF2130/ ManifestPermissionTest: das zusammengeführte Manifest jeder Variante wird dem Unit-Test übergeben.
androidComponents {
    onVariants { variant ->
        val merged = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        tasks.matching { it.name == "test${cap}UnitTest" }.configureEach {
            val testTask = this as Test
            testTask.inputs.file(merged).withPropertyName("mergedManifest")
            testTask.doFirst {
                testTask.systemProperty("mergedManifest", merged.get().asFile.absolutePath)
            }
        }
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:platform"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(testFixtures(project(":core:domain")))
    // Robolectric-Smoke-Test der gesamten App (Hilt + Room + Compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
