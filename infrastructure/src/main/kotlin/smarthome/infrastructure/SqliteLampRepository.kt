package smarthome.infrastructure

import smarthome.domain.Lamp
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.ResultSet

class SqliteLampRepository(databaseFile: Path) {
    private val url = "jdbc:sqlite:${databaseFile.toAbsolutePath()}"

    init {
        DriverManager.getConnection(url).use { connection ->
            connection.createStatement().use { sql ->
                sql.execute("PRAGMA foreign_keys = ON")
                connection.autoCommit = false
                try {
                    sql.execute("CREATE TABLE IF NOT EXISTS rooms (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
                    sql.execute(
                        """
                        CREATE TABLE IF NOT EXISTS lamps (
                            id TEXT PRIMARY KEY NOT NULL,
                            name TEXT NOT NULL,
                            room_id TEXT NOT NULL REFERENCES rooms(id),
                            is_on INTEGER NOT NULL CHECK (is_on IN (0, 1))
                        )
                        """.trimIndent()
                    )
                    val hasBrightness = sql.executeQuery("SELECT name FROM pragma_table_info('lamps') WHERE name = 'brightness'").use { it.next() }
                    if (!hasBrightness) {
                        sql.execute("ALTER TABLE lamps ADD COLUMN brightness INTEGER NOT NULL DEFAULT 100 CHECK (brightness BETWEEN 0 AND 100)")
                    }
                    sql.execute("INSERT INTO rooms VALUES ('room-1', 'Гостиная') ON CONFLICT(id) DO NOTHING")
                    sql.execute(
                        """
                        INSERT INTO lamps (id, name, room_id, is_on) VALUES ('lamp-1', 'Лампа', 'room-1', 0)
                        ON CONFLICT(id) DO NOTHING
                        """.trimIndent()
                    )
                    connection.commit()
                } catch (error: Exception) {
                    connection.rollback()
                    throw error
                }
            }
        }
    }

    fun list(): List<Lamp> = DriverManager.getConnection(url).use { connection ->
        connection.createStatement().use { sql ->
            sql.executeQuery("SELECT id, name, room_id, is_on, brightness FROM lamps ORDER BY id").use { rows ->
                buildList { while (rows.next()) add(rows.toLamp()) }
            }
        }
    }

    fun setPower(id: String, on: Boolean): Lamp? = updateState(id, on, null)

    fun updateState(id: String, on: Boolean?, brightness: Int?): Lamp? = DriverManager.getConnection(url).use { connection ->
        connection.prepareStatement(
            """
            UPDATE lamps SET is_on = COALESCE(?, is_on), brightness = COALESCE(?, brightness)
            WHERE id = ? RETURNING id, name, room_id, is_on, brightness
            """.trimIndent()
        ).use { sql ->
            sql.setObject(1, on?.let { if (it) 1 else 0 })
            sql.setObject(2, brightness)
            sql.setString(3, id)
            sql.executeQuery().use { rows -> if (rows.next()) rows.toLamp() else null }
        }
    }

    private fun ResultSet.toLamp() = Lamp(
        id = getString("id"),
        name = getString("name"),
        roomId = getString("room_id"),
        on = getInt("is_on") == 1,
        brightness = getInt("brightness"),
    )
}
