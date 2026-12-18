import dev.detekt.gradle.Detekt
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import com.codingfeline.buildkonfig.compiler.FieldSpec.Type.INT
import com.codingfeline.buildkonfig.compiler.FieldSpec.Type.STRING
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.ExperimentalJsTestDsl
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.ReturnValueCheckerMode

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.android.lint")
    id("kotlin-parcelize")
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.buildkonfig)
    alias(libs.plugins.detekt)
}

val packageNameProvider = requireMetadata("PACKAGE_NAME")
val versionNameProvider = requireMetadata("VERSION_NAME")
val versionCodeProvider = requireMetadata("VERSION_CODE")
enum class DesktopPlatform(
    val id: String,
    private val aliases: Set<String>,
    val composeDependencyId: String,
    val nativeNames: Set<String>,
    val jnaName: String,
    /** OS token in libghostty desktop resources. */
    val ghosttyName: String,
) {
    Linux(
        id = "linux",
        aliases = setOf("linux"),
        composeDependencyId = "linux",
        nativeNames = setOf("linux"),
        jnaName = "linux",
        ghosttyName = "linux",
    ),
    Darwin(
        id = "darwin",
        aliases = setOf("darwin", "macos", "mac", "osx"),
        composeDependencyId = "macos",
        nativeNames = setOf("osx", "darwin"),
        jnaName = "darwin",
        ghosttyName = "macos",
    ),
    Windows(
        id = "windows",
        aliases = setOf("windows", "win"),
        composeDependencyId = "windows",
        nativeNames = setOf("windows"),
        jnaName = "win32",
        ghosttyName = "windows",
    ),
    ;

    private fun matches(rawValue: String): Boolean = rawValue.trim().lowercase() in aliases

    companion object {
        fun parse(rawValue: String): DesktopPlatform =
            entries.firstOrNull { it.matches(rawValue) }
                ?: error("Unsupported desktop platform '$rawValue'. Use linux, darwin, or windows.")

        fun parseHost(rawValue: String): DesktopPlatform {
            val value = rawValue.trim().lowercase()
            return when {
                value.contains("linux") -> Linux
                value.contains("darwin") || value.contains("mac") || value.contains("osx") -> Darwin
                value.startsWith("win") -> Windows
                else -> error("Unsupported host desktop platform '$rawValue'. Use linux, darwin, or windows.")
            }
        }
    }
}

enum class DesktopArch(
    val id: String,
    private val aliases: Set<String>,
    val composeDependencyId: String,
    val packageJarArchToken: String,
    val nativeNames: Set<String>,
    val jnaName: String,
    val nucleusName: String,
    /** Architecture token in libghostty desktop resources. */
    val ghosttyName: String,
) {
    Amd64(
        id = "amd64",
        aliases = setOf("amd64", "x86_64"),
        composeDependencyId = "x64",
        packageJarArchToken = "x64",
        nativeNames = setOf("x64", "amd64"),
        jnaName = "x86-64",
        nucleusName = "x64",
        ghosttyName = "x86_64",
    ),
    Arm64(
        id = "arm64",
        aliases = setOf("arm64", "aarch64"),
        composeDependencyId = "arm64",
        packageJarArchToken = "arm64",
        nativeNames = setOf("arm64", "aarch64"),
        jnaName = "aarch64",
        nucleusName = "aarch64",
        ghosttyName = "aarch64",
    ),
    ;

    private fun matches(rawValue: String): Boolean = rawValue.trim().lowercase() in aliases

    companion object {
        fun parse(rawValue: String): DesktopArch =
            entries.firstOrNull { it.matches(rawValue) }
                ?: error("Unsupported desktop arch '$rawValue'. Use amd64 or arm64.")
    }
}

