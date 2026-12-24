package smarthome.domain.schedule

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Часовой пояс для расчёта местного времени расписаний. */
val homeZone: ZoneId = ZoneId.of("Europe/Moscow")

/** Недельное правило запуска сценария. У отключённого правила нет следующего срабатывания. */
data class Schedule(
    val id: String,
    val scenarioId: String,
    val time: LocalTime,
    val daysOfWeek: Set<DayOfWeek>,
    val enabled: Boolean,
    val nextRunAt: Instant?,
    val lastRunId: String?,
    val timeZone: String = homeZone.id,
)

/** Возвращает ближайшее срабатывание строго после указанного момента в выбранном часовом поясе. */
fun nextOccurrence(
    after: Instant,
    time: LocalTime,
    days: Set<DayOfWeek>,
    zone: ZoneId = homeZone,
): Instant {
    require(days.isNotEmpty())
    require(time.second == 0 && time.nano == 0)
    val today = after.atZone(zone).toLocalDate()
    for (offset in 0L..7L) {
        val date = today.plusDays(offset)
        val candidate = date.atTime(time).atZone(zone).toInstant()
        if (date.dayOfWeek in days && candidate > after) return candidate
    }
    error("No occurrence in a full week")
}

/** Попытка создать или включить второе активное правило с теми же сценарием, временем и днями. */
class DuplicateSchedule : RuntimeException()
