package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

@Timeout(20)
class DeviceEventsHttpsTest : HttpsFixture() {
    @Test
    fun `connection limit rejects sixth connection from same address`() {
        val streams = (1..5).map { eventStream() }
        try {
            streams.forEach { assertEquals(200, it.statusCode()) }
            val rejected = eventStream()
            assertEquals(429, rejected.statusCode())
            rejected.body().use { assertEquals("RATE_LIMIT", json.readTree(it)["code"].asText()) }
        } finally {
            streams.forEach { it.body().close() }
        }
    }

    @Test
    fun `scenario changes are delivered to subscribers`() {
        val response = eventStream()
        response.body().bufferedReader().use { reader ->
            while (reader.readLine() != "") { }
            request("POST", "/scenarios/$morningId/runs", """{"requestId":"ff5d53c5-a17b-40ff-a14b-8c2755f3afdd"}""").expect(202)
            var line: String
            do {
                line = reader.readLine() ?: error("Stream closed")
            } while (!line.startsWith("event:device-updated"))
            assertTrue(reader.readLine().startsWith("data:"))
        }
    }

    @Test
    fun `stream sends snapshot then committed device update`() {
        val response = eventStream()
        assertEquals(200, response.statusCode())
        response.body().bufferedReader().use { reader ->
            fun event(): Pair<String, String> {
                var name = ""
                var data = ""
                while (true) {
                    val line = reader.readLine() ?: error("Stream closed")
                    if (line.isEmpty()) return name to data
                    if (line.startsWith("event:")) name = line.substringAfter(':')
                    if (line.startsWith("data:")) data = line.substringAfter(':')
                }
            }
            val initial = event()
            assertEquals("snapshot", initial.first)
            assertEquals(4, json.readTree(initial.second).size())
            patchDevice("lamp-1", """{"on":true}""").expect(200)
            val update = event()
            assertEquals("device-updated", update.first)
            val device = json.readTree(update.second)
            assertEquals("lamp-1", device["id"].asText())
            assertTrue(device["state"]["on"].asBoolean())
        }
    }
}