data class DesktopTarget(
    val platform: DesktopPlatform,
    val arch: DesktopArch,
) {
    val id: String = "${platform.id}/${arch.id}"
    val nativeKeepPrefixes: Set<String> =
        platform.nativeNames
            .flatMap { platformName ->
                arch.nativeNames.flatMap { archName ->
                    listOf("natives/${platformName}_${archName}/", "natives/${platformName}-${archName}/")
                }
            }.toSet()
    val jnaNativeKeepPrefixes: Set<String> =
        setOf(
            "com/sun/jna/${platform.jnaName}-${arch.jnaName}/",
        )
    val nucleusNativeKeepPrefixes: Set<String> =
        setOf(
            "nucleus/native/${platform.jnaName}-${arch.nucleusName}/",
        )
    /** Where libghostty keeps its JNI library for every target, one directory each. */
    val ghosttyNativePrefix: String = "io/github/xchacha20_poly1305/libghostty/native/"
    val ghosttyNativeKeepPrefix: String = "$ghosttyNativePrefix${platform.ghosttyName}-${arch.ghosttyName}/"
    val skikoNativeKeepEntries: Set<String> =
        buildSet {
            val baseName = "skiko-${platform.composeDependencyId}-${arch.composeDependencyId}"
            add("$baseName.dll")
            add("$baseName.dll.sha256")
            add("lib$baseName.so")
            add("lib$baseName.so.sha256")
            add("lib$baseName.dylib")
            add("lib$baseName.dylib.sha256")
            if (platform == DesktopPlatform.Windows) {
                add("icudtl.dat")
            }
        }

    override fun toString(): String = id

    companion object {
        /**
         * androidx sqlite-bundled ships no `libsqliteJni` for these, so Room cannot open the
         * database and the app dies on startup. Each one carries its own upstream issue.
         * `darwin/amd64` is gone for good; `windows/arm64` comes back if upstream ever builds it.
         */
        private val missingBundledSqlite: Map<DesktopTarget, String> =
            mapOf(
                DesktopTarget(platform = DesktopPlatform.Darwin, arch = DesktopArch.Amd64) to
                    "https://issuetracker.google.com/issues/495864182",
                DesktopTarget(platform = DesktopPlatform.Windows, arch = DesktopArch.Arm64) to
                    "https://issuetracker.google.com/issues/426464784",
            )

        val supported: Set<DesktopTarget> =
            DesktopPlatform.entries
                .flatMap { platform ->
                    DesktopArch.entries.map { arch -> DesktopTarget(platform, arch) }
                }.minus(missingBundledSqlite.keys)
                .toSet()

        fun parse(rawValue: String): DesktopTarget {
            val tokens = rawValue.trim().split("/", limit = 2)
            require(tokens.size == 2) {
                "Invalid desktopTarget '$rawValue'. Use <platform>/<arch>, e.g. linux/amd64."
            }
            val parsedTarget = DesktopTarget(platform = DesktopPlatform.parse(tokens[0]), arch = DesktopArch.parse(tokens[1]))
            val missingSqliteIssue = missingBundledSqlite[parsedTarget]
            require(missingSqliteIssue == null) {
                "Desktop target '$rawValue' has no androidx sqlite-bundled binary, so the app " +
                    "cannot open its database. See $missingSqliteIssue."
            }
            require(parsedTarget in supported) {
                "Unsupported desktop target '$rawValue'. Supported targets: ${supported.joinToString()}."
            }
            return parsedTarget
        }

        fun parseHost(platformRawValue: String, archRawValue: String): DesktopTarget =
            DesktopTarget(
                platform = DesktopPlatform.parseHost(platformRawValue),
                arch = DesktopArch.parse(archRawValue),
            )
    }
}

fun resolveHostDesktopTarget(): DesktopTarget =
    DesktopTarget.parseHost(
        platformRawValue = providers.systemProperty("os.name").get(),
        archRawValue = providers.systemProperty("os.arch").get(),
    )

val requestedDesktopTargetRaw = providers.gradleProperty("desktopTarget").orNull?.trim().orEmpty()
val requestedDesktopTarget =
    if (requestedDesktopTargetRaw.isNotEmpty()) {
        DesktopTarget.parse(requestedDesktopTargetRaw)
    } else {
        null
    }
val hostDesktopTarget = resolveHostDesktopTarget()
val desktopTarget = requestedDesktopTarget ?: hostDesktopTarget

val libcoreAarFile = layout.projectDirectory.file("libs/libcore.aar").asFile
val checkLibcoreAar = tasks.register("checkLibcoreAar") {
    description = "Fails with an explanation when the Android libcore.aar has not been built yet."
    val aarPath = libcoreAarFile.path
    doFirst {
        if (!File(aarPath).isFile) {
            error("Missing Android libcore aar '$aarPath'. Build it first: make libcore_android.")
        }
    }
}


