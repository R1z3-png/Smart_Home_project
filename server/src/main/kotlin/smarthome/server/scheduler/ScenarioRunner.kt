package smarthome.server.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.server.service.ScenarioRunService

/** При старте инициирует восстановление запусков, затем передаёт очередь сервису с паузой 100 мс между обработками. */
@Component
class ScenarioRunner(
    private val runs: ScenarioRunService,
) {
    init {
        runs.recoverInterrupted()
    }

    @Scheduled(fixedDelay = 100)
    fun drainQueue() = runs.drainQueue()
}
