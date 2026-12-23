package com.doodleflow.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A usage event waiting to be sent. Removed as soon as the server has it. */
@Entity(tableName = "usage_events")
data class UsageEventEntity(
    /** Lets the server recognise an event it already received. */
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    /** The event as JSON, exactly as it is sent. */
    @ColumnInfo(name = "payload")
    val payload: String,

    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
)