val bundledAssetFiles = listOf("geoip.tgz", "geosite.tgz")
val bundledAssetsDir = layout.projectDirectory.dir("src/jvmMain/composeResources/files/sing-box").asFile
val warnMissingAssets = tasks.register("warnMissingBundledAssets") {
    description = "Warns when the geoip/geosite assets have not been downloaded yet."
    val assetsDirPath = bundledAssetsDir.path
    val assetFileNames = bundledAssetFiles.toList()
    doFirst {
        val missing = assetFileNames.filterNot { File(assetsDirPath, it).isFile }
        if (missing.isNotEmpty()) {
            logger.warn(
                "Missing bundled route assets in '$assetsDirPath': ${missing.joinToString()}. " +
                    "The app will ship without geoip/geosite rule sets; run 'make assets' to download them.",
            )
        }
    }
}

tasks.matching { it.name.startsWith("compile") }.configureEach {
    if (name.contains("Android", ignoreCase = true)) {
        dependsOn(checkLibcoreAar)
    }
    if (!name.contains("Wasm", ignoreCase = true)) dependsOn(warnMissingAssets)
}

val desktopPackageName = packageNameProvider.get().trim()
val desktopVersion = versionNameProvider.get().trim()
val desktopTargetFormats = emptySet<TargetFormat>()
val desktopArtifactBaseName =
    "$desktopPackageName-${desktopTarget.platform.id}-${desktopTarget.arch.packageJarArchToken}-$desktopVersion"
val desktopProguardMappingFile =
    layout.buildDirectory.file("compose/mapping/$desktopArtifactBaseName-mapping.txt")

val desktopProguardJarsConfigFile =
    layout.buildDirectory.file("compose/tmp/proguardReleaseJars/jars-config.pro")

tasks.matching { it.name == "proguardReleaseJars" }.configureEach {
    val jarsConfigFile = desktopProguardJarsConfigFile
    outputs.file(desktopProguardMappingFile)
    doLast {
        restoreMultiReleaseClasses(jarsConfigFile.get().asFile)
    }
}

val generateDesktopProguardMappingConfig = tasks.register("generateDesktopProguardMappingConfig") {
    description = "Writes the ProGuard rule that keeps the desktop release mapping."
    val configurationFile = layout.buildDirectory.file("compose/mapping/print-mapping.pro")
    val mappingFile = desktopProguardMappingFile
    inputs.property("mappingFileName", "$desktopArtifactBaseName-mapping.txt")
    outputs.file(configurationFile)
    doLast {
        val mapping = mappingFile.get().asFile
        mapping.parentFile.mkdirs()
        configurationFile.get().asFile.writeText("-printmapping '${mapping.invariantSeparatorsPath}'\n")
    }
}

val collectDesktopLibraryProguardRules =
    tasks.register<CollectLibraryProguardRulesTask>("collectDesktopLibraryProguardRules") {
        description = "Merges the ProGuard rules that desktop dependencies ship in their jars."
        runtimeClasspath.from(configurations.named("desktopRuntimeClasspath"))
        outputFile.set(layout.buildDirectory.file("compose/proguard/library-rules.pro"))
    }

val extractTargetSkikoNatives =
    tasks.register<ExtractSkikoNativesTask>("extractTargetSkikoNatives") {
        description = "Extracts Skiko native binaries for the requested desktop target."
        runtimeClasspath.from(configurations.named("desktopRuntimeClasspath"))
        keepEntries.set(desktopTarget.skikoNativeKeepEntries)
        outputDir.set(layout.buildDirectory.dir("compose/skiko-natives/${desktopTarget.id}"))
    }

buildkonfig {
    packageName = "fr.husi"
    exposeObjectWithName = "BuildConfig"

    defaultConfigs {
        buildConfigField(STRING, "VERSION_NAME", versionNameProvider.get(), const = true)
        buildConfigField(INT, "VERSION_CODE", versionCodeProvider.get(), const = true)
    }
}

val generateDesktopPlatformInfo = tasks.register<GeneratePlatformInfoTask>("generateDesktopPlatformInfo") {
    val outputDir = layout.buildDirectory.dir("generated/platformInfo/desktop/${desktopTarget.id}")
    inputs.property("desktopTarget", desktopTarget.toString())
    this.outputDir.set(outputDir)
    packageName.set("fr.husi.platform")
    fileName.set("PlatformInfo.desktop.kt")
    platform.set(
        when (desktopTarget.platform) {
            DesktopPlatform.Linux -> "Linux"
            DesktopPlatform.Darwin -> "MacOs"
            DesktopPlatform.Windows -> "Windows"
        },
    )
}

