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

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

/**
 * Read-only SyncData (0x7C) block receiver: header on the control channel, then bulk data
 * windows, then one CRC-verified block.
 * <p>
 * One instance handles one block request. The completed result payload is
 * [remaining u32 LE][block bytes]. Nothing is ever acknowledged: the phone app's 0x7D moves
 * the watch's sync pointer, so this class never sends it.
 * <p>
 * Port of CorosLink scripts/coros_ble_activity.py (MIT), SyncBlockReceiver.
 */
final class CorosSyncBlockReceiver {
    static final int SPORT_RECORD_FILE = 14;
    static final int DAILY_DATA_FILE = 5;
    static final int MAX_BLOCK_BYTES = 12288;
    static final int MAX_FILE_BYTES = 64 * 1024 * 1024;

    private final int fileIndex;
    private final int offset;
    private final int selector;
    private final ZoneId zone;
    private final CorosPacket.Assembler controlAssembler = new CorosPacket.Assembler();
    private byte[] header;
    private final ByteArrayOutputStream block = new ByteArrayOutputStream();
    private int sequence;
    private Stage stage = Stage.HEADER;

    private enum Stage {HEADER, BULK, DONE}

    /** One step of the exchange: frames to write (on the bulk channel when bulk), or a completed payload. */
    static final class Result {
        final List<byte[]> frames;
        final boolean bulk;
        final byte[] payload;

        static final Result EMPTY = new Result(Collections.emptyList(), false, null);

        Result(final List<byte[]> frames, final boolean bulk, final byte[] payload) {
            this.frames = frames;
            this.bulk = bulk;
            this.payload = payload;
        }

        boolean hasFrames() {
            return frames != null && !frames.isEmpty();
        }

        boolean isDone() {
            return payload != null;
        }
    }

    CorosSyncBlockReceiver(final int fileIndex, final int offset, final int selector,
                           final ZoneId zone) {
        if ((fileIndex != SPORT_RECORD_FILE && fileIndex != DAILY_DATA_FILE)
            || offset < 0 || offset >= MAX_FILE_BYTES
            || selector < 0 || selector > 0xFFFFFFFFL || zone == null) {
            throw new IllegalArgumentException("Invalid sync request");
        }
        this.fileIndex = fileIndex;
        this.offset = offset;
        this.selector = selector;
        this.zone = zone;
    }

    /** The block request itself: opcode 0x7C, control write. */
    List<byte[]> requestFrames() {
        return CorosProtocol.syncDataRequest(fileIndex, offset, selector, zone);
    }

    /** Feed one notification in; {@code controlChannel} selects the characteristic it came from. */
    Result accept(final byte[] data, final boolean controlChannel) {
        return controlChannel ? acceptControl(data) : acceptBulk(data);
    }

    private Result acceptControl(final byte[] data) {
        final CorosPacket packet = controlAssembler.offer(data);
        if (packet == null || packet.getOpcode() != 0x7c) {
            return Result.EMPTY;
        }
        final byte[] payload = packet.getPayload();
        if (stage != Stage.HEADER || payload.length < 19 || payload[12] != 0
            || (payload[15] & 0xff) != fileIndex || payload[16] != 3) {
            throw new IllegalArgumentException("Invalid sync header");
        }
        // End-of-file marker: a request at the file's end is answered with an empty header
        // (size 0, remaining 0) instead of block data.
        if (u16(payload, 4) == 0 && u32(payload, 6) == 0) {
            stage = Stage.DONE;
            return new Result(Collections.emptyList(), false, new byte[4]);
        }
        final int size = u16(payload, 4);
        final long remaining = u32(payload, 6);
        if (size <= 0 || size > MAX_BLOCK_BYTES || size > remaining || remaining > MAX_FILE_BYTES
            || offset + remaining > MAX_FILE_BYTES
            || (payload[13] & 0xff) < 20 || payload[14] <= 0) {
            throw new IllegalArgumentException("Invalid sync header");
        }
        header = payload;
        block.reset();
        sequence = 0;
        stage = Stage.BULK;
        return windowRequest();
    }

    private Result acceptBulk(final byte[] data) {
        if (data.length < 3 || data[0] != 0x7c || (data[2] & 0xff) != fileIndex) {
            return Result.EMPTY;
        }
        if (stage != Stage.BULK || data.length <= 3 || (data[1] & 0xff) != sequence
            || data.length > (header[13] & 0xff)
            || block.size() + data.length - 3 > u16(header, 4)) {
            throw new IllegalArgumentException("Invalid sync data");
        }
        block.write(data, 3, data.length - 3);
        sequence++;
        final int size = u16(header, 4);
        if (block.size() == size) {
            final byte[] blockBytes = block.toByteArray();
            if (CorosProtocol.crc16CcitFalse(blockBytes) != u16(header, 10)) {
                throw new IllegalArgumentException("Invalid sync block checksum");
            }
            stage = Stage.DONE;
            final byte[] payload = new byte[4 + blockBytes.length];
            ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).putInt((int) u32(header, 6));
            System.arraycopy(blockBytes, 0, payload, 4, blockBytes.length);
            return new Result(Collections.emptyList(), false, payload);
        }
        if (sequence == (header[14] & 0xff)) {
            sequence = 0;
            return windowRequest();
        }
        return Result.EMPTY;
    }

    /** Window requests go through the bulk write and carry no SUM byte. */
    private Result windowRequest() {
        return new Result(Collections.singletonList(new byte[]{(byte) 0x7c, 0, (byte) fileIndex}),
            true, null);
    }

    boolean isDone() {
        return stage == Stage.DONE;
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
}
