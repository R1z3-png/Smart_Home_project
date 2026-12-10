package smarthome.domain

data class ScenarioSummary(
    val id: String,
    val name: String,
    val type: ScenarioType,
)

enum class ScenarioType { USER, PREDEFINED }

enum class ActionType { DEVICE_STATE }

data class ScenarioAction(
    val deviceId: String,
    val state: DeviceUpdate,
) {
    val type = ActionType.DEVICE_STATE
}

data class Scenario(
    val id: String,
    val name: String,
    val type: ScenarioType,
    val actions: List<ScenarioAction>,
)

class PredefinedScenarioChange : RuntimeException()

class InvalidScenario(
    message: String,
) : IllegalArgumentException(message)
