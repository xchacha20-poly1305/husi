package fr.husi.fmt.shadowquic

import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.database.preference.reset
import fr.husi.database.preference.setBlocking
import fr.husi.fmt.BeanConverters
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.singbox.SingBoxOptions
import fr.husi.io.BinaryInput
import fr.husi.io.BinaryOutput
import fr.husi.ktx.asKxsMap
import fr.husi.ktx.getObject
import fr.husi.ktx.toJsonMapKxs
import fr.husi.test.HusiKoinTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShadowQUICFmtTest : HusiKoinTest() {

    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
    }

    @Test
    fun `parseShadowQUIC should parse sq share link fields`() {
        val bean = parseShadowQUIC(
            "sq://myuser:mypass@example.com:8443?sni=cdn.com&udp_mode=datagram" +
                "&zero_rtt=true&mtu=1400&alpn=h3,h2,http%2F1.1#my%20tag%20with%20spaces",
        )

        assertEquals(ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC, bean.subProtocol)
        assertEquals("myuser", bean.username)
        assertEquals("mypass", bean.password)
        assertEquals("example.com", bean.serverAddress)
        assertEquals(8443, bean.serverPort)
        assertEquals("cdn.com", bean.sni)
        assertFalse(bean.udpOverStream)
        assertTrue(bean.zeroRTT)
        assertEquals(1400, bean.initialMTU)
        assertEquals(1400, bean.minimumMTU)
        assertEquals("h3,h2,http/1.1", bean.alpn)
        assertEquals("my tag with spaces", bean.name)
    }

    @Test
    fun `parseShadowQUIC should accept shadowquic scheme and default port mtu udp mode`() {
        val bean = parseShadowQUIC("shadowquic://user:pass@example.com?sni=cdn.com#node-02")

        assertEquals("example.com", bean.serverAddress)
        assertEquals(443, bean.serverPort)
        assertEquals(1280, bean.initialMTU)
        assertEquals(1280, bean.minimumMTU)
        assertTrue(bean.udpOverStream)
        assertFalse(bean.zeroRTT)
        assertEquals("node-02", bean.name)
    }

    @Test
    fun `parseShadowQUIC should enable zero rtt only for non blank query value`() {
        val emptyValue = parseShadowQUIC("sq://user:pass@example.com?sni=cdn.com&zero_rtt=")
        val flagOnly = parseShadowQUIC("sq://user:pass@example.com?sni=cdn.com&zero_rtt")
        val nonBlankValue = parseShadowQUIC("sq://user:pass@example.com?sni=cdn.com&zero_rtt=false")

        assertFalse(emptyValue.zeroRTT)
        assertFalse(flagOnly.zeroRTT)
        assertTrue(nonBlankValue.zeroRTT)
    }

    @Test
    fun `parseShadowQUIC should reject missing required fields`() {
        assertFailsWith<IllegalStateException> {
            parseShadowQUIC("sq://user:pass@example.com")
        }
        assertFailsWith<IllegalArgumentException> {
            parseShadowQUIC("sq://:pass@example.com?sni=cdn.com")
        }
        assertFailsWith<IllegalArgumentException> {
            parseShadowQUIC("sq://user:@example.com?sni=cdn.com")
        }
    }

    @Test
    fun `toUri should export sq share link and preserve parsed fields`() {
        val source = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
            serverAddress = "example.com"
            serverPort = 8443
            username = "myuser"
            password = "mypass"
            sni = "cdn.com"
            udpOverStream = false
            zeroRTT = true
            initialMTU = 1400
            minimumMTU = 1400
            alpn = "h3,h2,http/1.1"
            name = "my tag with spaces"
        }

        val uri = source.toUri()
        val parsed = parseShadowQUIC(uri)

        assertTrue(uri.startsWith("sq://"))
        assertEquals(source.serverAddress, parsed.serverAddress)
        assertEquals(source.serverPort, parsed.serverPort)
        assertEquals(source.username, parsed.username)
        assertEquals(source.password, parsed.password)
        assertEquals(source.sni, parsed.sni)
        assertEquals(source.udpOverStream, parsed.udpOverStream)
        assertEquals(source.zeroRTT, parsed.zeroRTT)
        assertEquals(source.initialMTU, parsed.initialMTU)
        assertEquals(source.minimumMTU, parsed.minimumMTU)
        assertEquals(source.alpn, parsed.alpn)
        assertEquals(source.name, parsed.name)
    }

    @Test
    fun `standard share link should be unavailable for sunnyquic`() {
        val shadowQUIC = ProxyEntity().putBean(
            ShadowQUICBean().apply {
                subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
            },
        )
        val sunnyQUIC = ProxyEntity().putBean(
            ShadowQUICBean().apply {
                subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            },
        )

        assertTrue(shadowQUIC.haveStandardLink())
        assertFalse(sunnyQUIC.haveStandardLink())
    }

    @Test
    fun `buildShadowQUICConfig should produce json with inbound port and outbound credentials`() {
        val bean = ShadowQUICBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            sni = "sni.example.com"
            congestionControl = "bbr"
            mtuDiscovery = true
            blackholeDetection = true
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
        }
        bean.initializeDefaultValues()

        val config = bean.buildShadowQUICConfig(shouldProtect = false, logLevel = 0)
        val root = config.toJsonMapKxs()
        val inbound = root.getObject("inbound")!!
        val outbound = root.getObject("outbound")!!

        assertEquals("socks", inbound["type"])
        assertEquals("{{listen_addr}}", inbound["bind-addr"])
        assertEquals("shadowquic", outbound["type"])
        assertEquals("example.com:443", outbound["addr"])
        assertEquals("user", outbound["username"])
        assertEquals("pass", outbound["password"])
        assertEquals("sni.example.com", outbound["server-name"])
        assertEquals("bbr", outbound["congestion-control"])
        assertEquals(true, outbound["blackhole-detection"])
        assertEquals("error", root["log-level"])
    }

    @Test
    fun `buildShadowQUICConfig should use sunnyquic type for sunny_quic subprotocol`() {
        val bean = ShadowQUICBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            mtuDiscovery = true
            blackholeDetection = true
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
        }
        bean.initializeDefaultValues()

        val config = bean.buildShadowQUICConfig(shouldProtect = false, logLevel = 0)
        val root = config.toJsonMapKxs()
        val outbound = root.getObject("outbound")!!

        assertEquals("sunnyquic", outbound["type"])
        assertEquals("example.com:443", outbound["addr"])
        assertEquals("user", outbound["username"])
        assertEquals("pass", outbound["password"])
        assertFalse("blackhole-detection" in outbound)
    }

    @Test
    fun `buildShadowQUICConfig should emit brutal bandwidth in decimal bps`() {
        DataStore.uploadSpeed.setBlocking(100)

        val bean = ShadowQUICBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            congestionControl = ShadowQUICBean.CONGESTION_CONTROL_BRUTAL
        }
        bean.initializeDefaultValues()

        val config = bean.buildShadowQUICConfig(shouldProtect = false, logLevel = 0)
        val outbound = config.toJsonMapKxs().getObject("outbound")!!
        val congestionControl = outbound.getObject("congestion-control")!!
        val brutal = congestionControl.getObject("brutal")!!

        assertEquals(100_000_000L, brutal["bandwidth"])
    }

    @Test
    fun `shadowquic bean should preserve sunnyquic fields through binary serialization`() {
        val source = ShadowQUICBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            sni = "tls.example.com"
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            extraPaths = "1.1.1.1:443"
            maxPaths = 1
            certificates = "cert-1\ncert-2"
            keepAliveInterval = 15
            mtuDiscovery = true
            blackholeDetection = true
            gso = true
        }

        val restored = assertNotNull(
            BeanConverters.shadowQUICDeserialize(BeanConverters.serialize(source)),
        )

        assertEquals(source.subProtocol, restored.subProtocol)
        assertEquals(source.extraPaths, restored.extraPaths)
        assertEquals(source.maxPaths, restored.maxPaths)
        assertEquals(source.certificates, restored.certificates)
        assertEquals(source.keepAliveInterval, restored.keepAliveInterval)
        assertEquals(source.mtuDiscovery, restored.mtuDiscovery)
        assertEquals(source.blackholeDetection, restored.blackholeDetection)
        assertEquals(source.gso, restored.gso)
    }

    @Test
    fun `applyFeatureSettings should copy sunnyquic certificates`() {
        val current = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            certificates = "old-cert"
            extraPaths = "old-path"
            maxPaths = 1
        }
        val incoming = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            certificates = "new-cert-1\nnew-cert-2"
            extraPaths = "1.1.1.1:443\n[2606:4700:4700::1111]:443"
            maxPaths = 2
        }

        current.applyFeatureSettings(incoming)

        assertEquals(current.subProtocol, incoming.subProtocol)
        assertEquals(current.certificates, incoming.certificates)
        assertEquals(current.extraPaths, incoming.extraPaths)
        assertEquals(current.maxPaths, incoming.maxPaths)
    }

    @Test
    fun `buildShadowQUICConfig should trim sunnyquic extra paths and support bind-addr objects`() {
        val bean = ShadowQUICBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            extraPaths = listOf(
                "  1.1.1.1:8443  ",
                "eth0 -> extra.example.com:8443",
                "0.0.0.0:50001 -> [2606:4700:4700::1111]:443",
            ).joinToString("\n")
            maxPaths = 0
        }
        bean.initializeDefaultValues()

        val config = bean.buildShadowQUICConfig(shouldProtect = false, logLevel = 0)
        val outbound = Json.parseToJsonElement(config).jsonObject["outbound"]!!.jsonObject
        val extraPaths = outbound["extra-paths"]!!.jsonArray

        assertEquals(3, extraPaths.size)
        assertEquals("1.1.1.1:8443", extraPaths[0].jsonPrimitive.content)
        assertEquals("eth0", extraPaths[1].jsonObject["bind-addr"]?.jsonPrimitive?.content)
        assertEquals("extra.example.com:8443", extraPaths[1].jsonObject["addr"]?.jsonPrimitive?.content)
        assertEquals("0.0.0.0:50001", extraPaths[2].jsonObject["bind-addr"]?.jsonPrimitive?.content)
        assertEquals("[2606:4700:4700::1111]:443", extraPaths[2].jsonObject["addr"]?.jsonPrimitive?.content)
        assertFalse("max-path-num" in outbound)
    }

    @Test
    fun `buildShadowQUICConfig should include primary path in max-path-num and limit active extra paths`() {
        val bean = ShadowQUICBean().apply {
            serverAddress = "example.com"
            serverPort = 443
            username = "user"
            password = "pass"
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            extraPaths = "1.1.1.1:8443\n[2606:4700:4700::1111]:8443"
            maxPaths = 1
        }
        bean.initializeDefaultValues()

        val config = bean.buildShadowQUICConfig(shouldProtect = false, logLevel = 0)
        val outbound = Json.parseToJsonElement(config).jsonObject["outbound"]!!.jsonObject
        val extraPaths = outbound["extra-paths"]!!.jsonArray

        assertEquals(1, extraPaths.size)
        assertEquals("1.1.1.1:8443", extraPaths[0].jsonPrimitive.content)
        assertEquals(2, outbound["max-path-num"]?.jsonPrimitive?.int)
    }

    @Test
    fun `parseSunnyQUICExtraPathLine and findInvalidSunnyQUICExtraPathLine should validate paths`() {
        assertEquals(
            SunnyQUICExtraPath(bindAddr = null, addr = "example.com:8443"),
            parseSunnyQUICExtraPathLine("  example.com:8443 "),
        )
        assertEquals(
            SunnyQUICExtraPath(bindAddr = "Wi-Fi", addr = "[::1]:8443"),
            parseSunnyQUICExtraPathLine("Wi-Fi -> [::1]:8443"),
        )
        assertEquals(
            SunnyQUICExtraPath(bindAddr = "[::]:0", addr = "1.1.1.1:443"),
            parseSunnyQUICExtraPathLine("[::]:0 -> 1.1.1.1:443"),
        )
        assertNull(
            findInvalidSunnyQUICExtraPathLine(
                "example.com:8443\n\neth0 -> [2606:4700:4700::1111]:443",
            ),
        )

        assertEquals(1, findInvalidSunnyQUICExtraPathLine("example.com"))
        assertEquals(2, findInvalidSunnyQUICExtraPathLine("1.1.1.1:443\n192.168.1.1 -> example.com:443"))
        assertEquals(1, findInvalidSunnyQUICExtraPathLine("[::1] -> example.com:443"))
        assertEquals(1, findInvalidSunnyQUICExtraPathLine(" -> example.com:443"))
        assertEquals(1, findInvalidSunnyQUICExtraPathLine("eth0 -> "))
        assertEquals(1, findInvalidSunnyQUICExtraPathLine("eth0 -> a -> example.com:443"))
        assertEquals(1, findInvalidSunnyQUICExtraPathLine("example.com:70000"))
    }

    private fun ShadowQUICBean.outbound() =
        Json.parseToJsonElement(buildShadowQUICConfig(shouldProtect = false, logLevel = 0))
            .jsonObject.getValue("outbound").jsonObject

    @Test
    fun `FEC is omitted when disabled or using SunnyQUIC and never changes share links`() {
        val bean = parseShadowQUIC("sq://user:pass@example.com?sni=cdn.com")
        assertFalse("fec" in bean.outbound())
        val uri = bean.toUri()
        bean.fecTx = ShadowQUICFecDirection()
        bean.fecRx = ShadowQUICFecDirection(adaptive = true)
        assertEquals(uri, bean.toUri())
        bean.subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
        assertFalse("fec" in bean.outbound())
    }

    @Test
    fun `FEC emits only the enabled direction and active parameters`() {
        val bean = ShadowQUICBean()
        bean.fecTx = ShadowQUICFecDirection(n = 15)
        assertEquals(Json.parseToJsonElement("""{"tx":{"enable":true}}"""), bean.outbound()["fec"])

        bean.fecTx = null
        bean.fecRx = ShadowQUICFecDirection(
            mode = ShadowQUICFecMode.REDUNDANCY,
            adaptive = true,
            redundancy = 0.4,
            flushTimeout = "0ms",
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"rx":{"enable":true,"adaptive":true,"redundancy":0.4,"flush-timeout":0}}""",
            ),
            bean.outbound()["fec"],
        )

        bean.fecTx = ShadowQUICFecDirection(
            mode = ShadowQUICFecMode.EXPLICIT,
            initial = true,
            n = 20,
            k = 15,
            flushTimeout = "15ms",
        )
        bean.fecRx = bean.fecRx!!.copy(initial = true, n = 255, flushTimeout = "4294967295ms")
        assertEquals(
            Json.parseToJsonElement(
                """
                {
                    "tx":{"enable":true,"initial":true,"n":20,"k":15,"flush-timeout":15},
                    "rx":{"enable":true,"initial":true,"adaptive":true,"n":255,
                          "redundancy":0.4,"flush-timeout":4294967295}
                }
                """,
            ),
            bean.outbound()["fec"],
        )
    }

    @Test
    fun `FEC rejects invalid dimensions redundancy and timeouts`() {
        val defaults = ShadowQUICFecDirection()
        val ratio = defaults.copy(mode = ShadowQUICFecMode.REDUNDANCY)
        val explicit = defaults.copy(mode = ShadowQUICFecMode.EXPLICIT, n = 10, k = 8)
        val invalid = listOf(
            defaults.copy(initial = true),
            ratio.copy(initial = true),
            ratio.copy(n = 1),
            ratio.copy(n = 256),
            explicit.copy(n = 1),
            explicit.copy(n = 256),
            explicit.copy(k = 0),
            explicit.copy(k = 10),
            explicit.copy(k = 11),
            defaults.copy(flushTimeout = "invalid"),
            defaults.copy(flushTimeout = "-1ms"),
            defaults.copy(flushTimeout = "4294967296ms"),
        ) + listOf(-0.1, 0.0, 1.0, 1.1, Double.NaN, Double.POSITIVE_INFINITY).map {
            ratio.copy(redundancy = it)
        }
        for (direction in invalid) {
            assertFailsWith<IllegalArgumentException>(direction.toString()) {
                ShadowQUICBean().apply { fecRx = direction }.outbound()
            }
        }
    }

    @Test
    fun `FEC rejects unknown binary versions and modes`() {
        assertFailsWith<IllegalArgumentException> { ShadowQUICFecMode.fromValue(99) }
        val output = BinaryOutput()
        output.writeInt(1)
        assertFailsWith<IllegalArgumentException> {
            ShadowQUICFecDirection.deserialize(BinaryInput(output.toByteArray()))
        }
    }

    @Test
    fun `version 6 stores only flags for disabled FEC and copies both directions`() {
        val bean = ShadowQUICBean()
        fun bytes() = BinaryOutput().also { bean.serialize(it) }.toByteArray()

        val disabled = bytes()
        assertEquals(6, BinaryInput(disabled).readInt())
        assertEquals(listOf<Byte>(0, 0), disabled.takeLast(2))
        val legacy = Buffer().write(disabled.copyOf().apply { this[0] = 5 })
        val old = ShadowQUICBean().apply { deserialize(BinaryInput(legacy)) }
        assertNull(old.fecTx)
        assertNull(old.fecRx)
        assertEquals(2L, legacy.size)

        bean.fecTx = ShadowQUICFecDirection(
            initial = true,
            mode = ShadowQUICFecMode.EXPLICIT,
            n = 20,
            k = 16,
            redundancy = 0.125,
            flushTimeout = "15ms",
        )
        // Four ints, two booleans, one double and a terminated ASCII string.
        val fixedSize = 4 * Int.SIZE_BYTES + 2 + Double.SIZE_BYTES
        assertEquals(disabled.size + fixedSize + 4, bytes().size)
        bean.fecRx = ShadowQUICFecDirection(
            adaptive = true,
            mode = ShadowQUICFecMode.REDUNDANCY,
            redundancy = 0.37,
            flushTimeout = "0ms",
        )
        assertEquals(disabled.size + 2 * fixedSize + 7, bytes().size)
        val restored = assertNotNull(BeanConverters.shadowQUICDeserialize(BeanConverters.serialize(bean)))
        val incoming = ShadowQUICBean()
        bean.applyFeatureSettings(incoming)
        for (copy in listOf(restored, incoming)) {
            assertEquals(bean.fecTx, copy.fecTx)
            assertEquals(bean.fecRx, copy.fecRx)
        }
    }

    @Test
    fun `buildSingBoxOutboundShadowQUICBean should emit shadowquic outbound with JLS TLS, port hopping, FEC, and QUIC options`() {
        val bean = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
            serverAddress = "example.com"
            serverPort = 8443
            username = "jls-user"
            password = "jls-pass"
            sni = "sni.example.com"
            alpn = "h3, h2"
            congestionControl = "new-reno"
            zeroRTT = true
            udpOverStream = true
            initialMTU = 1350
            minimumMTU = 1280
            keepAliveInterval = 15000
            mtuDiscovery = true
            blackholeDetection = true
            gso = true
            hopInterval = "30s"
            hopIntervalJitter = "5s"
            fecTx = ShadowQUICFecDirection(
                initial = true,
                mode = ShadowQUICFecMode.EXPLICIT,
                n = 20,
                k = 15,
                flushTimeout = "15ms",
            )
            fecRx = ShadowQUICFecDirection(
                adaptive = true,
                mode = ShadowQUICFecMode.REDUNDANCY,
                redundancy = 0.25,
                flushTimeout = "0ms",
            )
        }

        val outbound = assertIs<SingBoxOptions.Outbound_ShadowQUICOptions>(
            buildSingBoxOutboundShadowQUICBean(bean),
        )

        assertEquals(SingBoxConstants.TYPE_SHADOWQUIC, outbound.type)
        assertEquals("example.com", outbound.server)
        assertEquals(8443, outbound.server_port)
        val tls = assertNotNull(outbound.tls)
        assertEquals(true, tls.enabled)
        assertEquals("sni.example.com", tls.server_name)
        assertEquals(listOf("h3", "h2"), tls.alpn?.toList())
        assertEquals("jls-user", tls.jls?.username)
        assertEquals("jls-pass", tls.jls?.password)
        assertEquals("new_reno", outbound.congestion_control)
        assertNull(outbound.brutal)
        assertEquals(true, outbound.zero_rtt_handshake)
        assertEquals(true, outbound.udp_over_stream)
        assertEquals(1350, outbound.initial_packet_size)
        assertEquals(1280, outbound.min_packet_size)
        assertEquals("15000ms", outbound.keep_alive_period)
        assertEquals(false, outbound.disable_path_mtu_discovery)
        assertEquals(true, outbound.enable_mtu_black_hole_detection)
        assertEquals("30s", outbound.hop_interval)
        assertEquals("5s", outbound.hop_interval_jitter)

        val fecTx = assertNotNull(outbound.fec?.tx)
        assertEquals(true, fecTx.enable)
        assertEquals(true, fecTx.initial)
        assertNull(fecTx.adaptive)
        assertEquals(20, fecTx.n)
        assertEquals(15, fecTx.k)
        assertNull(fecTx.redundancy)
        assertEquals("15ms", fecTx.flush_timeout)

        val fecRx = assertNotNull(outbound.fec?.rx)
        assertEquals(true, fecRx.enable)
        assertNull(fecRx.initial)
        assertEquals(true, fecRx.adaptive)
        assertNull(fecRx.n)
        assertNull(fecRx.k)
        assertEquals(0.25, fecRx.redundancy)
        assertEquals("0ms", fecRx.flush_timeout)

        val serialized = outbound.asKxsMap()
        assertFalse("gso" in serialized)
    }

    @Test
    fun `buildSingBoxOutboundShadowQUICBean should disable PMTUD and omit blackhole detection when mtuDiscovery is false`() {
        val bean = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
            serverAddress = "example.com"
            serverPort = 443
            mtuDiscovery = false
            blackholeDetection = true
        }

        val outbound = assertIs<SingBoxOptions.Outbound_ShadowQUICOptions>(
            buildSingBoxOutboundShadowQUICBean(bean),
        )

        assertEquals(true, outbound.disable_path_mtu_discovery)
        assertNull(outbound.enable_mtu_black_hole_detection)
    }

    @Test
    fun `buildSingBoxOutboundShadowQUICBean should emit brutal bandwidth in decimal bps`() {
        DataStore.uploadSpeed.setBlocking(100)

        val bean = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SHADOW_QUIC
            serverAddress = "example.com"
            serverPort = 443
            congestionControl = ShadowQUICBean.CONGESTION_CONTROL_BRUTAL
        }

        val outbound = assertIs<SingBoxOptions.Outbound_ShadowQUICOptions>(
            buildSingBoxOutboundShadowQUICBean(bean),
        )

        assertEquals(ShadowQUICBean.CONGESTION_CONTROL_BRUTAL, outbound.congestion_control)
        assertEquals(100_000_000L, outbound.brutal?.bandwidth)
    }

    @Test
    fun `buildSingBoxOutboundShadowQUICBean should emit sunnyquic outbound with certificates, extra paths, and max_paths`() {
        DataStore.uploadSpeed.setBlocking(50)

        val bean = ShadowQUICBean().apply {
            subProtocol = ShadowQUICBean.SUB_PROTOCOL_SUNNY_QUIC
            serverAddress = "primary.example.com"
            serverPort = 443
            username = "sunny-user"
            password = "sunny-pass"
            sni = "tls.example.com"
            alpn = "h3"
            certificates = "-----BEGIN CERTIFICATE-----\nTEST\n-----END CERTIFICATE-----"
            congestionControl = ShadowQUICBean.CONGESTION_CONTROL_BRUTAL
            zeroRTT = true
            udpOverStream = true
            initialMTU = 1320
            minimumMTU = 1280
            keepAliveInterval = 10000
            mtuDiscovery = true
            gso = true
            extraPaths = listOf(
                "1.1.1.1:8443",
                "eth0 -> extra.example.com:8443",
                "0.0.0.0:50001 -> [2606:4700:4700::1111]:443",
                "[::]:50002 -> 2.2.2.2:8443",
            ).joinToString("\n")
            maxPaths = 0
        }

        val allPathsOutbound = assertIs<SingBoxOptions.Outbound_SunnyQUICOptions>(
            buildSingBoxOutboundShadowQUICBean(bean),
        )

        assertEquals(SingBoxConstants.TYPE_SUNNYQUIC, allPathsOutbound.type)
        assertEquals("primary.example.com", allPathsOutbound.server)
        assertEquals(443, allPathsOutbound.server_port)
        assertEquals("sunny-user", allPathsOutbound.username)
        assertEquals("sunny-pass", allPathsOutbound.password)
        val tls = assertNotNull(allPathsOutbound.tls)
        assertEquals(true, tls.enabled)
        assertEquals("tls.example.com", tls.server_name)
        assertEquals(listOf("h3"), tls.alpn?.toList())
        assertEquals(
            listOf("-----BEGIN CERTIFICATE-----", "TEST", "-----END CERTIFICATE-----"),
            tls.certificate?.toList(),
        )
        assertEquals(ShadowQUICBean.CONGESTION_CONTROL_BRUTAL, allPathsOutbound.congestion_control)
        assertEquals(50_000_000L, allPathsOutbound.brutal?.bandwidth)
        assertEquals(true, allPathsOutbound.zero_rtt_handshake)
        assertEquals(true, allPathsOutbound.udp_over_stream)
        assertEquals(1320, allPathsOutbound.initial_packet_size)
        assertEquals(1280, allPathsOutbound.min_packet_size)
        assertEquals("10000ms", allPathsOutbound.keep_alive_period)
        assertEquals(false, allPathsOutbound.disable_path_mtu_discovery)
        assertNull(allPathsOutbound.max_paths)

        val extraPaths = assertNotNull(allPathsOutbound.extra_paths)
        assertEquals(4, extraPaths.size)

        assertEquals("1.1.1.1", extraPaths[0].server)
        assertEquals(8443, extraPaths[0].server_port)
        assertNull(extraPaths[0].bind_interface)
        assertNull(extraPaths[0].inet4_bind_address)
        assertNull(extraPaths[0].inet6_bind_address)

        assertEquals("extra.example.com", extraPaths[1].server)
        assertEquals(8443, extraPaths[1].server_port)
        assertEquals("eth0", extraPaths[1].bind_interface)
        assertNull(extraPaths[1].inet4_bind_address)
        assertNull(extraPaths[1].inet6_bind_address)

        assertEquals("2606:4700:4700::1111", extraPaths[2].server)
        assertEquals(443, extraPaths[2].server_port)
        assertNull(extraPaths[2].bind_interface)
        assertEquals("0.0.0.0", extraPaths[2].inet4_bind_address)
        assertNull(extraPaths[2].inet6_bind_address)

        assertEquals("2.2.2.2", extraPaths[3].server)
        assertEquals(8443, extraPaths[3].server_port)
        assertNull(extraPaths[3].bind_interface)
        assertNull(extraPaths[3].inet4_bind_address)
        assertEquals("::", extraPaths[3].inet6_bind_address)

        assertFalse("gso" in allPathsOutbound.asKxsMap())

        bean.maxPaths = 2
        val limitedOutbound = assertIs<SingBoxOptions.Outbound_SunnyQUICOptions>(
            buildSingBoxOutboundShadowQUICBean(bean),
        )
        assertEquals(2, limitedOutbound.extra_paths?.size)
        assertEquals(3, limitedOutbound.max_paths)
    }
}
