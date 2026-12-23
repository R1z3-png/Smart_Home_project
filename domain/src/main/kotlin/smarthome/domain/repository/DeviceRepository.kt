package smarthome.domain.repository

import smarthome.domain.DeviceUpdate
import smarthome.domain.VirtualDevice

interface DeviceRepository {
    fun roomNames(): Map<String, String>

    fun list(): List<VirtualDevice>

    fun updateState(
        id: String,
        patch: DeviceUpdate,
    ): VirtualDevice?
}
