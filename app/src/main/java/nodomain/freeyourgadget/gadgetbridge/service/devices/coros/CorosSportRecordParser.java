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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Decoder for the watch's sport-record file (SyncData file 14), validated against a NOMAD
 * V 3.2208 dump and ported from CorosLink's corosSportRecord.ts (MIT).
 * <p>
 * File layout: 4 KB pages, each starting with a block marker (kind 0x1f, body begins a5 5a)
 * whose body byte 4 is the length unit for the page. Records follow back to back: a header
 * byte with bit 0 clear is one byte (kind = bits 1-3, length = bits 4-7); with bit 0 set it is
 * u16 LE (kind = bits 1-3 | bits 8-9 << 3, length = bits 4-7 | bits 10-15 << 4). Lengths are
 * multiplied by the page unit, except kinds 0x1e and 0x1f. Kind 4 holds "sport info" records
 * dispatched on their first byte (0 start, 1 pause/stop, 2 resume, 4 lap, 5 session summary,
 * 6 lap extension, 14 workout plan part, 15 science summary). Kind 8 holds compressed sample
 * series, one channel per record, decoded by CorosSeriesDecoder.
 * <p>
 * Only what has been validated is decoded. Unknown kinds, unknown sport-info subtypes and swims
 * are collected and counted, never guessed. A file without a block marker is rejected so the
 * raw payload stays usable for a later decoder.
 */
public final class CorosSportRecordParser {
    public static final int PAGE_BYTES = 4096;
    /** Longest activity accepted, start to stop; longer ones are rejected (damaged time stamps). */
    private static final long MAX_SESSION_SECONDS = 7L * 86_400;
    /** Most records read from one file, as a guard against forged files. */
    private static final int MAX_RECORDS = 1_000_000;

    static final int KIND_SPORT_INFO = 4;
    static final int KIND_SERIES = 8;
    static final int KIND_PADDING = 0x1e;
    static final int KIND_MARKER = 0x1f;

    static final int INFO_START = 0;
    static final int INFO_PAUSE = 1;
    static final int INFO_RESUME = 2;
    static final int INFO_LAP = 4;
    static final int INFO_SUMMARY = 5;
    static final int INFO_LAP_EXTENSION = 6;
    static final int INFO_WORKOUT = 0x0e;
    static final int INFO_SCIENCE = 0x0f;
    private static final int SCIENCE_TRAINING = 2;

    /** Swims: their lap records are lengths/rests, not decoded yet. */
    private static final int DEVICE_OPEN_WATER = 2;
    private static final int DEVICE_POOL_SWIM = 3;
    /** Strength training: its summary record uses a shifted layout, validated against FIT exports. */
    private static final int DEVICE_STRENGTH = 16;

    /** One record after a block marker: page offset, kind and body. */
    public record Record(int offset, int kind, byte[] body) {
    }

    /** A lap (sport info 4). Times are Unix seconds; offsets follow the subtype byte. */
    public static final class Lap {
        public final int index;
        public final long endTs;
        public final double timerSec;
        public final double distanceM;
        public final int calories;
        public final int avgHr;
        public final int maxHr;
        public final int minHr;
        public final int ascentM;
        public final int descentM;
        public final int stepCadence;
        public final int temperature;

        Lap(final byte[] info) {
            this.index = u16(info, 4);
            this.endTs = unixTs(u32(info, 0));
            this.timerSec = u32(info, 6) / 100.0;
            this.distanceM = u32(info, 10) / 100.0;
            this.calories = (int) (u32(info, 18) / 1000);
            this.avgHr = info[26] & 0xff;
            this.maxHr = info[27] & 0xff;
            this.minHr = info[28] & 0xff;
            this.ascentM = u16(info, 31);
            this.descentM = u16(info, 33);
            this.stepCadence = info[35] & 0xff;
            this.temperature = info[29]; // signed
        }
    }

