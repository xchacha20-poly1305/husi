package fr.husi.ui.vpn

import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdPingResponse
import kotlinx.coroutines.flow.Flow

interface NetBirdControl {
    fun status(tag: String): Flow<NetBirdEndpointStatus>
    fun ping(tag: String, publicKey: String): Flow<NetBirdPingResponse>
    suspend fun login(tag: String)
    suspend fun logout(tag: String)
    suspend fun selectExitNode(tag: String, selection: NetBirdExitNodeSelection)
    suspend fun setNetworkEnabled(tag: String, id: String, enabled: Boolean) =
        setNetworksEnabled(tag, listOf(id), enabled)
    suspend fun setNetworksEnabled(tag: String, ids: List<String>, enabled: Boolean)
}
