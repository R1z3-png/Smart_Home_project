package smarthome.server.service

import org.springframework.stereotype.Service
import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.repository.DeviceRepository

/** Объединяет состояние устройства с названием комнаты для выдачи клиенту. */
data class LocatedDevice(
    val device: Device,
    val roomName: String,
)

/** Позволяет согласовать изменение состояния с уведомлением подписчиков. */
fun interface DeviceChanges {
    fun change(action: () -> Device): Device
}

/** Координирует получение устройств и ручное управление ими. */
@Service
class DeviceService(
    private val devices: DeviceRepository,
    private val commands: DeviceCommandService,
    private val changes: DeviceChanges,
) {
    /** Загружает названия комнат один раз для всего списка. */
    fun list(): List<LocatedDevice> {
        val rooms = devices.roomNames()
        return devices.list().map { LocatedDevice(it, rooms.getValue(it.roomId)) }
    }

    /** Выполняет команду над актуальным состоянием и передаёт сохранённый результат для публикации. */
    fun updateState(
        id: String,
        patch: DeviceUpdate,
    ): LocatedDevice {
        val updated = changes.change { devices.updateState(id) { commands.execute(it, patch) } ?: throw UnknownDevice() }
        return LocatedDevice(updated, devices.roomNames().getValue(updated.roomId))
    }
}
