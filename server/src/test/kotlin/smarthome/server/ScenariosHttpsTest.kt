package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScenariosHttpsTest : HttpsFixture() {
    @Test
    fun `predefined scenarios include the ordered morning routine`() {
        val summaries = request("GET", "/scenarios").asJson()
        assertEquals(3, summaries.size())
        assertEquals(
            setOf("Доброе утро", "Вечерний режим", "Уход из дома"),
            summaries.filter { it["type"].asText() == "PREDEFINED" }.map { it["name"].asText() }.toSet(),
        )
        val steps = request("GET", "/scenarios/$morningId").asJson()["actions"]
        assertEquals(listOf("lamp-1", "speaker-1"), steps.map { it["deviceId"].asText() })
        assertEquals(json.readTree("""{"on":true,"volume":25,"playback":"PLAYING"}"""), steps[1]["state"])
    }

    @Test
    fun `created scenario can be read at its location`() {
        val response = request("POST", "/scenarios", scenarioBody)
        val saved = response.asJson(201)
        assertEquals("USER", saved["type"].asText())
        assertEquals(json.readTree(scenarioBody)["actions"], saved["actions"])
        val location = response.headers().firstValue("Location").get()
        assertEquals("/scenarios/" + saved["id"].asText(), location)
        assertEquals(saved, request("GET", location).asJson())
    }

    @Test
    fun `invalid scenario actions are rejected`() {
        for (device in listOf("relay-1", "missing")) {
            request("POST", "/scenarios", scenarioBody.replace("tv-1", device)).expect(400)
        }
    }

    @Test
    fun `predefined scenarios are read only`() {
        request("PUT", "/scenarios/$morningId", scenarioBody).expect(403)
        request("DELETE", "/scenarios/$morningId").expect(403)
    }

    @Test
    fun `user scenario can be replaced`() {
        val path =
            request("POST", "/scenarios", scenarioBody)
                .expect(201)
                .headers()
                .firstValue("Location")
                .get()
        val updated = request("PUT", path, scenarioBody.replace("Evening", "Evening updated")).asJson()
        assertEquals("Evening updated", updated["name"].asText())
        assertEquals(updated, request("GET", path).asJson())
    }

    @Test
    fun `deleted user scenario is no longer available`() {
        val path =
            request("POST", "/scenarios", scenarioBody)
                .expect(201)
                .headers()
                .firstValue("Location")
                .get()
        request("DELETE", path).expect(204)
        request("GET", path).expect(404)
    }
}
