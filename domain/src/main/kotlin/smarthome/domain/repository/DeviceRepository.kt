package smarthome.domain.repository

import smarthome.domain.Device

interface DeviceRepository {
    fun roomNames(): Map<String, String>

    fun list(): List<Device>

    /** Runs the local transform on the latest state inside a write transaction. No external I/O. */
    fun updateState(
        id: String,
        transform: (Device) -> Device,
    ): Device?
}
