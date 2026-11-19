/*  Copyright (C) 2026 David Giron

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

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * The watch's wire protocol: constants, commands and the frame codec.
 */
final class CorosProtocol {
    static final byte[] QUERY_CAPABILITIES = {(byte) 0xb0, 0x00, 0x00, 0x01, 0x02, 0x03};
    static final byte[] FIND_PHONE = {0x04, 0x00, 0x00, 0x00};
    static final byte[] FIND_DEVICE_ACK = {(byte) 0xb4, 0x00, 0x01, 0x01};
    static final byte[] FIND_DEVICE_DISMISSED = {0x04, 0x00, 0x01, 0x01};

    private static final int COMMAND_NOTIFICATION = 0x79;
    private static final int COMMAND_DND = 0x86;
    private static final int COMMAND_FACTORY_RESET = 0x85;
    private static final int COMMAND_FIND_DEVICE = 0xb4;
    private static final int COMMAND_SYNC_DATA = 0x7c;
    private static final int COMMAND_INTERACTION = 0xc5;
    private static final int COMMAND_MUSIC = 0xc6;

    /** Seconds between 1970-01-01 and the watch's 2014-01-01 mobile epoch. */
    static final long MOBILE_EPOCH = 1_388_534_400L;
    /** The largest block a SendFile (0x78) header carries; the weather file is trimmed to it. */
    static final int FILE_BLOCK_BYTES = 4096;

    /** One metadata frame must stay within a single ATT write. */
    private static final int MAX_MUSIC_TEXT_BYTES = 64;

    private CorosProtocol() {
    }

    static byte[] findDevice() {
        return new byte[]{(byte) COMMAND_FIND_DEVICE, 0};
    }

    static byte[] factoryReset() {
        return new byte[]{(byte) COMMAND_FACTORY_RESET, 0};
    }

    /**
     * The music screen's heartbeat answer, byte for byte as captured: [C5][00][action][sum].
     * The watch asks once a second while its music screen is open and stops sending button
     * presses without it.
     */
    static byte[] interactionAck(final int action) {
        return new byte[]{(byte) COMMAND_INTERACTION, 0x00, (byte) action, (byte) action};
    }

    /**
     * The metadata frame the watch asks for with [C6][00][01] while its music screen is open:
     * a [01] segment with the track and a [02] segment repeating the playback block verbatim.
     * Fields we could not identify are left out — 0x30, the 0x10 and 0x28 entries of the
     * playback block, and 0x42, the player name.
     */
    static byte[] musicInfo(final String artist, final String title, final int durationSeconds,
                            final boolean playing) {
        final byte[] state = musicState(playing);
        final byte[] trackArtist = utf8Of(artist);
        final byte[] trackTitle = utf8Of(title);

        final ByteArrayOutputStream track = new ByteArrayOutputStream();
        track.write(0x08);
        track.write(0x01);
        track.write(0x10);
        writeVarint(track, Math.max(0, durationSeconds));
        if (trackArtist.length > 0) {
            writeLengthDelimited(track, 0x1a, trackArtist);
        }
        if (trackTitle.length > 0) {
            writeLengthDelimited(track, 0x22, trackTitle);
        }
        writeLengthDelimited(track, 0x2a, state);
        track.write(0x38);
        track.write(0x10);
        final byte[] trackBlock = track.toByteArray();

        final ByteArrayOutputStream payload = new ByteArrayOutputStream();
        payload.write(0x01);
        writeVarint(payload, trackBlock.length);
        payload.write(0x00);
        payload.write(trackBlock, 0, trackBlock.length);
        payload.write(0x02);
        writeVarint(payload, state.length);
        payload.write(0x00);
        payload.write(state, 0, state.length);

        final byte[] body = payload.toByteArray();
        final byte[] frame = new byte[body.length + 3];
        frame[0] = (byte) COMMAND_MUSIC;
        frame[1] = 0x00;
        System.arraycopy(body, 0, frame, 2, body.length);
        frame[frame.length - 1] = (byte) checksumOf(body);
        return frame;
    }

    /** The playback block: [08 01] while playing, always followed by the constant [20 64]. */
    private static byte[] musicState(final boolean playing) {
        final ByteArrayOutputStream state = new ByteArrayOutputStream();
        if (playing) {
            state.write(0x08);
            state.write(0x01);
        }
        state.write(0x20);
        state.write(0x64);
        return state.toByteArray();
    }

