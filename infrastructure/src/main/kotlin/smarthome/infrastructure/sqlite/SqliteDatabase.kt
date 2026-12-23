package smarthome.infrastructure.sqlite

import org.flywaydb.core.Flyway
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
            Flyway
                .configure()
                .dataSource(url, null, null)
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .javaMigrations(V1__Smart_home_schema())
                .load()
                .migrate()
            return SqliteDatabase(url)
        }
    }
}
