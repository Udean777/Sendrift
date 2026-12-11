package id.sendrift.com.core.di

import app.cash.sqldelight.db.SqlDriver
import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.WebRelayBridge
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Path

class DesktopSendrift(
    dataDirectory: Path = DesktopDirectories.data,
    downloadsDirectory: Path = DesktopDirectories.downloads,
    webSignalingUrl: String? =
        System.getenv("SENDRIFT_SIGNALING_URL")
            ?: System.getProperty("sendrift.signaling.url"),
) {
    private val job = SupervisorJob()
    private val app =
        koinApplication {
            modules(
                sendriftSharedModule(
                    driverFactory = DatabaseDriverFactory(dataDirectory),
                    discoveryDriverFactory = LocalDiscoveryDriverFactory(dataDirectory, downloadsDirectory),
                    webSignalingUrl = webSignalingUrl,
                ),
                module {
                    single { CoroutineScope(job + Dispatchers.Main.immediate) }
                },
            )
        }

    private val database = app.koin.get<SqlDriver>()
    val store: SendriftTransferStore = app.koin.get()
    val updateChecker: UpdateChecker = app.koin.get()

    suspend fun close() {
        store.clear()
        try {
            try {
                app.koin.getOrNull<WebRelayBridge>()?.close()
            } finally {
                app.koin.get<LocalDiscoveryDriver>().stop()
            }
        } finally {
            job.cancelAndJoin()
            try {
                app.koin.get<PeerSessionTransport>().stopServer()
            } finally {
                updateChecker.close()
                app.koin.getOrNull<HttpClient>()?.close()
                database.close()
                app.close()
            }
        }
    }
}
