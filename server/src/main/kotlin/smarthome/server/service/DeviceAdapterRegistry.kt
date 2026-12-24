package smarthome.server.service

import smarthome.domain.adapter.DeviceAdapter

/** Выбирает адаптер по постоянному ID устройства. Без отдельной привязки используется адаптер по умолчанию. */
class DeviceAdapterRegistry(
    private val defaultAdapter: DeviceAdapter,
    private val bindings: Map<String, DeviceAdapter> = emptyMap(),
) {
    fun forDevice(id: String): DeviceAdapter = bindings[id] ?: defaultAdapter
}