val installBrowserAssets = tasks.register<Exec>("installBrowserAssets") {
    group = "web"
    description = "Install the pinned browser asset dependencies."
    workingDir("browser")
    commandLine("npm", "ci")
    inputs.files("browser/package.json", "browser/package-lock.json")
    outputs.dir("browser/node_modules")
}

val buildBrowserAssets = tasks.register<Exec>("buildBrowserAssets") {
    group = "web"
    description = "Bundle browser API, storage, file helpers and the startup indicator."
    dependsOn(installBrowserAssets)
    workingDir("browser")
    commandLine("npm", "run", "build")
    inputs.dir("browser/src")
    inputs.files(
        "browser/build.mjs",
        "browser/tsconfig.json",
        "browser/package.json",
        "browser/package-lock.json",
    )
    outputs.dir("browser/dist")
}

val ghosttyWasm = configurations.create("ghosttyWasm") {
    isCanBeConsumed = false
}

dependencies {
    add(
        ghosttyWasm.name,
        "io.github.xchacha20-poly1305:libghostty:${libs.versions.libghostty.get()}:ghostty-vt@wasm",
    )
    add("detektPlugins", project(":lint-rules"))
}

detekt {
    config.from(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = false
}

val detektGeneratedDir = layout.buildDirectory.dir("generated")
tasks.withType<Detekt>().configureEach {
    val generatedPath = detektGeneratedDir.get().asFile.toPath()
    exclude { element ->
        element.file.toPath().startsWith(generatedPath)
    }
}

val prepareWebResources = tasks.register<Sync>("prepareWebResources") {
    group = "web"
    description = "Collect browser assets and the Ghostty Wasm runtime."
    dependsOn(buildBrowserAssets)
    from("browser/dist")
    from(ghosttyWasm) { rename { "ghostty-vt.wasm" } }
    into(layout.buildDirectory.dir("generated/webResources"))
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    returnValueCheckerMode = ReturnValueCheckerMode.Full
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    returnValueCheckerModeForTests = ReturnValueCheckerMode.Disabled

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
        freeCompilerArgs.add("-Xname-based-destructuring=complete")
        freeCompilerArgs.add("-Xwarning-level=RETURN_VALUE_NOT_USED:error")
        freeCompilerArgs.add("-Xwarning-level=RETURN_VALUE_NOT_USED_COERCION:error")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
    }

    android {
        namespace = "fr.husi.lib"
        buildToolsVersion = "37.0.0"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = 24
        androidResources {
            enable = true
        }
        // jvmMain compiles against the desktop JDK, so only lint notices a JDK API that
        // Android lacks below minSdk.
        lint {
            checkOnly += "NewApi"
            abortOnError = true
        }
    }

    jvm("desktop")

    @OptIn(ExperimentalJsTestDsl::class)
    wasmJs {
        compilerOptions {
            freeCompilerArgs.add("-Xwasm-use-new-exception-proposal")
        }
        browser {
            test {
                chromium()
                firefox()
                webkit()
            }
            commonWebpackConfig {
                outputFileName = "husi.js"
            }
        }
        binaries.executable()
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("jvm") {
                withJvm()
                withCompilations {
                    it.target.platformType == KotlinPlatformType.androidJvm
                }
            }
            group("skiko") {
                withJvm()
                withWasmJs()
            }
        }
    }

    sourceSets {
        getByName("wasmJsMain") {
            resources.srcDir(prepareWebResources)
            dependencies {
                implementation(libs.filekit.dialogs.compose)
            }
        }

        getByName("commonMain") {
            dependencies {
                implementation(project(":proto"))
                implementation(libs.androidx.datastore.preferences.core)
                implementation(libs.jetbrains.compose.ui)
                implementation(libs.jetbrains.compose.foundation)
                implementation(libs.jetbrains.compose.material3)
                implementation(libs.jetbrains.compose.material3.adaptive.navigation.suite)
                implementation(libs.jetbrains.compose.components.resources)
                implementation(libs.jetbrains.compose.ui.tooling.preview)
                implementation(libs.jetbrains.lifecycle.runtime.compose)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.datetime)
                implementation(libs.kotlinx.collections.immutable)
                implementation(libs.fastscroller.core)
                implementation(libs.haze.blur.material3)
                implementation(libs.libghostty.compose)
                implementation(libs.aboutlibraries.compose.m3)
                implementation(project(":library:ComposePreference"))
                implementation(project.dependencies.platform(libs.koin.bom))
                implementation(libs.koin.compose.viewmodel)
                implementation(libs.koin.compose.navigation3)
                implementation(libs.jetbrains.lifecycle.viewmodel.navigation3)
                implementation(libs.jetbrains.navigation3.ui)
            }
        }
        getByName("jvmMain") {
            dependencies {
                implementation(libs.okhttp)
                implementation(libs.retrofit)
                implementation(libs.retrofit.converter.kotlinx.serialization)
                implementation(libs.jetbrains.compose.animation.graphics)
                implementation(libs.androidx.datastore.preferences)
                implementation(libs.androidx.sqlite.bundled)
                implementation(libs.androidx.room.runtime)

                implementation(libs.ini4j)
                implementation(libs.okio)
                implementation(libs.bcprov)
                implementation(libs.bctls)
                implementation(libs.filekit.dialogs.compose)
                implementation(libs.zxing.core)
                implementation(libs.kpuri)
                implementation(libs.yan)
                implementation(project(":library:DragDropSwipeLazyColumn"))

            }
        }
        val androidMain = getByName("androidMain") {
            languageSettings.optIn("androidx.tv.material3.ExperimentalTvMaterial3Api")
            dependencies {
                implementation(
                    fileTree("libs") {
                        include("*.aar")
                    },
                )

                implementation(libs.kotlinx.coroutines.android)

                implementation(libs.androidx.appcompat)
                implementation(libs.androidx.work.multiprocess)
                implementation(libs.androidx.compose.ui.tooling)
                implementation(libs.androidx.activity.compose)

                implementation(libs.koin.android)

                implementation(libs.shizuku.api)
                implementation(libs.shizuku.provider)
                implementation(libs.hidden.api.bypass)

                implementation(libs.accompanist.drawablepainter)

                implementation(libs.androidx.camera.lifecycle)
                implementation(libs.androidx.camera.camera2)
                implementation(libs.androidx.camera.compose)
                implementation(libs.androidx.concurrent.futures.ktx)

                implementation(libs.smali.dexlib2.get().toString()) {
                    exclude(group = "com.google.guava", module = "guava")
                }

                implementation(libs.process.phoenix)

                implementation(libs.androidx.tv.material)
            }
        }
        getByName("commonTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("jvmTest") {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.mockk)
                implementation(project.dependencies.platform(libs.junit.bom))
                implementation(libs.junit.jupiter.api)
                runtimeOnly(libs.junit.platform.launcher)
                runtimeOnly(libs.junit.jupiter.engine)
            }
        }
        val desktopMain = getByName("desktopMain") {
            kotlin.srcDir(generateDesktopPlatformInfo)
            if (desktopTarget.platform == DesktopPlatform.Windows) {
                resources.srcDir("src/desktopMain/windowsResources")
            }
            dependencies {
                implementation(libs.clikt)
                implementation(libs.jna)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.nucleus.tray)
                implementation(libs.nucleus.core.runtime)
                implementation(libs.nucleus.notification)
                implementation(libs.nucleus.darkmode.detector)
                implementation(libs.nucleus.autolaunch)
                implementation(libs.nucleus.scheduler)
            }
        }
        getByName("desktopTest") {
            dependencies {
                implementation(libs.nucleus.scheduler.testing)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "fr.husi.DesktopMainKt"
        nativeDistributions {
            if (desktopTargetFormats.isNotEmpty()) {
                targetFormats(*desktopTargetFormats.toTypedArray())
            }
            packageName = desktopPackageName
            packageVersion = desktopVersion
            description = "Husi desktop proxy integration tool"
            vendor = "Husi contributors"
            copyright = "GPL-3.0-or-later"
            licenseFile.set(rootProject.layout.projectDirectory.file("LICENSE"))
        }
        buildTypes.release.proguard {
            // Not real obfuscate, just for output mapping.
            obfuscate.set(true)
            configurationFiles.from(
                project.file("r8-desktop.pro"),
                collectDesktopLibraryProguardRules,
                generateDesktopProguardMappingConfig,
            )
        }
    }
}

