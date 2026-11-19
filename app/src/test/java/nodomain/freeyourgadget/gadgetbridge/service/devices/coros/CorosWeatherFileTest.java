package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec;

public class CorosWeatherFileTest {

    /** A fixed "now": 2026-12-14 15:30:15 CET, the moment the file was first verified on hardware. */
    private static final long WEATHER_NOW = 1797258615L;

    private static WeatherSpec weatherFixture(final int hours, final int hourStep, final int kelvin) {
        final WeatherSpec spec = new WeatherSpec();
        spec.setTimestamp((int) WEATHER_NOW);
        spec.setLocation("Gdynia");
        spec.setCurrentTemp(kelvin);
        spec.setFeelsLikeTemp(kelvin - 4);
        spec.setTodayMinTemp(kelvin - 3);
        spec.setTodayMaxTemp(kelvin + 2);
        spec.setCurrentConditionCode(804);      // overcast
        spec.setCurrentHumidity(82);
        spec.setWindSpeed(13.9f);
        spec.setWindDirection(290);
        spec.setUvIndex(0.4f);
        spec.setPrecipProbability(5);
        spec.setPressure(1017.2f);
        spec.setLatitude(54.5189f);
        spec.setLongitude(18.5305f);

        final ArrayList<WeatherSpec.Hourly> hourly = new ArrayList<>();
        for (int i = 0; i < hours; i++) {
            final WeatherSpec.Hourly hour = new WeatherSpec.Hourly();
            hour.setTimestamp((int) (WEATHER_NOW + (long) i * hourStep));
            hour.setTemp(kelvin + (i % 5) - 2);
            hour.setConditionCode(804);
            hour.setHumidity(80);
            hour.setWindSpeed(12f);
            hour.setWindDirection(280);
            hour.setPrecipProbability(10);
            hour.setPressure(1015f);
            hourly.add(hour);
        }
        spec.setHourly(hourly);

        final ArrayList<WeatherSpec.Daily> days = new ArrayList<>();
        for (int i = 0; i < 13; i++) {
            final WeatherSpec.Daily day = new WeatherSpec.Daily();
            day.setMinTemp(kelvin - 4);
            day.setMaxTemp(kelvin + 3);
            day.setConditionCode(500);          // light rain
            day.setPrecipProbability(40);
            days.add(day);
        }
        spec.setForecasts(days);
        return spec;
    }

    private static byte[] weatherBody(final byte[] file) {
        return Arrays.copyOfRange(file, 16, file.length);
    }

    /** Walks the weatherStruct sections: kind, index, payload offset, payload length, in file order. */
    private static List<int[]> weatherSections(final byte[] body) {
        final List<int[]> sections = new ArrayList<>();
        int pos = 0;
        while (pos + 6 <= body.length) {
            final int length = (body[pos + 2] & 0xff) | ((body[pos + 3] & 0xff) << 8);
            sections.add(new int[]{body[pos] & 0xff, body[pos + 1] & 0xff, pos + 6, length});
            pos += 6 + length;
        }
        assertEquals("the sections must fill the body exactly", body.length, pos);
        return sections;
    }

    private static long[] weatherVarint(final byte[] message, final int start) {
        long value = 0;
        int shift = 0;
        int pos = start;
        while (true) {
            final int b = message[pos++] & 0xff;
            value |= (long) (b & 0x7f) << shift;
            if (b < 0x80) {
                return new long[]{value, pos};
            }
            shift += 7;
        }
    }

    /** One field of a message: a varint as long, a nested message as bytes, null when absent. */
    private static Object weatherField(final byte[] message, final int wanted) {
        int pos = 0;
        while (pos < message.length) {
            final long[] tag = weatherVarint(message, pos);
            pos = (int) tag[1];
            final int field = (int) (tag[0] >>> 3);
            final int wire = (int) (tag[0] & 7);
            if (wire == 0) {
                final long[] value = weatherVarint(message, pos);
                pos = (int) value[1];
                if (field == wanted) {
                    return value[0];
                }
            } else if (wire == 2) {
                final long[] length = weatherVarint(message, pos);
                pos = (int) length[1];
                final byte[] value = Arrays.copyOfRange(message, pos, pos + (int) length[0]);
                pos += (int) length[0];
                if (field == wanted) {
                    return value;
                }
            } else {
                fail("unexpected wire type " + wire);
                return null;
            }
        }
        return null;
    }

