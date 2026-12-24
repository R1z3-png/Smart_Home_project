package smarthome.infrastructure.sqlite

import java.sql.Statement

/** Создаёт очередь запусков и снимки их действий. История сохраняется даже после удаления исходного сценария. */
internal fun initializeRunSchema(sql: Statement) {
    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS scenario_runs (
            id TEXT PRIMARY KEY NOT NULL,
            scenario_id TEXT NOT NULL,
            request_id TEXT UNIQUE NOT NULL,
            status TEXT NOT NULL CHECK(status IN ('PENDING','RUNNING','SUCCEEDED','FAILED','CANCELLED','MISSED')),
            completed_steps INTEGER NOT NULL DEFAULT 0,
            failed_step INTEGER, error TEXT, run_at_ms INTEGER
        )
        """.trimIndent(),
    )
    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS scenario_run_actions (
            run_id TEXT NOT NULL REFERENCES scenario_runs(id) ON DELETE CASCADE,
            position INTEGER NOT NULL, device_id TEXT NOT NULL,
            action_type TEXT NOT NULL CHECK(action_type='DEVICE_STATE'), parameters TEXT NOT NULL,
            PRIMARY KEY(run_id,position)
        )
        """.trimIndent(),
    )
    sql.execute("CREATE INDEX IF NOT EXISTS scenario_runs_status ON scenario_runs(status)")
}
