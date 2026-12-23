package smarthome.server.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import smarthome.infrastructure.SqliteDatabase
import smarthome.infrastructure.SqliteDeviceRepository
import smarthome.infrastructure.SqliteRunRepository
import smarthome.infrastructure.SqliteScenarioRepository
import smarthome.infrastructure.SqliteScheduleRepository
import smarthome.server.HomeProperties

@Configuration(proxyBeanMethods = false)
class RepositoryConfiguration {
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