    private static byte[] utf8Of(final String value) {
        if (value == null || value.isEmpty()) {
            return new byte[0];
        }
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_MUSIC_TEXT_BYTES) {
            return bytes;
        }
        int end = MAX_MUSIC_TEXT_BYTES;
        while (end > 0 && (bytes[end] & 0xc0) == 0x80) {
            end--;                                          // never cut a UTF-8 sequence in half
        }
        final byte[] truncated = new byte[end];
        System.arraycopy(bytes, 0, truncated, 0, end);
        return truncated;
    }

    private static void writeLengthDelimited(final ByteArrayOutputStream out, final int tag,
                                             final byte[] value) {
        out.write(tag);
        writeVarint(out, value.length);
        out.write(value, 0, value.length);
    }

    private static void writeVarint(final ByteArrayOutputStream out, final int value) {
        int remaining = value;
        while (remaining > 0x7f) {
            out.write((remaining & 0x7f) | 0x80);
            remaining >>>= 7;
        }
        out.write(remaining);
    }

    /**
     * A notification: three length-prefixed UTF-8 fields (app, title, body).
     * Returns null when a field is too long, contains a NUL, or the message does not fit
     * {@code maxLength} — fragmentation is not known, so a message is never split.
     */
    static byte[] notification(final String app, final String title, final String body, final int maxLength) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(COMMAND_NOTIFICATION);
        out.write(0);
        out.write(0xff);
        final String[] fields = {app, title, body};
        for (int i = 0; i < fields.length; i++) {
            final String field = fields[i] == null ? "" : fields[i];
            final byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
            if (field.indexOf('\0') >= 0 || bytes.length > 255) {
                return null;
            }
            out.write(i << 4);
            out.write(bytes.length);
            out.write(bytes, 0, bytes.length);
        }
        out.write(0);
        return out.size() <= maxLength ? out.toByteArray() : null;
    }

    static byte[] doNotDisturb(final boolean enabled, final int startHour, final int startMinute,
                               final int endHour, final int endMinute) {
        if (startHour < 0 || startHour > 23 || endHour < 0 || endHour > 23
            || startMinute < 0 || startMinute > 59 || endMinute < 0 || endMinute > 59) {
            throw new IllegalArgumentException("Invalid DND schedule");
        }
        final int mode = enabled ? 1 : 0;
        return new byte[]{(byte) COMMAND_DND, 0, (byte) mode, (byte) startHour, (byte) startMinute,
            (byte) endHour, (byte) endMinute,
            (byte) (mode + startHour + startMinute + endHour + endMinute)};
    }

    static int checksumOf(final byte[] payload) {
        int sum = 0;
        for (final byte b : payload) {
            sum += b & 0xff;
        }
        return sum & 0xff;
    }

    /** CRC-32/MPEG-2 (init 0xFFFFFFFF, no reflection, no xorout). */
    static int crc32Mpeg2(final byte[] data) {
        int crc = 0xFFFFFFFF;
        for (final byte b : data) {
            crc ^= (b & 0xff) << 24;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x80000000) != 0) {
                    crc = (crc << 1) ^ 0x04C11DB7;
                } else {
                    crc = crc << 1;
                }
            }
        }
        return crc;
    }

    /** CRC-16/CCITT-FALSE (init 0xFFFF, poly 0x1021, no reflection) — the watch's keyId and block CRC. */
    static int crc16CcitFalse(final byte[] data) {
        int crc = 0xFFFF;
        for (final byte b : data) {
            crc ^= (b & 0xff) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return crc;
    }

    /**
     * Bind/check profile for the SystemBind (0xA5) handshake, 17 bytes little endian:
     * [01][crc32(userId)][timestamp][tz][lang][flags][dcs][80]. The tz field is quarter-hours
     * with an inverted sign. Never set the activation/reset bits — check-bind only.
     */
    static byte[] bindProfile(final long userId, final int dataCollectSwitch, final int unit,
                              final boolean use24HourClock, final ZoneId zone) {
        if (unit != 0 && unit != 1) {
            throw new IllegalArgumentException("Invalid unit: " + unit);
        }
        final byte[] user = new byte[8];
        for (int i = 0; i < 8; i++) {
            user[i] = (byte) (userId >>> (8 * i));
        }

        final byte[] profile = new byte[17];
        final ByteBuffer wrap = ByteBuffer.wrap(profile).order(ByteOrder.LITTLE_ENDIAN);
        profile[0] = 0x01;                                   // protocol-v2, check-bind
        wrap.putInt(1, crc32Mpeg2(user));                    // user id digest
        wrap.putInt(5, (int) (Instant.now().getEpochSecond()));
        final ZoneOffset offset = zone.getRules().getOffset(Instant.now());
        profile[9] = (byte) (offset.getTotalSeconds() / 60 / 15);
        profile[10] = 0x00;                                  // language: English
        profile[11] = (byte) (0x20 | (use24HourClock ? 0x01 : 0x00) | (unit << 1));
        wrap.putInt(12, dataCollectSwitch);
        profile[16] = (byte) 0x80;                           // check command: never activate/reset
        return profile;
    }

    /**
     * SyncData (0x7C) request on the control write: the block of file {@code fileIndex} starting
     * at {@code offset} (14 = sport record, 5 = daily summary). The watch answers with a block
     * header on the control channel, then streams data on the bulk channel. Payload, 20 bytes
     * little endian: [fileIndex][offset u32LE][00][secondsSince2014 u32LE][tzQuarters][03]
     * [00000000][selector u32LE]. Fragmented at 20-byte frames, as captured from the app.
     */
    static List<byte[]> syncDataRequest(final int fileIndex, final int offset, final int selector,
                                        final ZoneId zone) {
        if (fileIndex < 0 || fileIndex > 0xFF) {
            throw new IllegalArgumentException("Invalid file index: " + fileIndex);
        }
        if (offset < 0) {
            throw new IllegalArgumentException("Negative offset");
        }
        if (selector < 0) {
            throw new IllegalArgumentException("Negative selector");
        }
        final ZoneOffset zoneOffset = zone.getRules().getOffset(Instant.now());
        final int tzQuarters = -(zoneOffset.getTotalSeconds() / 60) / 15;

        final byte[] payload = new byte[20];
        final ByteBuffer wrap = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        payload[0] = (byte) fileIndex;
        wrap.putInt(1, offset);
        payload[5] = 0x00;
        wrap.putInt(6, (int) (Instant.now().getEpochSecond() - MOBILE_EPOCH));
        payload[10] = (byte) tzQuarters;
        payload[11] = 0x03;
        wrap.putInt(12, 0);
        wrap.putInt(16, selector);
        return frames(COMMAND_SYNC_DATA, payload, 20);
    }

    /**
     * SendFile block header, 21 bytes on the control characteristic:
     * [0x78 0][file][offset u32 LE][length u16 LE][remaining u32 LE][block CRC-16][block sum]
     * [slot][0][0][3][sum of bytes 2..19].
     * "remaining" counts from the start of this block to the end of the file, as in the SyncData
     * (0x7C) header. The watch answers with the same opcode: a single status byte when it
     * refuses, a longer frame when it accepts the header or a block.
     */
    static byte[] blockHeader(final int fileId, final byte[] block, final int offset,
                              final int totalBytes, final int slot) {
        final byte[] header = new byte[21];
        header[0] = 0x78;
        header[2] = (byte) fileId;
        final ByteBuffer wrap = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        wrap.putInt(3, offset);
        wrap.putShort(7, (short) block.length);
        wrap.putInt(9, totalBytes - offset);
        wrap.putShort(13, (short) crc16CcitFalse(block));
        header[15] = (byte) checksumOf(block);
        header[16] = (byte) slot;
        header[19] = 3;
        int sum = 0;
        for (int i = 2; i < 20; i++) {
            sum += header[i] & 0xff;
        }
        header[20] = (byte) (sum & 0xff);
        return header;
    }

    /**
     * Splits an outgoing control message into protocol frames [opcode][remaining][data], where
     * "remaining" counts the frames left including the current one. The SUM checksum byte is
     * appended to the logical payload before splitting, so it lands at the end of the last frame.
     */
    static List<byte[]> frames(final int opcode, final byte[] payload, final int maxFrameData) {
        if (opcode < 0 || opcode > 0xFF) {
            throw new IllegalArgumentException("Invalid opcode");
        }
        if (maxFrameData < 3) {
            throw new IllegalArgumentException("Frame size too small");
        }
        if (payload == null || payload.length > 4096) {
            throw new IllegalArgumentException("Invalid payload size");
        }

        final byte[] logical = new byte[payload.length + 1];
        System.arraycopy(payload, 0, logical, 0, payload.length);
        logical[payload.length] = (byte) checksumOf(payload);   // SUM covers the payload only

        final int size = maxFrameData - 2;                       // minus [opcode][remaining]
        final int count = (logical.length + size - 1) / size;
        if (count > 256) {
            throw new IllegalArgumentException("Too many frames");
        }

        final List<byte[]> chunks = new ArrayList<>(count);
        for (int index = 0, offset = 0; index < count; index++, offset += size) {
            final int chunkLength = Math.min(size, logical.length - offset);
            final byte[] frame = new byte[2 + chunkLength];
            frame[0] = (byte) opcode;
            frame[1] = (byte) (count - index - 1);              // counts DOWN to 0
            System.arraycopy(logical, offset, frame, 2, chunkLength);
            chunks.add(frame);
        }
        return chunks;
    }
}
