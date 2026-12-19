package com.doodleflow.core.model

/**
 * Ledger entries that can move the available balance. There is deliberately no refund type:
 * a committed spend is final, and only an uncommitted hold is ever returned via [RELEASE].
 */
enum class TokenTransactionType { GRANT, TOP_UP, RESERVE, RELEASE }

/**
 * Append-only ledger row. [deltaAvailable] is the signed effect on [TokenBalance.available]:
 * GRANT/TOP_UP/RELEASE are positive, RESERVE is negative.
 * `available == sum(deltaAvailable)`, so the balance is always reconstructable from the ledger.
 * A RESERVE row and its [TokenReservation] are written in the same database transaction.
 */
data class TokenTransaction(
    val id: String,
    val referenceId: String,
    val type: TokenTransactionType,
    val deltaAvailable: Int,
    val timestampMillis: Long,
) {
    init {
        require(referenceId.isNotBlank()) { "a ledger row must carry a referenceId" }
        when (type) {
            TokenTransactionType.GRANT, TokenTransactionType.TOP_UP, TokenTransactionType.RELEASE ->
                require(deltaAvailable > 0) { "${type.name} must credit tokens, got $deltaAvailable" }
            TokenTransactionType.RESERVE ->
                require(deltaAvailable < 0) { "RESERVE must debit tokens, got $deltaAvailable" }
        }
    }
}
