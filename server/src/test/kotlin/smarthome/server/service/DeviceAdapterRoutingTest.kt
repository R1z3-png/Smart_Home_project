package smarthome.server.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.adapter.DeviceAdapter
import smarthome.domain.adapter.DeviceCommandResult
import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.Lamp
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.ScenarioAction
import smarthome.infrastructure.adapter.virtual.VirtualDeviceAdapter
import smarthome.infrastructure.sqlite.SqliteDatabase
import smarthome.infrastructure.sqlite.SqliteDeviceRepository
import smarthome.infrastructure.sqlite.SqliteRunRepository
import smarthome.infrastructure.sqlite.SqliteScenarioRepository
import java.nio.file.Path

class DeviceAdapterRoutingTest(
    @TempDir dir: Path,
) {
    private val db = SqliteDatabase.open(dir.resolve("home.db"))
    private val devices = SqliteDeviceRepository(db)
    private val runs = SqliteRunRepository(db, devices)
    private val scenarios = ScenarioService(SqliteScenarioRepository(db))
    private val published = mutableListOf<Device>()
    private val events = DeviceChanges { change -> change().also(published::add) }
    private val lampId = "lamp-1"
    private val action = ScenarioAction(lampId, DeviceUpdate(on = true, brightness = 70))
    private val virtual = VirtualDeviceAdapter()

    private fun commands(adapter: DeviceAdapter) = DeviceCommandService(DeviceAdapterRegistry(virtual, mapOf(lampId to adapter)))

    @Test
    fun `same stored scenario uses the replacement adapter without editing its actions`() {
        val scenario = scenarios.create("Morning", listOf(action))
        val first = runs.register(scenario.id, "first")!!
        ScenarioRunService(runs, commands(virtual), events).drainQueue()
        assertEquals(RunStatus.SUCCEEDED, runs.find(first.runId)?.status)
        val replacement =
            DeviceAdapter { device, update ->
                assertEquals(action.state, update)
                DeviceCommandResult.Success((device as Lamp).copy(brightness = 65))
            }
        val second = runs.register(scenario.id, "second")!!
        ScenarioRunService(runs, commands(replacement), events).drainQueue()
        assertEquals(RunStatus.SUCCEEDED, runs.find(second.runId)?.status)
        assertEquals(listOf(70, 65), published.map { (it as Lamp).brightness })
        assertEquals(65, (devices.list().single { it.id == lampId } as Lamp).brightness)
        assertEquals(scenario, scenarios.find(scenario.id))
    }

    @Test
    fun `manual commands use the selected adapter and fall back to virtual for other devices`() {
        val selected = DeviceAdapter { device, _ -> DeviceCommandResult.Success((device as Lamp).copy(brightness = 25)) }
        val service = DeviceService(devices, commands(selected), events)
        service.updateState(lampId, action.state)
        service.updateState("relay-1", DeviceUpdate(on = true))
        assertEquals(25, (published.first() as Lamp).brightness)
        assertEquals(true, published.last().on)
    }

    @Test
    fun `rejected step does not advance progress or publish a device change`() {
        val scenario = scenarios.create("Morning", listOf(action))
        val run = runs.register(scenario.id, "rejected")!!
        val before = devices.list()
        val rejected = commands { _, _ -> DeviceCommandResult.InvalidState }
        ScenarioRunService(runs, rejected, events).drainQueue()
        val result = runs.find(run.runId)!!
        assertEquals(RunStatus.FAILED, result.status)
        assertEquals(0, result.completedSteps)
        assertEquals(before, devices.list())
        assertEquals(emptyList<Device>(), published)
    }

    @Test
    fun `adapter cannot replace the logical device`() {
        val invalid = commands { device, _ -> DeviceCommandResult.Success((device as Lamp).copy(id = "other")) }
        val service = DeviceService(devices, invalid, events)
        assertThrows(IllegalStateException::class.java) { service.updateState(lampId, action.state) }
    }
}
