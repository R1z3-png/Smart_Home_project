package smarthome.server

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.beans.factory.annotation.Value
import smarthome.infrastructure.SqliteDeviceRepository
import smarthome.infrastructure.SqliteScenarioRepository
import java.nio.file.Files
import java.nio.file.Path

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication(proxyBeanMethods = false)
class SmartHomeServer {
    @Bean
    @org.springframework.context.annotation.DependsOn("scenarios")
    fun runs(@Value("\${home.database}") file: Path, devices: SqliteDeviceRepository) =
        smarthome.infrastructure.SqliteRunRepository(file, devices)

    @Bean
    fun schedules(@Value("\${home.database}") file: Path, runs: smarthome.infrastructure.SqliteRunRepository) =
        smarthome.infrastructure.SqliteScheduleRepository(file, runs)

    @Bean
    fun scenarios(@Value("\${home.database}") file: Path, devices: SqliteDeviceRepository) =
        SqliteScenarioRepository(file, devices)

    @Bean
    fun devices(@Value("\${home.database}") file: Path): SqliteDeviceRepository {
        Files.createDirectories(file.toAbsolutePath().parent)
        return SqliteDeviceRepository(file)
    }
}

fun main(args: Array<String>) {
    runApplication<SmartHomeServer>(*args)
}
