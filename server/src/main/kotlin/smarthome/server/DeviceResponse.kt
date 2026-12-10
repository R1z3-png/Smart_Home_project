package smarthome.server

import smarthome.domain.Lamp
import smarthome.domain.Playback
import smarthome.domain.Relay
import smarthome.domain.Speaker
import smarthome.domain.Television
import smarthome.domain.VirtualDevice

data class DeviceResponse(
    val id: String,
    val name: String,
    val roomId: String,
    val type: String,
    val state: DeviceStateResponse,
)

sealed interface DeviceStateResponse

data class LampStateResponse(
    val on: Boolean,
    val brightness: Int,
) : DeviceStateResponse

data class RelayStateResponse(
    val on: Boolean,
) : DeviceStateResponse

data class TelevisionStateResponse(
    val on: Boolean,
    val volume: Int,
) : DeviceStateResponse

data class SpeakerStateResponse(
    val on: Boolean,
    val volume: Int,
    val playback: Playback,
) : DeviceStateResponse

internal fun VirtualDevice.response() =
    when (this) {
        is Lamp -> DeviceResponse(id, name, roomId, "LIGHT", LampStateResponse(on, brightness))
        is Relay -> DeviceResponse(id, name, roomId, "RELAY", RelayStateResponse(on))
        is Television -> DeviceResponse(id, name, roomId, "TV", TelevisionStateResponse(on, volume))
        is Speaker -> DeviceResponse(id, name, roomId, "SPEAKER", SpeakerStateResponse(on, volume, playback))
    }
