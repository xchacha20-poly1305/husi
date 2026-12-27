package fr.husi.fmt.plugin

import fr.husi.fmt.BeanConverters
import fr.husi.ktx.applyDefaultValues
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class CustomPluginFmtTest {

    @Test
    fun `parseCommandArgs parses simple whitespace separated args`() {
        assertEquals(
            listOf("--listen", "127.0.0.1:1080", "-v"),
            parseCommandArgs("--listen 127.0.0.1:1080 -v"),
        )
    }

    @Test
    fun `parseCommandArgs handles single and double quotes with spaces and empty strings`() {
        assertEquals(
            listOf("--msg", "hello world", "--empty", "", "--flag=a b", "--sq", "foo bar", "--sq-empty", ""),
            parseCommandArgs("""--msg "hello world" --empty "" --flag="a b" --sq 'foo bar' --sq-empty ''"""),
        )
    }

    @Test
    fun `parseCommandArgs handles escaped quotes backslashes and spaces`() {
        assertEquals(
            listOf("""a"b""", """c\d""", "hello world", """in"double\quote""", """in\single\quote"""),
            parseCommandArgs("""a\"b c\\d hello\ world "in\"double\\quote" 'in\single\quote'"""),
        )
    }

    @Test
    fun `parseCommandArgs treats newlines and tabs as argument separators`() {
        assertEquals(
            listOf("--one", "--two", "--three", "--four"),
            parseCommandArgs("--one\n--two\r\n  --three\t--four"),
        )
    }

    @Test
    fun `parseCommandArgs returns empty list for empty or blank input`() {
        assertEquals(emptyList(), parseCommandArgs(""))
        assertEquals(emptyList(), parseCommandArgs("   \n\t\r\n  "))
    }

    @Test
    fun `parseEnvironment parses key values preserves equals ignores comments and blank lines`() {
        val raw = """
            # leading comment

              # indented comment
              FOO  =bar
            URL=https://example.com?a=1&b=2
            TOKEN=abc==
            INVALID_LINE_WITHOUT_EQUALS
            =missing_key
            EMPTY_VAL=
        """.trimIndent()

        assertEquals(
            mapOf(
                "FOO" to "bar",
                "URL" to "https://example.com?a=1&b=2",
                "TOKEN" to "abc==",
                "EMPTY_VAL" to "",
            ),
            parseEnvironment(raw),
        )
        assertEquals(emptyMap(), parseEnvironment("   \n  "))
    }

    @Test
    fun `sanitizedConfigFileName defaults to json preserves extensions and strips path separators`() {
        val bean = CustomPluginBean()

        bean.configFileName = ""
        assertEquals("custom.json", bean.sanitizedConfigFileName())

        bean.configFileName = "   "
        assertEquals("custom.json", bean.sanitizedConfigFileName())

        bean.configFileName = "config.yaml"
        assertEquals("custom_config.yaml", bean.sanitizedConfigFileName())

        bean.configFileName = "client.toml"
        assertEquals("custom_client.toml", bean.sanitizedConfigFileName())

        bean.configFileName = "../evil/a.yaml"
        val sanitizedTraversal = bean.sanitizedConfigFileName()
        assertFalse(sanitizedTraversal.contains('/'))
        assertFalse(sanitizedTraversal.contains('\\'))
        assertEquals("custom_..evila.yaml", sanitizedTraversal)

        bean.configFileName = "."
        assertEquals("custom.json", bean.sanitizedConfigFileName())

        bean.configFileName = ".."
        assertEquals("custom.json", bean.sanitizedConfigFileName())

        bean.configFileName = "../"
        assertEquals("custom.json", bean.sanitizedConfigFileName())
    }

    @Test
    fun `CustomPluginBean defaults IPv6 unwrapping capabilities and serialization round-trip`() {
        val blankServerBean = CustomPluginBean().apply {
            serverAddress = ""
            serverPort = 70000
            configFileName = ""
        }.applyDefaultValues()
        assertEquals("", blankServerBean.serverAddress)
        assertEquals(0, blankServerBean.serverPort)
        assertEquals("", blankServerBean.finalAddress)
        assertEquals(0, blankServerBean.finalPort)
        assertEquals(CustomPluginBean.DEFAULT_CONFIG_FILE_NAME, blankServerBean.configFileName)
        assertFalse(blankServerBean.canMapping)
        assertFalse(blankServerBean.canSelfProtect)

        val ipv6Bean = CustomPluginBean().apply {
            name = "my-plugin"
            pluginId = "fr.husi.plugin.test"
            executablePath = "/usr/local/bin/my-plugin"
            commandArgs = "-c {{config}}"
            configFileName = "client.toml"
            config = "listen = \"{{listen_addr}}\""
            environment = "KEY=VAL"
            serverAddress = "[::1]"
            serverPort = 443
            supportProtect = true
        }.applyDefaultValues()
        assertEquals("::1", ipv6Bean.serverAddress)
        assertEquals("::1", ipv6Bean.finalAddress)
        assertEquals(443, ipv6Bean.finalPort)
        assertTrue(ipv6Bean.canMapping)
        assertTrue(ipv6Bean.canSelfProtect)

        // Blank host with valid port cannot map; valid host with port 0 cannot map.
        assertFalse(
            CustomPluginBean().apply {
                serverAddress = ""
                serverPort = 443
            }.canMapping,
        )
        assertFalse(
            CustomPluginBean().apply {
                serverAddress = "1.1.1.1"
                serverPort = 0
            }.canMapping,
        )

        val bytes = BeanConverters.serialize(ipv6Bean)
        val restored = assertNotNull(BeanConverters.customPluginDeserialize(bytes))
        assertEquals(ipv6Bean.name, restored.name)
        assertEquals(ipv6Bean.pluginId, restored.pluginId)
        assertEquals(ipv6Bean.executablePath, restored.executablePath)
        assertEquals(ipv6Bean.commandArgs, restored.commandArgs)
        assertEquals(ipv6Bean.configFileName, restored.configFileName)
        assertEquals(ipv6Bean.config, restored.config)
        assertEquals(ipv6Bean.environment, restored.environment)
        assertEquals(ipv6Bean.supportProtect, restored.supportProtect)
        assertEquals(ipv6Bean.serverAddress, restored.serverAddress)
        assertEquals(ipv6Bean.serverPort, restored.serverPort)

        val cloned = ipv6Bean.clone()
        assertNotSame(ipv6Bean, cloned)
        cloned.name = "mutated"
        cloned.supportProtect = false
        assertEquals("my-plugin", ipv6Bean.name)
        assertTrue(ipv6Bean.supportProtect)
    }
}
