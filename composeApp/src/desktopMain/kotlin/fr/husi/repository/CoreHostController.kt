package fr.husi.repository

import fr.husi.CORE_SOCKET_NAME
import fr.husi.CertProvider
import fr.husi.Key
import fr.husi.PLUGIN_CA_FILE
import fr.husi.bg.BackendState
import fr.husi.bg.OpenConnectAuthWatcher
import fr.husi.bg.OpenVPNAuthWatcher
import fr.husi.bg.ServiceAlert
import fr.husi.bg.ServiceState
import fr.husi.bg.TailscaleNotificationWatcher
import fr.husi.bg.buildPluginSpecs
import fr.husi.bg.initPlugins
import fr.husi.bg.proto.TrafficLooper
import fr.husi.core.CoreClient
import fr.husi.core.CoreStateReconciliation
import fr.husi.core.WireCoreClient
import fr.husi.core.reconciliationFor
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.fmt.LOCALHOST4
import fr.husi.fmt.buildConfig
import fr.husi.ktx.Logs
import fr.husi.ktx.atomicReplace
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.canExecute
import fr.husi.ktx.createPlatformTempFile
import fr.husi.ktx.deleteBlocking
import fr.husi.ktx.readableMessage
import fr.husi.ktx.toAbsoluteFile
import fr.husi.ktx.toJavaFile
import fr.husi.ktx.writeText
import fr.husi.platform.Platform
import fr.husi.platform.PlatformInfo
import fr.husi.plugin.PluginNotFoundException
import fr.husi.proto.v1.ClientMetadata
import fr.husi.proto.v1.GetDaemonInfoResponse
import fr.husi.proto.v1.Hosting
import fr.husi.proto.v1.Ownership
import fr.husi.proto.v1.RootCertificateStore
import fr.husi.proto.v1.ServiceOptions
import fr.husi.proto.v1.StartServiceRequest
import fr.husi.proto.v1.TunBackend
import fr.husi.resolvePackagedLauncherExecutable
import fr.husi.resources.Res
import fr.husi.resources.invalid_server
import fr.husi.resources.profile_empty
import fr.husi.resources.service_failed
import fr.husi.resources.tun_backend_required
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.resolve
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import fr.husi.proto.daemon.ServiceStatus as DaemonServiceStatus

data class CoreHostState(
    val isDaemon: Boolean = false,
    val apiVersionMismatch: Boolean = false,
    val foreignOwner: DaemonOwner? = null,
)

data class DaemonOwner(
    val name: String,
    val id: String,
)

private enum class SessionTeardown {
    Graceful,
    Forced,
    Immediate,
}

