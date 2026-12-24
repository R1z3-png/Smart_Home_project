package smarthome.infrastructure.sqlite

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import smarthome.domain.device.Device
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.repository.RunRepository
import smarthome.domain.scenario.InvalidScenario
import smarthome.domain.scenario.RunStatus
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioRun
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.Clock
import java.time.Instant
import java.util.UUID

/** Хранит очередь запусков, копии действий и прогресс выполнения в SQLite. */
class SqliteRunRepository(
    database: SqliteDatabase,
    private val devices: SqliteDeviceRepository,
    private val clock: Clock = Clock.systemUTC(),
) : RunRepository {
    private val url = database.url

    private val json = jacksonObjectMapper()

    /** По requestId возвращает ранее созданный запуск или регистрирует новый. Отклоняет повтор с другими параметрами. */
    override fun register(
        scenarioId: String,
        requestId: String,
        runAt: Instant?,
    ): ScenarioRun? =
        writeTransaction(url) { sql ->
            val db = sql.connection
            val existing =
                db.prepareStatement("SELECT * FROM scenario_runs WHERE request_id=?").use {
                    it.setString(1, requestId)
                    it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
                }
            if (existing != null) {
                if (existing.scenarioId != scenarioId || existing.runAt != runAt) {
                    throw InvalidScenario("Request id already belongs to a different launch")
                }
                return@writeTransaction existing
            }
            if (runAt != null && (!runAt.isAfter(clock.instant()) || runAt.nano % 1_000_000 != 0)) {
                throw InvalidScenario("runAt must be in the future with at most millisecond precision")
            }
            insertRun(db, scenarioId, requestId, runAt)
        }

    /** Копирует действия в той же транзакции, чтобы дальнейшее изменение сценария не повлияло на запуск. */
    internal fun insertRun(
        db: Connection,
        scenarioId: String,
        requestId: String,
        runAt: Instant? = null,
    ): ScenarioRun? {
        val run = ScenarioRun(UUID.randomUUID().toString(), scenarioId, requestId, RunStatus.PENDING, runAt = runAt)
        db
            .prepareStatement(
                """
                INSERT INTO scenario_runs(id,scenario_id,request_id,status,run_at_ms)
                SELECT ?, id, ?, 'PENDING', ? FROM scenarios WHERE id=?
                """.trimIndent(),
            ).use {
                it.setString(1, run.runId)
                it.setString(2, requestId)
                it.setObject(3, runAt?.toEpochMilli())
                it.setString(4, scenarioId)
                if (it.executeUpdate() == 0) return null
            }
        db
            .prepareStatement(
                """
                INSERT INTO scenario_run_actions(run_id,position,device_id,action_type,parameters)
                SELECT ?,position,device_id,action_type,parameters FROM scenario_actions WHERE scenario_id=?
                """.trimIndent(),
            ).use {
                it.setString(1, run.runId)
                it.setString(2, scenarioId)
                check(it.executeUpdate() > 0) { "Scenario has no actions" }
            }
        return run
    }

    /** Восстанавливает команды из снимка запуска в порядке их выполнения. */
    override fun actions(runId: String): List<ScenarioAction> =
        DriverManager.getConnection(url).use { db ->
            db.prepareStatement("SELECT device_id,parameters FROM scenario_run_actions WHERE run_id=? ORDER BY position").use {
                it.setString(1, runId)
                it.executeQuery().use { rows ->
                    buildList {
                        while (rows.next()) {
                            add(
                                ScenarioAction(rows.getString("device_id"), json.readValue<DeviceUpdate>(rows.getString("parameters"))),
                            )
                        }
                    }
                }
            }
        }

    /** Читает статус и прогресс по идентификатору запуска. */
    override fun find(id: String): ScenarioRun? =
        DriverManager.getConnection(url).use { db ->
            db.prepareStatement("SELECT * FROM scenario_runs WHERE id=?").use {
                it.setString(1, id)
                it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
            }
        }

    /** Отменяет только ожидающий отложенный запуск и возвращает его фактический статус. */
    override fun cancel(id: String): ScenarioRun? =
        writeTransaction(url) { sql ->
            sql.connection
                .prepareStatement(
                    """
                    UPDATE scenario_runs SET status='CANCELLED'
                    WHERE id=? AND run_at_ms IS NOT NULL AND status='PENDING'
                    """.trimIndent(),
                ).use {
                    it.setString(1, id)
                    it.executeUpdate()
                }
            sql.connection.prepareStatement("SELECT * FROM scenario_runs WHERE id=?").use {
                it.setString(1, id)
                it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
            }
        }

    /** При старте отмечает пропущенные отложенные запуски и завершает прерванные с ошибкой. */
    override fun recoverInterrupted() =
        writeTransaction(url) { sql ->
            sql.connection.prepareStatement("UPDATE scenario_runs SET status='MISSED' WHERE status='PENDING' AND run_at_ms<=?").use {
                it.setLong(1, clock.millis())
                it.executeUpdate()
            }
            sql.executeUpdate("UPDATE scenario_runs SET status='FAILED', error='Server restarted during execution' WHERE status='RUNNING'")
        }

    /** Одним запросом выбирает готовый запуск и переводит его в RUNNING, исключая повторный захват. */
    override fun claimNext(): ScenarioRun? =
        writeTransaction(url) { sql ->
            sql.connection
                .prepareStatement(
                    """
                    UPDATE scenario_runs SET status='RUNNING'
                    WHERE id=(SELECT id FROM scenario_runs WHERE status='PENDING' AND (run_at_ms IS NULL OR run_at_ms<=?) ORDER BY rowid LIMIT 1)
                    RETURNING *
                    """.trimIndent(),
                ).use {
                    it.setLong(1, clock.millis())
                    it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
                }
        }

    /** Записывает состояние устройства и прогресс вместе. Несовпадение номера шага откатывает обе записи. */
    override fun commitStep(
        id: String,
        index: Int,
        deviceId: String,
        last: Boolean,
        transform: (Device) -> Device,
    ) = writeTransaction(url) { sql ->
        val db = sql.connection
        val updated = devices.updateState(db, deviceId, transform) ?: throw InvalidScenario("Device no longer exists")
        db
            .prepareStatement(
                """
                UPDATE scenario_runs SET completed_steps=?, status=?
                WHERE id=? AND status='RUNNING' AND completed_steps=?
                """.trimIndent(),
            ).use {
                it.setInt(1, index + 1)
                it.setString(2, if (last) "SUCCEEDED" else "RUNNING")
                it.setString(3, id)
                it.setInt(4, index)
                check(it.executeUpdate() == 1)
            }
        updated
    }

    /** Сохраняет причину ошибки и номер первого незавершённого шага. */
    override fun fail(
        id: String,
        reason: String,
    ) = writeTransaction(url) { sql ->
        sql.connection
            .prepareStatement(
                """
                UPDATE scenario_runs SET status='FAILED', failed_step=completed_steps+1, error=?
                WHERE id=? AND status='RUNNING'
                """.trimIndent(),
            ).use {
                it.setString(1, reason)
                it.setString(2, id)
                it.executeUpdate()
            }
    }

    /** Преобразует строку истории в модель запуска с необязательным временем старта. */
    private fun ResultSet.runRecord() =
        ScenarioRun(
            getString("id"),
            getString("scenario_id"),
            getString("request_id"),
            RunStatus.valueOf(getString("status")),
            getInt("completed_steps"),
            getObject("failed_step") as Int?,
            getString("error"),
            getLong("run_at_ms").let { if (wasNull()) null else Instant.ofEpochMilli(it) },
        )
}
