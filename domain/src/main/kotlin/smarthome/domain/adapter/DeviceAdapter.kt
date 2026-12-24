package smarthome.domain.adapter

import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate

/** Контракт выполнения команды над текущим состоянием устройства. */
fun interface DeviceAdapter {
    /** Возвращает состояние после выполнения команды либо сообщает о недопустимом изменении. */
    fun execute(
        device: Device,
        command: DeviceUpdate,
    ): DeviceCommandResult
}

/** Результат команды, по которому сервис решает, можно ли сохранять изменение. */
sealed interface DeviceCommandResult {
    /** Новое состояние того же устройства. */
    data class Success(
        val device: Device,
    ) : DeviceCommandResult

    /** Команда несовместима с устройством или его состоянием. */
    data object InvalidState : DeviceCommandResult
}
