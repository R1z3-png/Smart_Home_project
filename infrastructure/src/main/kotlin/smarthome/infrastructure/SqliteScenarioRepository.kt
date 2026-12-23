package smarthome.infrastructure

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import smarthome.domain.DeviceUpdate
import smarthome.domain.InvalidScenario
import smarthome.domain.PredefinedScenarioChange
import smarthome.domain.Scenario
import smarthome.domain.ScenarioAction
import smarthome.domain.ScenarioSummary
import smarthome.domain.ScenarioType
import smarthome.domain.repository.ScenarioRepository
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID

class SqliteScenarioRepository(
    database: SqliteDatabase,
) : ScenarioRepository {
    private val url = database.url

    override fun create(
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario =
        writeTransaction(url) { sql ->
            require(name.isNotBlank() && actions.isNotEmpty())
            val scenario = Scenario(UUID.randomUUID().toString(), name, ScenarioType.USER, actions)
            insertScenario(sql.connection, scenario)
            scenario
        }

    private fun isEditable(
        db: Connection,
        id: String,
    ): Boolean =
        db.prepareStatement("SELECT type FROM scenarios WHERE id=?").use {
            it.setString(1, id)
            it.executeQuery().use { rows ->
                if (!rows.next()) return false
                if (rows.getString("type") != ScenarioType.USER.name) throw PredefinedScenarioChange()
                true
            }
        }

    override fun replace(
        id: String,
        name: String,
        actions: List<ScenarioAction>,
    ): Scenario? =
        writeTransaction(url) { sql ->
            require(name.isNotBlank() && actions.isNotEmpty())
            val db = sql.connection
            if (!isEditable(db, id)) return@writeTransaction null
            db.prepareStatement("UPDATE scenarios SET name=?, updated_at=? WHERE id=?").use {
                it.setString(1, name)
                it.setString(2, Instant.now().toString())
                it.setString(3, id)
                it.executeUpdate()
            }
            db.prepareStatement("DELETE FROM scenario_actions WHERE scenario_id=?").use {
                it.setString(1, id)
                it.executeUpdate()
            }
            val updated = Scenario(id, name, ScenarioType.USER, actions)
            insertActions(db, updated)
            updated
        }

    override fun delete(id: String): Boolean =
        writeTransaction(url) { sql ->
            val db = sql.connection
            if (!isEditable(db, id)) return@writeTransaction false
            db.prepareStatement("DELETE FROM scenarios WHERE id=?").use {
                it.setString(1, id)
                it.executeUpdate() == 1
            }
        }

    override fun list(): List<ScenarioSummary> =
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use { sql ->
                sql.executeQuery("SELECT id, name, type FROM scenarios ORDER BY type, created_at, id").use { rows ->
                    buildList {
                        while (rows.next()) {
                            add(ScenarioSummary(rows.getString("id"), rows.getString("name"), ScenarioType.valueOf(rows.getString("type"))))
                        }
                    }
                }
            }
        }

    override fun find(id: String): Scenario? =
        DriverManager.getConnection(url).use { db ->
            db
                .prepareStatement(
                    """
                    SELECT s.name, s.type, a.device_id, a.parameters
                    FROM scenarios s JOIN scenario_actions a ON a.scenario_id = s.id
                    WHERE s.id = ? ORDER BY a.position
                    """.trimIndent(),
                ).use { sql ->
                    sql.setString(1, id)
                    sql.executeQuery().use { rows ->
                        if (!rows.next()) return null
                        val name = rows.getString("name")
                        val type = ScenarioType.valueOf(rows.getString("type"))
                        val actions =
                            buildList {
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

private val json = jacksonObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL)

internal fun insertScenario(
    db: Connection,
    scenario: Scenario,
) {
    val now = Instant.now().toString()
    db.prepareStatement("INSERT INTO scenarios (id, name, type, created_at, updated_at) VALUES (?, ?, ?, ?, ?)").use {
        it.setString(1, scenario.id)
        it.setString(2, scenario.name)
        it.setString(3, scenario.type.name)
        it.setString(4, now)
        it.setString(5, now)
        it.executeUpdate()
    }
    insertActions(db, scenario)
}

private fun insertActions(
    db: Connection,
    scenario: Scenario,
) {
    db
        .prepareStatement(
            """
            INSERT INTO scenario_actions (scenario_id, position, action_type, device_id, parameters)
            VALUES (?, ?, 'DEVICE_STATE', ?, ?)
            """.trimIndent(),
        ).use { insert ->
            scenario.actions.forEachIndexed { index, action ->
                val device = findDevice(db, action.deviceId) ?: throw InvalidScenario("Unknown device: ${action.deviceId}")
                action.state.validateFor(device)
                insert.setString(1, scenario.id)
                insert.setInt(2, index)
                insert.setString(3, action.deviceId)
                insert.setString(4, json.writeValueAsString(action.state))
                insert.executeUpdate()
            }
        }
}
