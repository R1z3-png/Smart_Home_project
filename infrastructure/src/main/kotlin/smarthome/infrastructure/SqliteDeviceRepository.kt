package smarthome.infrastructure

import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement

class SqliteDeviceRepository(databaseFile: Path) {
    private val url = "jdbc:sqlite:${databaseFile.toAbsolutePath()}"

    private val selectDevices = """
        SELECT d.*, l.brightness, COALESCE(t.volume, s.volume) AS volume, s.playback
        FROM devices d
        LEFT JOIN light_state l ON l.device_id = d.id
        LEFT JOIN tv_state t ON t.device_id = d.id
        LEFT JOIN speaker_state s ON s.device_id = d.id
    """.trimIndent()

    init {
        writeTransaction(::initializeDeviceSchema)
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
            sql.executeQuery("$selectDevices ORDER BY d.id").use { rows ->
                buildList { while (rows.next()) add(rows.toDevice()) } // собираем объект устройства из строки SQL
            }
        }
    }

    fun updateState(id: String, patch: DeviceUpdate): VirtualDevice? = writeTransaction { transaction ->
        val db = transaction.connection
        val current = db.prepareStatement("$selectDevices WHERE d.id = ?").use { sql ->
            sql.setString(1, id)
            sql.executeQuery().use { if (it.next()) it.toDevice() else null }
        } ?: return@writeTransaction null
        val updated = patch.applyTo(current)
        db.prepareStatement("UPDATE devices SET is_on = ? WHERE id = ?").use { sql ->
            sql.setBoolean(1, updated.on)
            sql.setString(2, id)
            sql.executeUpdate()
        }
        when (updated) {
            is Lamp -> db.prepareStatement("UPDATE light_state SET brightness = ? WHERE device_id = ?").use { sql ->
                sql.setInt(1, updated.brightness)
                sql.setString(2, id)
                check(sql.executeUpdate() == 1)
            }
            is Television -> db.prepareStatement("UPDATE tv_state SET volume = ? WHERE device_id = ?").use { sql ->
                sql.setInt(1, updated.volume)
                sql.setString(2, id)
                check(sql.executeUpdate() == 1)
            }
            is Speaker -> db.prepareStatement("UPDATE speaker_state SET volume = ?, playback = ? WHERE device_id = ?").use { sql ->
                sql.setInt(1, updated.volume)
                sql.setString(2, updated.playback.name)
                sql.setString(3, id)
                check(sql.executeUpdate() == 1)
            }
            is Relay -> Unit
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
