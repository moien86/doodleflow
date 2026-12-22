package com.doodleflow.core.domain.usecase

import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.ProcessingConfiguration
import com.doodleflow.core.model.ProjectSource
import com.doodleflow.core.model.TokenBalance
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GenerateDrawingUseCaseTest {
    private val medium = ProcessingConfiguration(complexity = DrawingComplexity.MEDIUM)
    private val cost = TokenPricing.costFor(DrawingComplexity.MEDIUM)
    private val photo = DrawingSource.Image("content://photo")

    private class Fixture(welcome: Int = 100, failOnSave: Boolean = false, unlimited: Boolean = false) {
        val engine = FakeImageEngine()
        val drawings = FakeDrawingRepository(failOnSave)
        val tokens = FakeTokenRepository(welcome)
        val startup = AppStartup(tokens)
        val generate = GenerateDrawingUseCase(
            RenderDrawingUseCase(engine), drawings, tokens, startup, TokenPolicy(unlimited), newId = { "id-1" }, now = { 1_000L },
        )
    }

    @Test
    fun successSavesTheDrawingAndSpendsOnce() = runTest {
        val f = Fixture().apply { startup.run() }
        val states = f.generate(photo, medium, "Us").toList()

        assertEquals(
            GenerationStage.entries.map { GenerationState.Working(it) } + GenerationState.Done("id-1"),
            states,
        )
        assertEquals(TokenBalance(100 - cost), f.tokens.balance.value)
        val project = f.drawings.saved.value.getValue("id-1").first
        assertEquals("Us", project.name)
        assertEquals(ProjectSource.Image("content://photo"), project.source)
    }

    @Test
    fun tooFewTokensStartsNothing() = runTest {
        val f = Fixture(welcome = 10).apply { startup.run() }
        val last = f.generate(photo, medium, "Us").toList().last()
        assertEquals(GenerationState.NotEnoughTokens(cost, 10), last)
        assertTrue(f.drawings.saved.value.isEmpty())
        assertEquals(TokenBalance(10), f.tokens.balance.value)
    }

    @Test
    fun anUnlimitedBuildNeverRunsOutOrSpends() = runTest {
        val f = Fixture(welcome = 10, unlimited = true).apply { startup.run() }
        assertEquals(GenerationState.Done("id-1"), f.generate(photo, medium, "Us").toList().last())
        assertEquals(TokenBalance(10), f.tokens.balance.value)
    }

    @Test
    fun failedRenderingReturnsTheTokens() = runTest {
        val f = Fixture().apply { startup.run() }
        f.engine.failure = DoodleFlowException.ImageProcessing("Nothing to trace")
        assertEquals(GenerationState.Failed("Nothing to trace"), f.generate(photo, medium, "Us").toList().last())
        assertEquals(TokenBalance(100), f.tokens.balance.value)
    }

    @Test
    fun failedSaveReturnsTheTokens() = runTest {
        val f = Fixture(failOnSave = true).apply { startup.run() }
        assertFailsWith<IllegalStateException> { f.generate(photo, medium, "Us").toList() }
        assertEquals(TokenBalance(100), f.tokens.balance.value)
    }

    @Test
    fun cancellingReturnsTheTokens() = runTest {
        val f = Fixture().apply { startup.run() }
        f.engine.hang = true
        val job = launch { f.generate(photo, medium, "Us").collect {} }
        runCurrent()
        assertEquals(TokenBalance(100 - cost, reserved = cost), f.tokens.balance.value)
        job.cancel()
        runCurrent()
        assertEquals(TokenBalance(100), f.tokens.balance.value)
    }

    @Test
    fun nothingIsReservedBeforeStartupRecoveryFinished() = runTest {
        val f = Fixture()
        val job = backgroundScope.launch { f.generate(photo, medium, "Us").collect {} }
        runCurrent()
        assertTrue(f.tokens.holds.isEmpty())
        f.startup.run()
        job.join()
        assertEquals(TokenBalance(100 - cost), f.tokens.balance.value)
    }

    @Test
    fun startupReturnsHoldsOfAKilledProcess() = runTest {
        val f = Fixture()
        f.tokens.balance.value = TokenBalance(100)
        f.tokens.reserveTokens(40, "generate:dead", 1_000)
        f.startup.run()
        assertEquals(0, f.tokens.balance.value.reserved)
    }

    @Test
    fun templatesOfferDetailUpToTheirOwnLevel() = runTest {
        val f = Fixture()
        val source = DrawingSource.Template(sampleTemplate(DrawingComplexity.DETAILED))
        assertEquals(
            listOf(DrawingComplexity.SIMPLE, DrawingComplexity.MEDIUM, DrawingComplexity.DETAILED),
            source.availableComplexities(),
        )
        val render = RenderDrawingUseCase(f.engine)
        render(source, ProcessingConfiguration(complexity = DrawingComplexity.DETAILED))
        assertEquals(1f, f.engine.lastDetail)
        assertFailsWith<DoodleFlowException.ImageProcessing> {
            render(source, ProcessingConfiguration(complexity = DrawingComplexity.HIGH_DETAIL))
        }
    }
}
