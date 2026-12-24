package smarthome.infrastructure.sqlite

import smarthome.domain.device.Device
import smarthome.domain.device.Lamp
import smarthome.domain.device.Playback
import smarthome.domain.device.Relay
import smarthome.domain.device.Speaker
import smarthome.domain.device.Television
import smarthome.domain.repository.DeviceRepository
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

/** Читает устройства и сохраняет их состояние в общей и специализированных таблицах. */
class SqliteDeviceRepository(
    database: SqliteDatabase,
) : DeviceRepository {
    private val url = database.url

    /** Строит справочник названий комнат по идентификаторам для ответов API и событий SSE. */
    override fun roomNames(): Map<String, String> =
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql.executeQuery("SELECT id, name FROM rooms").use { rows ->
                    buildMap { while (rows.next()) put(rows.getString("id"), rows.getString("name")) }
                }
            }
        }

    /** Объединяет записи устройств и их состояний, сохраняя в выборке реле без отдельной таблицы. */
    override fun list(): List<Device> =
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql.executeQuery("$selectDevices ORDER BY d.id").use { rows ->
                    buildList { while (rows.next()) add(rows.toDevice()) } // собираем объект устройства из строки SQL
                }
            }
        }

    /** Открывает собственную транзакцию для ручного изменения устройства. */
    override fun updateState(
        id: String,
        transform: (Device) -> Device,
    ): Device? =
        writeTransaction(url) { transaction ->
            updateState(transaction.connection, id, transform)
        }

    /** Использует соединение вызывающего кода, чтобы шаг сценария и состояние устройства фиксировались вместе. */
    internal fun updateState(
        db: Connection,
        id: String,
        transform: (Device) -> Device,
    ): Device? {
        val current = findDevice(db, id) ?: return null
        val updated = transform(current)
        db.prepareStatement("UPDATE devices SET is_on = ? WHERE id = ?").use { sql ->
            sql.setBoolean(1, updated.on)
            sql.setString(2, id)
            sql.executeUpdate()
        }
        when (updated) {
            is Lamp ->
                db.prepareStatement("UPDATE light_state SET brightness = ? WHERE device_id = ?").use { sql ->
                    sql.setInt(1, updated.brightness)
                    sql.setString(2, id)
                    check(sql.executeUpdate() == 1)
                }
            is Television ->
                db.prepareStatement("UPDATE tv_state SET volume = ? WHERE device_id = ?").use { sql ->
                    sql.setInt(1, updated.volume)
                    sql.setString(2, id)
                    check(sql.executeUpdate() == 1)
                }
            is Speaker ->
                db.prepareStatement("UPDATE speaker_state SET volume = ?, playback = ? WHERE device_id = ?").use { sql ->
                    sql.setInt(1, updated.volume)
                    sql.setString(2, updated.playback.name)
                    sql.setString(3, id)
                    check(sql.executeUpdate() == 1)
                }
            is Relay -> Unit
        }
        return updated
    }
}

private val selectDevices =
    """
    SELECT d.*, l.brightness, COALESCE(t.volume, s.volume) AS volume, s.playback
    FROM devices d
    LEFT JOIN light_state l ON l.device_id = d.id
    LEFT JOIN tv_state t ON t.device_id = d.id
    LEFT JOIN speaker_state s ON s.device_id = d.id
    """.trimIndent()

/** Читает устройство по ID через уже открытое соединение. Отсутствующему устройству соответствует null. */
internal fun findDevice(
    db: Connection,
    id: String,
): Device? =
    db.prepareStatement("$selectDevices WHERE d.id = ?").use { sql ->
        sql.setString(1, id)
        sql.executeQuery().use { if (it.next()) it.toDevice() else null }
    }

/** Выбирает модель domain по типу устройства и заполняет её полями из результата JOIN. */
private fun ResultSet.toDevice(): Device {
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
