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
    fun `wide devices table is split and type-specific state survives reopening`() {
        sql { db ->
            db.execute("CREATE TABLE devices (id TEXT PRIMARY KEY, name TEXT, room_id TEXT, type TEXT, is_on INTEGER, brightness INTEGER, volume INTEGER, playback TEXT)")
            db.execute("""
                INSERT INTO devices VALUES
                    ('lamp-1','Desk','room-1','LIGHT',1,27,NULL,NULL),
                    ('tv-1','Screen','room-1','TV',0,NULL,74,NULL),
                    ('speaker-1','Music','room-1','SPEAKER',1,NULL,53,'PAUSED'),
                    ('relay-1','Switch','room-1','RELAY',1,NULL,NULL,NULL)
            """.trimIndent())
        }
        val expected = listOf(
            Lamp("lamp-1", "Desk", "room-1", true, 27),
            Relay("relay-1", "Switch", "room-1", true),
            Speaker("speaker-1", "Music", "room-1", true, 53, Playback.PAUSED),
            Television("tv-1", "Screen", "room-1", false, 74)
        )
        repeat(2) { assertEquals(expected, SqliteDeviceRepository(file).list()) }
        sql { db ->
            db.execute("PRAGMA foreign_keys = ON")
            db.executeQuery("SELECT name FROM pragma_table_info('devices')").use { rows ->
                assertEquals(setOf("id", "name", "room_id", "type", "is_on"), buildSet {
                    while (rows.next()) add(rows.getString(1))
                })
            }
            assertThrows(SQLException::class.java) {
                db.execute("INSERT INTO light_state(device_id,brightness) VALUES ('relay-1',100)")
            }
        }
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