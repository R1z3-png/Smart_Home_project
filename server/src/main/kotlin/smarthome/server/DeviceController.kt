package smarthome.server

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import smarthome.infrastructure.SqliteDeviceRepository

@RestController
@RequestMapping("/devices", produces = [MediaType.APPLICATION_JSON_VALUE])
class DeviceController(
    private val devices: SqliteDeviceRepository,
) {
    @GetMapping
    fun list() = devices.list().map { it.response() }

    @PatchMapping("/{id}/state", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun updateState(
        @PathVariable("id") id: String,
        request: HttpServletRequest,
    ): DeviceResponse {
        val patch = parseDeviceUpdate(readJson(request))
        return devices.updateState(id, patch)?.response() ?: throw UnknownDevice()
    }
}
