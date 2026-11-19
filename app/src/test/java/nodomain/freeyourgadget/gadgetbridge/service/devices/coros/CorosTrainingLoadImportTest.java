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

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.entities.GenericTrainingLoadAcuteSample;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericTrainingLoadChronicSample;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryData;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries;

public class CorosTrainingLoadImportTest {
    /**
     * The science part-2 record of the 2026-12-07 run, byte for byte as the watch
     * wrote it; every value below was validated against the COROS app and cloud
     * (except the workout's own training load, which the app recomputes on its
     * own from the heart-rate stream and shows as 69 while the watch reports 65).
     */
    private static final byte[] RUN_SCIENCE = CorosDailyRecordParserTest.hex(
        "0235000c000600350006000317106457025d0270d2000041002a00130000eb005202011a583bc232d7006e00012d000000c8421a884a40030000");

    /** The run's training record decodes exactly as the watch and app report it. */
    @Test
    public void trainingRecordMatchesTheWatch() {
        final CorosSportRecordParser.Training training = new CorosSportRecordParser.Training(RUN_SCIENCE);
        assertEquals(65, training.trainingLoad);
        assertEquals(23, training.aerobicEffect);
        assertEquals(16, training.anaerobicEffect);
        assertEquals(3, training.focus);
        assertEquals(53872, training.recoverySec);
        assertEquals(65, training.sevenDayLoad);
        assertEquals(42, training.baseFitness);
        assertEquals(19, training.loadImpact);
        assertEquals(45, training.fatigue);
        assertEquals(Integer.valueOf(50), training.vo2max);
    }

    /** The watch's Load Impact becomes the acute sample, Base Fitness the chronic
     *  one, both at the workout's end timestamp in milliseconds. */
    @Test
    public void impactAndBaseFitnessBecomeTheGenericSamples() {
        final GenericTrainingLoadAcuteSample acute = CorosSupport.acuteLoadSampleOf(1796659072L, 19);
        assertEquals(1796659072L * 1000L, acute.getTimestamp());
        assertEquals(19, acute.getValue());

        final GenericTrainingLoadChronicSample chronic = CorosSupport.chronicLoadSampleOf(1796659072L, 42);
        assertEquals(1796659072L * 1000L, chronic.getTimestamp());
        assertEquals(42, chronic.getValue());
    }

    /** The watch's VO2 max becomes the standard summary entry the VO2 max
     *  provider and the widget read: 50 for the reference run. */
    @Test
    public void vo2MaxBecomesTheStandardSummaryEntry() {
        final CorosSportRecordParser.Session session = new CorosSportRecordParser.Session(
            "coros-1796657256-0", 0, 1796657256L, 1796659072L, 1816L, 1816.0, 5020.0, 450,
            152, 171, null, null, null, null, null);
        session.training = new CorosSportRecordParser.Training(RUN_SCIENCE);

        final ActivitySummaryData data = CorosSupport.summaryDataOf(session);

        assertEquals(50.0,
            data.getNumber(ActivitySummaryEntries.MAXIMUM_OXYGEN_UPTAKE, 0).doubleValue(), 0.001);
        assertEquals(65, data.getNumber(ActivitySummaryEntries.TRAINING_LOAD, 0).intValue());
    }
}
