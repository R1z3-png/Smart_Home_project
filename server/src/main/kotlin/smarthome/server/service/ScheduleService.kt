package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.repository.ScheduleRepository
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.schedule.Schedule
import java.time.DayOfWeek
import java.time.LocalTime

/** Управляет недельными правилами и их срабатыванием в фоне. */
@Service
class ScheduleService(
    private val schedules: ScheduleRepository,
) {
    /** Получает все расписания, включая отключённые. */
    fun list() = schedules.list()

    /** Ищет отдельное правило по ID. */
    fun find(id: String) = schedules.find(id) ?: throw UnknownSchedule()

    /** Проверяет точность времени и уникальность дней недели перед записью правила. */
    fun create(
        scenarioId: String,
        time: LocalTime,
        days: List<DayOfWeek>,
    ): Schedule {
        if (scenarioId.isBlank()) throw InvalidScenario("Expected scenarioId")
        if (time.second != 0 || time.nano != 0) throw InvalidScenario("Expected HH:mm")
        if (days.size !in 1..7) throw InvalidScenario("Expected 1 to 7 weekdays")
        val unique = days.toSet()
        if (days.size != unique.size) throw InvalidScenario("Duplicate weekday")
        return schedules.create(scenarioId, time, unique) ?: throw UnknownScenario()
    }

    /** Меняет активность правила с пересчётом следующего запуска. */
    fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = schedules.setEnabled(id, enabled) ?: throw UnknownSchedule()

    /** Удаляет правило, сохраняя сам сценарий. */
    fun delete(id: String) {
        if (!schedules.delete(id)) throw UnknownSchedule()
    }

    /** При старте переносит пропущенные срабатывания на ближайшие будущие даты. */
    fun skipMissed() = schedules.advanceDue(skipMissed = true)

    /** Инициирует постановку наступивших запусков в очередь и обновление расписаний. */
    fun enqueueDue() = schedules.advanceDue()
}
