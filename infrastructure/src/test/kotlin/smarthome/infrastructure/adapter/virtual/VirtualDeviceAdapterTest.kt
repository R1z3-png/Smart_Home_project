package smarthome.infrastructure.adapter.virtual

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import smarthome.domain.adapter.DeviceCommandResult
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.Lamp

class VirtualDeviceAdapterTest {
    private val adapter = VirtualDeviceAdapter()
    private val lamp = Lamp("lamp", "Desk", "office", on = true)

    @Test
    fun `brightness update preserves power and identity`() {
        val result = adapter.execute(lamp, DeviceUpdate(brightness = 40))
        assertEquals(DeviceCommandResult.Success(lamp.copy(brightness = 40)), result)
    }

    @Test
    fun `lamp rejects a volume command`() {
        assertEquals(DeviceCommandResult.InvalidState, adapter.execute(lamp, DeviceUpdate(volume = 10)))
    }
}
