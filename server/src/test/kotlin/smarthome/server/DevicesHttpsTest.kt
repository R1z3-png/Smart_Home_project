package smarthome.server

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

class DevicesHttpsTest {
    @Test
    fun `authenticated HTTPS updates persist across server restarts`(@TempDir dir: Path) {
        val store = dir.resolve("test.p12")
        val keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString()
        val keygen = ProcessBuilder(keytool, "-genkeypair", "-alias", "server", "-storetype", "PKCS12",
            "-keystore", store.toString(), "-storepass", "test-pass", "-keyalg", "RSA", "-dname", "CN=localhost",
            "-ext", "SAN=DNS:localhost", "-validity", "1").redirectErrorStream(true).start()
        val output = keygen.inputStream.bufferedReader().readText()
        assertEquals(0, keygen.waitFor(), output)
        val keys = KeyStore.getInstance("PKCS12")
        Files.newInputStream(store).use { keys.load(it, "test-pass".toCharArray()) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
        val tls = SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
        val client = HttpClient.newBuilder().sslContext(tls).build()
        val json = ObjectMapper()
        lateinit var savedScenario: com.fasterxml.jackson.databind.JsonNode
        repeat(2) { start ->
            SpringApplicationBuilder(SmartHomeServer::class.java).run("--server.port=0",
                "--server.ssl.key-store=${store.toUri()}", "--server.ssl.key-store-password=test-pass",
                "--home.database=${dir.resolve("home.db")}", "--home.token=test-token").use { context ->
                val port = (context as ServletWebServerApplicationContext).webServer.port
                fun request(body: String? = null, id: String = "lamp-1", token: String = "test-token"): HttpResponse<String> {
                    val path = if (body == null) "/devices" else "/devices/$id/state"
                    val builder = HttpRequest.newBuilder(URI.create("https://localhost:$port$path"))
                    if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
                    if (body != null) builder.header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString(body))
                    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
                }
                fun scenarioRequest(path: String, body: String? = null, method: String = if (body == null) "GET" else "POST"): HttpResponse<String> {
                    val builder = HttpRequest.newBuilder(URI.create("https://localhost:$port$path"))
                        .header("Authorization", "Bearer test-token")
                    if (body != null) builder.header("Content-Type", "application/json")
                    builder.method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
                    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
                }
                val summaries = json.readTree(scenarioRequest("/scenarios").body())
                assertEquals(if (start == 0) 3 else 4, summaries.size())
                val builtins = summaries.filter { it["type"].asText() == "PREDEFINED" }
                assertEquals(setOf("Доброе утро", "Вечерний режим", "Уход из дома"), builtins.map { it["name"].asText() }.toSet())
                val morning = builtins.single { it["name"].asText() == "Доброе утро" }
                val steps = json.readTree(scenarioRequest("/scenarios/" + morning["id"].asText()).body())["actions"]
                assertEquals(listOf("lamp-1", "speaker-1"), steps.map { it["deviceId"].asText() })
                assertEquals(json.readTree("""{"on":true,"volume":25,"playback":"PLAYING"}"""), steps[1]["state"])
                if (start == 0) {
                    val body = """
                        {"name":"Evening","actions":[
                            {"type":"DEVICE_STATE","deviceId":"lamp-1","state":{"on":true,"brightness":20}},
                            {"type":"DEVICE_STATE","deviceId":"tv-1","state":{"volume":35}}
                        ]}
                    """.trimIndent()
                    val created = scenarioRequest("/scenarios", body)
                    assertEquals(201, created.statusCode())
                    savedScenario = json.readTree(created.body())
                    assertEquals("USER", savedScenario["type"].asText())
                    assertEquals(json.readTree(body)["actions"], savedScenario["actions"])
                    assertEquals("/scenarios/" + savedScenario["id"].asText(), created.headers().firstValue("Location").get())
                    assertEquals(400, scenarioRequest("/scenarios", body.replace("tv-1", "relay-1")).statusCode())
                    assertEquals(400, scenarioRequest("/scenarios", body.replace("tv-1", "missing")).statusCode())
                    assertEquals(404, scenarioRequest("/scenarios/missing").statusCode())
                    val builtinPath = "/scenarios/" + morning["id"].asText()
                    assertEquals(403, scenarioRequest(builtinPath, body, "PUT").statusCode())
                    assertEquals(403, scenarioRequest(builtinPath, method = "DELETE").statusCode())
                    val userPath = "/scenarios/" + savedScenario["id"].asText()
                    val changed = scenarioRequest(userPath, body.replace("Evening", "Evening updated"), "PUT")
                    assertEquals(200, changed.statusCode())
                    savedScenario = json.readTree(changed.body())
                    assertEquals("Evening updated", savedScenario["name"].asText())
                } else {
                    val found = scenarioRequest("/scenarios/" + savedScenario["id"].asText())
                    assertEquals(200, found.statusCode())
                    assertEquals(savedScenario, json.readTree(found.body()))
                }
                val devices = request()
                assertEquals(200, devices.statusCode())
                val lamp = json.readTree(devices.body()).single { it["type"].asText() == "LIGHT" }
                assertEquals("LIGHT", lamp["type"].asText())
                assertEquals(start == 1, lamp["state"]["on"].booleanValue())
                assertEquals(if (start == 0) 100 else 40, lamp["state"]["brightness"].intValue())
                val states = json.readTree(devices.body()).associate { it["type"].asText() to it["state"] }
                assertEquals(setOf("LIGHT", "RELAY", "TV", "SPEAKER"), states.keys)
                assertEquals(start == 1, states.getValue("RELAY")["on"].booleanValue())
                assertEquals(if (start == 0) 0 else 100, states.getValue("TV")["volume"].intValue())
                assertEquals("STOPPED", states.getValue("SPEAKER")["playback"].textValue())
                assertEquals(if (start == 0) 0 else 35, states.getValue("SPEAKER")["volume"].intValue())
                assertEquals(false, states.getValue("SPEAKER")["on"].booleanValue())
                if (start == 0) {
                    assertEquals(200, request("""{"on":true}""", "relay-1").statusCode())
                    assertEquals(400, request("""{"on":false,"volume":40}""", "relay-1").statusCode())
                    assertEquals(200, request("""{"volume":100}""", "tv-1").statusCode())
                    assertEquals(400, request("""{"volume":101}""", "tv-1").statusCode())
                    assertEquals(400, request("""{"volume":20,"playback":"PAUSED"}""", "tv-1").statusCode())
                    assertEquals(200, request("""{"on":true,"volume":35,"playback":"PLAYING"}""", "speaker-1").statusCode())
                    val paused = request("""{"playback":"PAUSED"}""", "speaker-1")
                    assertEquals(200, paused.statusCode())
                    assertEquals(35, json.readTree(paused.body())["state"]["volume"].intValue())
                    assertEquals(200, request("""{"on":false}""", "speaker-1").statusCode())
                    for (invalid in listOf("PLAYING", "PAUSED")) {
                        assertEquals(400, request("""{"volume":99,"playback":"$invalid"}""", "speaker-1").statusCode())
                    }
                    val poweredOn = request("""{"on":true}""", "speaker-1")
                    assertEquals("STOPPED", json.readTree(poweredOn.body())["state"]["playback"].textValue())
                    assertEquals(200, request("""{"on":false}""", "speaker-1").statusCode())
                    assertEquals(400, request("""{"playback":"INVALID"}""", "speaker-1").statusCode())
                    assertEquals(400, request("""{"volume":10}""", "lamp-1").statusCode())
                    val on = """{"on":true}"""
                    assertEquals(401, request(on, token = "").statusCode())
                    assertEquals(401, request(on, token = "wrong").statusCode())
                    for (invalid in listOf("{}", "{", """{"on":"true"}""", """{"on":true,"other":0}""", " ".repeat(1048577))) {
                        assertEquals(400, request(invalid).statusCode())
                    }
                    assertEquals(false, json.readTree(request().body()).single { it["type"].asText() == "LIGHT" }["state"]["on"].booleanValue())
                    assertEquals(404, request(on, id = "missing").statusCode())
                    fun patch(body: String, expectedOn: Boolean, expectedBrightness: Int) {
                        val response = request(body)
                        assertEquals(200, response.statusCode())
                        val state = json.readTree(response.body())["state"]
                        assertEquals(expectedOn, state["on"].booleanValue())
                        assertEquals(expectedBrightness, state["brightness"].intValue())
                    }
                    patch("""{"brightness":40}""", false, 40)
                    for (invalid in listOf("101", "-1", "4294967296", "0.5", "null", "\"40\"")) {
                        assertEquals(400, request("""{"on":true,"brightness":$invalid}""").statusCode())
                    }
                    val unchanged = json.readTree(request().body()).single { it["type"].asText() == "LIGHT" }["state"]
                    assertEquals(false, unchanged["on"].booleanValue())
                    assertEquals(40, unchanged["brightness"].intValue())
                    patch("""{"on":true,"brightness":0}""", true, 0)
                    patch("""{"brightness":100}""", true, 100)
                    patch("""{"on":false,"brightness":40}""", false, 40)
                    val updated = request(on)
                    assertEquals(200, updated.statusCode())
                    assertTrue(json.readTree(updated.body())["state"]["on"].booleanValue())
                } else {
                    val path = "/scenarios/" + morning["id"].asText() + "/runs"
                    val command = """{"requestId":"ff5d53c5-a17b-40ff-a14b-8c2755f3afdd"}"""
                    val scheduleBody = """{"scenarioId":"${morning["id"].asText()}","time":"07:30","daysOfWeek":["MONDAY"]}"""
                    val createdRule = scenarioRequest("/schedules", scheduleBody)
                    assertEquals(201, createdRule.statusCode(), createdRule.body())
                    val rule = json.readTree(createdRule.body())
                    assertEquals("Europe/Moscow", rule["timeZone"].asText())
                    val rulePath = createdRule.headers().firstValue("Location").get()
                    assertEquals(rule, json.readTree(scenarioRequest(rulePath).body()))
                    assertEquals(1, json.readTree(scenarioRequest("/schedules").body()).size())
                    assertEquals(409, scenarioRequest("/schedules", scheduleBody).statusCode())
                    assertEquals(400, scenarioRequest("/schedules", scheduleBody.replace("07:30", "24:00")).statusCode())
                    val disabled = scenarioRequest(rulePath, """{"enabled":false}""", "PATCH")
                    assertEquals(200, disabled.statusCode())
                    assertEquals(false, json.readTree(disabled.body())["enabled"].booleanValue())
                    assertEquals(204, scenarioRequest(rulePath, method = "DELETE").statusCode())
                    assertEquals(404, scenarioRequest(rulePath).statusCode())
                    val accepted = scenarioRequest(path, command)
                    assertEquals(202, accepted.statusCode())
                    val location = accepted.headers().firstValue("Location").get()
                    val deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos()
                    var status: com.fasterxml.jackson.databind.JsonNode
                    do {
                        Thread.sleep(150)
                        status = json.readTree(scenarioRequest(location).body())
                    } while (status["status"].asText() in setOf("PENDING", "RUNNING") && System.nanoTime() < deadline)
                    assertEquals("SUCCEEDED", status["status"].asText())
                    assertEquals(2, status["completedSteps"].intValue())
                    assertEquals(status, json.readTree(scenarioRequest(path, command).body()))
                    assertEquals(409, scenarioRequest(location, method = "DELETE").statusCode())
                    val delayId = java.util.UUID.randomUUID()
                    val time = "2099-12-01T22:00:00+03:00"
                    val delayedBody = """{"requestId":"$delayId","runAt":"$time"}"""
                    val delayed = scenarioRequest(path, delayedBody)
                    assertEquals(202, delayed.statusCode())
                    val delayedPath = delayed.headers().firstValue("Location").get()
                    val waiting = json.readTree(delayed.body())
                    assertEquals("PENDING", waiting["status"].asText())
                    assertEquals("2099-12-01T19:00:00Z", waiting["runAt"].asText())
                    repeat(2) {
                        val cancelled = scenarioRequest(delayedPath, method = "DELETE")
                        assertEquals(200, cancelled.statusCode())
                        assertEquals("CANCELLED", json.readTree(cancelled.body())["status"].asText())
                    }
                    assertEquals("CANCELLED", json.readTree(scenarioRequest(path, delayedBody).body())["status"].asText())
                    for (invalid in listOf("yesterday", "2099-12-01T22:00:00", "2000-01-01T00:00:00Z")) {
                        val body = """{"requestId":"${java.util.UUID.randomUUID()}","runAt":"$invalid"}"""
                        assertEquals(400, scenarioRequest(path, body).statusCode())
                    }
                    assertEquals(404, scenarioRequest("/scenario-runs/missing", method = "DELETE").statusCode())
                    assertEquals(404, scenarioRequest("/scenario-runs/missing").statusCode())
                    assertEquals(400, scenarioRequest(path, "{}").statusCode())
                    val userPath = "/scenarios/" + savedScenario["id"].asText()
                    assertEquals(204, scenarioRequest(userPath, method = "DELETE").statusCode())
                    assertEquals(404, scenarioRequest(userPath).statusCode())
                    for (attempt in 1..60) {
                        val code = request().statusCode()
                        if (code == 429) break
                        assertEquals(200, code)
                    }
                    assertEquals(429, request().statusCode())
                }
            }
        }
    }
}
