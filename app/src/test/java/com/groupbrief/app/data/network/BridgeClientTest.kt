package com.groupbrief.app.data.network

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BridgeClientTest {
    @Test
    fun `sends bearer token and parses group list`() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val seenAuth = AtomicReference<String>()
        val worker = thread(isDaemon = true) {
            server.accept().use { socket ->
                val reader = socket.getInputStream().bufferedReader()
                val requestLine = reader.readLine()
                check(requestLine.startsWith("GET /api/v1/groups "))
                while (true) {
                    val line = reader.readLine()
                    if (line.isNullOrEmpty()) break
                    if (line.startsWith("Authorization:", ignoreCase = true)) {
                        seenAuth.set(line.substringAfter(':').trim())
                    }
                }
                val body = """{"groups":[{"group_id":"1","group_name":"测试群","member_count":3}]}"""
                    .toByteArray(Charsets.UTF_8)
                val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                socket.getOutputStream().apply {
                    write(headers.toByteArray(Charsets.US_ASCII))
                    write(body)
                    flush()
                }
            }
        }
        try {
            val client = HttpBridgeClient(BridgeConfig("http://127.0.0.1:${server.localPort}", "test-token"))
            assertEquals("测试群", client.groups().single().groupName)
            worker.join(5000)
            assertEquals("Bearer test-token", seenAuth.get())
        } finally {
            server.close()
        }
    }

    @Test
    fun `rejects unsafe bridge URLs and empty token`() {
        assertThrows(IllegalArgumentException::class.java) {
            BridgeConfig.fromUserInput("http://example.com:8787", "token")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BridgeConfig.fromUserInput("http://127.0.0.1:8787", "")
        }
    }
}
