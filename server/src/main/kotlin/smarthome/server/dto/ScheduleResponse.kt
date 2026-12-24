package smarthome.server.dto

import smarthome.domain.schedule.Schedule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

/** DTO задаёт формат расписания для клиента независимо от представления времени и дней недели в SQLite. */
data class ScheduleResponse(
    val id: String,
    val scenarioId: String,
    val time: LocalTime,
    val daysOfWeek: Set<DayOfWeek>,
    val enabled: Boolean,
    val nextRunAt: Instant?,
    val lastRunId: String?,
    val timeZone: String,
)

internal fun Schedule.response() = ScheduleResponse(id, scenarioId, time, daysOfWeek, enabled, nextRunAt, lastRunId, timeZone)
