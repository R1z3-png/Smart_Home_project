package smarthome.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.InvalidDeviceState
import smarthome.domain.device.Lamp
import smarthome.domain.device.Playback
import smarthome.domain.device.Relay
import smarthome.domain.device.Speaker
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.predefinedScenarios
import smarthome.infrastructure.adapter.virtual.VirtualDeviceAdapter
import smarthome.infrastructure.sqlite.SqliteDatabase
import smarthome.infrastructure.sqlite.SqliteDeviceRepository
import smarthome.infrastructure.sqlite.SqliteRunRepository
import smarthome.infrastructure.sqlite.SqliteScenarioRepository
import smarthome.server.scheduler.ScenarioRunner
import smarthome.server.service.DeviceAdapterRegistry
import smarthome.server.service.DeviceCommandService
import smarthome.server.service.ScenarioRunService
import smarthome.server.service.ScenarioService
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class ScenarioRunnerTest {
    private val commands = DeviceCommandService(DeviceAdapterRegistry(VirtualDeviceAdapter()))

    @Test
    fun `delayed launches use frozen steps, respect due times and recover missed launches`(
        @TempDir dir: Path,
    ) {
        val database = SqliteDatabase.open(dir.resolve("delayed.db"))
        val devices = SqliteDeviceRepository(database)
        val scenarios = SqliteScenarioRepository(database)
        val now = Instant.parse("2030-01-01T10:00:00Z")

        fun at(time: Instant) = SqliteRunRepository(database, devices, Clock.fixed(time, ZoneOffset.UTC))
        val runs = at(now)
        val scenario = ScenarioService(scenarios).create("Evening", listOf(ScenarioAction("relay-1", DeviceUpdate(on = true))))
        val due = now.plusSeconds(60)
        val first = runs.register(scenario.id, "delayed", due)!!
        val cancelled = runs.register(scenario.id, "cancel", due)!!
        val later = runs.register(scenario.id, "later", due.plusSeconds(60))!!
        assertEquals(RunStatus.CANCELLED, runs.cancel(cancelled.runId)!!.status)
        assertThrows(InvalidScenario::class.java) { runs.register(scenario.id, "delayed", due.plusSeconds(1)) }
        assertThrows(InvalidScenario::class.java) { runs.register(scenario.id, "past", now) }
        val immediate = runs.register(predefinedScenarios.first().id, "now")!!
        assertEquals(immediate.runId, runs.claimNext()!!.runId)
        ScenarioService(scenarios).replace(scenario.id, "Edited", listOf(ScenarioAction("relay-1", DeviceUpdate(on = false))))
        scenarios.delete(scenario.id)
        val before = at(due.minusMillis(1))
        before.recoverInterrupted()
        assertNull(before.claimNext())
        val online = at(due)
        val claimed = online.claimNext()!!
        assertEquals(first.runId, claimed.runId)
        assertEquals(RunStatus.RUNNING, online.cancel(first.runId)!!.status)
        val step = online.actions(first.runId).single()
        online.commitStep(first.runId, 0, step.deviceId, true) { commands.execute(it, step.state) }
        assertTrue(
            devices
                .list()
                .filterIsInstance<Relay>()
                .single()
                .on,
        )
        val restarted = at(due.plusSeconds(61))
        restarted.recoverInterrupted()
        assertEquals(RunStatus.MISSED, restarted.find(later.runId)!!.status)
        assertEquals(RunStatus.CANCELLED, restarted.find(cancelled.runId)!!.status)
        assertEquals(RunStatus.SUCCEEDED, restarted.register(scenario.id, "delayed", due)!!.status)
        assertNull(restarted.claimNext())
    }

    @Test
    fun `concurrent retries share one run and failure preserves only completed actions`(
        @TempDir dir: Path,
    ) {
        val database = SqliteDatabase.open(dir.resolve("runs.db"))
        val devices = SqliteDeviceRepository(database)
        val scenarios = SqliteScenarioRepository(database)
        val runs = SqliteRunRepository(database, devices)
        val runner = ScenarioRunner(ScenarioRunService(runs, commands) { action -> action() })
        val scenario =
            ScenarioService(scenarios).create(
                "Failure",
                listOf(
                    ScenarioAction("lamp-1", DeviceUpdate(on = true)),
                    ScenarioAction("speaker-1", DeviceUpdate(playback = Playback.PLAYING)),
                    ScenarioAction("relay-1", DeviceUpdate(on = true)),
                ),
            )
        val key = UUID.randomUUID().toString()
        val ids =
            Executors.newFixedThreadPool(4).use { pool ->
                pool.invokeAll(List(8) { Callable { runs.register(scenario.id, key)!!.runId } }).map { it.get() }.toSet()
            }
        val id = ids.single()
        runner.drainQueue()
        val failed = runs.find(id)!!
        assertEquals(RunStatus.FAILED, failed.status)
        assertEquals(1, failed.completedSteps)
        assertEquals(2, failed.failedStep)
        assertEquals(failed, runs.register(scenario.id, key))
        assertTrue(
            devices
                .list()
                .filterIsInstance<Lamp>()
                .single()
                .on,
        )
        assertFalse(
            devices
                .list()
                .filterIsInstance<Relay>()
                .single()
                .on,
        )
        assertNull(runs.claimNext())
    }

    @Test
    fun `accepted runs keep their steps through replacement deletion and restart`(
        @TempDir dir: Path,
    ) {
        val database = SqliteDatabase.open(dir.resolve("runs.db"))
        val devices = SqliteDeviceRepository(database)
        val scenarios = SqliteScenarioRepository(database)
        val runs = SqliteRunRepository(database, devices)
        val original =
            listOf(
                ScenarioAction("relay-1", DeviceUpdate(on = true)),
                ScenarioAction("speaker-1", DeviceUpdate(playback = Playback.PLAYING)),
            )
        val scenario = ScenarioService(scenarios).create("Original", original)
        val first = runs.register(scenario.id, "first")!!
        val revised =
            listOf(
                original.last().copy(state = DeviceUpdate(on = true, playback = Playback.PLAYING)),
                original.first().copy(state = DeviceUpdate(on = false)),
            )
        assertThrows(InvalidDeviceState::class.java) {
            ScenarioService(
                scenarios,
            ).replace(scenario.id, "Bad", listOf(original.first(), ScenarioAction("relay-1", DeviceUpdate(volume = 10))))
        }
        assertEquals(scenario, scenarios.find(scenario.id))
        assertEquals(revised, ScenarioService(scenarios).replace(scenario.id, "Revised", revised).actions)
        val second = runs.register(scenario.id, "second")!!
        assertTrue(scenarios.delete(scenario.id))
        assertNull(scenarios.find(scenario.id))
        val reopened = SqliteRunRepository(database, devices)
        assertEquals(original, reopened.actions(first.runId))
        assertEquals(revised, reopened.actions(second.runId))
        ScenarioRunner(ScenarioRunService(reopened, commands) { action -> action() }).drainQueue()
        assertEquals(2, reopened.find(first.runId)!!.failedStep)
        assertEquals(RunStatus.SUCCEEDED, reopened.find(second.runId)!!.status)
        assertEquals(reopened.find(first.runId), reopened.register(scenario.id, "first"))
        assertNull(reopened.register(scenario.id, "new"))
    }

    @Test
    fun `restart fails interrupted run and processes pending run`(
        @TempDir dir: Path,
    ) {
        val database = SqliteDatabase.open(dir.resolve("runs.db"))
        val devices = SqliteDeviceRepository(database)
        val runs = SqliteRunRepository(database, devices)
        val morning = predefinedScenarios.first()
        val first = runs.register(morning.id, UUID.randomUUID().toString())!!
        val second = runs.register(morning.id, UUID.randomUUID().toString())!!
        assertEquals(first.runId, runs.claimNext()!!.runId)
        val step = morning.actions.first()
        runs.commitStep(first.runId, 0, step.deviceId, false) { commands.execute(it, step.state) }
        val reopened = SqliteRunRepository(database, devices)
        val runner = ScenarioRunner(ScenarioRunService(reopened, commands) { action -> action() })
        assertEquals(RunStatus.FAILED, reopened.find(first.runId)!!.status)
        assertEquals(1, reopened.find(first.runId)!!.completedSteps)
        assertEquals(RunStatus.PENDING, reopened.find(second.runId)!!.status)
        runner.drainQueue()
        assertEquals(RunStatus.SUCCEEDED, reopened.find(second.runId)!!.status)
        assertEquals(
            Playback.PLAYING,
            devices
                .list()
                .filterIsInstance<Speaker>()
                .single()
                .playback,
        )
    }
}
