package smarthome.server.controller

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import smarthome.server.DeviceEvents
import smarthome.server.dto.DeviceResponse
import smarthome.server.dto.response
import smarthome.server.parseDeviceUpdate
import smarthome.server.readJson
import smarthome.server.service.DeviceService

/** Принимает HTTP-запросы управления устройствами и открывает поток событий. */
@RestController
@RequestMapping("/devices", produces = [MediaType.APPLICATION_JSON_VALUE])
class DeviceController(
    private val devices: DeviceService,
    private val events: DeviceEvents,
) {
    /** Возвращает список устройств вместе с названиями комнат. */
    @GetMapping
    fun list(): List<DeviceResponse> = devices.list().map { it.response() }

    /** Открывает SSE-подписку с учётом лимита для IP клиента. */
    @GetMapping("/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
    fun events(request: HttpServletRequest): SseEmitter = events.subscribe(request.remoteAddr)

    /** Разбирает частичное обновление состояния и возвращает сохранённое устройство. */
    @PatchMapping("/{id}/state", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun updateState(
        @PathVariable("id") id: String,
        request: HttpServletRequest,
    ): DeviceResponse {
        val patch = parseDeviceUpdate(readJson(request))
        return devices.updateState(id, patch).response()
    }
}
