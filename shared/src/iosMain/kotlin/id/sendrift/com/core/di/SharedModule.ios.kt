package id.sendrift.com.core.di

import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.features.transfer.application.TransferStateMachine
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.relay.PrivateRelayInvitation
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import org.koin.core.KoinApplication
import platform.Foundation.NSBundle

fun initKoinForIos(
    syncBaseUrl: String? = null,
    useSimulatedDiscovery: Boolean = false,
    webSignalingUrl: String? = readBundleSignalingUrl(),
): KoinApplication =
    initKoin(
        driverFactory = DatabaseDriverFactory(),
        syncBaseUrl = syncBaseUrl,
        discoveryDriverFactory = LocalDiscoveryDriverFactory(),
        useSimulatedDiscovery = useSimulatedDiscovery,
        webSignalingUrl = webSignalingUrl,
    )

object SendriftIosContainer {
    fun start() {
        start(syncBaseUrl = null, useSimulatedDiscovery = false, webSignalingUrl = readBundleSignalingUrl())
    }

    fun start(
        syncBaseUrl: String?,
        useSimulatedDiscovery: Boolean = false,
        webSignalingUrl: String? = readBundleSignalingUrl(),
    ) {
        ensureKoinStarted(
            driverFactory = DatabaseDriverFactory(),
            syncBaseUrl = syncBaseUrl,
            discoveryDriverFactory = LocalDiscoveryDriverFactory(),
            useSimulatedDiscovery = useSimulatedDiscovery,
            webSignalingUrl = webSignalingUrl,
        )
    }

    fun getTransferStore(): SendriftTransferStore = SendriftSharedContainer.getTransferStore()

    fun getTransferStateMachine(): TransferStateMachine = SendriftSharedContainer.getTransferStateMachine()

    fun getHistoryRepository(): TransferHistoryRepository = SendriftSharedContainer.getHistoryRepository()

    fun getOfflineSyncEngine(): OfflineSyncEngine? = SendriftSharedContainer.getOfflineSyncEngine()

    fun getUpdateChecker(): UpdateChecker = SendriftSharedContainer.getUpdateChecker()

    fun normalizeRoomInput(value: String): String? {
        val input = value.trim()
        PrivateRelayInvitation.parse(input)?.let { return if (it.isHost) null else it.format() }
        return input.uppercase().takeIf { it.length == 6 && it.all { c -> c in 'A'..'Z' || c in '0'..'9' } }
    }
}

private fun readBundleSignalingUrl(): String? =
    (NSBundle.mainBundle.objectForInfoDictionaryKey("SendriftSignalingURL") as? String)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
