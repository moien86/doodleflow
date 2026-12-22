package com.doodleflow.core.domain.usecase

import com.doodleflow.core.domain.repository.TokenRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred

/**
 * Work that must finish before tokens can be spent: returning holds left by a killed process and granting the
 * welcome tokens. The application calls [run] once; anything that spends tokens waits on [awaitReady].
 */
@Singleton
class AppStartup @Inject constructor(private val tokens: TokenRepository) {
    private val ready = CompletableDeferred<Unit>()

    suspend fun run() {
        try {
            tokens.releasePendingReservations()
            tokens.grantInitialBalance()
            ready.complete(Unit)
        } catch (error: Throwable) {
            // Surface the failure to waiters instead of leaving them suspended forever.
            ready.completeExceptionally(error)
            throw error
        }
    }

    suspend fun awaitReady() = ready.await()
}
