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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class CorosSyncBlockReceiverTest {
    private static final ZoneId UTC = ZoneId.of("UTC");

    /** Build a single control frame for the given logical header payload. */
    private static byte[] controlFrame(final byte[] headerPayload) {
        final int sum = CorosProtocol.checksumOf(headerPayload);
        final byte[] frame = new byte[3 + headerPayload.length];
        frame[0] = (byte) 0x7c;
        frame[1] = 0;
        System.arraycopy(headerPayload, 0, frame, 2, headerPayload.length);
        frame[frame.length - 1] = (byte) sum;
        return frame;
    }

    /** 19-byte block header with the given fields. */
    private static byte[] headerPayload(final int fileIndex, final int size, final int remaining,
                                        final int crc16, final int windowBytes, final int framesPerWindow) {
        final byte[] header = new byte[19];
        final ByteBuffer wrap = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        header[12] = 0;
        wrap.putShort(4, (short) size);
        wrap.putInt(6, remaining);
        wrap.putShort(10, (short) crc16);
        header[13] = (byte) windowBytes;
        header[14] = (byte) framesPerWindow;
        header[15] = (byte) fileIndex;
        header[16] = 3;
        return header;
    }

    private static byte[] bulkFrame(final int sequence, final int fileIndex, final byte[] data) {
        final byte[] frame = new byte[3 + data.length];
        frame[0] = (byte) 0x7c;
        frame[1] = (byte) sequence;
        frame[2] = (byte) fileIndex;
        System.arraycopy(data, 0, frame, 3, data.length);
        return frame;
    }

    @Test
    public void testCompleteBlockHappyPath() {
        final byte[] blockData = new byte[10];
        ThreadLocalRandom.current().nextBytes(blockData);
        final int crc = CorosProtocol.crc16CcitFalse(blockData);
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);

        final List<byte[]> request = receiver.requestFrames();
        assertEquals(0x7c, request.get(0)[0] & 0xff);

        // header on the control channel -> the receiver asks for the first bulk window
        final CorosSyncBlockReceiver.Result window = receiver.accept(
            controlFrame(headerPayload(14, 10, 25, crc, 20, 2)), true);
        assertTrue(window.hasFrames());
        assertTrue(window.bulk);
        assertArrayEquals(new byte[]{(byte) 0x7c, 0, 14}, window.frames.get(0));

        // two bulk frames of 5 bytes each complete the block
        assertNull(receiver.accept(bulkFrame(0, 14, Arrays.copyOfRange(blockData, 0, 5)), false).payload);
        final CorosSyncBlockReceiver.Result done = receiver.accept(
            bulkFrame(1, 14, Arrays.copyOfRange(blockData, 5, 10)), false);
        assertTrue(done.isDone());
        assertEquals(25, ByteBuffer.wrap(done.payload, 0, 4).order(ByteOrder.LITTLE_ENDIAN).getInt());
        assertArrayEquals(blockData, Arrays.copyOfRange(done.payload, 4, done.payload.length));
        assertTrue(receiver.isDone());
    }

    @Test
    public void testWindowReRequestAfterFramesPerWindow() {
        final byte[] blockData = new byte[30];
        final int crc = CorosProtocol.crc16CcitFalse(blockData);
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);
        receiver.accept(controlFrame(headerPayload(14, 30, 100, crc, 20, 2)), true);

        // first window: 2 frames of 10 bytes -> the receiver must ask for a new window
        receiver.accept(bulkFrame(0, 14, Arrays.copyOfRange(blockData, 0, 10)), false);
        final CorosSyncBlockReceiver.Result window = receiver.accept(
            bulkFrame(1, 14, Arrays.copyOfRange(blockData, 10, 20)), false);
        assertTrue(window.hasFrames());
        assertTrue(window.bulk);
        // the sequence counter restarts at 0 after the window boundary
        final CorosSyncBlockReceiver.Result done = receiver.accept(
            bulkFrame(0, 14, Arrays.copyOfRange(blockData, 20, 30)), false);
        assertTrue(done.isDone());
        assertTrue(receiver.isDone());
    }

    @Test
    public void testRejectsBadHeader() {
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);
        // header for the daily file while we asked for the sport record file
        assertThrows(IllegalArgumentException.class,
            () -> receiver.accept(controlFrame(headerPayload(5, 10, 25, 0, 20, 2)), true));
        // block larger than the protocol maximum
        final CorosSyncBlockReceiver receiver2 = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);
        assertThrows(IllegalArgumentException.class,
            () -> receiver2.accept(controlFrame(headerPayload(14, 12289, 12289, 0, 20, 2)), true));
    }

    @Test
    public void testRejectsCorruptBlock() {
        final byte[] blockData = new byte[10];
        ThreadLocalRandom.current().nextBytes(blockData);
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);
        // header with a CRC that does not match the block we will send
        receiver.accept(controlFrame(headerPayload(14, 10, 25, 0x1234, 20, 2)), true);
        receiver.accept(bulkFrame(0, 14, Arrays.copyOfRange(blockData, 0, 5)), false);
        assertThrows(IllegalArgumentException.class,
            () -> receiver.accept(bulkFrame(1, 14, Arrays.copyOfRange(blockData, 5, 10)), false));
    }

    @Test
    public void testRejectsSequenceMismatch() {
        final byte[] blockData = new byte[10];
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);
        receiver.accept(controlFrame(headerPayload(14, 10, 25, 0, 20, 2)), true);
        assertThrows(IllegalArgumentException.class,
            () -> receiver.accept(bulkFrame(7, 14, blockData), false));
    }

    @Test
    public void testIgnoresForeignFileBulkFrames() {
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0, 0, UTC);
        final CorosSyncBlockReceiver.Result ignored = receiver.accept(bulkFrame(0, 5, new byte[5]), false);
        assertFalse(ignored.hasFrames());
        assertNull(ignored.payload);
        assertFalse(receiver.isDone());
    }

    @Test
    public void testRejectsInvalidRequests() {
        assertThrows(IllegalArgumentException.class,
            () -> new CorosSyncBlockReceiver(13, 0, 0, UTC));
        assertThrows(IllegalArgumentException.class,
            () -> new CorosSyncBlockReceiver(14, -1, 0, UTC));
        assertThrows(IllegalArgumentException.class,
            () -> new CorosSyncBlockReceiver(14, 0, -1, UTC));
    }

    @Test
    public void testTerminatorHeaderFinishesSync() {
        final CorosSyncBlockReceiver receiver = new CorosSyncBlockReceiver(
            CorosSyncBlockReceiver.SPORT_RECORD_FILE, 0x1000, 0, UTC);
        // empty header: size 0, remaining 0 — the watch's end-of-file reply
        final CorosSyncBlockReceiver.Result done = receiver.accept(
            controlFrame(headerPayload(14, 0, 0, 0, 0, 0)), true);
        assertTrue(done.isDone());
        assertTrue(receiver.isDone());
        assertEquals(0, ByteBuffer.wrap(done.payload).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }
}
