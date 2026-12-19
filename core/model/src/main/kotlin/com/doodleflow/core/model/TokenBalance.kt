package com.doodleflow.core.model

/**
 * Token position at a point in time.
 * [available] is spendable now; [reserved] is held by in-flight runs and is neither available nor spent.
 * A run's tokens leave [available] at reservation time, so an interrupted run can never oversell the balance.
 */
data class TokenBalance(
    val available: Int,
    val reserved: Int = 0,
) {
    init {
        require(available >= 0) { "available balance cannot be negative, got $available" }
        require(reserved >= 0) { "reserved balance cannot be negative, got $reserved" }
    }

    /** Everything the account has ever been credited with and not yet spent. */
    val gross: Int get() = available + reserved
}
