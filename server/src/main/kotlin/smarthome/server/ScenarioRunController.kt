package smarthome.server

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import smarthome.domain.InvalidScenario
import smarthome.domain.ScenarioRun
import smarthome.infrastructure.SqliteRunRepository
import java.net.URI
import java.util.UUID

@RestController
class ScenarioRunController(private val runs: SqliteRunRepository) {
    @PostMapping("/scenarios/{id}/runs", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun start(@PathVariable("id") id: String, request: HttpServletRequest): ResponseEntity<ScenarioRun> {
        val body = readJson(request)
        val raw = body.get("requestId")?.textValue()
        val uuid = raw?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (!body.isObject || body.size() != 1 || uuid == null || !uuid.toString().equals(raw, ignoreCase = true))
            throw InvalidScenario("Expected a UUID requestId")
        val run = runs.register(id, uuid.toString()) ?: throw UnknownScenario()
        return ResponseEntity.accepted().location(URI.create("/scenario-runs/${run.runId}")).body(run)
    }

    @GetMapping("/scenario-runs/{id}")
    fun status(@PathVariable("id") id: String): ResponseEntity<*> =
        runs.find(id)?.let { ResponseEntity.ok(it) }
            ?: ResponseEntity.status(404).body(ApiError("RUN_NOT_FOUND", "Scenario run not found"))
}
