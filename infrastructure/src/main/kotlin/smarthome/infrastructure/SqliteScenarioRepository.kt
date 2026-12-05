package smarthome.infrastructure

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import smarthome.domain.*
import java.nio.file.Path
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID

class SqliteScenarioRepository(databaseFile: Path, private val devices: SqliteDeviceRepository) {
    private val url = "jdbc:sqlite:${databaseFile.toAbsolutePath()}"

    private val json = jacksonObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL)

    init {
        writeTransaction(url) { sql ->
            initializeScenarioSchema(sql)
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
            INSERT INTO scenario_actions (scenario_id, position, action_type, device_id, parameters)
            VALUES (?, ?, 'DEVICE_STATE', ?, ?)
        """.trimIndent()).use { insert ->
            actions.forEachIndexed { index, action ->
                val device = devices.find(sql.connection, action.deviceId) ?: throw InvalidScenario("Unknown device: ${action.deviceId}")
                action.state.validateFor(device)
                insert.setString(1, scenario.id)
                insert.setInt(2, index)
                insert.setString(3, action.deviceId)
                insert.setString(4, json.writeValueAsString(action.state))
                insert.executeUpdate()
            }
        }
        scenario
    }

    fun find(id: String): Scenario? = DriverManager.getConnection(url).use { db ->
        db.prepareStatement("""
            SELECT s.name, s.type, a.device_id, a.parameters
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
                        val state = json.readValue<DeviceUpdate>(rows.getString("parameters"))
                        add(ScenarioAction(rows.getString("device_id"), state))
                    } while (rows.next())
                }
                Scenario(id, name, type, actions)
            }
        }
    }
}
