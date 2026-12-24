package smarthome.server.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import smarthome.infrastructure.sqlite.SqliteDatabase
import smarthome.infrastructure.sqlite.SqliteDeviceRepository
import smarthome.infrastructure.sqlite.SqliteRunRepository
import smarthome.infrastructure.sqlite.SqliteScenarioRepository
import smarthome.infrastructure.sqlite.SqliteScheduleRepository
import smarthome.server.HomeProperties

/** Связывает интерфейсы хранилищ с реализациями SQLite при запуске Spring. */
@Configuration(proxyBeanMethods = false)
class RepositoryConfiguration {
    /** Открывает базу и применяет миграции до создания репозиториев. */
    @Bean
    fun database(properties: HomeProperties) = SqliteDatabase.open(properties.database)

    /** Даёт доступ к устройствам, их состоянию и названиям комнат. */
    @Bean
    fun devices(database: SqliteDatabase) = SqliteDeviceRepository(database)

    /** Подключает хранилище сценариев и их упорядоченных действий. */
    @Bean
    fun scenarios(database: SqliteDatabase) = SqliteScenarioRepository(database)

    /** Передаёт репозиторий устройств для атомарной записи состояния и прогресса шага. */
    @Bean
    fun runs(
        database: SqliteDatabase,
        devices: SqliteDeviceRepository,
    ) = SqliteRunRepository(database, devices)

    /** Связывает регистрацию запуска с обновлением расписания в одной транзакции. */
    @Bean
    fun schedules(
        database: SqliteDatabase,
        runs: SqliteRunRepository,
    ) = SqliteScheduleRepository(database, runs)
}
