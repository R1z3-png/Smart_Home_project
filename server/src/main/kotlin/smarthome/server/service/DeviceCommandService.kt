package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.adapter.DeviceCommandResult
import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.InvalidDeviceState

/** Общий путь выполнения ручной команды и шага сценария. */
@Service
class DeviceCommandService(
    private val adapters: DeviceAdapterRegistry,
) {
    /** Проверяет, что адаптер изменил только состояние и сохранил идентификатор, тип, имя и комнату устройства. */
    fun execute(
        device: Device,
        command: DeviceUpdate,
    ): Device {
        val adapter = adapters.forDevice(device.id)
        return when (val result = adapter.execute(device, command)) {
            DeviceCommandResult.InvalidState -> throw InvalidDeviceState()
            is DeviceCommandResult.Success -> {
                val updated = result.device
                check(updated.id == device.id && updated::class == device::class)
                check(updated.name == device.name && updated.roomId == device.roomId)
                updated
            }
        }
    }
}
