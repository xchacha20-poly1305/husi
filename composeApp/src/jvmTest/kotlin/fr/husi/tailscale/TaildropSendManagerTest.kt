package fr.husi.tailscale

import fr.husi.core.TAILDROP_CHUNK_SIZE
import fr.husi.core.remote.CoreTarget
import fr.husi.proto.daemon.TaildropSendClientMessage
import fr.husi.proto.daemon.TaildropSendProgress
import fr.husi.proto.daemon.TaildropSendServerMessage
import fr.husi.test.FakeCoreClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.Source
import okio.Timeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TaildropSendManagerTest {

    @Test
    fun `send with no files does not open a session`() = runTest {
        val manager = TaildropSendManager(runningTarget(ScriptedCoreClient()), this)

        val sessionId = manager.send("ts", "peer", "Peer", emptyList())

        assertEquals(TaildropSendManager.NO_SESSION_ID, sessionId)
        assertEquals(emptyList(), manager.sessions.value)
    }

    @Test
    fun `send without a running core fails the session`() = runTest {
        val manager = TaildropSendManager(MutableStateFlow(null), this)

        manager.send("ts", "peer", "Peer", listOf(TaildropSource("a.txt", "a")))
        advanceUntilIdle()

        val session = manager.sessions.value.single()
        assertTrue(session.finished)
        assertEquals("core is not running", session.errorMessage)
    }

    @Test
    fun `send streams start, full sized chunks, and file done for each file`() = runTest {
        assertEquals(16 * 1024 - 64, TAILDROP_CHUNK_SIZE)
        val channel = ScriptedCoreClient()
        val manager = TaildropSendManager(runningTarget(channel), this)
        val payload = ByteArray(TAILDROP_CHUNK_SIZE + 3) { index -> index.toByte() }
        val maximumRead = 100

        manager.send(
            tag = "ts",
            peerStableId = "peer-stable",
            peerName = "Laptop",
            files = listOf(
                TaildropSource("big.bin", payload.size.toLong()) {
                    LimitedReadSource(payload, maximumRead)
                },
                TaildropSource("note.txt", "abcd"),
            ),
        )
        advanceUntilIdle()

        assertEquals(1, channel.sendCalls)
        val messages = channel.clientMessages()
        assertEquals(
            listOf(
                "start",
                "chunk:$TAILDROP_CHUNK_SIZE",
                "chunk:3",
                "fileDone",
                "chunk:4",
                "fileDone",
            ),
            messages.map { it.kind() },
        )
        val start = checkNotNull(messages.first().start)
        assertEquals("ts", start.endpointTag)
        assertEquals("peer-stable", start.peerStableID)
        assertEquals(
            listOf("big.bin" to payload.size.toLong(), "note.txt" to 4L),
            start.files.map { it.name to it.size },
        )
        assertContentEquals(
            payload.copyOfRange(0, TAILDROP_CHUNK_SIZE),
            checkNotNull(messages[1].chunk).data_.toByteArray(),
        )
        assertContentEquals(
            payload.copyOfRange(TAILDROP_CHUNK_SIZE, payload.size),
            checkNotNull(messages[2].chunk).data_.toByteArray(),
        )
        assertContentEquals(
            "abcd".encodeToByteArray(),
            checkNotNull(messages[4].chunk).data_.toByteArray(),
        )

        channel.finish()
        advanceUntilIdle()
        val session = manager.sessions.value.single()
        assertTrue(session.finished)
        assertNull(session.errorMessage)
        assertEquals("Laptop", session.peerName)
    }

    @Test
    fun `progress maps sent bytes and completion and ignores received bytes`() = runTest {
        val channel = ScriptedCoreClient()
        val manager = TaildropSendManager(runningTarget(channel), this)
        manager.send(
            tag = "ts",
            peerStableId = "peer-stable",
            peerName = "Laptop",
            files = listOf(
                TaildropSource("hello.txt", TAILDROP_UNKNOWN_SIZE) {
                    Buffer().write("hello".encodeToByteArray())
                },
            ),
        )
        advanceUntilIdle()

        val start = channel.clientMessages().first()
        assertTrue(start.start != null)
        assertEquals(TAILDROP_UNKNOWN_SIZE, checkNotNull(start.start).files.single().size)
        assertEquals(TAILDROP_UNKNOWN_SIZE, file(manager).size)
        assertEquals(0, file(manager).sentBytes)

        channel.respond(TaildropSendServerMessage(receivedBytes = 50L))
        advanceUntilIdle()
        assertEquals(0L, file(manager).sentBytes)
        assertFalse(file(manager).completed)

        channel.respond(
            TaildropSendServerMessage(
                progress = TaildropSendProgress(fileIndex = 0, sentBytes = 2L),
            ),
        )
        advanceUntilIdle()
        assertEquals(2L, file(manager).sentBytes)
        assertEquals(TAILDROP_UNKNOWN_SIZE, file(manager).size)
        assertFalse(file(manager).completed)

        channel.respond(
            TaildropSendServerMessage(
                progress = TaildropSendProgress(fileIndex = 0, sentBytes = 5L, fileCompleted = true),
            ),
        )
        advanceUntilIdle()
        assertEquals(5L, file(manager).sentBytes)
        assertEquals(5L, file(manager).size)
        assertTrue(file(manager).completed)
        assertFalse(manager.sessions.value.single().finished)

        channel.respond(
            TaildropSendServerMessage(
                progress = TaildropSendProgress(fileIndex = 4, sentBytes = 99L, fileCompleted = true),
            ),
        )
        advanceUntilIdle()
        assertEquals(5L, file(manager).sentBytes)
        assertEquals(5L, file(manager).size)

        channel.finish()
        advanceUntilIdle()
        assertTrue(manager.sessions.value.single().finished)
        assertNull(manager.sessions.value.single().errorMessage)
    }

    @Test
    fun `cancel stops the upload, closes unopened sources, and removes the session`() = runTest {
        val channel = ScriptedCoreClient()
        channel.pauseAfterEachRequest = true
        val manager = TaildropSendManager(runningTarget(channel), this)
        var opened = false
        var closed = false
        val sessionId = manager.send(
            tag = "ts",
            peerStableId = "peer-stable",
            peerName = "Laptop",
            files = listOf(
                TaildropSource(
                    name = "big.bin",
                    size = TAILDROP_CHUNK_SIZE.toLong(),
                    openSource = {
                        opened = true
                        Buffer().write(ByteArray(TAILDROP_CHUNK_SIZE))
                    },
                    onClose = { closed = true },
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(listOf("start"), channel.clientMessages().map { it.kind() })
        assertFalse(opened)
        assertFalse(closed)
        assertEquals(sessionId, manager.sessions.value.single().id)

        manager.cancel(sessionId)
        advanceUntilIdle()
        assertEquals(emptyList(), manager.sessions.value)
        assertTrue(closed)

        channel.continueRequests.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("start"), channel.clientMessages().map { it.kind() })
        assertFalse(opened)
    }

    @Test
    fun `send with invalid file size fails the session and closes sources`() = runTest {
        val channel = ScriptedCoreClient()
        val manager = TaildropSendManager(runningTarget(channel), this)
        var closed = false

        manager.send(
            tag = "ts",
            peerStableId = "peer-stable",
            peerName = "Laptop",
            files = listOf(
                TaildropSource(
                    name = "bad.bin",
                    size = TAILDROP_UNKNOWN_SIZE - 1,
                    openSource = { Buffer() },
                    onClose = { closed = true },
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(0, channel.sendCalls)
        assertTrue(closed)
        val session = manager.sessions.value.single()
        assertTrue(session.finished)
        assertEquals("invalid file size", session.errorMessage)
    }
}

private fun file(manager: TaildropSendManager) = manager.sessions.value.single().files.single()

private fun TaildropSendClientMessage.kind(): String = when {
    start != null -> "start"
    chunk != null -> "chunk:${checkNotNull(chunk).data_.size}"
    fileDone != null -> "fileDone"
    else -> "empty"
}

/** Reads at most [maximumRead] bytes at a time, so a chunk has to be assembled from several reads. */
private class LimitedReadSource(
    private val payload: ByteArray,
    private val maximumRead: Int,
) : Source {
    private var position = 0

    override fun read(sink: Buffer, byteCount: Long): Long {
        if (position >= payload.size) return -1L
        val count = minOf(byteCount, maximumRead.toLong(), (payload.size - position).toLong()).toInt()
        sink.write(payload, position, count)
        position += count
        return count.toLong()
    }

    override fun timeout(): Timeout = Timeout.NONE

    override fun close() = Unit
}

private class ScriptedCoreClient : FakeCoreClient() {
    var sendCalls = 0
        private set
    var pauseAfterEachRequest = false
    val continueRequests = CompletableDeferred<Unit>()
    private val requests = mutableListOf<TaildropSendClientMessage>()
    private val responses = Channel<TaildropSendServerMessage>(Channel.UNLIMITED)

    fun clientMessages() = synchronized(requests) {
        requests.toList()
    }

    fun respond(message: TaildropSendServerMessage) {
        check(responses.trySend(message).isSuccess)
    }

    fun finish() {
        responses.close()
    }

    override fun sendTaildropFiles(
        requests: Flow<TaildropSendClientMessage>,
    ): Flow<TaildropSendServerMessage> = flow {
        sendCalls++
        coroutineScope {
            val incoming = launch {
                requests.collect { message ->
                    synchronized(this@ScriptedCoreClient.requests) {
                        this@ScriptedCoreClient.requests += message
                    }
                    if (pauseAfterEachRequest) {
                        continueRequests.await()
                    }
                }
            }
            try {
                for (response in responses) emit(response)
            } finally {
                incoming.cancel()
            }
        }
    }
}

private fun runningTarget(client: FakeCoreClient) = MutableStateFlow<CoreTarget?>(CoreTarget(client))
