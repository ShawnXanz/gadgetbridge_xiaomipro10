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

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.entities.GearFitActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;

public class GearFitSampleMergerTest {
    private static GearFitActivitySample unmeasured() {
        final GearFitActivitySample sample = new GearFitActivitySample();
        sample.setTimestamp(1000);
        sample.setRawKind(ActivitySample.NOT_MEASURED);
        sample.setRawIntensity(ActivitySample.NOT_MEASURED);
        sample.setSteps(ActivitySample.NOT_MEASURED);
        sample.setHeartRate(ActivitySample.NOT_MEASURED);
        sample.setDistanceCm(ActivitySample.NOT_MEASURED);
        sample.setActiveCalories(ActivitySample.NOT_MEASURED);
        return sample;
    }

    private static GearFitActivitySample pedometer() {
        final GearFitActivitySample sample = unmeasured();
        sample.setRawKind(ActivityKind.ACTIVITY.getCode());
        sample.setSteps(42);
        sample.setRawIntensity(42);
        sample.setDistanceCm(3000);
        sample.setActiveCalories(1500);
        return sample;
    }

    @Test
    public void testHeartRateOnlyKeepsStoredSteps() {
        final GearFitActivitySample heartRate = unmeasured();
        heartRate.setHeartRate(70);

        GearFitSampleMerger.merge(heartRate, pedometer());
        GearFitSampleMerger.applyDefaults(heartRate);

        assertEquals(70, heartRate.getHeartRate());
        assertEquals(42, heartRate.getSteps());
        assertEquals(3000, heartRate.getDistanceCm());
        assertEquals(1500, heartRate.getActiveCalories());
        assertEquals(ActivityKind.ACTIVITY.getCode(), heartRate.getRawKind());
    }

    @Test
    public void testNewMeasurementsWin() {
        final GearFitActivitySample stored = pedometer();
        stored.setHeartRate(60);
        final GearFitActivitySample update = pedometer();
        update.setSteps(50);

        GearFitSampleMerger.merge(update, stored);

        assertEquals(50, update.getSteps());
        assertEquals(60, update.getHeartRate());
    }

    @Test
    public void testSleepIsNotReplacedByActivity() {
        final GearFitActivitySample stored = unmeasured();
        stored.setRawKind(ActivityKind.DEEP_SLEEP.getCode());
        stored.setSteps(0);

        final GearFitActivitySample update = pedometer();
        update.setSteps(0);
        GearFitSampleMerger.merge(update, stored);

        assertEquals(ActivityKind.DEEP_SLEEP.getCode(), update.getRawKind());
    }

    @Test
    public void testSleepReplacesActivity() {
        final GearFitActivitySample update = unmeasured();
        update.setRawKind(ActivityKind.LIGHT_SLEEP.getCode());

        GearFitSampleMerger.merge(update, pedometer());

        assertEquals(ActivityKind.LIGHT_SLEEP.getCode(), update.getRawKind());
        assertEquals(42, update.getSteps());
    }

    @Test
    public void testDefaultsForUnmeasuredSample() {
        final GearFitActivitySample heartRate = unmeasured();
        heartRate.setHeartRate(80);

        GearFitSampleMerger.applyDefaults(heartRate);

        assertEquals(ActivityKind.UNKNOWN.getCode(), heartRate.getRawKind());
        assertEquals(0, heartRate.getSteps());
        assertEquals(ActivitySample.NOT_MEASURED, heartRate.getDistanceCm());
    }
}
