package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * The first two pages of a real NOMAD (V 3.2208) sport-record dump. The pages
 * hold the block markers, a workout's start (outdoor run) and its plan parts,
 * but the activity's stop is further down the file, so parse() reports it as
 * incomplete — this test pins the walker against real watch bytes.
 */
public class CorosSportRecordParserRealFileTest {

    private static final long MOBILE_EPOCH = CorosProtocol.MOBILE_EPOCH;
    private static final int KIND_SPORT_INFO = 4;
    private static final int KIND_MARKER = 0x1f;


    /**
     * The resource holds one 0xNN hex byte per token; HexToBinaryInputStream is
     * package-private in the test package and FileUtils.readAll caps at 24 KB,
     * so the tokens are read and parsed here.
     */
    private static byte[] firstPages() throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream(2 * CorosSportRecordParser.PAGE_BYTES);
        try (InputStream in = CorosSportRecordParserRealFileTest.class
            .getClassLoader().getResourceAsStream("CorosNomadSportRecordFirstPages.txt")) {
            assertTrue(in != null);
            final StringBuilder token = new StringBuilder(4);
            int read;
            while ((read = in.read()) != -1) {
                final char c = (char) read;
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                    if (token.length() > 0) {
                        out.write(Integer.decode(token.toString()) & 0xff);
                        token.setLength(0);
                    }
                    continue;
                }
                token.append(c);
            }
            if (token.length() > 0) {
                out.write(Integer.decode(token.toString()) & 0xff);
            }
        }
        return out.toByteArray();
    }

    @Test
    public void testWalksRealPages() throws IOException {
        final byte[] file = firstPages();
        assertEquals(2 * CorosSportRecordParser.PAGE_BYTES, file.length);

        final List<CorosSportRecordParser.Record> records =
            CorosSportRecordParser.walkCorosRecords(file);
        // every page begins with its own block marker
        assertEquals(2, records.stream().filter(r -> r.kind() == KIND_MARKER).count());
        // the pages hold sport info records (start, workout plan parts, unknown kinds)
        assertTrue(records.stream().anyMatch(r -> r.kind() == KIND_SPORT_INFO));
    }

    @Test
    public void testRealStartRecord() throws IOException {
        final byte[] file = firstPages();

        // Both activities on these pages carry a pause (their stop) and a
        // summary, so both decode: the 0x162C40DB run and the 0x162C5428 one.
        final CorosSportRecordParser.ParseResult result = CorosSportRecordParser.parse(file);
        assertEquals(2, result.sessions.size());
        assertEquals(0, result.rejected);

        final CorosSportRecordParser.Session first = result.sessions.get(0);
        assertEquals(MOBILE_EPOCH + 0x162C40DB, first.startTs);
        assertEquals(0, first.deviceSportType); // outdoor run
        // stop = the pause twelve seconds after the start
        assertEquals(MOBILE_EPOCH + 0x162C40E7, first.endTs);
        assertEquals("coros-" + (MOBILE_EPOCH + 0x162C40DB) + "-0", first.watchActivityId);

        final CorosSportRecordParser.Session second = result.sessions.get(1);
        assertEquals(MOBILE_EPOCH + 0x162C5428, second.startTs);

        // the raw walk exposes the same start record of the first run
        final List<CorosSportRecordParser.Record> records =
            CorosSportRecordParser.walkCorosRecords(file);
        boolean found = false;
        for (final CorosSportRecordParser.Record record : records) {
            if (record.kind() != KIND_SPORT_INFO || record.body().length < 15) {
                continue;
            }
            final int subtype = record.body()[0] & 0xff;
            final long ts = (record.body()[1] & 0xffL)
                | (record.body()[2] & 0xffL) << 8
                | (record.body()[3] & 0xffL) << 16
                | (record.body()[4] & 0xffL) << 24;
            // sport type sits at info byte 13, i.e. body byte 14 (after the subtype)
            final int deviceSportType = record.body()[14] & 0xff;
            if (subtype == 0 && ts + MOBILE_EPOCH == MOBILE_EPOCH + 0x162C40DB
                && deviceSportType == 0) {
                found = true;
                break;
            }
        }
        assertTrue("the dump's run start record was not found", found);
    }
}
