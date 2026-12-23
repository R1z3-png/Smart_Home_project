package smarthome.infrastructure.sqlite

import java.sql.DriverManager
import java.sql.Statement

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
