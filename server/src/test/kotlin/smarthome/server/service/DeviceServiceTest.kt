package smarthome.server.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.Relay
import smarthome.domain.repository.DeviceRepository
import smarthome.infrastructure.adapter.virtual.VirtualDeviceAdapter

class DeviceServiceTest {
    private val commands = DeviceCommandService(DeviceAdapterRegistry(VirtualDeviceAdapter()))
    private val relay = Relay("relay", "Light", "hall")
    private val devices =
        object : DeviceRepository {
            override fun roomNames() = mapOf("hall" to "Hall")

            override fun list() = listOf(relay)

            override fun updateState(
                id: String,
                transform: (Device) -> Device,
            ) = if (id == relay.id) transform(relay) else null
        }

    @Test
    fun `list resolves the room name`() {
        val service = DeviceService(devices, commands) { error("Unexpected change") }
        assertEquals(LocatedDevice(relay, "Hall"), service.list().single())
    }

    @Test
    fun `change publishes the saved device`() {
        val published = mutableListOf<Device>()
        val service = DeviceService(devices, commands) { action -> action().also(published::add) }
        service.updateState(relay.id, DeviceUpdate(on = true))
        assertEquals(listOf(relay.copy(on = true)), published)
    }

    @Test
    fun `unknown device has no update to publish`() {
        val service = DeviceService(devices, commands) { action -> action().also { error("Unexpected update") } }
        assertThrows(UnknownDevice::class.java) { service.updateState("missing", DeviceUpdate(on = true)) }
    }
}
