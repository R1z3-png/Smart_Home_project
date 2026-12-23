package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DevicesHttpsTest : HttpsFixture() {
    @Test
    fun `device list includes room names for every device`() {
        val devices = request("GET", "/devices").asJson()
        assertEquals(4, devices.size())
        devices.forEach {
            assertEquals("room-1", it["roomId"].asText())
            assertEquals("Гостиная", it["roomName"].asText())
        }
    }

    @Test
    fun `updated device includes its room name`() {
        val device = patchDevice("lamp-1", """{"on":true}""").asJson()
        assertEquals("Гостиная", device["roomName"].asText())
    }

    @Test
    fun `new devices expose their initial state`() {
        val expected =
            mapOf(
                "LIGHT" to """{"on":false,"brightness":100}""",
                "RELAY" to """{"on":false}""",
                "TV" to """{"on":false,"volume":0}""",
                "SPEAKER" to """{"on":false,"volume":0,"playback":"STOPPED"}""",
            )
        assertEquals(expected.mapValues { json.readTree(it.value) }, states())
    }

    @Test
    fun `lamp power and brightness can change independently at both bounds`() {
        fun patch(
            body: String,
            on: Boolean,
            brightness: Int,
        ) {
            val state = patchDevice("lamp-1", body).asJson()["state"]
            assertEquals(on, state["on"].booleanValue())
            assertEquals(brightness, state["brightness"].intValue())
        }
        patch("""{"brightness":40}""", false, 40)
        patch("""{"on":true,"brightness":0}""", true, 0)
        patch("""{"brightness":100}""", true, 100)
        patch("""{"on":false,"brightness":40}""", false, 40)
        patch("""{"on":true}""", true, 40)
    }

    @Test
    fun `invalid brightness rejects the entire lamp update`() {
        patchDevice("lamp-1", """{"brightness":40}""").expect(200)
        for (invalid in listOf("101", "-1", "4294967296", "0.5", "null", "\"40\"")) {
            patchDevice("lamp-1", """{"on":true,"brightness":$invalid}""").expect(400)
        }
        assertEquals(json.readTree("""{"on":false,"brightness":40}"""), states()["LIGHT"])
    }

    @Test
    fun `unsupported device fields are rejected atomically`() {
        patchDevice("relay-1", """{"on":true}""").expect(200)
        patchDevice("relay-1", """{"on":false,"volume":40}""").expect(400)
        patchDevice("tv-1", """{"volume":100}""").expect(200)
        patchDevice("tv-1", """{"volume":101}""").expect(400)
        patchDevice("tv-1", """{"volume":20,"playback":"PAUSED"}""").expect(400)
        patchDevice("lamp-1", """{"volume":10}""").expect(400)
        val current = states()
        assertEquals(true, current.getValue("RELAY")["on"].booleanValue())
        assertEquals(100, current.getValue("TV")["volume"].intValue())
    }

    @Test
    fun `switching off a paused speaker stops playback and preserves volume`() {
        patchDevice("speaker-1", """{"on":true,"volume":35,"playback":"PLAYING"}""").expect(200)
        val paused = patchDevice("speaker-1", """{"playback":"PAUSED"}""").asJson()["state"]
        assertEquals("PAUSED", paused["playback"].textValue())
        assertEquals(35, paused["volume"].intValue())
        val off = patchDevice("speaker-1", """{"on":false}""").asJson()["state"]
        assertEquals(json.readTree("""{"on":false,"volume":35,"playback":"STOPPED"}"""), off)
        val on = patchDevice("speaker-1", """{"on":true}""").asJson()["state"]
        assertEquals("STOPPED", on["playback"].textValue())
    }

    @Test
    fun `speaker rejects invalid playback changes`() {
        for (mode in listOf("PLAYING", "PAUSED", "INVALID")) {
            patchDevice("speaker-1", """{"volume":99,"playback":"$mode"}""").expect(400)
        }
        assertEquals(0, states().getValue("SPEAKER")["volume"].intValue())
    }

    @Test
    fun `invalid patch bodies leave the lamp unchanged`() {
        for (invalid in listOf("{}", "{", """{"on":"true"}""", """{"on":true,"other":0}""", " ".repeat(1048577))) {
            patchDevice("lamp-1", invalid).expect(400)
        }
        assertEquals(false, states().getValue("LIGHT")["on"].booleanValue())
    }

    @Test
    fun `unknown device returns not found`() {
        patchDevice("missing", """{"on":true}""").expect(404)
    }
}
