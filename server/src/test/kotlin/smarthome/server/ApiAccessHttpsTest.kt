package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ApiAccessHttpsTest : HttpsFixture() {
    @Test
    fun `missing and invalid tokens cannot change device state`() {
        for (token in listOf(null, "wrong")) {
            request("PATCH", "/devices/lamp-1/state", """{"on":true}""", token).expect(401)
        }
        assertEquals(false, states().getValue("LIGHT")["on"].booleanValue())
    }

    @Test
    fun `the sixty first request from one client is rate limited`() {
        repeat(60) { request("GET", "/devices").expect(200) }
        request("GET", "/devices").expect(429)
    }
}
