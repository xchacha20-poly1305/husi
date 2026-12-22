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

    @Test
    fun `completes object-form wireguard peer reference end to end for CONFIG schema`() = runTest(dispatcher.scheduler) {
        val emptyValueText = """{"endpoints": [{"type": "wireguard", "tag": "wg", "peers": [{"tag": "jp"}]}], "route": {"final": }}"""
        val emptyValueCursor = emptyValueText.indexOf("}}")
        val viewModel = ConfigEditViewModel(
            initialText = emptyValueText,
            schema = ConfigSchema.CONFIG,
            coreClient = SchemaCoreClient(),
            completionDispatcher = dispatcher,
        )

        viewModel.onEditorChange(emptyValueText, TextRange(emptyValueCursor))
        advanceUntilIdle()
        assertEquals(listOf("wg", "\"\"", "{}"), viewModel.uiState.value.schemaCompletions.map { it.label })

        val keyText = """{"endpoints": [{"type": "wireguard", "tag": "wg", "peers": [{"tag": "jp"}]}], "route": {"final": {"tag": "wg", ""}}}"""
        val keyCursor = keyText.indexOf("\"\"}") + 1
        viewModel.onEditorChange(keyText, TextRange(keyCursor))
        advanceUntilIdle()
        assertEquals(listOf("peer"), viewModel.uiState.value.schemaCompletions.map { it.label })

        val peerValueText = """{"endpoints": [{"type": "wireguard", "tag": "wg", "peers": [{"tag": "jp"}]}], "route": {"final": {"tag": "wg", "peer": ""}}}"""
        val peerValueCursor = peerValueText.indexOf("\"peer\": \"\"") + "\"peer\": \"".length
        viewModel.onEditorChange(peerValueText, TextRange(peerValueCursor))
        advanceUntilIdle()
        assertEquals(listOf("jp"), viewModel.uiState.value.schemaCompletions.map { it.label })
    }

    private companion object {
        val SCHEMA_JSON = $$"""
            {
              "$defs": {
                "OutboundReference": {
                  "anyOf": [
                    {"type": "string", "x-tag-reference": "outbound"},
                    {
                      "type": "object",
                      "properties": {
                        "tag": {"type": "string", "x-tag-reference": "outbound"}
                      },
                      "required": ["tag"]
                    }
                  ]
                }
              },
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
                "endpoints": {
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
                    "final": {"$ref": "#/$defs/OutboundReference"}
                  }
                }
              }
            }
        """.trimIndent()
    }
}
