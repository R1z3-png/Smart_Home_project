package smarthome.server.service

import smarthome.domain.adapter.DeviceAdapter

class DeviceAdapterRegistry(
    private val defaultAdapter: DeviceAdapter,
    private val bindings: Map<String, DeviceAdapter> = emptyMap(),
) {
    fun forDevice(id: String): DeviceAdapter = bindings[id] ?: defaultAdapter
}
