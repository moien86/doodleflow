package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.TokenBalance
import kotlinx.coroutines.flow.Flow

interface TokenRepository {
    fun observeBalance(): Flow<TokenBalance>

    /** Returns true if the tokens were consumed, false if the balance was insufficient. */
    suspend fun consumeTokens(amount: Int, referenceId: String): Boolean
}
