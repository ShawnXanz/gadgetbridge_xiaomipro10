/*  Copyright (C) 2026 Dany Mestas

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.util.sleep

import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.PI
import kotlin.math.sin

class SleepSessionEstimatorTest {
    private val bedtime: Instant = Instant.parse("2024-03-04T20:30:00Z")

    private fun minute(index: Int, kind: SleepMinuteKind, movement: Float = 0f, heartRate: Float? = null) =
        SleepMinute(bedtime.plusSeconds(60L * index), kind, movement, heartRate)

    /** Restless, 240 still minutes, 20 not worn, 200 still, restless. */
    private val night: List<SleepMinute> = buildList {
        var i = 0
        repeat(30) { add(minute(i, SleepMinuteKind.RAW, 8f + (i * 5) % 8, 64f)); i++ }
        repeat(240) { add(minute(i, SleepMinuteKind.RAW, 0f, heartRate(i))); i++ }
        repeat(20) { add(minute(i, SleepMinuteKind.UNMEASURABLE)); i++ }
        repeat(200) { add(minute(i, SleepMinuteKind.RAW, 0f, heartRate(i))); i++ }
        repeat(30) { add(minute(i, SleepMinuteKind.RAW, 8f + (i * 5) % 8, 64f)); i++ }
    }

    private fun heartRate(index: Int): Float = 52f + 4f * sin(2 * PI * index / 90.0).toFloat()

    private val from = bedtime.epochSecond.toInt()
    private val to = bedtime.plusSeconds(86_400).epochSecond.toInt()

    private fun sessions(from: Int, to: Int, unknownKind: ActivityKind?) =
        SleepSessionEstimator.estimate(from, to, unknownKind) { _, _ -> night }

    @Test
    fun aNotWornGap_takesTheGivenKind() {
        val stages = sessions(from, to, ActivityKind.SLEEP_ANY).single().stages

        val unknown = stages.filter { it.kind == ActivityKind.SLEEP_ANY }
        assertEquals(20 * 60_000L, unknown.sumOf { it.endTime - it.startTime })
    }

    @Test
    fun aNotWornGap_isLeftOutWithoutAKind() {
        val stages = sessions(from, to, null).single().stages

        assertTrue(stages.none { it.kind == ActivityKind.SLEEP_ANY })
        val covered = stages.sumOf { it.endTime - it.startTime }
        val span = stages.last().endTime - stages.first().startTime
        assertEquals(20 * 60_000L, span - covered)
    }

    @Test
    fun everyStage_keepsItsSpanAndGetsItsKind() {
        val kinds = mapOf(
            EstimatedStage.AWAKE to ActivityKind.AWAKE_SLEEP,
            EstimatedStage.LIGHT to ActivityKind.LIGHT_SLEEP,
            EstimatedStage.DEEP to ActivityKind.DEEP_SLEEP,
            EstimatedStage.REM to ActivityKind.REM_SLEEP,
            EstimatedStage.UNKNOWN to ActivityKind.SLEEP_ANY,
        )
        val estimated = SleepStageEstimator.estimateAll(night).single().stages
        assertTrue(estimated.map { it.stage }.containsAll(listOf(EstimatedStage.LIGHT, EstimatedStage.DEEP, EstimatedStage.REM)))

        assertEquals(
            estimated.map { Triple(kinds[it.stage], it.start.toEpochMilli(), it.end.toEpochMilli()) },
            sessions(from, to, ActivityKind.SLEEP_ANY).single().stages.map { Triple(it.kind, it.startTime, it.endTime) }
        )
    }

    @Test
    fun aSession_belongsToTheRangeHoldingItsOnset() {
        val onset = SleepStageEstimator.estimateAll(night).single().onset.epochSecond.toInt()

        assertEquals(1, sessions(onset, onset + 1, null).size)
        assertEquals(0, sessions(onset + 1, to, null).size)
        assertEquals(0, sessions(from, onset, null).size)
    }

    @Test
    fun minutesAreRead_fromHalfADayBeforeToADayAfterTheRange() {
        var read: Pair<Int, Int>? = null

        SleepSessionEstimator.estimate(from, to, null) { a, b -> read = a to b; emptyList() }

        assertEquals(from - 12 * 3600 to to + 24 * 3600, read)
    }
}
