package smarthome.server

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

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
