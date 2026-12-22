package fr.husi.ui

import fr.husi.database.DataStore
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.database.preference.reset
import fr.husi.fmt.singbox.OutboundRefParameters
import fr.husi.test.HusiKoinMainDispatcherTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class RouteSettingsViewModelTest : HusiKoinMainDispatcherTest() {

    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
        SagerDatabase.rulesDao.reset()
    }

    @Test
    fun `loadRule parses saved outboundParameters into uiState`() = runTest(dispatcher.scheduler) {
        val ruleId = SagerDatabase.rulesDao.createRule(
            RuleEntity(
                name = "wg-route",
                outbound = 42L,
                outboundParameters = OutboundRefParameters(peer = "jp").toJsonString(),
            ),
        )

        val viewModel = RouteSettingsViewModel(routeId = ruleId, state = null)

        assertEquals(42L, viewModel.uiState.value.outbound)
        assertEquals(OutboundRefParameters(peer = "jp"), viewModel.uiState.value.outboundParameters)
    }

    @Test
    fun `setOutbound resets outboundParameters when target changes and preserves when unchanged`() =
        runTest(dispatcher.scheduler) {
            val viewModel = RouteSettingsViewModel(
                routeId = -1L,
                state = RouteSettingsUiState(
                    outbound = 10L,
                    outboundParameters = OutboundRefParameters(exitNode = "us-exit"),
                ),
            )

            viewModel.setOutbound(10L)
            advanceUntilIdle()
            assertEquals(
                OutboundRefParameters(exitNode = "us-exit"),
                viewModel.uiState.value.outboundParameters,
            )

            viewModel.setOutbound(20L)
            advanceUntilIdle()
            assertEquals(20L, viewModel.uiState.value.outbound)
            assertEquals(OutboundRefParameters.EMPTY, viewModel.uiState.value.outboundParameters)

            viewModel.setOutboundParameters(OutboundRefParameters(peer = "sg"))
            advanceUntilIdle()
            assertEquals(
                OutboundRefParameters(peer = "sg"),
                viewModel.uiState.value.outboundParameters,
            )

            viewModel.setOutbound(RuleEntity.OUTBOUND_DIRECT)
            advanceUntilIdle()
            assertEquals(RuleEntity.OUTBOUND_DIRECT, viewModel.uiState.value.outbound)
            assertEquals(OutboundRefParameters.EMPTY, viewModel.uiState.value.outboundParameters)
        }

    @Test
    fun `save persists outboundParameters JSON for new and existing rules`() =
        runTest(dispatcher.scheduler) {
            val createViewModel = RouteSettingsViewModel(
                routeId = -1L,
                state = RouteSettingsUiState(
                    name = "ts-rule",
                    domains = "example.org",
                    outbound = 7L,
                    outboundParameters = OutboundRefParameters(exitNode = "us-exit"),
                ),
            )
            createViewModel.save()
            awaitCondition("New rule was not persisted") {
                SagerDatabase.rulesDao.allRules().first().any { it.name == "ts-rule" }
            }

            val created = SagerDatabase.rulesDao.allRules().first().single { it.name == "ts-rule" }
            assertEquals(7L, created.outbound)
            assertEquals("""{"exit_node":"us-exit"}""", created.outboundParameters)

            val editViewModel = RouteSettingsViewModel(routeId = created.id, state = null)
            editViewModel.setOutboundParameters(OutboundRefParameters.EMPTY)
            advanceUntilIdle()
            editViewModel.save()
            awaitCondition("Updated rule was not persisted") {
                SagerDatabase.rulesDao.getById(created.id)?.outboundParameters == ""
            }

            assertEquals("", SagerDatabase.rulesDao.getById(created.id)?.outboundParameters)
        }

    private suspend fun TestScope.awaitCondition(
        failureMessage: String,
        predicate: suspend () -> Boolean,
    ) {
        repeat(100) {
            advanceUntilIdle()
            if (predicate()) return
            withContext(Dispatchers.IO) { delay(5.milliseconds) }
        }
        fail(failureMessage)
    }
}
