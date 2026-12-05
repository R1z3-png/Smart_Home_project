package smarthome.domain

class InvalidDeviceState : IllegalArgumentException()

data class DeviceUpdate(
    val on: Boolean? = null,
    val brightness: Int? = null,
    val volume: Int? = null,
    val playback: Playback? = null,
) {
    init {
        if (on == null && brightness == null && volume == null && playback == null) throw InvalidDeviceState()
        if (volume != null && volume !in 0..100 || brightness != null && brightness !in 0..100) throw InvalidDeviceState()
    }

    fun validateFor(device: VirtualDevice) {
        if (brightness != null && device !is Lamp) throw InvalidDeviceState()
        if (volume != null && device !is Television && device !is Speaker) throw InvalidDeviceState()
        if (playback != null && device !is Speaker) throw InvalidDeviceState()
        if (on == false && playback != null && playback != Playback.STOPPED) throw InvalidDeviceState()
    }

    fun applyTo(device: VirtualDevice): VirtualDevice {
        validateFor(device)
        val power = on ?: device.on
        return when (device) {
            is Relay -> device.copy(on = power)
            is Television -> device.copy(on = power, volume = volume ?: device.volume)
            is Speaker -> {
                if (!power && playback != null && playback != Playback.STOPPED) throw InvalidDeviceState()
                val nextPlayback = if (power) playback ?: device.playback else Playback.STOPPED
                device.copy(on = power, volume = volume ?: device.volume, playback = nextPlayback)
            }
            is Lamp -> device.copy(on = power, brightness = brightness ?: device.brightness)
        }
    }
}