compose.resources {
    packageOfResClass = "fr.husi.resources"
}

val commonAboutLibrariesDir = layout.projectDirectory.dir("src/commonMain/aboutlibraries")
val desktopAboutLibrariesDir = layout.projectDirectory.dir("src/desktopMain/aboutlibraries")
val desktopAboutLibrariesConfig = layout.buildDirectory.dir("aboutlibraries-desktop-config")
val webAboutLibrariesConfig = layout.buildDirectory.dir("aboutlibraries-web-config")
val browserAboutLibrariesConfig = layout.buildDirectory.dir("aboutlibraries-browser")
val exportDesktopAboutLibraries = gradle.startParameter.taskNames.any { taskName ->
    taskName.substringAfterLast(':').equals("exportLibraryDefinitionsDesktop", ignoreCase = true)
}
val exportWebAboutLibraries = gradle.startParameter.taskNames.any { taskName ->
    taskName.substringAfterLast(':').equals("exportLibraryDefinitionsWasmJs", ignoreCase = true)
}

val collectBrowserAboutLibraries = tasks.register<Exec>("collectBrowserAboutLibraries") {
    description = "Collect SPDX license identifiers for browser production dependencies."
    dependsOn(installBrowserAssets)
    workingDir("browser")
    commandLine("npm", "run", "collect-licenses")
    inputs.files("browser/package.json", "browser/package-lock.json")
    outputs.file("browser/generated/npm-licenses.json")
}

