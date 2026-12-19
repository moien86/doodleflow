package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room row for a token hold ([com.doodleflow.core.model.TokenReservation]).
 *
 * [referenceId] is UNIQUE: one reservation may exist per run id ever, which is the entire basis of
 * reserve idempotency. A replayed `reserveTokens` hits this constraint (checked inside the reserve
 * transaction) and returns the existing row instead of debiting again. The matching `RESERVE` ledger row
 * shares the same reference and is written in the *same* database transaction, so a reservation can never
 * exist without its debit, nor a debit without its reservation.
 *
 * [state] is the explicit lifecycle (`PENDING`/`COMMITTED`/`RELEASED`/`EXPIRED`); the sweep indexes on
 * `(state, expires_at_millis)` so a crashed run's PENDING holds are found cheaply on restart.
 */
@Entity(
    tableName = "token_reservations",
    indices = [
        Index(value = ["reference_id"], unique = true),
        Index(value = ["state", "expires_at_millis"]),
    ],
)
data class TokenReservationEntity(
    /** Stable id for callers; equal to [referenceId] because a reference maps to exactly one reservation. */
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "reference_id")
    val referenceId: String,

    @ColumnInfo(name = "amount")
    val amount: Int,

    /** [com.doodleflow.core.model.ReservationState] name. */
    @ColumnInfo(name = "state")
    val state: String,

    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,

    @ColumnInfo(name = "expires_at_millis")
    val expiresAtMillis: Long,
) {
    companion object {
        const val STATE_PENDING = "PENDING"
        const val STATE_COMMITTED = "COMMITTED"
        const val STATE_RELEASED = "RELEASED"
        const val STATE_EXPIRED = "EXPIRED"
    }
}
