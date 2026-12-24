package smarthome.domain.scenario

import java.time.Instant

/** Состояние отдельного запуска от постановки в очередь до завершения, отмены или пропуска. */
enum class RunStatus { PENDING, RUNNING, SUCCEEDED, FAILED, CANCELLED, MISSED }

/** Прогресс выполнения сценария. runId обозначает запуск, requestId позволяет распознать повтор запроса. */
data class ScenarioRun(
    val runId: String,
    val scenarioId: String,
    val requestId: String,
    val status: RunStatus,
    val completedSteps: Int = 0,
    val failedStep: Int? = null,
    val error: String? = null,
    val runAt: Instant? = null,
)
