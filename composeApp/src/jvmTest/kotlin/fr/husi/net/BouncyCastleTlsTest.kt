package fr.husi.net

import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
import org.bouncycastle.tls.NamedGroup
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BouncyCastleTlsTest {

    @Test
    fun `appTlsContext uses BCJSSE and offers X25519MLKEM768 in ClientHello`() {
        val context = appTlsContext(trust = null)
        assertEquals(BouncyCastleJsseProvider.PROVIDER_NAME, context.provider.name)
        assertClientHelloOffersX25519MlKem768(context)
    }
}

internal data class ClientHelloKeyGroups(
    val supportedGroups: List<Int>,
    val keyShareLengthsByGroup: Map<Int, Int>,
)

internal fun assertClientHelloOffersX25519MlKem768(context: SSLContext) {
    val clientHelloRecord = captureClientHelloRecord(context)
    val parsed = parseClientHelloKeyGroups(clientHelloRecord)

    assertTrue(
        NamedGroup.X25519MLKEM768 in parsed.supportedGroups,
        "Expected X25519MLKEM768 in supported_groups, got: ${parsed.supportedGroups}",
    )
    assertEquals(
        NamedGroup.X25519MLKEM768,
        parsed.supportedGroups.first(),
        "Expected X25519MLKEM768 to be the most preferred supported group",
    )
    assertEquals(
        X25519_MLKEM768_KEY_SHARE_BYTES,
        parsed.keyShareLengthsByGroup[NamedGroup.X25519MLKEM768],
        "Expected X25519MLKEM768 key share entry in ClientHello, got: ${parsed.keyShareLengthsByGroup}",
    )
}

private fun captureClientHelloRecord(context: SSLContext): ByteArray {
    val executor = Executors.newSingleThreadExecutor()
    try {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val serverFuture = executor.submit<ByteArray> {
                server.accept().use { accepted ->
                    accepted.soTimeout = SOCKET_TIMEOUT_MS
                    val input = DataInputStream(accepted.getInputStream())
                    val contentType = input.readUnsignedByte()
                    assertEquals(TLS_RECORD_HANDSHAKE, contentType)
                    input.readUnsignedShort() // legacy_record_version
                    val recordLength = input.readUnsignedShort()
                    ByteArray(recordLength).also { input.readFully(it) }
                }
            }

            val _ = runCatching {
                (context.socketFactory.createSocket(server.inetAddress, server.localPort) as SSLSocket).use { socket ->
                    socket.soTimeout = SOCKET_TIMEOUT_MS
                    socket.enabledProtocols = arrayOf("TLSv1.3")
                    socket.startHandshake()
                }
            }

            return serverFuture.get(SOCKET_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        }
    } finally {
        executor.shutdownNow()
    }
}

private fun parseClientHelloKeyGroups(handshakeRecord: ByteArray): ClientHelloKeyGroups {
    val buffer = ByteBuffer.wrap(handshakeRecord)
    val handshakeType = buffer.get().toInt() and 0xFF
    assertEquals(TLS_HANDSHAKE_CLIENT_HELLO, handshakeType)

    // Skip 3-byte handshake length, 2-byte legacy_version, and 32-byte random.
    skip(buffer, 3 + 2 + 32)

    // Skip legacy_session_id, cipher_suites, and legacy_compression_methods.
    val sessionIdLength = readUint8(buffer)
    skip(buffer, sessionIdLength)
    val cipherSuitesLength = readUint16(buffer)
    skip(buffer, cipherSuitesLength)
    val compressionMethodsLength = readUint8(buffer)
    skip(buffer, compressionMethodsLength)

    val extensionsLength = readUint16(buffer)
    val extensionsEnd = buffer.position() + extensionsLength
    val supportedGroups = mutableListOf<Int>()
    val keyShareLengthsByGroup = linkedMapOf<Int, Int>()

    while (buffer.position() < extensionsEnd) {
        val extensionType = readUint16(buffer)
        val extensionLength = readUint16(buffer)
        val extensionEnd = buffer.position() + extensionLength

        when (extensionType) {
            EXTENSION_SUPPORTED_GROUPS -> {
                val listLength = readUint16(buffer)
                val listEnd = buffer.position() + listLength
                while (buffer.position() < listEnd) {
                    supportedGroups += readUint16(buffer)
                }
            }

            EXTENSION_KEY_SHARE -> {
                val sharesLength = readUint16(buffer)
                val sharesEnd = buffer.position() + sharesLength
                while (buffer.position() < sharesEnd) {
                    val group = readUint16(buffer)
                    val keyExchangeLength = readUint16(buffer)
                    skip(buffer, keyExchangeLength)
                    keyShareLengthsByGroup[group] = keyExchangeLength
                }
            }
        }

        buffer.position(extensionEnd)
    }

    return ClientHelloKeyGroups(
        supportedGroups = supportedGroups,
        keyShareLengthsByGroup = keyShareLengthsByGroup,
    )
}

private fun readUint8(buffer: ByteBuffer): Int = buffer.get().toInt() and 0xFF

private fun readUint16(buffer: ByteBuffer): Int = buffer.short.toInt() and 0xFFFF

private fun skip(buffer: ByteBuffer, count: Int) {
    buffer.position(buffer.position() + count)
}

private const val SOCKET_TIMEOUT_MS = 5_000
private const val TLS_RECORD_HANDSHAKE = 0x16
private const val TLS_HANDSHAKE_CLIENT_HELLO = 0x01
private const val EXTENSION_SUPPORTED_GROUPS = 0x000A
private const val EXTENSION_KEY_SHARE = 0x0033

// ML-KEM-768 encapsulation key (1184 bytes) + X25519 public key (32 bytes).
private const val X25519_MLKEM768_KEY_SHARE_BYTES = 1184 + 32
