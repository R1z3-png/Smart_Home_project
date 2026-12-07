package smarthome.domain

import java.time.Instant

enum class RunStatus { PENDING, RUNNING, SUCCEEDED, FAILED, CANCELLED, MISSED }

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
