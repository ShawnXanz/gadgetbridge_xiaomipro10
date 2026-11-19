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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.TreeMap;

import nodomain.freeyourgadget.gadgetbridge.model.ActivityPoint;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrack;
import nodomain.freeyourgadget.gadgetbridge.model.GPSCoordinate;

/**
 * Builds the GPS track of an activity from its sample series, the way CorosLink's
 * corosSportRecord.ts does: the position channels carry longitude in group 0 and latitude in
 * group 1, one segment pair at a time; a position-with-time channel carries its own timestamps
 * in group 2. Validated against a NOMAD run's and a ride's FIT exports: every decoded point
 * matches the FIT track to the 7th decimal.
 * <p>
 * Every point carries the nearby samples of the heart rate, altitude (channel value plus the
 * summary's offset, in meters), speed (m/s, from the m/s x 360 channel), cadence and power
 * (watts) channels. The GPX exporter writes them as gpxtpx:hr, ele, gpxtpx:speed, gpxtpx:cad
 * and PowerInWatts extensions; the Fit exporter halves the cadence itself for step sports, so
 * the channel's both-legs value is kept as-is.
 * <p>
 * The watch keeps logging GPS, heart rate and distance while paused, and an activity ends at
 * its last pause. So only points inside the activity's active windows — start to pause, each
 * resume to the next pause — are kept, exactly the seconds the official app's exports cover.
 */
final class CorosGpxGenerator {
    /** Points further apart than this start a new track segment (a pause). */
    private static final int MAX_POINT_GAP_SEC = 60;
    /** A channel's sample may be attached to a point no older/newer than this. */
    private static final int MAX_CHANNEL_AGE_SEC = 10;
    /** The altitude channel samples sparsely; it may be a bit further away. */
    private static final int MAX_ALTITUDE_AGE_SEC = 20;

    /** One GPS point: Unix seconds and degrees x 1e7, as the watch stores them. */
    static final class Point {
        final long ts;
        final int latE7;
        final int lonE7;

        Point(final long ts, final int latE7, final int lonE7) {
            this.ts = ts;
            this.latE7 = latE7;
            this.lonE7 = lonE7;
        }
    }

    /**
     * The activity's GPS points, ordered by time, or an empty list when the activity has none
     * (a strength training, for example). Only points a receiver would accept are kept: both
     * coordinates in range, not 0/0, and inside the active windows.
     */
    static List<Point> positionsOf(final CorosSportRecordParser.Session session) {
        final List<Point> points = new ArrayList<>();
        for (final int channel : new int[]{
            CorosSeriesDecoder.CHANNEL_POSITION, CorosSeriesDecoder.CHANNEL_POSITION_WITH_TIME}) {
            final List<CorosSeriesDecoder.Segment> lons = new ArrayList<>();
            final List<CorosSeriesDecoder.Segment> lats = new ArrayList<>();
            final List<CorosSeriesDecoder.Segment> times = new ArrayList<>();
            for (final CorosSeriesDecoder.Segment segment : session.series) {
                if (segment.channel() != channel) {
                    continue;
                }
                if (segment.group() == 0) {
                    lons.add(segment);
                } else if (segment.group() == 1) {
                    lats.add(segment);
                } else if (segment.group() == 2) {
                    times.add(segment);
                }
            }
            // Longitude and latitude travel in pairs; a partner-less segment is damage.
            for (int index = 0; index < lons.size() && index < lats.size(); index++) {
                final CorosSeriesDecoder.Segment lon = lons.get(index);
                final CorosSeriesDecoder.Segment lat = lats.get(index);
                final CorosSeriesDecoder.Segment time =
                    channel == CorosSeriesDecoder.CHANNEL_POSITION_WITH_TIME && index < times.size()
                        ? times.get(index) : null;
                if (time != null && time.values().length != lon.values().length) {
                    continue;
                }
                final int count = Math.min(lon.values().length, lat.values().length);
                for (int i = 0; i < count; i++) {
                    final int latE7 = lat.values()[i];
                    final int lonE7 = lon.values()[i];
                    if (Math.abs(latE7) > 90_000_0000L || Math.abs(lonE7) > 180_000_0000L
                        || (latE7 == 0 && lonE7 == 0)) {
                        continue;
                    }
                    final long ts = time != null
                        ? (time.values()[i] & 0xFFFFFFFFL) + CorosProtocol.MOBILE_EPOCH
                        : lon.startTs() + (long) i * Math.max(lon.intervalSec(), 1);
                    // The watch logs GPS while paused too; points past the active windows
                    // (a walk after the final pause, for example) are not part of the activity.
                    if (!isActiveAt(session, ts)) {
                        continue;
                    }
                    points.add(new Point(ts, latE7, lonE7));
                }
            }
        }
        points.sort((a, b) -> Long.compare(a.ts, b.ts));
        return points;
    }

