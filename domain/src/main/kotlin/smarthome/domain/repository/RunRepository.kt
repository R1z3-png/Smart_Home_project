package smarthome.domain.repository

import smarthome.domain.device.Device
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioRun
import java.time.Instant

/** Очередь запусков, снимки действий и история выполнения. */
interface RunRepository {
    /** Регистрирует запуск или возвращает существующий при повторе того же запроса. */
    fun register(
        scenarioId: String,
        requestId: String,
        runAt: Instant? = null,
    ): ScenarioRun?

    /** Читает действия, сохранённые при регистрации, в порядке выполнения. */
    fun actions(runId: String): List<ScenarioAction>

    /** Возвращает запуск по его ID или null, если записи нет. */
    fun find(id: String): ScenarioRun?

    /** Пытается отменить ожидающий отложенный запуск и возвращает фактический результат. */
    fun cancel(id: String): ScenarioRun?

    /** После перезапуска отмечает прерванные и пропущенные запуски. */
    fun recoverInterrupted(): Int

    /** Атомарно выбирает готовый запуск и переводит его в выполнение. */
    fun claimNext(): ScenarioRun?

    /** Сохраняет состояние и прогресс одной транзакцией. Преобразование должно быть локальным, без внешнего ввода-вывода. */
    fun commitStep(
        id: String,
        index: Int,
        deviceId: String,
        last: Boolean,
        transform: (Device) -> Device,
    ): Device

    /** Записывает причину ошибки и номер незавершённого шага. */
    fun fail(
        id: String,
        reason: String,
    ): Int
}
