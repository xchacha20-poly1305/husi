package fr.husi.bg

import fr.husi.proto.daemon.OpenVPNChallenge
import fr.husi.proto.daemon.OpenVPNEndpointStatus
import fr.husi.proto.daemon.OpenVPNStatusUpdate
import fr.husi.resources.Res
import fr.husi.resources.auth_required
import fr.husi.resources.openvpn_authentication
import fr.husi.test.FakeCoreClient
import fr.husi.test.HusiKoinMainDispatcherTest
import fr.husi.vpn.OPENVPN_STATE_AUTH_PENDING
import fr.husi.vpn.OPENVPN_STATE_CONNECTED
import fr.husi.vpn.firstVpnAuthPending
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
        title = Res.string.openvpn_authentication,
        logLabel = "test vpn auth watcher",
        pending = {
            subscribeOpenVPNStatus().map { update ->
                firstVpnAuthPending(
                    endpoints = update.endpoints,
                    state = { it.state },
                    challengeId = { it.challenge?.id },
                    tag = { it.endpointTag },
                )
            }
        },
        notificationSender = sender,
        isMacOs = isMacOs,
        dispatcher = dispatcher,
        resolveCoreClient = { coreClient },
    ).also { activeWatcher = it }

    private fun statusUpdate(
        endpointTag: String = "home",
        state: String = OPENVPN_STATE_AUTH_PENDING,
        challengeId: String? = "c1",
    ) = OpenVPNStatusUpdate(
        endpoints = listOf(
            OpenVPNEndpointStatus(
                endpointTag = endpointTag,
                state = state,
                challenge = challengeId?.let { OpenVPNChallenge(id = it) },
            ),
        ),
    )

    @Test
    fun `posting pending auth shows notification with expected options and dismisses when cleared`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.openVPNFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c1"))
            advanceUntilIdle()

            assertEquals(1, sender.shown.size)
            val notification = sender.shown.single()
            assertEquals(Res.string.openvpn_authentication.key, notification.title)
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

            coreClient.openVPNFlow.emit(
                statusUpdate(endpointTag = "home", state = OPENVPN_STATE_CONNECTED, challengeId = null),
            )
            advanceUntilIdle()

            assertTrue(sender.activeIds.isEmpty())
            assertEquals(listOf(notification.id), sender.dismissedIds)
        }

    @Test
    fun `switching to a new challenge dismisses previous handle before posting replacement`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.openVPNFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c1"))
            advanceUntilIdle()
            coreClient.openVPNFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c2"))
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

        coreClient.openVPNFlow.emit(statusUpdate(endpointTag = "home", challengeId = "c1"))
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

            coreClient.openVPNFlow.emit(statusUpdate(endpointTag = "office", challengeId = "c1"))
            advanceUntilIdle()

            val notification = sender.shown.single()
            assertEquals(Res.string.openvpn_authentication.key, notification.title)
            assertEquals(Res.string.auth_required.key, notification.message)
            assertEquals("office", notification.options.macSubtitle)
            assertEquals(MAC_RELEVANCE_ACTION_REQUIRED, notification.options.macRelevanceScore)
        }
}
