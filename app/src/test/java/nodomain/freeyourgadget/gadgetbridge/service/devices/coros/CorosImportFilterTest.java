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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;

public class CorosImportFilterTest {
    private static final long START = 1795944001L;
    private static final long OTHER_START = 1796030402L;

    @Test
    public void unrecordedSessionIsNotImported() {
        final CorosImportFilter filter = new CorosImportFilter();
        assertFalse(filter.isImported(START));
    }

    @Test
    public void recordedSessionIsImportedOnce() {
        final CorosImportFilter filter = new CorosImportFilter();
        filter.recordImported(START);
        assertTrue(filter.isImported(START));
        // Recording again changes nothing.
        filter.recordImported(START);
        assertEquals(1, filter.getImportedStarts().size());
    }

    @Test
    public void sessionsAreIndependent() {
        final CorosImportFilter filter = new CorosImportFilter();
        filter.recordImported(START);
        assertTrue(filter.isImported(START));
        assertFalse(filter.isImported(OTHER_START));
    }

    @Test
    public void retainAllDropsEntriesTheFileNoLongerContains() {
        final CorosImportFilter filter = new CorosImportFilter();
        filter.recordImported(START);
        filter.recordImported(OTHER_START);
        filter.retainAll(Collections.singleton(START));
        final HashSet<Long> remaining = new HashSet<>(filter.getImportedStarts());
        assertEquals(1, remaining.size());
        assertTrue(remaining.contains(START));
    }
}
