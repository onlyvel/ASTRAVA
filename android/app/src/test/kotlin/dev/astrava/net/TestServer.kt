package dev.astrava.net

import java.io.BufferedReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** A request as the test server saw it. Header names are lower case. */
data class Request(val path: String, val headers: Map<String, String>)

/** A reply. [truncateAfter] drops the connection part way, like a lost network. */
class Reply(
    val status: Int = 200,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray = ByteArray(0),
    val truncateAfter: Int? = null
)

/** Just enough HTTP on localhost to exercise the clients. */
class TestServer(private val handler: (Request) -> Reply) : AutoCloseable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val requests: MutableList<Request> = java.util.Collections.synchronizedList(mutableListOf())
    val url = "http://127.0.0.1:${socket.localPort}"
    val policy = UrlPolicy { it.host == "127.0.0.1" }

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { serve(client) } }
            }
        }
    }

    private fun serve(client: Socket) = client.use {
        val reader: BufferedReader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val path = reader.readLine()?.split(' ')?.getOrNull(1) ?: return@use
        val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val request = Request(path, headers)
        requests += request
        val reply = handler(request)
        val head = buildString {
            append("HTTP/1.1 ${reply.status} X\r\n")
            reply.headers.forEach { (name, value) -> append("$name: $value\r\n") }
            if (reply.status != 304) append("Content-Length: ${reply.body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        val output = client.getOutputStream()
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.write(reply.body, 0, reply.truncateAfter ?: reply.body.size)
        output.flush()
    }

    override fun close() = socket.close()
}
