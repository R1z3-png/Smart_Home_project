package smarthome.server

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.infrastructure.SqliteScheduleRepository

@Component
class WeeklyScheduler(
    private val schedules: SqliteScheduleRepository,
) {
    init {
        schedules.advanceDue(skipMissed = true)
    }

    @Scheduled(fixedDelay = 1000)
    fun enqueueDue() = schedules.advanceDue()
}
