package fr.husi.ui.profile

import fr.husi.test.HusiKoinMainDispatcherTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MieruSettingsViewModelTest : HusiKoinMainDispatcherTest() {

    @Test
    fun `a new profile starts at the default multiplexing level`() =
        runTest(dispatcher.scheduler) {
            val viewModel = MieruSettingsViewModel()
            viewModel.initialize(editingId = -1, isSubscription = false)
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.muxNumber)
        }
}
