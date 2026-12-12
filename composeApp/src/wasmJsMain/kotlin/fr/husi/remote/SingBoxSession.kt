package fr.husi.remote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.fastCoerceAtLeast
import fr.husi.core.formatConnectionTime
import fr.husi.database.RemoteBackend
import fr.husi.ktx.Logs
import fr.husi.ktx.blankAsNull
import fr.husi.proto.daemon.ClashMode
import fr.husi.proto.daemon.ClashModeStatus
import fr.husi.proto.daemon.CloseConnectionRequest
import fr.husi.proto.daemon.Connection
import fr.husi.proto.daemon.Group
import fr.husi.proto.daemon.IKEv2StatusUpdate
import fr.husi.proto.daemon.OpenConnectStatusUpdate
import fr.husi.proto.daemon.OpenVPNStatusUpdate
import fr.husi.proto.daemon.SelectOutboundRequest
import fr.husi.proto.daemon.ServiceStatus
import fr.husi.proto.daemon.SubscribeConnectionsRequest
import fr.husi.proto.daemon.SubscribeStatusRequest
import fr.husi.proto.daemon.TailscaleStatusUpdate
import fr.husi.proto.daemon.URLTestRequest
import fr.husi.proto.daemon.Version
import fr.husi.ui.dashboard.ConnectionDetailState
import fr.husi.ui.dashboard.DashboardState
import fr.husi.ui.dashboard.ProxyItem
import fr.husi.ui.dashboard.ProxySet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class SingBoxSession(
    val client: RemoteClient,
    private val onTailscaleUpdate: (SingBoxSession, TailscaleStatusUpdate) -> Unit = { _, _ -> },
    private val onOpenConnectUpdate: (SingBoxSession, OpenConnectStatusUpdate) -> Unit = { _, _ -> },
    private val onOpenVPNUpdate: (SingBoxSession, OpenVPNStatusUpdate) -> Unit = { _, _ -> },
    private val onIKEv2Update: (SingBoxSession, IKEv2StatusUpdate) -> Unit = { _, _ -> },
) : RemoteSession() {
    override val backend = RemoteBackend.SING_BOX
    var coreVersion by mutableStateOf<Version?>(null)
        private set

    var startedAt by mutableStateOf<Long?>(null)
        private set

    var traffic by mutableStateOf(RemoteTraffic())
    val history = mutableStateListOf<Float>()
    val groups = mutableStateListOf<Group>()
    val connections = mutableStateMapOf<String, Connection>()
    var tailscale by mutableStateOf(TailscaleStatusUpdate())
    var openConnect by mutableStateOf(OpenConnectStatusUpdate())
    var openVPN by mutableStateOf(OpenVPNStatusUpdate())
    var ikev2 by mutableStateOf(IKEv2StatusUpdate())
    var clashMode by mutableStateOf(ClashModeStatus())
    var serviceStatus by mutableStateOf("")
    private var connectionsSubscribed = false

    private companion object {
        val INITIAL_RETRY_DELAY = 1.seconds
        val MAX_RETRY_DELAY = 30.seconds
        val HEARTBEAT_INTERVAL = 5.seconds
    }

    override suspend fun connect(url: String, secret: String) {
        coreVersion = client.connect(url, secret)
        version = coreVersion?.version.orEmpty()
    }

    private fun publishDashboard() {
        dashboard = dashboardState()
    }

    override suspend fun select(group: String, name: String) {
        client.service.SelectOutbound().execute(SelectOutboundRequest(group, name))
    }

    override suspend fun testDelay(name: String): Int? {
        client.service.URLTest().execute(URLTestRequest(name))
        return null
    }

    override suspend fun closeConnection(id: String) {
        client.service.CloseConnection().execute(CloseConnectionRequest(id))
    }

    override suspend fun closeConnections() {
        client.service.CloseAllConnections().execute()
    }

    override suspend fun setMode(mode: String) {
        client.service.SetClashMode().execute(ClashMode(mode))
    }

    override suspend fun clearLogs() {
        client.service.ClearLogs().execute()
        logs.clear()
    }

    override fun close() {
        client.close()
    }

    override suspend fun observe(
        intervals: Flow<Int>,
        subscriptions: Flow<Set<RemoteSubscription>>,
    ) =
        supervisorScope {
            val service = client.service
            try {
                observeWhile(subscriptions.map { RemoteSubscription.PROXY_SET in it }) {
                    subscribe(this, "SubscribeGroups", { service.SubscribeGroups().responses() }) {
                        groups.clear()
                        groups.addAll(it.group)
                        publishDashboard()
                    }
                }
                observeWhile(subscriptions.map { RemoteSubscription.STATS in it }) {
                    launch {
                        intervals.collectLatest { interval ->
                            if (interval <= 0) return@collectLatest
                            val nanoseconds = interval.milliseconds.inWholeNanoseconds
                            coroutineScope {
                                subscribe(
                                    this,
                                    "SubscribeStatus",
                                    { service.SubscribeStatus().responses(SubscribeStatusRequest(nanoseconds)) },
                                ) {
                                    traffic = RemoteTraffic.fromStatus(it)
                                    history.add((traffic.upload + traffic.download).toFloat())
                                    if (history.size > 60) {
                                        history.removeAt(0)
                                    }
                                    publishDashboard()
                                }
                            }
                        }
                    }
                    subscribe(
                        this,
                        "SubscribeClashMode",
                        { service.SubscribeClashMode().responses() },
                    ) {
                        clashMode = clashMode.copy(currentMode = it.mode)
                        publishDashboard()
                    }
                    launch {
                        runCatching { service.GetClashModeStatus().execute() }
                            .onSuccess {
                                clashMode = it
                                publishDashboard()
                            }
                            .onFailure {
                                if (it is CancellationException) throw it
                                Logs.w("GetClashModeStatus failed", it)
                            }
                    }
                }
                observeWhile(subscriptions.map { RemoteSubscription.CONNECTIONS in it }) {
                    connectionsSubscribed = true
                    try {
                        intervals.collectLatest { interval ->
                            if (interval <= 0) return@collectLatest
                            val nanoseconds = interval.milliseconds.inWholeNanoseconds
                            coroutineScope {
                                subscribe(
                                    this,
                                    "SubscribeConnections",
                                    {
                                        service.SubscribeConnections().responses(
                                            SubscribeConnectionsRequest(nanoseconds),
                                        )
                                    },
                                ) { event ->
                                    applyConnectionEvents(connections, event, keepClosed = true)
                                    val closed = connections.entries.filter { it.value.closedAt > 0 }
                                    for (entry in closed.take((closed.size - 1000).fastCoerceAtLeast(0))) {
                                        connections.remove(entry.key)
                                    }
                                    publishDashboard()
                                }
                            }
                        }
                    } finally {
                        connectionsSubscribed = false
                        connections.clear()
                        publishDashboard()
                    }
                }
                observeWhile(subscriptions.map { RemoteSubscription.LOGS in it }) {
                    subscribe(this, "SubscribeLog", { service.SubscribeLog().responses() }) { update ->
                        if (update.reset) {
                            logs.clear()
                        }
                        logs.addAll(
                            update.messages.map { RemoteLogEntry(it.level.toString(), it.message) },
                        )
                        while (logs.size > 2000) {
                            logs.removeAt(0)
                        }
                    }
                }
                subscribe(
                    this,
                    "SubscribeTailscaleStatus",
                    { service.SubscribeTailscaleStatus().responses() },
                ) {
                    tailscale = it
                    onTailscaleUpdate(this@SingBoxSession, it)
                }
                subscribe(
                    this,
                    "SubscribeOpenConnectStatus",
                    { service.SubscribeOpenConnectStatus().responses() },
                ) {
                    openConnect = it
                    onOpenConnectUpdate(this@SingBoxSession, it)
                }
                subscribe(
                    this,
                    "SubscribeOpenVPNStatus",
                    { service.SubscribeOpenVPNStatus().responses() },
                ) {
                    openVPN = it
                    onOpenVPNUpdate(this@SingBoxSession, it)
                }
                subscribe(
                    this,
                    "SubscribeIKEv2Status",
                    { service.SubscribeIKEv2Status().responses() },
                ) {
                    ikev2 = it
                    onIKEv2Update(this@SingBoxSession, it)
                }
                subscribe(
                    this,
                    "SubscribeServiceStatus",
                    { service.SubscribeServiceStatus().responses() },
                ) {
                    val status = it.status
                    if (status !is ServiceStatus.Type.Unrecognized) {
                        serviceStatus = status.toString()
                    }
                }
                while (isActive) {
                    val remoteStartedAt = try {
                        service.GetStartedAt().execute().startedAt.takeIf { it > 0L }
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        Logs.d("GetStartedAt unavailable", failure)
                        null
                    }
                    ensureActive()
                    startedAt = remoteStartedAt
                    delay(HEARTBEAT_INTERVAL)
                    service.GetVersion().execute()
                }
            } finally {
                coroutineContext.cancelChildren()
            }
        }

    private fun <T> subscribe(
        child: CoroutineScope,
        method: String,
        updates: () -> Flow<T>,
        receive: (T) -> Unit,
    ) {
        child.launch {
            var retryDelay = INITIAL_RETRY_DELAY
            while (isActive) {
                try {
                    updates().collect {
                        retryDelay = INITIAL_RETRY_DELAY
                        this@launch.ensureActive()
                        receive(it)
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    ensureActive()
                    // Retry tools independently so older daemons remain usable.
                    Logs.w("RPC subscription $method failed; retrying in $retryDelay", failure)
                }
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(MAX_RETRY_DELAY)
            }
        }
    }

    private fun dashboardState() = DashboardState(
        isRemote = true,
        txTotal = traffic.uploadTotal,
        rxTotal = traffic.downloadTotal,
        memory = traffic.memory,
        goroutines = traffic.goroutines,
        txRateProxy = traffic.upload,
        rxRateProxy = traffic.download,
        proxySpeedHistory = history.toList(),
        selectedClashMode = clashMode.currentMode,
        clashModes = clashMode.modeList,
        connections = connections.values.map { it.toConnectionState() },
        activeConnectionCount = if (connectionsSubscribed) {
            connections.values.count { it.closedAt <= 0 }
        } else {
            traffic.connectionsIn
        },
        proxySets = groups.map { group ->
            ProxySet(
                tag = group.tag,
                displayType = group.type,
                selectable = group.selectable,
                selected = group.selected,
                items = group.items.map {
                    ProxyItem(
                        it.tag,
                        it.type,
                        it.urlTestDelay,
                    )
                },
            )
        },
    )
}

private fun Connection.toConnectionState() = ConnectionDetailState(
    uuid = id,
    inbound = inbound,
    network = network,
    uploadTotal = uplinkTotal,
    downloadTotal = downlinkTotal,
    uploadSpeed = uplink,
    downloadSpeed = downlink,
    startedAt = formatConnectionTime(createdAt),
    closedAt = formatConnectionTime(closedAt),
    src = source,
    dst = destination,
    host = domain,
    matchedRule = rule,
    outbound = outbound,
    chain = chainList.joinToString(" => "),
    protocol = protocol.blankAsNull(),
    processes = processInfo?.let { process ->
        process.packageNames.ifEmpty {
            listOfNotNull(process.processPath.blankAsNull())
        }
    }.orEmpty(),
    uid = processInfo?.userId ?: 0,
)
