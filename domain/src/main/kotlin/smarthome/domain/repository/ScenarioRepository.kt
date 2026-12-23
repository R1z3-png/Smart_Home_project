package smarthome.domain.repository

import smarthome.domain.Scenario
import smarthome.domain.ScenarioAction
import smarthome.domain.ScenarioSummary

interface ScenarioRepository {
    fun create(
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario

    fun replace(
        id: String,
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario?

    fun delete(id: String): Boolean

    fun list(): List<ScenarioSummary>

    fun find(id: String): Scenario?
}
