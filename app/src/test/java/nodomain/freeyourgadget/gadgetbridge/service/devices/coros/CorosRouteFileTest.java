package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class CorosRouteFileTest {

    /** Where TRK keeps its first page, in 512-byte units. */
    private static final int PAGE_POINTER_OFFSET = 43;
    /** 24-bit fixed point over 360 degrees, for both axes. */
    private static final double POINT_SCALE = 16777216.0;

    /** The entry of a TRK section in the table at 16, found by its type. */
    private static int sectionAt(final byte[] track, final int type) {
        for (int at = 16; at + 8 <= 64; at += 8) {
            if (track[at] == (byte) type) {
                return at;
            }
        }
        throw new IllegalArgumentException("The track has no section " + type);
    }

    private static int sectionOffset(final byte[] track, final int type) {
        return u16At(track, sectionAt(track, type) + 3) * 16;
    }

    private static int sectionBytes(final byte[] track, final int type) {
        return (u16At(track, sectionAt(track, type) + 1) + 1) * 16;
    }

    private static int xOf(final double longitude) {
        return (int) (longitude / 360 * POINT_SCALE);
    }

    private static int yOf(final double latitude) {
        return (int) (latitude / 360 * POINT_SCALE);
    }

    /** One corner of the bounding box: a zero byte and a 24-bit coordinate. */
    private static int cornerAt(final byte[] body, final int offset) {
        assertEquals("a corner starts with a zero byte", 0, body[offset]);
        return (body[offset + 1] & 0xff) | ((body[offset + 2] & 0xff) << 8)
            | ((body[offset + 3] & 0xff) << 16);
    }

    /** A straight line, one point every forty-odd metres. */
    private static List<double[]> routeFixture(final int points) {
        final List<double[]> route = new ArrayList<>();
        for (int i = 0; i < points; i++) {
            route.add(new double[]{54.5 + i * 0.0004, 18.5 + i * 0.0004});
        }
        return route;
    }

    /**
     * A box traced from a point inside it, so that the corners of the bounding box are neither the
     * point the route starts at nor the one it ends at - the watch puts its two markers on those,
     * not on the corners.
     */
    private static List<double[]> boxFixture() {
        final List<double[]> route = new ArrayList<>();
        route.add(new double[]{54.505, 18.505});     // inside the box
        route.add(new double[]{54.495, 18.495});     // its south-west corner
        route.add(new double[]{54.495, 18.515});     // south-east
        route.add(new double[]{54.515, 18.515});     // north-east
        route.add(new double[]{54.515, 18.495});     // north-west
        route.add(new double[]{54.505, 18.500});     // back inside
        return route;
    }

    private static int u16At(final byte[] data, final int offset) {
        return (data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8);
    }

    private static long u32At(final byte[] data, final int offset) {
        return (data[offset] & 0xffL) | ((data[offset + 1] & 0xffL) << 8)
            | ((data[offset + 2] & 0xffL) << 16) | ((data[offset + 3] & 0xffL) << 24);
    }

    private static long u64At(final byte[] data, final int offset) {
        long value = 0;
        for (int i = 7; i >= 0; i--) {
            value = (value << 8) | (data[offset + i] & 0xffL);
        }
        return value;
    }

    private static String routeNameOf(final byte[] body) {
        int end = 45;
        while (end < 45 + 119 && body[end] != 0) {
            end++;
        }
        return new String(body, 45, end - 45, StandardCharsets.UTF_8);
    }

    @Test
    public void testRouteFileIsHtrkWithCrcs() {
        final CorosRouteFile.Result result = CorosRouteFile.encode("Gdynia loop", routeFixture(5), 1797258615L);
        final byte[] file = result.file;
        final byte[] body = Arrays.copyOfRange(file, 16, file.length);

        assertEquals('H', file[0]);
        assertEquals('F', file[1]);
        assertEquals(0, file[2]);
        assertEquals(CorosRouteFile.FILE_ID, file[3]);
        assertEquals(body.length, u32At(file, 8));
        assertEquals(CorosProtocol.crc16CcitFalse(body), u16At(file, 12));
        assertEquals(CorosProtocol.crc16CcitFalse(Arrays.copyOfRange(file, 0, 14)), u16At(file, 14));

        assertEquals('H', body[0]);
        assertEquals('T', body[1]);
        assertEquals('R', body[2]);
        assertEquals('K', body[3]);
        assertEquals(CorosRouteFile.PAGE_BYTES, u32At(body, 5));
        assertEquals(1797258615L, u32At(body, 17));
        assertTrue("the route must have a length", u32At(body, 21) > 0);
        assertEquals("Gdynia loop", routeNameOf(body));
        assertEquals(result.trackId, u64At(body, 165));
        assertEquals(5, result.pointCount);
        assertEquals("the official app leaves these two zero", 0, body[198]);
        assertEquals(0, body[199]);
        assertEquals(2, body[200]);

        final byte[] track = Arrays.copyOfRange(body, CorosRouteFile.PAGE_BYTES,
            CorosRouteFile.PAGE_BYTES + (int) u32At(body, 13));
        assertEquals(CorosProtocol.crc32Mpeg2(track), (int) u32At(body, 9));
        assertEquals('T', track[0]);
        assertEquals('R', track[1]);
        assertEquals('K', track[2]);
    }

    /** The watch takes the two markers on the course from these four words, not from the box. */
    @Test
    public void testRouteStartsAndEndsWhereTheRouteDoes() {
        final List<double[]> points = boxFixture();
        final byte[] file = CorosRouteFile.encode("box", points, 1797258615L).file;
        final byte[] body = Arrays.copyOfRange(file, 16, file.length);

        final int firstX = xOf(points.get(0)[1]);
        final int firstY = yOf(points.get(0)[0]);
        final int lastX = xOf(points.get(points.size() - 1)[1]);
        final int lastY = yOf(points.get(points.size() - 1)[0]);
        assertEquals("the start marker comes from here", firstX, u32At(body, 29));
        assertEquals(firstY, u32At(body, 33));
        assertEquals("and the end marker from here", lastX, u32At(body, 37));
        assertEquals(lastY, u32At(body, 41));

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (final double[] point : points) {
            minX = Math.min(minX, xOf(point[1]));
            maxX = Math.max(maxX, xOf(point[1]));
            minY = Math.min(minY, yOf(point[0]));
            maxY = Math.max(maxY, yOf(point[0]));
        }
        assertEquals("the bounding box, one corner at a time", minX, cornerAt(body, 144));
        assertEquals(minY, cornerAt(body, 148));
        assertEquals(maxX, cornerAt(body, 152));
        assertEquals(maxY, cornerAt(body, 156));

        // the box is not the route's ends: writing the corners here put the markers off the course
        assertNotEquals((long) minX, u32At(body, 29));
        assertNotEquals((long) maxX, u32At(body, 37));
        assertNotEquals((long) maxY, u32At(body, 41));
    }

    /** The list on the watch shows the length it finds in the summary section, so it has to be there. */
    @Test
    public void testRouteSummaryCarriesTheLength() {
        final List<double[]> points = routeFixture(300);
        final byte[] file = CorosRouteFile.encode("Gdynia loop", points, 1797258615L).file;
        final byte[] body = Arrays.copyOfRange(file, 16, file.length);
        final byte[] track = Arrays.copyOfRange(body, CorosRouteFile.PAGE_BYTES,
            CorosRouteFile.PAGE_BYTES + (int) u32At(body, 13));

        assertEquals("the summary is one page", CorosRouteFile.PAGE_BYTES, sectionBytes(track, 2));
        final int summary = sectionOffset(track, 2);
        assertEquals("the same length as the body header", u32At(body, 21), u32At(track, summary));
        assertEquals("the steps the route takes", points.size() - 1, u16At(track, summary + 10));
        assertEquals(points.size() - 1, u16At(track, summary + 12));
        assertEquals(0xff, track[summary + 32] & 0xff);
        assertTrue("the summary follows the page table", sectionOffset(track, 1) < summary);
        assertTrue("and comes before the index", summary < sectionOffset(track, 7));
    }

    /** Every point must come back out of the pages, in order, after the deltas are applied. */
    @Test
    public void testRoutePagesRebuildThePolyline() {
        final List<double[]> points = routeFixture(300);
        final byte[] file = CorosRouteFile.encode("Gdynia loop", points, 1797258615L).file;
        final byte[] body = Arrays.copyOfRange(file, 16, file.length);
        final byte[] track = Arrays.copyOfRange(body, CorosRouteFile.PAGE_BYTES,
            CorosRouteFile.PAGE_BYTES + (int) u32At(body, 13));

        final int metadataOffset = sectionOffset(track, 1);
        final int indexOffset = sectionOffset(track, 7);
        final int dataOffset = u16At(track, PAGE_POINTER_OFFSET) * CorosRouteFile.PAGE_BYTES;
        final int pages = u16At(track, indexOffset + 1);
        assertEquals(0x10, track[metadataOffset] & 0xff);
        assertTrue("300 points must spread over several pages", pages > 1);
        assertTrue("the pages come after the index", dataOffset > indexOffset);

        final List<int[]> rebuilt = new ArrayList<>();
        for (int page = 0; page < pages; page++) {
            int x = (int) u32At(track, indexOffset + 9 + page * 8);
            int y = (int) u32At(track, indexOffset + 13 + page * 8);
            rebuilt.add(new int[]{x, y});
            int at = dataOffset + page * CorosRouteFile.PAGE_BYTES;
            while (true) {
                final int dx = (short) u16At(track, at);
                final int dy = (short) u16At(track, at + 2);
                if (dx == -32768 && dy == -32768) {
                    break;
                }
                x += dx;
                y += dy;
                rebuilt.add(new int[]{x, y});
                at += 4;
            }
        }

        assertEquals(points.size(), rebuilt.size());
        for (int i = 0; i < points.size(); i++) {
            assertEquals("longitude of point " + i, xOf(points.get(i)[1]), rebuilt.get(i)[0]);
            assertEquals("latitude of point " + i, yOf(points.get(i)[0]), rebuilt.get(i)[1]);
        }
    }

    @Test
    public void testRouteNameFitsTheWatch() {
        final String clipped = CorosRouteFile.watchName("Trasa \ud83c\udfc3\u200d\u2642\ufe0f g\u00f3rska ".repeat(12));
        assertTrue(clipped.getBytes(StandardCharsets.UTF_8).length <= CorosRouteFile.NAME_BYTES);
        // a name must still be valid UTF-8: no half of a surrogate pair
        assertEquals(clipped, new String(clipped.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
        assertEquals("Gadgetbridge route", CorosRouteFile.watchName("   "));
        assertEquals("Gdynia loop", CorosRouteFile.watchName("  Gdynia loop  "));
    }
}