    /**
     * Whether the second is inside one of the activity's active windows (start to pause, each
     * resume (+1 s) to the next pause). A session without windows still ends at its stop.
     */
    private static boolean isActiveAt(final CorosSportRecordParser.Session session, final long ts) {
        if (session.activeWindows.isEmpty()) {
            return ts >= session.startTs && ts <= session.endTs;
        }
        for (final long[] window : session.activeWindows) {
            if (ts >= window[0] && ts <= window[1]) {
                return true;
            }
        }
        return false;
    }

    /** The channel's samples as second -> value; later segments win. */
    private static TreeMap<Long, Integer> seriesValuesOf(final CorosSportRecordParser.Session session,
                                                         final int channel) {
        final TreeMap<Long, Integer> values = new TreeMap<>();
        for (final CorosSeriesDecoder.Segment segment : session.series) {
            if (segment.channel() != channel || segment.group() != 0) {
                continue;
            }
            for (int i = 0; i < segment.values().length; i++) {
                values.put(segment.startTs() + (long) i * Math.max(segment.intervalSec(), 1), segment.values()[i]);
            }
        }
        return values;
    }

    /** The channel's value at {@code ts}, or null when none was recorded nearby. */
    private static Integer valueAt(final TreeMap<Long, Integer> values, final long ts, final long maxAgeSec) {
        final Long floor = values.floorKey(ts);
        final Long ceiling = values.ceilingKey(ts);
        final Long nearest =
            floor != null && (ceiling == null || ts - floor <= ceiling - ts) ? floor : ceiling;
        if (nearest == null || Math.abs(nearest - ts) > maxAgeSec) {
            return null;
        }
        return values.get(nearest);
    }

    /** The activity as a track, or null when it has no GPS points. */
    static ActivityTrack trackOf(final CorosSportRecordParser.Session session) {
        final List<Point> points = positionsOf(session);
        if (points.isEmpty()) {
            return null;
        }
        final TreeMap<Long, Integer> heartRates = seriesValuesOf(session, CorosSeriesDecoder.CHANNEL_HEART_RATE);
        final TreeMap<Long, Integer> altitudes = seriesValuesOf(session, CorosSeriesDecoder.CHANNEL_ALTITUDE);
        final TreeMap<Long, Integer> speeds = seriesValuesOf(session, CorosSeriesDecoder.CHANNEL_SPEED);
        final TreeMap<Long, Integer> cadences = seriesValuesOf(session, CorosSeriesDecoder.CHANNEL_STEP_CADENCE);
        final TreeMap<Long, Integer> powers = seriesValuesOf(session, CorosSeriesDecoder.CHANNEL_POWER);
        final int altitudeOffset = session.altitudeOffsetM != null ? session.altitudeOffsetM : 0;

        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(new Date(session.startTs * 1000L));
        track.setName("COROS " + session.watchActivityId);
        long previousTs = Long.MIN_VALUE;
        for (final Point point : points) {
            if (previousTs != Long.MIN_VALUE && point.ts - previousTs > MAX_POINT_GAP_SEC) {
                track.startNewSegment();
            }
            previousTs = point.ts;
            final ActivityPoint activityPoint = new ActivityPoint(new Date(point.ts * 1000L));
            final Integer altitude = valueAt(altitudes, point.ts, MAX_ALTITUDE_AGE_SEC);
            activityPoint.setLocation(new GPSCoordinate(
                point.lonE7 / 1e7, point.latE7 / 1e7,
                altitude == null ? GPSCoordinate.UNKNOWN_ALTITUDE : altitude + altitudeOffset));
            final Integer heartRate = valueAt(heartRates, point.ts, MAX_CHANNEL_AGE_SEC);
            if (heartRate != null && heartRate > 0) {
                activityPoint.setHeartRate(heartRate);
            }
            final Integer speed = valueAt(speeds, point.ts, MAX_CHANNEL_AGE_SEC);
            if (speed != null) {
                activityPoint.setSpeed(speed / 360f);
            }
            final Integer cadence = valueAt(cadences, point.ts, MAX_CHANNEL_AGE_SEC);
            if (cadence != null && cadence > 0) {
                activityPoint.setCadence(cadence);
            }
            final Integer power = valueAt(powers, point.ts, MAX_CHANNEL_AGE_SEC);
            if (power != null && power > 0) {
                activityPoint.setPower(power);
            }
            track.addTrackPoint(activityPoint);
        }
        return track;
    }
}
