package smarthome.server.controller

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.scenario.ScenarioAction
import smarthome.server.dto.ScenarioResponse
import smarthome.server.dto.ScenarioSummaryResponse
import smarthome.server.dto.response
import smarthome.server.parseDeviceUpdate
import smarthome.server.readJson
import smarthome.server.service.ScenarioService
import java.net.URI

/** Управляет описаниями сценариев. Запуски обслуживает ScenarioRunController. */
@RestController
@RequestMapping("/scenarios", produces = [MediaType.APPLICATION_JSON_VALUE])
class ScenarioController(
    private val scenarios: ScenarioService,
) {
    /** Возвращает краткие описания без списка действий. */
    @GetMapping
    fun list(): List<ScenarioSummaryResponse> = scenarios.list().map { it.response() }

    /** Возвращает созданный сценарий и адрес нового ресурса в заголовке Location. */
    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun create(request: HttpServletRequest): ResponseEntity<ScenarioResponse> {
        val (name, actions) = parseDefinition(request)
        val scenario = scenarios.create(name, actions)
        return ResponseEntity.created(URI.create("/scenarios/${scenario.id}")).body(scenario.response())
    }

    /** Заменяет название и весь список действий пользовательского сценария. */
    @PutMapping("/{id}", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun replace(
        @PathVariable("id") id: String,
        request: HttpServletRequest,
    ): ScenarioResponse {
        val (name, actions) = parseDefinition(request)
        return scenarios.replace(id, name, actions).response()
    }

    /** После удаления возвращает HTTP 204 без тела ответа. */
    @DeleteMapping("/{id}")
    fun delete(
        @PathVariable("id") id: String,
    ): ResponseEntity<Void> {
        scenarios.delete(id)
        return ResponseEntity.noContent().build()
    }

    /** Проверяет структуру JSON и сохраняет порядок действий, заданный клиентом. */
    private fun parseDefinition(request: HttpServletRequest): Pair<String, List<ScenarioAction>> {
        val json = readJson(request)
        if (!json.isObject || json.fieldNames().asSequence().toSet() != setOf("name", "actions")) {
            throw InvalidScenario("Expected name and actions")
        }
        val name = json["name"].textValue()
        if (name == null) throw InvalidScenario("Scenario name is required")
        val steps = json["actions"]
        if (!steps.isArray) throw InvalidScenario("At least one action is required")
        val actions =
            steps.map { step ->
                if (!step.isObject ||
                    step.fieldNames().asSequence().toSet() != setOf("type", "deviceId", "state") ||
                    step["type"].textValue() != "DEVICE_STATE"
                ) {
                    throw InvalidScenario("Invalid DEVICE_STATE action")
                }
                val deviceId = step["deviceId"].textValue()
                if (deviceId == null) throw InvalidScenario("Device id is required")
                ScenarioAction(deviceId, parseDeviceUpdate(step["state"]))
            }
        return name to actions
    }

    /** Возвращает полный сценарий с действиями. */
    @GetMapping("/{id}")
    fun read(
        @PathVariable("id") id: String,
    ): ScenarioResponse = scenarios.find(id).response()
}
