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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.model.ActivityPoint;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrack;

public class CorosActivityTrackProviderTest {

    /** A lap record as the file stores it, with the first lap's official
     *  export values: end 09:14:42 UTC, timer 442.5 s, 1000 m, 85 kcal,
     *  hr 131/136/109, ascent 2 m, descent 11 m, cadence 74, temp 17 C. */
    private static CorosSportRecordParser.Lap lapOf(final long endTs, final int timerCs,
                                                    final int distCm, final int kcalX1000,
                                                    final int avgHr, final int maxHr, final int minHr,
                                                    final int ascent, final int descent,
                                                    final int cadence, final int temperature) {
        final byte[] info = new byte[36];
        putU32(info, 0, endTs - CorosProtocol.MOBILE_EPOCH);
        putU32(info, 6, timerCs);
        putU32(info, 10, distCm);
        putU32(info, 18, kcalX1000);
        info[26] = (byte) avgHr;
        info[27] = (byte) maxHr;
        info[28] = (byte) minHr;
        info[29] = (byte) temperature;
        putU16(info, 31, ascent);
        putU16(info, 33, descent);
        info[35] = (byte) cadence;
        return new CorosSportRecordParser.Lap(info);
    }

    private static void putU16(final byte[] out, final int off, final int value) {
        out[off] = (byte) (value & 0xff);
        out[off + 1] = (byte) ((value >> 8) & 0xff);
    }

    private static void putU32(final byte[] out, final int off, final long value) {
        out[off] = (byte) (value & 0xff);
        out[off + 1] = (byte) ((value >> 8) & 0xff);
        out[off + 2] = (byte) ((value >> 16) & 0xff);
        out[off + 3] = (byte) ((value >> 24) & 0xff);
    }

    private static ActivityPoint pointAt(final long ts) {
        return new ActivityPoint(new Date(ts * 1000L));
    }

    /**
     * The running-dynamics series of the 29.11 run's first series record
     * (start 09:07:21 UTC, one sample every 2 s), as the watch's file holds
     * them. Group 0 of the dynamics channel (a stream of ones) and the
     * heart-rate channel are thrown in: only the validated channels and
     * groups may be stored.
     */
    private static List<CorosSeriesDecoder.Segment> dynamicsSeriesOf(final long startTs) {
        final List<CorosSeriesDecoder.Segment> series = new ArrayList<>();
        series.add(new CorosSeriesDecoder.Segment(0x26, 0, startTs, 2,
            new int[]{1, 1, 1, 1, 1, 1, 1, 1, 1, 1}));
        series.add(new CorosSeriesDecoder.Segment(0x26, 1, startTs, 2,
            new int[]{0, 0, 0, 0, 0, 0, 329, 329, 329, 327}));
        series.add(new CorosSeriesDecoder.Segment(0x26, 3, startTs, 2,
            new int[]{0, 0, 0, 0, 0, 0, 87, 88, 88, 87}));
        series.add(new CorosSeriesDecoder.Segment(0x26, 4, startTs, 2,
            new int[]{0, 0, 0, 0, 0, 0, 105, 103, 103, 103}));
        series.add(new CorosSeriesDecoder.Segment(0x02, 0, startTs, 2,
            new int[]{140, 141, 142, 143, 144, 144, 145, 145, 144, 144}));
        series.add(new CorosSeriesDecoder.Segment(0x01, 0, startTs, 2,
            new int[]{0, 70, 78, 83, 85, 85, 87, 85, 84, 84}));
        return series;
    }

