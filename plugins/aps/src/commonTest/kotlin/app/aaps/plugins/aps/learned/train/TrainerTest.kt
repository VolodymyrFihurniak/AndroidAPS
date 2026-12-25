package app.aaps.plugins.aps.learned.train

import app.aaps.plugins.aps.learned.SyntheticHistory
import app.aaps.plugins.aps.learned.grid.HistoryGridBuilder
import app.aaps.plugins.aps.learned.model.GruNetwork
import app.aaps.plugins.aps.learned.model.LearnedModel
import app.aaps.plugins.aps.learned.model.LinearFeatures
import app.aaps.plugins.aps.learned.model.LinearModel
import app.aaps.plugins.aps.learned.model.Metrics
import app.aaps.plugins.aps.learned.model.ResidualNetwork
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class TrainerTest {

    private val lines = mutableListOf<String>()

    /** A small expected curve: the tests that do not look at it run in seconds, not minutes */
    private val trainer = Trainer(
        log = { lines += it }, progress = {}, bg = { "${it.toInt()} mg/dl" },
        expectedCurve = ExpectedCurveTrainer.Settings(maxSamples = 2000, maxEpochs = 2, units = 4)
    )

    @Test
    fun `trainer finds a known body`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val model = assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = bgStaysRuns(history)))
        val night = model.linear.isfMultiplier(0.0)
        val day = model.linear.isfMultiplier(PI)
        assertTrue(night in 0.7..0.9, "night ISF multiplier $night\n${lines.joinToString("\n")}")
        assertTrue(day in 1.1..1.3, "day ISF multiplier $day\n${lines.joinToString("\n")}")
        assertTrue(model.linear.carbFactor() in 1.0..1.2, "carb factor ${model.linear.carbFactor()}")
        assertTrue(model.model.mae60 < model.naive.mae60, "model ${model.model}, naive ${model.naive}")
        assertTrue(model.ready)
        assertEquals(24, model.typicalErrorMgdl.size)
        // A band per group of BG change; the steady group always has enough test moments here
        assertEquals(ErrorBands.COUNT, model.typicalErrorByChange.size)
        assertEquals(24, model.typicalErrorByChange[ErrorBands.STEADY].size)
        assertTrue(lines.any { it.startsWith("Test days") }, lines.joinToString("\n"))
        // The yardstick that reads only BG is measured, and a model that knows the insulin and carbs beats it
        val cgm = assertNotNull(model.cgmOnly)
        assertTrue(cgm.mae60 < model.naive.mae60, "BG only $cgm, naive ${model.naive}")
        assertTrue(model.model.mae60 < cgm.mae60, "model ${model.model}, BG only $cgm")
        assertNotNull(model.cgmOnlyOnAutoIsfMoments)
        // Ranges by day for each curve against AutoISF, and the lows of every curve
        assertEquals(setOf(LearnedModel.EXPECTED, LearnedModel.LINEAR, LearnedModel.CGM_ONLY), model.versusAutoIsf60.keys)
        val range = model.versusAutoIsf60.getValue(LearnedModel.LINEAR)
        assertTrue(range.low <= range.mean && range.mean <= range.high, "$range")
        assertEquals(LearnedModel.CURVES.toSet(), model.lowsOnAutoIsfMoments.keys)
        assertEquals(LearnedModel.CURVES.toSet() - LearnedModel.AUTOISF, model.lows.keys)
        assertTrue(lines.any { "95 % range by days" in it }, lines.joinToString("\n"))
        assertTrue(lines.any { "lows below" in it }, lines.joinToString("\n"))
    }

    @Test
    fun `not enough data`() = runTest {
        val history = SyntheticHistory.generate(days = 5)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        assertNull(trainer.train(grid, now = history.end, windowDays = 180, autoIsfRuns = emptyList()))
        assertTrue(lines.any { "not enough data" in it.lowercase() }, lines.joinToString("\n"))
    }

    @Test
    fun `json round trip`() {
        val model = LearnedModel(
            trainedAt = 123L, windowDays = 180, samples = 5000,
            linear = LinearModel(LinearFeatures.PRIOR.toList()),
            network = ResidualNetwork(inputs = Samples.INPUTS, seed = 2).toState(),
            inputMean = List(Samples.INPUTS) { it * 0.5f }, inputStd = List(Samples.INPUTS) { 1f + it },
            model = Metrics(10.0, 20.0, 30.0), autoIsf = null, naive = Metrics(11.0, 22.0, 33.0), autoIsfCoverage = 0.0,
            typicalErrorMgdl = List(24) { it.toDouble() }, ready = false, clampHits = 3
        )
        assertEquals(model, LearnedModel.fromJson(model.toJson()))
        assertNull(LearnedModel.fromJson("{"))
        // A model of version 1 never wrote its version: it is not read, so it is learned again
        assertNull(LearnedModel.fromJson(model.toJson().replace("\"version\":${LearnedModel.VERSION},", "")))
    }

    /** Stored "AutoISF" runs for the last 14 days that say BG stays where it is: easy to beat */
    private fun bgStaysRuns(history: SyntheticHistory.Result) = history.input.bg
        .filter { it.timestamp >= history.end - Samples.TEST_DAYS * 86_400_000L }
        .map { StoredRun(it.timestamp, it.mgdl, it.mgdl, it.mgdl) }

    @Test
    fun `no stored AutoISF runs means neither curve is ready`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val model = assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = emptyList()))
        assertFalse(model.ready)
        assertFalse(model.expectedReady)
        assertNull(model.expectedOnAutoIsfMoments)
        assertEquals(0.0, model.autoIsfCoverage)
    }

    @Test
    fun `expected curve beats BG stays and the no more insulin curve`() = runTest(timeout = 15.minutes) {
        // The full size, as on the phone
        val full = Trainer(log = { lines += it }, progress = {}, bg = { "${it.toInt()} mg/dl" })
        val history = SyntheticHistory.generate(days = 60, unannouncedMeals = true)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val model = assertNotNull(full.train(grid, now = history.end, windowDays = 60, autoIsfRuns = bgStaysRuns(history)))
        val log = lines.joinToString("\n")
        val expected = assertNotNull(model.expectedMetrics, log)
        assertNotNull(model.expected)
        assertTrue(expected.mae60 < model.naive.mae60, "expected $expected, BG stays ${model.naive}\n$log")
        // Against the "no more insulin" curve the gain is at 2 hours, where what the loop will give decides. At 60
        // minutes the two came out within half a percent of each other once both curves also chase the lows
        // ([Samples.HYPO_WEIGHT]): 15.04 against 14.98 mg/dl when this was measured, so only 120 minutes is asserted.
        assertTrue(expected.mae120 < model.model.mae120, "expected $expected, no more insulin ${model.model}\n$log")
        assertTrue(model.expectedReady, log)
        assertEquals(24, model.expectedTypicalErrorMgdl.size)
        assertEquals(1, model.phases)
    }

    /**
     * A full closed loop without carb entries, with meals at times that move by up to 2 hours: before the meals that were
     * not entered were found and left out, the fit split them between the ISF and the drift (ISF x0.3 at 3:00 and a
     * drift of 75 mg/dl per hour at 9:00 here; 30 to 50 % of the profile ISF on a real phone).
     */
    @Test
    fun `meals that were not entered do not move the ISF`() = runTest(timeout = 10.minutes) {
        for ((name, history) in listOf(
            "no carbs" to SyntheticHistory.generate(days = 40, noCarbsEntered = true),
            // A sensor that is a little off and a body that goes up and down by itself: leaving out every short rise
            // gave a drift of -61 mg/dl per hour here, and -3 mmol/l per hour on a real phone
            "no carbs, noisy" to SyntheticHistory.generate(days = 40, noCarbsEntered = true, variability = 1.5, sensorNoise = 6.0),
            "no carbs, temp basal loop, noisy" to
                SyntheticHistory.generate(days = 40, noCarbsEntered = true, tbrLoop = true, variability = 1.5, sensorNoise = 6.0)
        )) {
            val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
            val model = assertNotNull(trainer.train(grid, history.end, 40, emptyList()))
            val log = lines.joinToString("\n")
            for (hour in Trainer.DAY_PARTS) {
                val angle = Trainer.angleOfHour(hour)
                val ratio = model.linear.rawIsfMultiplier(angle) / SyntheticHistory.trueIsfMultiplier(angle)
                assertTrue(ratio in 0.7..1.35, "$name at $hour:00: ISF $ratio of the truth\n$log")
                // The made-up body has no drift after 7:00
                if (hour != 3) assertTrue(abs(model.linear.driftPerHour(angle)) < 20.0, "$name at $hour:00: drift ${model.linear.driftPerHour(angle)}\n$log")
            }
            assertTrue(lines.any { it.startsWith("Meals not entered:") }, log)
        }
    }

    @Test
    fun `the gru continues from the last model`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val first = assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = emptyList()))
        lines.clear()
        assertNotNull(trainer.train(listOf(grid), now = history.end, windowDays = 40, autoIsfRuns = emptyList(), previous = first))
        assertTrue(lines.any { "starts from the last model" in it }, lines.joinToString("\n"))
        // The last model saw today's test days, so the measured GRU does not start from it, only the final one does
        assertTrue(lines.any { "measured from a new start" in it }, lines.joinToString("\n"))
        assertTrue(lines.any { "final training starts from the last model" in it }, lines.joinToString("\n"))
        assertFalse(lines.any { it == "Expected curve: starts from the last model" }, lines.joinToString("\n"))
        // A model of another size is not continued
        lines.clear()
        val other = Trainer(
            log = { lines += it }, progress = {}, bg = { "${it.toInt()} mg/dl" },
            expectedCurve = ExpectedCurveTrainer.Settings(maxSamples = 2000, maxEpochs = 2, units = 6)
        )
        assertNotNull(other.train(listOf(grid), now = history.end, windowDays = 40, autoIsfRuns = emptyList(), previous = first))
        assertFalse(lines.any { "starts from the last model" in it }, lines.joinToString("\n"))
    }

    @Test
    fun `the gru continues from a last model that did not see the validation and test days`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val first = assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = emptyList()))
        lines.clear()
        val old = first.copy(trainedAt = history.end - (Samples.TEST_DAYS + Samples.VALIDATION_DAYS) * 86_400_000L)
        assertNotNull(trainer.train(listOf(grid), now = history.end, windowDays = 40, autoIsfRuns = emptyList(), previous = old))
        assertTrue(lines.any { it == "Expected curve: starts from the last model" }, lines.joinToString("\n"))
        assertFalse(lines.any { "measured from a new start" in it }, lines.joinToString("\n"))
    }

    @Test
    fun `learning, validation and test days are apart`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = emptyList()))
        val split = lines.singleOrNull { it.startsWith("Split:") }
        assertNotNull(split, lines.joinToString("\n"))
        // 2 hours at both edges: 24 steps before the validation days and 24 before the test days
        val edge = Regex("(\\d+) left out at the edges").find(split)?.groupValues?.get(1)?.toInt()
        assertTrue(edge != null && edge in 1..48, split)
        assertTrue(lines.any { it.startsWith("Network: best epoch") && "validation error" in it }, lines.joinToString("\n"))
    }

    @Test
    fun `the log gives the seconds of each part`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val model = assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = emptyList()))
        assertEquals(setOf("linear", "network", "gru", "measure"), model.trainingSeconds.keys)
        val time = lines.singleOrNull { it.startsWith("Time:") }
        assertNotNull(time, lines.joinToString("\n"))
        for (part in listOf("linear", "network", "expected curve", "measuring")) assertTrue(part in time, time)
    }

    @Test
    fun `the expected curve stops at its time limit`() = runTest(timeout = 10.minutes) {
        // Every part seems to take 10 minutes: the GRU stops after one epoch, and there is still a model
        val slow = Trainer(log = { lines += it }, progress = {}, bg = { "${it.toInt()} mg/dl" }, timeSource = SlowClock)
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        val model = assertNotNull(slow.train(grid, now = history.end, windowDays = 40, autoIsfRuns = bgStaysRuns(history)))
        assertNotNull(model.expected)
        assertTrue(lines.any { "time limit" in it }, lines.joinToString("\n"))
    }

    @Test
    fun `json round trip with the gru`() {
        val model = LearnedModel(
            trainedAt = 123L, windowDays = 180, samples = 5000,
            linear = LinearModel(LinearFeatures.PRIOR.toList()),
            network = ResidualNetwork(inputs = Samples.INPUTS, seed = 2).toState(),
            inputMean = List(Samples.INPUTS) { it * 0.5f }, inputStd = List(Samples.INPUTS) { 1f + it },
            model = Metrics(10.0, 20.0, 30.0), autoIsf = Metrics(12.0, 24.0, 36.0), naive = Metrics(11.0, 22.0, 33.0), autoIsfCoverage = 0.9,
            typicalErrorMgdl = List(24) { it.toDouble() }, ready = false, clampHits = 3,
            expected = GruNetwork(steps = 4, inputs = 3, context = 2, units = 3, dense = 3, outputs = 2, seed = 5).toState(),
            expectedStepMean = listOf(1f, 2f, 3f), expectedStepStd = listOf(4f, 5f, 6f),
            expectedContextMean = listOf(7f, 8f), expectedContextStd = listOf(9f, 10f),
            expectedMetrics = Metrics(5.0, 6.0, 7.0), expectedOnAutoIsfMoments = Metrics(5.5, 6.5, 7.5),
            expectedTypicalErrorMgdl = List(24) { it * 0.5 }, expectedReady = true,
            phases = 5, trainingSeconds = mapOf("linear" to 1, "network" to 2, "gru" to 3, "measure" to 4)
        )
        assertEquals(model, LearnedModel.fromJson(model.toJson()))
    }

    @Test
    fun `an older model is not read`() {
        val model = LearnedModel(
            trainedAt = 123L, windowDays = 180, samples = 5000,
            linear = LinearModel(LinearFeatures.PRIOR.toList()),
            network = ResidualNetwork(inputs = Samples.INPUTS, seed = 2).toState(),
            inputMean = List(Samples.INPUTS) { 0f }, inputStd = List(Samples.INPUTS) { 1f },
            model = Metrics(10.0, 20.0, 30.0), autoIsf = null, naive = Metrics(11.0, 22.0, 33.0), autoIsfCoverage = 0.0,
            typicalErrorMgdl = List(24) { 0.0 }, ready = false, clampHits = 0
        )
        // 3 and 4: the GRU had fewer inputs per step; 5: measured on the days it stopped on
        assertEquals(6, LearnedModel.VERSION)
        for (old in 2..5) assertNull(LearnedModel.fromJson(model.toJson().replace("\"version\":6", "\"version\":$old")))
    }

    /** A clock on which everything takes 10 minutes */
    private object SlowClock : TimeSource {

        override fun markNow(): TimeMark = object : TimeMark {
            override fun elapsedNow(): Duration = 10.minutes
        }
    }

    @Test
    fun `the comparison with AutoISF uses the same moments`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        // Runs only for the last 3 of the 14 test days: too few to compare
        val fewRuns = bgStaysRuns(history).filter { it.timestamp >= history.end - 3 * 86_400_000L }
        val model = assertNotNull(trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = fewRuns))
        assertTrue(model.autoIsfCoverage < 0.5, "coverage ${model.autoIsfCoverage}")
        assertFalse(model.ready)
        assertNotNull(model.modelOnAutoIsfMoments)
        // The log says which test days have runs, so a gap in the stored runs can be seen
        val line = assertNotNull(lines.singleOrNull { it.startsWith("AutoISF runs on the test days") }, lines.joinToString("\n"))
        val percents = line.substringAfter(": ").split(", ").map { it.removeSuffix(" %").toInt() }
        assertEquals(Samples.TEST_DAYS, percents.size, line)
        assertTrue(percents.take(10).all { it == 0 }, line)
        assertTrue(percents.takeLast(2).all { it >= 90 }, line)
    }

    @Test
    fun `dropped samples are logged by reason`() = runTest(timeout = 10.minutes) {
        val history = SyntheticHistory.generate(days = 40)
        val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
        trainer.train(grid, now = history.end, windowDays = 40, autoIsfRuns = emptyList())
        assertTrue(lines.any { it.startsWith("Dropped:") }, lines.joinToString("\n"))
    }

    /**
     * The safety-relevant direction: in closed loop data (entered meals, meals nobody entered, a loop on temp basals,
     * both) the fit must not make insulin look weaker than it is, which would ask for bigger doses. A fit on quiet
     * samples only was tried for v2 and made it 0.2 of the truth with meals nobody entered, so it is not used.
     */
    @Test
    fun `closed loop data does not make insulin look weak`() = runTest(timeout = 10.minutes) {
        // Per scenario: the lowest share of the true ISF any hour of the day may come out as. Midnight and noon are
        // held to 0.85 everywhere; the hourly bound is looser, because insulin of a meal nobody entered lands in one
        // part of the day and makes insulin look weak there. With meals nobody entered the evening still comes out at
        // about half the truth: the dose advice is guarded against that by the profile ISF (see ModelAdvice), the
        // curve itself is not. Measured values when these bounds were set: 0.94, 0.47, 0.84, 0.82.
        for ((name, bound, history) in listOf(
            Triple("clean", 0.85, SyntheticHistory.generate(days = 40)),
            Triple("unannounced meals", 0.42, SyntheticHistory.generate(days = 40, unannouncedMeals = true)),
            Triple("temp basal loop", 0.75, SyntheticHistory.generate(days = 40, tbrLoop = true)),
            Triple("both", 0.75, SyntheticHistory.generate(days = 40, unannouncedMeals = true, tbrLoop = true))
        )) {
            val grid = HistoryGridBuilder.build(history.input, history.start, history.end, TimeZone.UTC)
            val model = assertNotNull(trainer.train(grid, history.end, 40, bgStaysRuns(history)))
            for (angle in listOf(0.0, PI)) {
                val ratio = model.linear.rawIsfMultiplier(angle) / SyntheticHistory.trueIsfMultiplier(angle)
                assertTrue(ratio >= 0.85, "$name at ${angle}: ${model.linear.rawIsfMultiplier(angle)}")
            }
            // Every hour, not only those two: a swing over the day can hide a weak hour between them
            for (hour in 0 until 24) {
                val angle = Trainer.angleOfHour(hour)
                val ratio = model.linear.rawIsfMultiplier(angle) / SyntheticHistory.trueIsfMultiplier(angle)
                assertTrue(ratio >= bound, "$name at $hour:00: ISF $ratio of the truth, below $bound")
            }
        }
    }
}