val convertBrowserAboutLibraries = tasks.register<Exec>("convertBrowserAboutLibraries") {
    description = "Convert the npm license-checker report to AboutLibraries metadata."
    dependsOn(collectBrowserAboutLibraries)
    workingDir("browser")
    commandLine("node", "convert-licenses.mjs", browserAboutLibrariesConfig.get().asFile.absolutePath)
    inputs.file("browser/convert-licenses.mjs")
    inputs.file("browser/generated/npm-licenses.json")
    outputs.dir(browserAboutLibrariesConfig)
}

val mergeWebAboutLibraries = tasks.register<Sync>("mergeWebAboutLibraries") {
    description = "Merge shared license presets with npm dependencies for the web dashboard."
    from(commonAboutLibrariesDir) { exclude("libraries/go_*.json") }
    from(convertBrowserAboutLibraries)
    into(webAboutLibrariesConfig)
}

val mergeDesktopAboutLibraries = tasks.register<Sync>("mergeDesktopAboutLibraries") {
    description = "Merges shared and desktop-only AboutLibraries presets."
    from(commonAboutLibrariesDir)
    from(desktopAboutLibrariesDir)
    if (desktopTarget.platform == DesktopPlatform.Windows) {
        from(layout.projectDirectory.dir("src/desktopMain/windowsAboutLibraries"))
    }
    into(desktopAboutLibrariesConfig)
}

aboutLibraries {
    offlineMode = true
    collect {
        // Each platform export runs separately because the plugin shares configPath across tasks.
        configPath = when {
            exportWebAboutLibraries -> webAboutLibrariesConfig.get().asFile
            exportDesktopAboutLibraries -> desktopAboutLibrariesConfig.get().asFile
            else -> commonAboutLibrariesDir.asFile
        }
    }
    export {
        variant = "android"
        outputFile = file("src/androidMain/composeResources/files/aboutlibraries.json")
    }
    exports {
        create("desktop") {
            outputFile = file("src/desktopMain/composeResources/files/aboutlibraries.json")
        }
        create("wasmJs") {
            outputFile = file("src/wasmJsMain/composeResources/files/aboutlibraries.json")
        }
    }
}

tasks.named("exportLibraryDefinitionsDesktop") {
    dependsOn(mergeDesktopAboutLibraries)
}

tasks.named("exportLibraryDefinitionsWasmJs") {
    dependsOn(mergeWebAboutLibraries)
}

ksp {
    arg("room.incremental", "true")
    arg("room.schemaLocation", "${projectDir}/schemas")
}

dependencies {
    kspAndroid(libs.androidx.room.compiler)
    add("kspDesktop", libs.androidx.room.compiler)
}

