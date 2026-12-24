package smarthome.server

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.http.HttpServletRequest
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.Playback

private val reader =
    ObjectMapper()
        .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

/** Ограничивает размер тела запроса и отклоняет некорректный JSON, включая повторяющиеся ключи. */
internal fun readJson(request: HttpServletRequest): JsonNode {
    val maxBytes = 1024 * 1024
    val body = request.inputStream.readNBytes(maxBytes + 1)
    if (body.size > maxBytes) throw InvalidState()
    val node =
        try {
            reader.readTree(body)
        } catch (error: JsonProcessingException) {
            throw InvalidJson()
        }
    if (node == null || node.isMissingNode) throw InvalidJson()
    return node
}

/** Разбирает общую для ручного управления и шагов сценария команду изменения состояния. */
internal fun parseDeviceUpdate(json: JsonNode): DeviceUpdate {
    if (!json.isObject ||
        json.isEmpty ||
        json.fieldNames().asSequence().any { it !in setOf("on", "brightness", "volume", "playback") }
    ) {
        throw InvalidState()
    }

    val power = json.get("on")
    if (power != null && !power.isBoolean) throw InvalidState()

    fun percentage(field: String): Int? {
        val value = json.get(field) ?: return null
        if (!value.isIntegralNumber || !value.canConvertToInt()) throw InvalidState()
        return value.intValue()
    }
    val playback =
        json.get("playback")?.let { value ->
            Playback.entries.find { it.name == value.textValue() } ?: throw InvalidState()
        }
    return DeviceUpdate(power?.booleanValue(), percentage("brightness"), percentage("volume"), playback)
}
