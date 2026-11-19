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
 * The watch's route library, as reported by the 0xAA control command with the payload [0]:
 * [table 0][capacity][count][entry size 13][0][0], then one 13-byte entry per route
 * (slot, track id u64 LE, CRC-16 of the file's body, revision u16).
 * <p>
 * Confirmed 1:1 on the NOMAD on 2026-12-14 (100 slots, 12 entries in slots 0..11). The reply
 * carries whole sections, so anything after the last entry is ignored.
 */
final class CorosRouteInventory {
    /** The library inventory command; the payload names the table, 0 is the routes. */
    static final int COMMAND = 0xaa;
    static final int ROUTE_TABLE = 0;
    static final int ENTRY_BYTES = 13;

    final int capacity;
    final List<Entry> entries;

    private CorosRouteInventory(final int capacity, final List<Entry> entries) {
        this.capacity = capacity;
        this.entries = entries;
    }

    static CorosRouteInventory decode(final byte[] payload) {
        if (payload == null || payload.length < 6) {
            throw new IllegalArgumentException("The watch returned an empty route inventory");
        }
        final int capacity = payload[1] & 0xff;
        final int count = payload[2] & 0xff;
        final int entryBytes = payload[3] & 0xff;
        if ((payload[0] & 0xff) != ROUTE_TABLE || capacity == 0 || count > capacity
            || entryBytes != ENTRY_BYTES || payload.length < 6 + count * ENTRY_BYTES) {
            throw new IllegalArgumentException("The watch returned an unsupported route inventory");
        }
        final List<Entry> entries = new ArrayList<>();
        final boolean[] used = new boolean[capacity];
        for (int i = 0; i < count; i++) {
            final int at = 6 + i * ENTRY_BYTES;
            final int slot = payload[at] & 0xff;
            if (slot >= capacity) {
                throw new IllegalArgumentException("The watch returned an invalid route slot");
            }
            if (used[slot]) {
                throw new IllegalArgumentException("The watch returned a repeated route slot");
            }
            used[slot] = true;
            entries.add(new Entry(slot, readUInt64(payload, at + 1), readUInt16(payload, at + 9),
                readUInt16(payload, at + 11)));
        }
        return new CorosRouteInventory(capacity, entries);
    }

    /** The slot the route already occupies, the first free one, or an error when the library is full. */
    int slotFor(final long trackId) {
        for (final Entry entry : entries) {
            if (entry.trackId == trackId) {
                return entry.slot;
            }
        }
        final boolean[] used = new boolean[capacity];
        for (final Entry entry : entries) {
            used[entry.slot] = true;
        }
        for (int slot = 0; slot < capacity; slot++) {
            if (!used[slot]) {
                return slot;
            }
        }
        throw new IllegalStateException("The watch's route library is full");
    }

    /** The entry of this route when the watch already holds it with the same content. */
    Entry find(final long trackId, final int crc16) {
        for (final Entry entry : entries) {
            if (entry.trackId == trackId && entry.crc16 == crc16) {
                return entry;
            }
        }
        return null;
    }

    private static int readUInt16(final byte[] data, final int offset) {
        return (data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8);
    }

    private static long readUInt64(final byte[] data, final int offset) {
        long value = 0;
        for (int i = 7; i >= 0; i--) {
            value = (value << 8) | (data[offset + i] & 0xffL);
        }
        return value;
    }

    /** One route the watch holds. */
    static final class Entry {
        final int slot;
        final long trackId;
        final int crc16;
        final int revision;

        Entry(final int slot, final long trackId, final int crc16, final int revision) {
            this.slot = slot;
            this.trackId = trackId;
            this.crc16 = crc16;
            this.revision = revision;
        }
    }
}
