package smarthome.domain.repository

import smarthome.domain.Schedule
import java.time.DayOfWeek
import java.time.LocalTime

interface ScheduleRepository {
    fun create(
        scenarioId: String,
        time: LocalTime,
        days: Set<DayOfWeek>,
    ): Schedule?

    fun list(): List<Schedule>

    fun find(id: String): Schedule?

    fun setEnabled(
        id: String,
        enabled: Boolean,
    ): Schedule?

    fun delete(id: String): Boolean

    /** Enqueues each due run and advances its schedule atomically. */
    fun advanceDue(skipMissed: Boolean = false)
}
