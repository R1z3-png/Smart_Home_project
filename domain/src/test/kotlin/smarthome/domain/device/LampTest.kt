package smarthome.domain.device

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class LampTest {
    private val lamp = Lamp("lamp-1", "Лампа", "room-1")

    @Test
    fun `new lamp is off`() {
        assertFalse(lamp.on)
        assertEquals(100, lamp.brightness)
    }

    @Test
    fun `brightness has inclusive bounds and survives power changes`() {
        for (value in listOf(0, 40, 100)) {
            val dimmed = lamp.copy(brightness = value)
            assertFalse(dimmed.on)
            assertEquals(value, dimmed.setPower(true).setPower(false).brightness)
        }
        for (value in listOf(-1, 101)) {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) {
                lamp.copy(brightness = value)
            }
        }
    }

    @Test
    fun `setting power preserves device details and repeating a command preserves state`() {
        val lit = lamp.setPower(true)
        assertEquals(lamp.copy(on = true), lit)
        assertEquals(lit, lit.setPower(true))

        val unlit = lit.setPower(false)
        assertEquals(lamp, unlit)
        assertEquals(unlit, unlit.setPower(false))
    }
}