tasks.matching { it.name == "packageReleaseUberJarForCurrentOS" }.configureEach {
    if (this is Jar) {
        manifest {
            attributes("Multi-Release" to "true")
        }

        // Signatures of input JARs are invalid after shrinking and repackaging.
        exclude(
            "META-INF/maven/**",
            "META-INF/native-image/**",
            "META-INF/proguard/**",
            "META-INF/com.android.tools/**",
            "META-INF/versions/*/module-info.class",
            "META-INF/versions/*/OSGI-INF/**",
            "META-INF/*.SF",
            "META-INF/*.RSA",
            "META-INF/*.DSA",
            "META-INF/*.EC",
        )

        // Exclude non-target native binaries from dependency family buckets.

        val nativeKeepPrefixes = desktopTarget.nativeKeepPrefixes
        val jnaNativeKeepPrefixes = desktopTarget.jnaNativeKeepPrefixes
        val nucleusNativeKeepPrefixes = desktopTarget.nucleusNativeKeepPrefixes
        val ghosttyNativePrefix = desktopTarget.ghosttyNativePrefix
        val ghosttyNativeKeepPrefix = desktopTarget.ghosttyNativeKeepPrefix
        val skikoNativeKeepEntries = desktopTarget.skikoNativeKeepEntries
        val targetJar = layout.buildDirectory.file("compose/jars/$desktopArtifactBaseName.jar")

        outputs.file(targetJar)

        // Compose's flattenReleaseJars strips skiko-awt-runtime-all to the host OS/arch.
        // Re-inject the target platform's Skiko binaries when cross-building.
        if (desktopTarget != hostDesktopTarget) {
            from(extractTargetSkikoNatives)
        }

        eachFile {
            val entryPath = path
            // Keep only the target bucket of the natives/ family (androidx sqlite's
            // libsqliteJni). Dev classpath jars stay fat (untouched here).
            if (entryPath.startsWith("natives/") && nativeKeepPrefixes.none(entryPath::startsWith)) {
                exclude()
                return@eachFile
            }

            val isJnaNativeBinary =
                entryPath.startsWith("com/sun/jna/") &&
                    (entryPath.endsWith(".so") ||
                        entryPath.endsWith(".dll") ||
                        entryPath.endsWith(".jnilib") ||
                        entryPath.endsWith(".a"))
            if (isJnaNativeBinary && jnaNativeKeepPrefixes.none(entryPath::startsWith)) {
                exclude()
                return@eachFile
            }

            if (
                entryPath.startsWith("nucleus/native/") &&
                nucleusNativeKeepPrefixes.none(entryPath::startsWith)
            ) {
                exclude()
                return@eachFile
            }

            if (
                entryPath.startsWith(ghosttyNativePrefix) &&
                !entryPath.startsWith(ghosttyNativeKeepPrefix)
            ) {
                exclude()
                return@eachFile
            }

            val fileName = entryPath.substringAfterLast('/')
            if (
                (fileName.contains("skiko-", ignoreCase = false) || fileName == "icudtl.dat") &&
                fileName !in skikoNativeKeepEntries
            ) {
                exclude()
            }
        }

        includeEmptyDirs = false

        doLast {
            val sourceJar = archiveFile.get().asFile
            val requestedJar = targetJar.get().asFile
            require(sourceJar.isFile) {
                "Expected uberjar '${sourceJar.path}' was not generated."
            }

            if (sourceJar.path == requestedJar.path) {
                return@doLast
            }

            sourceJar.copyTo(requestedJar, overwrite = true)
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

// Webpack emits index.html with Wasm preloads and the inlined startup indicator.
tasks.withType<AbstractCopyTask>().matching {
    it.name.startsWith("wasmJsBrowser") && it.name.endsWith("Distribution")
}.configureEach {
    exclude("browser.js", "index.template.html", "loading-indicator.js", "loading-indicator.css")
}

val checkDuplicateStrings = tasks.register<CheckDuplicateStringsTask>("checkDuplicateStrings") {
    group = "verification"
    description = "Checks for duplicate English string resources across Compose Resources."
    stringResourceFiles.from(
        fileTree(layout.projectDirectory.dir("src")) {
            include("*/composeResources/values/strings.xml")
        },
    )
}

val webZip = tasks.register<Zip>("webZip") {
    group = "web"
    description = "Package the browser dashboard for release."
    dependsOn("wasmJsBrowserDistribution")
    from(layout.buildDirectory.dir("dist/wasmJs/productionExecutable"))
    archiveFileName.set("dashboard.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
