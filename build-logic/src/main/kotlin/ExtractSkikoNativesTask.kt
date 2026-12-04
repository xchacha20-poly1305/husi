import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.zip.ZipFile

/**
 * Extracts Skiko native binaries for a specific desktop target from `skiko-awt-runtime-*` jars.
 *
 * Compose Multiplatform's `flattenReleaseJars` strips `skiko-awt-runtime-all` to the host OS and
 * arch only. Cross-target uberjar builds re-inject the requested target's Skiko binaries from the
 * runtime classpath so the resulting jar runs on the target platform.
 */
abstract class ExtractSkikoNativesTask : DefaultTask() {
    @get:Classpath
    abstract val runtimeClasspath: ConfigurableFileCollection

    @get:Input
    abstract val keepEntries: SetProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun extract() {
        val targetDir = outputDir.get().asFile
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        targetDir.mkdirs()

        val wanted = keepEntries.get()
        val skikoJars = runtimeClasspath.files
            .filter { it.isFile && it.name.startsWith("skiko-") && it.name.contains("-awt-runtime") && it.extension == "jar" }
            .sortedBy { it.name }

        var extractedCount = 0
        for (jar in skikoJars) {
            ZipFile(jar).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory) continue
                    val fileName = entry.name.substringAfterLast('/')
                    if (fileName !in wanted) continue
                    val outFile = File(targetDir, entry.name)
                    outFile.parentFile.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    extractedCount++
                }
            }
        }

        require(extractedCount > 0) {
            "No Skiko native binaries matching $wanted were found in ${skikoJars.map { it.name }}."
        }
    }
}
