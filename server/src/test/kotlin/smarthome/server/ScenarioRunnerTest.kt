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
        val runner = ScenarioRunner(runs)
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
    fun `accepted runs keep their steps through replacement deletion and restart`(@TempDir dir: Path) {
        val file = dir.resolve("runs.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val runs = SqliteRunRepository(file, devices)
        val original = listOf(
            ScenarioAction("relay-1", DeviceUpdate(on = true)),
            ScenarioAction("speaker-1", DeviceUpdate(playback = Playback.PLAYING))
        )
        val scenario = scenarios.create("Original", original)
        val first = runs.register(scenario.id, "first")!!
        val revised = listOf(original.last().copy(state = DeviceUpdate(on = true, playback = Playback.PLAYING)),
            original.first().copy(state = DeviceUpdate(on = false)))
        assertThrows(InvalidDeviceState::class.java) {
            scenarios.replace(scenario.id, "Bad", listOf(original.first(), ScenarioAction("relay-1", DeviceUpdate(volume = 10))))
        }
        assertEquals(scenario, scenarios.find(scenario.id))
        assertEquals(revised, scenarios.replace(scenario.id, "Revised", revised)!!.actions)
        val second = runs.register(scenario.id, "second")!!
        assertTrue(scenarios.delete(scenario.id))
        assertNull(scenarios.find(scenario.id))
        val reopened = SqliteRunRepository(file, devices)
        assertEquals(original, reopened.actions(first.runId))
        assertEquals(revised, reopened.actions(second.runId))
        ScenarioRunner(reopened).drainQueue()
        assertEquals(2, reopened.find(first.runId)!!.failedStep)
        assertEquals(RunStatus.SUCCEEDED, reopened.find(second.runId)!!.status)
        assertEquals(reopened.find(first.runId), reopened.register(scenario.id, "first"))
        assertNull(reopened.register(scenario.id, "new"))
    }

    @Test
    fun `upgrade snapshots legacy pending runs and preserves terminal history`(@TempDir dir: Path) {
        val file = dir.resolve("legacy.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val scenario = scenarios.create("Old", listOf(ScenarioAction("relay-1", DeviceUpdate(on = true))))
        java.sql.DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
            db.createStatement().use { sql ->
                sql.execute("""CREATE TABLE scenario_runs(id TEXT PRIMARY KEY,scenario_id TEXT REFERENCES scenarios(id),
                    request_id TEXT UNIQUE,status TEXT,completed_steps INTEGER,failed_step INTEGER,error TEXT)""")
                sql.execute("CREATE INDEX scenario_runs_status ON scenario_runs(status)")
            }
            db.prepareStatement("INSERT INTO scenario_runs VALUES (?, ?, ?, ?, ?, NULL, NULL)").use {
                for (status in listOf("PENDING", "SUCCEEDED")) {
                    it.setString(1, status)
                    it.setString(2, scenario.id)
                    it.setString(3, status)
                    it.setString(4, status)
                    it.setInt(5, if (status == "PENDING") 0 else 1)
                    it.executeUpdate()
                }
            }
        }
        val runs = SqliteRunRepository(file, devices)
        assertTrue(scenarios.delete(scenario.id))
        assertEquals(scenario.actions, runs.actions("PENDING"))
        ScenarioRunner(runs).drainQueue()
        assertTrue(devices.list().filterIsInstance<Relay>().single().on)
        assertEquals(RunStatus.SUCCEEDED, runs.find("PENDING")!!.status)
        assertEquals(1, runs.find("SUCCEEDED")!!.completedSteps)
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
        val runner = ScenarioRunner(reopened)
        assertEquals(RunStatus.FAILED, reopened.find(first.runId)!!.status)
        assertEquals(1, reopened.find(first.runId)!!.completedSteps)
        assertEquals(RunStatus.PENDING, reopened.find(second.runId)!!.status)
        runner.drainQueue()
        assertEquals(RunStatus.SUCCEEDED, reopened.find(second.runId)!!.status)
        assertEquals(Playback.PLAYING, devices.list().filterIsInstance<Speaker>().single().playback)
    }
}
