package smarthome.server

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import smarthome.domain.*
import smarthome.infrastructure.SqliteScenarioRepository
import java.net.URI

@RestController
@RequestMapping("/scenarios", produces = [MediaType.APPLICATION_JSON_VALUE])
class ScenarioController(private val scenarios: SqliteScenarioRepository) {
    @GetMapping
    fun list(): List<ScenarioSummary> = scenarios.list()

    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun create(request: HttpServletRequest): ResponseEntity<Map<String, Any>> {
        val (name, actions) = parseDefinition(request)
        val scenario = scenarios.create(name, actions)
        return ResponseEntity.created(URI.create("/scenarios/${scenario.id}")).body(scenario.response())
    }

    @PutMapping("/{id}", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun replace(@PathVariable("id") id: String, request: HttpServletRequest): Map<String, Any> {
        val (name, actions) = parseDefinition(request)
        return scenarios.replace(id, name, actions)?.response() ?: throw UnknownScenario()
    }

    @DeleteMapping("/{id}")
    fun delete(@PathVariable("id") id: String): ResponseEntity<Void> {
        if (!scenarios.delete(id)) throw UnknownScenario()
        return ResponseEntity.noContent().build()
    }

    @ExceptionHandler(PredefinedScenarioChange::class)
    fun forbidden() = ResponseEntity.status(403).body(ApiError("PREDEFINED_SCENARIO", "Predefined scenarios are read-only"))

    private fun parseDefinition(request: HttpServletRequest): Pair<String, List<ScenarioAction>> {
        val json = readJson(request)
        if (!json.isObject || json.fieldNames().asSequence().toSet() != setOf("name", "actions"))
            throw InvalidScenario("Expected name and actions")
        val name = json["name"].textValue()
        if (name.isNullOrBlank()) throw InvalidScenario("Scenario name is required")
        val steps = json["actions"]
        if (!steps.isArray || steps.isEmpty) throw InvalidScenario("At least one action is required")
        val actions = steps.map { step ->
            if (!step.isObject || step.fieldNames().asSequence().toSet() != setOf("type", "deviceId", "state") ||
                step["type"].textValue() != "DEVICE_STATE") throw InvalidScenario("Invalid DEVICE_STATE action")
            val deviceId = step["deviceId"].textValue()
            if (deviceId.isNullOrBlank()) throw InvalidScenario("Device id is required")
            ScenarioAction(deviceId, parseDeviceUpdate(step["state"]))
        }
        return name to actions
    }

    @GetMapping("/{id}")
    fun read(@PathVariable("id") id: String): Map<String, Any> =
        scenarios.find(id)?.response() ?: throw UnknownScenario()

    private fun Scenario.response(): Map<String, Any> = mapOf(
        "id" to id, "name" to name, "type" to type,
        "actions" to actions.map { action ->
            val patch = action.state
            val state = buildMap<String, Any> {
                patch.on?.let { put("on", it) }
                patch.brightness?.let { put("brightness", it) }
                patch.volume?.let { put("volume", it) }
                patch.playback?.let { put("playback", it) }
            }
            mapOf("type" to action.type, "deviceId" to action.deviceId, "state" to state)
        }
    )
}

class UnknownScenario : RuntimeException()
