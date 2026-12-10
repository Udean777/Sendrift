package id.sendrift.com.core.di

import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import org.koin.dsl.koinApplication
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotNull

class SharedModuleDiTest {
    @Test
    fun `sendriftSharedModule resolves store without crashing when webSignalingUrl is null`() {
        val tempDir = Files.createTempDirectory("sendrift-di-test")
        val app =
            koinApplication {
                modules(
                    sendriftSharedModule(
                        driverFactory = DatabaseDriverFactory(tempDir),
                        webSignalingUrl = null,
                    ),
                )
            }
        try {
            assertNotNull(app.koin.get<LocalDiscoveryDriver>())
            assertNotNull(app.koin.get<SendriftTransferStore>())
        } finally {
            app.close()
            tempDir.toFile().deleteRecursively()
        }
    }
}
