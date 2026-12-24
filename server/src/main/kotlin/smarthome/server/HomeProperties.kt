package smarthome.server

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

/** Собирает настройки home.* из application.properties и проверяет токен и лимиты SSE при старте. */
@ConfigurationProperties("home")
class HomeProperties(
    val database: Path,
    val token: String,
    val eventConnections: Int = 10,
    val eventConnectionsPerIp: Int = 5,
) {
    init {
        require(token.isNotBlank()) { "Configure SMART_HOME_TOKEN" }
        require(eventConnections > 0 && eventConnectionsPerIp > 0)
    }
}
