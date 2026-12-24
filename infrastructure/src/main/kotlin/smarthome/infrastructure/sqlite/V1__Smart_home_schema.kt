package smarthome.infrastructure.sqlite

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context
import java.sql.Statement

/** Первая миграция. Flyway определяет версию и описание по имени класса. */
@Suppress("ktlint:standard:class-naming")
internal class V1__Smart_home_schema : BaseJavaMigration() {
    /** Создаёт таблицы в порядке зависимостей, распознаёт старый формат запусков и проверяет внешние ключи. */
    override fun migrate(context: Context) {
        context.connection.createStatement().use { sql ->
            initializeDeviceSchema(sql)
            initializeScenarioSchema(sql)
            val legacyRuns =
                sql.executeQuery("PRAGMA table_info(scenario_runs)").use { rows ->
                    val columns = buildSet { while (rows.next()) add(rows.getString("name")) }
                    columns.isNotEmpty() && "run_at_ms" !in columns
                }
            if (legacyRuns) upgradeRuns(sql) else initializeRunSchema(sql)
            initializeScheduleSchema(sql)
            sql.executeQuery("PRAGMA foreign_key_check").use { rows ->
                check(!rows.next()) { "Invalid references in migrated database" }
            }
        }
    }

    /** Пересоздаёт таблицы для расширения ограничения CHECK, сохраняя историю запусков и копии действий. */
    private fun upgradeRuns(sql: Statement) {
        sql.execute("ALTER TABLE scenario_run_actions RENAME TO old_run_actions")
        sql.execute("ALTER TABLE scenario_runs RENAME TO old_runs")
        sql.execute("DROP INDEX IF EXISTS scenario_runs_status")
        initializeRunSchema(sql)
        val fields = "id, scenario_id, request_id, status, completed_steps, failed_step, error"
        sql.execute("INSERT INTO scenario_runs ($fields) SELECT $fields FROM old_runs")
        val actions = "run_id, position, device_id, action_type, parameters"
        sql.execute("INSERT INTO scenario_run_actions ($actions) SELECT $actions FROM old_run_actions")
        sql.execute("DROP TABLE old_run_actions")
        sql.execute("DROP TABLE old_runs")
    }
}
