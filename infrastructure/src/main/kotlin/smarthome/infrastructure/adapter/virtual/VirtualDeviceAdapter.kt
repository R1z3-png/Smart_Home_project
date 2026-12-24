package smarthome.infrastructure.adapter.virtual

import smarthome.domain.Device
import smarthome.domain.DeviceUpdate
import smarthome.domain.InvalidDeviceState
import smarthome.domain.adapter.DeviceAdapter
import smarthome.domain.adapter.DeviceCommandResult

/** Имитирует устройство в памяти. Сохранение результата остаётся за репозиторием. */
class VirtualDeviceAdapter : DeviceAdapter {
    /** Применяет правила модели к текущему состоянию и сообщает, если команда несовместима с устройством. */
    override fun execute(
        device: Device,
        command: DeviceUpdate,
    ): DeviceCommandResult =
        try {
            DeviceCommandResult.Success(command.applyTo(device))
        } catch (_: InvalidDeviceState) {
            DeviceCommandResult.InvalidState
        }
}
