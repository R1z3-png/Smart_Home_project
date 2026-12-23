package smarthome.domain.repository

import smarthome.domain.Device
import smarthome.domain.ScenarioAction
import smarthome.domain.ScenarioRun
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

    /** Computes the local state and commits it with run progress. The transform must not perform I/O. */
    fun commitStep(
        id: String,
        index: Int,
        deviceId: String,
        last: Boolean,
        transform: (Device) -> Device,
    ): Device

    fun fail(
        id: String,
        reason: String,
    ): Int
}
