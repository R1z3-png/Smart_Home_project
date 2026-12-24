package smarthome.domain.repository

import smarthome.domain.scenario.Scenario
import smarthome.domain.scenario.ScenarioSummary

/** Хранение определений сценариев отдельно от истории их запусков. */
interface ScenarioRepository {
    /** Сохраняет сценарий со всеми действиями. */
    fun insert(scenario: Scenario)

    /** Заменяет определение с проверкой защиты предустановленных сценариев внутри транзакции. */
    fun replace(scenario: Scenario): Boolean

    /** Удаляет пользовательский сценарий. Возвращает false, если запись отсутствует. */
    fun delete(id: String): Boolean

    /** Возвращает краткие описания без действий. */
    fun list(): List<ScenarioSummary>

    /** Загружает полное определение с упорядоченными действиями. */
    fun find(id: String): Scenario?
}
