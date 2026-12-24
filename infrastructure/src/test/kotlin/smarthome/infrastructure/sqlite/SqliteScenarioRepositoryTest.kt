package smarthome.infrastructure.sqlite

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.InvalidDeviceState
import smarthome.domain.device.Playback
import smarthome.domain.scenario.Scenario
import smarthome.domain.scenario.ScenarioAction
import smarthome.domain.scenario.ScenarioType
import smarthome.domain.scenario.predefinedScenarios
import java.nio.file.Path
import java.sql.DriverManager

class SqliteScenarioRepositoryTest {
    @Test
    fun `stored steps preserve order explicit values and absent fields`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("test.db")
        val database = SqliteDatabase.open(file)
        val url = "jdbc:sqlite:$file"
        val expected =
            listOf(
                ScenarioAction("lamp-1", DeviceUpdate(on = false, brightness = 0)),
                ScenarioAction("tv-1", DeviceUpdate(volume = 0)),
                ScenarioAction("speaker-1", DeviceUpdate(on = true, volume = 0, playback = Playback.PLAYING)),
            )
        val repo = SqliteScenarioRepository(database)
        val created = Scenario("copy", "Copy", ScenarioType.USER, expected).also(repo::insert)
        assertEquals(created, SqliteScenarioRepository(database).find(created.id))
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql
                    .executeQuery(
                        """SELECT json_type(parameters,'$.on'), json_type(parameters,'$.volume')
                    FROM scenario_actions WHERE device_id='lamp-1' AND scenario_id='${created.id}'""",
                    ).use { rows ->
                        assertTrue(rows.next())
                        assertEquals("false", rows.getString(1))
                        assertEquals(null as String?, rows.getString(2))
                    }
                assertThrows(java.sql.SQLException::class.java) {
                    sql.execute("UPDATE scenario_actions SET parameters='[]'")
                }
            }
        }
    }

    @Test
    fun `invalid last action rolls back both scenario and previous steps`(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("test.db")
        val database = SqliteDatabase.open(file)
        val devices = SqliteDeviceRepository(database)
        val scenarios = SqliteScenarioRepository(database)
        val before = devices.list()
        assertThrows(InvalidDeviceState::class.java) {
            Scenario(
                "invalid",
                "Invalid",
                ScenarioType.USER,
                listOf(
                    ScenarioAction("lamp-1", DeviceUpdate(on = true)),
                    ScenarioAction("relay-1", DeviceUpdate(volume = 10)),
                ),
            ).also(scenarios::insert)
        }
        assertEquals(before, devices.list())
        DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
            db.createStatement().use { sql ->
                for (table in listOf("scenarios", "scenario_actions")) {
                    sql.executeQuery("SELECT count(*) FROM $table").use { rows ->
                        rows.next()
                        assertEquals(
                            if (table ==
                                "scenarios"
                            ) {
                                predefinedScenarios.size
                            } else {
                                predefinedScenarios.sumOf { it.actions.size }
                            },
                            rows.getInt(1),
                        )
                    }
                }
            }
        }
    }
}
