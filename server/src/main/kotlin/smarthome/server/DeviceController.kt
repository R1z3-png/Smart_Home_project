package smarthome.server

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import smarthome.infrastructure.SqliteDeviceRepository

@RestController
@RequestMapping("/devices", produces = [MediaType.APPLICATION_JSON_VALUE])
class DeviceController(
    private val devices: SqliteDeviceRepository,
    private val events: DeviceEvents,
) {
    @GetMapping
    fun list(): List<DeviceResponse> {
        val rooms = devices.roomNames()
        return devices.list().map { it.response(rooms.getValue(it.roomId)) }
    }

    @GetMapping("/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(request: HttpServletRequest): SseEmitter = events.subscribe(request.remoteAddr)

    @PatchMapping("/{id}/state", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun updateState(
        @PathVariable("id") id: String,
        request: HttpServletRequest,
    ): DeviceResponse {
        val patch = parseDeviceUpdate(readJson(request))
        val device =
            events.change {
                val updated = devices.updateState(id, patch) ?: throw UnknownDevice()
                updated to updated
            }
        return device.response(devices.roomNames().getValue(device.roomId))
    }
}
