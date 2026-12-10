package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID

class ScenarioRunsHttpsTest : HttpsFixture() {
    private val runs = "/scenarios/$morningId/runs"
    private val command = """{"requestId":"ff5d53c5-a17b-40ff-a14b-8c2755f3afdd"}"""

    @Test
    fun `retry returns the completed immediate run`() {
        val accepted = request("POST", runs, command).expect(202)
        val location = accepted.headers().firstValue("Location").get()
        val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
        var status = request("GET", location).asJson()
        while (status["status"].asText() in setOf("PENDING", "RUNNING") && System.nanoTime() < deadline) {
            Thread.sleep(150)
            status = request("GET", location).asJson()
        }
        assertEquals("SUCCEEDED", status["status"].asText())
        assertEquals(2, status["completedSteps"].intValue())
        assertEquals(status, request("POST", runs, command).asJson(202))
    }

    @Test
    fun `immediate run cannot be cancelled`() {
        val location =
            request("POST", runs, command)
                .expect(202)
                .headers()
                .firstValue("Location")
                .get()
        request("DELETE", location).expect(409)
    }

    @Test
    fun `delayed run keeps its UTC time and supports repeated cancellation`() {
        val body = """{"requestId":"${UUID.randomUUID()}","runAt":"2099-12-01T22:00:00+03:00"}"""
        val response = request("POST", runs, body)
        val waiting = response.asJson(202)
        assertEquals("PENDING", waiting["status"].asText())
        assertEquals(
            setOf("runId", "scenarioId", "requestId", "status", "completedSteps", "runAt", "failedStep", "error"),
            waiting.fieldNames().asSequence().toSet(),
        )
        assertEquals(true, waiting["failedStep"].isNull && waiting["error"].isNull)
        assertEquals("2099-12-01T19:00:00Z", waiting["runAt"].asText())
        val path = response.headers().firstValue("Location").get()
        repeat(2) {
            val cancelled = request("DELETE", path).asJson()
            assertEquals("CANCELLED", cancelled["status"].asText())
            assertEquals(waiting["runId"], cancelled["runId"])
        }
        assertEquals("CANCELLED", request("POST", runs, body).asJson(202)["status"].asText())
    }

    @Test
    fun `invalid delayed run times are rejected`() {
        for (invalid in listOf("yesterday", "2099-12-01T22:00:00", "2000-01-01T00:00:00Z")) {
            val body = """{"requestId":"${UUID.randomUUID()}","runAt":"$invalid"}"""
            request("POST", runs, body).expect(400)
        }
    }

    @Test
    fun `run requires a request id`() {
        request("POST", runs, "{}").expect(400)
    }

    @Test
    fun `unknown run returns not found`() {
        request("GET", "/scenario-runs/missing").expect(404)
        request("DELETE", "/scenario-runs/missing").expect(404)
    }
}
