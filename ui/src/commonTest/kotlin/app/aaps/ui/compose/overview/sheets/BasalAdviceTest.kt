package app.aaps.ui.compose.overview.sheets

import app.aaps.core.interfaces.aps.Predictions
import app.aaps.core.interfaces.aps.RT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** autoISF build: the advice and the input check of the card "Own temp basal" */
class BasalAdviceTest {

    private val minute = 60_000L
    private val profileRate = 0.40
    private val limits = TbrLimits(isPercentPump = true, percentStep = 10, absoluteStep = 0.05, maxPercent = 500, maxIsPump = true)

    private fun rt(
        eventual: Double? = 137.0,
        target: Double? = 108.0,
        sensitivity: Double? = 50.0,
        smb: Double? = 0.3,
        curve: List<Int>? = null
    ) = RT(
        runningDynamicIsf = false, eventualBG = eventual, targetBG = target, variable_sens = sensitivity, units = smb,
        predBGs = curve?.let { Predictions(IOB = it) }
    )

    private fun facts(
        result: RT? = rt(),
        bg: Double? = 150.0,
        ageMs: Long = 3 * minute,
        iobRoom: Double? = 5.0,
        low: Double = 72.0
    ) = basalAdviceFactsOf(BasalAdviceInput(bg, low, result, ageMs, iobRoom))

    private fun advice(facts: BasalAdviceFacts, minutes: Int = 120, rate: Double = profileRate, limits: TbrLimits = this.limits) =
        basalAdviceFor(facts, rate, limits, minutes)

    // ----- the facts

    @Test
    fun theNeedIsTheDistanceToTheTargetOverTheSensitivityMinusTheSmb() {
        val f = facts()
        assertTrue(f.usable)
        // (137 - 108) / 50 = 0.58 U, and the loop just gave 0.30 U of it
        assertEquals(0.28, f.neededUnits, 1e-9)
        assertFalse(f.lowGuard)
    }

    @Test
    fun theRoomOfMaxIobCapsTheNeed() {
        assertEquals(0.1, facts(iobRoom = 0.1).neededUnits, 1e-9)
        assertEquals(0.0, facts(iobRoom = -1.0).neededUnits, 1e-9)
    }

    @Test
    fun noRunNoGlucoseOrAnOldRunGivesNoFacts() {
        assertFalse(facts(result = null).usable)
        assertFalse(facts(bg = null).usable)
        assertFalse(facts(ageMs = 16 * minute).usable)
        assertTrue(facts(ageMs = 15 * minute).usable)
        assertFalse(facts(result = rt(sensitivity = null)).usable)
        assertFalse(facts(result = rt(sensitivity = 0.0)).usable)
        assertFalse(facts(result = rt(target = null)).usable)
        assertFalse(facts(result = rt(eventual = null)).usable)
    }

    @Test
    fun theLowestPredictedValueCountsAgainstTheEventualOne() {
        // The curve dips to 90 on the way to 137: the need is worked out from 90
        val curve = (0..24).map { if (it == 10) 90 else 130 }
        val f = facts(result = rt(curve = curve))
        assertEquals(90.0, f.basisMgdl!!, 0.0)
        assertEquals(90.0, f.minPredictedMgdl!!, 0.0)
        assertEquals(50, f.minPredictedInMinutes)
        assertEquals((90 - 108) / 50.0, f.neededUnits, 1e-9)
        assertFalse(f.lowGuard)
    }

    @Test
    fun aPredictionBelowTheLowMarkIsALowGuardAndNeverRaises() {
        val f = facts(result = rt(curve = (0..24).map { if (it == 6) 65 else 140 }))
        assertTrue(f.lowGuard)
        assertFalse(f.bgBelowLow)
        assertTrue(f.neededUnits < 0.0)
    }

    @Test
    fun glucoseBelowTheLowMarkNeverRaisesEvenWithoutCurves() {
        val f = facts(bg = 60.0, result = rt(curve = null))
        assertTrue(f.lowGuard)
        assertTrue(f.bgBelowLow)
        assertEquals(0.0, f.neededUnits, 0.0)
        assertEquals(BasalAdviceKind.HOLD, advice(f).kind)
    }

    // ----- the advice for a duration

    @Test
    fun twoHoursOfTheNeedGive130Percent() {
        val a = advice(facts(), minutes = 120)
        assertEquals(BasalAdviceKind.RAISE, a.kind)
        // 0.28 U over 2 h on 0.40 U/h is 135 %: rounded down to the step of 10 %
        assertEquals(130, a.percent)
        assertEquals(0.12, a.deltaRate, 1e-9)
        assertEquals(0.24, a.deltaUnits, 1e-9)
    }

