package fr.husi.ui.profile

import fr.husi.fmt.HttpVersion
import fr.husi.test.MainDispatcherTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class MASQUESettingsViewModelTest : MainDispatcherTest() {

    private fun newViewModel() = MASQUESettingsViewModel().also {
        it.initialize(editingId = -1L, isSubscription = false)
    }

    @Test
    fun `setEnableTLS without tls should drop HTTP 3 version fallback and warp`() = runTest(dispatcher.scheduler) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setHttpVersion(HttpVersion.HTTP_3)
        viewModel.setDisableVersionFallback(true)
        viewModel.setWarp(true)
        assertEquals(HttpVersion.HTTP_3, viewModel.uiState.value.httpVersion)
        assertTrue(viewModel.uiState.value.disableVersionFallback)
        assertTrue(viewModel.uiState.value.warp)

        viewModel.setEnableTLS(false)

        assertEquals(HttpVersion.HTTP_2, viewModel.uiState.value.httpVersion)
        assertFalse(viewModel.uiState.value.disableVersionFallback)
        assertFalse(viewModel.uiState.value.warp)
    }

    @Test
    fun `setHttpVersion without tls should not select HTTP 3`() = runTest(dispatcher.scheduler) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setEnableTLS(false)
        viewModel.setHttpVersion(HttpVersion.HTTP_3)

        assertEquals(HttpVersion.HTTP_2, viewModel.uiState.value.httpVersion)
    }

    @Test
    fun `setDisableVersionFallback without tls should keep fallback`() = runTest(dispatcher.scheduler) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setEnableTLS(false)
        viewModel.setHttpVersion(HttpVersion.HTTP_2)
        viewModel.setDisableVersionFallback(true)

        assertFalse(viewModel.uiState.value.disableVersionFallback)
    }

    @Test
    fun `setWarp without tls should keep warp disabled`() = runTest(dispatcher.scheduler) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setEnableTLS(false)
        viewModel.setWarp(true)

        assertFalse(viewModel.uiState.value.warp)
    }

    @Test
    fun `setLocalAddress should update state`() = runTest(dispatcher.scheduler) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setLocalAddress("172.16.0.2/32\n2606:4700:110::2/128")

        assertEquals("172.16.0.2/32\n2606:4700:110::2/128", viewModel.uiState.value.localAddress)
    }

    @Test
    fun `setConnectionRotationInterval should preserve value across TLS and HTTP version changes`() = runTest(dispatcher.scheduler) {
        val viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.setHttpVersion(HttpVersion.HTTP_3)
        viewModel.setConnectionRotationInterval("5m")
        assertEquals("5m", viewModel.uiState.value.connectionRotationInterval)

        viewModel.setEnableTLS(false)
        assertEquals("5m", viewModel.uiState.value.connectionRotationInterval)

        viewModel.setHttpVersion(HttpVersion.HTTP_1)
        assertEquals("5m", viewModel.uiState.value.connectionRotationInterval)
    }
}
