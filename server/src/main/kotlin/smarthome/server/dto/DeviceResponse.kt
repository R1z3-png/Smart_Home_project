package smarthome.server.dto

import smarthome.domain.device.Device
import smarthome.domain.device.Lamp
import smarthome.domain.device.Playback
import smarthome.domain.device.Relay
import smarthome.domain.device.Speaker
import smarthome.domain.device.Television
import smarthome.server.service.LocatedDevice

/** DTO описывает поля ответа API. Конкретный тип устройства определяет состав вложенного состояния. */
data class DeviceResponse(
    val id: String,
    val name: String,
    val roomId: String,
    val roomName: String,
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

internal fun Device.response(roomName: String) =
    when (this) {
        is Lamp -> DeviceResponse(id, name, roomId, roomName, "LIGHT", LampStateResponse(on, brightness))
        is Relay -> DeviceResponse(id, name, roomId, roomName, "RELAY", RelayStateResponse(on))
        is Television -> DeviceResponse(id, name, roomId, roomName, "TV", TelevisionStateResponse(on, volume))
        is Speaker -> DeviceResponse(id, name, roomId, roomName, "SPEAKER", SpeakerStateResponse(on, volume, playback))
    }

internal fun LocatedDevice.response() = device.response(roomName)
