package fr.husi.ui.vpn

import fr.husi.proto.daemon.NetBirdEndpointStatus
import fr.husi.proto.daemon.NetBirdExitNodeSelection
import fr.husi.proto.daemon.NetBirdLoginRequest
import fr.husi.proto.daemon.NetBirdLogoutRequest
import fr.husi.proto.daemon.NetBirdPingRequest
import fr.husi.proto.daemon.NetBirdStatusRequest
import fr.husi.proto.daemon.SetNetBirdExitNodeRequest
import fr.husi.proto.daemon.SetNetBirdNetworksRequest
import fr.husi.proto.daemon.StartedServiceClient
import fr.husi.remote.responses
import kotlinx.coroutines.flow.Flow

internal class RemoteNetBirdControl(private val service: StartedServiceClient) : NetBirdControl {

    override fun status(tag: String): Flow<NetBirdEndpointStatus> {
        return service.SubscribeNetBirdStatus().responses(NetBirdStatusRequest(endpointTag = tag))
    }

    override fun ping(tag: String, publicKey: String) =
        service.StartNetBirdPing().responses(NetBirdPingRequest(endpointTag = tag, publicKey = publicKey))

    override suspend fun login(tag: String) {
        service.NetBirdLogin().execute(NetBirdLoginRequest(endpointTag = tag))
    }

    override suspend fun logout(tag: String) {
        service.NetBirdLogout().execute(NetBirdLogoutRequest(endpointTag = tag))
    }

    override suspend fun selectExitNode(tag: String, selection: NetBirdExitNodeSelection) {
        service.SetNetBirdExitNode().execute(SetNetBirdExitNodeRequest(endpointTag = tag, selection = selection))
    }

    override suspend fun setNetworksEnabled(tag: String, ids: List<String>, enabled: Boolean) {
        service.SetNetBirdNetworks().execute(
            SetNetBirdNetworksRequest(
                endpointTag = tag,
                networkIDs = ids,
                enabled = enabled,
            ),
        )
    }
}