internal class CoreHostController(
    private val repository: DesktopRepository,
    private val resolveCoreClient: () -> CoreClient = { GlobalContext.get().get() },
    private val resolveCoreBinary: () -> PlatformFile? = ::resolveHusiCoreBinary,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    systemProxyBackend: SystemProxyBackend? = null,
    private val daemonBasePath: String = daemonSocketBasePath(),
    private val createDaemonClient: (String) -> CoreClient = { path ->
        WireCoreClient.local { path }
    },
) {
    private val systemProxyBackend: SystemProxyBackend = systemProxyBackend
        ?: platformSystemProxyBackend(daemonClient = { if (connectedToDaemon) coreClient else null })
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val access = Mutex()

    private var runningProfileName: String? = null
    var trafficLooper: TrafficLooper? = null
        private set
    private val cacheFiles = ArrayList<PlatformFile>()

    private var sessionProcess: Process? = null
    private var sessionStdin: java.io.OutputStream? = null
    private var hostReady = false

    /**
     * Set while the session child is being torn down on purpose (UI shutdown,
     * daemon reattach), so a stop that times out does not respawn it.
     */
    private var discardingSession = false

    /** True when the shared [CoreClient] is dialing the system daemon socket. */
    private var connectedToDaemon = false

    /** Only probe the daemon socket once per UI process unless it drops. */
    private var triedDaemon = false

    /**
     * Set when the attached daemon's API version differs from this app.
     * The daemon remains usable; Settings exposes an update action.
     */
    private var apiVersionMismatch = false

    /**
     * Set when the attached daemon is owned by another local user. The UI
     * stays read-only until the user takes over from Settings.
     */
    private var foreignOwner: DaemonOwner? = null

    private val coreStatus = MutableStateFlow<DaemonServiceStatus?>(null)
    private var coreStatusMirror: Job? = null
    private var daemonLease: Job? = null

    init {
        // Applying a status can tear the session down, which cancels the subscription above.
        // So split to two job.
        scope.launch {
            coreStatus.filterNotNull().collect {
                access.withLock {
                    // Read the flow instead of the collected value: having
                    // waited for the lock means a local command was running,
                    // and anything the core reported meanwhile supersedes
                    // whatever woke this collector.
                    coreStatus.value?.let { latest -> reconcileWithCoreLocked(latest) }
                }
            }
        }
        scope.launch {
            combine(DataStore.systemProxy.flow(), DataStore.hasInboundAuthFlow(), ::Pair).collect {
                access.withLock { syncSystemProxyLocked() }
            }
        }
    }

    /**
     * Mirrors [connectedToDaemon] / [apiVersionMismatch] / [foreignOwner] for
     * Settings and other UI. Private fields remain the source of truth.
     */
    val hostState: StateFlow<CoreHostState>
        field = MutableStateFlow(CoreHostState())

    private var systemProxyApplied = false

    private val coreRunDir: PlatformFile
        get() = repository.coreRunDir

    private val socketBasePath: String
        get() = repository.coreSocketBasePath

    private val coreClient: CoreClient
        get() = resolveCoreClient()

    /**
     * Connects to a live system daemon if present, otherwise spawns
     * `husi-core session` and waits until the gRPC bridge answers.
     * Blocks the caller; safe to invoke from UI bootstrap before the event loop starts.
     */
    fun ensureHost() {
        runBlocking {
            access.withLock {
                ensureHostLocked()
                writeRootCertificatesLocked()
            }
        }
    }

    fun start() {
        runExclusive { startLocked() }
    }

    fun reload() {
        runExclusive { reloadLocked() }
    }

    fun stop(): Job = runExclusive {
        stopLocked()
    }

    fun shutdownHost() {
        runBlocking {
            val finished = withTimeoutOrNull(SHUTDOWN_TIMEOUT) {
                access.withLock {
                    discardingSession = true
                    try {
                        if (connectedToDaemon) {
                            detachDaemonClientLocked()
                        } else {
                            stopLocked()
                            closeSessionLocked(SessionTeardown.Immediate)
                        }
                    } finally {
                        discardingSession = false
                        clearOsSystemProxyLocked()
                    }
                }
                true
            }
            if (finished == null) {
                Logs.w("core host shutdown exceeded $SHUTDOWN_TIMEOUT; abandoning the session child")
                abandonSessionProcess()
            }
        }
    }

    /**
     * Drop any session host, clear prior daemon-attach attempts, and try to
     * attach to the system daemon again (e.g. after elevated
     * `husi-core service install`). Safe while stopped.
     *
     * If a **session-mode** proxy was running, it is stopped so the session
     * child can be torn down. An already-running **daemon** service is left
     * alone; only the UI client's connection is re-established.
     */
    suspend fun reattachDaemon() {
        withContext(ioDispatcher) {
            access.withLock {
                if (connectedToDaemon) {
                    detachDaemonClientLocked()
                } else {
                    discardingSession = true
                    try {
                        if (hostReady && DataStore.serviceState.canStop) {
                            stopLocked()
                        }
                        closeSessionLocked()
                    } finally {
                        discardingSession = false
                    }
                }
                triedDaemon = false
                apiVersionMismatch = false
                foreignOwner = null
                publishHostState()
                ensureHostLocked()
                writeRootCertificatesLocked()
            }
        }
    }

    /**
     * Explicit takeover of a daemon owned by another local user. Disconnects
     * that owner's client. Failures propagate so the UI can surface them.
     */
    suspend fun takeOverDaemon() {
        withContext(ioDispatcher) {
            access.withLock {
                coreClient.takeOverService()
                val ownership = coreClient.getDaemonInfo().requireOwnership()
                if (!ownership.claimed) {
                    coreClient.claimService()
                }
                foreignOwner = null
                startDaemonLease()
                publishHostState()
            }
        }
    }

    private fun publishHostState() {
        hostState.value = CoreHostState(
            isDaemon = connectedToDaemon,
            apiVersionMismatch = apiVersionMismatch,
            foreignOwner = foreignOwner,
        )
    }

    private fun runExclusive(block: suspend () -> Unit): Job = scope.launch {
        access.withLock { block() }
    }

    private suspend fun useNetworkManagerTun() = PlatformInfo.isLinux
        && DataStore.serviceMode.get() == Key.MODE_VPN && DataStore.networkManagerTun.get()

    private suspend fun ensureHostLocked() {
        // Already on a live daemon — just re-probe.
        if (connectedToDaemon && hostReady) {
            if (probeHost()) return
            Logs.w("daemon connection lost; falling back to session")
            releaseDaemonLocked()
        }

        // Already on a live session — re-probe.
        if (!connectedToDaemon && hostReady && sessionProcess?.isAlive == true) {
            if (probeHost()) return
            markHostLost()
        }

        // Try the system daemon first (once per attach cycle).
        if (!connectedToDaemon && !triedDaemon) {
            triedDaemon = true
            if (tryAttachDaemonLocked()) {
                return
            }
        }

        // Session fallback.
        if (sessionProcess?.isAlive != true) {
            spawnSessionLocked()
        }
        waitForHostReady()
        markHostReady()
    }

    /**
     * Writes the roots of the user's certificate provider to [PLUGIN_CA_FILE], for plugins and
     * the remote control client. The core host reads the store, so Mozilla's and Chrome's
     * bundles come from the same sing-box build that runs the service.
     */
    private suspend fun writeRootCertificatesLocked() {
        try {
            val pem = coreClient.getRootCertificates(rootCertificateStore(DataStore.certProvider.get()))
            withContext(ioDispatcher) {
                val directory = repository.externalAssetsDir
                val pending = createPlatformTempFile("husi-roots-", ".pem", directory)
                try {
                    pending.writeText(pem)
                    pending.atomicReplace(directory.resolve(PLUGIN_CA_FILE))
                } finally {
                    pending.deleteBlocking()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.w("write root certificates", e)
        }
    }

    private fun markHostReady() {
        hostReady = true
        startCoreStatusMirror()
    }

    private fun markHostLost() {
        hostReady = false
        stopCoreStatusMirror()
    }

    /**
     * Feeds the core's own service status into the local state machine.
     */
    private fun startCoreStatusMirror() {
        if (coreStatusMirror?.isActive == true) return
        coreStatusMirror = scope.launch {
            coreClient.subscribeServiceStatus().collect { coreStatus.value = it }
        }
    }

    private fun startDaemonLease() {
        if (foreignOwner != null || daemonLease?.isActive == true) return
        daemonLease = scope.launch {
            coreClient.attachClient().collect { }
        }
    }

    private fun stopDaemonLease() {
        daemonLease?.cancel()
        daemonLease = null
    }

    private fun stopCoreStatusMirror() {
        coreStatusMirror?.cancel()
        coreStatusMirror = null
        coreStatus.value = null
    }

    private suspend fun reconcileWithCoreLocked(status: DaemonServiceStatus) {
        val reconciliation = reconciliationFor(status.status, DataStore.serviceState) ?: return
        Logs.i("core reports ${status.status}, local state is ${DataStore.serviceState}: $reconciliation")
        when (reconciliation) {
            CoreStateReconciliation.Adopt -> adoptRunningServiceLocked()

            CoreStateReconciliation.MarkStarting ->
                changeState(ServiceState.Connecting, runningProfileName)

            CoreStateReconciliation.Abandon -> abandonServiceLocked(status.errorMessage)
        }
    }

    private suspend fun adoptRunningServiceLocked() {
        val metadata = runCatching {
            coreClient.getClientMetadata().client_metadata
        }.onFailure {
            Logs.w("read the client metadata of the adopted service", it)
        }.getOrNull()
        runningProfileName = metadata?.profile_name?.blankAsNull()
        changeState(ServiceState.Connected, runningProfileName)
        BackendState.setConnected(true)
        syncSystemProxyLocked()

        // Last: this one goes to disk, and the UI should not wait for it.
        metadata?.profile_id?.takeIf { it > 0L }?.let {
            DataStore.currentProfile.set(it)
        }
    }

    /**
     * @param errorMessage What the core reported, empty for an orderly stop.
     */
    private suspend fun abandonServiceLocked(errorMessage: String) {
        val message = errorMessage.blankAsNull()?.let {
            "${repository.getString(Res.string.service_failed)}: $it"
        }
        stopLocked(message)
    }

    /**
     * Probe the platform-standard daemon socket. On success, claim ownership,
     * point the shared [CoreClient] at the daemon, and mark ready.
     */
    private suspend fun tryAttachDaemonLocked(): Boolean {
        val daemonPath = daemonBasePath
        if (!daemonSocketPresent(daemonPath)) {
            Logs.d("no daemon socket at $daemonPath")
            return false
        }

        val probeClient = createDaemonClient(daemonPath)
        try {
            probeClient.probe()
            val info = probeClient.getDaemonInfo()
            if (info.hosting != Hosting.HOSTING_DAEMON) {
                Logs.d("socket at $daemonPath is not a daemon (hosting=${info.hosting})")
                return false
            }
            checkApiVersion(info)
            tryClaimDaemon(probeClient, info)
        } catch (e: Exception) {
            Logs.d("No daemon found, falling back to session: ${e.message}")
            return false
        } finally {
            val _ = runCatching { probeClient.close() }
        }

        switchToDaemonClient(daemonPath)
        connectedToDaemon = true
        markHostReady()
        startDaemonLease()
        publishHostState()
        Logs.i("connected to system daemon at $daemonPath")
        return true
    }

    private suspend fun switchToDaemonClient(daemonPath: String) {
        val _ = runCatching { coreClient.close() }
        repository.coreSocketBasePath = daemonPath
    }

    /**
     * Drop the shared client connection without stopping the daemon service.
     * Resets the dial path to the session working dir for a later fallback.
     */
    private suspend fun detachDaemonClientLocked() {
        markHostLost()
        stopDaemonLease()
        OpenConnectAuthWatcher.stop()
        OpenVPNAuthWatcher.stop()
        TailscaleNotificationWatcher.stop()
        trafficLooper?.stop()
        trafficLooper = null
        val _ = runCatching { coreClient.close() }
        repository.resetCoreSocketBasePath()
        connectedToDaemon = false
        apiVersionMismatch = false
        foreignOwner = null
        publishHostState()
    }

    private fun checkApiVersion(info: GetDaemonInfoResponse) {
        val daemonVersion = info.api_version
        apiVersionMismatch = daemonVersion != API_VERSION
        if (apiVersionMismatch) {
            val message =
                "Daemon API version differs (daemon: $daemonVersion, app: ${API_VERSION}). Update available."
            Logs.w(message)
            BackendState.emitAlert(ServiceAlert.Common(message))
        }
        publishHostState()
    }

    private fun GetDaemonInfoResponse.requireOwnership(): Ownership {
        return ownership ?: throw IOException("Daemon response omitted ownership information")
    }

    internal suspend fun tryClaimDaemon(client: CoreClient, info: GetDaemonInfoResponse) {
        val ownership = info.requireOwnership()
        if (ownership.claimed && !ownership.owned_by_caller) {
            Logs.w("Daemon owned by ${ownership.owner_name} (${ownership.owner_id}); attaching read-only")
            foreignOwner = DaemonOwner(
                name = ownership.owner_name,
                id = ownership.owner_id,
            )
            publishHostState()
            return
        }
        foreignOwner = null
        if (!ownership.claimed) {
            client.claimService()
        }
        publishHostState()
    }

    private suspend fun reloadLocked() {
        when {
            DataStore.selectedProxy.get() == 0L -> {
                stopLocked(repository.getString(Res.string.profile_empty))
            }

            DataStore.serviceState == ServiceState.Stopped || DataStore.serviceState == ServiceState.Idle -> {
                startLocked()
            }

            DataStore.serviceState.canStop -> {
                stopLocked()
                startLocked()
            }

            else -> Logs.w("Illegal state ${DataStore.serviceState} when invoking reload")
        }
    }

    private suspend fun startLocked() {
        val state = DataStore.serviceState
        if (state.canStop || state == ServiceState.Stopping) return

        val profile = ProfileManager.getProfile(DataStore.selectedProxy.get())
        if (profile == null) {
            stopLocked(repository.getString(Res.string.profile_empty))
            return
        }

        changeState(ServiceState.Connecting)
        BackendState.setConnected(false)

        try {
            ensureHostLocked()

            val owner = foreignOwner
            if (connectedToDaemon && owner != null) {
                val ownerLabel = owner.name.ifBlank { owner.id }
                stopLocked(
                    "Daemon is in use by $ownerLabel. Resolve the conflict in Settings.",
                )
                return
            }

            val isVPN = DataStore.serviceMode.get() == Key.MODE_VPN
            val networkManager = useNetworkManagerTun()
            if (networkManager && coreClient.getDaemonInfo().capabilities?.network_manager_tun != true) {
                throw IOException("This core host does not support NetworkManager TUN. Update husi-core.")
            }
            if (isVPN && !connectedToDaemon && !networkManager) {
                stopLocked(
                    if (PlatformInfo.isLinux) {
                        repository.getString(Res.string.tun_backend_required)
                    } else {
                        "TUN mode requires the system daemon. Install it via Settings or switch to proxy mode."
                    },
                )
                return
            }

            val config = buildConfig(profile)
            cacheFiles.clear()
            val pluginConfigs = initPlugins(
                metadata = config.metadata,
                cacheFiles = cacheFiles,
            )
            val pluginSpecs = buildPluginSpecs(
                metadata = config.metadata,
                pluginConfigs = pluginConfigs,
            )

            val request = StartServiceRequest(
                config = config.configJson,
                plugins = pluginSpecs,
                options = ServiceOptions(
                    root_certificates = rootCertificateStore(DataStore.certProvider.get()),
                    tun_backend = if (networkManager) {
                        TunBackend.TUN_BACKEND_NETWORK_MANAGER
                    } else {
                        TunBackend.TUN_BACKEND_NATIVE
                    },
                ),
                client_metadata = ClientMetadata(
                    profile_id = profile.id,
                    profile_name = profile.displayNameForService(),
                ),
            )
            coreClient.startService(request)
            OpenConnectAuthWatcher.start()
            OpenVPNAuthWatcher.start()
            TailscaleNotificationWatcher.start()

            trafficLooper = TrafficLooper(
                coreClient = coreClient,
                metadata = config.metadata,
                scope = scope,
            )
            trafficLooper?.start()

            DataStore.currentProfile.set(profile.id)
            runningProfileName = profile.displayNameForService()
            changeState(ServiceState.Connected, runningProfileName)
            BackendState.setConnected(true)
            syncSystemProxyLocked()
        } catch (e: Throwable) {
            when (e) {
                is UnknownHostException -> stopLocked(repository.getString(Res.string.invalid_server))
                is PluginNotFoundException ->
                    stopLocked(e.readableMessage, ServiceAlert.MissingPlugin(e.plugin))

                else -> stopLocked(
                    "${repository.getString(Res.string.service_failed)}: ${e.readableMessage}",
                )
            }
        }
    }

    private suspend fun stopLocked(
        message: String? = null,
        alert: ServiceAlert? = message?.takeIf { it.isNotBlank() }?.let { ServiceAlert.Common(it) },
    ) {
        if (DataStore.serviceState == ServiceState.Stopping) return

        changeState(ServiceState.Stopping, runningProfileName)
        BackendState.setConnected(false)

        cleanupLocked()
        syncSystemProxyLocked()
        runningProfileName = null

        BackendState.reset()
        changeState(ServiceState.Stopped)

        if (alert != null) {
            BackendState.emitAlert(alert)
        }
        if (!message.isNullOrBlank()) {
            Logs.w(message)
        }
    }

    private suspend fun cleanupLocked() {
        OpenConnectAuthWatcher.stop()
        OpenVPNAuthWatcher.stop()
        TailscaleNotificationWatcher.stop()

        trafficLooper?.stop()
        trafficLooper = null

        if (!stopBoxLocked() && !discardingSession) {
            // A host that will not stop keeps its ports and TUN device, so the
            // next start would fail.
            if (connectedToDaemon) {
                recoverDaemonLocked()
            } else {
                recoverSessionLocked()
            }
        }

        if (cacheFiles.isNotEmpty()) {
            withContext(ioDispatcher) {
                for (file in cacheFiles) {
                    val _ = runCatching { file.deleteBlocking() }
                }
            }
            cacheFiles.clear()
        }
    }

    private suspend fun stopBoxLocked(): Boolean {
        if (!hostReady) return true
        val acknowledged = withTimeoutOrNull(STOP_SERVICE_TIMEOUT) {
            runCatching { coreClient.stopService() }
                .onFailure { Logs.w(it) }
                .isSuccess
        }
        if (acknowledged == null) {
            Logs.w("StopService did not answer within $STOP_SERVICE_TIMEOUT")
            return false
        }
        return acknowledged
    }

    private suspend fun recoverDaemonLocked() {
        Logs.w("daemon host did not stop; detaching until it is replaced")
        daemonDetaches += 1
        runCatching {
            releaseDaemonLocked()
        }.onFailure {
            Logs.w(it)
        }
    }

    private suspend fun releaseDaemonLocked() {
        detachDaemonClientLocked()
        triedDaemon = false
    }

    private suspend fun recoverSessionLocked() {
        Logs.w("core host did not stop; restarting the session")
        sessionRestarts += 1
        runCatching {
            closeSessionLocked(SessionTeardown.Forced)
            spawnSessionLocked()
            waitForHostReady()
            markHostReady()
        }.onFailure {
            // The next ensureHostLocked spawns again; stopping must not fail.
            Logs.w(it)
        }
    }

    private suspend fun spawnSessionLocked() {
        closeSessionLocked()
        // Ensure the shared client dials the session working dir, not a stale daemon path.
        repository.resetCoreSocketBasePath()
        connectedToDaemon = false
        apiVersionMismatch = false
        foreignOwner = null
        publishHostState()

        val process = withContext(ioDispatcher) {
            coreRunDir.createDirectories()
            val binary = resolveCoreBinary()
                ?: throw IOException("husi-core binary not found (looked in: ${describeHusiCoreSearchLocations()})")

            // The host owns the socket file: it refuses to start on one another
            // host still answers on, and clears it otherwise.
            val socketPath = coreRunDir.resolve(CORE_SOCKET_NAME)

            val command = listOf(
                binary.absolutePath(),
                "session",
                "--dir",
                coreRunDir.absolutePath(),
                "--socket",
                socketPath.absolutePath(),
            )
            Logs.i("starting core host: ${command.joinToString(" ")}")

            ProcessBuilder(command)
                .directory(coreRunDir.toJavaFile())
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
        }

        sessionProcess = process
        sessionStdin = process.outputStream

        scope.launch {
            val exit = runInterruptible(ioDispatcher) { process.waitFor() }
            Logs.w("husi-core session exited with code $exit")
            access.withLock {
                if (sessionProcess === process) {
                    sessionProcess = null
                    sessionStdin = null
                    markHostLost()
                    if (DataStore.serviceState.canStop) {
                        stopLocked(
                            "${repository.getString(Res.string.service_failed)}: core host exited ($exit)",
                        )
                    }
                }
            }
        }
    }

    internal suspend fun waitForHostReady() {
        var lastFailure: Exception? = null
        val ready = withTimeoutOrNull(HOST_READY_TIMEOUT) {
            var retryDelay = 50.milliseconds
            var serving = false
            while (!serving) {
                if (sessionProcess?.isAlive != true) {
                    throw IOException("husi-core session exited before becoming ready", lastFailure)
                }
                try {
                    coreClient.probe()
                    serving = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastFailure = e
                }
                if (!serving) {
                    delay(retryDelay)
                    retryDelay = (retryDelay * 2).coerceAtMost(500.milliseconds)
                }
            }
        }
        if (ready != null) return
        val detail = lastFailure?.let { ": ${it.readableMessage}" }.orEmpty()
        throw IOException("timed out waiting for husi-core session on $socketBasePath$detail", lastFailure)
    }

    private suspend fun probeHost(): Boolean {
        return try {
            coreClient.probe()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun closeSessionLocked(
        teardown: SessionTeardown = SessionTeardown.Graceful,
    ) {
        markHostLost()
        val _ = runCatching {
            GlobalContext.getOrNull()?.get<CoreClient>()?.close()
        }

        val stdin = sessionStdin
        sessionStdin = null
        if (stdin != null) {
            withContext(ioDispatcher) {
                runCatching { stdin.close() }
            }
        }

        val process = sessionProcess
        sessionProcess = null
        if (process == null || !process.isAlive) return

        if (teardown == SessionTeardown.Immediate) {
            process.destroyForcibly()
            return
        }

        val exited = teardown == SessionTeardown.Graceful && runInterruptible(ioDispatcher) {
            process.waitFor(2, TimeUnit.SECONDS)
        }
        if (!exited) {
            process.destroy()
            val forceExited = runInterruptible(ioDispatcher) {
                process.waitFor(1, TimeUnit.SECONDS)
            }
            if (!forceExited) {
                process.destroyForcibly()
            }
        }
    }

    private fun abandonSessionProcess() {
        val process = sessionProcess ?: return
        sessionProcess = null
        sessionStdin = null
        process.destroyForcibly()
    }

    private suspend fun syncSystemProxyLocked() {
        val shouldApply = DataStore.systemProxy.get() &&
            DataStore.serviceState == ServiceState.Connected &&
            foreignOwner == null &&
            !DataStore.hasInboundAuth()
        if (shouldApply) {
            if (systemProxyApplied) return
            val port = DataStore.mixedPort.get()
            try {
                withContext(ioDispatcher) {
                    systemProxyBackend.enable(LOCALHOST4, port)
                }
                systemProxyApplied = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.w("failed to set system proxy", e)
                systemProxyApplied = false
                BackendState.emitAlert(ServiceAlert.Common(e.readableMessage))
            }
        } else {
            clearOsSystemProxyLocked()
        }
    }

    private suspend fun clearOsSystemProxyLocked() {
        if (!systemProxyApplied && !systemProxyBackend.needsCleanup) return
        try {
            withContext(ioDispatcher) {
                systemProxyBackend.disable()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logs.w("failed to clear system proxy", e)
        }
        systemProxyApplied = false
    }

    private fun changeState(state: ServiceState, profileName: String? = null) {
        DataStore.serviceState = state
        BackendState.updateState(state, profileName)
    }

    /** Test-only: how often a stuck session host had to be restarted. */
    internal var sessionRestarts = 0
        private set

    /** Test-only: how often a stuck daemon host had to be detached. */
    internal var daemonDetaches = 0
        private set

    internal suspend fun startLockedForTest() {
        access.withLock { startLocked() }
    }

    internal suspend fun reloadLockedForTest() {
        access.withLock { reloadLocked() }
    }

    /** Test-only: pretend the shared client is attached to a live host. */
    internal fun attachHostForTest(daemon: Boolean) {
        connectedToDaemon = daemon
        markHostReady()
        if (daemon) {
            startDaemonLease()
        }
        publishHostState()
    }

    /** Test-only: pretend a session child is already running. */
    internal fun attachSessionProcessForTest(process: Process) {
        sessionProcess = process
    }

    companion object {

        const val API_VERSION = 5

        private val HOST_READY_TIMEOUT = 15.seconds

        /**
         * How long a stop may take before the session host is considered
         * stuck. Matches the core's own close watchdog (`C.FatalStopTimeout`)
         * and stays below the StopService RPC deadline.
         */
        private val STOP_SERVICE_TIMEOUT = 10.seconds

        private val SHUTDOWN_TIMEOUT = 3.seconds

        /**
         * Parent directory of the Unix daemon UDS
         * (`/var/run` aliases `/run` on Linux, including inside Flatpak).
         * [WireCoreClient] dials `basePath/api.sock`.
         */
        private const val DAEMON_SOCKET_DIR_UNIX = "/var/run/husi"
        private const val DAEMON_SOCKET_DIR_LINUX = "/run/husi"

        /**
         * Windows protected named pipe
         * (`libcore/coresvc.DaemonPipePath` /
         * `libcore/daemonhost.DefaultDaemonPipePath`).
         * Passed to [WireCoreClient] as `basePath`; `localCoreTransport` detects
         * the pipe prefix and dials it as-is (no `api.sock` join).
         */
        private const val DAEMON_PIPE_PATH_WINDOWS =
            """\\.\pipe\ProtectedPrefix\Administrators\husi"""

        /**
         * Base path for [WireCoreClient].
         * Unix: directory containing `api.sock`.
         * Windows: the full pipe path (see `localCoreTransport`).
         */
        internal fun daemonSocketBasePath(): String {
            return when (PlatformInfo.platform) {
                Platform.Linux -> DAEMON_SOCKET_DIR_LINUX
                Platform.MacOs -> DAEMON_SOCKET_DIR_UNIX
                Platform.Windows -> DAEMON_PIPE_PATH_WINDOWS
                Platform.Android, Platform.Web -> error("impossible")
            }
        }

        /**
         * Cheap existence check before dialing. Unix UDS is a filesystem path;
         * Windows named pipes are not, so we always attempt dial there.
         */
        internal fun daemonSocketPresent(basePath: String): Boolean {
            return PlatformInfo.isWindows || PlatformFile(basePath).resolve("api.sock").exists()
        }
    }
}

internal fun rootCertificateStore(certProvider: Int): RootCertificateStore = when (certProvider) {
    CertProvider.MOZILLA -> RootCertificateStore.ROOT_CERTIFICATE_STORE_MOZILLA
    CertProvider.SYSTEM_AND_USER -> RootCertificateStore.ROOT_CERTIFICATE_STORE_SYSTEM_AND_USER
    CertProvider.CHROME -> RootCertificateStore.ROOT_CERTIFICATE_STORE_CHROME
    else -> RootCertificateStore.ROOT_CERTIFICATE_STORE_SYSTEM
}

/**
 * Locates the `husi-core` binary for the current host:
 * 1. Next to the packaged launcher / application
 * 2. `libcore/build/<os>_<arch>/husi-core` relative to the working directory (dev)
 * 3. `PATH`
 */
internal fun resolveHusiCoreBinary(): PlatformFile? {
    val binaryName = husiCoreBinaryName()

    resolvePackagedCoreSibling(binaryName)
        ?.takeIf { it.canExecuteOrWindows() }
        ?.let { return it }

    devHusiCoreCandidates(binaryName).firstOrNull {
        it.isRegularFile() && it.canExecuteOrWindows()
    }?.let {
        return it.toAbsoluteFile()
    }

    return resolveOnPath(binaryName)
}

internal fun husiCoreBinaryName(): String {
    return if (PlatformInfo.isWindows) "husi-core.exe" else "husi-core"
}

private fun devHusiCoreCandidates(binaryName: String): List<PlatformFile> {
    val relativePath = "libcore/build/${hostCoreBuildDirName()}/$binaryName"
    // Anchored on the JVM launch directory, so a `gradlew run` from the repository finds
    // the binary `make core_desktop` built.
    val launchDir = PlatformFile(System.getProperty("user.dir").orEmpty()).toAbsoluteFile()
    return listOfNotNull(
        launchDir.resolve(relativePath),
        launchDir.parent()?.resolve(relativePath),
    )
}

/**
 * Absolute locations probed by [resolveHusiCoreBinary], for error messages.
 */
internal fun describeHusiCoreSearchLocations(): String {
    val locations = buildList {
        add("packaged sibling of the launcher/app")
        devHusiCoreCandidates(husiCoreBinaryName()).forEach {
            add("${it.absolutePath()} [isFile=${it.isRegularFile()} canExecute=${it.canExecute()}]")
        }
        add("PATH")
    }
    return locations.joinToString(", ")
}

/**
 * Packaged-install sibling of the launcher / app tree (not the dev build dir).
 */
private fun resolvePackagedCoreSibling(fileName: String): PlatformFile? {
    val launcher = resolvePackagedLauncherExecutable()
    if (launcher != null) {
        val sibling = launcher.parent()?.resolve(fileName)
        if (sibling != null && sibling.isRegularFile()) {
            return sibling.toAbsoluteFile()
        }
    }

    val codeSource = CoreHostController::class.java.protectionDomain?.codeSource?.location
        ?: return null
    val runtimePath = runCatching {
        PlatformFile(Path.of(codeSource.toURI()).toString())
    }.getOrElse {
        PlatformFile(codeSource.path)
    }
    val appDir = runtimePath.parent()
        ?.takeIf { runtimePath.isRegularFile() && it.name == "app" }
        ?: return null
    val appRoot = appDir.parent() ?: return null

    val searchDirs = when (PlatformInfo.platform) {
        Platform.Linux -> listOf(appRoot.resolve("bin"), appRoot)
        Platform.MacOs -> listOf(appRoot.resolve("MacOS"), appRoot)
        Platform.Windows -> listOf(appRoot)
        Platform.Android, Platform.Web -> emptyList()
    }
    for (dir in searchDirs) {
        val candidate = dir.resolve(fileName)
        if (candidate.isRegularFile()) {
            return candidate.toAbsoluteFile()
        }
    }
    return null
}

private fun hostCoreBuildDirName(): String {
    val os = when (PlatformInfo.platform) {
        Platform.Linux -> "linux"
        Platform.MacOs -> "darwin"
        Platform.Windows -> "windows"
        Platform.Android, Platform.Web -> "linux"
    }
    val arch = when (val raw = System.getProperty("os.arch").orEmpty().lowercase()) {
        "amd64", "x86_64" -> "amd64"
        "aarch64", "arm64" -> "arm64"
        else -> raw
    }
    return "${os}_$arch"
}

internal fun resolveOnPath(binaryName: String): PlatformFile? {
    val path = System.getenv("PATH") ?: return null
    val separator = File.pathSeparator.single()
    for (entry in path.split(separator)) {
        if (entry.isBlank()) continue
        val candidate = PlatformFile(entry).resolve(binaryName)
        if (candidate.isRegularFile() && candidate.canExecuteOrWindows()) {
            return candidate.toAbsoluteFile()
        }
    }
    return null
}

private fun PlatformFile.canExecuteOrWindows(): Boolean {
    return PlatformInfo.isWindows || canExecute()
}
