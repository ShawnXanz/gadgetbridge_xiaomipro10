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

import java.util.Arrays;

/**
 * Decoder for compressed sample series (sport-record file, kind 8 records).
 * Port of CorosLink's corosSportRecord.ts (MIT), validated against a NOMAD V 3.2208 dump:
 * the heart-rate series of a strength training and the GPS tracks of a run and a ride match
 * their FIT exports sample for sample.
 * <p>
 * A record's body is [sum][channel][interval seconds][startTs u32 LE][packed]: the bytes after
 * the first must add up to the first byte, and the packed blob holds a u16 flags header, a u8
 * count, then an LSB-first bitstream of delta-coded samples. Flags: bits 0-1 sample size
 * (1 &lt;&lt; n bytes), bits 2-7 width - 1, bit 8 variable width / base offset, bits 9-10 mode
 * (0 constant step, 1 deltas, 2 deltas with offset, 3 absolute; absolute with width 64 and the
 * size bits set means raw fixed-width values).
 */
final class CorosSeriesDecoder {
    // Channel types (record body byte 1). The group (packed header >> 11) splits a channel into
    // parallel streams: position 0 = lon, 1 = lat.
    static final int CHANNEL_STEP_CADENCE = 0x00;         // steps per minute
    static final int CHANNEL_STEP_LENGTH = 0x01;         // cm
    static final int CHANNEL_HEART_RATE = 0x02;          // bpm
    static final int CHANNEL_ALTITUDE = 0x05;
    static final int CHANNEL_SPEED = 0x06;               // m/s x 360
    static final int CHANNEL_DISTANCE = 0x07;           // m
    static final int CHANNEL_POWER = 0x08;               // watts
    static final int CHANNEL_TEMPERATURE = 0x09;        // °C, signed, every 10 s
    static final int CHANNEL_EFFORT_SPEED = 0x11;       // m/s x 360, grade-adjusted
    static final int CHANNEL_DYNAMICS = 0x26;            // group 1 ground contact ms, 3 oscillation mm, 4 ratio % x 10
    static final int CHANNEL_POSITION = 0x28;           // degrees x 1e7, signed 32-bit
    static final int CHANNEL_POSITION_WITH_TIME = 0x2c; // group 2 holds its own timestamps

    /** One decoded series: a channel sampled every {@code intervalSec} seconds from {@code startTs} on. */
    record Segment(int channel, int group, long startTs, int intervalSec, int[] values) {
    }

    /** Decodes one series record, or returns null when its checksum does not match. */
    static Segment decode(final byte[] body) {
        if (body == null || body.length < 10) {
            return null;
        }
        int sum = 0;
        for (int index = 1; index < body.length; index++) {
            sum += body[index] & 0xff;
        }
        if ((sum & 0xff) != (body[0] & 0xff)) {
            return null;
        }
        final int channel = body[1] & 0xff;
        final int intervalSec = body[2] & 0xff;
        final long startTs = (body[3] & 0xffL)
            | ((body[4] & 0xffL) << 8)
            | ((body[5] & 0xffL) << 16)
            | ((body[6] & 0xffL) << 24);
        final int group = (((body[7] & 0xff) | ((body[8] & 0xff) << 8)) >> 11);
        return new Segment(channel, group, startTs + CorosProtocol.MOBILE_EPOCH, intervalSec,
            decodeDeltaPack(Arrays.copyOfRange(body, 7, body.length)));
    }

    /**
     * Unpacks one delta-packed sample blob: [flags u16][count u8][bitstream].
     *
     * @throws IllegalArgumentException when the blob is truncated.
     */
    static int[] decodeDeltaPack(final byte[] packed) {
        if (packed == null || packed.length < 3) {
            throw new IllegalArgumentException("Truncated series");
        }
        final int flags = (packed[0] & 0xff) | ((packed[1] & 0xff) << 8);
        final int count = packed[2] & 0xff;
        final int sizeShift = flags & 3;
        final int bits = 8 << sizeShift;
        final int width = ((flags & 0xff) >> 2) + 1;
        final int mode = (flags >> 9) & 3;
        final boolean variable = (flags & 0x100) != 0;
        final BitReader reader = new BitReader(packed, 3);
        if (count == 0) {
            return new int[0];
        }

        if (mode == 3) {
            // Absolute values; with width 64 and the size bits set, the samples are raw
            // fixed-width little-endian numbers instead of a bitstream.
            if ((flags & 0x1fc) == 0x1fc) {
                final int size = 1 << sizeShift;
                final int[] raw = new int[count];
                for (int index = 0; index < count; index++) {
                    long value = 0;
                    for (int b = 0; b < size; b++) {
                        final int at = 3 + index * size + b;
                        if (at < packed.length) {
                            value |= (packed[at] & 0xffL) << (8 * b);
                        }
                    }
                    raw[index] = (int) value; // 8-byte samples keep their low 32 bits
                }
                return raw;
            }
            final int base = variable ? reader.read(reader.read(6) + 1) : 0;
            final int[] values = new int[count];
            for (int index = 0; index < count; index++) {
                values[index] = (int) wrap(reader.read(width) + base, bits);
            }
            return values;
        }

        final int first = reader.read(reader.read(6) + 1);
        final int offset = (mode == 0 || mode == 2) ? reader.read(reader.read(6) + 1) : 0;
        int extraWidth = 0;
        if (variable) {
            final int maxExtra = reader.read(reader.read(3) + 1);
            extraWidth = maxExtra == 0 ? 1 : 32 - Integer.numberOfLeadingZeros(maxExtra);
        }
        final int[] values = new int[count];
        values[0] = (int) wrap(first, bits);
        long value = first & 0xFFFFFFFFL;
        int delta = 0;
        for (int index = 1; index < count; index++) {
            if (mode != 0) {
                int readWidth = width;
                if (variable && reader.read(1) != 0) {
                    readWidth = (reader.read(extraWidth) + width) & 0xff;
                }
                delta = reader.read(readWidth);
            }
            value = wrap(value + zigzag(delta + offset, bits), bits);
            values[index] = (int) value;
        }
        return values;
    }

    /** LSB-first bit reader that, like the watch's, yields 0 past the end or wider than 32 bits. */
    private static final class BitReader {
        private final byte[] bytes;
        private final int from;
        private int bit;

        BitReader(final byte[] bytes, final int from) {
            this.bytes = bytes;
            this.from = from;
        }

        int read(final int width) {
            if (width <= 0 || width > 32) {
                return 0;
            }
            long value = 0;
            for (int index = 0; index < width; index++) {
                final int byteIndex = from + (this.bit >> 3);
                this.bit += 1;
                if (byteIndex >= bytes.length) {
                    return 0;
                }
                if (((bytes[byteIndex] >> ((this.bit - 1) & 7)) & 1) != 0) {
                    value |= 1L << index;
                }
            }
            return (int) value;
        }
    }

    private static long zigzag(final long value, final int bits) {
        final long masked = bits == 32 ? (value & 0xFFFFFFFFL) : (value & ((1L << bits) - 1));
        return (masked & 1) != 0 ? -(masked >> 1) - 1 : masked >> 1;
    }

    private static long wrap(final long value, final int bits) {
        final long range = 1L << bits;
        return ((value % range) + range) % range;
    }
}