    @Test
    fun oneHourOfTheSameNeedGivesMore() {
        assertEquals(170, advice(facts(), minutes = 60).percent)
        assertEquals(110, advice(facts(), minutes = 240).percent)
    }

    @Test
    fun anAdviceNeverGivesMoreThanTheNumbersSay() {
        // 0.358 U over 2 h on 0.40 U/h is 144.75 %: 140, not 150
        val f = facts(result = rt(smb = 0.0, eventual = 108 + 0.358 * 50))
        assertEquals(140, advice(f, minutes = 120).percent)
    }

    @Test
    fun aNegativeNeedLowersTheBasal() {
        // (90 - 108) / 50 = -0.36 U over 1 h on 0.40 U/h: 10 %
        val f = facts(result = rt(eventual = 90.0, curve = (0..24).map { 150 - it * 60 / 24 }))
        val a = advice(f, minutes = 60)
        assertEquals(BasalAdviceKind.LOWER, a.kind)
        assertEquals(10, a.percent)
        assertEquals(-0.36, a.deltaUnits, 1e-9)
    }

    @Test
    fun aLowPredictionGivesLowAndNeverLessThanZeroPercent() {
        val f = facts(result = rt(curve = (0..24).map { if (it >= 6) 60 else 140 }))
        val a = advice(f, minutes = 60)
        assertEquals(BasalAdviceKind.LOW, a.kind)
        assertEquals(0, a.percent)
        // 0 % takes away only the profile basal of the hour, less than the surplus of the need
        assertEquals(-0.40, a.deltaUnits, 1e-9)
        assertTrue(-f.neededUnits > 0.40)
    }

    @Test
    fun noNeedMeansKeep() {
        assertEquals(BasalAdviceKind.KEEP, advice(facts(result = rt(eventual = 108.0, smb = 0.0))).kind)
        // The SMB of the run already covers the need
        assertEquals(BasalAdviceKind.KEEP, advice(facts(result = rt(eventual = 120.0, smb = 0.3))).kind)
    }

    @Test
    fun aTinyChangeMeansKeep() {
        // 0.04 U over 2 h is 0.02 U/h: 105 %, rounded down to 100 %
        assertEquals(BasalAdviceKind.KEEP, advice(facts(result = rt(eventual = 108 + 0.04 * 50, smb = 0.0))).kind)
    }

    @Test
    fun theAdviceStaysInsideTheLimits() {
        val big = facts(result = rt(eventual = 400.0, smb = 0.0))
        assertEquals(200, advice(big, minutes = 60, limits = limits.copy(maxPercent = 200)).percent)
    }

    @Test
    fun aPumpWithAnAbsoluteRateRoundsTheRateDownToItsStep() {
        val absolute = limits.copy(isPercentPump = false)
        val a = advice(facts(), minutes = 120, limits = absolute)
        // 0.40 + 0.14 = 0.54 U/h, down to 0.50 U/h = 125 %
        assertEquals(125, a.percent)
        assertEquals(0.10, a.deltaRate, 1e-9)
    }

    @Test
    fun noFactsNoProfileOrNoTimeGiveNoAdvice() {
        assertEquals(BasalAdviceKind.NONE, advice(BasalAdviceFacts()).kind)
        assertEquals(BasalAdviceKind.NONE, advice(facts(), rate = 0.0).kind)
        assertEquals(BasalAdviceKind.NONE, advice(facts(), minutes = 0).kind)
    }

    // ----- the typed value

    private fun input(text: String, asRate: Boolean = false, limits: TbrLimits = this.limits, rate: Double = profileRate) = tbrInputOf(text, asRate, rate, limits)

    @Test
    fun nothingOrBlankIsEmpty() {
        assertEquals(TbrInput.Empty, input(""))
        assertEquals(TbrInput.Empty, input("  "))
    }

    @Test
    fun noNumberIsInvalid() {
        assertEquals(TbrInput.Invalid, input("abc"))
        assertEquals(TbrInput.Invalid, input("-5"))
        assertEquals(TbrInput.Invalid, input("0.5", asRate = true, rate = 0.0))
    }

    @Test
    fun aPercentOnTheStepIsTakenAsItIs() {
        val ok = assertIs<TbrInput.Ok>(input("130"))
        assertEquals(130, ok.percent)
        assertEquals(0.52, ok.rate, 1e-9)
        assertFalse(ok.snapped)
        assertEquals(0, assertIs<TbrInput.Ok>(input("0")).percent)
    }

