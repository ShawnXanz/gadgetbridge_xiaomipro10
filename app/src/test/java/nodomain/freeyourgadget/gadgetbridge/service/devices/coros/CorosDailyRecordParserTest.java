/*  Copyright (C) 2026 Rafal Wisniewski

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CorosDailyRecordParserTest {

    /** The first daily dump after the watch's history began: a zone, a
     *  heart rate, two activity slots and a telemetry record. */
    private static final String FIRST_DUMP =
        "ef03a55a0001010100000004020d1222" +
            "50509e531804" +
            "522ccb674e00" +
            "b428cb672ccb670034030000" +
            "870503509e531800000000000000000000000000000000000000" +
            "5061f9166bfc" +
            "b42ccb672ecb670090010000" +
            "50e39e531804";

    /** The night of 2026-12-07/08 as the watch recorded it (kind 15 record,
     *  byte for byte). The official app shows 22:44-08:15 local: light
     *  313 min, deep 65, REM 180, awake 14. */
    private static final String SLEEP_NIGHT =
        "37030000000020ce5318fa20ce531801d4ce53180348d3531804acd8531801e8d85318037cdb5318" +
            "04e4dc531803c0e2531801fce25318038ce9531801c8e953180398ec5318044ced5318032cef5318" +
            "057cf9531803f4f9531805d4fb5318031803541805f804541803a809541805b01054180328115418" +
            "04e8145418012415541803f01b54180554215418044422541803d8245418054026541803782a5418" +
            "04842d54180360335418019c33541803d83354180530365418038838541801c438541803c03c5418" +
            "054044541803a845541801e4455418030048541805f048541803fc4b541801384c541803a04d5418" +
            "0524515418016051541803045354180140535418037c53541801b853541803305454180130545418" +
            "fb";

    static byte[] hex(final String hex) {
        final byte[] out = new byte[hex.length() / 2];
        for (int index = 0; index < out.length; index++) {
            out[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return out;
    }

    @Test
    public void firstDumpDecodesZoneHeartRateAndSlots() {
        final CorosDailyRecordParser.DailyFile file = CorosDailyRecordParser.parse(hex(FIRST_DUMP));

        // Two hourly zone records at +60 (Poland), one odd-second event at -60.
        assertEquals(3, file.zones.size());
        assertEquals(1796667600L, file.zones.get(0).ts());
        assertEquals(60, file.zones.get(0).utcOffsetMinutes());
        assertEquals(-60, file.zones.get(1).utcOffsetMinutes());

        // One heart rate at 18:20 UTC: 78 bpm.
        assertEquals(1, file.heartRates.size());
        assertEquals(1796667600L, file.heartRates.get(0).ts());
        assertEquals(78, file.heartRates.get(0).bpm());
        assertEquals(0, file.heartRates.get(0).flags());

        // Two activity slots: 205 and 100 calories, no steps yet.
        assertEquals(2, file.activitySlots.size());
        assertEquals(1796667360L, file.activitySlots.get(0).startTs());
        assertEquals(1796667600L, file.activitySlots.get(0).endTs());
        assertEquals(205, file.activitySlots.get(0).calories());
        assertEquals(0, file.activitySlots.get(0).steps());
        assertEquals(0, file.activitySlots.get(0).activeSeconds());
        assertEquals(100, file.activitySlots.get(1).calories());

        assertTrue(file.sleeps.isEmpty());
        // The telemetry record (kind 11) is counted, not decoded.
        assertEquals(1, file.ignoredRecords);
    }

    @Test
    public void sleepStagesMatchTheOfficialApp() {
        final CorosDailyRecordParser.Sleep sleep = CorosDailyRecordParser.parseSleep(hex(SLEEP_NIGHT));
        // 2026-12-07 21:44 UTC = 22:44 local, until 07:16 UTC = 08:16 local.
        assertEquals(1796679840L, sleep.getStartTs());
        assertEquals(1796714160L, sleep.getEndTs());
        assertEquals(53, sleep.getStages().size());
        // The official app shows the same minutes: light 313, deep 65,
        // REM 180, awake 14.
        assertEquals(313 * 60L, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.LIGHT));
        assertEquals(65 * 60L, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.DEEP));
        assertEquals(180 * 60L, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.REM));
        assertEquals(14 * 60L, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.AWAKE));
    }

    /** The guards, built by mutating the valid record instead of hand-typing hex. */
    @Test
    public void malformedSleepRecordsStayOut() {
        final byte[] night = hex(SLEEP_NIGHT);

        // The start marker damaged.
        final byte[] noStart = night.clone();
        noStart[10] = 0x01;
        assertNull(CorosDailyRecordParser.parseSleep(noStart));

        // The end marker damaged.
        final byte[] noEnd = night.clone();
        noEnd[noEnd.length - 1] = 0x03;
        assertNull(CorosDailyRecordParser.parseSleep(noEnd));

        // The end before the start: the end marker's time set to zero.
        final byte[] endsTooEarly = night.clone();
        endsTooEarly[endsTooEarly.length - 5] = 0;
        endsTooEarly[endsTooEarly.length - 4] = 0;
        endsTooEarly[endsTooEarly.length - 3] = 0;
        endsTooEarly[endsTooEarly.length - 2] = 0;
        assertNull(CorosDailyRecordParser.parseSleep(endsTooEarly));

        // Two stages swapped, so the times no longer run in order.
        final byte[] outOfOrder = night.clone();
        for (int index = 0; index < 5; index++) {
            final byte tmp = outOfOrder[11 + index];
            outOfOrder[11 + index] = outOfOrder[16 + index];
            outOfOrder[16 + index] = tmp;
        }
        assertNull(CorosDailyRecordParser.parseSleep(outOfOrder));

        // Start and end markers without a single stage.
        assertNull(CorosDailyRecordParser.parseSleep(
            hex("37030000000020ce5318fa20ce5318fb")));
    }

    @Test(expected = IllegalArgumentException.class)
    public void fileWithoutMarkerIsRejected() {
        CorosDailyRecordParser.parse(new byte[]{1, 2, 3, 4});
    }
}