    /** The watch's own training analysis (science summary part 2); loads are COROS training-load points. */
    public static final class Training {
        public final int trainingLoad;
        public final int aerobicLoad;
        public final int anaerobicLoad;
        public final int lowLoad;
        public final int midLoad;
        public final int highLoad;
        /** Training effect x 10, one decimal, 0-5.9. */
        public final int aerobicEffect;
        public final int anaerobicEffect;
        /** 1 Easy, 2 Base, 3 Tempo, 4 Threshold, 5 VO2 Max, 6 Anaerobic; 0 when not given. */
        public final int focus;
        /** Seconds from the activity's end until fully recovered. */
        public final long recoverySec;
        public final int sevenDayLoad;
        /** The watch's Base Fitness screen value at the workout (its chronic load). */
        public final int baseFitness;
        /** The watch's Load Impact screen value at the workout (its acute load). */
        public final int loadImpact;
        /** Load Impact x 100 / Base Fitness, the fatigue percentage. */
        public final int fatigue;
        /** ml/kg/min once the watch has one; null otherwise. */
        public final Integer vo2max;

        Training(final byte[] info) {
            // Offsets count from the part byte (0x02), as CorosLink's readTraining.
            this.aerobicLoad = u16(info, 1);
            this.anaerobicLoad = u16(info, 3);
            this.lowLoad = u16(info, 5);
            this.midLoad = u16(info, 7);
            this.highLoad = u16(info, 9);
            this.trainingLoad = this.lowLoad + this.midLoad + this.highLoad;
            this.focus = info[0xb] & 0xff;
            this.aerobicEffect = info[0xc] & 0xff;
            this.anaerobicEffect = info[0xd] & 0xff;
            this.recoverySec = u32(info, 0x13);
            this.sevenDayLoad = u16(info, 0x17);
            // 0 until the watch has a Base Fitness.
            this.baseFitness = u16(info, 0x19);
            this.loadImpact = u16(info, 0x1b);
            int fatigue = u16(info, 0x2d);
            this.fatigue = fatigue > 32767 ? fatigue - 65536 : fatigue;
            this.vo2max = info[0x27] != 0 ? (info[0x27] & 0xff) : null;
        }
    }

    /** A decoded activity. Fields the file does not carry are null. */
    public static final class Session {
        /** Stable per activity: start time and device sport type. */
        public final String watchActivityId;
        public final int deviceSportType;
        public final long startTs;
        public final long endTs;
        public final long elapsedSec;
        public final double timerSec;
        public final double distanceM;
        public final int calories;
        public final Integer avgHr;
        public final Integer maxHr;
        public final Integer minHr;
        public final Integer avgPower;
        public final Integer ascentM;
        public final Integer descentM;
        public final Integer avgTemperature;
        public final List<Lap> laps = new ArrayList<>();
        public Training training;
        public final List<CorosSeriesDecoder.Segment> series = new ArrayList<>();
        /** Series records seen (kind 8), including ones a failed checksum kept out of {@link #series}. */
        public int seriesRecords;
        /** Workout plan parts seen (sport info 14, protobuf, not decoded yet). */
        public int workoutRecords;
        /** Swim lap records seen (lengths, intervals, rests; not decoded yet). */
        public int swimRecords;
        /** Lap extension records seen (sport info 6; not decoded yet). */
        public int lapExtensions;
        /** Active windows [fromTs, toTs] in Unix seconds, inclusive: start to pause, and each
         *  resume (+1 s, the watch reports whole seconds) to the next pause. */
        public final List<long[]> activeWindows = new ArrayList<>();
        /** GPS altitude offset of a run summary (s16 @30); null for the strength layout. */
        public Integer altitudeOffsetM;

        Session(final String watchActivityId, final int deviceSportType,
                final long startTs, final long endTs, final long elapsedSec,
                final double timerSec, final double distanceM, final int calories,
                final Integer avgHr, final Integer maxHr, final Integer minHr,
                final Integer avgPower, final Integer ascentM, final Integer descentM,
                final Integer avgTemperature) {
            this.watchActivityId = watchActivityId;
            this.deviceSportType = deviceSportType;
            this.startTs = startTs;
            this.endTs = endTs;
            this.elapsedSec = elapsedSec;
            this.timerSec = timerSec;
            this.distanceM = distanceM;
            this.calories = calories;
            this.avgHr = avgHr;
            this.maxHr = maxHr;
            this.minHr = minHr;
            this.avgPower = avgPower;
            this.ascentM = ascentM;
            this.descentM = descentM;
            this.avgTemperature = avgTemperature;
        }
    }

