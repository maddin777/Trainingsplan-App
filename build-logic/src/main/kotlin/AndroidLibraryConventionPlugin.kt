import com.android.build.gradle.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

/** Android-Library-Modul (:core:data, :core:platform): compileSdk 35, minSdk 26, JDK 17. */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        pluginManager.apply("org.jetbrains.kotlin.android")
        extensions.configure<LibraryExtension> {
            compileSdk = AppConfig.COMPILE_SDK
            buildToolsVersion = "35.0.0"
            defaultConfig {
                minSdk = AppConfig.MIN_SDK
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            testOptions {
                unitTests.isIncludeAndroidResources = true
            }
        }
        extensions.configure<KotlinAndroidProjectExtension> {
            jvmToolchain(17)
        }
    }
}

object AppConfig {
    // Abweichung /PF2020/: installiert ist API 35, daher compileSdk/targetSdk 35 statt 36.
    const val COMPILE_SDK = 35
    const val TARGET_SDK = 35
    const val MIN_SDK = 26
}
