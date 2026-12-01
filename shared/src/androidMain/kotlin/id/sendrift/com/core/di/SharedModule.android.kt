package id.sendrift.com.core.di

import android.content.Context
import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.core.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.TransferStateMachine
import org.koin.core.Koin

fun initKoinForAndroid(
    context: Context,
    syncBaseUrl: String = DEFAULT_SYNC_BASE_URL,
    useSimulatedDiscovery: Boolean = false,
): Koin {
    val appContext = context.applicationContext
    return ensureKoinStarted(
        driverFactory = DatabaseDriverFactory(appContext),
        syncBaseUrl = syncBaseUrl,
        discoveryDriverFactory = LocalDiscoveryDriverFactory(appContext),
        useSimulatedDiscovery = useSimulatedDiscovery,
    )
}

object SendriftAndroidContainer {
    fun start(
        context: Context,
        syncBaseUrl: String = DEFAULT_SYNC_BASE_URL,
        useSimulatedDiscovery: Boolean = false,
    ) {
        initKoinForAndroid(
            context = context,
            syncBaseUrl = syncBaseUrl,
            useSimulatedDiscovery = useSimulatedDiscovery,
        )
    }

    fun getTransferStore(): SendriftTransferStore = SendriftSharedContainer.getTransferStore()

    fun getTransferStateMachine(): TransferStateMachine = SendriftSharedContainer.getTransferStateMachine()

    fun getHistoryRepository(): TransferHistoryRepository = SendriftSharedContainer.getHistoryRepository()

    fun getOfflineSyncEngine(): OfflineSyncEngine = SendriftSharedContainer.getOfflineSyncEngine()
}
