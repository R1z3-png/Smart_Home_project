package smarthome.server.service

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import smarthome.domain.InvalidDeviceState
import smarthome.domain.InvalidScenario
import smarthome.domain.RunStatus
import smarthome.domain.ScenarioRun
import smarthome.domain.repository.RunRepository
import java.time.Instant
import java.util.UUID

@Service
class ScenarioRunService(
    private val runs: RunRepository,
    private val commands: DeviceCommandService,
    private val changes: DeviceChanges,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun register(
        id: String,
        requestId: UUID,
        runAt: Instant?,
    ) = runs.register(id, requestId.toString(), runAt) ?: throw UnknownScenario()

    fun find(id: String) = runs.find(id) ?: throw UnknownRun()

    fun cancel(id: String): ScenarioRun {
        val run = runs.cancel(id) ?: throw UnknownRun()
        if (run.status != RunStatus.CANCELLED) throw RunNotCancellable()
        return run
    }

    fun recoverInterrupted() {
        runs.recoverInterrupted()
    }

    fun drainQueue() {
        while (!Thread.currentThread().isInterrupted) {
            val run = runs.claimNext() ?: return
            try {
                val actions = runs.actions(run.runId)
                check(actions.isNotEmpty())
                for ((index, action) in actions.withIndex()) {
                    changes.change {
                        runs.commitStep(run.runId, index, action.deviceId, index == actions.lastIndex) { device ->
                            commands.execute(device, action.state)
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
