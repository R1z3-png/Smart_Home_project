package smarthome.domain.repository

import smarthome.domain.schedule.Schedule
import java.time.DayOfWeek
import java.time.LocalTime

/** Хранение недельных правил и регистрация запусков при наступлении заданного времени. */
interface ScheduleRepository {
    /** Создаёт правило для существующего сценария или возвращает null, если сценарий отсутствует. */
    fun create(
        scenarioId: String,
        time: LocalTime,
        days: Set<DayOfWeek>,
    ): Schedule?

    /** Возвращает все правила, включая отключённые. */
    fun list(): List<Schedule>

    /** Ищет правило по его идентификатору. */
    fun find(id: String): Schedule?

    /** При включении пересчитывает время следующего запуска, при отключении очищает его. */
    fun setEnabled(
        id: String,
        enabled: Boolean,
    ): Schedule?

    /** Удаляет правило, сохраняя исходный сценарий. */
    fun delete(id: String): Boolean

    /** Согласованно обновляет расписание и очередь. При skipMissed пропускает прошедшие срабатывания. */
    fun advanceDue(skipMissed: Boolean = false)
}
