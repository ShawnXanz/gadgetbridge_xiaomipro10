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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummary;
import nodomain.freeyourgadget.gadgetbridge.entities.CorosActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.CorosActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityPoint;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrack;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrackProvider;
import nodomain.freeyourgadget.gadgetbridge.model.GPSCoordinate;
import nodomain.freeyourgadget.gadgetbridge.model.GpxActivityTrackProvider;

/**
 * Serves the activity's track to the workout details, the map and every export path: the GPX
 * written at import is the base (position, heart rate, altitude, speed, cadence, power), and
 * this provider adds what the GPX cannot hold:
 * <ul>
 * <li>re-segmentation at the watch's lap boundaries (the lap details the import stored in the
 * summary's raw data), so the FIT export's lap messages and the details screen's Laps tab show
 * the watch's laps;
 * <li>a pause marker on every point that follows a pause longer than the segment gap, which the
 * FIT exporter turns into a timer stop event;
 * <li>running dynamics (ground contact time, vertical oscillation, vertical ratio, step length)
 * attached to the nearest points; validated against the official export of the same run,
 * sample for sample;
 * <li>for activities without GPS (a strength training, for example), a track built from the
 * activity samples in the database.
 * </ul>
 */
public class CorosActivityTrackProvider implements ActivityTrackProvider {
    private static final Logger LOG = LoggerFactory.getLogger(CorosActivityTrackProvider.class);

    /** A gap in the point stream longer than this is a pause. */
    private static final long MAX_POINT_GAP_SEC = 60;
    /** Marker the FIT exporter turns into a timer stop event. */
    private static final String PAUSE_MARKER = "pause";
    /** Header of the lap details the import stored in the summary's raw data. */
    private static final String LAP_DETAILS_HEADER = "corosLapDetails v1";
    /** Header of the running-dynamics block in the summary's raw data. */
    private static final String DYNAMICS_HEADER = "corosDynamics v1";
    /** A dynamics sample may be attached to a point no older/newer than this. */
    private static final long MAX_DYNAMICS_AGE_SEC = 10;

    private final GBDevice gbDevice;

    public CorosActivityTrackProvider(final GBDevice gbDevice) {
        this.gbDevice = gbDevice;
    }

    @Nullable
    @Override
    public ActivityTrack getActivityTrack(@NonNull final BaseActivitySummary summary) {
        ActivityTrack track = new GpxActivityTrackProvider().getActivityTrack(summary);
        if (track == null) {
            track = trackFromSamples(summary);
        }
        if (track == null) {
            return null;
        }
        final List<LapDetails> laps = lapsOf(summary);
        if (!laps.isEmpty()) {
            segmentAtLaps(track, laps);
            LOG.debug("COROS track: {} segments after re-segmenting at {} watch laps",
                track.getSegments().size(), laps.size());
        }
        markPauses(track);
        final List<DynamicsSegment> dynamics = dynamicsOf(summary);
        if (!dynamics.isEmpty()) {
            applyDynamics(track, dynamics);
        }
        return track;
    }

    /** The lap details the import stored in the summary's raw data, if any. */
    private static List<LapDetails> lapsOf(final BaseActivitySummary summary) {
        final String raw = rawText(summary);
        return raw == null ? new ArrayList<>() : lapsFromString(raw);
    }

    /** The running dynamics the import stored in the summary's raw data, if any. */
    private static List<DynamicsSegment> dynamicsOf(final BaseActivitySummary summary) {
        final String raw = rawText(summary);
        return raw == null ? new ArrayList<>() : dynamicsFromString(raw);
    }

    @Nullable
    private static String rawText(final BaseActivitySummary summary) {
        final byte[] raw = summary.getRawSummaryData();
        return raw == null || raw.length == 0 ? null : new String(raw, StandardCharsets.UTF_8);
    }

