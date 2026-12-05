package smarthome.infrastructure

import java.sql.Statement

internal fun initializeScenarioSchema(sql: Statement) {
    sql.execute("""
        CREATE TABLE IF NOT EXISTS scenarios (
            id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, type TEXT NOT NULL,
            created_at TEXT NOT NULL, updated_at TEXT NOT NULL
        )
    """.trimIndent())
    val legacy = sql.executeQuery("SELECT 1 FROM pragma_table_info('scenario_actions') WHERE name = 'power'").use { it.next() }
    if (legacy) sql.execute("ALTER TABLE scenario_actions RENAME TO scenario_actions_legacy")

    sql.execute("""
        CREATE TABLE IF NOT EXISTS scenario_actions (
            scenario_id TEXT NOT NULL REFERENCES scenarios(id) ON DELETE CASCADE,
            position INTEGER NOT NULL, action_type TEXT NOT NULL CHECK(action_type = 'DEVICE_STATE'),
            device_id TEXT NOT NULL REFERENCES devices(id),
            parameters TEXT NOT NULL CHECK (json_valid(parameters) AND json_type(parameters) = 'object'),
            PRIMARY KEY (scenario_id, position)
        )
    """.trimIndent())

    if (legacy) {
        // JSON merge patch omits SQL NULL fields while preserving explicit false and zero.
        sql.execute("""
            INSERT INTO scenario_actions (scenario_id, position, action_type, device_id, parameters)
            SELECT scenario_id, position, action_type, device_id,
                   json_patch('{}', json_object(
                       'on', json(CASE power WHEN 0 THEN 'false' WHEN 1 THEN 'true' END),
                       'brightness', brightness, 'volume', volume, 'playback', playback
                   ))
            FROM scenario_actions_legacy
        """.trimIndent())
        sql.execute("DROP TABLE scenario_actions_legacy")
    }
}
