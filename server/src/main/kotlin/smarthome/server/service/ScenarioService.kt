package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.Scenario
import smarthome.domain.ScenarioAction
import smarthome.domain.ScenarioType
import smarthome.domain.repository.ScenarioRepository
import java.util.UUID

@Service
class ScenarioService(
    private val scenarios: ScenarioRepository,
) {
    fun list() = scenarios.list()

    fun find(id: String) = scenarios.find(id) ?: throw UnknownScenario()

    fun create(
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario {
        val scenario = Scenario(UUID.randomUUID().toString(), name, ScenarioType.USER, actions)
        scenarios.insert(scenario)
        return scenario
    }

    fun replace(
        id: String,
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario {
        val scenario = Scenario(id, name, ScenarioType.USER, actions)
        if (!scenarios.replace(scenario)) throw UnknownScenario()
        return scenario
    }

    fun delete(id: String) {
        if (!scenarios.delete(id)) throw UnknownScenario()
    }
}
