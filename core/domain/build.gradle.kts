// /PF3010/ :core:domain – reines Kotlin/JVM ohne Android-Abhängigkeit.
plugins {
    alias(libs.plugins.trainingsplan.jvm.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    `java-test-fixtures`
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.javax.inject)
    implementation(libs.dagger)
    ksp(libs.dagger.compiler)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.launcher)
    testImplementation(libs.assertk)
    testImplementation(libs.kotlinx.coroutines.test)
}
