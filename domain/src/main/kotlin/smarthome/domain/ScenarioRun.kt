package smarthome.domain

enum class RunStatus { PENDING, RUNNING, SUCCEEDED, FAILED }

data class ScenarioRun(
    val runId: String,
    val scenarioId: String,
    val requestId: String,
    val status: RunStatus,
    val completedSteps: Int = 0,
    val failedStep: Int? = null,
    val error: String? = null,
)
