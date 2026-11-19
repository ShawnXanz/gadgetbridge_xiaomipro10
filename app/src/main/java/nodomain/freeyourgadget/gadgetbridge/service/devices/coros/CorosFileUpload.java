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

import java.util.ArrayList;
import java.util.List;

/**
 * Sends one file to the watch over SendFile (0x78): the 21-byte block header on the control
 * characteristic, then the block itself as [0x78][sequence][file][chunk] frames on the bulk
 * characteristic, one block at a time and only after the watch acknowledged the one before.
 * <p>
 * Acknowledgements come back on the control characteristic with the same opcode, validated
 * against CorosLink (MIT, native/corebluetooth/main.swift): a single status byte when the watch
 * refuses (2 busy, 3 bad header, 0x14 / 0x2b / 0xfd not accepted now), a frame naming the file
 * when a block is complete, and a frame with the proposed frame size (240) and window (26) when
 * a header is accepted. The watch also runs a short exchange of its own every ~37 s whose
 * acknowledgement names another file; those are reported as {@link Result#ignored}.
 * <p>
 * Verified on the NOMAD on 2026-12-14 (3214 B weather file, ack in 294 ms).
 */
final class CorosFileUpload {
    /** The weather file ("SEND_WEATHER_24H" in the official app). */
    static final int WEATHER_FILE = 80;

    /** The watch proposes this in its header reply and never more, so the negotiated MTU never binds. */
    private static final int MAX_CHUNK_BYTES = 240;
    /** [0x78][sequence][file] in front of every bulk frame. */
    private static final int FRAME_HEADER_BYTES = 3;

    private enum Stage { HEADER, DATA, DONE, FAILED }

    private final int fileId;
    private final byte[] file;
    private final int slot;

    private int offset;
    private int chunkBytes = MAX_CHUNK_BYTES;
    private int window = 1;
    private Stage stage = Stage.HEADER;

    CorosFileUpload(final int fileId, final byte[] file, final int slot) {
        this.fileId = fileId;
        this.file = file;
        this.slot = slot;
    }

    /** The frames that start the transfer: the first block's header. */
    Result begin() {
        return header();
    }

    /** What to do with one 0x78 payload from the watch. */
    Result accept(final byte[] payload) {
        final Result result = new Result();
        if (stage == Stage.DONE || stage == Stage.FAILED) {
            result.ignored = true;
            return result;
        }
        if (payload.length == 0) {
            return fail(result, "empty acknowledgement");
        }
        final int status = payload[0] & 0xff;
        if (payload.length == 1) {
            return fail(result, "the watch refused the file transfer (code " + status + ")");
        }
        if (payload.length == 3 && (payload[2] & 0xff) != fileId) {
            // Another file's exchange: leave the transfer alone.
            result.ignored = true;
            return result;
        }
        final boolean complete = status == 1 && isForThisFile(payload);
        if (stage == Stage.DATA) {
            if (complete) {
                return blockComplete(result);
            }
            return fail(result, "unexpected file acknowledgement " + hex(payload));
        }
        if (complete) {
            // The watch can answer the header with "already have it".
            return blockComplete(result);
        }
        if (payload.length == 6 && status <= 1 && (payload[4] & 0xff) == 1 && (payload[2] & 0xff) >= 20) {
            chunkBytes = payload[2] & 0xff;
            window = Math.max(1, payload[3] & 0xff);
            return sendBlock(result);
        }
        return fail(result, "unexpected file header acknowledgement " + hex(payload));
    }

    boolean isActive() {
        return stage == Stage.HEADER || stage == Stage.DATA;
    }

    boolean isFailed() {
        return stage == Stage.FAILED;
    }

    /** True when the payload names this file: 6-byte payloads carry a flag, 3-byte payloads the id. */
    private boolean isForThisFile(final byte[] payload) {
        if (payload.length == 6) {
            return (payload[4] & 0xff) == 1;
        }
        if (payload.length == 3) {
            return (payload[2] & 0xff) == fileId;
        }
        return false;
    }

    private Result header() {
        final Result result = new Result();
        result.controlFrames.add(CorosProtocol.blockHeader(fileId, block(), offset, file.length, slot));
        stage = Stage.HEADER;
        return result;
    }

    private Result sendBlock(final Result result) {
        final int length = blockLength();
        // The frame size the watch proposes counts the 3-byte frame header.
        final int perFrame = Math.max(1, Math.min(chunkBytes, MAX_CHUNK_BYTES) - FRAME_HEADER_BYTES);
        int sequence = 0;
        for (int sent = 0; sent < length; sent += perFrame) {
            final int size = Math.min(perFrame, length - sent);
            final byte[] frame = new byte[FRAME_HEADER_BYTES + size];
            frame[0] = 0x78;
            frame[1] = (byte) (sequence % window);
            frame[2] = (byte) fileId;
            System.arraycopy(file, offset + sent, frame, FRAME_HEADER_BYTES, size);
            result.bulkFrames.add(frame);
            sequence++;
        }
        stage = Stage.DATA;
        return result;
    }

    private Result blockComplete(final Result result) {
        offset += blockLength();
        if (offset >= file.length) {
            stage = Stage.DONE;
            result.done = true;
            return result;
        }
        final Result next = header();
        result.controlFrames.addAll(next.controlFrames);
        return result;
    }

    private int blockLength() {
        return Math.min(CorosProtocol.FILE_BLOCK_BYTES, file.length - offset);
    }

    private byte[] block() {
        final byte[] block = new byte[blockLength()];
        System.arraycopy(file, offset, block, 0, block.length);
        return block;
    }

    private Result fail(final Result result, final String error) {
        stage = Stage.FAILED;
        result.error = error;
        return result;
    }

    private static String hex(final byte[] bytes) {
        final StringBuilder text = new StringBuilder(bytes.length * 2);
        for (final byte b : bytes) {
            text.append(Character.forDigit((b >> 4) & 0x0f, 16));
            text.append(Character.forDigit(b & 0x0f, 16));
        }
        return text.toString();
    }

    /** The frames a step produced: at most one header, then the block's data frames. */
    static final class Result {
        final List<byte[]> controlFrames = new ArrayList<>();
        final List<byte[]> bulkFrames = new ArrayList<>();
        /** The watch acknowledged something that belongs to another file. */
        boolean ignored;
        /** The whole file was accepted. */
        boolean done;
        /** Why the transfer stopped, null when it did not. */
        String error;

        boolean isEmpty() {
            return controlFrames.isEmpty() && bulkFrames.isEmpty();
        }
    }
}
