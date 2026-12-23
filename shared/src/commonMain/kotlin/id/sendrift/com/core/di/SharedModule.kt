package id.sendrift.com.core.di

import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.core.network.InMemoryTokenProvider
import id.sendrift.com.core.network.TokenProvider
import id.sendrift.com.core.network.createPlatformHttpClientEngine
import id.sendrift.com.core.network.createSendriftHttpClient
import id.sendrift.com.core.time.currentTimeMillis
import id.sendrift.com.features.transfer.application.TransferStateMachine
import id.sendrift.com.features.transfer.application.sync.ConflictResolver
import id.sendrift.com.features.transfer.application.sync.DefaultConflictResolver
import id.sendrift.com.features.transfer.application.sync.OfflineSyncEngine
import id.sendrift.com.features.transfer.application.sync.PendingSyncQueue
import id.sendrift.com.features.transfer.application.sync.SendriftSyncApi
import id.sendrift.com.features.transfer.data.ChunkedLoopbackTransport
import id.sendrift.com.features.transfer.data.CompositeDiscoveryDriver
import id.sendrift.com.features.transfer.data.CompositePeerSessionTransport
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.SimulatedLocalDiscoveryDriver
import id.sendrift.com.features.transfer.data.WebRelayBridge
import id.sendrift.com.features.transfer.data.history.SqlDelightTransferHistoryRepository
import id.sendrift.com.features.transfer.data.sync.KtorSendriftSyncApi
import id.sendrift.com.features.transfer.data.sync.SqlDelightPendingSyncQueue
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

const val DEFAULT_SYNC_BASE_URL = "https://sync.sendrift.local"

fun sendriftSharedModule(
    driverFactory: DatabaseDriverFactory,
    syncBaseUrl: String? = null,
    discoveryDriverFactory: LocalDiscoveryDriverFactory? = null,
    useSimulatedDiscovery: Boolean = false,
    webSignalingUrl: String? = null,
): Module =
    module {
        single { driverFactory.createDriver() }
        single { SendriftDatabase(get()) }
        single<TransferHistoryRepository> { SqlDelightTransferHistoryRepository(get()) }

        val normalizedSyncBaseUrl = syncBaseUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSyncBaseUrl != null) {
            single<PendingSyncQueue> { SqlDelightPendingSyncQueue(get()) }
            single<TokenProvider> { InMemoryTokenProvider() }
            single {
                createSendriftHttpClient(
                    engine = createPlatformHttpClientEngine(),
                    tokenProvider = get(),
                )
            }
            single<SendriftSyncApi> { KtorSendriftSyncApi(httpClient = get(), baseUrl = normalizedSyncBaseUrl) }
            single<ConflictResolver> { DefaultConflictResolver() }
            single {
                OfflineSyncEngine(
                    repository = get(),
                    syncQueue = get(),
                    syncApi = get(),
                    conflictResolver = get(),
                    clockMs = ::currentTimeMillis,
                )
            }
        }

        val normalizedSignalingUrl = webSignalingUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (!useSimulatedDiscovery && discoveryDriverFactory != null && normalizedSignalingUrl != null) {
            single {
                WebRelayBridge(
                    signalingUrl = normalizedSignalingUrl,
                    identity = discoveryDriverFactory.localIdentity(),
                    storage = discoveryDriverFactory.createTransferStorage(),
                    parentScope = get(),
                    identityProvider = { discoveryDriverFactory.localIdentity() },
                )
            }
        }
        single<LocalDiscoveryDriver> {
            if (useSimulatedDiscovery || discoveryDriverFactory == null) {
                SimulatedLocalDiscoveryDriver()
            } else {
                val bridge = getOrNull<WebRelayBridge>()
                CompositeDiscoveryDriver(
                    primary = discoveryDriverFactory.create(),
                    secondary = bridge?.discoveryDriver(),
                )
            }
        }
        single<ChunkStreamTransport> { ChunkedLoopbackTransport() }
        if (!useSimulatedDiscovery && discoveryDriverFactory != null) {
            single<PeerSessionTransport> {
                val bridge = getOrNull<WebRelayBridge>()
                CompositePeerSessionTransport(
                    primary = discoveryDriverFactory.createPeerSessionTransport(),
                    secondary = bridge?.sessionTransport(),
                )
            }
        }
        single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
        factory {
            TransferStateMachine(
                discoveryDriver = get(),
                transport = get(),
                scope = get(),
                historyRepository = get(),
                clockMs = ::currentTimeMillis,
                syncEngine = getOrNull(),
                peerSessionTransport = getOrNull(),
                relayDiscovery = getOrNull<WebRelayBridge>(),
            )
        }
        single {
            SendriftTransferStore(
                stateMachine = get(),
                historyRepository = get(),
                pendingSyncQueue = getOrNull(),
                offlineSyncEngine = getOrNull(),
                parentScope = get(),
            )
        }
        single { UpdateChecker() }
    }

fun initKoin(
    driverFactory: DatabaseDriverFactory,
    syncBaseUrl: String? = null,
    platformModules: List<Module> = emptyList(),
    discoveryDriverFactory: LocalDiscoveryDriverFactory? = null,
    useSimulatedDiscovery: Boolean = false,
    webSignalingUrl: String? = null,
): KoinApplication =
    startKoin {
        modules(
            listOf(
                sendriftSharedModule(
                    driverFactory = driverFactory,
                    syncBaseUrl = syncBaseUrl,
                    discoveryDriverFactory = discoveryDriverFactory,
                    useSimulatedDiscovery = useSimulatedDiscovery,
                    webSignalingUrl = webSignalingUrl,
                ),
            ) + platformModules,
        )
    }

fun ensureKoinStarted(
    driverFactory: DatabaseDriverFactory,
    syncBaseUrl: String? = null,
    platformModules: List<Module> = emptyList(),
    discoveryDriverFactory: LocalDiscoveryDriverFactory? = null,
    useSimulatedDiscovery: Boolean = false,
    webSignalingUrl: String? = null,
): Koin =
    KoinPlatformTools.defaultContext().getOrNull()
        ?: initKoin(
            driverFactory = driverFactory,
            syncBaseUrl = syncBaseUrl,
            platformModules = platformModules,
            discoveryDriverFactory = discoveryDriverFactory,
            useSimulatedDiscovery = useSimulatedDiscovery,
            webSignalingUrl = webSignalingUrl,
        ).koin

object SendriftSharedContainer : KoinComponent {
    fun getTransferStore(): SendriftTransferStore = get()

    fun getTransferStateMachine(): TransferStateMachine = get()

    fun getHistoryRepository(): TransferHistoryRepository = get()

    fun getOfflineSyncEngine(): OfflineSyncEngine? = getKoin().getOrNull()

    fun getUpdateChecker(): UpdateChecker = get()
}
