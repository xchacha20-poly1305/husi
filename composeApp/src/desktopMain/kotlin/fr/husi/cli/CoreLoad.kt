package fr.husi.cli

import fr.husi.CORE_SOCKET_NAME
import fr.husi.core.CoreClient
import fr.husi.core.WireCoreClient
import fr.husi.ktx.Logs
import fr.husi.platform.PlatformInfo
import fr.husi.repository.CoreHostController
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.runBlocking

fun connectClient(socketBasePath: String): CoreClient? {
    val client = WireCoreClient.local { socketBasePath }
    runCatching {
        runBlocking { client.probe() }
    }.onFailure {
        // Not reaching a host is the normal case for a stopped husi, so this stays
        // at debug level; callers tell the user what they could not reach.
        Logs.d("probe core host at $socketBasePath: ${it.message}")
        val _ = runCatching {
            runBlocking { client.close() }
        }
        return null
    }
    return client
}

/**
 * Connects to whichever host the UI would have attached to: the privileged
 * system daemon when its socket answers, otherwise the per-user session host.
 *
 * [CoreHostController] resolves the same order, but it stores the winner in its
 * own process. A separate process — a CLI subcommand, a scheduled task run —
 * inherits nothing, so it has to repeat the probe rather than assume the
 * session path.
 *
 * @return null when neither host answers.
 */
internal fun connectExistingHost(
    sessionBasePath: String,
    daemonBasePath: String = CoreHostController.daemonSocketBasePath(),
    connect: (String) -> CoreClient? = ::connectClient,
): CoreClient? {
    if (CoreHostController.daemonSocketPresent(daemonBasePath)) {
        connect(daemonBasePath)?.let { return it }
    }
    return connect(sessionBasePath)
}

/** Both socket paths [connectExistingHost] tries, for user-facing diagnostics. */
fun hostSocketPaths(sessionBasePath: String): List<String> {
    val sessionSocket = PlatformFile(sessionBasePath).resolve(CORE_SOCKET_NAME).path
    val daemonBasePath = CoreHostController.daemonSocketBasePath()
    val daemonSocket = if (PlatformInfo.isWindows) {
        // The Windows daemon endpoint is the named pipe itself, not a directory.
        daemonBasePath
    } else {
        PlatformFile(daemonBasePath).resolve(CORE_SOCKET_NAME).path
    }
    return listOf(daemonSocket, sessionSocket)
}

fun connectRemoteClient(serverURL: String, secret: String): CoreClient {
    // The CLI skips the runtime bootstrap, which writes the roots of the user's certificate
    // provider, so it trusts the platform default.
    val client = WireCoreClient.remote(serverURL, secret)
    try {
        runBlocking { client.probe() }
    } catch (e: Exception) {
        val _ = runCatching { runBlocking { client.close() } }
        throw e
    }
    return client
}