    /**
     * Re-segments the track at the watch's lap boundaries. Every lap segment is tagged ACTIVE
     * and carries the lap's distance as parsed from the watch (SegmentInfo.distanceMeters). The
     * final lap is the catch-all: points past its end stay in it.
     */
    static void segmentAtLaps(final ActivityTrack track, final List<LapDetails> laps) {
        final List<ActivityPoint> points = new ArrayList<>();
        for (final List<ActivityPoint> segment : track.getSegments()) {
            points.addAll(segment);
        }
        if (points.size() < 2 || laps.isEmpty()) {
            return;
        }
        points.sort(Comparator.comparing(ActivityPoint::getTime));

        final List<List<ActivityPoint>> newSegments = new ArrayList<>();
        final List<ActivityTrack.SegmentInfo> infos = new ArrayList<>();
        List<ActivityPoint> current = new ArrayList<>();
        int boundary = 0;
        for (final ActivityPoint point : points) {
            final long ts = point.getTime().getTime() / 1000L;
            // Never cut past the final lap's boundary.
            while (boundary < laps.size() - 1 && ts >= laps.get(boundary).endTs()) {
                if (!current.isEmpty()) {
                    newSegments.add(current);
                    infos.add(lapSegmentInfo(laps.get(boundary)));
                }
                current = new ArrayList<>();
                boundary++;
            }
            current.add(point);
        }
        if (!current.isEmpty()) {
            newSegments.add(current);
            infos.add(lapSegmentInfo(laps.get(boundary)));
        }
        if (newSegments.size() > 1) {
            track.replaceSegments(newSegments, infos);
        }
    }

    /** A watch lap's segment: an active phase with the distance rounded to whole meters. */
    private static ActivityTrack.SegmentInfo lapSegmentInfo(final LapDetails lap) {
        return new ActivityTrack.SegmentInfo(
            ActivityTrack.SegmentIntensity.ACTIVE,
            lap.distanceM() > 0 ? (int) Math.round(lap.distanceM()) : null,
            null);
    }

    /**
     * Marks every point that follows a pause longer than the gap threshold with the pause
     * marker; the FIT exporter emits a timer stop event there, so importers that honour pauses
     * (Strava, Garmin Connect) see them — whether or not it coincides with a lap boundary.
     */
    static void markPauses(final ActivityTrack track) {
        ActivityPoint previous = null;
        for (final List<ActivityPoint> segment : track.getSegments()) {
            for (final ActivityPoint point : segment) {
                if (previous != null && previous.getTime() != null && point.getTime() != null
                    && point.getDescription() == null
                    && (point.getTime().getTime() - previous.getTime().getTime()) / 1000L
                    > MAX_POINT_GAP_SEC) {
                    point.setDescription(PAUSE_MARKER);
                }
                previous = point;
            }
        }
    }

    /**
     * Attaches the running dynamics to every point with a sample nearby: ground contact time
     * (ms), vertical oscillation (mm), vertical ratio (% — the watch stores tenths of a percent)
     * and step length (mm — the watch stores centimeters). Zeros are real samples of the pause
     * edges, so they are attached the same way.
     */
    static void applyDynamics(final ActivityTrack track, final List<DynamicsSegment> dynamics) {
        final TreeMap<Long, Integer> stanceTimes = new TreeMap<>();
        final TreeMap<Long, Integer> oscillations = new TreeMap<>();
        final TreeMap<Long, Integer> ratios = new TreeMap<>();
        final TreeMap<Long, Integer> stepLengths = new TreeMap<>();
        for (final DynamicsSegment segment : dynamics) {
            final TreeMap<Long, Integer> target;
            if (segment.channel() == CorosSeriesDecoder.CHANNEL_STEP_LENGTH) {
                target = stepLengths;
            } else {
                target = switch (segment.group()) {
                    case 1 -> stanceTimes;
                    case 3 -> oscillations;
                    case 4 -> ratios;
                    default -> null;
                };
            }
            if (target == null) {
                continue;
            }
            for (int i = 0; i < segment.values().length; i++) {
                target.put(segment.startTs() + (long) i * Math.max(segment.intervalSec(), 1),
                    segment.values()[i]);
            }
        }
        for (final List<ActivityPoint> segment : track.getSegments()) {
            for (final ActivityPoint point : segment) {
                if (point.getTime() == null) {
                    continue;
                }
                final long ts = point.getTime().getTime() / 1000L;
                final Integer stanceTime = valueAt(stanceTimes, ts);
                if (stanceTime != null) {
                    point.setStanceTime(stanceTime);
                }
                final Integer oscillation = valueAt(oscillations, ts);
                if (oscillation != null) {
                    point.setVerticalOscillation(oscillation);
                }
                final Integer ratio = valueAt(ratios, ts);
                if (ratio != null) {
                    point.setVerticalRatio(ratio / 10f);
                }
                final Integer stepLengthCm = valueAt(stepLengths, ts);
                if (stepLengthCm != null) {
                    point.setStepLength(stepLengthCm * 10);
                }
            }
        }
    }

