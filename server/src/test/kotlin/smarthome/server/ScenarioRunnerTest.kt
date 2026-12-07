package smarthome.server

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.*
import smarthome.infrastructure.*
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class ScenarioRunnerTest {
    @Test
    fun `delayed launches use frozen steps, respect due times and recover missed launches`(@TempDir dir: Path) {
        val file = dir.resolve("delayed.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val now = Instant.parse("2030-01-01T10:00:00Z")
        fun at(time: Instant) = SqliteRunRepository(file, devices, Clock.fixed(time, ZoneOffset.UTC))
        val runs = at(now)
        val scenario = scenarios.create("Evening", listOf(ScenarioAction("relay-1", DeviceUpdate(on = true))))
        val due = now.plusSeconds(60)
        val first = runs.register(scenario.id, "delayed", due)!!
        val cancelled = runs.register(scenario.id, "cancel", due)!!
        val later = runs.register(scenario.id, "later", due.plusSeconds(60))!!
        assertEquals(RunStatus.CANCELLED, runs.cancel(cancelled.runId)!!.status)
        assertThrows(InvalidScenario::class.java) { runs.register(scenario.id, "delayed", due.plusSeconds(1)) }
        assertThrows(InvalidScenario::class.java) { runs.register(scenario.id, "past", now) }
        val immediate = runs.register(predefinedScenarios.first().id, "now")!!
        assertEquals(immediate.runId, runs.claimNext()!!.runId)
        scenarios.replace(scenario.id, "Edited", listOf(ScenarioAction("relay-1", DeviceUpdate(on = false))))
        scenarios.delete(scenario.id)
        val before = at(due.minusMillis(1))
        before.recoverInterrupted()
        assertNull(before.claimNext())
        val online = at(due)
        val claimed = online.claimNext()!!
        assertEquals(first.runId, claimed.runId)
        assertEquals(RunStatus.RUNNING, online.cancel(first.runId)!!.status)
        online.executeStep(first.runId, 0, online.actions(first.runId).single(), true)
        assertTrue(devices.list().filterIsInstance<Relay>().single().on)
        val restarted = at(due.plusSeconds(61))
        restarted.recoverInterrupted()
        assertEquals(RunStatus.MISSED, restarted.find(later.runId)!!.status)
        assertEquals(RunStatus.CANCELLED, restarted.find(cancelled.runId)!!.status)
        assertEquals(RunStatus.SUCCEEDED, restarted.register(scenario.id, "delayed", due)!!.status)
        assertNull(restarted.claimNext())
    }

    @Test
    fun `upgrade retains snapshots even for deleted scenarios`(@TempDir dir: Path) {
        val file = dir.resolve("snapshot.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val runs = SqliteRunRepository(file, devices)
        val scenario = scenarios.create("Deleted", listOf(ScenarioAction("lamp-1", DeviceUpdate(on = true))))
        val accepted = runs.register(scenario.id, "old")!!
        scenarios.delete(scenario.id)
        java.sql.DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
            db.createStatement().use { it.execute("ALTER TABLE scenario_runs DROP COLUMN run_at_ms") }
        }
        val upgraded = SqliteRunRepository(file, devices)
        assertEquals(accepted, upgraded.find(accepted.runId))
        assertEquals(scenario.actions, upgraded.actions(accepted.runId))
    }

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
