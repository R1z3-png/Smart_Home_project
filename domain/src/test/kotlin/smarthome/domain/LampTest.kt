package smarthome.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class LampTest {
    private val lamp = Lamp("lamp-1", "Лампа", "room-1")

    @Test
    fun `new lamp is off`() {
        assertFalse(lamp.on)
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
