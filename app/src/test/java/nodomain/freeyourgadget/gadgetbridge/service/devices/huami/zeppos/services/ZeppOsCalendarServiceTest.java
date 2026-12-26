/*  Copyright (C) 2026 dusberendguy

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.huami.zeppos.services;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Collections;
import java.util.TimeZone;

import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class ZeppOsCalendarServiceTest {
    @Test
    public void testCalendarV4() {
        final byte[] expected = GB.hexStringToByteArray("23c5bfe56a54657374313000003230323631303331543133303030305a003230323631303331543134303030305a008403000000000082c7bfe56a44656c667400");
        final byte[] actual = ZeppOsCalendarService.encodeEventV4(0x6ae5bfc5, "Test10", null, 1793451600, 1793455200, 900, false, 0x6ae5bfc7, "Delft");
        assertArrayEquals(expected, actual);
    }

    @Test
    public void testCalendarV4AllDay() {
        final byte[] expected = GB.hexStringToByteArray("230ebde56a5665726a6161726461672076616e20426572656e640066656c69636974656572206a65206d61617421003230323631323034543233303030305a003230323631323035543233303030305a00ffffffff0001008296bfe56a00");
        final TimeZone tz = TimeZone.getTimeZone("Europe/Amsterdam");
        final int start = 1796428800;
        final int startTime = ZeppOsCalendarService.allDayToLocalV4(start, tz);
        final int endTime = ZeppOsCalendarService.allDayToLocalV4(start + 24 * 60 * 60, tz);
        final byte[] actual = ZeppOsCalendarService.encodeEventV4(0x6ae5bd0e, "Verjaardag van Berend", "feliciteer je maat!", startTime, endTime, -1, true, 0x6ae5bf96, null);
        assertArrayEquals(expected, actual);
    }

    @Test
    public void testReminderV4() {
        final int start = 1796428800;
        assertEquals(-1, ZeppOsCalendarService.reminderV4(start, null));
        assertEquals(0, ZeppOsCalendarService.reminderV4(start, Collections.singletonList(start * 1000L)));
        assertEquals(25200, ZeppOsCalendarService.reminderV4(start, Collections.singletonList((start - 25200) * 1000L)));
        assertEquals(-1, ZeppOsCalendarService.reminderV4(start, Collections.singletonList((start + 32400) * 1000L)));
    }
}
