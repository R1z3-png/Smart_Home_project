package smarthome.server.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import smarthome.domain.DeviceUpdate
import smarthome.domain.Relay
import smarthome.domain.VirtualDevice
import smarthome.domain.repository.DeviceRepository

class DeviceServiceTest {
    private val relay = Relay("relay", "Light", "hall")
    private val devices =
        object : DeviceRepository {
            override fun roomNames() = mapOf("hall" to "Hall")

            override fun list() = listOf(relay)

            override fun updateState(
                id: String,
                patch: DeviceUpdate,
            ) = if (id == relay.id) relay.copy(on = checkNotNull(patch.on)) else null
        }

    @Test
    fun `list resolves the room name`() {
        val service = DeviceService(devices) { error("Unexpected change") }
        assertEquals(LocatedDevice(relay, "Hall"), service.list().single())
    }

    @Test
    fun `change publishes the saved device`() {
        val published = mutableListOf<VirtualDevice>()
        val service = DeviceService(devices) { action -> action().also(published::add) }
        service.updateState(relay.id, DeviceUpdate(on = true))
        assertEquals(listOf(relay.copy(on = true)), published)
    }

    @Test
    fun `unknown device has no update to publish`() {
        val service = DeviceService(devices) { action -> action().also { error("Unexpected update") } }
        assertThrows(UnknownDevice::class.java) { service.updateState("missing", DeviceUpdate(on = true)) }
    }
}
