package smarthome.infrastructure

import java.nio.file.Files
import java.nio.file.Path

class SqliteDatabase private constructor(
    internal val url: String,
) {
    companion object {
        fun open(file: Path): SqliteDatabase {
            val path = file.toAbsolutePath()
            Files.createDirectories(path.parent)
            val url = "jdbc:sqlite:$path"
            writeTransaction(url) { sql ->
                initializeDeviceSchema(sql)
                initializeScenarioSchema(sql)
                initializeRunSchema(sql)
                initializeScheduleSchema(sql)
            }
            return SqliteDatabase(url)
        }
    }
}
