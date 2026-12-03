package smarthome.infrastructure

import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement

class SqliteDeviceRepository(databaseFile: Path) {
    private val url = "jdbc:sqlite:${databaseFile.toAbsolutePath()}"

    init {
        writeTransaction { sql ->
            sql.execute("CREATE TABLE IF NOT EXISTS rooms (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
            sql.execute("INSERT INTO rooms VALUES ('room-1', 'Гостиная') ON CONFLICT(id) DO NOTHING")
            sql.execute(
                """
                CREATE TABLE IF NOT EXISTS devices (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    room_id TEXT NOT NULL REFERENCES rooms(id),
                    type TEXT NOT NULL CHECK (type IN ('LIGHT', 'RELAY', 'TV', 'SPEAKER')),
                    is_on INTEGER NOT NULL CHECK (is_on IN (0, 1)),
                    brightness INTEGER CHECK (brightness BETWEEN 0 AND 100),
                    volume INTEGER CHECK (volume BETWEEN 0 AND 100),
                    playback TEXT CHECK (playback IN ('STOPPED', 'PLAYING', 'PAUSED')),
                    CHECK ((brightness IS NOT NULL) = (type = 'LIGHT')),
                    CHECK ((volume IS NOT NULL) = (type IN ('TV', 'SPEAKER'))),
                    CHECK ((playback IS NOT NULL) = (type = 'SPEAKER')),
                    CHECK (type <> 'SPEAKER' OR is_on = 1 OR playback = 'STOPPED')
                )
                """.trimIndent()
            )
            migrateLegacyTables(sql)
            sql.execute(
                """
                INSERT INTO devices (id, name, room_id, type, is_on, brightness, volume, playback) VALUES
                    ('lamp-1', 'Лампа', 'room-1', 'LIGHT', 0, 100, NULL, NULL),
                    ('relay-1', 'Реле', 'room-1', 'RELAY', 0, NULL, NULL, NULL),
                    ('tv-1', 'Телевизор', 'room-1', 'TV', 0, NULL, 0, NULL),
                    ('speaker-1', 'Колонка', 'room-1', 'SPEAKER', 0, NULL, 0, 'STOPPED')
                ON CONFLICT(id) DO NOTHING
                """.trimIndent()
            )
        }
    }

    private fun migrateLegacyTables(sql: Statement) {
        val tables = sql.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { rows ->
            buildSet { while (rows.next()) add(rows.getString("name")) }
        }
        if ("lamps" in tables) {
            val hasBrightness = sql.executeQuery("SELECT 1 FROM pragma_table_info('lamps') WHERE name = 'brightness'").use { it.next() }
            val level = if (hasBrightness) "brightness" else "100"
            sql.execute(
                "INSERT INTO devices (id, name, room_id, type, is_on, brightness) " +
                    "SELECT id, name, room_id, 'LIGHT', is_on, $level FROM lamps"
            )
            sql.execute("DROP TABLE lamps")
        }
        if ("appliances" in tables) {
            sql.execute(
                """
                INSERT INTO devices (id, name, room_id, type, is_on, volume, playback)
                SELECT id, name, room_id, type, is_on, volume,
                       CASE WHEN type = 'SPEAKER' AND is_on = 0 THEN 'STOPPED' ELSE playback END
                FROM appliances
                """.trimIndent()
            )
            sql.execute("DROP TABLE appliances")
        }
    }

    private fun <T> writeTransaction(block: (Statement) -> T): T = DriverManager.getConnection(url).use { db ->
        db.createStatement().use { sql ->
            sql.execute("PRAGMA foreign_keys = ON") // проверка связки комнаты и устройства в ней
            sql.execute("BEGIN IMMEDIATE")
            try {
                val result = block(sql)
                sql.execute("COMMIT")
                result
            } catch (error: Exception) {
                sql.execute("ROLLBACK") // при exception отменяем результат всей транзакции
                throw error
            }
        }
    }

    fun list(): List<VirtualDevice> = DriverManager.getConnection(url).use { db ->
        db.createStatement().use { sql ->
            sql.executeQuery("SELECT * FROM devices ORDER BY id").use { rows ->
                buildList { while (rows.next()) add(rows.toDevice()) } // собираем объект устройства из строки SQL
            }
        }
    }

    fun updateState(id: String, patch: DeviceUpdate): VirtualDevice? = writeTransaction { transaction ->
        val db = transaction.connection
        val current = db.prepareStatement("SELECT * FROM devices WHERE id = ?").use { sql ->
            sql.setString(1, id)
            sql.executeQuery().use { if (it.next()) it.toDevice() else null }
        } ?: return@writeTransaction null
        val updated = patch.applyTo(current)
        db.prepareStatement("UPDATE devices SET is_on = ?, brightness = ?, volume = ?, playback = ? WHERE id = ?").use { sql ->
            sql.setBoolean(1, updated.on)
            sql.setObject(2, (updated as? Lamp)?.brightness)
            sql.setObject(3, when (updated) {
                is Television -> updated.volume
                is Speaker -> updated.volume
                else -> null
            })
            sql.setString(4, (updated as? Speaker)?.playback?.name)
            sql.setString(5, id)
            sql.executeUpdate()
        }
        updated
    }

    private fun ResultSet.toDevice(): VirtualDevice {
        val id = getString("id")
        val name = getString("name")
        val room = getString("room_id")
        val on = getBoolean("is_on")
        return when (getString("type")) {
            "LIGHT" -> Lamp(id, name, room, on, getInt("brightness"))
            "RELAY" -> Relay(id, name, room, on)
            "TV" -> Television(id, name, room, on, getInt("volume"))
            "SPEAKER" -> Speaker(id, name, room, on, getInt("volume"), Playback.valueOf(getString("playback")))
            else -> error("Unknown stored device type")
        }
    }
}
