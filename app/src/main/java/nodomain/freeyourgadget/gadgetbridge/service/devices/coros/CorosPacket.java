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

/** A complete incoming control packet, with its checksum removed from the payload. */
final class CorosPacket {
    private static final int MAX_PAYLOAD = 4096;
    private static final int MAX_FRAMES = 32;
    private final int opcode;
    private final byte[] payload;

    private CorosPacket(final int opcode, final byte[] payload) {
        this.opcode = opcode;
        this.payload = payload;
    }

    static final class Assembler {
        private int expectedOpcode = -1;
        private int remaining = -1;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        /**
         * @return the complete packet, or null if more frames are needed.
         * @throws IllegalArgumentException on protocol violations (desync, overflow,
         *                                  opcode mismatch, bad checksum); the assembler resets itself.
         */
        CorosPacket offer(final byte[] frame) {
            try {
                if (frame == null) {
                    throw new IllegalArgumentException("Frame is empty");
                }
                if (frame.length < 3) {
                    throw new IllegalArgumentException("Packet is too short");
                }
                final int opcode = frame[0] & 0xff;
                final int remaining = frame[1] & 0xff;

                if (this.remaining == -1) {
                    if (remaining >= MAX_FRAMES) {
                        throw new IllegalArgumentException("Too many frames");
                    }
                    expectedOpcode = opcode;
                } else {
                    validateContinuity(opcode, remaining);
                }

                final boolean last = remaining == 0;
                final int end = last ? frame.length - 1 : frame.length;
                buffer.write(frame, 2, end - 2);

                if (buffer.size() > MAX_PAYLOAD) {
                    throw new IllegalArgumentException("Packet is too large");
                }

                if (!last) {
                    this.remaining = remaining;
                    return null;
                }

                final byte[] assembled = buffer.toByteArray();
                final int checksum = frame[frame.length - 1] & 0xff;
                reset();
                if (CorosProtocol.checksumOf(assembled) != checksum) {
                    throw new IllegalArgumentException("Invalid checksum");
                }
                return new CorosPacket(opcode, assembled);
            } catch (final IllegalArgumentException e) {
                reset();
                throw e;
            }
        }

        private void validateContinuity(final int opcode, final int remaining) {
            if (opcode != expectedOpcode) {
                throw new IllegalArgumentException("Opcode changed mid-message");
            }
            if (remaining != this.remaining - 1) {
                throw new IllegalArgumentException("Frame sequence desync");
            }
        }

        void reset() {
            expectedOpcode = -1;
            remaining = -1;
            buffer.reset();
        }
    }

    int getOpcode() {
        return opcode;
    }

    byte[] getPayload() {
        return payload.clone();
    }

    int getPayloadLength() {
        return payload.length;
    }
}
