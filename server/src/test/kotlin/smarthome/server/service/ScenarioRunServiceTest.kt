package smarthome.server.service

import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import smarthome.domain.device.Device
import smarthome.domain.repository.RunRepository
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioRun
import smarthome.infrastructure.adapter.virtual.VirtualDeviceAdapter
import java.time.Instant

class ScenarioRunServiceTest {
    private val commands = DeviceCommandService(DeviceAdapterRegistry(VirtualDeviceAdapter()))
    private val runs =
        object : RunRepository {
            override fun cancel(id: String) = if (id == "running") ScenarioRun(id, "id", "request", RunStatus.RUNNING) else null

            override fun register(
                scenarioId: String,
                requestId: String,
                runAt: Instant?,
            ): ScenarioRun? = null

            override fun find(id: String): ScenarioRun? = error("Unexpected read")

            override fun actions(runId: String): List<ScenarioAction> = error("Unexpected read")

            override fun claimNext(): ScenarioRun? = error("Unexpected claim")

            override fun recoverInterrupted(): Int = error("Unexpected recovery")

            override fun commitStep(
                id: String,
                index: Int,
                deviceId: String,
                last: Boolean,
                transform: (Device) -> Device,
            ): Device = error("Unexpected step")

            override fun fail(
                id: String,
                reason: String,
            ): Int = error("Unexpected failure")
        }
    private val service = ScenarioRunService(runs, commands) { error("Unexpected change") }

    @Test
    fun `running scenario cannot be cancelled`() {
        assertThrows(RunNotCancellable::class.java) { service.cancel("running") }
    }

    @Test
    fun `missing run reports a distinct error`() {
        assertThrows(UnknownRun::class.java) { service.cancel("missing") }
    }
}
