package com.doodleflow.core.data.repository

import android.content.Context
import android.os.Build
import android.util.Log
import com.doodleflow.core.data.remote.Installation
import com.doodleflow.core.data.remote.ServerClient
import com.doodleflow.core.data.support.IoDispatcher
import com.doodleflow.core.data.support.TimeProvider
import com.doodleflow.core.database.dao.UsageDao
import com.doodleflow.core.database.entity.UsageEventEntity
import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.UsageEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Keeps events in the database until the server has them, so nothing is lost while the phone is offline. */
@Singleton
class UsageRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val config: ServerConfig,
    private val client: ServerClient,
    private val templates: TemplateRepositoryImpl,
    private val events: UsageDao,
    private val settings: SettingsRepository,
    private val tokens: TokenRepository,
    private val policy: TokenPolicy,
    private val time: TimeProvider,
    @IoDispatcher private val io: CoroutineDispatcher,
) : UsageRepository {
    private val preferences = context.getSharedPreferences("usage", Context.MODE_PRIVATE)
    private val background = CoroutineScope(SupervisorJob() + io)
    private val mutex = Mutex()

    override val isAvailable: Boolean = config.url.isNotEmpty()

    private val isShared: Boolean get() = isAvailable && settings.settings.value.shareUsage == true

    override suspend fun record(event: UsageEvent) {
        if (!isShared) return
        quietly {
            events.insert(UsageEventEntity(UUID.randomUUID().toString(), event.toJson().toString(), time.nowMillis()))
            events.trim(MAX_WAITING)
        }
        // The caller is busy drawing; do not make it wait for the network.
        background.launch { quietly { mutex.withLock { send() } } }
    }

    override suspend fun sync() {
        if (!isAvailable) return
        withContext(io) {
            quietly { templates.refresh(client) }
            quietly { mutex.withLock { if (isShared) send() else forget() } }
        }
    }

    private suspend fun send() {
        while (isShared) {
            val batch = events.oldest(BATCH_SIZE)
            if (batch.isEmpty()) return
            val list = JSONArray()
            for (event in batch) {
                list.put(JSONObject(event.payload).put("id", event.id).put("at", event.createdAtMillis))
            }
            val report = JSONObject()
                .put("appVersion", config.appVersion)
                .put("androidVersion", Build.VERSION.RELEASE)
                .put("language", Locale.getDefault().language)
                .put("tokenBalance", if (policy.isUnlimited) JSONObject.NULL else tokens.observeBalance().first().available)
                .put("events", list)
            client.report(installation(), report.toString())
            events.delete(batch.map { it.id })
        }
    }

    /** Runs again at every sync until the server has confirmed it. */
    private suspend fun forget() {
        events.deleteAll()
        val installation = savedInstallation() ?: return
        client.forget(installation)
        preferences.edit().clear().apply()
    }

    private fun savedInstallation(): Installation? {
        val id = preferences.getString(ID, null) ?: return null
        val secret = preferences.getString(SECRET, null) ?: return null
        return Installation(id, secret)
    }

    private fun installation(): Installation = savedInstallation()
        ?: Installation(UUID.randomUUID().toString(), UUID.randomUUID().toString()).also {
            preferences.edit().putString(ID, it.id).putString(SECRET, it.secret).commit()
        }

    private inline fun quietly(block: () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.i("DoodleFlow", "Not synchronised, trying again later: ${error.message}")
        }
    }

    private companion object {
        const val ID = "installation_id"
        const val SECRET = "installation_secret"
        const val BATCH_SIZE = 100
        const val MAX_WAITING = 2_000
    }
}

private fun UsageEvent.toJson(): JSONObject = when (this) {
    UsageEvent.AppOpened -> JSONObject().put("type", "open")
    is UsageEvent.CanvasRun -> JSONObject().put("type", "canvas").put("strokes", strokes)
    is UsageEvent.Generation -> JSONObject()
        .put("type", "generation")
        .put("templateId", templateId ?: JSONObject.NULL)
        .put("style", style.name)
        .put("complexity", complexity.name)
        .put("quality", quality?.name ?: JSONObject.NULL)
        .put("outcome", outcome.name)
        .put("tokens", tokens)
        .put("strokes", strokes)
        .put("durationMillis", durationMillis)
}
