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
            sql.executeQuery("SELECT id, name, room_id, is_on FROM lamps ORDER BY id").use { rows ->
                buildList { while (rows.next()) add(rows.toLamp()) }
            }
        }
    }

    fun setPower(id: String, on: Boolean): Lamp? = DriverManager.getConnection(url).use { connection ->
        connection.prepareStatement(
            "UPDATE lamps SET is_on = ? WHERE id = ? RETURNING id, name, room_id, is_on"
        ).use { sql ->
            sql.setInt(1, if (on) 1 else 0)
            sql.setString(2, id)
            sql.executeQuery().use { rows -> if (rows.next()) rows.toLamp() else null }
        }
    }

    private fun ResultSet.toLamp() = Lamp(
        id = getString("id"),
        name = getString("name"),
        roomId = getString("room_id"),
        on = getInt("is_on") == 1,
    )
}
