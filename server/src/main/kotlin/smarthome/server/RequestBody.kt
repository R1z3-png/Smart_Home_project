package smarthome.server

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.*
import jakarta.servlet.http.HttpServletRequest
import smarthome.domain.*

private val reader = ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

internal fun readJson(request: HttpServletRequest): JsonNode {
    val maxBytes = 1024 * 1024
    val body = request.inputStream.readNBytes(maxBytes + 1)
    if (body.size > maxBytes) throw InvalidState()
    return reader.readTree(body) ?: throw InvalidState()
}

internal fun parseDeviceUpdate(json: JsonNode): DeviceUpdate {
    if (!json.isObject || json.isEmpty ||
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
    return DeviceUpdate(power?.booleanValue(), percentage("brightness"), percentage("volume"), playback)
}
