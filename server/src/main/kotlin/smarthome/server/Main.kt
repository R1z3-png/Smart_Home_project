package smarthome.server

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.scheduling.annotation.EnableScheduling
import smarthome.infrastructure.SqliteDatabase
import smarthome.infrastructure.SqliteDeviceRepository
import smarthome.infrastructure.SqliteRunRepository
import smarthome.infrastructure.SqliteScenarioRepository
import smarthome.infrastructure.SqliteScheduleRepository

@EnableScheduling
@EnableConfigurationProperties(HomeProperties::class)
@SpringBootApplication(proxyBeanMethods = false)
class SmartHomeServer {
    @Bean
    fun database(properties: HomeProperties) = SqliteDatabase.open(properties.database)

    @Bean
    fun devices(database: SqliteDatabase) = SqliteDeviceRepository(database)

    @Bean
    fun scenarios(database: SqliteDatabase) = SqliteScenarioRepository(database)

    @Bean
    fun runs(
        database: SqliteDatabase,
        devices: SqliteDeviceRepository,
    ) = SqliteRunRepository(database, devices)

    @Bean
    fun schedules(
        database: SqliteDatabase,
        runs: SqliteRunRepository,
    ) = SqliteScheduleRepository(database, runs)
}

fun main(args: Array<String>) {
    runApplication<SmartHomeServer>(*args)
}
