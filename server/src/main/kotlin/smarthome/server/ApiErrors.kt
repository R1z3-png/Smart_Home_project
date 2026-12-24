package smarthome.server

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import smarthome.domain.device.InvalidDeviceState
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.scenario.PredefinedScenarioChange
import smarthome.domain.schedule.DuplicateSchedule
import smarthome.server.service.RunNotCancellable
import smarthome.server.service.UnknownDevice
import smarthome.server.service.UnknownRun
import smarthome.server.service.UnknownScenario
import smarthome.server.service.UnknownSchedule
import java.sql.SQLException

class InvalidJson : RuntimeException()

class InvalidState : RuntimeException()

class EventConnectionsExceeded : RuntimeException()

/** Задаёт единый формат ошибки для HTTP-фильтра и контроллеров. */
data class ApiError(
    val code: String,
    val message: String,
)

/** Преобразует исключения в HTTP-ответы, чтобы контроллеры не дублировали обработку ошибок. */
@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(EventConnectionsExceeded::class)
    fun eventConnectionsExceeded() =
        ResponseEntity
            .status(429)
            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
            .body(ApiError("RATE_LIMIT", "Too many event connections"))

    @ExceptionHandler(InvalidJson::class)
    fun invalidJson() = ResponseEntity.badRequest().body(ApiError("INVALID_JSON", "Malformed JSON request body"))

    @ExceptionHandler(
        InvalidState::class,
        InvalidDeviceState::class,
        org.springframework.web.HttpMediaTypeNotSupportedException::class,
    )
    fun invalid() = ResponseEntity.badRequest().body(ApiError("INVALID_STATE", "Invalid state fields or values for this device"))

    @ExceptionHandler(InvalidScenario::class)
    fun invalidScenario(error: InvalidScenario) =
        ResponseEntity.badRequest().body(
            ApiError(
                "INVALID_SCENARIO",
                error.message ?: "Invalid scenario",
            ),
        )

    @ExceptionHandler(UnknownScenario::class)
    fun missingScenario() = ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError("SCENARIO_NOT_FOUND", "Scenario not found"))

    @ExceptionHandler(UnknownDevice::class)
    fun missing() = ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError("DEVICE_NOT_FOUND", "Device not found"))

    @ExceptionHandler(PredefinedScenarioChange::class)
    fun predefined() = ResponseEntity.status(403).body(ApiError("PREDEFINED_SCENARIO", "Predefined scenarios are read-only"))

    @ExceptionHandler(UnknownSchedule::class)
    fun missingSchedule() = ResponseEntity.status(404).body(ApiError("SCHEDULE_NOT_FOUND", "Schedule not found"))

    @ExceptionHandler(DuplicateSchedule::class)
    fun duplicateSchedule() = ResponseEntity.status(409).body(ApiError("DUPLICATE_SCHEDULE", "Identical active schedule exists"))

    @ExceptionHandler(UnknownRun::class)
    fun missingRun() = ResponseEntity.status(404).body(ApiError("RUN_NOT_FOUND", "Scenario run not found"))

    @ExceptionHandler(RunNotCancellable::class)
    fun cannotCancel() = ResponseEntity.status(409).body(ApiError("RUN_NOT_CANCELLABLE", "Only a pending delayed run can be cancelled"))

    @ExceptionHandler(SQLException::class)
    fun storage(error: SQLException): ResponseEntity<ApiError> {
        LoggerFactory.getLogger(ApiErrors::class.java).error("Device storage operation failed", error)
        return ResponseEntity.internalServerError().body(ApiError("STORAGE_ERROR", "Device storage unavailable"))
    }
}