    public static final class ParseResult {
        public final List<Session> sessions = new ArrayList<>();
        /** Activities still being recorded, or without a summary. */
        public int incomplete;
        /** Activities with implausible times (damaged or shifted time stamps). */
        public int rejected;
        /** Unknown kinds and sport-info subtypes, and other records kept but not decoded. */
        public int ignoredRecords;
        /** Marker pages walked. */
        public int pages;
    }

    public static ParseResult parse(final byte[] file) {
        final List<Record> records = walkCorosRecords(file);
        final ParseResult result = new ParseResult();
        final List<SessionDraft> drafts = new ArrayList<>();
        SessionDraft current = null;
        for (final Record record : records) {
            if (record.kind() == KIND_SPORT_INFO && record.body().length >= 5) {
                current = applySportInfo(record.body(), current, drafts, result);
            } else if (record.kind() == KIND_SERIES) {
                if (current != null) {
                    current.seriesRecords++;
                    final CorosSeriesDecoder.Segment segment = CorosSeriesDecoder.decode(record.body());
                    if (segment != null) {
                        current.series.add(segment);
                    }
                } else {
                    result.ignoredRecords++;
                }
            } else if (record.kind() != KIND_MARKER) {
                result.ignoredRecords++;
            }
        }
        result.pages = countMarkerPages(records);
        for (final SessionDraft draft : drafts) {
            final Pause stop = draft.stopOf();
            if (stop == null || draft.summary == null) {
                result.incomplete++;
                continue;
            }
            if (stop.ts < draft.startTs || stop.ts - draft.startTs > MAX_SESSION_SECONDS) {
                result.rejected++;
                continue;
            }
            final Session session = draft.build(stop);
            if (session == null) {
                result.rejected++;
            } else {
                result.sessions.add(session);
            }
        }
        return result;
    }

