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

import android.content.SharedPreferences;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Durable record of workouts imported from the watch's sport-record file. The file is
 * append-only and never consumed, and its whole history is re-parsed on every fetch, so
 * deleting a workout in Gadgetbridge would otherwise be undone by the next fetch. A start
 * timestamp here means "imported once, never import again" — the watch's own copy is left
 * untouched.
 * <p>
 * The pref key is versioned: bumping it forces a one-time re-import of everything.
 */
public class CorosImportFilter {
    /** Start timestamps of sessions imported at least once. */
    private static final String PREF_IMPORTED = "coros_imported_workouts_v8";

    private final Set<Long> importedStarts = new HashSet<>();

    public static CorosImportFilter fromPrefs(final SharedPreferences prefs) {
        final CorosImportFilter filter = new CorosImportFilter();
        final Set<String> strings = prefs.getStringSet(PREF_IMPORTED, null);
        if (strings != null) {
            for (final String value : strings) {
                try {
                    filter.importedStarts.add(Long.parseLong(value));
                } catch (final NumberFormatException ignored) {
                    // a corrupted entry is simply dropped
                }
            }
        }
        return filter;
    }

    public void persist(final SharedPreferences prefs) {
        final Set<String> strings = new HashSet<>(importedStarts.size());
        for (final long value : importedStarts) {
            strings.add(Long.toString(value));
        }
        prefs.edit().putStringSet(PREF_IMPORTED, strings).apply();
    }

    /** Whether the session was imported before and must not be imported again. */
    public boolean isImported(final long startTs) {
        return importedStarts.contains(startTs);
    }

    /** Marks the session as imported, once its summary is safely in the database. */
    public void recordImported(final long startTs) {
        importedStarts.add(startTs);
    }

    /** Drops entries the watch's file no longer contains, so the record never grows without bound. */
    public void retainAll(final Collection<Long> presentStartTs) {
        importedStarts.retainAll(presentStartTs);
    }

    public Set<Long> getImportedStarts() {
        return new HashSet<>(importedStarts);
    }
}
