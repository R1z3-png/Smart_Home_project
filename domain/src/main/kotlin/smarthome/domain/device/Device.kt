package smarthome.domain.device

/** Общие свойства устройств. ID связывает устройство с действиями сценария независимо от способа подключения. */
sealed interface Device {
    val id: String
    val name: String
    val roomId: String
    val on: Boolean
}
