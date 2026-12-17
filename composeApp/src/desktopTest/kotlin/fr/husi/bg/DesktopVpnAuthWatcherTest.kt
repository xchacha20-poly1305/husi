package fr.husi.bg

import fr.husi.proto.daemon.VPNAuthChallenge
import fr.husi.proto.daemon.VPNEndpointStatus
import fr.husi.proto.daemon.VPNStatusUpdate
import fr.husi.resources.Res
import fr.husi.resources.auth_required
import fr.husi.resources.vpn_authentication
import fr.husi.resources.vpn_authentication_protocol
import fr.husi.test.FakeCoreClient
import fr.husi.test.HusiKoinMainDispatcherTest
import fr.husi.vpn.VPN_ENDPOINT_STATE_AUTH_PENDING
import fr.husi.vpn.VPN_ENDPOINT_STATE_CONNECTED
import fr.husi.vpn.firstVpnAuthPending
import fr.husi.vpn.toEndpointStates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopVpnAuthWatcherTest : HusiKoinMainDispatcherTest() {

    private val coreClient = FakeCoreClient()
    private val sender = FakeDesktopNotificationSender()
    private var activeWatcher: DesktopVpnAuthWatcher? = null

    @AfterTest
    fun stopWatcher() {
        activeWatcher?.stop()
        activeWatcher = null
    }

    private fun newWatcher(isMacOs: Boolean = false) = DesktopVpnAuthWatcher(
        logLabel = "test vpn auth watcher",
        pending = {
            subscribeVPNStatus().map { update ->
                firstVpnAuthPending(update.toEndpointStates())
            }
        },
        notificationSender = sender,
        isMacOs = isMacOs,
        dispatcher = dispatcher,
        resolveCoreClient = { coreClient },
    ).also { activeWatcher = it }

    private fun statusUpdate(
        endpointTag: String = "home",
        protocolName: String = "OpenVPN",
        state: String = VPN_ENDPOINT_STATE_AUTH_PENDING,
        challengeId: String? = "c1",
    ) = VPNStatusUpdate(
        endpoints = listOf(
            VPNEndpointStatus(
                endpointTag = endpointTag,
                protocolName = protocolName,
                state = state,
                authChallenge = challengeId?.let { VPNAuthChallenge(id = it) },
            ),
        ),
    )

    @Test
    fun `posting pending auth shows notification with expected options and dismisses when cleared`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "home", protocolName = "OpenVPN", challengeId = "c1"))
            advanceUntilIdle()

            assertEquals(1, sender.shown.size)
            val notification = sender.shown.single()
            assertEquals("${Res.string.vpn_authentication_protocol.key}(OpenVPN)", notification.title)
            assertEquals("${Res.string.auth_required.key}: home", notification.message)
            assertEquals(
                DesktopNotificationOptions(
                    linuxCategory = LINUX_CATEGORY_NETWORK,
                    linuxNeverExpire = true,
                    macSubtitle = "home",
                    macRelevanceScore = MAC_RELEVANCE_ACTION_REQUIRED,
                    windowsLongDuration = true,
                ),
                notification.options,
            )
            assertEquals(setOf(notification.id), sender.activeIds)

            coreClient.vpnStatusFlow.emit(
                statusUpdate(endpointTag = "home", state = VPN_ENDPOINT_STATE_CONNECTED, challengeId = null),
            )
            advanceUntilIdle()

            assertTrue(sender.activeIds.isEmpty())
            assertEquals(listOf(notification.id), sender.dismissedIds)
        }

    @Test
    fun `empty protocolName falls back to generic vpn authentication title`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "home", protocolName = "", challengeId = "c1"))
            advanceUntilIdle()

            assertEquals(Res.string.vpn_authentication.key, sender.shown.single().title)
        }

    @Test
    fun `switching to a new challenge dismisses previous handle before posting replacement`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c1"))
            advanceUntilIdle()
            coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c2"))
            advanceUntilIdle()

            assertEquals(2, sender.shown.size)
            val first = sender.shown[0]
            val second = sender.shown[1]
            assertEquals(
                listOf(
                    first,
                    FakeDesktopNotificationSender.Event.Dismiss(first.id),
                    second,
                ),
                sender.events,
            )
            assertEquals(setOf(second.id), sender.activeIds)
        }

    @Test
    fun `stop dismisses active notification handle`() = runTest(dispatcher.scheduler) {
        val watcher = newWatcher(isMacOs = false)
        watcher.start()
        advanceUntilIdle()

        coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c1"))
        advanceUntilIdle()
        val firstId = sender.shown.single().id
        assertEquals(setOf(firstId), sender.activeIds)

        watcher.stop()

        assertTrue(sender.activeIds.isEmpty())
        assertEquals(listOf(firstId), sender.dismissedIds)
    }

    @Test
    fun `on macOS endpointTag is placed in macSubtitle and omitted from message`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = true)
            watcher.start()
            advanceUntilIdle()

            coreClient.vpnStatusFlow.emit(statusUpdate(endpointTag = "office", protocolName = "OpenConnect", challengeId = "c1"))
            advanceUntilIdle()

            val notification = sender.shown.single()
            assertEquals("${Res.string.vpn_authentication_protocol.key}(OpenConnect)", notification.title)
            assertEquals(Res.string.auth_required.key, notification.message)
            assertEquals("office", notification.options.macSubtitle)
            assertEquals(MAC_RELEVANCE_ACTION_REQUIRED, notification.options.macRelevanceScore)
        }
}
