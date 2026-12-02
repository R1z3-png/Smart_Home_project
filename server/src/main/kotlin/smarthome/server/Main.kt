package smarthome.server

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.beans.factory.annotation.Value
import smarthome.infrastructure.SqliteLampRepository
import java.nio.file.Files
import java.nio.file.Path

@SpringBootApplication(proxyBeanMethods = false)
class SmartHomeServer {
    @Bean
    fun lamps(@Value("\${home.database}") file: Path): SqliteLampRepository {
        Files.createDirectories(file.toAbsolutePath().parent)
        return SqliteLampRepository(file)
    }
}

fun main(args: Array<String>) {
    runApplication<SmartHomeServer>(*args)
}
