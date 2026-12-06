package smarthome.infrastructure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager

class SqliteScenarioRepositoryTest {
    @Test
    fun `legacy steps retain order explicit values and absent fields after migration`(@TempDir dir: Path) {
        val file = dir.resolve("legacy.db")
        val devices = SqliteDeviceRepository(file)
        val url = "jdbc:sqlite:$file"
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql.execute("CREATE TABLE scenarios(id TEXT PRIMARY KEY, name TEXT, type TEXT, created_at TEXT, updated_at TEXT)")
                sql.execute("INSERT INTO scenarios VALUES ('saved','Evening','USER','old','old')")
                sql.execute("""CREATE TABLE scenario_actions(scenario_id TEXT, position INTEGER, action_type TEXT,
                    device_id TEXT, power INTEGER, brightness INTEGER, volume INTEGER, playback TEXT)""")
                sql.execute("""INSERT INTO scenario_actions VALUES
                    ('saved',2,'DEVICE_STATE','speaker-1',1,NULL,0,'PLAYING'),
                    ('saved',1,'DEVICE_STATE','tv-1',NULL,NULL,0,NULL),
                    ('saved',0,'DEVICE_STATE','lamp-1',0,0,NULL,NULL)""")
            }
        }
        val expected = listOf(
            ScenarioAction("lamp-1", DeviceUpdate(on = false, brightness = 0)),
            ScenarioAction("tv-1", DeviceUpdate(volume = 0)),
            ScenarioAction("speaker-1", DeviceUpdate(on = true, volume = 0, playback = Playback.PLAYING))
        )
        val repo = SqliteScenarioRepository(file, devices)
        assertEquals(expected, repo.find("saved")?.actions)
        val created = repo.create("Copy", expected)
        assertEquals(created, SqliteScenarioRepository(file, devices).find(created.id))
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql.executeQuery("""SELECT json_type(parameters,'$.on'), json_type(parameters,'$.volume')
                    FROM scenario_actions WHERE device_id='lamp-1' AND scenario_id IN ('saved','${created.id}')""").use { rows ->
                    var count = 0
                    while (rows.next()) {
                        assertEquals("false", rows.getString(1))
                        assertEquals(null as String?, rows.getString(2))
                        count++
                    }
                    assertEquals(2, count)
                }
                assertThrows(java.sql.SQLException::class.java) {
                    sql.execute("UPDATE scenario_actions SET parameters='[]'")
                }
            }
        }
    }

    @Test
    fun `invalid last action rolls back both scenario and previous steps`(@TempDir dir: Path) {
        val file = dir.resolve("test.db")
        val devices = SqliteDeviceRepository(file)
        val scenarios = SqliteScenarioRepository(file, devices)
        val before = devices.list()
        assertThrows(InvalidDeviceState::class.java) {
            scenarios.create("Invalid", listOf(
                ScenarioAction("lamp-1", DeviceUpdate(on = true)),
                ScenarioAction("relay-1", DeviceUpdate(volume = 10))
            ))
        }
        assertEquals(before, devices.list())
        DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
            db.createStatement().use { sql ->
                for (table in listOf("scenarios", "scenario_actions")) {
                    sql.executeQuery("SELECT count(*) FROM $table").use { rows ->
                        rows.next()
                        assertEquals(if (table == "scenarios") predefinedScenarios.size else predefinedScenarios.sumOf { it.actions.size }, rows.getInt(1))
                    }
                }
            }
        }
    }
}