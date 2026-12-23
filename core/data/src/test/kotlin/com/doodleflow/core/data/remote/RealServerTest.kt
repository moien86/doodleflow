package com.doodleflow.core.data.remote

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.doodleflow.core.data.repository.PreferencesSettingsRepository
import com.doodleflow.core.data.repository.TemplateRepositoryImpl
import com.doodleflow.core.data.repository.TokenRepositoryImpl
import com.doodleflow.core.data.repository.UsageRepositoryImpl
import com.doodleflow.core.database.DoodleFlowDatabase
import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.core.model.GenerationOutcome
import com.doodleflow.core.model.UsageEvent
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The app and `server/` understand each other. Skipped unless DOODLEFLOW_TEST_SERVER is the address of a new, running server. */
@RunWith(RobolectricTestRunner::class)
class RealServerTest {
    @Test
    fun `reports are accepted and templates arrive`() = runBlocking<Unit> {
        val url = System.getenv("DOODLEFLOW_TEST_SERVER")
        assumeTrue(url != null)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DoodleFlowDatabase::class.java).build()
        val config = ServerConfig(url!!, "0.3.0")
        val client = ServerClient(config)
        val settings = PreferencesSettingsRepository(context)
        val templates = TemplateRepositoryImpl(context, config, Dispatchers.IO)
        val tokens = TokenRepositoryImpl(db.tokenDao()) { System.currentTimeMillis() }
        val usage = UsageRepositoryImpl(
            context, config, client, templates, db.usageDao(), settings, tokens, TokenPolicy(), { System.currentTimeMillis() }, Dispatchers.IO,
        )
        settings.update { it.copy(shareUsage = true) }

        usage.record(UsageEvent.AppOpened)
        for (quality in DrawingQuality.entries + null) {
            for (outcome in GenerationOutcome.entries) {
                val template = if (quality == null) "cute-cat" else null
                usage.record(UsageEvent.Generation(template, DrawingStyle.PENCIL, DrawingComplexity.HIGH_DETAIL, quality, outcome, 40, 1200, 3_000))
            }
        }
        usage.record(UsageEvent.CanvasRun(300))
        usage.sync()
        // Events only leave the phone's database once the server accepted them.
        assertThat(db.usageDao().oldest(100)).isEmpty()

        val catalogue = client.templates(null)!!
        assertThat(catalogue.text.lines().count { it.startsWith("T|") }).isEqualTo(66)
        assertThat(client.templates(catalogue.etag)).isNull()

        val other = Installation(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        client.forget(other)
        assertThrows(IOException::class.java) { client.report(other, "{}") }
        db.close()
    }
}
