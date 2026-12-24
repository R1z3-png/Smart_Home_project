package smarthome.infrastructure.sqlite

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.scenario.ScenarioAction
import java.nio.file.Path
import java.sql.DriverManager

class SqliteMigrationTest {
    @Test
    fun `legacy user scenario survives migration and restart`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("home.db")
        val url = "jdbc:sqlite:$file"
        writeTransaction(url) {
            initializeDeviceSchema(it)
            initializeScenarioSchema(it)
            it.execute("INSERT INTO scenarios VALUES ('user-1','Evening','USER','2026-01-01','2026-01-01')")
            it.execute("""INSERT INTO scenario_actions VALUES ('user-1',0,'DEVICE_STATE','lamp-1','{"on":false}')""")
        }
        SqliteDatabase.open(file)
        val repo = SqliteScenarioRepository(SqliteDatabase.open(file))
        assertEquals(listOf(ScenarioAction("lamp-1", DeviceUpdate(on = false))), repo.find("user-1")?.actions)
    }

    @Test
    fun `legacy run retains its snapshot when delayed launches become available`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("home.db")
        val url = "jdbc:sqlite:$file"
        writeTransaction(url) {
            it.execute(
                """CREATE TABLE scenario_runs (
                    id TEXT PRIMARY KEY, scenario_id TEXT, request_id TEXT UNIQUE,
                    status TEXT, completed_steps INTEGER, failed_step INTEGER, error TEXT
                )""",
            )
            it.execute("INSERT INTO scenario_runs VALUES ('run','deleted','req','SUCCEEDED',1,NULL,NULL)")
            initializeRunSchema(it)
            it.execute("""INSERT INTO scenario_run_actions VALUES ('run',0,'lamp-1','DEVICE_STATE','{"on":true}')""")
        }
        SqliteDatabase.open(file)
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                val query =
                    """SELECT parameters FROM scenario_runs r JOIN scenario_run_actions a ON a.run_id=r.id
                       WHERE request_id='req' AND status='SUCCEEDED' AND run_at_ms IS NULL"""
                sql.executeQuery(query).use { rows ->
                    assertEquals("""{"on":true}""", if (rows.next()) rows.getString(1) else null)
                }
            }
        }
    }
}
