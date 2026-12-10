package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class JsonErrorsHttpsTest : HttpsFixture() {
    private val invalidJson = """{"code":"INVALID_JSON","message":"Malformed JSON request body"}"""

    @Test
    fun `malformed JSON has one error on all routes with a request body`() {
        val routes =
            listOf(
                "PATCH" to "/devices/lamp-1/state",
                "POST" to "/scenarios",
                "PUT" to "/scenarios/$morningId",
                "POST" to "/scenarios/$morningId/runs",
                "POST" to "/schedules",
                "PATCH" to "/schedules/missing",
            )
        for ((method, path) in routes) {
            assertEquals(json.readTree(invalidJson), request(method, path, "{").asJson(400), "$method $path")
        }
    }

    @Test
    fun `empty input duplicate keys and trailing values fail JSON parsing`() {
        for (body in listOf("", "   ", """{"on":true,"on":false}""", """{"on":true} {}""")) {
            assertEquals(json.readTree(invalidJson), patchDevice("lamp-1", body).asJson(400))
        }
        assertEquals(false, states().getValue("LIGHT")["on"].booleanValue())
    }

    @Test
    fun `parsed device patches with invalid values report a state error`() {
        val error = json.readTree("""{"code":"INVALID_STATE","message":"Invalid state fields or values for this device"}""")
        for (body in listOf("null", """{"brightness":150}""", """{"brightness":null}""")) {
            assertEquals(error, patchDevice("lamp-1", body).asJson(400))
        }
    }
}
