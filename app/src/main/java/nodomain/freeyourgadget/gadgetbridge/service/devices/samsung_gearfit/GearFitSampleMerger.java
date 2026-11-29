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

import nodomain.freeyourgadget.gadgetbridge.entities.GearFitActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;

/**
 * Samples are keyed by timestamp and stored with insert-or-replace, while the watch reports steps,
 * heart rate and sleep in separate record lists. A sample built from one of them must not wipe the
 * values another record list, or an earlier sync, already stored for the same minute.
 */
final class GearFitSampleMerger {
    private GearFitSampleMerger() {
    }

    /** Fills every field of {@code target} that is not measured from {@code existing}. */
    static void merge(final GearFitActivitySample target, final GearFitActivitySample existing) {
        if (target.getSteps() == ActivitySample.NOT_MEASURED) {
            target.setSteps(existing.getSteps());
        }
        if (target.getDistanceCm() == ActivitySample.NOT_MEASURED) {
            target.setDistanceCm(existing.getDistanceCm());
        }
        if (target.getActiveCalories() == ActivitySample.NOT_MEASURED) {
            target.setActiveCalories(existing.getActiveCalories());
        }
        if (target.getHeartRate() == ActivitySample.NOT_MEASURED) {
            target.setHeartRate(existing.getHeartRate());
        }
        if (target.getRawIntensity() == ActivitySample.NOT_MEASURED) {
            target.setRawIntensity(existing.getRawIntensity());
        }
        target.setRawKind(mergeKind(target.getRawKind(), existing.getRawKind()));
    }

    /**
     * Sleep wins over the generic activity kind every pedometer record carries, and any measured
     * kind wins over an unknown one.
     */
    static int mergeKind(final int kind, final int existingKind) {
        if (isSleep(kind)) {
            return kind;
        }
        if (isSleep(existingKind)) {
            return existingKind;
        }
        if (kind == ActivitySample.NOT_MEASURED || kind == ActivityKind.UNKNOWN.getCode()) {
            return existingKind;
        }
        return kind;
    }

    /** Defaults for fields that stayed unmeasured after merging, matching what was stored before. */
    static void applyDefaults(final GearFitActivitySample sample) {
        if (sample.getRawKind() == ActivitySample.NOT_MEASURED) {
            sample.setRawKind(ActivityKind.UNKNOWN.getCode());
        }
        if (sample.getSteps() == ActivitySample.NOT_MEASURED) {
            sample.setSteps(0);
        }
    }

    static boolean isSleep(final int kind) {
        return kind != ActivitySample.NOT_MEASURED && ActivityKind.isSleep(ActivityKind.fromCode(kind));
    }
}
