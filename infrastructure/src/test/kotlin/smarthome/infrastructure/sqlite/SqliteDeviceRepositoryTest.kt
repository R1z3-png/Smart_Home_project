package smarthome.infrastructure.sqlite

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.DeviceUpdate
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import java.sql.Statement

class SqliteDeviceRepositoryTest {
    @TempDir lateinit var directory: Path
    private val file get() = directory.resolve("home.db")

    @Test
    fun `room names are read from the database`() {
        val repo = SqliteDeviceRepository(SqliteDatabase.open(file))
        sql { it.execute("INSERT INTO rooms(id, name) VALUES ('room-2', 'Kitchen')") }
        assertEquals("Kitchen", repo.roomNames()["room-2"])
    }

    private fun sql(block: (Statement) -> Unit) {
        DriverManager.getConnection("jdbc:sqlite:$file").use { db -> db.createStatement().use(block) }
    }

    @Test
    fun `state tables enforce device types`() {
        SqliteDatabase.open(file)
        sql { db ->
            db.execute("PRAGMA foreign_keys = ON")
            db.executeQuery("SELECT name FROM pragma_table_info('devices')").use { rows ->
                assertEquals(
                    setOf("id", "name", "room_id", "type", "is_on"),
                    buildSet {
                        while (rows.next()) add(rows.getString(1))
                    },
                )
            }
            assertThrows(SQLException::class.java) {
                db.execute("INSERT INTO light_state(device_id,brightness) VALUES ('relay-1',100)")
            }
        }
    }

    @Test
    fun `unknown device leaves all states unchanged`() {
        val repo = SqliteDeviceRepository(SqliteDatabase.open(file))
        val before = repo.list()
        assertNull(repo.updateState("missing", DeviceUpdate(on = true)))
        assertEquals(before, repo.list())
    }
}
