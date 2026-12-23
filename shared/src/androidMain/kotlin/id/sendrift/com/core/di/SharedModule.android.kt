package id.sendrift.com.core.di

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.features.transfer.application.TransferStateMachine
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import org.koin.core.Koin

private const val META_DATA_SIGNALING_URL = "id.sendrift.com.SIGNALING_URL"

fun initKoinForAndroid(
    context: Context,
    syncBaseUrl: String? = null,
    useSimulatedDiscovery: Boolean = false,
    webSignalingUrl: String? = readManifestSignalingUrl(context),
): Koin {
    val appContext = context.applicationContext
    return ensureKoinStarted(
        driverFactory = DatabaseDriverFactory(appContext),
        syncBaseUrl = syncBaseUrl,
        discoveryDriverFactory = LocalDiscoveryDriverFactory(appContext),
        useSimulatedDiscovery = useSimulatedDiscovery,
        webSignalingUrl = webSignalingUrl,
    )
}

object SendriftAndroidContainer {
    fun start(
        context: Context,
        syncBaseUrl: String? = null,
        useSimulatedDiscovery: Boolean = false,
        webSignalingUrl: String? = readManifestSignalingUrl(context),
    ) {
        initKoinForAndroid(
            context = context,
            syncBaseUrl = syncBaseUrl,
            useSimulatedDiscovery = useSimulatedDiscovery,
            webSignalingUrl = webSignalingUrl,
        )
    }

    fun getTransferStore(): SendriftTransferStore = SendriftSharedContainer.getTransferStore()

    fun getTransferStateMachine(): TransferStateMachine = SendriftSharedContainer.getTransferStateMachine()

    fun getHistoryRepository(): TransferHistoryRepository = SendriftSharedContainer.getHistoryRepository()

    fun getOfflineSyncEngine(): OfflineSyncEngine? = SendriftSharedContainer.getOfflineSyncEngine()

    fun getUpdateChecker(): UpdateChecker = SendriftSharedContainer.getUpdateChecker()
}

private fun readManifestSignalingUrl(context: Context): String? =
    runCatching {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val appInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(
                    appContext.packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(appContext.packageName, PackageManager.GET_META_DATA)
            }
        appInfo.metaData
            ?.getString(META_DATA_SIGNALING_URL)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()
