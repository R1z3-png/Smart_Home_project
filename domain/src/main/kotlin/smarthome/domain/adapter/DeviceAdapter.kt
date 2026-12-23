package smarthome.domain.adapter

import smarthome.domain.Device
import smarthome.domain.DeviceUpdate

fun interface DeviceAdapter {
    fun execute(
        device: Device,
        command: DeviceUpdate,
    ): DeviceCommandResult
}

sealed interface DeviceCommandResult {
    data class Success(
        val device: Device,
    ) : DeviceCommandResult

    data object InvalidState : DeviceCommandResult
}
