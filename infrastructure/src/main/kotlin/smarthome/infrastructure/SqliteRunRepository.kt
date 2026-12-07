package smarthome.infrastructure

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.Clock
import java.time.Instant
import java.util.UUID

class SqliteRunRepository(
    databaseFile: Path,
    private val devices: SqliteDeviceRepository,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val url = "jdbc:sqlite:${databaseFile.toAbsolutePath()}"

    private val json = jacksonObjectMapper()

    init {
        writeTransaction(url) { sql ->
            val legacy = sql.executeQuery("SELECT 1 FROM pragma_foreign_key_list('scenario_runs') WHERE \"table\"='scenarios'").use { it.next() }
            val upgrade = sql.executeQuery("SELECT name FROM pragma_table_info('scenario_runs')").use { rows ->
                val columns = buildSet { while (rows.next()) add(rows.getString(1)) }
                columns.isNotEmpty() && "run_at_ms" !in columns
            }
            if (upgrade && !legacy) sql.execute("ALTER TABLE scenario_run_actions RENAME TO scenario_run_actions_legacy")
            if (upgrade) sql.execute("ALTER TABLE scenario_runs RENAME TO scenario_runs_legacy")
            sql.execute("""
                CREATE TABLE IF NOT EXISTS scenario_runs (
                    id TEXT PRIMARY KEY NOT NULL,
                    scenario_id TEXT NOT NULL,
                    request_id TEXT UNIQUE NOT NULL,
                    status TEXT NOT NULL CHECK(status IN ('PENDING','RUNNING','SUCCEEDED','FAILED','CANCELLED','MISSED')),
                    completed_steps INTEGER NOT NULL DEFAULT 0,
                    failed_step INTEGER, error TEXT, run_at_ms INTEGER
                )
            """.trimIndent())
            sql.execute("""
                CREATE TABLE IF NOT EXISTS scenario_run_actions (
                    run_id TEXT NOT NULL REFERENCES scenario_runs(id) ON DELETE CASCADE,
                    position INTEGER NOT NULL, device_id TEXT NOT NULL,
                    action_type TEXT NOT NULL CHECK(action_type='DEVICE_STATE'), parameters TEXT NOT NULL,
                    PRIMARY KEY(run_id,position)
                )
            """.trimIndent())
            if (upgrade) {
                sql.execute("""
                    INSERT INTO scenario_runs(id,scenario_id,request_id,status,completed_steps,failed_step,error)
                    SELECT id,scenario_id,request_id,status,completed_steps,failed_step,error
                    FROM scenario_runs_legacy ORDER BY rowid
                """.trimIndent())
                if (legacy) sql.execute("""
                    INSERT INTO scenario_run_actions(run_id,position,device_id,action_type,parameters)
                    SELECT r.id,a.position,a.device_id,a.action_type,a.parameters
                    FROM scenario_runs r JOIN scenario_actions a ON a.scenario_id=r.scenario_id
                    WHERE r.status='PENDING'
                """.trimIndent())
                else {
                    sql.execute("""INSERT INTO scenario_run_actions(run_id,position,device_id,action_type,parameters)
                        SELECT run_id,position,device_id,action_type,parameters FROM scenario_run_actions_legacy""")
                    sql.execute("DROP TABLE scenario_run_actions_legacy")
                }
                sql.execute("DROP TABLE scenario_runs_legacy")
            }
            sql.execute("CREATE INDEX IF NOT EXISTS scenario_runs_status ON scenario_runs(status)")
        }
    }

    fun register(scenarioId: String, requestId: String, runAt: Instant? = null): ScenarioRun? = writeTransaction(url) { sql ->
        val db = sql.connection
        val existing = db.prepareStatement("SELECT * FROM scenario_runs WHERE request_id=?").use {
            it.setString(1, requestId)
            it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
        }
        if (existing != null) {
            if (existing.scenarioId != scenarioId || existing.runAt != runAt)
                throw InvalidScenario("Request id already belongs to a different launch")
            return@writeTransaction existing
        }
        if (runAt != null && (!runAt.isAfter(clock.instant()) || runAt.nano % 1_000_000 != 0))
            throw InvalidScenario("runAt must be in the future with at most millisecond precision")
        val run = ScenarioRun(UUID.randomUUID().toString(), scenarioId, requestId, RunStatus.PENDING, runAt = runAt)
        db.prepareStatement("""
            INSERT INTO scenario_runs(id,scenario_id,request_id,status,run_at_ms)
            SELECT ?, id, ?, 'PENDING', ? FROM scenarios WHERE id=?
        """.trimIndent()).use {
            it.setString(1, run.runId)
            it.setString(2, requestId)
            it.setObject(3, runAt?.toEpochMilli())
            it.setString(4, scenarioId)
            if (it.executeUpdate() == 0) return@writeTransaction null
        }
        db.prepareStatement("""
            INSERT INTO scenario_run_actions(run_id,position,device_id,action_type,parameters)
            SELECT ?,position,device_id,action_type,parameters FROM scenario_actions WHERE scenario_id=?
        """.trimIndent()).use {
            it.setString(1, run.runId)
            it.setString(2, scenarioId)
            check(it.executeUpdate() > 0) { "Scenario has no actions" }
        }
        run
    }

    fun actions(runId: String): List<ScenarioAction> = DriverManager.getConnection(url).use { db ->
        db.prepareStatement("SELECT device_id,parameters FROM scenario_run_actions WHERE run_id=? ORDER BY position").use {
            it.setString(1, runId)
            it.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) add(ScenarioAction(rows.getString("device_id"), json.readValue<DeviceUpdate>(rows.getString("parameters"))))
                }
            }
        }
    }

    fun find(id: String): ScenarioRun? = DriverManager.getConnection(url).use { db ->
        db.prepareStatement("SELECT * FROM scenario_runs WHERE id=?").use {
            it.setString(1, id)
            it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
        }
    }

    fun cancel(id: String): ScenarioRun? = writeTransaction(url) { sql ->
        sql.connection.prepareStatement("""
            UPDATE scenario_runs SET status='CANCELLED'
            WHERE id=? AND run_at_ms IS NOT NULL AND status='PENDING'
        """.trimIndent()).use {
            it.setString(1, id)
            it.executeUpdate()
        }
        sql.connection.prepareStatement("SELECT * FROM scenario_runs WHERE id=?").use {
            it.setString(1, id)
            it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
        }
    }

    fun recoverInterrupted() = writeTransaction(url) { sql ->
        sql.connection.prepareStatement("UPDATE scenario_runs SET status='MISSED' WHERE status='PENDING' AND run_at_ms<=?").use {
            it.setLong(1, clock.millis())
            it.executeUpdate()
        }
        sql.executeUpdate("UPDATE scenario_runs SET status='FAILED', error='Server restarted during execution' WHERE status='RUNNING'")
    }

    fun claimNext(): ScenarioRun? = writeTransaction(url) { sql ->
        sql.connection.prepareStatement("""
            UPDATE scenario_runs SET status='RUNNING'
            WHERE id=(SELECT id FROM scenario_runs WHERE status='PENDING' AND (run_at_ms IS NULL OR run_at_ms<=?) ORDER BY rowid LIMIT 1)
            RETURNING *
        """.trimIndent()).use {
            it.setLong(1, clock.millis())
            it.executeQuery().use { rows -> if (rows.next()) rows.runRecord() else null }
        }
    }

    fun executeStep(id: String, index: Int, action: ScenarioAction, last: Boolean) = writeTransaction(url) { sql ->
        val db = sql.connection
        devices.updateState(db, action.deviceId, action.state) ?: throw InvalidScenario("Device no longer exists")
        db.prepareStatement("""
            UPDATE scenario_runs SET completed_steps=?, status=?
            WHERE id=? AND status='RUNNING' AND completed_steps=?
        """.trimIndent()).use {
            it.setInt(1, index + 1)
            it.setString(2, if (last) "SUCCEEDED" else "RUNNING")
            it.setString(3, id)
            it.setInt(4, index)
            check(it.executeUpdate() == 1)
        }
    }

    fun fail(id: String, reason: String) = writeTransaction(url) { sql ->
        sql.connection.prepareStatement("""
            UPDATE scenario_runs SET status='FAILED', failed_step=completed_steps+1, error=?
            WHERE id=? AND status='RUNNING'
        """.trimIndent()).use {
            it.setString(1, reason)
            it.setString(2, id)
            it.executeUpdate()
        }
    }

    private fun ResultSet.runRecord() = ScenarioRun(
        getString("id"), getString("scenario_id"), getString("request_id"), RunStatus.valueOf(getString("status")),
        getInt("completed_steps"), getObject("failed_step") as Int?, getString("error"),
        getLong("run_at_ms").let { if (wasNull()) null else Instant.ofEpochMilli(it) }
    )
}
