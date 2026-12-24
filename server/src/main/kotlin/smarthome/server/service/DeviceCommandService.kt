package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.Device
import smarthome.domain.DeviceUpdate
import smarthome.domain.InvalidDeviceState
import smarthome.domain.adapter.DeviceCommandResult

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
