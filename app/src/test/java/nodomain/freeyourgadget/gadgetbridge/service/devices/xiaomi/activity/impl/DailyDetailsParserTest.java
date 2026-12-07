/*  Copyright (C) 2026 Gadgetbridge contributors

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.
 */
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.impl;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;

public class DailyDetailsParserTest {
    @Test
    public void preservesOnlyMissingPhysiologicalValuesFromEarlierSleepReport() {
        final XiaomiActivitySample existing = sample(1_700_000_000, 61, 94);
        final XiaomiActivitySample missingDailyValues = sample(1_700_000_000, 0, null);
        final XiaomiActivitySample measuredDailyValues = sample(1_700_000_060, 72, 97);
        final XiaomiActivitySample earlierDifferentSample = sample(1_700_000_060, 58, 92);

        final int preserved = DailyDetailsParser.preserveMissingPhysiologicalValues(
                List.of(missingDailyValues, measuredDailyValues),
                List.of(existing, earlierDifferentSample)
        );

        assertEquals(2, preserved);
        assertEquals(61, missingDailyValues.getHeartRate());
        assertEquals(Integer.valueOf(94), missingDailyValues.getSpo2());
        assertEquals(72, measuredDailyValues.getHeartRate());
        assertEquals(Integer.valueOf(97), measuredDailyValues.getSpo2());
    }

    private static XiaomiActivitySample sample(final int timestamp, final int heartRate, final Integer spo2) {
        final XiaomiActivitySample sample = new XiaomiActivitySample();
        sample.setTimestamp(timestamp);
        sample.setHeartRate(heartRate);
        sample.setSpo2(spo2);
        return sample;
    }
}
