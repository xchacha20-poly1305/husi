package fr.husi.fmt.mieru

import fr.husi.fmt.FmtTestConstant
import fr.husi.ktx.toJsonMapKxs
import fr.husi.proto.mieru.ClientConfig
import fr.husi.proto.mieru.ClientProfile
import fr.husi.proto.mieru.MultiplexingConfig
import fr.husi.proto.mieru.MultiplexingLevel
import fr.husi.proto.mieru.PortBinding
import fr.husi.proto.mieru.ServerEndpoint
import fr.husi.proto.mieru.TrafficPattern
import fr.husi.proto.mieru.TransportProtocol
import fr.husi.proto.mieru.User
import okio.ByteString.Companion.decodeBase64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class MieruFmtTest {

    private fun Any?.asJsonMap(): Map<String, Any?> = assertIs(this)

    private fun Any?.asJsonList(): List<Any?> = assertIs(this)

    private fun Map<String, Any?>.firstProfile(): Map<String, Any?> =
        this["profiles"].asJsonList().first().asJsonMap()

    private fun mieruUriOf(serverMuxNumber: Int): String = MieruBean().apply {
        serverAddress = "example.com"
        serverPort = 8080
        username = "user"
        password = "pass"
        this.serverMuxNumber = serverMuxNumber
    }.toUri()

    private fun mieruProfileOf(serverMuxNumber: Int): Map<String, Any?> = MieruBean().apply {
        serverAddress = "example.com"
        serverPort = 8080
        username = "user"
        password = "secret"
        protocol = MieruBean.PROTOCOL_TCP
        this.serverMuxNumber = serverMuxNumber
    }.also { it.initializeDefaultValues() }
        .buildMieruConfig(logLevel = 0).replace("{{listen_port}}", "2080").toJsonMapKxs().firstProfile()

    @Test
    fun `single port links preserve UDP and accept legacy TCP`() {
        val legacy = parseMieru(FmtTestConstant.MIERU_URL)
        assertEquals(MieruBean.PROTOCOL_TCP, legacy.protocol)
        val udp = parseMieru("mierus://user:pass@example.com?port=9000&protocol=udp")
        assertEquals(9000, udp.serverPort)
        assertEquals("UDP", udp.protocol)
        val link = udp.toUri()
        assertEquals(true, link.contains("port=9000&protocol=UDP"))
        assertEquals("UDP", parseMieru(link).protocol)
    }

    @Test
    fun `ambiguous or invalid bindings cannot silently become TCP`() {
        for (binding in listOf(
            "?port=1&port=2", "?port=1-2", "?port=0", "?port=65536",
            ":123?port=456", "?protocol=TCP&protocol=UDP", "?protocol=other",
        )) {
            assertFailsWith<IllegalArgumentException>(binding) {
                parseMieru("mierus://user:pass@example.com$binding")
            }
        }
    }

    @Test
    fun `parseMieru should parse url with all fields`() {
        val bean = parseMieru(FmtTestConstant.MIERU_URL)

        assertEquals("example.com", bean.serverAddress)
        assertEquals(8080, bean.serverPort)
        assertEquals("user", bean.username)
        assertEquals("pass", bean.password)
        assertEquals("myprofile", bean.name)
        assertEquals(1400, bean.mtu)
        assertEquals(3, bean.serverMuxNumber)
    }

    @Test
    fun `parseMieru should use defaults for missing or unknown optional fields`() {
        val bean = parseMieru("mierus://user:pass@example.com?multiplexing=UNKNOWN")

        assertEquals(1080, bean.serverPort)
        assertEquals(0, bean.mtu)
        assertEquals(0, bean.serverMuxNumber)
    }

    @Test
    fun `parseMieru should preserve base64 traffic pattern from share link`() {
        val bean = parseMieru(FmtTestConstant.MIERU_TRAFFIC_PATTERN_URL)

        assertEquals(FmtTestConstant.MIERU_TRAFFIC_PATTERN_BASE64, bean.trafficPattern)
    }

    @Test
    fun `parseMieru should read the mieru enum names of all multiplexing levels`() {
        fun levelOf(link: String): Int = parseMieru(link).serverMuxNumber

        assertEquals(4, levelOf("mierus://user:pass@example.com?multiplexing=MULTIPLEXING_OFF"))
        assertEquals(0, levelOf("mierus://user:pass@example.com?multiplexing=MULTIPLEXING_DEFAULT"))
        assertEquals(1, levelOf("mierus://user:pass@example.com?multiplexing=MULTIPLEXING_LOW"))
        assertEquals(2, levelOf("mierus://user:pass@example.com?multiplexing=MULTIPLEXING_MIDDLE"))
        assertEquals(3, levelOf("mierus://user:pass@example.com?multiplexing=MULTIPLEXING_HIGH"))
    }

    @Test
    fun `toUri should preserve serializable fields through parseMieru`() {
        val source = MieruBean().apply {
            serverAddress = "example.com"
            serverPort = 8080
            username = "user"
            password = "pass"
            name = "myprofile"
            mtu = 1200
            serverMuxNumber = 2
        }

        val parsed = parseMieru(source.toUri())

        assertEquals(source.serverAddress, parsed.serverAddress)
        assertEquals(source.serverPort, parsed.serverPort)
        assertEquals(source.username, parsed.username)
        assertEquals(source.password, parsed.password)
        assertEquals(source.name, parsed.name)
        assertEquals(source.mtu, parsed.mtu)
        assertEquals(source.serverMuxNumber, parsed.serverMuxNumber)
    }

    @Test
    fun `toUri should omit empty optional query fields`() {
        val source = MieruBean().apply {
            serverAddress = "example.com"
            serverPort = 8080
            username = "user"
            password = "pass"
            mtu = 0
            serverMuxNumber = 0
        }

        val uri = source.toUri()
        val parsed = parseMieru(uri)

        assertFalse(uri.contains("profile="))
        assertFalse(uri.contains("mtu="))
        assertFalse(uri.contains("multiplexing="))
        assertEquals(0, parsed.mtu)
        assertEquals(0, parsed.serverMuxNumber)
    }

    @Test
    fun `toUri should export every multiplexing level with the mieru enum name`() {
        assertEquals(true, mieruUriOf(1).contains("multiplexing=MULTIPLEXING_LOW"))
        assertEquals(true, mieruUriOf(2).contains("multiplexing=MULTIPLEXING_MIDDLE"))
        assertEquals(true, mieruUriOf(3).contains("multiplexing=MULTIPLEXING_HIGH"))
        assertEquals(true, mieruUriOf(4).contains("multiplexing=MULTIPLEXING_OFF"))
    }

    @Test
    fun `buildMieruConfig should map key fields to structured json`() {
        val bean = MieruBean().apply {
            serverAddress = "example.com"
            serverPort = 8080
            username = "user"
            password = "secret"
            protocol = MieruBean.PROTOCOL_TCP
            mtu = 1400
            serverMuxNumber = 3
        }
        bean.initializeDefaultValues()

        val config = bean.buildMieruConfig(logLevel = 0).replace("{{listen_port}}", "2080").toJsonMapKxs()

        assertEquals("default", config["activeProfile"])
        assertEquals(2080, assertIs<Number>(config["socks5Port"]).toInt())
        assertNull(config["loggingLevel"])

        val profiles = config["profiles"].asJsonList()
        assertEquals(1, profiles.size)
        val profile = profiles.first().asJsonMap()
        assertEquals("default", profile["profileName"])
        assertEquals(1400, assertIs<Number>(profile["mtu"]).toInt())
        assertEquals("HANDSHAKE_STANDARD", profile["handshakeMode"])

        val user = profile["user"].asJsonMap()
        assertEquals("user", user["name"])
        assertEquals("secret", user["password"])

        val servers = profile["servers"].asJsonList()
        val firstServer = servers.first().asJsonMap()
        assertEquals("example.com", firstServer["domainName"])
        assertNull(firstServer["ipAddress"])

        val bindings = firstServer["portBindings"].asJsonList()
        val firstBinding = bindings.first().asJsonMap()
        assertEquals(8080, assertIs<Number>(firstBinding["port"]).toInt())
        assertEquals("TCP", firstBinding["protocol"])

        val multiplexing = profile["multiplexing"].asJsonMap()
        assertEquals("MULTIPLEXING_HIGH", multiplexing["level"])
    }

    @Test
    fun `buildMieruConfig should write the mieru enum name of every multiplexing level`() {
        fun levelOf(serverMuxNumber: Int): Any? =
            mieruProfileOf(serverMuxNumber)["multiplexing"].asJsonMap()["level"]

        assertEquals("MULTIPLEXING_LOW", levelOf(1))
        assertEquals("MULTIPLEXING_MIDDLE", levelOf(2))
        assertEquals("MULTIPLEXING_HIGH", levelOf(3))
        assertEquals("MULTIPLEXING_OFF", levelOf(4))
        assertNull(mieruProfileOf(0)["multiplexing"])
    }

    @Test
    fun `buildMieruConfig should put IP server address into ipAddress`() {
        val bean = MieruBean().apply {
            serverAddress = "12.34.56.78"
            serverPort = 8080
            username = "user"
            password = "secret"
            protocol = MieruBean.PROTOCOL_TCP
        }
        bean.initializeDefaultValues()

        val config = bean.buildMieruConfig(logLevel = 0).replace("{{listen_port}}", "2080").toJsonMapKxs()
        val firstServer = config.firstProfile()["servers"].asJsonList().first().asJsonMap()

        assertEquals("12.34.56.78", firstServer["ipAddress"])
        assertNull(firstServer["domainName"])
    }

    @Test
    fun `buildMieruConfig should set trafficPattern field directly`() {
        val bean = MieruBean().apply {
            serverAddress = "example.com"
            serverPort = 8080
            username = "user"
            password = "secret"
            protocol = MieruBean.PROTOCOL_TCP
            trafficPattern = """
                {
                  "activeProfile": "should-not-override",
                  "trafficPattern": {
                    "unlockAll": false,
                    "tcpFragment": {
                      "enable": true,
                      "maxSleepMs": 10
                    },
                    "nonce": {
                      "type": "NONCE_TYPE_PRINTABLE",
                      "applyToAllUDPPacket": true,
                      "minLen": 6,
                      "maxLen": 8
                    }
                  }
                }
            """.trimIndent()
        }
        bean.initializeDefaultValues()

        val config = bean.buildMieruConfig(logLevel = 0).replace("{{listen_port}}", "2080").toJsonMapKxs()
        val trafficPattern = config.firstProfile()["trafficPattern"].asJsonMap()

        assertEquals("default", config["activeProfile"])
        assertEquals(false, trafficPattern["unlockAll"])

        val tcpFragment = trafficPattern["tcpFragment"].asJsonMap()
        assertEquals(true, tcpFragment["enable"])
        assertEquals(10, assertIs<Number>(tcpFragment["maxSleepMs"]).toInt())

        val nonce = trafficPattern["nonce"].asJsonMap()
        assertEquals("NONCE_TYPE_PRINTABLE", nonce["type"])
        assertEquals(true, nonce["applyToAllUDPPacket"])
        assertEquals(6, assertIs<Number>(nonce["minLen"]).toInt())
        assertEquals(8, assertIs<Number>(nonce["maxLen"]).toInt())
    }

    @Test
    fun `buildMieruConfig should accept base64 trafficPattern input`() {
        val bean = MieruBean().apply {
            serverAddress = "example.com"
            serverPort = 8080
            username = "user"
            password = "secret"
            protocol = MieruBean.PROTOCOL_TCP
            trafficPattern = FmtTestConstant.MIERU_TRAFFIC_PATTERN_BASE64
        }
        bean.initializeDefaultValues()

        val config = bean.buildMieruConfig(logLevel = 0).replace("{{listen_port}}", "2080").toJsonMapKxs()
        val trafficPattern = config.firstProfile()["trafficPattern"].asJsonMap()

        assertEquals(42, assertIs<Number>(trafficPattern["seed"]).toInt())
        assertEquals(true, trafficPattern["unlockAll"])
        val nonce = trafficPattern["nonce"].asJsonMap()
        assertEquals("NONCE_TYPE_FIXED", nonce["type"])
    }

    @Test
    fun `toUri should export trafficPattern as base64 protobuf`() {
        val source = MieruBean().apply {
            serverAddress = "example.com"
            serverPort = 8080
            username = "user"
            password = "pass"
            trafficPattern = """
                {
                  "trafficPattern": {
                    "seed": 42,
                    "unlockAll": true,
                    "tcpFragment": {
                      "enable": true,
                      "maxSleepMs": 10
                    },
                    "nonce": {
                      "type": "NONCE_TYPE_FIXED",
                      "applyToAllUDPPacket": true,
                      "customHexStrings": [
                        "00010203",
                        "04050607"
                      ]
                    }
                  }
                }
            """.trimIndent()
        }

        val uri = source.toUri()
        val parsed = parseMieru(uri)

        assertEquals(
            true,
            uri.contains("traffic-pattern=${FmtTestConstant.MIERU_TRAFFIC_PATTERN_BASE64}"),
        )
        assertEquals(FmtTestConstant.MIERU_TRAFFIC_PATTERN_BASE64, parsed.trafficPattern)
    }

    @Test
    fun `buildMieruConfig should decode base64 trafficPattern from share link`() {
        val bean = parseMieru(FmtTestConstant.MIERU_TRAFFIC_PATTERN_CONFIG_URL)
        bean.protocol = MieruBean.PROTOCOL_TCP
        bean.initializeDefaultValues()

        val config = bean.buildMieruConfig(logLevel = 0).replace("{{listen_port}}", "2080").toJsonMapKxs()
        val trafficPattern = config.firstProfile()["trafficPattern"].asJsonMap()

        assertEquals(42, assertIs<Number>(trafficPattern["seed"]).toInt())
        assertEquals(true, trafficPattern["unlockAll"])
    }

    private fun standardLinkOf(config: ClientConfig): String =
        "mieru://" + config.encodeByteString().base64()

    @Test
    fun `parseMieruStandard should parse upstream standard sharing link`() {
        val beans = parseMieruStandard(FmtTestConstant.MIERU_STANDARD_URL)

        assertEquals(4, beans.size)
        for (bean in beans) {
            assertEquals("default", bean.name)
            assertEquals("localhost", bean.serverAddress)
            assertEquals("baozi", bean.username)
            assertEquals("manlianpenfen", bean.password)
            assertEquals(1400, bean.mtu)
            assertEquals(3, bean.serverMuxNumber)
            assertEquals("", bean.trafficPattern)
        }
        assertEquals(
            listOf(
                6666 to MieruBean.PROTOCOL_TCP,
                9999 to MieruBean.PROTOCOL_TCP,
                6489 to MieruBean.PROTOCOL_UDP,
                4896 to MieruBean.PROTOCOL_UDP,
            ),
            beans.map { it.serverPort to it.protocol },
        )
    }

    @Test
    fun `parseMieruStandard should preserve profiles, domain precedence, mux, and traffic pattern`() {
        val pattern = TrafficPattern.ADAPTER.decode(
            FmtTestConstant.MIERU_TRAFFIC_PATTERN_BASE64.decodeBase64()!!,
        )
        val link = standardLinkOf(
            ClientConfig(
                activeProfile = "second",
                profiles = listOf(
                    ClientProfile(
                        profileName = "first",
                        user = User(name = "alice", password = "secret"),
                        servers = listOf(
                            ServerEndpoint(
                                ipAddress = "1.2.3.4",
                                domainName = "proxy.example.com",
                                portBindings = listOf(
                                    PortBinding(port = 443, protocol = TransportProtocol.TCP),
                                    PortBinding(port = 443, protocol = TransportProtocol.TCP),
                                ),
                            ),
                            ServerEndpoint(
                                ipAddress = "2001:db8::1",
                                portBindings = listOf(
                                    PortBinding(port = 8443, protocol = TransportProtocol.UDP),
                                ),
                            ),
                        ),
                        mtu = 1280,
                        multiplexing = MultiplexingConfig(level = MultiplexingLevel.MULTIPLEXING_OFF),
                        trafficPattern = pattern,
                    ),
                    ClientProfile(
                        profileName = "second",
                        user = User(name = "bob", password = "pw"),
                        servers = listOf(
                            ServerEndpoint(
                                ipAddress = "10.0.0.1",
                                portBindings = listOf(
                                    PortBinding(port = 2027, protocol = TransportProtocol.TCP),
                                ),
                            ),
                        ),
                        multiplexing = MultiplexingConfig(level = MultiplexingLevel.MULTIPLEXING_MIDDLE),
                    ),
                ),
            ),
        )

        val beans = parseMieruStandard(link)

        assertEquals(3, beans.size)

        val firstTcp = beans[0]
        assertEquals("first", firstTcp.name)
        assertEquals("proxy.example.com", firstTcp.serverAddress)
        assertEquals(443, firstTcp.serverPort)
        assertEquals(MieruBean.PROTOCOL_TCP, firstTcp.protocol)
        assertEquals("alice", firstTcp.username)
        assertEquals("secret", firstTcp.password)
        assertEquals(1280, firstTcp.mtu)
        assertEquals(4, firstTcp.serverMuxNumber)
        assertEquals(FmtTestConstant.MIERU_TRAFFIC_PATTERN_BASE64, firstTcp.trafficPattern)

        val firstUdp = beans[1]
        assertEquals("first", firstUdp.name)
        assertEquals("2001:db8::1", firstUdp.serverAddress)
        assertEquals(8443, firstUdp.serverPort)
        assertEquals(MieruBean.PROTOCOL_UDP, firstUdp.protocol)

        val second = beans[2]
        assertEquals("second", second.name)
        assertEquals("10.0.0.1", second.serverAddress)
        assertEquals(2027, second.serverPort)
        assertEquals(MieruBean.PROTOCOL_TCP, second.protocol)
        assertEquals("bob", second.username)
        assertEquals("pw", second.password)
        assertEquals(0, second.mtu)
        assertEquals(2, second.serverMuxNumber)
        assertEquals("", second.trafficPattern)
    }

    @Test
    fun `parseMieruStandard should map all multiplexing levels`() {
        fun levelOf(level: MultiplexingLevel?): Int = parseMieruStandard(
            standardLinkOf(
                ClientConfig(
                    profiles = listOf(
                        ClientProfile(
                            profileName = "p",
                            user = User(name = "u", password = "pw"),
                            servers = listOf(
                                ServerEndpoint(
                                    domainName = "example.com",
                                    portBindings = listOf(
                                        PortBinding(port = 443, protocol = TransportProtocol.TCP),
                                    ),
                                ),
                            ),
                            multiplexing = level?.let { MultiplexingConfig(level = it) },
                        ),
                    ),
                ),
            ),
        ).single().serverMuxNumber

        assertEquals(0, levelOf(null))
        assertEquals(0, levelOf(MultiplexingLevel.MULTIPLEXING_DEFAULT))
        assertEquals(1, levelOf(MultiplexingLevel.MULTIPLEXING_LOW))
        assertEquals(2, levelOf(MultiplexingLevel.MULTIPLEXING_MIDDLE))
        assertEquals(3, levelOf(MultiplexingLevel.MULTIPLEXING_HIGH))
        assertEquals(4, levelOf(MultiplexingLevel.MULTIPLEXING_OFF))
    }

    @Test
    fun `parseMieruStandard should reject invalid or unsupported configs`() {
        fun singleProfileLink(profile: ClientProfile): String =
            standardLinkOf(ClientConfig(profiles = listOf(profile)))

        val validServer = ServerEndpoint(
            domainName = "example.com",
            portBindings = listOf(PortBinding(port = 443, protocol = TransportProtocol.TCP)),
        )
        val validUser = User(name = "u", password = "pw")

        val invalidLinks = listOf(
            "mierus://u:pw@example.com?port=443&protocol=TCP",
            "mieru://",
            "mieru://!!!not-base64!!!",
            standardLinkOf(ClientConfig()),
            singleProfileLink(ClientProfile(user = User(name = "", password = "pw"), servers = listOf(validServer))),
            singleProfileLink(ClientProfile(user = User(name = "u", password = ""), servers = listOf(validServer))),
            singleProfileLink(
                ClientProfile(
                    user = User(name = "u", hashedPassword = "a".repeat(64)),
                    servers = listOf(validServer),
                ),
            ),
            singleProfileLink(ClientProfile(user = validUser)),
            singleProfileLink(
                ClientProfile(
                    user = validUser,
                    servers = listOf(
                        ServerEndpoint(
                            portBindings = listOf(PortBinding(port = 443, protocol = TransportProtocol.TCP)),
                        ),
                    ),
                ),
            ),
            singleProfileLink(
                ClientProfile(
                    user = validUser,
                    servers = listOf(ServerEndpoint(domainName = "example.com")),
                ),
            ),
            singleProfileLink(
                ClientProfile(
                    user = validUser,
                    servers = listOf(
                        ServerEndpoint(
                            domainName = "example.com",
                            portBindings = listOf(
                                PortBinding(port = 443, protocol = TransportProtocol.UNKNOWN_TRANSPORT_PROTOCOL),
                            ),
                        ),
                    ),
                ),
            ),
            singleProfileLink(
                ClientProfile(
                    user = validUser,
                    servers = listOf(
                        ServerEndpoint(
                            domainName = "example.com",
                            portBindings = listOf(
                                PortBinding(
                                    port = 443,
                                    portRange = "443-443",
                                    protocol = TransportProtocol.TCP,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            singleProfileLink(
                ClientProfile(
                    user = validUser,
                    servers = listOf(
                        ServerEndpoint(
                            domainName = "example.com",
                            portBindings = listOf(
                                PortBinding(portRange = "8000-8001", protocol = TransportProtocol.TCP),
                            ),
                        ),
                    ),
                ),
            ),
            singleProfileLink(
                ClientProfile(
                    user = validUser,
                    servers = listOf(
                        ServerEndpoint(
                            domainName = "example.com",
                            portBindings = listOf(
                                PortBinding(port = 0, protocol = TransportProtocol.TCP),
                            ),
                        ),
                    ),
                ),
            ),
        )

        for (invalid in invalidLinks) {
            assertFailsWith<IllegalArgumentException>(invalid) {
                parseMieruStandard(invalid)
            }
        }
    }
}
