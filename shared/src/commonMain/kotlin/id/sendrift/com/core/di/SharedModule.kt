package id.sendrift.com.core.di

import id.sendrift.com.core.database.DatabaseDriverFactory
import id.sendrift.com.core.database.SendriftDatabase
import id.sendrift.com.core.network.InMemoryTokenProvider
import id.sendrift.com.core.network.KtorSendriftSyncApi
import id.sendrift.com.core.network.SendriftSyncApi
import id.sendrift.com.core.network.TokenProvider
import id.sendrift.com.core.network.createPlatformHttpClientEngine
import id.sendrift.com.core.network.createSendriftHttpClient
import id.sendrift.com.core.sync.ConflictResolver
import id.sendrift.com.core.sync.DefaultConflictResolver
import id.sendrift.com.core.sync.OfflineSyncEngine
import id.sendrift.com.core.sync.PendingSyncQueue
import id.sendrift.com.core.sync.SqlDelightPendingSyncQueue
import id.sendrift.com.core.time.currentTimeMillis
import id.sendrift.com.features.transfer.data.ChunkedLoopbackTransport
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.SimulatedLocalDiscoveryDriver
import id.sendrift.com.features.transfer.data.SqlDelightTransferHistoryRepository
import id.sendrift.com.features.transfer.data.TransferHistoryRepository
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.transfer.presentation.TransferStateMachine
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
    syncBaseUrl: String = DEFAULT_SYNC_BASE_URL,
    discoveryDriverFactory: LocalDiscoveryDriverFactory? = null,
    useSimulatedDiscovery: Boolean = false,
): Module =
    module {
        single { driverFactory.createDriver() }
        single { SendriftDatabase(get()) }
        single<TransferHistoryRepository> { SqlDelightTransferHistoryRepository(get()) }
        single<PendingSyncQueue> { SqlDelightPendingSyncQueue(get()) }

        single<TokenProvider> { InMemoryTokenProvider() }
        single {
            createSendriftHttpClient(
                engine = createPlatformHttpClientEngine(),
                tokenProvider = get(),
            )
        }
        single<SendriftSyncApi> { KtorSendriftSyncApi(httpClient = get(), baseUrl = syncBaseUrl) }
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

        single<LocalDiscoveryDriver> {
            if (useSimulatedDiscovery || discoveryDriverFactory == null) {
                SimulatedLocalDiscoveryDriver()
            } else {
                discoveryDriverFactory.create()
            }
        }
        single<ChunkStreamTransport> { ChunkedLoopbackTransport() }
        single<PeerSessionTransport?> {
            if (useSimulatedDiscovery || discoveryDriverFactory == null) {
                null
            } else {
                discoveryDriverFactory.createPeerSessionTransport()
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
                syncEngine = get(),
                peerSessionTransport = getOrNull(),
            )
        }
        single {
            SendriftTransferStore(
                stateMachine = get(),
                historyRepository = get(),
                pendingSyncQueue = get(),
                offlineSyncEngine = get(),
                parentScope = get(),
            )
        }
    }

fun initKoin(
    driverFactory: DatabaseDriverFactory,
    syncBaseUrl: String = DEFAULT_SYNC_BASE_URL,
    platformModules: List<Module> = emptyList(),
    discoveryDriverFactory: LocalDiscoveryDriverFactory? = null,
    useSimulatedDiscovery: Boolean = false,
): KoinApplication =
    startKoin {
        modules(
            listOf(
                sendriftSharedModule(
                    driverFactory = driverFactory,
                    syncBaseUrl = syncBaseUrl,
                    discoveryDriverFactory = discoveryDriverFactory,
                    useSimulatedDiscovery = useSimulatedDiscovery,
                ),
            ) + platformModules,
        )
    }

fun ensureKoinStarted(
    driverFactory: DatabaseDriverFactory,
    syncBaseUrl: String = DEFAULT_SYNC_BASE_URL,
    platformModules: List<Module> = emptyList(),
    discoveryDriverFactory: LocalDiscoveryDriverFactory? = null,
    useSimulatedDiscovery: Boolean = false,
): Koin =
    KoinPlatformTools.defaultContext().getOrNull()
        ?: initKoin(
            driverFactory = driverFactory,
            syncBaseUrl = syncBaseUrl,
            platformModules = platformModules,
            discoveryDriverFactory = discoveryDriverFactory,
            useSimulatedDiscovery = useSimulatedDiscovery,
        ).koin

object SendriftSharedContainer : KoinComponent {
    fun getTransferStore(): SendriftTransferStore = get()

    fun getTransferStateMachine(): TransferStateMachine = get()

    fun getHistoryRepository(): TransferHistoryRepository = get()

    fun getOfflineSyncEngine(): OfflineSyncEngine = get()
}
