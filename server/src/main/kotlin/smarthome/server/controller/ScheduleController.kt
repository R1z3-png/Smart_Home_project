package smarthome.server.controller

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
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.schedule.homeZone
import smarthome.server.dto.ScheduleResponse
import smarthome.server.dto.response
import smarthome.server.readJson
import smarthome.server.service.ScheduleService
import java.net.URI
import java.time.DayOfWeek
import java.time.LocalTime

/** Обрабатывает REST-запросы к недельным расписаниям. */
@RestController
@RequestMapping("/schedules", produces = [MediaType.APPLICATION_JSON_VALUE])
class ScheduleController(
    private val schedules: ScheduleService,
) {
    /** Возвращает все правила запуска сценариев. */
    @GetMapping
    fun list() = schedules.list().map { it.response() }

    /** Возвращает расписание по его идентификатору. */
    @GetMapping("/{id}")
    fun read(
        @PathVariable id: String,
    ) = schedules.find(id).response()

    /** Разбирает местное время, часовой пояс и дни недели из запроса. */
    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun create(request: HttpServletRequest): ResponseEntity<ScheduleResponse> {
        val body = readJson(request)
        if (!body.isObject || body.fieldNames().asSequence().any { it !in setOf("scenarioId", "time", "daysOfWeek", "timeZone") }) {
            throw InvalidScenario("Expected a schedule definition")
        }
        val scenarioId = body["scenarioId"]?.textValue()
        if (scenarioId == null) throw InvalidScenario("Expected scenarioId")
        if (body.has("timeZone") && body["timeZone"].textValue() != homeZone.id) {
            throw InvalidScenario("Expected Europe/Moscow")
        }
        val rawTime = body["time"]?.textValue().orEmpty()
        if (!Regex("([01][0-9]|2[0-3]):[0-5][0-9]").matches(rawTime)) throw InvalidScenario("Expected HH:mm")
        val values = body["daysOfWeek"]
        if (values == null || !values.isArray) throw InvalidScenario("Expected 1 to 7 weekdays")
        val days =
            values
                .map { value ->
                    DayOfWeek.entries.find { it.name == value.textValue() } ?: throw InvalidScenario("Invalid weekday")
                }
        val rule = schedules.create(scenarioId, LocalTime.parse(rawTime), days)
        return ResponseEntity.created(URI.create("/schedules/${rule.id}")).body(rule.response())
    }

    /** Принимает только флаг enabled для включения или отключения правила. */
    @PatchMapping("/{id}", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun toggle(
        @PathVariable id: String,
        request: HttpServletRequest,
    ): ScheduleResponse {
        val body = readJson(request)
        if (!body.isObject || body.size() != 1 || body["enabled"]?.isBoolean != true) {
            throw InvalidScenario("Expected boolean enabled")
        }
        return schedules.setEnabled(id, body["enabled"].booleanValue()).response()
    }

    /** Удаляет расписание и возвращает HTTP 204. */
    @DeleteMapping("/{id}")
    fun delete(
        @PathVariable id: String,
    ): ResponseEntity<Void> {
        schedules.delete(id)
        return ResponseEntity.noContent().build()
    }
}
