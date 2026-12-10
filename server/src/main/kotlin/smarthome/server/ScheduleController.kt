package smarthome.server

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import smarthome.domain.InvalidScenario
import smarthome.domain.homeZone
import smarthome.infrastructure.SqliteScheduleRepository
import java.net.URI
import java.time.DayOfWeek
import java.time.LocalTime

@RestController
@RequestMapping("/schedules", produces = [MediaType.APPLICATION_JSON_VALUE])
class ScheduleController(
    private val schedules: SqliteScheduleRepository,
) {
    @GetMapping
    fun list() = schedules.list().map { it.response() }

    @GetMapping("/{id}")
    fun read(
        @PathVariable id: String,
    ) = schedules.find(id)?.response() ?: throw UnknownSchedule()

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun create(request: HttpServletRequest): ResponseEntity<ScheduleResponse> {
        val body = readJson(request)
        if (!body.isObject || body.fieldNames().asSequence().any { it !in setOf("scenarioId", "time", "daysOfWeek", "timeZone") }) {
            throw InvalidScenario("Expected a schedule definition")
        }
        val scenarioId = body["scenarioId"]?.textValue()
        if (scenarioId.isNullOrBlank()) throw InvalidScenario("Expected scenarioId")
        if (body.has("timeZone") && body["timeZone"].textValue() != homeZone.id) {
            throw InvalidScenario("Expected Europe/Moscow")
        }
        val rawTime = body["time"]?.textValue().orEmpty()
        if (!Regex("([01][0-9]|2[0-3]):[0-5][0-9]").matches(rawTime)) throw InvalidScenario("Expected HH:mm")
        val values = body["daysOfWeek"]
        if (values == null || !values.isArray || values.size() !in 1..7) throw InvalidScenario("Expected 1 to 7 weekdays")
        val days =
            values
                .map { value ->
                    DayOfWeek.entries.find { it.name == value.textValue() } ?: throw InvalidScenario("Invalid weekday")
                }.toSet()
        if (days.size != values.size()) throw InvalidScenario("Duplicate weekday")
        val rule = schedules.create(scenarioId, LocalTime.parse(rawTime), days) ?: throw UnknownScenario()
        return ResponseEntity.created(URI.create("/schedules/${rule.id}")).body(rule.response())
    }

    @PatchMapping("/{id}", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun toggle(
        @PathVariable id: String,
        request: HttpServletRequest,
    ): ScheduleResponse {
        val body = readJson(request)
        if (!body.isObject || body.size() != 1 || body["enabled"]?.isBoolean != true) {
            throw InvalidScenario("Expected boolean enabled")
        }
        return schedules.setEnabled(id, body["enabled"].booleanValue())?.response() ?: throw UnknownSchedule()
    }

    @DeleteMapping("/{id}")
    fun delete(
        @PathVariable id: String,
    ): ResponseEntity<Void> {
        if (!schedules.delete(id)) throw UnknownSchedule()
        return ResponseEntity.noContent().build()
    }
}
