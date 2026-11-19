/*  Copyright (C) 2026 Rafał Wiśniewski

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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A route ("course") for the watch: HF file 0x14 around an HTRK v0 body.
 * <p>
 * The body is a 512-byte header ("HTRK", the CRC-32/MPEG-2 and the length of the track, creation
 * time, length in millimetres, the point the route starts at and the point it ends at, the name,
 * the track id) and then a "TRK" section with a metadata table, an index and one 512-byte page of
 * int16 deltas per group of points. The bounding box sits at 144, as four corners of a zero byte
 * and a 24-bit coordinate each, the way the official app writes them.
 * <p>
 * TRK carries a summary section (type 2) as well: a 512-byte block whose first word is the length
 * in millimetres, the same number as in the body header. The official app also puts its packed
 * geometry there; only the length is understood here, the rest is copied from its smallest file.
 * A point is 24-bit fixed point over 360 degrees — for latitude and longitude alike — and each
 * page is repeated at the four zoom levels the watch advertises.
 * <p>
 * The layout follows CorosLink (MIT, electron/corosBleRouteProtocol.ts), recovered from the
 * COROS app, and the official app's own files for the header fields above. The NOMAD's route
 * library was confirmed on hardware on 2026-12-14 (100 slots, 13-byte entries).
 */
final class CorosRouteFile {
    static final int FILE_ID = 0x14;
    static final int PAGE_BYTES = 512;
    static final int MAX_POINTS = 40_000;
    static final int MAX_FILE_BYTES = 2_000_000;

    /** The zoom levels whose pages the watch keeps. */
    private static final int[] NAVIGATION_LEVELS = {0, 2, 4, 6};
    private static final int NAVIGATION_FLAGS = 0x55;
    private static final int BODY_HEADER_BYTES = 512;
    private static final int NAME_OFFSET = 45;
    static final int NAME_BYTES = 119;
    /** The bounding box: four corners of a zero byte and 24 bits each. */
    private static final int BOUNDS_OFFSET = 144;
    /** 24-bit fixed point over 360 degrees, for both axes. */
    private static final double POINT_SCALE = 16777216.0;
    private static final int MAX_DELTA = 32767;
    private static final int DELTA_END = -32768;

    private CorosRouteFile() {
    }

    static Result encode(final String name, final List<double[]> points) {
        return encode(name, points, System.currentTimeMillis() / 1000L);
    }

    /** @param points latitude and longitude pairs, in route order */
    static Result encode(final String name, final List<double[]> points, final long createdSeconds) {
        if (points == null || points.size() < 2 || points.size() > MAX_POINTS) {
            throw new IllegalArgumentException("A route needs between 2 and " + MAX_POINTS + " points");
        }

        // The pages hold deltas, so a point that repeats the one before it cannot be written.
        final int[] xs = new int[points.size()];
        final int[] ys = new int[points.size()];
        int count = 0;
        double distance = 0;
        double previousLat = 0;
        double previousLon = 0;
        for (final double[] point : points) {
            final double lat = point[0];
            final double lon = point[1];
            if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
                throw new IllegalArgumentException("The route contains an invalid point");
            }
            final int x = (int) ((lon == 180 ? -180 : lon) / 360 * POINT_SCALE);
            final int y = (int) (lat / 360 * POINT_SCALE);
            if (count > 0 && xs[count - 1] == x && ys[count - 1] == y) {
                continue;
            }
            if (count > 0) {
                distance += metresBetween(previousLat, previousLon, lat, lon);
            }
            xs[count] = x;
            ys[count] = y;
            count++;
            previousLat = lat;
            previousLon = lon;
        }
        if (count < 2) {
            throw new IllegalArgumentException("The route needs at least two distinct points");
        }
        final long distanceMillimetres = Math.round(distance * 1000);
        if (distance <= 0 || distanceMillimetres <= 0 || distanceMillimetres > 0xffffffffL) {
            throw new IllegalArgumentException("The route's length is invalid");
        }

