/*  Copyright (C) 2026 Gian Lorenzo Pontrandolfi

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
package nodomain.freeyourgadget.gadgetbridge.widgets.impl

import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.NumberFormat

class StressDataTest : TestBase() {
    private val colors = intArrayOf(1, 2, 3, 4)

    // Two relaxed readings, one mild and one moderate, each standing for a 30 minute slot
    private fun data(inPercents: Boolean) = StressData(
        value = 35,
        ranges = intArrayOf(1, 30, 60, 80),
        totalTime = intArrayOf(2 * 1800, 1800, 1800, 0),
        inPercents = inPercents,
    )

    @Test
    fun timeInZonesAsShareOfReadings() {
        val legend = stressTimeInZones(context, data(inPercents = true), colors).second
        val percent = NumberFormat.getPercentInstance()
        assertEquals(
            listOf(percent.format(0.5), percent.format(0.25), percent.format(0.25), percent.format(0.0)),
            legend.map { it.value.toString() }
        )
    }

    @Test
    fun timeInZonesAsTime() {
        val legend = stressTimeInZones(context, data(inPercents = false), colors).second
        val time = { hours: Int, minutes: Int -> context.getString(R.string.widget_duration_hours_minutes, hours, minutes) }
        assertEquals(listOf(time(1, 0), time(0, 30), time(0, 30), time(0, 0)), legend.map { it.value.toString() })
    }
}
