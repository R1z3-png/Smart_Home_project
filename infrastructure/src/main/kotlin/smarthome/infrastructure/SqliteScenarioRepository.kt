package smarthome.infrastructure

import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID

class SqliteScenarioRepository(databaseFile: Path, private val devices: SqliteDeviceRepository) {
    private val url = "jdbc:sqlite:${databaseFile.toAbsolutePath()}"

    init {
        writeTransaction(url) { sql ->
            sql.execute("""
                CREATE TABLE IF NOT EXISTS scenarios (
                    id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, type TEXT NOT NULL,
                    created_at TEXT NOT NULL, updated_at TEXT NOT NULL
                )
            """.trimIndent())
            sql.execute("""
                CREATE TABLE IF NOT EXISTS scenario_actions (
                    scenario_id TEXT NOT NULL REFERENCES scenarios(id) ON DELETE CASCADE,
                    position INTEGER NOT NULL, action_type TEXT NOT NULL CHECK(action_type = 'DEVICE_STATE'),
                    device_id TEXT NOT NULL REFERENCES devices(id),
                    power INTEGER, brightness INTEGER, volume INTEGER, playback TEXT,
                    PRIMARY KEY (scenario_id, position)
                )
            """.trimIndent())
        }
    }

    fun create(name: String, actions: List<ScenarioAction>): Scenario = writeTransaction(url) { sql ->
        require(name.isNotBlank() && actions.isNotEmpty())
        val scenario = Scenario(UUID.randomUUID().toString(), name, ScenarioType.USER, actions)
        val now = Instant.now().toString()
        sql.connection.prepareStatement("INSERT INTO scenarios VALUES (?, ?, 'USER', ?, ?)").use {
            it.setString(1, scenario.id)
            it.setString(2, name)
            it.setString(3, now)
            it.setString(4, now)
            it.executeUpdate()
        }
        sql.connection.prepareStatement("""
            INSERT INTO scenario_actions (scenario_id, position, action_type, device_id, power, brightness, volume, playback)
            VALUES (?, ?, 'DEVICE_STATE', ?, ?, ?, ?, ?)
        """.trimIndent()).use { insert ->
            actions.forEachIndexed { index, action ->
                val device = devices.find(sql.connection, action.deviceId) ?: throw InvalidScenario("Unknown device: ${action.deviceId}")
                action.state.validateFor(device)
                insert.setString(1, scenario.id)
                insert.setInt(2, index)
                insert.setString(3, action.deviceId)
                insert.setObject(4, action.state.on)
                insert.setObject(5, action.state.brightness)
                insert.setObject(6, action.state.volume)
                insert.setString(7, action.state.playback?.name)
                insert.executeUpdate()
            }
        }
        scenario
    }

    fun find(id: String): Scenario? = DriverManager.getConnection(url).use { db ->
        db.prepareStatement("""
            SELECT s.name, s.type, a.device_id, a.power, a.brightness, a.volume, a.playback
            FROM scenarios s JOIN scenario_actions a ON a.scenario_id = s.id
            WHERE s.id = ? ORDER BY a.position
        """.trimIndent()).use { sql ->
            sql.setString(1, id)
            sql.executeQuery().use { rows ->
                if (!rows.next()) return null
                val name = rows.getString("name")
                val type = ScenarioType.valueOf(rows.getString("type"))
                val actions = buildList {
                    do {
                        val state = DeviceUpdate(
                            on = rows.getObject("power")?.let { rows.getBoolean("power") },
                            brightness = rows.getObject("brightness") as Int?,
                            volume = rows.getObject("volume") as Int?,
                            playback = rows.getString("playback")?.let(Playback::valueOf)
                        )
                        add(ScenarioAction(rows.getString("device_id"), state))
                    } while (rows.next())
                }
                Scenario(id, name, type, actions)
            }
        }
    }
}
