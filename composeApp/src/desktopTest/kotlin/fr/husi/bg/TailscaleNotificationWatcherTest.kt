package fr.husi.bg

import fr.husi.proto.daemon.TailscaleEndpointStatus
import fr.husi.proto.daemon.TailscaleStatusUpdate
import fr.husi.resources.Res
import fr.husi.resources.taildrop_received_notification
import fr.husi.resources.tailscale
import fr.husi.resources.tailscale_state_needs_login
import fr.husi.resources.tailscale_with_tag
import fr.husi.tailscale.TAILSCALE_STATE_NEEDS_LOGIN
import fr.husi.tailscale.TAILSCALE_STATE_RUNNING
import fr.husi.test.FakeCoreClient
import fr.husi.test.HusiKoinMainDispatcherTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TailscaleNotificationWatcherTest : HusiKoinMainDispatcherTest() {

    private val coreClient = FakeCoreClient()
    private val sender = FakeDesktopNotificationSender()
    private var activeWatcher: DesktopTailscaleNotificationWatcher? = null

    @AfterTest
    fun stopWatcher() {
        activeWatcher?.stop()
        activeWatcher = null
    }

    private fun newWatcher(isMacOs: Boolean = false) = DesktopTailscaleNotificationWatcher(
        notificationSender = sender,
        isMacOs = isMacOs,
        dispatcher = dispatcher,
        resolveCoreClient = { coreClient },
    ).also {
        activeWatcher = it
    }

    private fun endpoint(
        tag: String = "ts-home",
        state: String = TAILSCALE_STATE_RUNNING,
        authUrl: String = "",
        unreadFileCount: Int = 0,
    ) = TailscaleEndpointStatus(
        endpointTag = tag,
        backendState = state,
        authURL = authUrl,
        unreadFileCount = unreadFileCount,
    )

    @Test
    fun `NeedsLogin posts with expected options and is dismissed when leaving NeedsLogin`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            assertEquals(1, sender.shown.size)
            val login = sender.shown.single()
            assertEquals("${Res.string.tailscale_with_tag.key}(ts-home)", login.title)
            assertEquals(Res.string.tailscale_state_needs_login.key, login.message)
            assertEquals(
                DesktopNotificationOptions(
                    linuxCategory = LINUX_CATEGORY_NETWORK,
                    linuxNeverExpire = false,
                    macSubtitle = "ts-home",
                    macRelevanceScore = MAC_RELEVANCE_ACTION_REQUIRED,
                    windowsLongDuration = true,
                ),
                login.options,
            )
            assertEquals(setOf(login.id), sender.activeIds)

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_RUNNING,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            assertTrue(sender.activeIds.isEmpty())
            assertEquals(listOf(login.id), sender.dismissedIds)
        }

    @Test
    fun `NeedsLogin is dismissed when endpoint disappears from status update`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                        ),
                    ),
                ),
            )
            advanceUntilIdle()
            val loginId = sender.shown.single().id

            coreClient.tailscaleStatusFlow.emit(TailscaleStatusUpdate(endpoints = emptyList()))
            advanceUntilIdle()

            assertTrue(sender.activeIds.isEmpty())
            assertEquals(listOf(loginId), sender.dismissedIds)
        }

    @Test
    fun `repeated FilesReceived dismisses previous FilesReceived without touching NeedsLogin`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 0,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 2,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 5,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            assertEquals(3, sender.shown.size)
            val login = sender.shown[0]
            val firstFiles = sender.shown[1]
            val secondFiles = sender.shown[2]

            assertEquals(
                "${Res.plurals.taildrop_received_notification.key}#2(2)",
                firstFiles.message,
            )
            assertEquals(
                DesktopNotificationOptions(
                    linuxCategory = LINUX_CATEGORY_TRANSFER_COMPLETE,
                    linuxNeverExpire = false,
                    macSubtitle = "ts-home",
                    macRelevanceScore = MAC_RELEVANCE_INFO,
                    windowsLongDuration = false,
                ),
                firstFiles.options,
            )
            assertEquals(
                listOf(
                    login,
                    firstFiles,
                    FakeDesktopNotificationSender.Event.Dismiss(firstFiles.id),
                    secondFiles,
                ),
                sender.events,
            )
            assertEquals(setOf(login.id, secondFiles.id), sender.activeIds)
        }

    @Test
    fun `stop dismisses both NeedsLogin and FilesReceived handles`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = false)
            watcher.start()
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 0,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-home",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 1,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            val loginId = sender.shown[0].id
            val filesId = sender.shown[1].id
            assertEquals(setOf(loginId, filesId), sender.activeIds)

            watcher.stop()

            assertTrue(sender.activeIds.isEmpty())
            assertEquals(setOf(loginId, filesId), sender.dismissedIds.toSet())
        }

    @Test
    fun `on macOS title is Tailscale and endpointTag is placed in macSubtitle`() =
        runTest(dispatcher.scheduler) {
            val watcher = newWatcher(isMacOs = true)
            watcher.start()
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-office",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 0,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            coreClient.tailscaleStatusFlow.emit(
                TailscaleStatusUpdate(
                    endpoints = listOf(
                        endpoint(
                            tag = "ts-office",
                            state = TAILSCALE_STATE_NEEDS_LOGIN,
                            authUrl = "https://login.example/a",
                            unreadFileCount = 1,
                        ),
                    ),
                ),
            )
            advanceUntilIdle()

            assertEquals(2, sender.shown.size)
            for (notification in sender.shown) {
                assertEquals(Res.string.tailscale.key, notification.title)
                assertEquals("ts-office", notification.options.macSubtitle)
            }
        }
}
