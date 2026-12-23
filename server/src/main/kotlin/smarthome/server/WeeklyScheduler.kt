package smarthome.server

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.domain.repository.ScheduleRepository

@Component
class WeeklyScheduler(
    private val schedules: ScheduleRepository,
) {
    init {
        schedules.advanceDue(skipMissed = true)
    }

    @Scheduled(fixedDelay = 1000)
    fun enqueueDue() = schedules.advanceDue()
}
