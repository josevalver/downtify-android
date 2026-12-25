package com.henriquesebastiao.downtify.core.data.sync

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow

/**
 * Coalesces pending syncs without losing a request to rescan the server.
 * Bursts are debounced so a rapid sequence of events (for example, an
 * artist merge writing 500 tracks in chunks) triggers only one sync.
 */
internal class SyncRequests {
    private val lock = Any()
    private val signals = Channel<Unit>(Channel.CONFLATED)
    private var refreshPending = false

    fun request(refresh: Boolean = false) {
        synchronized(lock) {
            refreshPending = refreshPending || refresh
            signals.trySend(Unit)
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    suspend fun collect(sync: suspend (Boolean) -> Unit) {
        requests.debounce(DEBOUNCE_MS).collect { refresh ->
            sync(refresh)
        }
    }

    private val requests: Flow<Boolean> = flow {
        while (true) {
            signals.receive()
            val refresh = synchronized(lock) {
                // Drain any signals that arrived while we were suspended so
                // they are coalesced into this single refresh decision.
                var coalesced = 0
                while (signals.tryReceive().isSuccess) {
                    coalesced++
                }
                refreshPending.also { refreshPending = false }
            }
            emit(refresh)
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 1_500L
    }
}
