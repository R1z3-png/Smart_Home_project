package smarthome.infrastructure.adapter.virtual

import smarthome.domain.adapter.DeviceAdapter
import smarthome.domain.adapter.DeviceCommandResult
import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.InvalidDeviceState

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
