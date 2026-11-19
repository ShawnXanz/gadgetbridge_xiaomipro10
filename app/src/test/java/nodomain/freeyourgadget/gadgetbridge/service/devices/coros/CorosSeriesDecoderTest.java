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
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class CorosSeriesDecoderTest {

    private static byte[] hex(final String hex) {
        final byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    /**
     * A real heart-rate series record of a strength training (2026-11-23).
     * Its 240 one-second samples match the official FIT export of the same
     * workout sample for sample (e.g. 87 bpm at 06:04:09 UTC).
     */
    private static final String HEART_RATE_RECORD =
        "250201d87c40180003f0c6350220ccba9e730aa80813269339994c600a2208e084c964c2041000040010044100602288882a003299c00426300198739600888800ccc964d6583211264c0060320150105504984c002720003001";

    /**
     * Real GPS records of a run (2026-11-29): longitude and latitude series,
     * degrees x 1e7 as signed 32-bit. The decoded track matches the run's FIT
     * export to the 7th decimal.
     */
    private static final String LON_RECORD =
        "982801989348181e042adb29bdc3260252d1480020204068e88009aa02037b1292911992023b030bdbba6a5a9a92bab168780079f991e2d24a02";
    private static final String LAT_RECORD =
        "fe2801989348181e0c2a1dd84f1f3874525bdee15fdad3cc46800086090e8c8a0909868300808205090b8d0c8e96222eb63d3fb6a799931517";

    @Test
    public void testHeartRateSeriesMatchesFitExport() {
        final CorosSeriesDecoder.Segment segment = CorosSeriesDecoder.decode(hex(HEART_RATE_RECORD));
        assertEquals(CorosSeriesDecoder.CHANNEL_HEART_RATE, segment.channel());
        assertEquals(0, segment.group());
        assertEquals(1795413848L, segment.startTs());
        assertEquals(1, segment.intervalSec());
        assertEquals(240, segment.values().length);
        // the same second-by-second values the FIT export carries
        final int[] head = {87, 87, 87, 87, 87, 87, 86, 86, 86, 87, 90, 93};
        for (int i = 0; i < head.length; i++) {
            assertEquals("sample " + i, head[i], segment.values()[i]);
        }
        final int[] tail = {96, 96, 97};
        for (int i = 0; i < tail.length; i++) {
            assertEquals("sample " + (segment.values().length - tail.length + i),
                tail[i], segment.values()[segment.values().length - tail.length + i]);
        }
    }

    @Test
    public void testPositionSeriesMatchesFitExport() {
        final CorosSeriesDecoder.Segment lon = CorosSeriesDecoder.decode(hex(LON_RECORD));
        assertEquals(CorosSeriesDecoder.CHANNEL_POSITION, lon.channel());
        assertEquals(0, lon.group());            // group 0 = longitude
        assertEquals(1795943960L, lon.startTs());
        assertEquals(42, lon.values().length);
        // 18.5541761 / 18.5542108 / 18.5542438 degrees, as in the FIT export
        assertEquals(185541761, lon.values()[39]);
        assertEquals(185542108, lon.values()[40]);
        assertEquals(185542438, lon.values()[41]);

        final CorosSeriesDecoder.Segment lat = CorosSeriesDecoder.decode(hex(LAT_RECORD));
        assertEquals(CorosSeriesDecoder.CHANNEL_POSITION, lat.channel());
        assertEquals(1, lat.group());            // group 1 = latitude
        assertEquals(42, lat.values().length);
        // 54.5078275 / 54.5078225 / 54.5078172 degrees, as in the FIT export
        assertEquals(545078275, lat.values()[39]);
        assertEquals(545078225, lat.values()[40]);
        assertEquals(545078172, lat.values()[41]);
    }

    @Test
    public void testChecksumMismatchIsSkipped() {
        final byte[] damaged = hex(HEART_RATE_RECORD);
        damaged[damaged.length - 1] ^= 0x01;
        assertNull(CorosSeriesDecoder.decode(damaged));
    }

    @Test
    public void testRawAbsoluteValues() {
        // mode 3, width 64, size 2 bytes: three raw u16 LE samples.
        final int[] values = CorosSeriesDecoder.decodeDeltaPack(hex("fd0703010002000300"));
        assertEquals(3, values.length);
        assertEquals(1, values[0]);
        assertEquals(2, values[1]);
        assertEquals(3, values[2]);
    }
}
