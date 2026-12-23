package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.Device
import smarthome.domain.DeviceUpdate
import smarthome.domain.repository.DeviceRepository

data class LocatedDevice(
    val device: Device,
    val roomName: String,
)

fun interface DeviceChanges {
    fun change(action: () -> Device): Device
}

@Service
class DeviceService(
    private val devices: DeviceRepository,
    private val commands: DeviceCommandService,
    private val changes: DeviceChanges,
) {
    fun list(): List<LocatedDevice> {
        val rooms = devices.roomNames()
        return devices.list().map { LocatedDevice(it, rooms.getValue(it.roomId)) }
    }

    fun updateState(
        id: String,
        patch: DeviceUpdate,
    ): LocatedDevice {
        val updated = changes.change { devices.updateState(id) { commands.execute(it, patch) } ?: throw UnknownDevice() }
        return LocatedDevice(updated, devices.roomNames().getValue(updated.roomId))
    }
}
