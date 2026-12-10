package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ApiAccessHttpsTest : HttpsFixture() {
    @Test
    fun `missing and invalid tokens cannot change device state`() {
        for (token in listOf(null, "wrong")) {
            val response = request("PATCH", "/devices/lamp-1/state", "{", token)
            assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").get())
            assertEquals(json.readTree("""{"code":"UNAUTHORIZED","message":"Invalid or missing access token"}"""), response.asJson(401))
        }
        assertEquals(false, states().getValue("LIGHT")["on"].booleanValue())
    }

    @Test
    fun `the sixty first request from one client is rate limited`() {
        repeat(60) { request("GET", "/devices").expect(200) }
        val error = request("GET", "/devices").asJson(429)
        assertEquals(json.readTree("""{"code":"RATE_LIMIT","message":"Too many requests"}"""), error)
    }
}
