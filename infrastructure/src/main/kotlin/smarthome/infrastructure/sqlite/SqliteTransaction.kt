package smarthome.infrastructure.sqlite

import java.sql.DriverManager
import java.sql.Statement

/** Включает внешние ключи и резервирует запись через BEGIN IMMEDIATE. При успехе фиксирует все изменения, при исключении откатывает их. */
internal fun <T> writeTransaction(
    url: String,
    block: (Statement) -> T,
): T =
    DriverManager.getConnection(url).use { db ->
        db.createStatement().use { sql ->
            sql.execute("PRAGMA foreign_keys = ON") // проверка связки комнаты и устройства в ней
            sql.execute("BEGIN IMMEDIATE")
            try {
                val result = block(sql)
                sql.execute("COMMIT")
                result
            } catch (error: Exception) {
                sql.execute("ROLLBACK") // при exception отменяем результат всей транзакции
                throw error
            }
        }
    }
