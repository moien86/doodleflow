package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Append-only ledger row for [com.doodleflow.core.model.TokenTransaction].
 *
 * The available balance is *derived* as `SUM(delta_available)` over this table, so there is no separate
 * balance row to keep in sync (single source of truth). A row is never updated or deleted; corrections
 * are new rows (a `RELEASE` cancelling a `RESERVE`). Sign semantics are enforced by the [com.doodleflow.core.model.TokenTransaction]
 * model and by the guarded `@Transaction` writes in [com.doodleflow.core.database.dao.TokenDao], which are the
 * only paths that append rows; this table intentionally has no CHECK constraints because Room cannot express
 * them on [Entity] and every write goes through those transactions.
 */
@Entity(
    tableName = "token_ledger",
    indices = [
        Index(value = ["reference_id"]),
        Index(value = ["timestamp_millis"]),
    ],
)
data class TokenLedgerEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "reference_id")
    val referenceId: String,

    /** [com.doodleflow.core.model.TokenTransactionType] name: GRANT, TOP_UP, RESERVE, RELEASE. */
    @ColumnInfo(name = "type")
    val type: String,

    /** Signed effect on the available balance: RESERVE negative, everything else positive. */
    @ColumnInfo(name = "delta_available")
    val deltaAvailable: Int,

    @ColumnInfo(name = "timestamp_millis")
    val timestampMillis: Long,
) {
    companion object {
        const val TYPE_GRANT = "GRANT"
        const val TYPE_TOP_UP = "TOP_UP"
        const val TYPE_RESERVE = "RESERVE"
        const val TYPE_RELEASE = "RELEASE"
    }
}
