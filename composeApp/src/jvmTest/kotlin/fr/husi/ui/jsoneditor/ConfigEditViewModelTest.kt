package fr.husi.ui.jsoneditor

import androidx.compose.ui.text.TextRange
import fr.husi.proto.v1.SchemaKind
import fr.husi.test.FakeCoreClient
import fr.husi.test.MainDispatcherTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ConfigEditViewModelTest : MainDispatcherTest() {

    private class SchemaCoreClient : FakeCoreClient() {
        override suspend fun generateSchema(kind: SchemaKind): String = SCHEMA_JSON
    }

    @Test
    fun `enables tag reference completions for CONFIG schema`() = runTest(dispatcher.scheduler) {
        val text = """{"outbounds": [{"tag": "proxy"}], "route": {"final": ""}}"""
        val cursor = text.indexOf("\"final\": \"\"") + "\"final\": \"".length
        val viewModel = ConfigEditViewModel(
            initialText = text,
            schema = ConfigSchema.CONFIG,
            coreClient = SchemaCoreClient(),
            completionDispatcher = dispatcher,
        )

        viewModel.onEditorChange(text, TextRange(cursor))
        advanceUntilIdle()

        assertEquals(listOf("proxy"), viewModel.uiState.value.schemaCompletions.map { it.label })
    }

    @Test
    fun `disables tag reference completions for non-CONFIG schemas`() = runTest(dispatcher.scheduler) {
        val text = """{"outbounds": [{"tag": "proxy"}], "route": {"final": ""}}"""
        val cursor = text.indexOf("\"final\": \"\"") + "\"final\": \"".length
        val viewModel = ConfigEditViewModel(
            initialText = text,
            schema = ConfigSchema.OUTBOUND,
            coreClient = SchemaCoreClient(),
            completionDispatcher = dispatcher,
        )

        viewModel.onEditorChange(text, TextRange(cursor))
        advanceUntilIdle()

        assertEquals(emptyList(), viewModel.uiState.value.schemaCompletions)
    }

    private companion object {
        const val SCHEMA_JSON = """
            {
              "type": "object",
              "properties": {
                "outbounds": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "tag": {"type": "string"}
                    }
                  }
                },
                "route": {
                  "type": "object",
                  "properties": {
                    "final": {"type": "string", "x-tag-reference": "outbound"}
                  }
                }
              }
            }
        """.trimIndent()
    }
}
