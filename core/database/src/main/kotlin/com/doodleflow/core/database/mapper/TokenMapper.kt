package com.doodleflow.core.database.mapper

import com.doodleflow.core.database.entity.TokenLedgerEntity
import com.doodleflow.core.database.entity.TokenReservationEntity
import com.doodleflow.core.model.ReservationState
import com.doodleflow.core.model.TokenReservation
import com.doodleflow.core.model.TokenTransaction
import com.doodleflow.core.model.TokenTransactionType

/** Ledger row <-> [TokenTransaction]; the type column stores [TokenTransactionType.name]. */
fun TokenLedgerEntity.toDomain(): TokenTransaction = TokenTransaction(
    id = id,
    referenceId = referenceId,
    type = enumValueOf(type),
    deltaAvailable = deltaAvailable,
    timestampMillis = timestampMillis,
)

fun TokenTransaction.toEntity(): TokenLedgerEntity = TokenLedgerEntity(
    id = id,
    referenceId = referenceId,
    type = type.name,
    deltaAvailable = deltaAvailable,
    timestampMillis = timestampMillis,
)

/** Reservation row <-> [TokenReservation]; the state column stores [ReservationState.name]. */
fun TokenReservationEntity.toDomain(): TokenReservation = TokenReservation(
    id = id,
    referenceId = referenceId,
    amount = amount,
    state = enumValueOf(state),
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis,
)

fun TokenReservation.toEntity(): TokenReservationEntity = TokenReservationEntity(
    id = id,
    referenceId = referenceId,
    amount = amount,
    state = state.name,
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis,
)
