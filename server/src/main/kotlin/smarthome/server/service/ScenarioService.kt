package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.repository.ScenarioRepository
import smarthome.domain.scenario.Scenario
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioType
import java.util.UUID

/** Управляет определениями сценариев независимо от HTTP и реализации хранилища. */
@Service
class ScenarioService(
    private val scenarios: ScenarioRepository,
) {
    /** Получает краткие описания сценариев. */
    fun list() = scenarios.list()

    /** Загружает сценарий с его действиями или сообщает об отсутствии. */
    fun find(id: String) = scenarios.find(id) ?: throw UnknownScenario()

    /** Назначает новому пользовательскому сценарию уникальный ID. */
    fun create(
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario {
        val scenario = Scenario(UUID.randomUUID().toString(), name, ScenarioType.USER, actions)
        scenarios.insert(scenario)
        return scenario
    }

    /** Сохраняет исходный ID при замене названия и шагов сценария. */
    fun replace(
        id: String,
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario {
        val scenario = Scenario(id, name, ScenarioType.USER, actions)
        if (!scenarios.replace(scenario)) throw UnknownScenario()
        return scenario
    }

    /** Сообщает об отсутствии сценария, если хранилище не удалило запись. */
    fun delete(id: String) {
        if (!scenarios.delete(id)) throw UnknownScenario()
    }
}
