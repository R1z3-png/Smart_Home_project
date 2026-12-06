package smarthome.server

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.*
import smarthome.infrastructure.*
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class ScenarioRunnerTest {
    @Test
    fun `concurrent retries share one run and failure preserves only completed actions`(@TempDir dir: Path) {
        val file = dir.resolve("runs.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val runs = SqliteRunRepository(file, devices)
        val runner = ScenarioRunner(runs, scenarios)
        val scenario = scenarios.create("Failure", listOf(
            ScenarioAction("lamp-1", DeviceUpdate(on = true)),
            ScenarioAction("speaker-1", DeviceUpdate(playback = Playback.PLAYING)),
            ScenarioAction("relay-1", DeviceUpdate(on = true))
        ))
        val key = UUID.randomUUID().toString()
        val ids = Executors.newFixedThreadPool(4).use { pool ->
            pool.invokeAll(List(8) { Callable { runs.register(scenario.id, key)!!.runId } }).map { it.get() }.toSet()
        }
        val id = ids.single()
        runner.drainQueue()
        val failed = runs.find(id)!!
        assertEquals(RunStatus.FAILED, failed.status)
        assertEquals(1, failed.completedSteps)
        assertEquals(2, failed.failedStep)
        assertEquals(failed, runs.register(scenario.id, key))
        assertTrue(devices.list().filterIsInstance<Lamp>().single().on)
        assertFalse(devices.list().filterIsInstance<Relay>().single().on)
        assertNull(runs.claimNext())
    }

    @Test
    fun `restart fails interrupted run and processes pending run`(@TempDir dir: Path) {
        val file = dir.resolve("runs.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val runs = SqliteRunRepository(file, devices)
        val morning = predefinedScenarios.first()
        val first = runs.register(morning.id, UUID.randomUUID().toString())!!
        val second = runs.register(morning.id, UUID.randomUUID().toString())!!
        assertEquals(first.runId, runs.claimNext()!!.runId)
        runs.executeStep(first.runId, 0, morning.actions.first(), false)
        val reopened = SqliteRunRepository(file, devices)
        val runner = ScenarioRunner(reopened, scenarios)
        assertEquals(RunStatus.FAILED, reopened.find(first.runId)!!.status)
        assertEquals(1, reopened.find(first.runId)!!.completedSteps)
        assertEquals(RunStatus.PENDING, reopened.find(second.runId)!!.status)
        runner.drainQueue()
        assertEquals(RunStatus.SUCCEEDED, reopened.find(second.runId)!!.status)
        assertEquals(Playback.PLAYING, devices.list().filterIsInstance<Speaker>().single().playback)
    }
}
