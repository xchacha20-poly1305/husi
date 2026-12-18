import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Comment
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Verifies that default English `values/strings.xml` files under Compose Resources
 * do not introduce duplicate `<string>` text values (per docs/code-style.md).
 *
 * Entries marked with `translatable="false"` or immediately preceded by a
 * `<!-- husi-lint:allow-duplicate -->` comment are exempted.
 */
abstract class CheckDuplicateStringsTask : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val stringResourceFiles: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val entriesByText = linkedMapOf<String, MutableList<StringEntry>>()

        val factory = DocumentBuilderFactory.newInstance().apply {
            isIgnoringComments = false
            isCoalescing = true
        }
        val builder = factory.newDocumentBuilder()

        for (file in stringResourceFiles.files.sortedBy(File::getPath)) {
            if (!file.isFile) continue
            val document = builder.parse(file)
            val root = document.documentElement ?: continue
            var allowNextDuplicate = false

            val children = root.childNodes
            for (index in 0 until children.length) {
                val node = children.item(index)
                when (node.nodeType) {
                    Node.COMMENT_NODE -> {
                        val comment = (node as Comment).data.trim()
                        if (comment.contains(ALLOW_DUPLICATE_DIRECTIVE)) {
                            allowNextDuplicate = true
                        }
                    }

                    Node.ELEMENT_NODE -> {
                        val element = node as Element
                        if (element.tagName != "string") {
                            allowNextDuplicate = false
                            continue
                        }
                        val exempted = allowNextDuplicate || element.getAttribute("translatable") == "false"
                        allowNextDuplicate = false
                        if (exempted) continue

                        val name = element.getAttribute("name").trim()
                        val text = element.textContent.trim()
                        if (name.isEmpty() || text.isEmpty()) continue

                        val sourceSet = extractSourceSet(file)
                        entriesByText
                            .getOrPut(text) { mutableListOf() }
                            .add(StringEntry(sourceSet = sourceSet, name = name, file = file))
                    }
                }
            }
        }

        val duplicates = entriesByText.filterValues { entries ->
            entries.size > 1
        }
        if (duplicates.isNotEmpty()) {
            val report = buildString {
                appendLine("Duplicate string resources found (see docs/code-style.md § String Resources):")
                for ((text, entries) in duplicates.entries.sortedBy { it.key }) {
                    val locations = entries.joinToString(", ") { "${it.sourceSet}:${it.name}" }
                    appendLine("  \"$text\" -> $locations")
                }
                appendLine(
                    "Reuse an existing string resource, or add <!-- $ALLOW_DUPLICATE_DIRECTIVE --> " +
                        "above a legitimately distinct entry.",
                )
            }
            throw GradleException(report.trimEnd())
        }
    }

    private fun extractSourceSet(file: File): String {
        val normalized = file.invariantSeparatorsPath
        val marker = "/src/"
        val start = normalized.indexOf(marker)
        if (start < 0) {
            return file.parentFile?.name ?: file.name
        }
        return normalized.substring(start + marker.length).substringBefore('/')
    }

    private data class StringEntry(
        val sourceSet: String,
        val name: String,
        val file: File,
    )

    private companion object {
        const val ALLOW_DUPLICATE_DIRECTIVE = "husi-lint:allow-duplicate"
    }
}
