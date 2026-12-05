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
                        assertEquals(0, rows.getInt(1))
                    }
                }
            }
        }
    }
}