    /** The value at ts, or null when no sample lies within the tolerance. */
    private static Integer valueAt(final TreeMap<Long, Integer> values, final long ts) {
        final Long floor = values.floorKey(ts);
        final Long ceiling = values.ceilingKey(ts);
        final Long nearest =
            floor != null && (ceiling == null || ts - floor <= ceiling - ts) ? floor : ceiling;
        if (nearest == null || Math.abs(nearest - ts) > MAX_DYNAMICS_AGE_SEC) {
            return null;
        }
        return values.get(nearest);
    }

    /**
     * A track from the activity samples in the database, for activities the GPX does not cover
     * (no GPS). One point per sampled second, a new active segment at every pause, altitude set
     * directly on the point (no fake location is fabricated).
     */
    @Nullable
    private ActivityTrack trackFromSamples(final BaseActivitySummary summary) {
        final int startSec = (int) (summary.getStartTime().getTime() / 1000L);
        final int endSec = (int) (summary.getEndTime().getTime() / 1000L);
        final List<CorosActivitySample> samples;
        try (DBHandler db = GBApplication.acquireDbReadOnly()) {
            final DaoSession session = db.getDaoSession();
            final Device device = DBHelper.getDevice(gbDevice, session);
            samples = session.getCorosActivitySampleDao().queryBuilder()
                .where(CorosActivitySampleDao.Properties.DeviceId.eq(device.getId()),
                    CorosActivitySampleDao.Properties.Timestamp.between(startSec, endSec))
                .orderAsc(CorosActivitySampleDao.Properties.Timestamp)
                .build().list();
        } catch (final Exception e) {
            LOG.error("COROS track: failed to read samples for {}", summary.getId(), e);
            return null;
        }
        if (samples.isEmpty()) {
            return null;
        }
        final ActivityTrack track = new ActivityTrack();
        track.setBaseTime(summary.getStartTime());
        track.setName(summary.getName());
        final ActivityKind kind = ActivityKind.fromCode(summary.getActivityKind());
        final boolean perLegSteps = ActivityKind.getCycleUnit(kind) == ActivityKind.CycleUnit.STEPS;
        int previousTs = Integer.MIN_VALUE;
        for (final CorosActivitySample sample : samples) {
            final int ts = sample.getTimestamp();
            if (previousTs != Integer.MIN_VALUE && ts - previousTs > MAX_POINT_GAP_SEC) {
                track.startNewSegment(new ActivityTrack.SegmentInfo(
                    ActivityTrack.SegmentIntensity.ACTIVE));
            }
            previousTs = ts;
            final ActivityPoint point = new ActivityPoint(new java.util.Date(ts * 1000L));
            if (sample.getHeartRate() > 0) {
                point.setHeartRate(sample.getHeartRate());
            }
            if (sample.getSpeedX360() > 0) {
                point.setSpeed(sample.getSpeedX360() / 360f);
            }
            if (sample.getCadenceRpm() > 0) {
                point.setCadence(perLegSteps ? sample.getCadenceRpm() * 2 : sample.getCadenceRpm());
            }
            if (sample.getPowerW() > 0) {
                point.setPower(sample.getPowerW());
            }
            if (sample.getAltitudeM() > GPSCoordinate.UNKNOWN_ALTITUDE) {
                point.setAltitude(sample.getAltitudeM());
            }
            track.addTrackPoint(point);
        }
        return track;
    }

    /** One watch lap, as the import stored it. */
    record LapDetails(long endTs, double timerSec, double distanceM, int calories, int avgHr,
                      int maxHr, int minHr, int ascentM, int descentM, int stepCadence,
                      int temperature) {
    }

    /** One running-dynamics series, as the import stored it. */
    record DynamicsSegment(int channel, int group, long startTs, int intervalSec, int[] values) {
    }

