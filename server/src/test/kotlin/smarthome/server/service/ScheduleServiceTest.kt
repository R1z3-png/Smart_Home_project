package smarthome.server.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import smarthome.domain.repository.ScheduleRepository
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.schedule.Schedule
import java.time.DayOfWeek
import java.time.LocalTime

class ScheduleServiceTest {
    private val schedules =
        object : ScheduleRepository {
            val advances = mutableListOf<Boolean>()

            override fun advanceDue(skipMissed: Boolean) {
                advances.add(skipMissed)
            }

            override fun create(
                scenarioId: String,
                time: LocalTime,
                days: Set<DayOfWeek>,
            ): Schedule? = null

            override fun find(id: String): Schedule? = error("Unexpected read")

            override fun list(): List<Schedule> = error("Unexpected read")

            override fun setEnabled(
                id: String,
                enabled: Boolean,
            ): Schedule? = error("Unexpected change")

            override fun delete(id: String): Boolean = error("Unexpected delete")
        }
    private val service = ScheduleService(schedules)

    @Test
    fun `duplicate weekdays are rejected`() {
        val days = listOf(DayOfWeek.MONDAY, DayOfWeek.MONDAY)
        assertThrows(InvalidScenario::class.java) { service.create("id", LocalTime.NOON, days) }
    }

    @Test
    fun `startup skips missed runs before regular processing`() {
        service.skipMissed()
        service.enqueueDue()
        assertEquals(listOf(true, false), schedules.advances)
    }
}
