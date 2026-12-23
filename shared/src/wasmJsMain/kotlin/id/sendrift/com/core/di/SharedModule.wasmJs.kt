package id.sendrift.com.core.di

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
import id.sendrift.com.features.transfer.data.IndexedDbTransferHistoryRepository
import id.sendrift.com.features.transfer.data.LocalDiscoveryDriverFactory
import id.sendrift.com.features.transfer.data.SimulatedLocalDiscoveryDriver
import id.sendrift.com.features.transfer.data.WebRelayBridge
import id.sendrift.com.features.transfer.data.sync.InMemoryPendingSyncQueue
import id.sendrift.com.features.transfer.data.sync.KtorSendriftSyncApi
import id.sendrift.com.features.transfer.domain.ChunkStreamTransport
import id.sendrift.com.features.transfer.domain.DeviceOS
import id.sendrift.com.features.transfer.domain.LocalDeviceIdentity
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerSessionTransport
import id.sendrift.com.features.transfer.domain.TransferHistoryRepository
import id.sendrift.com.features.transfer.presentation.SendriftTransferStore
import id.sendrift.com.features.update.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.mp.KoinPlatformTools

fun sendriftWebModule(
    syncBaseUrl: String? = null,
    discoveryDriverFactory: LocalDiscoveryDriverFactory = LocalDiscoveryDriverFactory(),
    useSimulatedDiscovery: Boolean = false,
    webSignalingUrl: String? = null,
): Module =
    org.koin.dsl.module {
        single { IndexedDbTransferHistoryRepository() }
        single<TransferHistoryRepository> { get<IndexedDbTransferHistoryRepository>() }

        val normalizedSyncBaseUrl = syncBaseUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSyncBaseUrl != null) {
            single<PendingSyncQueue> { InMemoryPendingSyncQueue() }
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
        if (!useSimulatedDiscovery && normalizedSignalingUrl != null) {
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
            if (useSimulatedDiscovery) {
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
        if (!useSimulatedDiscovery) {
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

fun ensureKoinStartedForWeb(
    webSignalingUrl: String? = null,
    localDeviceId: String = "web-peer",
    localDeviceName: String = "Web Browser",
    useSimulatedDiscovery: Boolean = false,
): Koin {
    val existing = KoinPlatformTools.defaultContext().getOrNull()
    if (existing != null) return existing

    val factory =
        LocalDiscoveryDriverFactory(
            localIdentityProvider = {
                LocalDeviceIdentity(
                    id = localDeviceId,
                    name = localDeviceName,
                    os = DeviceOS.WEB,
                )
            },
        )
    val koin =
        startKoin {
            modules(
                sendriftWebModule(
                    discoveryDriverFactory = factory,
                    useSimulatedDiscovery = useSimulatedDiscovery,
                    webSignalingUrl = webSignalingUrl,
                ),
            )
        }.koin

    val historyRepo = koin.get<IndexedDbTransferHistoryRepository>()
    koin.get<CoroutineScope>().launch {
        historyRepo.hydrate()
    }
    return koin
}