    @Test
    public void lapDetailsSurviveTheRoundTrip() {
        final List<CorosSportRecordParser.Lap> laps = new ArrayList<>();
        laps.add(lapOf(1795943682L, 44250, 100000, 85000, 131, 136, 109, 2, 11, 74, 17));
        final String encoded = CorosActivityTrackProvider.lapsToString(laps);

        final List<CorosActivityTrackProvider.LapDetails> decoded =
            CorosActivityTrackProvider.lapsFromString(encoded);
        assertEquals(1, decoded.size());
        final CorosActivityTrackProvider.LapDetails lap = decoded.get(0);
        assertEquals(1795943682L, lap.endTs());
        assertEquals(442.5, lap.timerSec(), 0.001);
        assertEquals(1000.0, lap.distanceM(), 0.001);
        assertEquals(85, lap.calories());
        assertEquals(131, lap.avgHr());
        assertEquals(136, lap.maxHr());
        assertEquals(109, lap.minHr());
        assertEquals(2, lap.ascentM());
        assertEquals(11, lap.descentM());
        assertEquals(74, lap.stepCadence());
        assertEquals(17, lap.temperature());
    }

    @Test
    public void lapDetailsFromGarbageStayEmpty() {
        assertTrue(CorosActivityTrackProvider.lapsFromString(null).isEmpty());
        assertTrue(CorosActivityTrackProvider.lapsFromString("").isEmpty());
        assertTrue(CorosActivityTrackProvider.lapsFromString("not lap details").isEmpty());
    }

    /** One lap per segment: the exporter turns segments into lap messages,
     *  and the details screen's Laps tab turns them into interval rows. */
    @Test
    public void trackIsReSegmentedAtTheWatchLaps() {
        final long start = 1795943239L;
        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(new Date(start * 1000L));
        // Five points; the watch lap ends between the third and the fourth.
        track.addTrackPoint(pointAt(start));
        track.addTrackPoint(pointAt(start + 10));
        track.addTrackPoint(pointAt(start + 20));
        track.addTrackPoint(pointAt(start + 30));
        track.addTrackPoint(pointAt(start + 40));

        final List<CorosActivityTrackProvider.LapDetails> laps = new ArrayList<>();
        laps.add(new CorosActivityTrackProvider.LapDetails(
            start + 25, 22.5, 500.0, 40, 130, 135, 109, 1, 5, 74, 17));
        laps.add(new CorosActivityTrackProvider.LapDetails(
            start + 60, 35.0, 500.0, 45, 132, 140, 111, 1, 6, 74, 16));

        CorosActivityTrackProvider.segmentAtLaps(track, laps);
        final List<List<ActivityPoint>> segments = track.getSegments();
        assertEquals(2, segments.size());
        assertEquals(3, segments.get(0).size());
        assertEquals(2, segments.get(1).size());
        assertEquals(start + 20, segments.get(0).get(2).getTime().getTime() / 1000L);
        assertEquals(start + 30, segments.get(1).get(0).getTime().getTime() / 1000L);

        // The intervals table needs at least one non-UNKNOWN intensity, and
        // shows the watch's own per-lap distance.
        final List<ActivityTrack.SegmentInfo> infos = track.getSegmentInfos();
        assertEquals(2, infos.size());
        assertEquals(ActivityTrack.SegmentIntensity.ACTIVE, infos.get(0).getIntensity());
        assertEquals(Integer.valueOf(500), infos.get(0).getDistanceMeters());
        assertEquals(ActivityTrack.SegmentIntensity.ACTIVE, infos.get(1).getIntensity());
        assertEquals(Integer.valueOf(500), infos.get(1).getDistanceMeters());
    }

