package smarthome.server

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import smarthome.domain.Lamp
import smarthome.infrastructure.SqliteLampRepository
import java.sql.SQLException
import org.slf4j.LoggerFactory

data class LampState(val on: Boolean, val brightness: Int)
data class Light(val id: String, val name: String, val roomId: String, val state: LampState) {
    val type = "LIGHT"
}
private fun Lamp.response() = Light(id, name, roomId, LampState(on, brightness))

@RestController
@RequestMapping("/devices", produces = [MediaType.APPLICATION_JSON_VALUE])
class DeviceController(private val lamps: SqliteLampRepository) {
    private val reader = ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

    @GetMapping
    fun list() = lamps.list().map { it.response() }

    @PatchMapping("/{id}/state", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun updateState(@PathVariable("id") id: String, request: HttpServletRequest): Light {
        val maxBytes = 1024 * 1024
        val body = request.inputStream.readNBytes(maxBytes + 1)
        if (body.size > maxBytes) throw InvalidState()
        val json = reader.readTree(body)
        if (json == null || !json.isObject || json.isEmpty ||
            json.fieldNames().asSequence().any { it != "on" && it != "brightness" }) throw InvalidState()

        val power = json.get("on")
        val brightness = json.get("brightness")
        if (power != null && !power.isBoolean) throw InvalidState()
        if (brightness != null && (!brightness.isIntegralNumber || !brightness.canConvertToInt() ||
                brightness.intValue() !in 0..100)) throw InvalidState()

        return lamps.updateState(id, power?.booleanValue(), brightness?.intValue())?.response() ?: throw UnknownDevice()
    }
}

class InvalidState : RuntimeException()
class UnknownDevice : RuntimeException()
data class ApiError(val code: String, val message: String)

@RestControllerAdvice
class DeviceErrors {
    @ExceptionHandler(InvalidState::class, com.fasterxml.jackson.core.JsonProcessingException::class,
        org.springframework.web.HttpMediaTypeNotSupportedException::class)
    fun invalid() = ResponseEntity.badRequest().body(ApiError("INVALID_STATE", "Expected on (boolean), brightness (integer 0-100), or both"))

    @ExceptionHandler(UnknownDevice::class)
    fun missing() = ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError("DEVICE_NOT_FOUND", "Device not found"))

    @ExceptionHandler(SQLException::class)
    fun storage(error: SQLException): ResponseEntity<ApiError> {
        LoggerFactory.getLogger(DeviceErrors::class.java).error("Device storage operation failed", error)
        return ResponseEntity.internalServerError().body(ApiError("STORAGE_ERROR", "Device storage unavailable"))
    }
}
