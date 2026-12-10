package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SchedulesHttpsTest : HttpsFixture() {
    private val rule = """{"scenarioId":"$morningId","time":"07:30","daysOfWeek":["MONDAY"]}"""

    @Test
    fun `created weekly rule is listed with Moscow time`() {
        val response = request("POST", "/schedules", rule)
        val saved = response.asJson(201)
        assertEquals("Europe/Moscow", saved["timeZone"].asText())
        assertEquals("07:30:00", saved["time"].textValue())
        assertEquals(
            setOf("id", "scenarioId", "time", "daysOfWeek", "enabled", "nextRunAt", "lastRunId", "timeZone"),
            saved.fieldNames().asSequence().toSet(),
        )
        assertEquals(true, saved["lastRunId"].isNull)
        val location = response.headers().firstValue("Location").get()
        assertEquals(saved, request("GET", location).asJson())
        assertEquals(saved, request("GET", "/schedules").asJson().single())
    }

    @Test
    fun `duplicate active rule returns conflict`() {
        request("POST", "/schedules", rule).expect(201)
        request("POST", "/schedules", rule).expect(409)
    }

    @Test
    fun `invalid local time is rejected`() {
        val error = request("POST", "/schedules", rule.replace("07:30", "24:00")).asJson(400)
        assertEquals(json.readTree("""{"code":"INVALID_SCENARIO","message":"Expected HH:mm"}"""), error)
    }

    @Test
    fun `rule can be disabled`() {
        val path =
            request("POST", "/schedules", rule)
                .expect(201)
                .headers()
                .firstValue("Location")
                .get()
        val disabled = request("PATCH", path, """{"enabled":false}""").asJson()
        assertEquals(false, disabled["enabled"].booleanValue())
    }

    @Test
    fun `deleted rule returns not found`() {
        val path =
            request("POST", "/schedules", rule)
                .expect(201)
                .headers()
                .firstValue("Location")
                .get()
        request("DELETE", path).expect(204)
        request("GET", path).expect(404)
    }
}
