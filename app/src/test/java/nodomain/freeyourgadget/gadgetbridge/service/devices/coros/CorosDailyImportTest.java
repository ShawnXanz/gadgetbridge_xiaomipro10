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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.entities.CorosActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHrvValueSample;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;

public class CorosDailyImportTest {

    private static final String FIRST_DUMP =
        "ef03a55a0001010100000004020d1222" +
            "50509e531804" +
            "522ccb674e00" +
            "b428cb672ccb670034030000" +
            "870503509e531800000000000000000000000000000000000000" +
            "5061f9166bfc" +
            "b42ccb672ecb670090010000" +
            "50e39e531804";

    /** The reference night's kind 15 record (2026-12-07), as the watch wrote it. */
    private static final String SLEEP_NIGHT =
        "37030000000020ce5318fa20ce531801d4ce53180348d3531804acd8531801e8d85318037cdb5318" +
            "04e4dc531803c0e2531801fce25318038ce9531801c8e953180398ec5318044ced5318032cef5318" +
            "057cf9531803f4f9531805d4fb5318031803541805f804541803a809541805b01054180328115418" +
            "04e8145418012415541803f01b54180554215418044422541803d8245418054026541803782a5418" +
            "04842d54180360335418019c33541803d83354180530365418038838541801c438541803c03c5418" +
            "054044541803a845541801e4455418030048541805f048541803fc4b541801384c541803a04d5418" +
            "0524515418016051541803045354180140535418037c53541801b853541803305454180130545418" +
            "fb";

    /** The night of 2026-12-08, the real kind 15 record: awake 8, light 242, deep 81, REM 121 minutes. */
    private static final String TONIGHT =
        "ef03a55a0001010100000004020d1222" +
            "1f3d2f03000000007c345518fa7c345518013035551803d43655180478385518030c3b551804183e" +
            "551803903e551805f83f551803d44555180110465518038846551805a448551803e048551804844a" +
            "551803644c551805344f551803a853551805e85e551803245f55180450605518039863551804a466" +
            "551801e066551803dc6a551805d86e551803506f55180498725518037874551805f074551803187a" +
            "5518056c8055180498815518031c855518044886551803cc89551804808a551803048e551801408e" +
            "5518039890551801d49055180328975518044499551803409d5518017c9d5518036c9e5518016c9e" +
            "5518fb";

    /** A real nightly HRV record (kind 8, sub 1) of 2026-12-08: RMSSD 51 ms. */
    private static final String HRV_RECORD =
        "ef03a55a0001010100000004020d1222" +
            "410901c63a5518049c0100009057948b798c5ba4d20300702a0300ac170700801a0600000000";

