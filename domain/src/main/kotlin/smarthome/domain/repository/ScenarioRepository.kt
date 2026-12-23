package smarthome.domain.repository

import smarthome.domain.Scenario
import smarthome.domain.ScenarioSummary

interface ScenarioRepository {
    fun insert(scenario: Scenario)

    /** Rejects predefined scenarios inside the write transaction. */
    fun replace(scenario: Scenario): Boolean

    fun delete(id: String): Boolean

    fun list(): List<ScenarioSummary>

    fun find(id: String): Scenario?
}
