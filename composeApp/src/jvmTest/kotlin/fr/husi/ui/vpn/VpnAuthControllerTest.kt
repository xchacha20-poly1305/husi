package fr.husi.ui.vpn

import fr.husi.core.remote.CoreTarget
import fr.husi.proto.daemon.VPNAuthChallenge
import fr.husi.proto.daemon.VPNAuthForm
import fr.husi.proto.daemon.VPNAuthFormField
import fr.husi.proto.daemon.VPNEndpointStatus
import fr.husi.proto.daemon.VPNStatusUpdate
import fr.husi.test.FakeCoreClient
import fr.husi.test.MainDispatcherTest
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.VPN_ENDPOINT_TYPE_OPENVPN
import fr.husi.vpn.VPN_FIELD_KIND_PASSWORD
import fr.husi.vpn.VPN_FIELD_KIND_TEXT
import fr.husi.vpn.vpnAuthChallengeKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class VpnAuthControllerTest : MainDispatcherTest() {

    private val coreClient = FakeCoreClient()
    private val targets = MutableStateFlow<CoreTarget?>(null)

    @Test
    fun `pending dialog follows auth-pending challenge`() = runTest(dispatcher.scheduler) {
        val controller = newController()
        targets.value = CoreTarget(coreClient)
        advanceUntilIdle()

        coreClient.vpnStatusFlow.emit(statusUpdate(state = VPN_ENDPOINT_STATE_AUTH_PENDING))
        advanceUntilIdle()

        val pending = assertNotNull(controller.pendingDialogAuth.value)
        assertEquals("home", pending.endpointTag)
        assertEquals("OpenVPN", pending.protocolName)
        assertEquals("c1", pending.challenge.id)
        assertEquals(1, controller.endpoints.value.size)
        assertEquals(setOf(vpnAuthChallengeKey("home", "c1")), controller.pendingChallengeKeys.value)
    }

    @Test
    fun `dismissDialog and undismissDialog toggle pending dialog and new challenge supersedes`() =
        runTest(dispatcher.scheduler) {
            val controller = newController()
            targets.value = CoreTarget(coreClient)
            advanceUntilIdle()
            coreClient.vpnStatusFlow.emit(statusUpdate(challengeId = "c1"))
            advanceUntilIdle()

            controller.dismissDialog("home", "c1")
            advanceUntilIdle()
            assertNull(controller.pendingDialogAuth.value)
            assertEquals(setOf(vpnAuthChallengeKey("home", "c1")), controller.pendingChallengeKeys.value)

            controller.undismissDialog("home", "c1")
            advanceUntilIdle()
            assertEquals("c1", controller.pendingDialogAuth.value?.challenge?.id)

            controller.dismissDialog("home", "c1")
            advanceUntilIdle()
            coreClient.vpnStatusFlow.emit(statusUpdate(challengeId = "c2"))
            advanceUntilIdle()
            assertEquals("c2", controller.pendingDialogAuth.value?.challenge?.id)
        }

    @Test
    fun `setActiveEndpoint suppresses dialog for that endpoint while keeping notice keys`() =
        runTest(dispatcher.scheduler) {
            val controller = newController()
            targets.value = CoreTarget(coreClient)
            advanceUntilIdle()
            coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c1"))
            advanceUntilIdle()
            assertEquals("home", controller.pendingDialogAuth.value?.endpointTag)

            controller.setActiveEndpoint("home")
            advanceUntilIdle()
            assertNull(controller.pendingDialogAuth.value)
            assertEquals(setOf(vpnAuthChallengeKey("home", "c1")), controller.pendingChallengeKeys.value)

            controller.setActiveEndpoint("other")
            advanceUntilIdle()
            assertEquals("home", controller.pendingDialogAuth.value?.endpointTag)

            controller.setActiveEndpoint("home")
            advanceUntilIdle()
            assertNull(controller.pendingDialogAuth.value)

            controller.setActiveEndpoint(null)
            advanceUntilIdle()
            assertEquals("home", controller.pendingDialogAuth.value?.endpointTag)
        }

    @Test
    fun `submitAuthChallenge sends form values`() = runTest(dispatcher.scheduler) {
        val controller = newController()
        targets.value = CoreTarget(coreClient)
        advanceUntilIdle()
        coreClient.vpnStatusFlow.emit(statusUpdate())
        advanceUntilIdle()
        val challenge = assertNotNull(controller.pendingDialogAuth.value).challenge

        val error = controller.submitAuthChallenge(
            endpointTag = "home",
            challenge = challenge,
            formValues = mapOf("username" to "alice", "password" to "secret"),
            browserResult = null,
        )
        advanceUntilIdle()

        assertNull(error)
        val submission = assertNotNull(coreClient.lastVPNSubmission)
        assertEquals("home", submission.endpointTag)
        assertEquals("c1", submission.challengeID)
        assertEquals(mapOf("username" to "alice", "password" to "secret"), submission.form?.values)
    }

    @Test
    fun `requestDeviceCode targets the challenge without submitting a response`() = runTest(dispatcher.scheduler) {
        val controller = newController()
        targets.value = CoreTarget(coreClient)
        assertNull(controller.requestDeviceCode("office", "c2"))
        assertEquals("office" to "c2", coreClient.lastVPNDeviceCodeRequest)
        assertNull(coreClient.lastVPNSubmission)
        coreClient.requestVPNDeviceCodeThrowable = IllegalStateException("expired")
        assertEquals("expired", controller.requestDeviceCode("office", "c2"))
    }

    @Test
    fun `cancelAuthChallenge reports the core error`() = runTest(dispatcher.scheduler) {
        val controller = newController()
        targets.value = CoreTarget(coreClient)
        coreClient.cancelVPNThrowable = IllegalStateException("stopped")

        val error = controller.cancelAuthChallenge("home", "c1")
        advanceUntilIdle()

        assertEquals("stopped", error)
        assertEquals("home" to "c1", coreClient.lastVPNCancel)
    }

    @Test
    fun `stopping the target clears endpoints`() = runTest(dispatcher.scheduler) {
        val controller = newController()
        targets.value = CoreTarget(coreClient)
        advanceUntilIdle()
        coreClient.vpnStatusFlow.emit(statusUpdate(state = VPN_ENDPOINT_STATE_CONNECTED, challengeId = null))
        advanceUntilIdle()
        assertEquals(1, controller.endpoints.value.size)

        targets.value = null
        advanceUntilIdle()
        assertEquals(emptyList(), controller.endpoints.value)
        assertNull(controller.pendingDialogAuth.value)
    }

    @Test
    fun `switching to a remote core follows its status and sends actions there`() =
        runTest(dispatcher.scheduler) {
            val controller = newController()
            targets.value = CoreTarget(coreClient)
            advanceUntilIdle()
            coreClient.vpnStatusFlow.emit(statusUpdate(challengeId = "local"))
            advanceUntilIdle()

            val remoteClient = FakeCoreClient()
            targets.value = CoreTarget(remoteClient, remoteServerId = 1L)
            advanceUntilIdle()
            assertEquals(emptyList(), controller.endpoints.value)

            remoteClient.vpnStatusFlow.emit(statusUpdate(challengeId = "remote"))
            advanceUntilIdle()
            assertEquals("remote", controller.pendingDialogAuth.value?.challenge?.id)

            controller.cancelAuthChallenge("home", "remote")
            advanceUntilIdle()
            assertEquals("home" to "remote", remoteClient.lastVPNCancel)
            assertNull(coreClient.lastVPNCancel)
        }

    @Test
    fun `an action without a running core reports an error`() = runTest(dispatcher.scheduler) {
        val controller = newController()

        val error = controller.cancelAuthChallenge("home", "c1")
        advanceUntilIdle()

        assertEquals("core is not running", error)
        assertNull(coreClient.lastVPNCancel)
    }

    private fun newController() = VpnAuthController(
        targets = targets,
        dispatcher = dispatcher,
    )

    private fun statusUpdate(
        endpointTag: String = "home",
        state: String = VPN_ENDPOINT_STATE_AUTH_PENDING,
        challengeId: String? = "c1",
    ) = VPNStatusUpdate(
        endpoints = listOf(
            VPNEndpointStatus(
                endpointTag = endpointTag,
                endpointType = VPN_ENDPOINT_TYPE_OPENVPN,
                protocolName = "OpenVPN",
                state = state,
                authChallenge = challengeId?.let {
                    VPNAuthChallenge(
                        id = challengeId,
                        form = VPNAuthForm(
                            fields = listOf(
                                VPNAuthFormField(submissionKey = "username", kind = VPN_FIELD_KIND_TEXT, value_ = "alice"),
                                VPNAuthFormField(submissionKey = "password", kind = VPN_FIELD_KIND_PASSWORD),
                            ),
                        ),
                    )
                },
            ),
        ),
    )
}
