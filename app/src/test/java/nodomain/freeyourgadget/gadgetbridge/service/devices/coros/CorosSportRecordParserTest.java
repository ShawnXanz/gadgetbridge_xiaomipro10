package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

public class CorosSportRecordParserTest {

    private static final long MOBILE_EPOCH = CorosProtocol.MOBILE_EPOCH;
    private static final int KIND_SPORT_INFO = 4;
    private static final int KIND_SERIES = 8;
    private static final int KIND_MARKER = 0x1f;

    // ----- fixture helpers -----

    /** Page marker record: kind 0x1f, body a5 5a .. unit @4. */
    private static void putMarker(final ByteBuffer page, final int unit) {
        page.put(new byte[]{(byte) 0xef, 0x03, (byte) 0xa5, (byte) 0x5a, 0, 5, (byte) unit, 1, 0, 0, 0, 4, 0, 0, 0, 0});
    }

    /** Two-byte record header for the given kind (0-31) and length. */
    private static void putHeader(final ByteBuffer page, final int kind, final int length) {
        final int low = (kind & 7) << 1 | 1; // bit0 set: 2-byte header
        final int header = (length & 0xf) << 4 | low | (kind >> 3) << 8 | (length >> 4) << 10;
        page.put((byte) header);
        page.put((byte) (header >> 8));
    }

    private static void putSportInfo(final ByteBuffer page, final int subtype, final byte[] info) {
        putHeader(page, KIND_SPORT_INFO, 1 + info.length);
        page.put((byte) subtype);
        page.put(info);
    }

    private static byte[] hex(final String hex) {
        final byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static byte[] startInfo(final int deviceSecondsSince2014, final int deviceSportType) {
        final ByteBuffer info = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN);
        info.putInt(deviceSecondsSince2014);
        info.putShort((short) 0);          // pool length
        info.position(13);
        info.put((byte) deviceSportType);  // byte 13
        info.position(14);
        info.putShort((short) 0);          // start milliseconds
        return info.array();
    }

