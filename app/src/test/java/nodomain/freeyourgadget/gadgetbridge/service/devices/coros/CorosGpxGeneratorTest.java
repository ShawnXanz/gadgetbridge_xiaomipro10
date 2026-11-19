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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.model.ActivityPoint;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrack;
import nodomain.freeyourgadget.gadgetbridge.model.GPSCoordinate;

public class CorosGpxGeneratorTest {

    private static byte[] hex(final String hex) {
        final byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    // Real GPS records of a run (2026-11-29), the same fixtures as in
    // CorosSeriesDecoderTest: 42 points matching the FIT export.
    private static final String LON_RECORD =
        "982801989348181e042adb29bdc3260252d1480020204068e88009aa02037b1292911992023b030bdbba6a5a9a92bab168780079f991e2d24a02";
    private static final String LAT_RECORD =
        "fe2801989348181e0c2a1dd84f1f3874525bdee15fdad3cc46800086090e8c8a0909868300808205090b8d0c8e96222eb63d3fb6a799931517";

    // The real record bytes of a run's tail (2026-12-08): a page marker, the
    // start, two position pairs to 19:23:15, two across the pause at 19:23:45,
    // the pause record, two position pairs of the walk afterwards, and the
    // summary the watch wrote for the run (7016.82 m, 2917.16 s of timer).
    private static final String PAUSE_WALK_RECORDS =
        "ef03a55a0005015d0a000004020d0380f904005cf354188004a0860100010500009e0209000100005cf354180000000000" +
            "e139452801f0fd54182602b41b3dd9c33aa9248c4202ca2bb8ec8a6b2eb5c2d26aabb0bc7aeaa8a5a0a22aabaa9e422aa9abc" +
            "43a4b2db4baaaaa28a18eea8a2caf9c126aa48c3a12492385d419469548d858420403071c6080072e9880810e400841040505" +
            "406085175ca0c108269230e287150eacd14f62e185b7594edf1473cb36096534524b535535d7629965365a6779c555d75e71" +
            "3dd55133934c11420f75d4924f3ed3cc92cd46572596585a391514cd33cf1cb34b2341702006259a68a103108650c3135fb6" +
            "61a79e7bfe21689f7df8a9a71e7498d925965d98f1669d7dfa71c82392640a4aa588fc19e7985a" +
            "f139df2801f0fd5418260ab49d512f1fd8d7649b8d56da6989c515d6503f9d555865a5b5f6da73db65375d71b99516da6bb" +
            "5e5565a639dbdd6db6db7e5765b6eb59db6db6fbd35b75d77f52578618629a6b8e1861f7ef8e1871bb65862850d2618618b3" +
            "9e698e38d1d3ef8df7dfbf597df7d0126d85f7ad93557dd7aff15586080ef95775d75dd45b75c6fb5d5f65b72cd4597dd75c" +
            "715b75c74d385b7de7f0d06985f7be385f7de7ce34db75c72b90537dc71c3ddb6da6aa74576585f7305b6d8628dd5955225" +
            "2658a3956bd4c1079f7df0d1479f7ae659a79c74d019c71b6fb089a699648e49c618608299c69c7bfa01" +
            "410d8a2801a4fe541826021f1b2debc31a648f38de58a30d38dc7062440dd71c3664b431cf1dfae67d7f7c687f8dcdb44c0b" +
            "7448c333" +
            "410dbc2801a4fe5418260a1fdd6a151f281f7f0c5a68a28a228a68217fec11879852061183091f7ab882905dbca9c71d6a5" +
            "c51c3c390" +
            "b90401c1fe5418003e0300000000c2fe54180000000000000000000000" +
            "b1058f2801c3fe54181e020d1b03e8c3c2e219b1a06858d81859b97102" +
            "b105662801c3fe54181a0c0d5db81a1f784c2b805830562802000c0a02" +
            "b90c05f2b40a00847304000800b8050c009b011c0148010032a0b08014bd00c400e5ff0000000099c900351d00005e00ec" +
            "00ae01000075010000480100";

    private static CorosSportRecordParser.Session runSession() {
        final CorosSportRecordParser.Session session = new CorosSportRecordParser.Session(
            "coros-1795943239-0", 0, 1795943239L, 1795945508L, 2269L, 2268.91, 4746.35, 414,
            null, null, null, null, null, null, null);
        session.series.add(CorosSeriesDecoder.decode(hex(LON_RECORD)));
        session.series.add(CorosSeriesDecoder.decode(hex(LAT_RECORD)));
        return session;
    }

    @Test
    public void testPositionsMatchFitExport() {
        final List<CorosGpxGenerator.Point> points = CorosGpxGenerator.positionsOf(runSession());
        assertEquals(42, points.size());
        final CorosGpxGenerator.Point last = points.get(points.size() - 1);
        // the run's FIT export ends at these coordinates
        assertEquals(1795943960L + 41, last.ts);
        assertEquals(545078172, last.latE7);
        assertEquals(185542438, last.lonE7);
    }

    /**
     * A run ended with a pause, the user walked, and only then pressed
     * "end workout": the watch keeps logging GPS while paused, so the
     * series hold the walk too. The activity itself ends at the pause, and
     * its track must not include the walk. The fixture is the real record
     * bytes of such a run's tail (2026-12-08): 180 GPS points to 19:23:15,
     * 31 points across the pause at 19:23:45, then 13 walking points to
     * 19:23:59.
     */
    @Test
    public void testTrackEndsAtTheFinalPause() {
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(hex(PAUSE_WALK_RECORDS));
        assertEquals(1, result.sessions.size());
        final CorosSportRecordParser.Session session = result.sessions.get(0);

        // 18:35:08 UTC, the run's start; 19:23:45 UTC, the final pause.
        final long startTs = 1796754908L;
        final long pauseTs = 1796757825L;

        // The session itself already ends at the pause, and its summary is
        // the watch's (7016.82 m, 2917.16 s of timer).
        assertEquals(startTs, session.startTs);
        assertEquals(pauseTs, session.endTs);
        assertEquals(1, session.activeWindows.size());
        assertArrayEquals(new long[]{startTs, pauseTs}, session.activeWindows.get(0));
        assertEquals(7016.82, session.distanceM, 0.01);
        assertEquals(2917.16, session.timerSec, 0.01);

        // The series hold 224 GPS points: 180 to 19:23:15, 31 across the
        // pause (one second past it) and 13 of the walk. Only the 210
        // seconds inside the active window belong to the activity.
        final List<CorosGpxGenerator.Point> points = CorosGpxGenerator.positionsOf(session);
        assertEquals(210, points.size());
        assertEquals(1796757616L, points.get(0).ts);
        assertEquals(pauseTs, points.get(points.size() - 1).ts);
        for (final CorosGpxGenerator.Point point : points) {
            assertTrue("A point outside the active window made it into the track: " + point.ts,
                point.ts >= startTs && point.ts <= pauseTs);
        }
    }

    @Test
    public void testTrackIsNullWithoutPositions() {
        final CorosSportRecordParser.Session session = new CorosSportRecordParser.Session(
            "coros-1795413846-16", 16, 1795413846L, 1795417392L, 3546L, 3546.55, 0, 385,
            108, 140, 85, null, null, null, 28);
        assertNull(CorosGpxGenerator.trackOf(session));
        assertTrue(CorosGpxGenerator.positionsOf(session).isEmpty());
    }

    /**
     * A synthetic session with one GPS point and every extra channel, as the
     * decoded run channels look: cadence in steps per minute on both legs,
     * speed in m/s x 360, altitude in meters without the offset, power in
     * watts. The track point must carry the converted values.
     */
    @Test
    public void testTrackPointCarriesHeartRateAltitudeSpeedCadencePower() {
        final long ts = 1795943239L;
        final CorosSportRecordParser.Session session = new CorosSportRecordParser.Session(
            "coros-1795943239-0", 0, ts, ts + 60, 60L, 60.0, 150, 10,
            null, null, null, null, null, null, null);
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_POSITION, 0, ts, 1, new int[]{185542438}));
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_POSITION, 1, ts, 1, new int[]{545078172}));
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_HEART_RATE, 0, ts, 1, new int[]{132}));
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_ALTITUDE, 0, ts, 1, new int[]{100}));
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_SPEED, 0, ts, 1, new int[]{797}));  // 2.2138 m/s
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_STEP_CADENCE, 0, ts, 1, new int[]{148}));  // both legs
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_POWER, 0, ts, 1, new int[]{205}));
        session.altitudeOffsetM = 21;

        final ActivityTrack track = CorosGpxGenerator.trackOf(session);
        final List<ActivityPoint> segment = track.getSegments().get(0);
        assertEquals(1, segment.size());
        final ActivityPoint point = segment.get(0);

        final GPSCoordinate location = point.getLocation();
        assertEquals(18.5542438, location.getLongitude(), 1e-7);
        assertEquals(54.5078172, location.getLatitude(), 1e-7);
        // channel altitude plus the summary offset
        assertEquals(121.0, location.getAltitude(), 0.001);
        assertTrue(location.hasAltitude());

        assertEquals(132, point.getHeartRate());
        assertEquals(797 / 360f, point.getSpeed(), 1e-6);
        assertEquals(148, point.getCadence());
        assertEquals(205f, point.getPower(), 0.001f);
    }

    /** Without the extra channels the point stays location-only, as before. */
    @Test
    public void testTrackPointWithoutExtraChannelsCarriesNothing() {
        final long ts = 1795943239L;
        final CorosSportRecordParser.Session session = new CorosSportRecordParser.Session(
            "coros-1795943239-0", 0, ts, ts + 60, 60L, 60.0, 150, 10,
            null, null, null, null, null, null, null);
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_POSITION, 0, ts, 1, new int[]{185542438}));
        session.series.add(new CorosSeriesDecoder.Segment(
            CorosSeriesDecoder.CHANNEL_POSITION, 1, ts, 1, new int[]{545078172}));

        final ActivityTrack track = CorosGpxGenerator.trackOf(session);
        final ActivityPoint point = track.getSegments().get(0).get(0);
        assertFalse(point.getLocation().hasAltitude());
        assertEquals(-1, point.getCadence());
        assertEquals(-1f, point.getSpeed(), 0.001f);
    }
}
