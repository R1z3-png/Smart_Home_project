package smarthome.infrastructure.sqlite

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.Scenario
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioType
import smarthome.domain.scenario.predefinedScenarios
import smarthome.domain.schedule.DuplicateSchedule
import java.nio.file.Path
import java.time.Clock
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

class WeeklyScheduleTest {
    @TempDir lateinit var dir: Path

    @Test
    fun `occurrence snapshots edited steps once while another run occupies the executor`() {
        val database = SqliteDatabase.open(dir.resolve("schedule.db"))
        val devices = SqliteDeviceRepository(database)
        val scenarios = SqliteScenarioRepository(database)
        val runs = SqliteRunRepository(database, devices)
        val old = ScenarioAction("lamp-1", DeviceUpdate(brightness = 20))
        val revised = old.copy(state = DeviceUpdate(brightness = 80))
        val scenario = Scenario("morning-user", "Morning", ScenarioType.USER, listOf(old)).also(scenarios::insert)
        val busy = runs.register(scenario.id, "busy")!!
        assertEquals(busy.runId, runs.claimNext()!!.runId)
        val due = Instant.parse("2030-01-07T04:30:00Z") // Monday, 07:30 Moscow

        fun at(now: Instant) = SqliteScheduleRepository(database, runs, Clock.fixed(now, ZoneOffset.UTC))
        val before = at(due.minusMillis(1))
        val time = LocalTime.of(7, 30)
        val days = setOf(MONDAY, FRIDAY)
        val rule = before.create(scenario.id, time, days)!!
        assertEquals(due, rule.nextRunAt)
        assertThrows(DuplicateSchedule::class.java) { before.create(scenario.id, time, days.reversed().toSet()) }
        before.advanceDue()
        assertNull(before.find(rule.id)!!.lastRunId)
        scenarios.replace(scenario.copy(actions = listOf(revised)))
        val online = at(due)
        online.advanceDue()
        val registered = online.find(rule.id)!!
        assertEquals(due.plusSeconds(4 * 86400L), registered.nextRunAt)
        val id = registered.lastRunId!!
        online.advanceDue()
        assertEquals(registered, online.find(rule.id))
        assertEquals(RunStatus.PENDING, runs.find(id)!!.status)
        online.setEnabled(rule.id, false)
        val replacement = online.create(scenario.id, time, days)!!
        assertThrows(DuplicateSchedule::class.java) { online.setEnabled(rule.id, true) }
        online.delete(replacement.id)
        assertEquals(registered.nextRunAt, online.setEnabled(rule.id, true)!!.nextRunAt)
        scenarios.delete(scenario.id)
        assertTrue(online.list().isEmpty())
        assertEquals(listOf(revised), runs.actions(id))
        runs.commitStep(busy.runId, 0, old.deviceId, true) { old.state.applyTo(it) }
        assertEquals(id, runs.claimNext()!!.runId)
        assertNull(runs.claimNext())
    }

    @Test
    fun `restart skips offline occurrences and skips disabled schedules`() {
        val database = SqliteDatabase.open(dir.resolve("restart.db"))
        val devices = SqliteDeviceRepository(database)
        val runs = SqliteRunRepository(database, devices)
        val friday = Instant.parse("2030-01-11T21:05:00Z") // Saturday, 00:05 Moscow

        fun at(now: Instant) = SqliteScheduleRepository(database, runs, Clock.fixed(now, ZoneOffset.UTC))
        val online = at(friday.minusSeconds(1))
        val time = LocalTime.of(0, 5)
        val scenarioId = predefinedScenarios.first().id
        val rule = online.create(scenarioId, time, setOf(SATURDAY))!!
        assertEquals(friday, rule.nextRunAt)
        val disabled = online.create(scenarioId, time, setOf(SUNDAY))!!
        online.setEnabled(disabled.id, false)
        val restarted = at(friday.plus(Duration.ofDays(14)))
        restarted.advanceDue(skipMissed = true)
        restarted.advanceDue()
        assertNull(runs.claimNext())
        assertEquals(friday.plus(Duration.ofDays(21)), restarted.find(rule.id)!!.nextRunAt)
        assertNull(restarted.find(disabled.id)!!.nextRunAt)
        assertEquals(friday.plus(Duration.ofDays(15)), restarted.setEnabled(disabled.id, true)!!.nextRunAt)
    }
}
