/*  Copyright (C) 2026 MedusasSphinx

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.samsung_gearfit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class GearFitFrameAssemblerTest {
    private static final class Frame {
        final int port;
        final byte[] payload;

        Frame(final int port, final byte[] payload) {
            this.port = port;
            this.payload = payload;
        }
    }

    private final GearFitFrameAssembler assembler = new GearFitFrameAssembler();
    private final List<Frame> frames = new ArrayList<>();
    private int invalidStreams = 0;

    private void feed(final byte[] data) {
        assembler.feed(data, new GearFitFrameAssembler.Listener() {
            @Override
            public void onFrame(final int port, final byte[] payload) {
                frames.add(new Frame(port, payload));
            }

            @Override
            public void onInvalidStream() {
                invalidStreams++;
            }
        });
    }

    private static byte[] payload(final int length) {
        final byte[] payload = new byte[length];
        for (int i = 0; i < length; i++) {
            payload[i] = (byte) (i * 31);
        }
        return payload;
    }

    private static byte[] concat(final byte[]... parts) {
        int length = 0;
        for (final byte[] part : parts) {
            length += part.length;
        }
        final byte[] result = new byte[length];
        int offset = 0;
        for (final byte[] part : parts) {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }

    @Test
    public void testSingleFrame() {
        feed(GearFitProtocol.frame(GearFitConstants.PORT_HEALTH, new byte[]{1, 2, 3}));

        assertEquals(1, frames.size());
        assertEquals(GearFitConstants.PORT_HEALTH, frames.get(0).port);
        assertArrayEquals(new byte[]{1, 2, 3}, frames.get(0).payload);
        assertEquals(0, assembler.pendingBytes());
    }

    @Test
    public void testLargeFrameSplitAcrossReads() {
        // Larger than both the old 4096 byte payload cap and the 8192 byte socket read buffer.
        final byte[] body = payload(50000);
        final byte[] frame = GearFitProtocol.frame(GearFitConstants.PORT_HEALTH, body);

        for (int offset = 0; offset < frame.length; offset += 1024) {
            feed(Arrays.copyOfRange(frame, offset, Math.min(frame.length, offset + 1024)));
        }

        assertEquals(1, frames.size());
        assertArrayEquals(body, frames.get(0).payload);
        assertEquals(0, assembler.pendingBytes());
    }

    @Test
    public void testHeaderSplitAcrossReads() {
        final byte[] frame = GearFitProtocol.frame(GearFitConstants.PORT_MEDIA, new byte[]{9, 8});

        feed(Arrays.copyOfRange(frame, 0, 3));
        assertEquals(0, frames.size());
        feed(Arrays.copyOfRange(frame, 3, frame.length));

        assertEquals(1, frames.size());
        assertArrayEquals(new byte[]{9, 8}, frames.get(0).payload);
    }

    @Test
    public void testMultipleFramesInOneRead() {
        final byte[] first = GearFitProtocol.frame(GearFitConstants.PORT_FIND, new byte[]{1, 0});
        final byte[] second = GearFitProtocol.frame(GearFitConstants.PORT_MEDIA, new byte[]{3});
        final byte[] partialThird = Arrays.copyOf(
                GearFitProtocol.frame(GearFitConstants.PORT_CALL, new byte[]{3, 1}), 4);

        feed(concat(first, second, partialThird));

        assertEquals(2, frames.size());
        assertEquals(GearFitConstants.PORT_FIND, frames.get(0).port);
        assertEquals(GearFitConstants.PORT_MEDIA, frames.get(1).port);
        assertEquals(4, assembler.pendingBytes());
    }

    @Test
    public void testEmptyPayload() {
        feed(GearFitProtocol.frame(GearFitConstants.PORT_HOME, new byte[0]));

        assertEquals(1, frames.size());
        assertEquals(0, frames.get(0).payload.length);
    }

    @Test
    public void testInvalidLengthIsDroppedWithoutDispatch() {
        // Port 2 with a length far above the cap, followed by bytes that would look like a frame.
        final byte[] garbage = concat(
                new byte[]{2, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F},
                GearFitProtocol.frame(GearFitConstants.PORT_HEALTH, new byte[]{19, 0, 0, 0}));

        feed(garbage);

        assertEquals(0, frames.size());
        assertEquals(0, assembler.pendingBytes());
        assertEquals(1, invalidStreams);

        // The stream recovers once a well formed frame starts at a read boundary.
        feed(GearFitProtocol.frame(GearFitConstants.PORT_FIND, new byte[]{1, 1}));
        assertEquals(1, frames.size());
    }

    @Test
    public void testReset() {
        feed(Arrays.copyOf(GearFitProtocol.frame(GearFitConstants.PORT_HEALTH, payload(100)), 50));
        assertEquals(50, assembler.pendingBytes());

        assembler.reset();
        assertEquals(0, assembler.pendingBytes());
    }
}
