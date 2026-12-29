import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import java.io.File
import java.net.URLClassLoader
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.jar.Attributes
import java.util.jar.JarFile
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val INJARS_PREFIX = "-injars "
private const val OUTJARS_PREFIX = "-outjars "
private const val VERSIONS_PREFIX = "META-INF/versions/"
private const val CLASS_SUFFIX = ".class"
private const val MODULE_INFO_CLASS = "module-info.class"
private const val MANIFEST_ENTRY = "META-INF/MANIFEST.MF"
private const val META_INF_PREFIX = "META-INF/"
private const val MULTI_RELEASE_ATTRIBUTE = "Multi-Release"
private val SIGNATURE_EXTENSIONS = listOf(".SF", ".RSA", ".DSA", ".EC")

private data class JarMapping(
    val inputJar: File,
    val outputJar: File,
)

/**
 * Restores Multi-Release JAR versioned classes (`META-INF/versions/<release>/**/*.class`)
 * that ProGuard strips from its output JARs.
 *
 * ProGuard does not support Multi-Release JARs and drops all `META-INF/versions/` entries,
 * which breaks libraries such as BouncyCastle JSSE (`ExportSSLSession_9`) on Java 9+.
 * Restoring them on the ProGuard outputs fixes both `runRelease` and downstream uberjar
 * packaging (`flattenReleaseJars` -> `packageReleaseUberJarForCurrentOS`).
 */
fun repairDesktopProguardJars(jarsConfigFile: File) {
    require(jarsConfigFile.isFile) {
        "Expected ProGuard jars configuration at '${jarsConfigFile.path}'."
    }

    val mappings = parseJarMappings(jarsConfigFile)
    repairListItemFrames(mappings.map { it.outputJar }.filter { it.isFile })
    var restoredJarCount = 0

    for ((inputJar, outputJar) in mappings) {
        if (!inputJar.isFile || !outputJar.isFile) continue
        if (restoreJarMultiReleaseClasses(inputJar, outputJar)) {
            restoredJarCount++
        }
    }

    require(restoredJarCount > 0) {
        "No Multi-Release JAR entries were restored using '${jarsConfigFile.path}'."
    }
}

// ProGuard 7.8.0 emits invalid stack maps for Material 3 1.13.0's InteractiveListItem
// even with -keep. Recompute frames from the final bytecode before packaging.
private fun repairListItemFrames(jars: List<File>) {
    val entry = "androidx/compose/material3/ListItemKt.class"
    val material = jars.single { it.name.startsWith("material3-desktop-") }
    val urls = jars.map { it.toURI().toURL() }.toTypedArray()
    FileSystems.newFileSystem(material.toPath()).use { archive ->
        val path = archive.getPath(entry)
        val reader = ClassReader(Files.readAllBytes(path))
        val repaired = URLClassLoader(urls, ClassLoader.getPlatformClassLoader()).use { loader ->
            val writer = object : ClassWriter(ClassWriter.COMPUTE_FRAMES) {
                override fun getClassLoader(): ClassLoader = loader
            }
            reader.accept(writer, ClassReader.SKIP_FRAMES)
            writer.toByteArray()
        }
        Files.write(path, repaired)
    }
}

private fun parseJarMappings(jarsConfigFile: File): List<JarMapping> {
    val mappings = mutableListOf<JarMapping>()
    var pendingInputJar: File? = null

    for (rawLine in jarsConfigFile.readLines()) {
        val line = rawLine.trim()
        when {
            line.startsWith(INJARS_PREFIX) -> {
                val path = unquoteProguardPath(line.removePrefix(INJARS_PREFIX))
                pendingInputJar = File(path)
            }

            line.startsWith(OUTJARS_PREFIX) -> {
                val inputJar = pendingInputJar
                pendingInputJar = null
                if (inputJar != null) {
                    val path = unquoteProguardPath(line.removePrefix(OUTJARS_PREFIX))
                    mappings += JarMapping(inputJar = inputJar, outputJar = File(path))
                }
            }
        }
    }

    return mappings
}

private fun unquoteProguardPath(rawValue: String): String {
    val trimmed = rawValue.trim()
    return when {
        trimmed.length >= 2 && trimmed.startsWith('\'') && trimmed.endsWith('\'') ->
            trimmed.substring(1, trimmed.length - 1)

        trimmed.length >= 2 && trimmed.startsWith('"') && trimmed.endsWith('"') ->
            trimmed.substring(1, trimmed.length - 1)

        else -> trimmed
    }
}

private fun restoreJarMultiReleaseClasses(inputJar: File, outputJar: File): Boolean {
    val versionedEntries = JarFile(inputJar).use { jar ->
        if (!jar.isMultiRelease) return false
        jar.entries().asSequence()
            .filter { entry ->
                !entry.isDirectory &&
                    entry.name.startsWith(VERSIONS_PREFIX) &&
                    entry.name.endsWith(CLASS_SUFFIX) &&
                    entry.name.substringAfterLast('/') != MODULE_INFO_CLASS
            }
            .map { it.name }
            .sorted()
            .toList()
    }

    if (versionedEntries.isEmpty()) return false

    val tempJar = File(outputJar.parentFile, "${outputJar.name}.mr.tmp")
    try {
        val existingEntries = HashSet<String>()
        ZipOutputStream(tempJar.outputStream().buffered()).use { zipOutput ->
            ZipFile(outputJar).use { existingZip ->
                for (entry in existingZip.entries()) {
                    if (entry.isDirectory) continue
                    if (isJarSignatureEntry(entry.name)) continue
                    if (!existingEntries.add(entry.name)) continue
                    zipOutput.putNextEntry(ZipEntry(entry.name))
                    if (entry.name == MANIFEST_ENTRY) {
                        val manifest = existingZip.getInputStream(entry).use(::Manifest)
                        manifest.mainAttributes.putValue(MULTI_RELEASE_ATTRIBUTE, "true")
                        manifest.write(zipOutput)
                    } else {
                        existingZip.getInputStream(entry).use { input ->
                            input.copyTo(zipOutput)
                        }
                    }
                    zipOutput.closeEntry()
                }
            }

            if (MANIFEST_ENTRY !in existingEntries) {
                val manifest = Manifest().apply {
                    mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
                    mainAttributes.putValue(MULTI_RELEASE_ATTRIBUTE, "true")
                }
                zipOutput.putNextEntry(ZipEntry(MANIFEST_ENTRY))
                manifest.write(zipOutput)
                zipOutput.closeEntry()
            }

            ZipFile(inputJar).use { sourceZip ->
                for (entryName in versionedEntries) {
                    if (!existingEntries.add(entryName)) continue
                    val entry = sourceZip.getEntry(entryName) ?: continue
                    zipOutput.putNextEntry(ZipEntry(entryName))
                    sourceZip.getInputStream(entry).use { input ->
                        input.copyTo(zipOutput)
                    }
                    zipOutput.closeEntry()
                }
            }
        }

        Files.move(tempJar.toPath(), outputJar.toPath(), StandardCopyOption.REPLACE_EXISTING)
    } finally {
        if (tempJar.exists()) {
            tempJar.delete()
        }
    }

    return true
}

private fun isJarSignatureEntry(entryName: String): Boolean {
    if (!entryName.startsWith(META_INF_PREFIX)) return false
    val relativeName = entryName.removePrefix(META_INF_PREFIX)
    if ('/' in relativeName) return false
    return SIGNATURE_EXTENSIONS.any { relativeName.endsWith(it, ignoreCase = true) }
}
