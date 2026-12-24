package smarthome.infrastructure.sqlite

import java.sql.Statement

/** Создаёт недельные расписания. Уникальность сочетания сценария, времени и дней проверяется только для активных правил. */
internal fun initializeScheduleSchema(sql: Statement) {
    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS schedules (
            id TEXT PRIMARY KEY NOT NULL,
            scenario_id TEXT NOT NULL REFERENCES scenarios(id) ON DELETE CASCADE,
            time TEXT NOT NULL, days TEXT NOT NULL, time_zone TEXT NOT NULL DEFAULT 'Europe/Moscow',
            next_at_ms INTEGER, last_run_id TEXT REFERENCES scenario_runs(id)
        )
        """.trimIndent(),
    )
    // A disabled rule has no next occurrence. Days are stored in calendar order.
    sql.execute(
        """CREATE UNIQUE INDEX IF NOT EXISTS active_schedule
        ON schedules(scenario_id,time,days) WHERE next_at_ms IS NOT NULL""",
    )
}
