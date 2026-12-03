package smarthome.infrastructure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class SqliteLampRepositoryTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `lamp power survives reopening the file without duplicating seed data`() {
        val file = directory.resolve("home.db")
        val repository = SqliteLampRepository(file)
        val lamp = repository.list().single()
        assertFalse(lamp.on)
        assertEquals(lamp.setPower(true), repository.setPower(lamp.id, true))

        val reopened = SqliteLampRepository(file)
        assertEquals(listOf(lamp.setPower(true)), reopened.list())
        assertEquals(lamp.setPower(true), reopened.setPower(lamp.id, true))
        assertEquals(lamp, reopened.setPower(lamp.id, false))
        assertEquals(listOf(lamp), SqliteLampRepository(file).list())
    }

    @Test
    fun `existing lamp gains full brightness and retains power`() {
        val file = directory.resolve("legacy.db")
        java.sql.DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
            db.createStatement().use { sql ->
                sql.execute("CREATE TABLE lamps (id TEXT PRIMARY KEY, name TEXT, room_id TEXT, is_on INTEGER)")
                sql.execute("INSERT INTO lamps VALUES ('lamp-1', 'Original', 'room-1', 1)")
            }
        }
        val migrated = SqliteLampRepository(file).list().single()
        assertEquals("Original", migrated.name)
        assertEquals(true, migrated.on)
        assertEquals(100, migrated.brightness)
    }

    @Test
    fun `unknown device leaves stored lamps unchanged`() {
        val repository = SqliteLampRepository(directory.resolve("home.db"))
        val before = repository.list()
        assertNull(repository.setPower("missing", true))
        assertEquals(before, repository.list())
    }
}
