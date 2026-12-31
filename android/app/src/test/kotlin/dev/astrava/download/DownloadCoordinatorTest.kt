package dev.astrava.download

import dev.astrava.content.HistoryKind
import dev.astrava.content.HistoryOutcome
import dev.astrava.content.HistoryStore
import dev.astrava.content.ImportReport
import dev.astrava.net.Reply
import dev.astrava.net.TestServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadCoordinatorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val content = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4) + ByteArray(2_000) { it.toByte() }

    @After
    fun stop() = scope.cancel()

    private fun spec(url: String, id: String = "gh-1") =
        DownloadSpec(id, url, "pack.mcaddon", content.size.toLong(), null, "Castle", "github:a/b@v1")

    private fun history() = HistoryStore(File(folder.newFolder(), "history.json"))

    private fun coordinator(
        server: TestServer,
        history: HistoryStore,
        directory: File = folder.newFolder(),
        importer: suspend (File, DownloadSpec) -> ImportReport = { _, _ -> ImportReport(added = listOf("Castle")) }
    ) = DownloadCoordinator(
        DownloadEngine(directory, server.policy, spaceMargin = 0, retryDelays = listOf(1)), scope, history, importer
    )

    private suspend fun DownloadCoordinator.settle(id: String = "gh-1") = withTimeout(10_000) {
        items.first { list -> list.any { it.spec.id == id && !it.isActive } }.first { it.spec.id == id }
    }

    @Test
    fun aFinishedDownloadIsImportedAndRecorded() = runBlocking {
        TestServer { Reply(body = content) }.use { server ->
            val history = history()
            var imported = 0L
            val coordinator = coordinator(server, history) { file, _ ->
                imported = file.length()
                ImportReport(added = listOf("Castle"))
            }
            coordinator.start(spec("${server.url}/a"))
            assertEquals(DownloadState.Done("Added Castle."), coordinator.settle().state)
            assertEquals(content.size.toLong(), imported)
            assertEquals(HistoryOutcome.COMPLETED, history.list(HistoryKind.DOWNLOAD).single().outcome)
            assertTrue(history.list(HistoryKind.IMPORT).isEmpty())
        }
    }

    @Test
    fun aFileTheLibraryRejectsIsNotOfferedAgain() = runBlocking {
        TestServer { Reply(body = content) }.use { server ->
            val history = history()
            val coordinator = coordinator(server, history) { _, _ -> error("No pack manifest was found.") }
            coordinator.start(spec("${server.url}/a"))
            val state = coordinator.settle().state as DownloadState.Failed
            assertEquals("No pack manifest was found.", state.message)
            assertEquals(false, state.canRetry)
            assertEquals(HistoryOutcome.FAILED, history.list(HistoryKind.DOWNLOAD).single().outcome)
        }
    }

    @Test
    fun anInterruptedDownloadStaysAndCanBeResumedAfterARestart() = runBlocking {
        var online = false
        TestServer { if (online) Reply(body = content) else Reply(503) }.use { server ->
            val history = history()
            val directory = folder.newFolder()
            val first = coordinator(server, history, directory)
            first.start(spec("${server.url}/a"))
            assertTrue(first.settle().state is DownloadState.Paused)

            val second = coordinator(server, history, directory)
            second.restore()
            assertTrue(second.items.value.single().state is DownloadState.Paused)
            online = true
            second.resume("gh-1")
            assertTrue(second.settle().state is DownloadState.Done)
            second.restore()
            assertEquals(1, second.items.value.size)
        }
    }

    @Test
    fun cancellingForgetsTheDownload() = runBlocking {
        TestServer { Reply(503) }.use { server ->
            val history = history()
            val directory = folder.newFolder()
            val coordinator = coordinator(server, history, directory)
            coordinator.start(spec("${server.url}/a"))
            coordinator.settle()
            coordinator.cancel("gh-1")
            assertTrue(coordinator.items.value.isEmpty())
            assertEquals(0, directory.listFiles().orEmpty().size)
            assertEquals(HistoryOutcome.CANCELLED, history.list(HistoryKind.DOWNLOAD).single().outcome)
        }
    }

    @Test
    fun historyKeepsTheNewestOfEachKind() {
        val history = HistoryStore(File(folder.newFolder(), "history.json"), limit = 2)
        repeat(3) { index ->
            history.add(
                dev.astrava.content.HistoryEntry(HistoryKind.IMPORT, HistoryOutcome.COMPLETED, "i$index", "", "device")
            )
        }
        history.add(dev.astrava.content.HistoryEntry(HistoryKind.DOWNLOAD, HistoryOutcome.FAILED, "d", "", "x"))
        assertEquals(listOf("i2", "i1"), history.list(HistoryKind.IMPORT).map { it.title })
        history.clear(HistoryKind.IMPORT)
        assertTrue(history.list(HistoryKind.IMPORT).isEmpty())
        assertEquals(1, history.list(HistoryKind.DOWNLOAD).size)
    }
}
