package smarthome.server.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.repository.ScenarioRepository
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.scenario.Scenario
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioSummary
import smarthome.domain.scenario.ScenarioType

class ScenarioServiceTest {
    private val saved = mutableMapOf<String, Scenario>()
    private val scenarios =
        object : ScenarioRepository {
            override fun insert(scenario: Scenario) {
                saved[scenario.id] = scenario
            }

            override fun find(id: String) = saved[id]

            override fun replace(scenario: Scenario) = saved.replace(scenario.id, scenario) != null

            override fun list() = saved.values.map { ScenarioSummary(it.id, it.name, it.type) }

            override fun delete(id: String) = saved.remove(id) != null
        }
    private val service = ScenarioService(scenarios)
    private val steps = listOf(ScenarioAction("relay", DeviceUpdate(on = true)))

    @Test
    fun `new scenario is saved as user defined`() {
        val created = service.create("Morning", steps)
        assertEquals(Scenario(created.id, "Morning", ScenarioType.USER, steps), saved.values.single())
    }

    @Test
    fun `empty actions are rejected before saving`() {
        assertThrows(InvalidScenario::class.java) { service.create("Morning", emptyList()) }
        assertEquals(0, saved.size)
    }

    @Test
    fun `blank scenario name is rejected on edit`() {
        assertThrows(InvalidScenario::class.java) { service.replace("id", " ", steps) }
    }

    @Test
    fun `editing a missing scenario reports its absence`() {
        assertThrows(UnknownScenario::class.java) { service.replace("missing", "Morning", steps) }
    }
}
