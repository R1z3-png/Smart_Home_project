package smarthome.server

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.domain.InvalidDeviceState
import smarthome.domain.InvalidScenario
import smarthome.infrastructure.SqliteRunRepository
import smarthome.infrastructure.SqliteScenarioRepository

@Component
class ScenarioRunner(private val runs: SqliteRunRepository, private val scenarios: SqliteScenarioRepository) {
    private val log = LoggerFactory.getLogger(javaClass)

    init {
        runs.recoverInterrupted()
    }

    @Scheduled(fixedDelay = 100)
    fun drainQueue() {
        while (!Thread.currentThread().isInterrupted) {
            val run = runs.claimNext() ?: return
            try {
                val actions = checkNotNull(scenarios.find(run.scenarioId)).actions
                for ((index, action) in actions.withIndex()) {
                    runs.executeStep(run.runId, index, action, index == actions.lastIndex)
                }
            } catch (error: Exception) {
                val reason = when (error) {
                    is InvalidDeviceState -> "Command incompatible with current device state"
                    is InvalidScenario -> "Device unavailable"
                    else -> "Scenario execution failed"
                }
                log.warn("Scenario run {} failed", run.runId, error)
                runs.fail(run.runId, reason)
            }
        }
    }
}