        final List<Page> pages = new ArrayList<>();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int index = 0;
        while (index < count) {
            final Page page = buildPage(xs, ys, count, index);
            pages.add(page);
            index += page.pointCount;
            minX = Math.min(minX, page.minX);
            maxX = Math.max(maxX, page.maxX);
            minY = Math.min(minY, page.minY);
            maxY = Math.max(maxY, page.maxY);
        }

        final int perLevel = pages.size();
        final int navigationPages = perLevel * NAVIGATION_LEVELS.length;
        final int metadataOffset = 64;
        final int metadataBytes = navigationPages * 16;
        final int summaryOffset = metadataOffset + metadataBytes;
        final int indexOffset = summaryOffset + PAGE_BYTES;
        final int indexBytes = (int) Math.ceil((9 + navigationPages * 8) / 16.0) * 16;
        final int dataOffset = (int) Math.ceil((indexOffset + indexBytes) / (double) PAGE_BYTES) * PAGE_BYTES;
        if (16 + BODY_HEADER_BYTES + dataOffset + navigationPages * PAGE_BYTES > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("The route is too large to send");
        }

        final byte[] track = new byte[dataOffset + navigationPages * PAGE_BYTES];
        Arrays.fill(track, (byte) 0xff);
        track[0] = 'T';
        track[1] = 'R';
        track[2] = 'K';
        track[3] = 0;
        Arrays.fill(track, 4, 8, (byte) 0);
        writeUInt32(track, 8, 16);
        writeUInt16(track, 12, NAVIGATION_FLAGS);
        track[14] = 4;
        track[15] = 9;
        System.arraycopy(descriptor(1, metadataOffset, metadataBytes), 0, track, 16, 8);
        System.arraycopy(descriptor(2, summaryOffset, PAGE_BYTES), 0, track, 24, 8);
        System.arraycopy(descriptor(7, indexOffset, indexBytes), 0, track, 32, 8);
        // Where the pages start, as a descriptor of its own.
        track[40] = 0;
        writeUInt16(track, 41, 0xff);
        writeUInt16(track, 43, dataOffset / PAGE_BYTES);
        // The length the watch shows for the course, then the counts of the smallest official
        // file: zero, then the number of steps at both levels. The packed geometry that follows
        // it in the official file is not reproduced.
        Arrays.fill(track, summaryOffset, summaryOffset + PAGE_BYTES, (byte) 0);
        writeUInt32(track, summaryOffset, distanceMillimetres);
        writeUInt16(track, summaryOffset + 10, count - 1);
        writeUInt16(track, summaryOffset + 12, count - 1);
        track[summaryOffset + 15] = (byte) 0xe0;
        track[summaryOffset + 16] = 0x01;
        track[summaryOffset + 32] = (byte) 0xff;
        track[indexOffset] = 1;
        for (int level = 0; level < NAVIGATION_LEVELS.length; level++) {
            writeUInt16(track, indexOffset + 1 + level * 2, perLevel * (level + 1));
        }
        for (int page = 0; page < navigationPages; page++) {
            final int level = NAVIGATION_LEVELS[page / perLevel];
            final Page source = pages.get(page % perLevel);
            final int at = metadataOffset + page * 16;
            track[at] = (byte) (0x10 + level);
            track[at + 1] = (byte) (source.anchorX & 0xff);
            track[at + 2] = (byte) ((source.anchorX >> 8) & 0xff);
            track[at + 3] = (byte) ((source.anchorX >> 16) & 0xff);
            track[at + 4] = 0;
            track[at + 5] = (byte) (source.anchorY & 0xff);
            track[at + 6] = (byte) ((source.anchorY >> 8) & 0xff);
            track[at + 7] = (byte) ((source.anchorY >> 16) & 0xff);
            writeUInt16(track, at + 8, source.anchorX - source.minX);
            writeUInt16(track, at + 10, source.maxX - source.anchorX);
            writeUInt16(track, at + 12, source.anchorY - source.minY);
            writeUInt16(track, at + 14, source.maxY - source.anchorY);
            writeUInt32(track, indexOffset + 9 + page * 8, source.anchorX);
            writeUInt32(track, indexOffset + 13 + page * 8, source.anchorY);
            System.arraycopy(source.bytes, 0, track, dataOffset + page * PAGE_BYTES, PAGE_BYTES);
        }