    private static long weatherUnsigned(final byte[] message, final int field) {
        return (Long) weatherField(message, field);
    }

    /** The weather file is an HF container: tag, file id, body length and the two CRC-16s. */
    @Test
    public void testWeatherFileIsHfWithBothCrcs() {
        final byte[] file = CorosWeatherFile.encode(weatherFixture(24, 3600, 275), WEATHER_NOW);
        assertNotNull(file);

        assertEquals('H', file[0]);
        assertEquals('F', file[1]);
        assertEquals(0, file[2]);
        assertEquals(CorosWeatherFile.FILE_ID, file[3]);

        final byte[] body = weatherBody(file);
        assertEquals(body.length, (file[8] & 0xff) | ((file[9] & 0xff) << 8) | ((file[10] & 0xff) << 16));
        assertEquals(CorosProtocol.crc16CcitFalse(body), (file[12] & 0xff) | ((file[13] & 0xff) << 8));
        assertEquals(CorosProtocol.crc16CcitFalse(Arrays.copyOfRange(file, 0, 14)),
            (file[14] & 0xff) | ((file[15] & 0xff) << 8));
    }

    /** The header entry comes first, then today plus the forecast days, then the hours. */
    @Test
    public void testWeatherSectionsCoverDaysThenHours() {
        final List<int[]> sections = weatherSections(weatherBody(
            CorosWeatherFile.encode(weatherFixture(3, 3600, 275), WEATHER_NOW)));

        assertEquals(0, sections.get(0)[0]);
        assertEquals(0, sections.get(0)[1]);
        for (int day = 0; day <= 13; day++) {
            assertEquals(1, sections.get(1 + day)[0]);
            assertEquals(day, sections.get(1 + day)[1]);
        }
        for (int hour = 0; hour < 3; hour++) {
            assertEquals(2, sections.get(15 + hour)[0]);
            assertEquals(hour, sections.get(15 + hour)[1]);
        }
        assertEquals(18, sections.size());
    }

    /** The values the watch reads: tenths of a degree, tenths of a percent, pascals as a signed varint. */
    @Test
    public void testWeatherCurrentEntryUnits() {
        final byte[] body = weatherBody(CorosWeatherFile.encode(weatherFixture(2, 3600, 275), WEATHER_NOW));
        final List<int[]> sections = weatherSections(body);
        final byte[] header = Arrays.copyOfRange(body, sections.get(0)[2], sections.get(0)[2] + sections.get(0)[3]);
        final byte[] current = (byte[]) weatherField(header, 1);

        assertEquals(3, weatherUnsigned(header, 4));                  // provider APPLE
        assertEquals(CorosWeatherFile.BSP_QUERY_INTERVAL, weatherUnsigned(header, 11));
        assertEquals(CorosWeatherFile.WEATHER_EXPIRE, weatherUnsigned(header, 12));

        assertEquals(1, weatherUnsigned(current, 2));                  // 804 overcast -> cloudy
        assertEquals(19, weatherUnsigned(current, 3));                 // 275 K -> 1.9 degrees
        assertEquals(-21, (long) weatherUnsigned(current, 4));          // 271 K -> -2.1 degrees
        assertEquals(820, weatherUnsigned(current, 5));                // 82 % in tenths
        assertEquals(6, weatherUnsigned(current, 6));                  // 290 degrees -> north-west
        assertEquals(139, weatherUnsigned(current, 8));                // 13.9 km/h in tenths
        assertEquals(5, weatherUnsigned(current, 11));                 // precipitation chance
        assertEquals(WEATHER_NOW, weatherUnsigned(current, 14));
        assertEquals(101720, weatherUnsigned(current, 16) >> 1);        // zigzag of the pascals
    }

