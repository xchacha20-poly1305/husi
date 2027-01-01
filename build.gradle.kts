import org.gradle.kotlin.dsl.withType

plugins {
    id("husi.root-conventions")
}

// Use the Node installation supplied by the developer or CI.
plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin> {
    extensions.configure<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec> {
        download.set(false)
    }

    // Identical KLIBs can reuse an older version's npm workspace path.
    // Invalidate the import index and generated manifests only on lock upgrades.
    val resetWasmNpmManifests = tasks.register<Delete>("resetWasmNpmManifests") {
        val wasm = layout.buildDirectory.dir("wasm")
        delete(
            wasm.map { it.file("packages_imported/.visited-gradle") },
            wasm.map { it.file("package.json") },
            wasm.map { it.file("package-lock.json") },
        )
    }
    tasks.named("kotlinWasmUpgradePackageLock") {
        dependsOn(resetWasmNpmManifests)
    }
    tasks.named("kotlinWasmKotlinNpmCachesSetup") {
        mustRunAfter(resetWasmNpmManifests)
    }
    tasks.named("kotlinWasmRestorePackageLock") {
        mustRunAfter(resetWasmNpmManifests)
    }
}

subprojects {
    plugins.withType<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin> {
        extensions.configure<org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec> {
            download.set(false)
            command.set("node")
        }
    }
}

// Extend the vendored preference module's Husi target set without modifying the submodule.
subprojects {
    if (path == ":library:ComposePreference") {
        plugins.withId("org.jetbrains.kotlin.multiplatform") {
            extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension> {
                @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
                wasmJs { browser() }
                sourceSets.named("wasmJsMain") {
                    kotlin.srcDir("src/jvmWasmJsMain/kotlin")
                    dependencies {
                        implementation(libs.kotlinx.serialization.json)
                        // Align with composeApp so transitive @js-joda/core versions do not clash.
                        implementation(libs.kotlinx.datetime)
                    }
                }
            }
        }
    }
}
