package id.sendrift.com.features.transfer.presentation

import id.sendrift.com.features.transfer.domain.DiscoveryPermissionDeniedException
import id.sendrift.com.features.transfer.domain.DiscoveryStatus
import id.sendrift.com.features.transfer.domain.LocalDiscoveryDriver
import id.sendrift.com.features.transfer.domain.PeerDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DiscoveryCoordinator(
    private val discoveryDriver: LocalDiscoveryDriver,
    private val scope: CoroutineScope,
    private val stateMutex: Mutex,
    private val onDiscoveryStarted: (List<PeerDevice>) -> Unit,
    private val onPeersUpdated: (List<PeerDevice>) -> Unit,
    private val onDiscoveryStopped: () -> Unit,
    private val onDiscoveryError: (String) -> Unit,
) {
    private val _discoveryStatus = MutableStateFlow<DiscoveryStatus>(DiscoveryStatus.Idle)
    val discoveryStatus: StateFlow<DiscoveryStatus> = _discoveryStatus.asStateFlow()

    private val _isManuallyPaused = MutableStateFlow(false)
    val isManuallyPaused: StateFlow<Boolean> = _isManuallyPaused.asStateFlow()

    private val _cachedPeers = MutableStateFlow<List<PeerDevice>>(emptyList())
    val cachedPeers: StateFlow<List<PeerDevice>> = _cachedPeers.asStateFlow()

    private var discoveryJob: Job? = null
    private var stopJob: Job? = null

    val isScanningActive: Boolean
        get() = discoveryJob?.isActive == true

    fun start(
        forceRestart: Boolean = false,
        clearManualPause: Boolean = true,
    ) {
        if (clearManualPause) {
            _isManuallyPaused.value = false
        }
        if (!forceRestart && discoveryJob?.isActive == true) return
        discoveryJob?.cancel()

        val previousPeers =
            when (val status = _discoveryStatus.value) {
                is DiscoveryStatus.Scanning -> status.peers
                else -> emptyList()
            }
        _discoveryStatus.value = DiscoveryStatus.Scanning(previousPeers)
        onDiscoveryStarted(previousPeers)

        discoveryJob =
            scope.launch {
                stopJob?.join()
                discoveryDriver
                    .discoverPeers()
                    .catch { e ->
                        stateMutex.withLock {
                            val msg = e.message ?: "Discovery failed"
                            val denied =
                                e is DiscoveryPermissionDeniedException ||
                                    msg.contains("permission", ignoreCase = true) ||
                                    msg.contains("denied", ignoreCase = true)
                            _discoveryStatus.value =
                                if (denied) {
                                    DiscoveryStatus.PermissionDenied(msg)
                                } else {
                                    DiscoveryStatus.Error(msg, retryable = true)
                                }
                            onDiscoveryError(msg)
                        }
                    }.collect { peers ->
                        stateMutex.withLock {
                            _cachedPeers.value = peers
                            _discoveryStatus.value = DiscoveryStatus.Scanning(peers)
                            onPeersUpdated(peers)
                        }
                    }
            }
    }

    fun updateLocalDeviceName(name: String) {
        val sanitized = name.trim()
        if (sanitized.isEmpty()) return
        discoveryDriver.updateLocalDeviceName(sanitized)
        if (discoveryJob?.isActive == true && !_isManuallyPaused.value) {
            start(forceRestart = true, clearManualPause = false)
        }
    }

    suspend fun awaitStop() {
        stopJob?.join()
    }

    fun stop(markManuallyPaused: Boolean) {
        if (markManuallyPaused) {
            _isManuallyPaused.value = true
        }
        val scanning = discoveryJob
        scanning?.cancel()
        discoveryJob = null
        _discoveryStatus.value = DiscoveryStatus.Idle
        val previousStop = stopJob
        stopJob =
            scope.launch {
                previousStop?.join()
                scanning?.join()
                discoveryDriver.stop()
            }
        onDiscoveryStopped()
    }
}
