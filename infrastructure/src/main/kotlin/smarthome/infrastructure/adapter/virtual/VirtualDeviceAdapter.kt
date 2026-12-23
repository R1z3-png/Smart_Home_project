package smarthome.infrastructure.adapter.virtual

import smarthome.domain.Device
import smarthome.domain.DeviceUpdate
import smarthome.domain.InvalidDeviceState
import smarthome.domain.adapter.DeviceAdapter
import smarthome.domain.adapter.DeviceCommandResult

class VirtualDeviceAdapter : DeviceAdapter {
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
