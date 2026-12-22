package fr.husi.lint

import dev.detekt.api.Config
import dev.detekt.test.junit.KotlinCoreEnvironmentTest
import dev.detekt.test.lint
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.KotlinEnvironmentContainer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@KotlinCoreEnvironmentTest
class HusiRulesTest(private val env: KotlinEnvironmentContainer) {

    @Test
    fun `PreferIfOrNull flags a null else branch and visits nested expressions`() {
        val findings = PreferIfOrNull(Config.empty).lint(
            """
            fun value(ready: Boolean, visible: Boolean) = if (ready) {
                println("ready")
                if (visible) "value" else null
            } else {
                (null)
            }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
        assertTrue(findings.all { "ifOrNull" in it.message && "invert" !in it.message })
    }

    @Test
    fun `PreferIfOrNull suggests inverting the condition when the then branch is null`() {
        val findings = PreferIfOrNull(Config.empty).lint(
            """
            fun value(hidden: Boolean) = if (hidden) null else "value"
            fun action(a: Boolean, b: Boolean) = if (a || b) { null } else { { println("go") } }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
        assertTrue(findings.all { "invert" in it.message && "ifOrNull" in it.message })
    }

    @Test
    fun `PreferIfOrNull requires exactly one branch containing only a null literal`() {
        val findings = PreferIfOrNull(Config.empty).lint(
            """
            fun check(ready: Boolean, fallback: String?) {
                if (ready) println("ready")
                val both = if (ready) null else { null }
                val neither = if (ready) "null" else fallback
                val logged = if (ready) "value" else { println("missing"); null }
                val pair = if (ready) "key" to 1 else null to 2
                val already = ifOrNull(ready) { "value" }
            }
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }

    @Test
    fun `NoFullyQualifiedName flags package-qualified references and types`() {
        val rule = NoFullyQualifiedName(Config.empty)
        val findings = rule.lintWithContext(
            env,
            """
            package sample

            fun bad() {
                val file = java.io.File("a")
                val list: java.util.ArrayList<String> = arrayListOf()
                println(file)
                println(list)
            }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
    }

    @Test
    fun `NoFullyQualifiedName allows imports and nested classes`() {
        val rule = NoFullyQualifiedName(Config.empty)
        val findings = rule.lintWithContext(
            env,
            """
            package sample

            import java.io.File

            fun good(entry: Map.Entry<String, String>) {
                val file = File(entry.key)
                println(file.name)
            }
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }

    @Test
    fun `PreferExplicitBackingField flags private MutableStateFlow exposed as StateFlow`() {
        val rule = PreferExplicitBackingField(Config.empty)
        val findings = rule.lint(
            """
            class ScreenViewModel {
                private val _uiState = MutableStateFlow(0)
                val uiState: StateFlow<Int> = _uiState.asStateFlow()
            }
            """.trimIndent(),
        )
        assertEquals(1, findings.size)
    }

    @Test
    fun `PreferExplicitBackingField allows explicit backing field, internal flow, and combined flow`() {
        val rule = PreferExplicitBackingField(Config.empty)
        val findings = rule.lint(
            """
            class ScreenViewModel {
                private val internalOnly = MutableStateFlow(0)
                private val filter = MutableStateFlow("")
                val derived: StateFlow<String> = combine(internalOnly, filter) { a, b -> "${'$'}a:${'$'}b" }.stateIn()
                val uiState: StateFlow<Int>
                    field = MutableStateFlow(0)
            }
            """.trimIndent(),
        )
        assertEquals(0, findings.size)
    }

    @Test
    fun `PreferDurationOverload flags raw Long call when Duration overload exists`() {
        val rule = PreferDurationOverload(Config.empty)
        val findings = rule.lintWithContext(
            env,
            """
            package sample

            import kotlin.time.Duration
            import kotlin.time.Duration.Companion.milliseconds

            fun waitFor(timeMillis: Long) {}
            fun waitFor(duration: Duration) {}

            fun test() {
                waitFor(1000L)
                waitFor(1000.milliseconds)
            }
            """.trimIndent(),
        )
        assertEquals(1, findings.size)
    }

    @Test
    fun `NoPathStringConcatenation flags File string concatenation and templates`() {
        val rule = NoPathStringConcatenation(Config.empty)
        val findings = rule.lintWithContext(
            env,
            """
            package sample

            import java.io.File

            fun test(dir: File, name: String) {
                val bad1 = dir.absolutePath + "/geo"
                val bad2 = "${'$'}{dir.absolutePath}/${'$'}name.srs"
                val good = dir.resolve("geo").resolve("${'$'}name.srs")
                val url = "https://${'$'}name/path"
                println(bad1 + bad2 + good + url)
            }
            """.trimIndent(),
        )
        assertEquals(2, findings.size)
    }
}
