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
        val path =
            request("POST", "/scenarios", scenarioBody)
                .expect(201)
                .headers()
                .firstValue("Location")
                .get()
        val updated = request("PUT", path, scenarioBody.replace("Evening", "Evening updated")).asJson()

        restartServer()

        assertEquals(before, states())
        assertEquals(updated, request("GET", path).asJson())
        assertEquals(4, request("GET", "/scenarios").asJson().size())
    }

    @Test
    fun `weekly schedule and accepted delayed run survive restarting on the same database`() {
        val rule = """{"scenarioId":"$morningId","time":"07:30","daysOfWeek":["MONDAY"]}"""
        val schedulePath =
            request("POST", "/schedules", rule)
                .expect(201)
                .headers()
                .firstValue("Location")
                .get()
        val disabled = request("PATCH", schedulePath, """{"enabled":false}""").asJson()
        val command = """{"requestId":"aed79975-ffd2-4614-a5fc-6e62a5feed64","runAt":"2099-12-01T22:00:00Z"}"""
        val response = request("POST", "/scenarios/$morningId/runs", command)
        val accepted = response.asJson(202)
        val runPath = response.headers().firstValue("Location").get()

        restartServer()

        assertEquals(disabled, request("GET", schedulePath).asJson())
        assertEquals(accepted, request("GET", runPath).asJson())
    }
}