        final String watchName = watchName(name);
        final long trackId = trackId(watchName, xs, ys, count);
        final byte[] body = new byte[BODY_HEADER_BYTES + track.length];
        body[0] = 'H';
        body[1] = 'T';
        body[2] = 'R';
        body[3] = 'K';
        writeUInt32(body, 5, BODY_HEADER_BYTES);
        writeUInt32(body, 9, CorosProtocol.crc32Mpeg2(track));
        writeUInt32(body, 13, track.length);
        writeUInt32(body, 17, createdSeconds);
        writeUInt32(body, 21, distanceMillimetres);
        // Where the route starts and where it ends.
        writeUInt32(body, 29, xs[0]);
        writeUInt32(body, 33, ys[0]);
        writeUInt32(body, 37, xs[count - 1]);
        writeUInt32(body, 41, ys[count - 1]);
        writeCorner(body, BOUNDS_OFFSET, minX);
        writeCorner(body, BOUNDS_OFFSET + 4, minY);
        writeCorner(body, BOUNDS_OFFSET + 8, maxX);
        writeCorner(body, BOUNDS_OFFSET + 12, maxY);
        final byte[] nameBytes = watchName.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(nameBytes, 0, body, NAME_OFFSET, nameBytes.length);
        writeUInt64(body, 165, trackId);
        writeUInt32(body, 193, NAVIGATION_FLAGS);
        body[198] = 0;
        body[199] = 0;
        body[200] = 2;
        System.arraycopy(track, 0, body, BODY_HEADER_BYTES, track.length);

