package smarthome.server.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.server.service.ScheduleService

/** При старте переносит просроченные срабатывания на будущие даты, затем проверяет расписания с паузой в одну секунду. */
@Component
class WeeklyScheduler(
    private val schedules: ScheduleService,
) {
    init {
        schedules.skipMissed()
    }

    @Scheduled(fixedDelay = 1000)
    fun enqueueDue() = schedules.enqueueDue()
}
