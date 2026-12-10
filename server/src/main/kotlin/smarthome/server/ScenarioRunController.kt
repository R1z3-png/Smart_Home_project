package smarthome.server

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import smarthome.domain.InvalidScenario
import smarthome.domain.RunStatus
import smarthome.infrastructure.SqliteRunRepository
import java.net.URI
import java.time.OffsetDateTime
import java.util.UUID

@RestController
class ScenarioRunController(
    private val runs: SqliteRunRepository,
) {
    @PostMapping("/scenarios/{id}/runs", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun start(
        @PathVariable("id") id: String,
        request: HttpServletRequest,
    ): ResponseEntity<ScenarioRunResponse> {
        val body = readJson(request)
        val raw = body.get("requestId")?.textValue()
        val uuid = raw?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (!body.isObject ||
            body.fieldNames().asSequence().any { it !in setOf("requestId", "runAt") } ||
            uuid == null ||
            !uuid.toString().equals(raw, ignoreCase = true)
        ) {
            throw InvalidScenario("Expected a UUID requestId")
        }
        val runAt =
            body.get("runAt")?.let { value ->
                val date = value.textValue()?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
                if (date == null || date.year !in 1..9999) {
                    throw InvalidScenario("Expected runAt as an ISO date-time with a UTC offset")
                }
                date.toInstant()
            }
        val run = runs.register(id, uuid.toString(), runAt) ?: throw UnknownScenario()
        return ResponseEntity.accepted().location(URI.create("/scenario-runs/${run.runId}")).body(run.response())
    }

    @DeleteMapping("/scenario-runs/{id}")
    fun cancel(
        @PathVariable("id") id: String,
    ): ScenarioRunResponse {
        val run = runs.cancel(id) ?: throw UnknownRun()
        if (run.status != RunStatus.CANCELLED) throw RunNotCancellable()
        return run.response()
    }

    @GetMapping("/scenario-runs/{id}")
    fun status(
        @PathVariable("id") id: String,
    ): ScenarioRunResponse = runs.find(id)?.response() ?: throw UnknownRun()
}
