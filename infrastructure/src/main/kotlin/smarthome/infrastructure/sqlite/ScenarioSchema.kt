package smarthome.infrastructure.sqlite

import smarthome.domain.scenario.predefinedScenarios
import java.sql.Statement

/** Создаёт таблицы сценариев и действий, затем добавляет отсутствующие предустановленные сценарии из domain. */
internal fun initializeScenarioSchema(sql: Statement) {
    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS scenarios (
            id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, type TEXT NOT NULL,
            created_at TEXT NOT NULL, updated_at TEXT NOT NULL
        )
        """.trimIndent(),
    )

    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS scenario_actions (
            scenario_id TEXT NOT NULL REFERENCES scenarios(id) ON DELETE CASCADE,
            position INTEGER NOT NULL, action_type TEXT NOT NULL CHECK(action_type = 'DEVICE_STATE'),
            device_id TEXT NOT NULL REFERENCES devices(id),
            parameters TEXT NOT NULL CHECK (json_valid(parameters) AND json_type(parameters) = 'object'),
            PRIMARY KEY (scenario_id, position)
        )
        """.trimIndent(),
    )

    sql.connection.prepareStatement("SELECT 1 FROM scenarios WHERE id = ?").use { exists ->
        for (scenario in predefinedScenarios) {
            exists.setString(1, scenario.id)
            if (!exists.executeQuery().use { it.next() }) insertScenario(sql.connection, scenario)
        }
    }
}
