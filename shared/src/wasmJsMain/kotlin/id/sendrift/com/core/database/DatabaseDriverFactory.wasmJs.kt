package id.sendrift.com.core.database

import app.cash.sqldelight.db.SqlDriver

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual class DatabaseDriverFactory {
    actual fun createDriver(): SqlDriver {
        error("SQLDelight SqlDriver is not used on wasmJs; use IndexedDbTransferHistoryRepository instead.")
    }
}
