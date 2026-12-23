package smarthome.domain.repository

import smarthome.domain.ScenarioAction
import smarthome.domain.ScenarioRun
import smarthome.domain.VirtualDevice
import java.time.Instant

interface RunRepository {
    fun register(
        scenarioId: String,
        requestId: String,
        runAt: Instant? = null,
    ): ScenarioRun?

    fun actions(runId: String): List<ScenarioAction>

    fun find(id: String): ScenarioRun?

    fun cancel(id: String): ScenarioRun?

    fun recoverInterrupted(): Int

    fun claimNext(): ScenarioRun?

    /** Commits the device update and run progress together. */
    fun executeStep(
        id: String,
        index: Int,
        action: ScenarioAction,
        last: Boolean,
    ): VirtualDevice

    fun fail(
        id: String,
        reason: String,
    ): Int
}