    /** Points past the final lap's end stay in the final lap. */
    @Test
    public void pointsPastTheFinalLapStayInTheLastSegment() {
        final long start = 1795943239L;
        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(new Date(start * 1000L));
        track.addTrackPoint(pointAt(start));
        track.addTrackPoint(pointAt(start + 10));
        track.addTrackPoint(pointAt(start + 30));
        track.addTrackPoint(pointAt(start + 70)); // past the final lap's end

        final List<CorosActivityTrackProvider.LapDetails> laps = new ArrayList<>();
        laps.add(new CorosActivityTrackProvider.LapDetails(
            start + 20, 15.0, 300.0, 25, 130, 135, 109, 1, 5, 74, 17));
        laps.add(new CorosActivityTrackProvider.LapDetails(
            start + 60, 30.0, 300.0, 25, 131, 136, 110, 1, 6, 74, 16));

        CorosActivityTrackProvider.segmentAtLaps(track, laps);
        final List<List<ActivityPoint>> segments = track.getSegments();
        // Lap 1 ends at start+20: the cut lands between the second and third point.
        assertEquals(2, segments.size());
        assertEquals(2, segments.get(0).size());
        assertEquals(2, segments.get(1).size());
        // The point at start+70 is past the final lap's end (start+60) and
        // stays in the final lap's segment.
        assertEquals(start + 70, segments.get(1).get(1).getTime().getTime() / 1000L);
        assertEquals(ActivityTrack.SegmentIntensity.ACTIVE,
            track.getSegmentInfos().get(1).getIntensity());
    }

    /** The pause marker the FIT exporter turns into a stop event. */
    @Test
    public void pauseMarkerFollowsTheGapNotTheSegments() {
        final long start = 1795943239L;
        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(new Date(start * 1000L));
        final ActivityPoint beforePause = pointAt(start);
        final ActivityPoint afterPause = pointAt(start + 65);
        track.addTrackPoint(beforePause);
        track.addTrackPoint(afterPause);

        CorosActivityTrackProvider.markPauses(track);
        assertNull(beforePause.getDescription());
        assertEquals("pause", afterPause.getDescription());
    }

    /** Only the validated dynamics channels and groups are stored; the
     *  dynamics channel's group 0 and every other channel stay out. */
    @Test
    public void dynamicsSurviveTheRoundTrip() {
        final long startTs = 1795943241L;
        final String encoded = CorosActivityTrackProvider.dynamicsToString(dynamicsSeriesOf(startTs));
        assertTrue(encoded, encoded.startsWith("corosDynamics v1\n"));

        final List<CorosActivityTrackProvider.DynamicsSegment> decoded =
            CorosActivityTrackProvider.dynamicsFromString(encoded);
        assertEquals(4, decoded.size());

        final CorosActivityTrackProvider.DynamicsSegment gct = decoded.get(0);
        assertEquals(0x26, gct.channel());
        assertEquals(1, gct.group());
        assertEquals(startTs, gct.startTs());
        assertEquals(2, gct.intervalSec());
        assertEquals(10, gct.values().length);
        assertEquals(329, gct.values()[6]);

        final CorosActivityTrackProvider.DynamicsSegment oscillation = decoded.get(1);
        assertEquals(3, oscillation.group());
        assertEquals(87, oscillation.values()[6]);

        final CorosActivityTrackProvider.DynamicsSegment ratio = decoded.get(2);
        assertEquals(4, ratio.group());
        assertEquals(105, ratio.values()[6]);

        final CorosActivityTrackProvider.DynamicsSegment stepLength = decoded.get(3);
        assertEquals(0x01, stepLength.channel());
        assertEquals(0, stepLength.group());
        assertEquals(87, stepLength.values()[6]);
    }

    /** Nothing is stored when the series hold no dynamics at all. */
    @Test
    public void dynamicsAreNotStoredWhenAbsent() {
        final List<CorosSeriesDecoder.Segment> series = new ArrayList<>();
        series.add(new CorosSeriesDecoder.Segment(0x02, 0, 1795943241L, 2,
            new int[]{140, 141, 142}));
        assertNull(CorosActivityTrackProvider.dynamicsToString(series));
        assertTrue(CorosActivityTrackProvider.dynamicsFromString(null).isEmpty());
        assertTrue(CorosActivityTrackProvider.dynamicsFromString("").isEmpty());
        assertTrue(CorosActivityTrackProvider.dynamicsFromString("not dynamics").isEmpty());
        assertTrue(CorosActivityTrackProvider.dynamicsFromString("corosDynamics v1\ngarbage").isEmpty());
    }

