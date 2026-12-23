package smarthome.server.scheduler

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import smarthome.server.service.ScenarioRunService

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
