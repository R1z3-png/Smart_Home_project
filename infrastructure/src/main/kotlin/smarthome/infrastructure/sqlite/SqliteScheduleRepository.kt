package smarthome.infrastructure.sqlite

import smarthome.domain.DuplicateSchedule
import smarthome.domain.Schedule
import smarthome.domain.nextOccurrence
import smarthome.domain.repository.ScheduleRepository
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.SQLException
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

class SqliteScheduleRepository(
    database: SqliteDatabase,
    private val runs: SqliteRunRepository,
    private val clock: Clock = Clock.systemUTC(),
) : ScheduleRepository {
    private val url = database.url

    override fun create(
        scenarioId: String,
        time: LocalTime,
        days: Set<DayOfWeek>,
    ): Schedule? =
        writeTransaction(url) { sql ->
            val id = UUID.randomUUID().toString()
            val next = nextOccurrence(clock.instant(), time, days)
            sql.connection
                .prepareStatement(
                    """
                    INSERT INTO schedules(id,scenario_id,time,days,next_at_ms)
                    SELECT ?,id,?,?,? FROM scenarios WHERE id=?
                    """.trimIndent(),
                ).use {
                    it.setString(1, id)
                    it.setString(2, time.toString())
                    it.setString(3, days.sorted().joinToString(",") { day -> day.name })
                    it.setLong(4, next.toEpochMilli())
                    it.setString(5, scenarioId)
                    if (enforceUnique { it.executeUpdate() } == 0) return@writeTransaction null
                }
            find(sql.connection, id)
        }

    override fun list(): List<Schedule> =
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql.executeQuery("SELECT * FROM schedules ORDER BY rowid").use { rows ->
                    buildList { while (rows.next()) add(rows.schedule()) }
                }
            }
        }

    override fun find(id: String): Schedule? = DriverManager.getConnection(url).use { find(it, id) }

    private fun find(
        db: Connection,
        id: String,
    ): Schedule? =
        db.prepareStatement("SELECT * FROM schedules WHERE id=?").use {
            it.setString(1, id)
            it.executeQuery().use { rows -> if (rows.next()) rows.schedule() else null }
        }

    override fun setEnabled(
        id: String,
        enabled: Boolean,
    ): Schedule? =
        writeTransaction(url) { sql ->
            val rule = find(sql.connection, id) ?: return@writeTransaction null
            if (rule.enabled == enabled) return@writeTransaction rule
            val next = if (enabled) nextOccurrence(clock.instant(), rule.time, rule.daysOfWeek, ZoneId.of(rule.timeZone)) else null
            sql.connection.prepareStatement("UPDATE schedules SET next_at_ms=? WHERE id=?").use {
                it.setObject(1, next?.toEpochMilli())
                it.setString(2, id)
                enforceUnique { it.executeUpdate() }
            }
            rule.copy(enabled = enabled, nextRunAt = next)
        }

    override fun delete(id: String): Boolean =
        writeTransaction(url) { sql ->
            sql.connection.prepareStatement("DELETE FROM schedules WHERE id=?").use {
                it.setString(1, id)
                it.executeUpdate() == 1
            }
        }

    override fun advanceDue(skipMissed: Boolean) =
        writeTransaction(url) { sql ->
            val now = clock.instant()
            val due =
                sql.connection.prepareStatement("SELECT * FROM schedules WHERE next_at_ms<=? ORDER BY next_at_ms,id").use {
                    it.setLong(1, now.toEpochMilli())
                    it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.schedule()) } }
                }
            for (rule in due) {
                val lastRun =
                    if (skipMissed) {
                        rule.lastRunId
                    } else {
                        checkNotNull(runs.insertRun(sql.connection, rule.scenarioId, UUID.randomUUID().toString())).runId
                    }
                val after = if (skipMissed) now else checkNotNull(rule.nextRunAt)
                val next = nextOccurrence(after, rule.time, rule.daysOfWeek, ZoneId.of(rule.timeZone))
                sql.connection.prepareStatement("UPDATE schedules SET next_at_ms=?,last_run_id=? WHERE id=?").use {
                    it.setLong(1, next.toEpochMilli())
                    it.setString(2, lastRun)
                    it.setString(3, rule.id)
                    it.executeUpdate()
                }
            }
        }

    private fun ResultSet.schedule(): Schedule {
        val next = getLong("next_at_ms").let { if (wasNull()) null else Instant.ofEpochMilli(it) }
        return Schedule(
            getString("id"),
            getString("scenario_id"),
            LocalTime.parse(getString("time")),
            getString("days").split(",").map(DayOfWeek::valueOf).toSet(),
            next != null,
            next,
            getString("last_run_id"),
            getString("time_zone"),
        )
    }

    private fun enforceUnique(update: () -> Int): Int =
        try {
            update()
        } catch (e: SQLException) {
            if (e.message.orEmpty().contains("UNIQUE constraint failed: schedules.scenario_id, schedules.time, schedules.days")) {
                throw DuplicateSchedule()
            }
            throw e
        }
}