    /**
     * The values the official export carries at the same instant
     * (09:07:53 UTC): stance time 329 ms, vertical oscillation 87 mm,
     * vertical ratio 10.5 %, step length 870 mm. The watch samples every
     * 2 s; the official app interpolates in between, while this provider
     * attaches the nearest sample.
     */
    @Test
    public void dynamicsMatchTheOfficialExport() {
        final long startTs = 1795943241L;
        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(new Date(startTs * 1000L));
        final ActivityPoint onSample = pointAt(startTs + 12);
        final ActivityPoint betweenSamples = pointAt(startTs + 13);
        final ActivityPoint farAway = pointAt(startTs + 200);
        track.addTrackPoint(onSample);
        track.addTrackPoint(betweenSamples);
        track.addTrackPoint(farAway);

        CorosActivityTrackProvider.applyDynamics(track,
            CorosActivityTrackProvider.dynamicsFromString(
                CorosActivityTrackProvider.dynamicsToString(dynamicsSeriesOf(startTs))));

        assertEquals(329f, onSample.getStanceTime(), 0.001f);
        assertEquals(87f, onSample.getVerticalOscillation(), 0.001f);
        assertEquals(10.5f, onSample.getVerticalRatio(), 0.001f);
        assertEquals(870, onSample.getStepLength());

        // The nearest sample, the same way for every point between two.
        assertEquals(329f, betweenSamples.getStanceTime(), 0.001f);
        assertEquals(870, betweenSamples.getStepLength());

        // No sample within the tolerance: the point keeps its defaults.
        assertTrue(Float.isNaN(farAway.getStanceTime()));
        assertTrue(Float.isNaN(farAway.getVerticalOscillation()));
        assertTrue(Float.isNaN(farAway.getVerticalRatio()));
        assertEquals(-1, farAway.getStepLength());
    }

    /** The zeros at the pause edges are real samples and are attached too. */
    @Test
    public void dynamicsZerosAreAttachedToo() {
        final long startTs = 1795943241L;
        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(new Date(startTs * 1000L));
        final ActivityPoint atTheStart = pointAt(startTs);
        track.addTrackPoint(atTheStart);

        CorosActivityTrackProvider.applyDynamics(track,
            CorosActivityTrackProvider.dynamicsFromString(
                CorosActivityTrackProvider.dynamicsToString(dynamicsSeriesOf(startTs))));

        assertEquals(0f, atTheStart.getStanceTime(), 0.001f);
        assertEquals(0f, atTheStart.getVerticalOscillation(), 0.001f);
        assertEquals(0f, atTheStart.getVerticalRatio(), 0.001f);
        assertEquals(0, atTheStart.getStepLength());
    }

    /** The laps block and the dynamics block share the summary's raw data:
     *  laps first, dynamics appended, and each parser reads its own block. */
    @Test
    public void lapsAndDynamicsShareTheRawData() {
        final long startTs = 1795943241L;
        final List<CorosSportRecordParser.Lap> laps = new ArrayList<>();
        laps.add(lapOf(1795943682L, 44250, 100000, 85000, 131, 136, 109, 2, 11, 74, 17));
        final String raw = CorosActivityTrackProvider.lapsToString(laps)
            + "\n" + CorosActivityTrackProvider.dynamicsToString(dynamicsSeriesOf(startTs));

        final List<CorosActivityTrackProvider.LapDetails> decodedLaps =
            CorosActivityTrackProvider.lapsFromString(raw);
        assertEquals(1, decodedLaps.size());
        assertEquals(1795943682L, decodedLaps.get(0).endTs());

        final List<CorosActivityTrackProvider.DynamicsSegment> decodedDynamics =
            CorosActivityTrackProvider.dynamicsFromString(raw);
        assertEquals(4, decodedDynamics.size());
        assertEquals(1, decodedDynamics.get(0).group());
        assertEquals(0x01, decodedDynamics.get(3).channel());
    }
}
