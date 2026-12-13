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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

/**
 * Reassembles Gear Fit frames ({@code port}, 32 bit little endian length, payload) from the raw
 * RFCOMM stream. A single frame, such as a fitness sync, can span many socket reads, and a single
 * read can carry several frames.
 */
public final class GearFitFrameAssembler {
    private static final Logger LOG = LoggerFactory.getLogger(GearFitFrameAssembler.class);

    private static final int INITIAL_CAPACITY = 1024;

    public interface Listener {
        void onFrame(int port, byte[] payload);

        /** Called when the stream can no longer be split into frames. */
        default void onInvalidStream() {
        }
    }

    private byte[] buffer = new byte[INITIAL_CAPACITY];
    private int size = 0;

    public synchronized void reset() {
        buffer = new byte[INITIAL_CAPACITY];
        size = 0;
    }

    /** Bytes received but not yet part of a complete frame. */
    synchronized int pendingBytes() {
        return size;
    }

    public synchronized void feed(final byte[] data, final Listener listener) {
        append(data);

        int offset = 0;
        while (size - offset >= GearFitConstants.FRAME_HEADER_SIZE) {
            final int port = buffer[offset] & 0xFF;
            final int length = (buffer[offset + 1] & 0xFF)
                    | ((buffer[offset + 2] & 0xFF) << 8)
                    | ((buffer[offset + 3] & 0xFF) << 16)
                    | ((buffer[offset + 4] & 0xFF) << 24);

            if (length < 0 || length > GearFitConstants.MAX_PAYLOAD_SIZE) {
                // The header carries no sync marker, so there is no reliable way to find the next
                // frame. RFCOMM is a reliable stream; drop everything rather than dispatch garbage.
                LOG.warn("Invalid Gear Fit frame length {} on port {}, dropping {} buffered bytes",
                        length, port, size - offset);
                size = 0;
                listener.onInvalidStream();
                return;
            }

            final int frameEnd = offset + GearFitConstants.FRAME_HEADER_SIZE + length;
            if (frameEnd > size) {
                break;
            }

            final byte[] payload = Arrays.copyOfRange(buffer,
                    offset + GearFitConstants.FRAME_HEADER_SIZE, frameEnd);
            offset = frameEnd;
            listener.onFrame(port, payload);
        }

        if (offset > 0) {
            System.arraycopy(buffer, offset, buffer, 0, size - offset);
            size -= offset;
        }
    }

    private void append(final byte[] data) {
        final int required = size + data.length;
        if (required > buffer.length) {
            int capacity = buffer.length;
            while (capacity < required) {
                capacity *= 2;
            }
            buffer = Arrays.copyOf(buffer, capacity);
        }
        System.arraycopy(data, 0, buffer, size, data.length);
        size = required;
    }
}
