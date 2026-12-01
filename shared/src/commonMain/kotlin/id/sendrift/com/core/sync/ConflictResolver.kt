package id.sendrift.com.core.sync

import id.sendrift.com.core.network.TransferHistoryDto
import id.sendrift.com.features.transfer.data.TransferHistoryRecord

enum class ConflictResolutionStrategy {
    LAST_WRITE_WINS,
    SERVER_WINS,
    CLIENT_WINS,
}

sealed interface ConflictOutcome {
    data class KeepServer(
        val record: TransferHistoryRecord,
    ) : ConflictOutcome

    data class KeepClient(
        val record: TransferHistoryRecord,
    ) : ConflictOutcome
}

interface ConflictResolver {
    fun resolve(
        local: TransferHistoryRecord,
        localUpdatedAt: Long,
        remote: TransferHistoryDto,
    ): ConflictOutcome
}

class DefaultConflictResolver(
    private val strategy: ConflictResolutionStrategy = ConflictResolutionStrategy.LAST_WRITE_WINS,
) : ConflictResolver {
    override fun resolve(
        local: TransferHistoryRecord,
        localUpdatedAt: Long,
        remote: TransferHistoryDto,
    ): ConflictOutcome =
        when (strategy) {
            ConflictResolutionStrategy.SERVER_WINS -> ConflictOutcome.KeepServer(remote.toDomain())
            ConflictResolutionStrategy.CLIENT_WINS -> ConflictOutcome.KeepClient(local)
            ConflictResolutionStrategy.LAST_WRITE_WINS -> {
                if (remote.updatedAt >= localUpdatedAt) {
                    ConflictOutcome.KeepServer(remote.toDomain())
                } else {
                    ConflictOutcome.KeepClient(local)
                }
            }
        }
}
