package smarthome.domain.scenario

import smarthome.domain.device.DeviceUpdate

/** Краткое описание для списка сценариев без загрузки действий. */
data class ScenarioSummary(
    val id: String,
    val name: String,
    val type: ScenarioType,
)

/** Происхождение сценария определяет, разрешено ли пользователю его изменять. */
enum class ScenarioType { USER, PREDEFINED }

/** Вид операции шага. Сейчас поддерживается изменение состояния устройства. */
enum class ActionType {
    DEVICE_STATE,
}

/** Команда для конкретного устройства. Способ подключения выбирается при выполнении. */
data class ScenarioAction(
    val deviceId: String,
    val state: DeviceUpdate,
) {
    val type = ActionType.DEVICE_STATE
}

/** Именованный сценарий с непустой последовательностью действий в порядке выполнения. */
data class Scenario(
    val id: String,
    val name: String,
    val type: ScenarioType,
    val actions: List<ScenarioAction>,
) {
    init {
        if (name.isBlank()) throw InvalidScenario("Scenario name is required")
        if (actions.isEmpty()) throw InvalidScenario("At least one action is required")
        if (actions.any { it.deviceId.isBlank() }) throw InvalidScenario("Device id is required")
    }
}

/** Попытка изменить или удалить предустановленный сценарий. */
class PredefinedScenarioChange : RuntimeException()

/** Ошибка определения сценария или параметров его запуска. */
class InvalidScenario(
    message: String,
) : IllegalArgumentException(message)
