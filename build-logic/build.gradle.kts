// /PF2100/ Convention-Plugins für gemeinsame Android-/Kotlin-Einstellungen.
plugins {
    `kotlin-dsl`
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(17)) }
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("jvmLibrary") {
            id = "trainingsplan.jvm.library"
            implementationClass = "JvmLibraryConventionPlugin"
        }
        register("androidLibrary") {
            id = "trainingsplan.android.library"
            implementationClass = "AndroidLibraryConventionPlugin"
        }
    }
}
