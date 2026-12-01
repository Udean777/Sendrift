package id.sendrift.com.core.di

import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.core.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.TransferStateMachine
import org.koin.core.KoinApplication

fun initKoinForIos(
    syncBaseUrl: String = DEFAULT_SYNC_BASE_URL,
    useSimulatedDiscovery: Boolean = false,
): KoinApplication =
    initKoin(
        driverFactory = DatabaseDriverFactory(),
        syncBaseUrl = syncBaseUrl,
        discoveryDriverFactory = LocalDiscoveryDriverFactory(),
        useSimulatedDiscovery = useSimulatedDiscovery,
    )

object SendriftIosContainer {
    fun start() {
        start(DEFAULT_SYNC_BASE_URL, useSimulatedDiscovery = false)
    }

    fun start(
        syncBaseUrl: String,
        useSimulatedDiscovery: Boolean = false,
    ) {
        ensureKoinStarted(
            driverFactory = DatabaseDriverFactory(),
            syncBaseUrl = syncBaseUrl,
            discoveryDriverFactory = LocalDiscoveryDriverFactory(),
            useSimulatedDiscovery = useSimulatedDiscovery,
        )
    }

    fun getTransferStore(): SendriftTransferStore = SendriftSharedContainer.getTransferStore()

    fun getTransferStateMachine(): TransferStateMachine = SendriftSharedContainer.getTransferStateMachine()

    fun getHistoryRepository(): TransferHistoryRepository = SendriftSharedContainer.getHistoryRepository()

    fun getOfflineSyncEngine(): OfflineSyncEngine = SendriftSharedContainer.getOfflineSyncEngine()
}