    /**
     * The laps as a compact text block stored in the summary's raw data, one line per lap:
     * endTs;timerSec;distanceM;calories;avgHr;maxHr;minHr;ascentM;descentM;stepCadence;temperature
     */
    static String lapsToString(final List<CorosSportRecordParser.Lap> laps) {
        final StringBuilder out = new StringBuilder(LAP_DETAILS_HEADER);
        for (final CorosSportRecordParser.Lap lap : laps) {
            out.append('\n')
                .append(lap.endTs).append(';')
                .append(lap.timerSec).append(';')
                .append(lap.distanceM).append(';')
                .append(lap.calories).append(';')
                .append(lap.avgHr).append(';')
                .append(lap.maxHr).append(';')
                .append(lap.minHr).append(';')
                .append(lap.ascentM).append(';')
                .append(lap.descentM).append(';')
                .append(lap.stepCadence).append(';')
                .append(lap.temperature);
        }
        return out.toString();
    }

    /** The stored laps, or an empty list when the raw data is not lap details. */
    static List<LapDetails> lapsFromString(final String raw) {
        final List<LapDetails> laps = new ArrayList<>();
        if (raw == null || !raw.startsWith(LAP_DETAILS_HEADER)) {
            return laps;
        }
        for (final String line : raw.split("\n")) {
            final String[] parts = line.split(";");
            if (parts.length != 11) {
                continue;
            }
            try {
                laps.add(new LapDetails(
                    Long.parseLong(parts[0]),
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Integer.parseInt(parts[3]),
                    Integer.parseInt(parts[4]),
                    Integer.parseInt(parts[5]),
                    Integer.parseInt(parts[6]),
                    Integer.parseInt(parts[7]),
                    Integer.parseInt(parts[8]),
                    Integer.parseInt(parts[9]),
                    Integer.parseInt(parts[10])));
            } catch (final NumberFormatException e) {
                // a corrupted line is simply dropped
            }
        }
        return laps;
    }

    /**
     * The running dynamics as a compact text block appended to the summary's raw data after the
     * laps, one line per series: channel;group;startTs;intervalSec;value,value,value...
     * Returns null when the series hold no dynamics (nothing is stored).
     */
    @Nullable
    static String dynamicsToString(final List<CorosSeriesDecoder.Segment> series) {
        final StringBuilder out = new StringBuilder();
        for (final CorosSeriesDecoder.Segment segment : series) {
            if (!isRunningDynamics(segment)) {
                continue;
            }
            if (out.length() == 0) {
                out.append(DYNAMICS_HEADER);
            }
            out.append('\n')
                .append(segment.channel()).append(';')
                .append(segment.group()).append(';')
                .append(segment.startTs()).append(';')
                .append(segment.intervalSec()).append(';');
            for (int i = 0; i < segment.values().length; i++) {
                if (i > 0) {
                    out.append(',');
                }
                out.append(segment.values()[i]);
            }
        }
        return out.length() == 0 ? null : out.toString();
    }

    /** Whether the segment carries running dynamics worth storing. */
    private static boolean isRunningDynamics(final CorosSeriesDecoder.Segment segment) {
        if (segment.channel() == CorosSeriesDecoder.CHANNEL_STEP_LENGTH) {
            return segment.group() == 0;
        }
        return segment.channel() == CorosSeriesDecoder.CHANNEL_DYNAMICS
            && (segment.group() == 1 || segment.group() == 3 || segment.group() == 4);
    }

    /** The stored running dynamics, or an empty list when there are none. */
    static List<DynamicsSegment> dynamicsFromString(final String raw) {
        final List<DynamicsSegment> segments = new ArrayList<>();
        if (raw == null) {
            return segments;
        }
        boolean inBlock = false;
        for (final String line : raw.split("\n")) {
            if (line.startsWith(DYNAMICS_HEADER)) {
                inBlock = true;
                continue;
            }
            if (!inBlock) {
                continue;
            }
            final String[] parts = line.split(";");
            if (parts.length != 5) {
                continue;
            }
            final String[] tokens = parts[4].split(",");
            final int[] values = new int[tokens.length];
            try {
                for (int i = 0; i < tokens.length; i++) {
                    values[i] = Integer.parseInt(tokens[i].trim());
                }
                segments.add(new DynamicsSegment(
                    Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]),
                    Long.parseLong(parts[2]),
                    Integer.parseInt(parts[3]),
                    values));
            } catch (final NumberFormatException e) {
                // a corrupted line is simply dropped
            }
        }
        return segments;
    }
}
