package app.aaps.plugins.aps.learned.train

import app.aaps.plugins.aps.learned.SyntheticHistory
import app.aaps.plugins.aps.learned.grid.HistoryGridBuilder
import app.aaps.plugins.aps.learned.model.LinearFeatures
import app.aaps.plugins.aps.learned.model.LinearModel
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

class ExpectedCurveRolesTest {

    /** A pass that has no time left does one epoch and stops, so there is always a model to measure */
    @Test
    fun `a pass stops at the limit it is given`() = runTest(timeout = 10.minutes) {
        val lines = mutableListOf<String>()
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val trainer = ExpectedCurveTrainer(
            settings = ExpectedCurveTrainer.Settings(maxSamples = 2000, maxEpochs = 5, units = 4),
            threads = 2, timeSource = TimeSource.Monotonic, log = { lines += it }, progress = {}, bg = { "$it" }
        )
        val testFrom = history.end - Samples.TEST_DAYS * dayMs
        val data = trainer.prepare(listOf(grid), history.end, history.start, testFrom - Samples.VALIDATION_DAYS * dayMs, testFrom)
        val fit = assertNotNull(trainer.learn(data, LinearModel(LinearFeatures.PRIOR.toList()), limit = Duration.ZERO))
        assertTrue(fit.bestEpoch <= 1, "epoch ${fit.bestEpoch}")
        assertTrue(lines.any { "time limit reached after 1 epochs" in it }, lines.joinToString("\n"))
    }

    private val dayMs = 86_400_000L

    private val hour = 3_600_000L
    private val validationFrom = 100 * hour
    private val testFrom = 200 * hour

    @Test
    fun `a sample whose next 2 hours reach the next part is at the edge`() {
        assertEquals(ExpectedCurveTrainer.LEARN, ExpectedCurveTrainer.roleOf(validationFrom - 3 * hour, validationFrom, testFrom))
        assertEquals(ExpectedCurveTrainer.EDGE, ExpectedCurveTrainer.roleOf(validationFrom - 2 * hour, validationFrom, testFrom))
        assertEquals(ExpectedCurveTrainer.EDGE, ExpectedCurveTrainer.roleOf(validationFrom - 1, validationFrom, testFrom))
        assertEquals(ExpectedCurveTrainer.VALIDATE, ExpectedCurveTrainer.roleOf(validationFrom, validationFrom, testFrom))
        assertEquals(ExpectedCurveTrainer.VALIDATE, ExpectedCurveTrainer.roleOf(testFrom - 2 * hour - 1, validationFrom, testFrom))
        assertEquals(ExpectedCurveTrainer.EDGE, ExpectedCurveTrainer.roleOf(testFrom - 2 * hour, validationFrom, testFrom))
        assertEquals(ExpectedCurveTrainer.TEST, ExpectedCurveTrainer.roleOf(testFrom, validationFrom, testFrom))
    }
}
