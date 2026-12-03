package smarthome.infrastructure

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import java.sql.Statement

class SqliteDeviceRepositoryTest {
    @TempDir lateinit var directory: Path
    private val file get() = directory.resolve("home.db")

    private fun sql(block: (Statement) -> Unit) {
        DriverManager.getConnection("jdbc:sqlite:$file").use { db -> db.createStatement().use(block) }
    }

    private fun legacyTables(withBrightness: Boolean) = sql { db ->
        val extra = if (withBrightness) ", brightness INTEGER" else ""
        val value = if (withBrightness) ", 40" else ""
        db.execute("CREATE TABLE lamps (id TEXT PRIMARY KEY, name TEXT, room_id TEXT, is_on INTEGER$extra)")
        db.execute("INSERT INTO lamps VALUES ('lamp-1', 'Original', 'room-1', 1$value)")
        db.execute("CREATE TABLE appliances (id TEXT PRIMARY KEY, name TEXT, room_id TEXT, type TEXT, is_on INTEGER, volume INTEGER, playback TEXT)")
    }

    @Test
    fun `migration preserves devices and removes old tables only after copying`() {
        legacyTables(true)
        sql { it.execute("INSERT INTO appliances VALUES ('speaker-1','Music','room-1','SPEAKER',0,37,'PLAYING')") }
        val devices = SqliteDeviceRepository(file).list()
        assertEquals(4, devices.size)
        assertEquals(Lamp("lamp-1", "Original", "room-1", true, 40), devices.filterIsInstance<Lamp>().single())
        assertEquals(Speaker("speaker-1", "Music", "room-1", volume = 37), devices.filterIsInstance<Speaker>().single())
        assertEquals(devices, SqliteDeviceRepository(file).list())
        sql { db ->
            db.executeQuery("SELECT count(*) FROM sqlite_master WHERE name IN ('lamps','appliances')").use {
                assertTrue(it.next())
                assertEquals(0, it.getInt(1))
            }
        }
    }

    @Test
    fun `legacy lamp without brightness starts at full brightness`() {
        legacyTables(false)
        val lamp = SqliteDeviceRepository(file).list().filterIsInstance<Lamp>().single()
        assertTrue(lamp.on)
        assertEquals(100, lamp.brightness)
    }

    @Test
    fun `id collision rolls back entire migration`() {
        legacyTables(true)
        sql { it.execute("INSERT INTO appliances VALUES ('lamp-1','Other','room-1','RELAY',0,NULL,NULL)") }
        assertThrows(SQLException::class.java) { SqliteDeviceRepository(file) }
        sql { db ->
            for (table in listOf("lamps", "appliances")) {
                db.executeQuery("SELECT id FROM $table").use { assertTrue(it.next()); assertEquals("lamp-1", it.getString(1)) }
            }
        }
    }

    @Test
    fun `unknown device leaves all states unchanged`() {
        val repo = SqliteDeviceRepository(file)
        val before = repo.list()
        assertNull(repo.updateState("missing", DeviceUpdate(on = true)))
        assertEquals(before, repo.list())
    }
}