package id.sendrift.com.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.nio.file.Files
import java.nio.file.Path

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class DatabaseDriverFactory(
    private val dataDirectory: Path,
) {
    actual fun createDriver(): SqlDriver {
        Files.createDirectories(dataDirectory)
        val driver = JdbcSqliteDriver("jdbc:sqlite:${dataDirectory.resolve("sendrift.db").toAbsolutePath()}")
        try {
            SendriftDatabase(driver).transaction {
                val version =
                    driver
                        .executeQuery(
                            null,
                            "PRAGMA user_version",
                            { cursor ->
                                check(cursor.next().value)
                                QueryResult.Value(checkNotNull(cursor.getLong(0)))
                            },
                            0,
                        ).value
                val schema = SendriftDatabase.Schema
                check(version <= schema.version) { "This Sendrift database requires a newer version of the app" }
                if (version == 0L) {
                    schema.create(driver)
                } else if (version < schema.version) {
                    schema.migrate(driver, version, schema.version)
                }
                if (version < schema.version) {
                    driver.execute(null, "PRAGMA user_version = ${schema.version}", 0)
                }
            }
            return driver
        } catch (failure: Throwable) {
            driver.close()
            throw failure
        }
    }
}