        final byte[] file = new byte[16 + body.length];
        file[0] = 'H';
        file[1] = 'F';
        file[3] = (byte) FILE_ID;
        writeUInt32(file, 8, body.length);
        writeUInt16(file, 12, CorosProtocol.crc16CcitFalse(body));
        writeUInt16(file, 14, CorosProtocol.crc16CcitFalse(Arrays.copyOfRange(file, 0, 14)));
        System.arraycopy(body, 0, file, 16, body.length);
        return new Result(file, trackId, count, watchName);
    }

    /**
     * One 512-byte delta page starting at {@code from}: its anchor (the first point), the points
     * it covers and their bounding box. The page ends with a DELTA_END pair.
     */
    private static Page buildPage(final int[] xs, final int[] ys, final int count, final int from) {
        final int anchorX = xs[from];
        final int anchorY = ys[from];
        final byte[] page = new byte[PAGE_BYTES];
        Arrays.fill(page, (byte) 0xff);
        int offset = 0;
        int pageMinX = anchorX;
        int pageMaxX = anchorX;
        int pageMinY = anchorY;
        int pageMaxY = anchorY;
        int pointCount = 1;
        int index = from + 1;
        while (index < count && offset <= PAGE_BYTES - 8) {
            final int dx = xs[index] - xs[index - 1];
            final int dy = ys[index] - ys[index - 1];
            if (dx <= DELTA_END || dx > MAX_DELTA || dy <= DELTA_END || dy > MAX_DELTA
                || Math.abs(xs[index] - anchorX) > MAX_DELTA
                || Math.abs(ys[index] - anchorY) > MAX_DELTA) {
                break;
            }
            writeInt16(page, offset, dx);
            writeInt16(page, offset + 2, dy);
            offset += 4;
            pageMinX = Math.min(pageMinX, xs[index]);
            pageMaxX = Math.max(pageMaxX, xs[index]);
            pageMinY = Math.min(pageMinY, ys[index]);
            pageMaxY = Math.max(pageMaxY, ys[index]);
            index++;
            pointCount++;
        }
        writeInt16(page, offset, DELTA_END);
        writeInt16(page, offset + 2, DELTA_END);
        return new Page(anchorX, anchorY, pointCount, pageMinX, pageMaxX, pageMinY, pageMaxY, page);
    }

    private record Page(int anchorX, int anchorY, int pointCount,
                        int minX, int maxX, int minY, int maxY, byte[] bytes) {
    }

    /** The name the watch shows: no control characters, at most 119 UTF-8 bytes, never empty. */
    static String watchName(final String name) {
        String text = name == null ? "" : name.replaceAll("[\\u0000-\\u001f\\u007f]", " ").trim();
        if (text.isEmpty()) {
            text = "Gadgetbridge route";
        }
        while (text.getBytes(StandardCharsets.UTF_8).length > NAME_BYTES) {
            text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        }
        return text;
    }

    /**
     * A stable id for the route: the same geometry under the same name keeps its id, so sending it
     * again replaces the watch's copy instead of filling another slot. Zero is never used.
     */
    private static long trackId(final String name, final int[] xs, final int[] ys, final int count) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update("Gadgetbridge route v1\0".getBytes(StandardCharsets.UTF_8));
            digest.update(name.getBytes(StandardCharsets.UTF_8));
            final ByteBuffer point = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < count; i++) {
                point.clear();
                point.putInt(xs[i]);
                point.putInt(ys[i]);
                digest.update(point.array(), 0, 8);
            }
            final long id = ByteBuffer.wrap(digest.digest()).order(ByteOrder.LITTLE_ENDIAN).getLong();
            return id != 0 ? id : 1;
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** One TRK section descriptor: type, length in 16-byte units minus one, offset in 16-byte units. */
    private static byte[] descriptor(final int type, final int offsetBytes, final int lengthBytes) {
        final byte[] value = new byte[8];
        value[0] = (byte) type;
        writeUInt16(value, 1, lengthBytes / 16 - 1);
        writeUInt16(value, 3, offsetBytes / 16);
        return value;
    }

    private static double metresBetween(final double fromLat, final double fromLon,
                                        final double toLat, final double toLon) {
        final double radius = 6371000;
        final double deltaLat = Math.toRadians(toLat - fromLat);
        final double deltaLon = Math.toRadians(toLon - fromLon);
        final double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
            + Math.cos(Math.toRadians(fromLat)) * Math.cos(Math.toRadians(toLat))
            * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);
        return 2 * radius * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static void writeInt16(final byte[] target, final int offset, final int value) {
        target[offset] = (byte) (value & 0xff);
        target[offset + 1] = (byte) ((value >> 8) & 0xff);
    }

    private static void writeUInt16(final byte[] target, final int offset, final int value) {
        writeInt16(target, offset, value);
    }

    private static void writeUInt32(final byte[] target, final int offset, final long value) {
        target[offset] = (byte) (value & 0xff);
        target[offset + 1] = (byte) ((value >> 8) & 0xff);
        target[offset + 2] = (byte) ((value >> 16) & 0xff);
        target[offset + 3] = (byte) ((value >> 24) & 0xff);
    }

    /** One corner of the bounding box: a zero byte and a 24-bit fixed-point coordinate. */
    private static void writeCorner(final byte[] target, final int offset, final int value) {
        target[offset] = 0;
        target[offset + 1] = (byte) (value & 0xff);
        target[offset + 2] = (byte) ((value >> 8) & 0xff);
        target[offset + 3] = (byte) ((value >> 16) & 0xff);
    }

    private static void writeUInt64(final byte[] target, final int offset, final long value) {
        for (int i = 0; i < 8; i++) {
            target[offset + i] = (byte) ((value >>> (i * 8)) & 0xff);
        }
    }

    /** The encoded file and what the watch will store under it. */
    static final class Result {
        final byte[] file;
        final long trackId;
        final int pointCount;
        final String watchName;

        Result(final byte[] file, final long trackId, final int pointCount, final String watchName) {
            this.file = file;
            this.trackId = trackId;
            this.pointCount = pointCount;
            this.watchName = watchName;
        }
    }
}
