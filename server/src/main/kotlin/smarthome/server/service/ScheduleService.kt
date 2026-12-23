package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.InvalidScenario
import smarthome.domain.Schedule
import smarthome.domain.repository.ScheduleRepository
import java.time.DayOfWeek
import java.time.LocalTime

@Service
class ScheduleService(
    private val schedules: ScheduleRepository,
) {
    fun list() = schedules.list()

    fun find(id: String) = schedules.find(id) ?: throw UnknownSchedule()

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

    fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = schedules.setEnabled(id, enabled) ?: throw UnknownSchedule()

    fun delete(id: String) {
        if (!schedules.delete(id)) throw UnknownSchedule()
    }

    fun skipMissed() = schedules.advanceDue(skipMissed = true)

    fun enqueueDue() = schedules.advanceDue()
}
