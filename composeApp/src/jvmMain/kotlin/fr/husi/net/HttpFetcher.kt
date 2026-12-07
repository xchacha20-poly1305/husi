package fr.husi.net

import fr.husi.database.DataStore
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.io.IOException
import okio.BufferedSink
import org.koin.core.context.GlobalContext

data class LocalHttpProxy(
    val port: Int,
    val username: String,
    val password: String,
)

data class HttpFetchRequest(
    val url: String,
    val userAgent: String,
    val headers: Map<String, String> = emptyMap(),
    /**
     * Leaves the exchange without an overall deadline, for large downloads (app update
     * packages, rule set archives) that can take minutes on a slow connection.
     * Connection setup still times out, and a stalled transfer still fails.
     */
    val noOverallDeadline: Boolean = false,
    /** Forces TLS 1.3. */
    val restrictedTls: Boolean = false,
    /** Hex SHA-256 of a leaf certificate accepted even when self-signed (OOCv1). */
    val pinnedSha256: String? = null,
    val proxy: LocalHttpProxy? = null,
    /** age identities that decrypt an armored response body. */
    val ageIdentities: String? = null,
)

class HttpTextResponse(
    val content: String,
    private val headerLookup: (name: String) -> String?,
) {
    /** First value of response header [name], matched case-insensitively. */
    fun header(name: String): String? = headerLookup(name)
}

class HttpRangeUnsupportedException(
    val statusCode: Int,
    message: String,
) : IOException(message)

typealias DownloadProgress = (copiedBytes: Long, contentLength: Long) -> Unit

interface HttpFetcher {
    suspend fun fetchText(request: HttpFetchRequest): HttpTextResponse

    suspend fun fetchBytes(request: HttpFetchRequest): ByteArray {
        return fetchText(request).content.encodeToByteArray()
    }

    /**
     * Fetches inclusive byte range `[start, endInclusive]` and streams it to [output].
     * Expects HTTP `206 Partial Content` and returns the final (possibly redirected) URL.
     */
    suspend fun fetchRange(
        request: HttpFetchRequest,
        start: Long,
        endInclusive: Long,
        output: BufferedSink,
        onChunk: suspend (Int) -> Unit = {},
    ): String {
        throw HttpRangeUnsupportedException(HttpStatus.NOT_IMPLEMENTED, "Range requests unsupported")
    }

    suspend fun download(
        request: HttpFetchRequest,
        target: PlatformFile,
        onProgress: DownloadProgress = { _, _ -> },
    )
}

fun resolveHttpFetcher(): HttpFetcher = GlobalContext.get().get()

suspend fun localHttpProxy(): LocalHttpProxy? {
    if (!DataStore.serviceState.connected) return null
    return LocalHttpProxy(
        port = DataStore.mixedPort.get(),
        username = DataStore.inboundUsername.get(),
        password = DataStore.inboundPassword.get(),
    )
}
