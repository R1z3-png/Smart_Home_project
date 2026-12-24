package smarthome.server.service

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import smarthome.domain.device.InvalidDeviceState
import smarthome.domain.repository.RunRepository
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.ScenarioRun
import java.time.Instant
import java.util.UUID

/** Управляет очередью запусков и последовательным выполнением шагов. */
@Service
class ScenarioRunService(
    private val runs: RunRepository,
    private val commands: DeviceCommandService,
    private val changes: DeviceChanges,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Регистрирует запуск по requestId, чтобы повтор запроса не создал вторую задачу. */
    fun register(
        id: String,
        requestId: UUID,
        runAt: Instant?,
    ) = runs.register(id, requestId.toString(), runAt) ?: throw UnknownScenario()

    /** Ищет конкретный запуск по его ID. */
    fun find(id: String) = runs.find(id) ?: throw UnknownRun()

    /** Проверяет результат отмены и различает отсутствующий запуск и недопустимую отмену. */
    fun cancel(id: String): ScenarioRun {
        val run = runs.cancel(id) ?: throw UnknownRun()
        if (run.status != RunStatus.CANCELLED) throw RunNotCancellable()
        return run
    }

    /** После перезапуска отмечает прерванные и пропущенные запуски. */
    fun recoverInterrupted() {
        runs.recoverInterrupted()
    }

    /** Берёт запуски из очереди и выполняет сохранённые шаги по порядку до завершения или ошибки. */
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
