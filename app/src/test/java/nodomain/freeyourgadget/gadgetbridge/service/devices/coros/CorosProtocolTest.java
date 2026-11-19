package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventMusicControl;

public class CorosProtocolTest {

    @Test
    public void testBindProfile() {
        final byte[] profile = CorosProtocol.bindProfile(12345678L, 0, 0, true, ZoneId.of("UTC"));
        assertEquals(17, profile.length);
        // byte 0: protocol version / check-bind marker
        assertEquals(0x01, profile[0] & 0xff);
        // byte 16: check command — never request activation or reset
        assertEquals(0x80, profile[16] & 0xff);
        // byte 9: timezone quarter-hours (UTC = 0), sign inverted by the protocol
        assertEquals(0, profile[9]);
        // byte 11: flags — bit 5 always set by the official client, plus 24h flag
        assertEquals(0x21, profile[11] & 0xff);

        // bytes 1..5 must equal crc32Mpeg2(userId as u64 little endian)
        final byte[] user = new byte[8];
        for (int i = 0; i < 8; i++) {
            user[i] = (byte) (12345678L >>> (8 * i));
        }
        assertEquals(CorosProtocol.crc32Mpeg2(user),
            ByteBuffer.wrap(profile, 1, 4).order(ByteOrder.LITTLE_ENDIAN).getInt());
    }

    @Test
    public void testFramesSingle() {
        // DND off with schedule 22:00-06:00 — the exact frame observed in captures:
        // [86][remaining=0][mode 00][22][00][06][00][sum 0x1C]
        final List<byte[]> frames = CorosProtocol.frames(0x86,
            new byte[]{0x00, 0x16, 0x00, 0x06, 0x00}, 365);
        assertEquals(1, frames.size());
        assertArrayEquals(new byte[]{(byte) 0x86, 0x00, 0x00, 0x16, 0x00, 0x06, 0x00, 0x1C},
            frames.get(0));
    }

    @Test
    public void testFramesCountsDown() {
        // 700 bytes of payload do not fit one frame at maxFrameData=365:
        // logical length = 701, chunk = 363 -> exactly 2 frames
        final byte[] payload = new byte[700];
        ThreadLocalRandom.current().nextBytes(payload);
        final List<byte[]> frames = CorosProtocol.frames(0xA5, payload, 365);

        assertEquals(2, frames.size());
        // the first frame announces one more frame after it
        assertEquals(1, frames.get(0)[1] & 0xff);
        // the last frame carries remaining == 0 and ends with the checksum byte
        assertEquals(0, frames.get(1)[1] & 0xff);
        assertEquals(CorosProtocol.checksumOf(payload),
            frames.get(1)[frames.get(1).length - 1] & 0xff);
    }

    @Test
    public void testFramesRoundTripThroughAssembler() {
        // Sender (frames) and receiver (Assembler) must agree byte for byte:
        // whatever frames() splits must reassemble into the original payload.
        final byte[] payload = new byte[700];
        ThreadLocalRandom.current().nextBytes(payload);
        final List<byte[]> frames = CorosProtocol.frames(0xA5, payload, 365);

        final CorosPacket.Assembler assembler = new CorosPacket.Assembler();
        CorosPacket packet = null;
        for (final byte[] frame : frames) {
            packet = assembler.offer(frame);
        }
        assertNotNull("the last frame must complete the message", packet);
        assertEquals(0xA5, packet.getOpcode());
        assertArrayEquals("payload must survive the round trip unchanged",
            payload, packet.getPayload());
    }

    @Test
    public void testFramesEmptyPayload() {
        // an empty message degenerates to a single frame: header + zero checksum
        final List<byte[]> frames = CorosProtocol.frames(0xA5, new byte[0], 365);
        assertEquals(1, frames.size());
        assertArrayEquals(new byte[]{(byte) 0xA5, 0x00, 0x00}, frames.get(0));
    }

    @Test
    public void testSyncDataRequestFraming() {
        final List<byte[]> frames = CorosProtocol.syncDataRequest(14, 0x123456, 3,
            ZoneId.of("Europe/Warsaw"));

        // 20 payload bytes + 1 checksum = 21 logical, 18 per frame -> frames of 20 and 5 bytes
        assertEquals(2, frames.size());
        assertEquals(20, frames.get(0).length);
        assertEquals(5, frames.get(1).length);
        assertEquals(0x7c, frames.get(0)[0] & 0xff);
        assertEquals(0x7c, frames.get(1)[0] & 0xff);
        // descending frame counter
        assertEquals(1, frames.get(0)[1] & 0xff);
        assertEquals(0, frames.get(1)[1] & 0xff);

        final byte[] first = frames.get(0);
        // frame byte = 2 + payload offset
        assertEquals(14, first[2] & 0xff);      // fileIndex @0
        assertEquals(0x56, first[3] & 0xff);    // offset u32LE @1
        assertEquals(0x34, first[4] & 0xff);
        assertEquals(0x12, first[5] & 0xff);
        assertEquals(0x00, first[6] & 0xff);    // constant 00 @5
        assertEquals(0x03, first[13] & 0xff);  // constant 03 @11
        for (int i = 14; i <= 17; i++) {        // constant zero u32 @12..15
            assertEquals(0, first[i] & 0xff);
        }
        // selector u32LE @16..19: 03 00 00 00
        assertEquals(3, first[18] & 0xff);
        assertEquals(0, first[19] & 0xff);

        // last frame: remaining selector bytes then the SUM checksum
        final byte[] second = frames.get(1);
        assertEquals(0, second[2] & 0xff);
        assertEquals(0, second[3] & 0xff);

        // checksum covers the glued 20-byte payload and lands at the very end
        final byte[] payload = new byte[20];
        System.arraycopy(first, 2, payload, 0, 18);
        payload[18] = second[2];
        payload[19] = second[3];
        assertEquals(CorosProtocol.checksumOf(payload), second[4] & 0xff);
    }