    private static byte[] pauseInfo(final int deviceSecondsSince2014) {
        final ByteBuffer info = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN);
        info.putInt(deviceSecondsSince2014);
        info.position(5);
        info.putInt(0);                    // milliseconds
        return info.array();
    }

    private static byte[] resumeInfo(final int deviceSecondsSince2014) {
        final ByteBuffer info = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN);
        info.putInt(deviceSecondsSince2014);
        return info.array();
    }

    private static byte[] summaryInfo(final int distanceCm, final int timerCs, final int caloriesM,
                                      final int avgHr, final int maxHr, final int ascentM) {
        final ByteBuffer info = ByteBuffer.allocate(47).order(ByteOrder.LITTLE_ENDIAN);
        info.putInt(distanceCm);   // 0
        info.putInt(timerCs);      // 4
        info.position(10);
        info.putInt(caloriesM);    // 10
        info.position(22);
        info.put((byte) avgHr);    // 22
        info.put((byte) maxHr);    // 23
        info.put((byte) 0);        // 24: min hr
        info.position(26);
        info.putShort((short) ascentM); // 26
        return info.array();
    }

    /**
     * The strength summary of a real NOMAD session (2026-11-23), bytes straight
     * from the watch's sport-record file. Values confirmed against the official
     * FIT export: 3546.55 s, 385 kcal, HR 108/140/85, 28 °C. Layout: variant
     * 0x01 at 0, timer cs u32 @2, kcal x1000 u32 @8, HR at 14/15/16, temp i8
     * at 17 — two bytes shifted from a run's summary.
     */
    private static final String STRENGTH_SUMMARY_HEX =
        "01005f69050001002ce0050000326c8c551c01"   // variant, timer 354655 cs, kcal 385052, HR, 28 °C
            + "00000000000000"                       // padding
            + "92000000"                             // unknown (146)
            + "92000000"                             // unknown, repeated
            + "000000000000"
            + "ffffffffffff"
            + "000000000000000000000000";

    /**
     * Science summary part 2 of a real run (2025-10-15), bytes straight from the
     * watch. Values confirmed against CorosLink's readTraining: aerobic 52,
     * anaerobic 8, low 42, mid 6, high 12, focus 2, effects 23/15 (x10),
     * recovery 48570 s, seven-day load 60, VO2max 46. Offsets count from the
     * part byte (0x02), exactly as CorosLink does.
     */
    private static final String SCIENCE_PART2_HEX =
        "02340008002a0006000c0002170f6400"           // part 2, loads, focus 2, effects 23/15
            + "000000babd00003c0000"                 // performance 100, recovery 48570, 7-day 60
            + "00000000c800f40101195b37c32ed6006d0001" // recommended load 200..500, vo2 46 at 0x27
            + "0000000000000000000003"
            + "0000";

    @Test
    public void testRejectsFileWithoutMarker() {
        final byte[] file = new byte[CorosSportRecordParser.PAGE_BYTES];
        assertThrows(IllegalArgumentException.class,
            () -> CorosSportRecordParser.walkCorosRecords(file));
    }

    @Test
    public void testWalksMarkerPageAndRecords() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));
        putSportInfo(page, 1, pauseInfo(3700));
        final byte[] file = page.array();
        final List<CorosSportRecordParser.Record> records =
            CorosSportRecordParser.walkCorosRecords(file);
        assertEquals(3, records.size());
        assertEquals(KIND_MARKER, records.get(0).kind());
        assertEquals(KIND_SPORT_INFO, records.get(1).kind());
        assertEquals(KIND_SPORT_INFO, records.get(2).kind());
    }

    // ----- sessions -----

    @Test
    public void testCompleteRunSession() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));      // run
        putSportInfo(page, 1, pauseInfo(3600 + 1800));  // stop 30 min later
        putSportInfo(page, 5, summaryInfo(50_000, 1800_00, 300_000, 150, 175, 120));
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(1, result.sessions.size());
        assertEquals(0, result.incomplete);
        assertEquals(0, result.rejected);
        final CorosSportRecordParser.Session session = result.sessions.get(0);
        assertEquals(3600 + MOBILE_EPOCH, session.startTs);
        assertEquals(3600 + 1800 + MOBILE_EPOCH, session.endTs);
        assertEquals(500, session.distanceM, 0.01);
        assertEquals(1800, session.timerSec, 0.01);
        assertEquals(300, session.calories);
        assertEquals(Integer.valueOf(150), session.avgHr);
        assertEquals(Integer.valueOf(175), session.maxHr);
        assertEquals("coros-" + (3600 + MOBILE_EPOCH) + "-1", session.watchActivityId);
    }

    @Test
    public void testStrengthSummaryMatchesFitExport() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 16));        // strength training
        putSportInfo(page, 1, pauseInfo(3600 + 3546));     // stop 59 min later
        putSportInfo(page, 5, hex(STRENGTH_SUMMARY_HEX));
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(1, result.sessions.size());
        assertEquals(0, result.incomplete);
        assertEquals(0, result.rejected);
        final CorosSportRecordParser.Session session = result.sessions.get(0);
        assertEquals(3600 + MOBILE_EPOCH, session.startTs);
        assertEquals(3600 + 3546 + MOBILE_EPOCH, session.endTs);
        assertEquals(3546, session.endTs - session.startTs);
        // straight from the FIT export of the same workout
        assertEquals(3546.55, session.timerSec, 0.01);
        assertEquals(385, session.calories);
        assertEquals(0.0, session.distanceM, 0.01);      // strength carries no distance
        assertNull(session.avgPower);
        assertNull(session.ascentM);
        assertNull(session.descentM);
        assertEquals(Integer.valueOf(108), session.avgHr);
        assertEquals(Integer.valueOf(140), session.maxHr);
        assertEquals(Integer.valueOf(85), session.minHr);
        assertEquals(Integer.valueOf(28), session.avgTemperature);
        assertEquals("coros-" + (3600 + MOBILE_EPOCH) + "-16", session.watchActivityId);
    }

    @Test
    public void testTrainingFromRealRunScienceRecord() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));
        putSportInfo(page, 1, pauseInfo(3700));
        putSportInfo(page, 5, summaryInfo(10_000, 100_00, 50_000, 120, 140, 30));
        putSportInfo(page, 0x0f, hex(SCIENCE_PART2_HEX));
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(1, result.sessions.size());
        final CorosSportRecordParser.Training training = result.sessions.get(0).training;
        assertNotNull(training);
        // confirmed against CorosLink's readTraining on the same bytes
        assertEquals(52, training.aerobicLoad);
        assertEquals(8, training.anaerobicLoad);
        assertEquals(42, training.lowLoad);
        assertEquals(6, training.midLoad);
        assertEquals(12, training.highLoad);
        assertEquals(60, training.trainingLoad);
        assertEquals(2, training.focus);
        assertEquals(23, training.aerobicEffect);    // 2.3, x10
        assertEquals(15, training.anaerobicEffect);  // 1.5, x10
        assertEquals(48570L, training.recoverySec);
        assertEquals(60, training.sevenDayLoad);
        assertEquals(Integer.valueOf(46), training.vo2max);
    }

    @Test
    public void testSessionWithoutStopIsIncomplete() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));
        // pause, then resume: no stop remains
        putSportInfo(page, 1, pauseInfo(3700));
        putSportInfo(page, 2, resumeInfo(3800));
        putSportInfo(page, 5, summaryInfo(10_000, 100_00, 50_000, 120, 140, 30));
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(0, result.sessions.size());
        assertEquals(1, result.incomplete);
    }

    @Test
    public void testImplausibleStopIsRejected() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));
        // a stop years after the start: a damaged time stamp, not an activity
        putSportInfo(page, 1, pauseInfo(3600 + 8 * 86_400 * 365));
        putSportInfo(page, 5, summaryInfo(10_000, 100_00, 50_000, 120, 140, 30));
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(0, result.sessions.size());
        assertEquals(1, result.rejected);
    }

    @Test
    public void testSeriesAndWorkoutAreCountedNotDecoded() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));
        putSportInfo(page, 1, pauseInfo(3700));
        putSportInfo(page, 5, summaryInfo(10_000, 100_00, 50_000, 120, 140, 30));
        // one series record, body just needs to be non-empty
        putHeader(page, KIND_SERIES, 16);
        page.put(new byte[16]);
        // one workout part, info: [part number][bytes]
        putSportInfo(page, 0x0e, new byte[]{0, 1, 2, 3});
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(1, result.sessions.size());
        assertEquals(1, result.sessions.get(0).seriesRecords);
        assertEquals(1, result.sessions.get(0).workoutRecords);
    }

    @Test
    public void testActiveWindowsFollowPauses() {
        final ByteBuffer page = ByteBuffer.allocate(CorosSportRecordParser.PAGE_BYTES);
        putMarker(page, 1);
        putSportInfo(page, 0, startInfo(3600, 1));        // start
        putSportInfo(page, 1, pauseInfo(3700));           // pause at 3600+100
        putSportInfo(page, 2, resumeInfo(3720));          // resume at 3600+120
        putSportInfo(page, 1, pauseInfo(3800));           // stop at 3600+200
        putSportInfo(page, 5, summaryInfo(10_000, 200_00, 50_000, 120, 140, 30));
        final CorosSportRecordParser.ParseResult result =
            CorosSportRecordParser.parse(page.array());
        assertEquals(1, result.sessions.size());
        final List<long[]> windows = result.sessions.get(0).activeWindows;
        assertEquals(2, windows.size());
        assertEquals(3600 + MOBILE_EPOCH, windows.get(0)[0]);
        assertEquals(3600 + 100 + MOBILE_EPOCH, windows.get(0)[1]);
        assertEquals(3600 + 121 + MOBILE_EPOCH, windows.get(1)[0]);
        assertEquals(3600 + 200 + MOBILE_EPOCH, windows.get(1)[1]);
    }
}
