package smarthome.server

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import smarthome.domain.*
import smarthome.infrastructure.SqliteDeviceRepository
import java.sql.SQLException
import org.slf4j.LoggerFactory

data class DeviceResponse(val id: String, val name: String, val roomId: String, val type: String, val state: Map<String, Any>)

private fun VirtualDevice.response(): DeviceResponse {
    val (type, state) = when (this) {
        is Lamp -> "LIGHT" to mapOf("on" to on, "brightness" to brightness)
        is Relay -> "RELAY" to mapOf("on" to on)
        is Television -> "TV" to mapOf("on" to on, "volume" to volume)
        is Speaker -> "SPEAKER" to mapOf("on" to on, "volume" to volume, "playback" to playback)
    }
    return DeviceResponse(id, name, roomId, type, state)
}

@RestController
@RequestMapping("/devices", produces = [MediaType.APPLICATION_JSON_VALUE])
class DeviceController(private val devices: SqliteDeviceRepository) {
    private val reader = ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

    @GetMapping
    fun list() = devices.list().map { it.response() }

    @PatchMapping("/{id}/state", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun updateState(@PathVariable("id") id: String, request: HttpServletRequest): DeviceResponse {
        val maxBytes = 1024 * 1024
        val body = request.inputStream.readNBytes(maxBytes + 1)
        if (body.size > maxBytes) throw InvalidState()
        val json = reader.readTree(body)
        if (json == null || !json.isObject || json.isEmpty ||
            json.fieldNames().asSequence().any { it !in setOf("on", "brightness", "volume", "playback") }) throw InvalidState()

        val power = json.get("on")
        if (power != null && !power.isBoolean) throw InvalidState()
        fun percentage(field: String): Int? {
            val value = json.get(field) ?: return null
            if (!value.isIntegralNumber || !value.canConvertToInt()) throw InvalidState()
            return value.intValue()
        }
        val playback = json.get("playback")?.let { value ->
            Playback.entries.find { it.name == value.textValue() } ?: throw InvalidState()
        }
        val patch = DeviceUpdate(power?.booleanValue(), percentage("brightness"), percentage("volume"), playback)
        return devices.updateState(id, patch)?.response() ?: throw UnknownDevice()
    }
}

class InvalidState : RuntimeException()
class UnknownDevice : RuntimeException()
data class ApiError(val code: String, val message: String)

@RestControllerAdvice
class DeviceErrors {
    @ExceptionHandler(InvalidState::class, InvalidDeviceState::class, com.fasterxml.jackson.core.JsonProcessingException::class,
        org.springframework.web.HttpMediaTypeNotSupportedException::class)
    fun invalid() = ResponseEntity.badRequest().body(ApiError("INVALID_STATE", "Invalid state fields or values for this device"))

    @ExceptionHandler(UnknownDevice::class)
    fun missing() = ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError("DEVICE_NOT_FOUND", "Device not found"))

    @ExceptionHandler(SQLException::class)
    fun storage(error: SQLException): ResponseEntity<ApiError> {
        LoggerFactory.getLogger(DeviceErrors::class.java).error("Device storage operation failed", error)
        return ResponseEntity.internalServerError().body(ApiError("STORAGE_ERROR", "Device storage unavailable"))
    }
}
