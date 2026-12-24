package smarthome.server.dto

import com.fasterxml.jackson.annotation.JsonInclude
import smarthome.domain.device.Playback
import smarthome.domain.scenario.ActionType
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.Scenario
import smarthome.domain.scenario.ScenarioRun
import smarthome.domain.scenario.ScenarioSummary
import smarthome.domain.scenario.ScenarioType
import java.time.Instant

/** DTO для списка сценариев. Ниже описаны полный сценарий, действия и состояние отдельного запуска. */
data class ScenarioSummaryResponse(
    val id: String,
    val name: String,
    val type: ScenarioType,
)

data class ScenarioResponse(
    val id: String,
    val name: String,
    val type: ScenarioType,
    val actions: List<ScenarioActionResponse>,
)

data class ScenarioActionResponse(
    val type: ActionType,
    val deviceId: String,
    val state: DeviceUpdateResponse,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class DeviceUpdateResponse(
    val on: Boolean?,
    val brightness: Int?,
    val volume: Int?,
    val playback: Playback?,
)

data class ScenarioRunResponse(
    val runId: String,
    val scenarioId: String,
    val requestId: String,
    val status: RunStatus,
    val completedSteps: Int,
    val failedStep: Int?,
    val error: String?,
    val runAt: Instant?,
)

internal fun ScenarioSummary.response() = ScenarioSummaryResponse(id, name, type)

internal fun Scenario.response() =
    ScenarioResponse(
        id,
        name,
        type,
        actions.map { action ->
            val state = action.state
            ScenarioActionResponse(
                action.type,
                action.deviceId,
                DeviceUpdateResponse(state.on, state.brightness, state.volume, state.playback),
            )
        },
    )

internal fun ScenarioRun.response() = ScenarioRunResponse(runId, scenarioId, requestId, status, completedSteps, failedStep, error, runAt)
