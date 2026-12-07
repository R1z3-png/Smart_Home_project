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
import java.time.OffsetDateTime
import smarthome.domain.RunStatus

@RestController
class ScenarioRunController(private val runs: SqliteRunRepository) {
    @PostMapping("/scenarios/{id}/runs", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun start(@PathVariable("id") id: String, request: HttpServletRequest): ResponseEntity<ScenarioRun> {
        val body = readJson(request)
        val raw = body.get("requestId")?.textValue()
        val uuid = raw?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (!body.isObject || body.fieldNames().asSequence().any { it !in setOf("requestId", "runAt") } || uuid == null || !uuid.toString().equals(raw, ignoreCase = true))
            throw InvalidScenario("Expected a UUID requestId")
        val runAt = body.get("runAt")?.let { value ->
            val date = value.textValue()?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
            if (date == null || date.year !in 1..9999)
                throw InvalidScenario("Expected runAt as an ISO date-time with a UTC offset")
            date.toInstant()
        }
        val run = runs.register(id, uuid.toString(), runAt) ?: throw UnknownScenario()
        return ResponseEntity.accepted().location(URI.create("/scenario-runs/${run.runId}")).body(run)
    }

    @DeleteMapping("/scenario-runs/{id}")
    fun cancel(@PathVariable("id") id: String): ResponseEntity<*> {
        val run = runs.cancel(id)
            ?: return ResponseEntity.status(404).body(ApiError("RUN_NOT_FOUND", "Scenario run not found"))
        return if (run.status == RunStatus.CANCELLED) ResponseEntity.ok(run)
            else ResponseEntity.status(409).body(ApiError("RUN_NOT_CANCELLABLE", "Only a pending delayed run can be cancelled"))
    }

    @GetMapping("/scenario-runs/{id}")
    fun status(@PathVariable("id") id: String): ResponseEntity<*> =
        runs.find(id)?.let { ResponseEntity.ok(it) }
            ?: ResponseEntity.status(404).body(ApiError("RUN_NOT_FOUND", "Scenario run not found"))
}
