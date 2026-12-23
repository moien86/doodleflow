package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.UsageEvent

/** Usage statistics. Nothing is recorded or sent unless the user agreed; see [com.doodleflow.core.model.AppSettings.shareUsage]. */
interface UsageRepository {
    /** False in builds without a server, which never ask and never connect to anything. */
    val isAvailable: Boolean

    /** Remembers [event] and tries to send it. Never fails: statistics must not get in the way of drawing. */
    suspend fun record(event: UsageEvent)

    /**
     * Sends what is waiting and picks up new templates. After the user withdrew their consent it deletes what
     * the server knows about this installation instead. Does nothing while offline.
     */
    suspend fun sync()
}