    /** Days are sent as the watch's midnight plus an hour, one day apart. */
    @Test
    public void testWeatherDayTimestampsAreMidnightPlusAnHour() {
        final byte[] body = weatherBody(CorosWeatherFile.encode(weatherFixture(1, 3600, 275), WEATHER_NOW));
        final List<int[]> sections = weatherSections(body);

        final ZoneId zone = ZoneId.systemDefault();
        final LocalDate today = Instant.ofEpochSecond(WEATHER_NOW).atZone(zone).toLocalDate();

        for (int day = 0; day <= 13; day++) {
            final byte[] payload = Arrays.copyOfRange(body, sections.get(1 + day)[2],
                sections.get(1 + day)[2] + sections.get(1 + day)[3]);
            final long timestamp = weatherUnsigned(payload, 14);

            // A local midnight is not a multiple of 86400 outside UTC (in CET it is 23:00 UTC), so
            // compare against the zone's own midnight instead of arithmetic on the epoch.
            final long midnight = today.plusDays(day).atStartOfDay(zone).toEpochSecond();
            assertEquals("day " + day + " must be its midnight plus an hour",
                midnight + CorosWeatherFile.DAY_TIMESTAMP_OFFSET, timestamp);
            // and it must be that day, whatever the offset does inside the window
            assertEquals(today.plusDays(day),
                Instant.ofEpochSecond(timestamp - CorosWeatherFile.DAY_TIMESTAMP_OFFSET)
                    .atZone(zone).toLocalDate());
        }
    }

    /** 96 winter hours with negative temperatures do not fit one block, so the far hours are dropped. */
    @Test
    public void testWeatherFileStaysInsideOneTransferBlock() {
        final byte[] file = CorosWeatherFile.encode(weatherFixture(96, 3600, 268), WEATHER_NOW);
        assertNotNull(file);
        assertTrue(file.length <= CorosWeatherFile.BLOCK_BYTES);

        final int hours = weatherSections(weatherBody(file)).size() - 1 - CorosWeatherFile.DAYS;
        assertTrue("expected the encoder to drop hours, kept " + hours, hours < 96);
        assertTrue("the far end must keep at least a day", hours >= 24);
    }

    @Test
    public void testAppleWeatherCodes() {
        assertEquals(0, CorosWeatherFile.appleWeatherCode(800));
        assertEquals(5, CorosWeatherFile.appleWeatherCode(801));
        assertEquals(7, CorosWeatherFile.appleWeatherCode(802));
        assertEquals(1, CorosWeatherFile.appleWeatherCode(804));
        assertEquals(3, CorosWeatherFile.appleWeatherCode(741));
        assertEquals(12, CorosWeatherFile.appleWeatherCode(301));
        assertEquals(13, CorosWeatherFile.appleWeatherCode(502));
        assertEquals(14, CorosWeatherFile.appleWeatherCode(500));
        assertEquals(15, CorosWeatherFile.appleWeatherCode(521));
        assertEquals(25, CorosWeatherFile.appleWeatherCode(601));
        assertEquals(17, CorosWeatherFile.appleWeatherCode(602));
        assertEquals(30, CorosWeatherFile.appleWeatherCode(511));
        assertEquals(37, CorosWeatherFile.appleWeatherCode(211));
        assertEquals(255, CorosWeatherFile.appleWeatherCode(781));
        assertEquals(255, CorosWeatherFile.appleWeatherCode(3200));
    }

    @Test
    public void testWindSector() {
        assertEquals(0, CorosWeatherFile.windSector(0));
        assertEquals(1, CorosWeatherFile.windSector(45));
        assertEquals(6, CorosWeatherFile.windSector(290));
        assertEquals(7, CorosWeatherFile.windSector(315));
        assertEquals(0, CorosWeatherFile.windSector(350));
        assertEquals(0, CorosWeatherFile.windSector(360));
    }
}