    private static byte[] hex(final String hex) {
        final byte[] out = new byte[hex.length() / 2];
        for (int index = 0; index < out.length; index++) {
            out[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return out;
    }

    /** SleepSessionSegmenter.buildStages ported: the seconds the segmenter would measure per raw kind. */
    private static Map<Integer, Long> segmenterSecondsOf(final List<CorosActivitySample> samples) {
        final Map<Integer, Long> seconds = new HashMap<>();
        long stageStart = samples.get(0).getTimestamp();
        int currentRawKind = samples.get(1).getRawKind();
        for (int i = 2; i < samples.size(); i++) {
            final int rawKind = samples.get(i).getRawKind();
            if (rawKind != currentRawKind) {
                final long stageEnd = samples.get(i - 1).getTimestamp();
                seconds.merge(currentRawKind, stageEnd - stageStart, Long::sum);
                currentRawKind = rawKind;
                stageStart = stageEnd;
            }
        }
        final long sessionEnd = samples.get(samples.size() - 1).getTimestamp() + 60;
        seconds.merge(currentRawKind, sessionEnd - stageStart, Long::sum);
        return seconds;
    }

    /** The evening's two slots become ACTIVITY samples; the heart rate of the
     *  nearest minute is attached to them. */
    @Test
    public void activitySlotsBecomeSamples() {
        final CorosDailyRecordParser.DailyFile daily =
            CorosDailyRecordParser.parse(hex(FIRST_DUMP));
        final List<CorosActivitySample> samples = CorosSupport.dailySamplesOf(daily, 1, 1, 0);

        assertEquals(2, samples.size());
        final CorosActivitySample first = samples.get(0);
        assertEquals(1796667360, first.getTimestamp());
        assertEquals(ActivityKind.ACTIVITY.getCode(), first.getRawKind());
        assertEquals(0, first.getSteps());
        assertEquals(0, first.getRawIntensity());
        // The 18:20 heart rate (78 bpm) is the nearest minute reading.
        assertEquals(78, first.getHeartRate());
        assertEquals(daily.activitySlots.get(0).calories(), first.getActiveCalories());
    }

    /** The night's stages become per-minute samples of the sleep kinds; slots inside the night are skipped. */
    @Test
    public void sleepStagesBecomeSamplesAndNightSlotsAreSkipped() {
        final CorosDailyRecordParser.DailyFile daily = new CorosDailyRecordParser.DailyFile();
        final CorosDailyRecordParser.Sleep sleep = CorosDailyRecordParser.parseSleep(hex(SLEEP_NIGHT));
        daily.sleeps.add(sleep);
        // A slot inside the night with steps — must not appear.
        daily.activitySlots.add(new CorosDailyRecordParser.ActivitySlot(
            sleep.getStartTs() + 600, sleep.getStartTs() + 900, 0, 0, 30));
        // A slot after the night: 120 active seconds of 300, 12 steps.
        daily.activitySlots.add(new CorosDailyRecordParser.ActivitySlot(
            sleep.getEndTs() + 60, sleep.getEndTs() + 360, 120, 0, 12));

        final List<CorosActivitySample> samples = CorosSupport.dailySamplesOf(daily, 1, 1, 0);

        // One sample per minute of the 572-minute night, plus the one slot
        // after the night.
        assertEquals(573, samples.size());
        // The night begins with an awake minute, like the official app shows.
        final CorosActivitySample first = samples.get(0);
        assertEquals(1796679840, first.getTimestamp());
        assertEquals(ActivityKind.AWAKE_SLEEP.getCode(), first.getRawKind());
        // The steps of the night's slot are gone; the morning slot keeps its own.
        final CorosActivitySample last = samples.get(samples.size() - 1);
        assertEquals(ActivityKind.ACTIVITY.getCode(), last.getRawKind());
        assertEquals(12, last.getSteps());
        assertEquals(102, last.getRawIntensity());
        int stepsTotal = 0;
        for (final CorosActivitySample sample : samples) {
            stepsTotal += sample.getSteps();
        }
        assertEquals(12, stepsTotal);

        // The segmenter measures the reference night exactly: awake 14,
        // light 313, deep 65, REM 180 minutes, as the official app shows.
        final Map<Integer, Long> seconds = segmenterSecondsOf(
            samples.subList(0, samples.size() - 1));
        assertEquals(Long.valueOf(14L * 60), seconds.get(ActivityKind.AWAKE_SLEEP.getCode()));
        assertEquals(Long.valueOf(313L * 60), seconds.get(ActivityKind.LIGHT_SLEEP.getCode()));
        assertEquals(Long.valueOf(65L * 60), seconds.get(ActivityKind.DEEP_SLEEP.getCode()));
        assertEquals(Long.valueOf(180L * 60), seconds.get(ActivityKind.REM_SLEEP.getCode()));
    }

    /** Only records newer than the last imported second come back out. */
    @Test
    public void importedThroughSkipsOlderRecords() {
        final CorosDailyRecordParser.DailyFile daily =
            CorosDailyRecordParser.parse(hex(FIRST_DUMP));
        // Everything up to the end of the first slot is already in.
        final long importedThrough = daily.activitySlots.get(0).endTs();
        final List<CorosActivitySample> samples =
            CorosSupport.dailySamplesOf(daily, 1, 1, importedThrough);

        assertEquals(1, samples.size());
        assertEquals(daily.activitySlots.get(1).startTs(), samples.get(0).getTimestamp());
        assertTrue(CorosSupport.newestDailyTs(daily) > importedThrough);
    }

    /** The 2026-12-08 night from the watch's own record: the minutes the official app shows. */
    @Test
    public void tonightStagesMatchTheWatch() {
        final CorosDailyRecordParser.DailyFile daily = CorosDailyRecordParser.parse(hex(TONIGHT));
        assertEquals(1, daily.sleeps.size());
        final CorosDailyRecordParser.Sleep sleep = daily.sleeps.get(0);
        // 23:13:00 to 06:45:00 UTC.
        assertEquals(1796771580L, sleep.getStartTs());
        assertEquals(1796798700L, sleep.getEndTs());
        assertEquals(480, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.AWAKE));
        assertEquals(14520, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.LIGHT));
        assertEquals(4860, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.DEEP));
        assertEquals(7260, sleep.secondsOf(CorosDailyRecordParser.SleepStageKind.REM));

        // And the samples the import writes make the segmenter measure the
        // same minutes: one sample per minute of the 452-minute window.
        final List<CorosActivitySample> samples = CorosSupport.dailySamplesOf(daily, 1, 1, 0);
        assertEquals(452, samples.size());
        assertEquals(1796771580, samples.get(0).getTimestamp());
        assertEquals(1796798640, samples.get(samples.size() - 1).getTimestamp());
        final Map<Integer, Long> seconds = segmenterSecondsOf(samples);
        assertEquals(Long.valueOf(480L), seconds.get(ActivityKind.AWAKE_SLEEP.getCode()));
        assertEquals(Long.valueOf(14520L), seconds.get(ActivityKind.LIGHT_SLEEP.getCode()));
        assertEquals(Long.valueOf(4860L), seconds.get(ActivityKind.DEEP_SLEEP.getCode()));
        assertEquals(Long.valueOf(7260L), seconds.get(ActivityKind.REM_SLEEP.getCode()));
    }

    /** The HRV reading matches the watch, and becomes the generic HRV sample. */
    @Test
    public void hrvReadingMatchesTheWatch() {
        final CorosDailyRecordParser.DailyFile daily = CorosDailyRecordParser.parse(hex(HRV_RECORD));
        assertEquals(1, daily.hrvReadings.size());
        final CorosDailyRecordParser.Hrv hrv = daily.hrvReadings.get(0);
        assertEquals(1796773190L, hrv.ts());
        assertEquals(51, hrv.rmssdMs());
        assertEquals(62.231, hrv.heartRate(), 0.001);
        assertEquals(11.718, hrv.breathingRate(), 0.001);
        assertEquals(62.633, hrv.sdnnMs(), 0.001);

        final GenericHrvValueSample sample = CorosSupport.hrvSampleOf(hrv.ts(), hrv.rmssdMs());
        assertEquals(hrv.ts() * 1000L, sample.getTimestamp());
        assertEquals(51, sample.getValue());
    }
}
