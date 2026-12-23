package com.doodleflow.core.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.data.remote.ServerClient
import com.doodleflow.core.database.DoodleFlowDatabase
import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.GenerationOutcome
import com.doodleflow.core.model.UsageEvent
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs against a real HTTP server on this machine. */
@RunWith(RobolectricTestRunner::class)
class UsageRepositoryImplTest {
    private class Request(val method: String, val path: String, val authorization: String?, val etag: String?, val body: String)

    private val requests = CopyOnWriteArrayList<Request>()
    @Volatile private var status = 204
    @Volatile private var catalogue = "T|new|New|LOVE|SIMPLE|0|1.0\n0 1 0,0 2000,2000\n"
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val etag = request.getHeader("If-None-Match")
                requests += Request(request.method!!, request.path!!, request.getHeader("Authorization"), etag, request.body.readUtf8())
                return when {
                    request.path != "/v1/templates" -> MockResponse().setResponseCode(status)
                    etag == "\"1\"" -> MockResponse().setResponseCode(304)
                    else -> MockResponse().setHeader("ETag", "\"1\"").setBody(catalogue)
                }
            }
        }
        start()
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, DoodleFlowDatabase::class.java).build()
    private val config = ServerConfig("http://127.0.0.1:${server.port}", "9.9")
    private val settings = PreferencesSettingsRepository(context)
    private val templates = TemplateRepositoryImpl(context, config, Dispatchers.IO)
    private val tokens = TokenRepositoryImpl(db.tokenDao()) { 1_000L }

    private fun usage(config: ServerConfig = this.config) = UsageRepositoryImpl(
        context, config, ServerClient(config), templates, db.usageDao(), settings, tokens, TokenPolicy(), { 1_000L }, Dispatchers.IO,
    )

    private val generation = UsageEvent.Generation(
        null, DrawingStyle.PENCIL, DrawingComplexity.MEDIUM, DrawingQuality.ULTRA_MAX, GenerationOutcome.COMPLETED, 40, 1200, 3_000,
    )

    private val reports get() = requests.filter { it.path == "/v1/usage" }

    private fun share(answer: Boolean) = settings.update { it.copy(shareUsage = answer) }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    @Test
    fun `nothing is kept or sent before the user agrees`() = runBlocking {
        val usage = usage()
        usage.record(generation)
        usage.sync()
        assertThat(reports).isEmpty()
        assertThat(db.usageDao().oldest(10)).isEmpty()
    }

    @Test
    fun `events wait until the server has them`() = runBlocking {
        share(true)
        status = 500
        val usage = usage()
        usage.record(generation)
        usage.sync()
        assertThat(db.usageDao().oldest(10)).hasSize(1)
        status = 204
        usage.sync()
        assertThat(db.usageDao().oldest(10)).isEmpty()

        val sent = JSONObject(reports.last().body)
        assertThat(sent.getString("appVersion")).isEqualTo("9.9")
        val event = sent.getJSONArray("events").getJSONObject(0)
        assertThat(event.getString("quality")).isEqualTo("ULTRA_MAX")
        assertThat(event.getInt("tokens")).isEqualTo(40)
        assertThat(event.getLong("at")).isEqualTo(1_000L)
        assertThat(reports.map { it.authorization }.toSet()).hasSize(1)
    }

    @Test
    fun `withdrawing consent deletes the installation, also when the server was away`() = runBlocking {
        share(true)
        val usage = usage()
        usage.record(generation)
        usage.sync()
        share(false)
        status = 503
        usage.sync()
        status = 204
        usage.sync()
        assertThat(reports.takeLast(2).map { it.method }).containsExactly("DELETE", "DELETE")
        assertThat(reports.last().authorization).isEqualTo(reports.first().authorization)
        val before = reports.size
        usage.sync()
        assertThat(reports).hasSize(before)
    }

    @Test
    fun `a build without a server never connects`() = runBlocking {
        share(true)
        val usage = usage(ServerConfig())
        assertThat(usage.isAvailable).isFalse()
        usage.record(generation)
        usage.sync()
        assertThat(requests).isEmpty()
    }

    @Test
    fun `published templates replace the bundled ones and are fetched once`() = runBlocking {
        assertThat(templates.getTemplates().size).isGreaterThan(10)
        usage().sync()
        assertThat(templates.getTemplates().map { it.id }).containsExactly("new")
        assertThat(TemplateRepositoryImpl(context, config, Dispatchers.IO).getTemplates().map { it.id }).containsExactly("new")
        usage().sync()
        assertThat(requests.last { it.path == "/v1/templates" }.etag).isEqualTo("\"1\"")
        // Without a server the app is back to what it shipped with.
        assertThat(TemplateRepositoryImpl(context, ServerConfig(), Dispatchers.IO).getTemplates().size).isGreaterThan(10)
    }

    @Test
    fun `an unusable catalogue is ignored`() = runBlocking {
        catalogue = "<html>maintenance</html>"
        usage().sync()
        assertThat(templates.getTemplates().size).isGreaterThan(10)
    }
}
