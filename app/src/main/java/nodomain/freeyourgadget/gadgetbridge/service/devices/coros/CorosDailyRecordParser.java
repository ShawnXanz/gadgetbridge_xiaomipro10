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

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Decoder for the watch's daily-history file (SyncData file 5), as the NOMAD (W942, firmware
 * V 3.2208.0) writes it. The file uses the same pages, record headers and block marker as the
 * sport-record file, so the walker is shared with {@link CorosSportRecordParser#walkCorosRecords}.
 * <p>
 * Records (times are seconds since 2014-01-01 UTC unless noted):
 * <ul>
 * <li>kind 0: u32 time, i8 utc offset in 15-minute units (records at other instants, e.g. a
 * connect/disconnect event with the sign flipped, are stored as-is).
 * <li>kind 1: u24 minute, u8 heart rate, u8 flags (the NOMAD was observed with flags 0, so the
 * raw byte is exposed).
 * <li>kind 2: u24 start minute, u24 end minute, u8 active seconds, u32 packed: bits 0-19
 * calories x 4 (1/1000 kcal each), bits 20-31 steps.
 * <li>kind 8, first byte 1 (36 bytes): u32 time, i8 zone, then an LSB-first bit field: RMSSD
 * ms at bit 3 (29 bits), heart rate x 1000 at 55 (17), breathing rate x 1000 at 73 (17), SDNN
 * ms x 1000 at 90 (32). One reading every ~10 minutes through the night, validated against the
 * official app (the app's single "average HRV" number is computed on its side and not
 * reproduced).
 * <li>kind 8, first byte 3 (Health Check): u32 time, i8 zone, u8 heart rate, u8 HRV, u8 resting
 * heart rate (the app's user-info value, not measured).
 * <li>kind 15: a whole night of sleep in one record: 6 header bytes, then [u32 time][u8 status]
 * pairs — a 0xfa start marker, the stages (1 awake, 3 light, 4 deep, 5 REM), a 0xfb end marker.
 * </ul>
 * <p>
 * Only what has been validated is decoded. The PACE 4 writes sleep as single kind 4 events and
 * spot heart rates as kind 10; the NOMAD dump holds neither, so they stay unread (counted).
 * Telemetry (kind 11), workout-recovery curves (kind 13) and every unknown kind are counted too.
 */
public final class CorosDailyRecordParser {
    static final int KIND_ZONE = 0;
    static final int KIND_HEART_RATE = 1;
    static final int KIND_ACTIVITY = 2;
    static final int KIND_MEASUREMENT = 8;
    static final int KIND_SLEEP = 15;
    static final int MEASUREMENT_HRV = 1;
    static final int MEASUREMENT_HEALTH_CHECK = 3;
    static final int SLEEP_START = 0xfa;
    static final int SLEEP_END = 0xfb;
    /** Longest sleep accepted; a damaged end time cannot stretch a night into years. */
    private static final long MAX_SLEEP_SECONDS = 48L * 3600;
    /** Longest activity slot accepted; the watch writes 5-minute slots. */
    private static final long MAX_SLOT_SECONDS = 6L * 3600;

    /** The time zone in effect from {@link #ts} on, in minutes (as the watch wrote it). */
    public record Zone(long ts, int utcOffsetMinutes) {
    }

    /** One heart-rate reading at the start of a minute. */
    public record HeartRate(long ts, int bpm, int flags) {
    }

    /** The watch's own activity slot: steps, calories (1/1000 kcal) and active seconds. */
    public record ActivitySlot(long startTs, long endTs, int activeSeconds, int calories, int steps) {
    }

    public enum SleepStageKind {
        AWAKE, LIGHT, DEEP, REM;

        /** The watch's status byte, or null when it is not a stage. */
        @Nullable
        static SleepStageKind of(final int raw) {
            return switch (raw) {
                case 1 -> AWAKE;
                case 3 -> LIGHT;
                case 4 -> DEEP;
                case 5 -> REM;
                default -> null;
            };
        }
    }

    /** One sleep stage from its start instant to the next stage (or the session's end). */
    public record SleepStage(long ts, SleepStageKind kind) {
    }

    /** One night of sleep, as the watch recorded it. */
    public static final class Sleep {
        private final long startTs;
        private final long endTs;
        private final List<SleepStage> stages;

        Sleep(final long startTs, final long endTs, final List<SleepStage> stages) {
            this.startTs = startTs;
            this.endTs = endTs;
            this.stages = stages;
        }

        public long getStartTs() {
            return startTs;
        }

        public long getEndTs() {
            return endTs;
        }

        public List<SleepStage> getStages() {
            return stages;
        }

        /** Seconds spent in the stage (each stage runs to the next one). */
        public long secondsOf(final SleepStageKind kind) {
            long seconds = 0;
            for (int index = 0; index < stages.size(); index++) {
                final SleepStage stage = stages.get(index);
                if (stage.kind() != kind) {
                    continue;
                }
                final long end = index + 1 < stages.size() ? stages.get(index + 1).ts() : endTs;
                seconds += end - stage.ts();
            }
            return seconds;
        }
    }

    /** One HRV reading. */
    public record Hrv(long ts, int rmssdMs, double heartRate, double breathingRate, double sdnnMs) {
    }

    /** One Health Check taken on the watch. */
    public record HealthCheck(long ts, int heartRate, int hrvMs, int restingHeartRate) {
    }

    /** Everything the file holds; unread records are counted, never guessed. */
    public static final class DailyFile {
        public final List<Zone> zones = new ArrayList<>();
        public final List<HeartRate> heartRates = new ArrayList<>();
        public final List<ActivitySlot> activitySlots = new ArrayList<>();
        public final List<Sleep> sleeps = new ArrayList<>();
        public final List<Hrv> hrvReadings = new ArrayList<>();
        public final List<HealthCheck> healthChecks = new ArrayList<>();
        /** Records the parser does not decode: telemetry, recovery curves, unknown kinds. */
        public int ignoredRecords;
    }

    /**
     * Decodes a daily-history file.
     *
     * @throws IllegalArgumentException when the file holds no block marker
     * (it is not a daily-history file; the payload stays usable).
     */
    public static DailyFile parse(final byte[] file) {
        final DailyFile out = new DailyFile();
        for (final CorosSportRecordParser.Record record : CorosSportRecordParser.walkCorosRecords(file)) {
            final byte[] body = record.body();
            switch (record.kind()) {
                case CorosSportRecordParser.KIND_MARKER:
                case CorosSportRecordParser.KIND_PADDING:
                    break;
                case KIND_ZONE:
                    if (body.length >= 5) {
                        out.zones.add(new Zone(unix(u32(body, 0)), (byte) body[4] * 15));
                    } else {
                        out.ignoredRecords++;
                    }
                    break;
                case KIND_HEART_RATE:
                    if (body.length >= 5) {
                        final int bpm = body[3] & 0xff;
                        if (bpm > 0 && bpm <= 250) {
                            out.heartRates.add(new HeartRate(unix(u24(body, 0) * 60L), bpm, body[4] & 0xff));
                        }
                    } else {
                        out.ignoredRecords++;
                    }
                    break;
                case KIND_ACTIVITY:
                    if (body.length >= 11) {
                        final long start = unix(u24(body, 0) * 60L);
                        final long end = unix(u24(body, 3) * 60L);
                        final long packed = u32(body, 7);
                        if (end >= start && end - start <= MAX_SLOT_SECONDS) {
                            out.activitySlots.add(new ActivitySlot(start, end, body[6] & 0xff,
                                (int) (packed & 0xfffff) / 4, (int) (packed >>> 20)));
                        }
                    } else {
                        out.ignoredRecords++;
                    }
                    break;
                case KIND_MEASUREMENT:
                    if (body.length >= 14 && body[0] == MEASUREMENT_HRV && body.length == 36) {
                        final byte[] field = new byte[body.length - 6];
                        System.arraycopy(body, 6, field, 0, field.length);
                        out.hrvReadings.add(new Hrv(unix(u32(body, 1)),
                            (int) bits(field, 3, 29),
                            bits(field, 55, 17) / 1000.0,
                            bits(field, 73, 17) / 1000.0,
                            bits(field, 90, 32) / 1000.0));
                    } else if (body.length >= 13 && body[0] == MEASUREMENT_HEALTH_CHECK) {
                        out.healthChecks.add(new HealthCheck(unix(u32(body, 1)),
                            body[6] & 0xff, body[7] & 0xff, body[8] & 0xff));
                    } else {
                        out.ignoredRecords++;
                    }
                    break;
                case KIND_SLEEP:
                    final Sleep sleep = parseSleep(body);
                    if (sleep != null) {
                        out.sleeps.add(sleep);
                    } else {
                        out.ignoredRecords++;
                    }
                    break;
                default:
                    out.ignoredRecords++;
                    break;
            }
        }
        return out;
    }

    /**
     * One kind 15 sleep record: 6 header bytes, then [u32 time][u8 status] pairs — a 0xfa start
     * marker, at least one stage, a 0xfb end marker. Returns null when the record is not a
     * well-formed night.
     */
    @Nullable
    static Sleep parseSleep(final byte[] body) {
        if (body == null || body.length < 21 || (body.length - 6) % 5 != 0) {
            return null;
        }
        final int pairs = (body.length - 6) / 5;
        final long startDevice = u32(body, 6);
        final long endDevice = u32(body, 6 + (pairs - 1) * 5);
        if ((body[10] & 0xff) != SLEEP_START
            || (body[6 + (pairs - 1) * 5 + 4] & 0xff) != SLEEP_END
            || endDevice <= startDevice || endDevice - startDevice > MAX_SLEEP_SECONDS) {
            return null;
        }
        final long startTs = unix(startDevice);
        final long endTs = unix(endDevice);
        final List<SleepStage> stages = new ArrayList<>();
        long previousTs = startTs;
        for (int pair = 1; pair < pairs - 1; pair++) {
            final long ts = unix(u32(body, 6 + pair * 5));
            final SleepStageKind kind = SleepStageKind.of(body[6 + pair * 5 + 4] & 0xff);
            // The stages run in time order inside the session's window.
            if (kind == null || ts < previousTs || ts > endTs) {
                return null;
            }
            previousTs = ts;
            stages.add(new SleepStage(ts, kind));
        }
        if (stages.isEmpty()) {
            return null;
        }
        return new Sleep(startTs, endTs, stages);
    }

    private static long unix(final long deviceSeconds) {
        return deviceSeconds + CorosProtocol.MOBILE_EPOCH;
    }

    private static long u24(final byte[] body, final int offset) {
        return (body[offset] & 0xff) | ((body[offset + 1] & 0xff) << 8) | ((body[offset + 2] & 0xff) << 16);
    }

    private static long u32(final byte[] body, final int offset) {
        return (body[offset] & 0xffL) | ((body[offset + 1] & 0xffL) << 8)
            | ((body[offset + 2] & 0xffL) << 16) | ((body[offset + 3] & 0xffL) << 24);
    }

    /** Reads {@code width} bits (at most 64) at {@code shift} of an LSB-first bit field. */
    private static long bits(final byte[] field, final int shift, final int width) {
        long value = 0;
        for (int index = 0; index < width; index++) {
            final int bit = shift + index;
            if (((field[bit >> 3] >> (bit & 7)) & 1) != 0) {
                value |= 1L << index;
            }
        }
        return value;
    }
}
