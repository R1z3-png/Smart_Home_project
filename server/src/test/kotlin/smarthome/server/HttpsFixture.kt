package smarthome.server

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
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

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class HttpsFixture {
    protected val json = ObjectMapper()
    protected val morningId = "39da94b6-e4eb-4637-99d1-1f30f42f9251"
    protected val scenarioBody =
        """
        {"name":"Evening","actions":[
            {"type":"DEVICE_STATE","deviceId":"lamp-1","state":{"on":true,"brightness":20}},
            {"type":"DEVICE_STATE","deviceId":"tv-1","state":{"volume":35}}
        ]}
        """.trimIndent()
    private lateinit var store: Path
    private lateinit var database: Path
    private lateinit var client: HttpClient
    private lateinit var context: ServletWebServerApplicationContext

    @BeforeAll
    fun prepareTls(
        @TempDir dir: Path,
    ) {
        store = dir.resolve("test.p12")
        val keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString()
        val keygen =
            ProcessBuilder(
                keytool,
                "-genkeypair",
                "-alias",
                "server",
                "-storetype",
                "PKCS12",
                "-keystore",
                store.toString(),
                "-storepass",
                "test-pass",
                "-keyalg",
                "RSA",
                "-dname",
                "CN=localhost",
                "-ext",
                "SAN=DNS:localhost",
                "-validity",
                "1",
            ).redirectErrorStream(true).start()
        val output = keygen.inputStream.bufferedReader().use { it.readText() }
        assertEquals(0, keygen.waitFor(), output)
        val keys = KeyStore.getInstance("PKCS12")
        Files.newInputStream(store).use { keys.load(it, "test-pass".toCharArray()) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
        val tls = SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
        client = HttpClient.newBuilder().sslContext(tls).build()
    }

    @BeforeEach
    fun startWithFreshDatabase(
        @TempDir dir: Path,
    ) {
        database = dir.resolve("home.db")
        startServer()
    }

    private fun startServer() {
        context =
            SpringApplicationBuilder(SmartHomeServer::class.java).run(
                "--server.port=0",
                "--server.ssl.key-store=${store.toUri()}",
                "--server.ssl.key-store-password=test-pass",
                "--home.database=$database",
                "--home.token=test-token",
            ) as ServletWebServerApplicationContext
    }

    protected fun restartServer() {
        context.close()
        startServer()
    }

    @AfterEach
    fun stopServer() {
        if (::context.isInitialized) context.close()
    }

    @AfterAll
    fun closeClient() {
        if (::client.isInitialized) client.close()
    }

    protected fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = "test-token",
    ): HttpResponse<String> {
        val uri = URI.create("https://localhost:${context.webServer.port}$path")
        val builder = HttpRequest.newBuilder(uri)
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (body != null) builder.header("Content-Type", "application/json")
        builder.method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    protected fun eventStream(): HttpResponse<java.io.InputStream> {
        val uri = URI.create("https://localhost:${context.webServer.port}/devices/events")
        val request =
            HttpRequest
                .newBuilder(uri)
                .header("Authorization", "Bearer test-token")
                .GET()
                .build()
        return client.send(request, HttpResponse.BodyHandlers.ofInputStream())
    }

    protected fun HttpResponse<String>.expect(code: Int): HttpResponse<String> {
        assertEquals(code, statusCode(), body())
        return this
    }

    protected fun HttpResponse<String>.asJson(code: Int = 200): JsonNode = json.readTree(expect(code).body())

    protected fun patchDevice(
        id: String,
        body: String,
    ) = request("PATCH", "/devices/$id/state", body)

    protected fun states() = request("GET", "/devices").asJson().associate { it["type"].asText() to it["state"] }
}
