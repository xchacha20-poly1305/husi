plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.asm)

    // Gradle Plugins
    implementation(libs.agp.gradle.plugin)
    implementation(libs.kotlin.gradle.plugin)
}
