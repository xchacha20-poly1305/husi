package fr.husi.net

import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

private val tlsProvider by lazy { BouncyCastleJsseProvider(BouncyCastleProvider()) }

internal fun appTlsContext(trust: X509TrustManager?): SSLContext {
    return SSLContext.getInstance("TLS", tlsProvider).apply {
        init(null, trust?.let { arrayOf(it) }, null)
    }
}