    /** Applies one "sport info" record to the current draft and returns the draft that stays current. */
    private static SessionDraft applySportInfo(final byte[] recordBody, final SessionDraft current,
                                               final List<SessionDraft> drafts, final ParseResult result) {
        final int type = recordBody[0] & 0xff;
        final byte[] info = slice(recordBody, 1, recordBody.length);
        switch (type) {
            case INFO_START:
                if (info.length >= 16) {
                    final long ts = unixTs(u32(info, 0));
                    // A repeated start record (a page read twice) continues the activity.
                    if (current == null || current.startTs != ts) {
                        final SessionDraft draft = new SessionDraft(ts, info[13] & 0xff);
                        drafts.add(draft);
                        return draft;
                    }
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_PAUSE:
                if (current != null && info.length >= 9) {
                    current.pauses.add(new Pause(unixTs(u32(info, 0)), Math.min(u32(info, 5), 999)));
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_RESUME:
                if (current != null && info.length >= 4) {
                    current.resumes.add(unixTs(u32(info, 0)));
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_LAP:
                if (current == null) {
                    result.ignoredRecords++;
                } else if (current.isSwim()) {
                    // Swim parts (lengths, intervals, rests) are decoded later.
                    current.swimRecords++;
                } else if (info.length >= 38) {
                    final Lap lap = new Lap(info);
                    if (current.lapIndexes.add(lap.index)) {
                        current.laps.add(lap);
                    }
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_LAP_EXTENSION:
                if (current != null) {
                    current.lapExtensions++;
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_WORKOUT:
                if (current != null && info.length > 1) {
                    current.workoutRecords++;
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_SCIENCE:
                if (current != null && info.length >= 0x2d && info[0] == SCIENCE_TRAINING) {
                    current.training = new Training(info);
                } else if (current != null) {
                    current.scienceOther++;
                } else {
                    result.ignoredRecords++;
                }
                return current;
            case INFO_SUMMARY:
                if (current != null && info.length >= 47) {
                    current.summary = info;
                } else {
                    result.ignoredRecords++;
                }
                return current;
            default:
                result.ignoredRecords++;
                return current;
        }
    }

    // ----- Record walk -----

    private record Header(int kind, int length, int headerBytes) {
    }

    private static Header headerAt(final byte[] file, final int position) {
        final int first = file[position] & 0xff;
        if ((first & 1) == 0) {
            return new Header((first & 0xf) >> 1, first >> 4, 1);
        }
        if (position + 2 > file.length) {
            return null;
        }
        final int header = (file[position] & 0xff) | ((file[position + 1] & 0xff) << 8);
        return new Header(((header & 0xf) >> 1) | ((header >> 5) & 0x18),
            ((header >> 4) & 0xf) | ((header >> 6) & 0xfff0), 2);
    }

    private static boolean isMarkerAt(final byte[] file, final int position) {
        if (position + 4 > file.length) {
            return false;
        }
        final Header header = headerAt(file, position);
        return header != null && header.headerBytes() == 2 && header.kind() == KIND_MARKER
            && header.length() >= 5 && header.length() < 15
            && file[position + 2] == (byte) 0xa5 && file[position + 3] == (byte) 0x5a;
    }

    /** Every record after a block marker; scanning resumes at the next page when a record does not fit. */
    static List<Record> walkCorosRecords(final byte[] file) {
        final List<Record> records = new ArrayList<>();
        int position = 0;
        int unit = 0;
        boolean markerSeen = false;
        while (position < file.length) {
            if (unit == 0) {
                if (isMarkerAt(file, position)) {
                    markerSeen = true;
                } else {
                    position += 1;
                    continue;
                }
            }
            final Header header = headerAt(file, position);
            if (header == null) {
                break;
            }
            final int length = header.kind() == KIND_MARKER || header.kind() == KIND_PADDING
                ? header.length() : header.length() * Math.max(unit, 0);
            final int start = position + header.headerBytes();
            if (length < 0 || start < 0 || start + length > file.length) {
                // A record that does not fit is damage; resume at the next page.
                unit = 0;
                position = (position / PAGE_BYTES + 1) * PAGE_BYTES;
                continue;
            }
            final byte[] body = slice(file, start, start + length);
            if (header.kind() == KIND_MARKER) {
                if (body.length < 5 || body[0] != (byte) 0xa5 || body[1] != (byte) 0x5a) {
                    unit = 0;
                    position += 1;
                    continue;
                }
                unit = body[4] & 0xff;
            }
            if (length > 0) {
                if (records.size() >= MAX_RECORDS) {
                    throw new IllegalArgumentException("The file holds more records than a watch writes.");
                }
                records.add(new Record(position, header.kind(), body));
            }
            position = start + length;
        }
        if (!markerSeen) {
            throw new IllegalArgumentException("Not a COROS sport-record file.");
        }
        return records;
    }

    private static int countMarkerPages(final List<Record> records) {
        int pages = 0;
        for (final Record record : records) {
            if (record.kind() == KIND_MARKER) {
                pages++;
            }
        }
        return pages;
    }

    // ----- Sessions -----

    private record Pause(long ts, long ms) {
    }

    private static final class SessionDraft {
        final long startTs;
        final int deviceSportType;
        final List<Pause> pauses = new ArrayList<>();
        final List<Long> resumes = new ArrayList<>();
        final List<Lap> laps = new ArrayList<>();
        final Set<Integer> lapIndexes = new HashSet<>();
        final List<CorosSeriesDecoder.Segment> series = new ArrayList<>();
        byte[] summary;
        Training training;
        int seriesRecords;
        int workoutRecords;
        int swimRecords;
        int lapExtensions;
        int scienceOther;

        SessionDraft(final long startTs, final int deviceSportType) {
            this.startTs = startTs;
            this.deviceSportType = deviceSportType;
        }

        boolean isSwim() {
            return deviceSportType == DEVICE_OPEN_WATER || deviceSportType == DEVICE_POOL_SWIM;
        }

        /** The stop record: the last pause, when no resume followed it. */
        Pause stopOf() {
            return pauses.size() > resumes.size() ? pauses.get(pauses.size() - 1) : null;
        }

        Session build(final Pause stop) {
            final byte[] summary = this.summary;
            if (summary == null) {
                return null;
            }
            if (deviceSportType == DEVICE_STRENGTH) {
                return buildStrength(stop);
            }
            if (summary.length < 47) {
                return null;
            }
            final Session session = new Session(
                "coros-" + startTs + "-" + deviceSportType,
                deviceSportType,
                startTs,
                stop.ts(),
                stop.ts() - startTs,
                u32(summary, 4) / 100.0,
                u32(summary, 0) / 100.0,
                (int) (u32(summary, 10) / 1000),
                positiveOrNull(summary[22] & 0xff),
                positiveOrNull(summary[23] & 0xff),
                positiveOrNull(summary[24] & 0xff),
                positiveOrNull(u16(summary, 45)),
                u16(summary, 26),
                u16(summary, 28),
                summary[25] != 0 ? (int) summary[25] : null);
            // The altitude channel is meters relative to this offset (s16 @30).
            session.altitudeOffsetM = (int) (short) u16(summary, 30);
            finishBuild(session);
            return session;
        }

        /**
         * A strength training's summary (sport info 5) writes the same values as a run's, but
         * shifted: variant 0x01 at 0, timer cs u32 @2, kcal x1000 u32 @8, avg/max/min heart
         * rate at 14/15/16, temperature i8 at 17. Validated against two NOMAD strength sessions
         * and their FIT exports; it carries no distance at all.
         */
        private Session buildStrength(final Pause stop) {
            final byte[] summary = this.summary;
            if (summary.length < 18) {
                return null;
            }
            final Session session = new Session(
                "coros-" + startTs + "-" + deviceSportType,
                deviceSportType,
                startTs,
                stop.ts(),
                stop.ts() - startTs,
                u32(summary, 2) / 100.0,
                0.0,
                (int) (u32(summary, 8) / 1000),
                positiveOrNull(summary[14] & 0xff),
                positiveOrNull(summary[15] & 0xff),
                positiveOrNull(summary[16] & 0xff),
                null,
                null,
                null,
                summary[17] != 0 ? (int) summary[17] : null);
            finishBuild(session);
            return session;
        }

        private void finishBuild(final Session session) {
            session.laps.addAll(laps);
            session.training = training;
            session.series.addAll(series);
            session.seriesRecords = seriesRecords;
            session.workoutRecords = workoutRecords;
            session.swimRecords = swimRecords;
            session.lapExtensions = lapExtensions;
            // The active windows bound the samples: start to pause, each resume (+1 s, the
            // watch reports whole seconds) to the next pause.
            long openAt = startTs;
            for (int index = 0; index < pauses.size(); index++) {
                final Pause pause = pauses.get(index);
                if (pause.ts() >= openAt) {
                    session.activeWindows.add(new long[]{openAt, pause.ts()});
                }
                final Long resume = index < resumes.size() ? resumes.get(index) : null;
                openAt = resume == null ? Long.MIN_VALUE : resume + 1;
            }
        }
    }

    private static long unixTs(final long deviceSeconds) {
        return deviceSeconds + CorosProtocol.MOBILE_EPOCH;
    }

    private static Integer positiveOrNull(final int value) {
        return value > 0 ? value : null;
    }

    private static int u16(final byte[] data, final int offset) {
        return (data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8);
    }

    private static long u32(final byte[] data, final int offset) {
        return (data[offset] & 0xffL)
            | ((data[offset + 1] & 0xffL) << 8)
            | ((data[offset + 2] & 0xffL) << 16)
            | ((data[offset + 3] & 0xffL) << 24);
    }

    private static byte[] slice(final byte[] data, final int from, final int to) {
        final byte[] out = new byte[Math.max(0, Math.min(to, data.length) - from)];
        System.arraycopy(data, from, out, 0, out.length);
        return out;
    }
}
