package smarthome.server

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.domain.InvalidDeviceState
import smarthome.domain.InvalidScenario
import smarthome.infrastructure.SqliteRunRepository

@Component
class ScenarioRunner(
    private val runs: SqliteRunRepository,
    private val events: DeviceEvents? = null,
    private val devices: smarthome.infrastructure.SqliteDeviceRepository? = null,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    init {
        runs.recoverInterrupted()
    }

    @Scheduled(fixedDelay = 100)
    fun drainQueue() {
        while (!Thread.currentThread().isInterrupted) {
            val run = runs.claimNext() ?: return
            try {
                val actions = runs.actions(run.runId)
                check(actions.isNotEmpty())
                for ((index, action) in actions.withIndex()) {
                    if (events == null || devices == null) {
                        runs.executeStep(run.runId, index, action, index == actions.lastIndex)
                    } else {
                        events.change {
                            runs.executeStep(run.runId, index, action, index == actions.lastIndex)
                            Unit to devices.list().first { it.id == action.deviceId }
                        }
                    }
                }
            } catch (error: Exception) {
                val reason =
                    when (error) {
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