    @Test
    public void testSyncDataRequestRoundTrip() {
        final List<byte[]> frames = CorosProtocol.syncDataRequest(14, 0, 0, ZoneId.of("UTC"));
        final CorosPacket.Assembler assembler = new CorosPacket.Assembler();
        CorosPacket packet = null;
        for (final byte[] frame : frames) {
            packet = assembler.offer(frame);
        }
        assertNotNull(packet);
        assertEquals(0x7c, packet.getOpcode());
        assertEquals(20, packet.getPayload().length);
        assertEquals(14, packet.getPayload()[0] & 0xff);
        assertEquals(0x00, packet.getPayload()[5] & 0xff);
        assertEquals(0x03, packet.getPayload()[11] & 0xff);
    }

    @Test
    public void testSyncDataRequestRejectsBadArguments() {
        assertThrows(IllegalArgumentException.class,
            () -> CorosProtocol.syncDataRequest(-1, 0, 0, ZoneId.of("UTC")));
        assertThrows(IllegalArgumentException.class,
            () -> CorosProtocol.syncDataRequest(14, -5, 0, ZoneId.of("UTC")));
        assertThrows(IllegalArgumentException.class,
            () -> CorosProtocol.syncDataRequest(14, 0, -1, ZoneId.of("UTC")));
    }

    @Test
    public void testMediaInteractionAck() {
        // The answer to the watch's music heartbeat, as captured: [C5][00][01][sum 01]
        assertArrayEquals(new byte[]{(byte) 0xC5, 0x00, 0x01, 0x01},
            CorosProtocol.interactionAck(0x01));
    }

    @Test
    public void testMediaInteractionMapping() {
        // Captured presses: c5 00 03 01 (play), c5 00 03 00 (pause),
        // c5 00 02 01 (next), c5 00 02 02 (previous).
        assertEquals(GBDeviceEventMusicControl.Event.PLAY, CorosSupport.mediaEventOf(0x03, 0x01));
        assertEquals(GBDeviceEventMusicControl.Event.PAUSE, CorosSupport.mediaEventOf(0x03, 0x00));
        assertEquals(GBDeviceEventMusicControl.Event.NEXT, CorosSupport.mediaEventOf(0x02, 0x01));
        assertEquals(GBDeviceEventMusicControl.Event.PREVIOUS, CorosSupport.mediaEventOf(0x02, 0x02));
        // The heartbeat, the volume level and unknown actions carry no event.
        assertNull(CorosSupport.mediaEventOf(0x01, 0x00));
        assertNull(CorosSupport.mediaEventOf(0x04, 0x0d));
        assertNull(CorosSupport.mediaEventOf(0x07, 0x00));
    }

    @Test
    public void testMusicInfoFrame() {
        assertArrayEquals(
            new byte[]{(byte) 0xc6, 0x00, 0x01, 0x1e, 0x00, 0x08, 0x01, 0x10, 0x3a, 0x1a, 0x0c,
                0x57, (byte) 0xc5, (byte) 0x82, 0x6f, 0x64, 0x69, 0x2c, 0x20, 0x32, 0x6b, 0x38, 0x38,
                0x22, 0x04, 0x57, 0x2f, 0x38, 0x38, 0x2a, 0x02, 0x20, 0x64, 0x38, 0x10, 0x02, 0x02,
                0x00, 0x20, 0x64, 0x67},
            CorosProtocol.musicInfo("Włodi, 2k88", "W/88", 58, false));
    }

    @Test
    public void testMusicInfoFrameMarksPlayback() {
        final byte[] paused = CorosProtocol.musicInfo("Włodi, 2k88", "W/88", 58, false);
        final byte[] playing = CorosProtocol.musicInfo("Włodi, 2k88", "W/88", 58, true);

        assertEquals(41, paused.length);
        assertEquals(45, playing.length);

        final CorosPacket packet = new CorosPacket.Assembler().offer(playing);
        assertNotNull(packet);
        assertEquals(0xc6, packet.getOpcode());
        final String payload = new String(packet.getPayload(), StandardCharsets.UTF_8);
        assertTrue(payload.contains("Włodi, 2k88"));
        assertTrue(payload.contains("W/88"));
    }

    @Test
    public void testFileBlockHeader() {
        final byte[] block = new byte[16];
        block[0] = 0x11;

        final byte[] header = CorosProtocol.blockHeader(CorosFileUpload.WEATHER_FILE, block, 4096, 8192, 0);

        assertEquals(21, header.length);
        assertEquals(0x78, header[0] & 0xff);
        assertEquals(0, header[1] & 0xff);
        assertEquals(80, header[2] & 0xff);
        assertEquals(4096, (header[3] & 0xff) | ((header[4] & 0xff) << 8));
        assertEquals(16, (header[7] & 0xff) | ((header[8] & 0xff) << 8));
        // remaining counts from the start of this block to the end of the file
        assertEquals(4096, (header[9] & 0xff) | ((header[10] & 0xff) << 8) | ((header[11] & 0xff) << 16));
        assertEquals(CorosProtocol.crc16CcitFalse(block), (header[13] & 0xff) | ((header[14] & 0xff) << 8));
        assertEquals(0x11, header[15] & 0xff);
        assertEquals(0, header[16] & 0xff);
        assertEquals(3, header[19] & 0xff);
        int sum = 0;
        for (int i = 2; i < 20; i++) {
            sum += header[i] & 0xff;
        }
        assertEquals(sum & 0xff, header[20] & 0xff);
    }

}