    @Test
    fun aPercentOffTheStepGoesToTheNearestStep() {
        val down = assertIs<TbrInput.Ok>(input("133"))
        assertEquals(130, down.percent)
        assertTrue(down.snapped)
        assertEquals(140, assertIs<TbrInput.Ok>(input("135")).percent)
    }

    @Test
    fun aRateIsTurnedIntoThePercentOfTheProfile() {
        val ok = assertIs<TbrInput.Ok>(input("0.55", asRate = true))
        // 137.5 % goes to 140 % = 0.56 U/h
        assertEquals(140, ok.percent)
        assertEquals(0.56, ok.rate, 1e-9)
        assertTrue(ok.snapped)
        // A comma works as the separator
        assertEquals(130, assertIs<TbrInput.Ok>(input("0,5", asRate = true)).percent)
    }

    @Test
    fun aValueAboveTheLimitIsTooHigh() {
        val tooHigh = assertIs<TbrInput.TooHigh>(input("600"))
        assertEquals(500, tooHigh.maxPercent)
        assertTrue(tooHigh.maxIsPump)
        val settings = assertIs<TbrInput.TooHigh>(input("250", limits = limits.copy(maxPercent = 200, maxIsPump = false)))
        assertFalse(settings.maxIsPump)
        assertEquals(500, assertIs<TbrInput.Ok>(input("500")).percent)
    }

    @Test
    fun aPumpWithAnAbsoluteRateRoundsTheTypedRateToItsStep() {
        val absolute = limits.copy(isPercentPump = false)
        val ok = assertIs<TbrInput.Ok>(input("0.52", asRate = true, limits = absolute))
        // 0.52 U/h goes to 0.50 U/h = 125 %
        assertEquals(125, ok.percent)
        assertEquals(0.50, ok.rate, 1e-9)
        assertTrue(ok.snapped)
    }

    // ----- the step buttons

    @Test
    fun theStepButtonsStartAtTheProfile() {
        assertEquals(110, tbrStep(null, 1, profileRate, limits))
        assertEquals(90, tbrStep(null, -1, profileRate, limits))
    }

    @Test
    fun theStepButtonsGoToTheGridFirst() {
        assertEquals(140, tbrStep(133, 1, profileRate, limits))
        assertEquals(130, tbrStep(133, -1, profileRate, limits))
        assertEquals(130, tbrStep(120, 1, profileRate, limits))
    }

    @Test
    fun theStepButtonsStayBetweenZeroAndTheLimit() {
        assertEquals(0, tbrStep(0, -1, profileRate, limits))
        assertEquals(500, tbrStep(500, 1, profileRate, limits))
        assertEquals(200, tbrStep(195, 1, profileRate, limits.copy(maxPercent = 200)))
    }

    @Test
    fun theStepButtonsOfAnAbsolutePumpMoveTheRate() {
        // 0.50 + 0.05 = 0.55 U/h = 110 %
        assertEquals(110, tbrStep(100, 1, 0.5, limits.copy(isPercentPump = false)))
    }

    // ----- the warning

    private val rising = facts()

    @Test
    fun aValueFarFromTheAdviceGetsAWarning() {
        val a = advice(rising, minutes = 120)
        assertEquals(TbrWarning.MORE, tbrWarningOf(250, 2.0, profileRate, rising, a))
        assertEquals(TbrWarning.LESS, tbrWarningOf(50, 2.0, profileRate, rising, a))
        assertEquals(TbrWarning.NONE, tbrWarningOf(150, 2.0, profileRate, rising, a))
        assertEquals(TbrWarning.NONE, tbrWarningOf(130, 2.0, profileRate, rising, a))
    }

    @Test
    fun noWarningWithoutAPercentAdvice() {
        val keep = advice(facts(result = rt(eventual = 108.0, smb = 0.0)))
        assertEquals(TbrWarning.NONE, tbrWarningOf(300, 2.0, profileRate, rising, keep))
        assertEquals(TbrWarning.NONE, tbrWarningOf(300, 2.0, profileRate, null, BasalAdvice()))
    }

    @Test
    fun raisingWhileLowIsAlwaysWarnedAbout() {
        val low = facts(result = rt(curve = (0..24).map { if (it >= 6) 60 else 140 }))
        val a = advice(low, minutes = 60)
        assertEquals(TbrWarning.LOW, tbrWarningOf(120, 1.0, profileRate, low, a))
        // 100 % and less do not raise
        assertEquals(TbrWarning.NONE, tbrWarningOf(100, 1.0, profileRate, low, a))
        assertEquals(TbrWarning.NONE, tbrWarningOf(0, 1.0, profileRate, low, a))
    }
}
