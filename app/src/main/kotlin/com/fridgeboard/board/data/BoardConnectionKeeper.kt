package com.fridgeboard.board.data

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.sync.ReconnectBackoff
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

@Singleton
class BoardConnectionKeeper(
    private val connectAndWaitUntilClosed: suspend () -> Unit,
    private val isUpdateRequired: () -> Boolean = { false },
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    @Inject
    constructor(boardRepository: BoardRepository) : this(
        connectAndWaitUntilClosed = { boardRepository.connectAndWaitUntilClosed() },
        isUpdateRequired = { boardRepository.isUpdateRequired.value },
    )

    fun start(app: LifecycleOwner) {
        app.lifecycleScope.launch {
            shouldStayConnected(app.lifecycle).collectLatest { stayConnected ->
                if (stayConnected) {
                    reconnectForever()
                }
            }
        }
    }

    private fun shouldStayConnected(lifecycle: Lifecycle): Flow<Boolean> {
        val isAppVisible = lifecycle.currentStateFlow.map { state -> state.isAtLeast(Lifecycle.State.STARTED) }
        // "Hidden" is announced only after the delay; coming back earlier cancels the wait, so the connection stays.
        return isAppVisible
            .transformLatest { isVisible ->
                if (!isVisible) {
                    delay(SyncTimings.BACKGROUND_DISCONNECT_DELAY)
                }
                emit(isVisible)
            }
            .distinctUntilChanged()
    }

    private suspend fun reconnectForever() {
        val backoff = ReconnectBackoff()
        // Every next try would be refused the same way, so only an updated app connects again (D72).
        while (!isUpdateRequired()) {
            val connectionStart = timeSource.markNow()
            connectAndWaitUntilClosed()
            if (connectionStart.elapsedNow() >= SyncTimings.STABLE_CONNECTION_TIME) {
                backoff.reset()
            }
            delay(backoff.nextDelay())
        }
    }
}
