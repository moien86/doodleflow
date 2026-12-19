package com.doodleflow.core.model

data class TokenTransaction(
    val id: String,
    val amount: Int,
    val referenceId: String,
    val timestampMillis: Long,
)
