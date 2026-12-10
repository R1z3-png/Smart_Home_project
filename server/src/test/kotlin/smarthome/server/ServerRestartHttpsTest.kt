package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ServerRestartHttpsTest : HttpsFixture() {
    @Test
    fun `device states and edited scenario survive restarting on the same database`() {
        patchDevice("lamp-1", """{"on":true,"brightness":40}""").expect(200)
        patchDevice("relay-1", """{"on":true}""").expect(200)
        patchDevice("tv-1", """{"volume":100}""").expect(200)
        patchDevice("speaker-1", """{"on":true,"volume":35,"playback":"PLAYING"}""").expect(200)
        patchDevice("speaker-1", """{"on":false}""").expect(200)
        val before = states()
        val path = request("POST", "/scenarios", scenarioBody).expect(201).headers().firstValue("Location").get()
        val updated = request("PUT", path, scenarioBody.replace("Evening", "Evening updated")).asJson()

        restartServer()

        assertEquals(before, states())
        assertEquals(updated, request("GET", path).asJson())
        assertEquals(4, request("GET", "/scenarios").asJson().size())
    }
}
