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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec;

/**
 * The watch's weather file (SendFile id 80, "SEND_WEATHER_24H" in the official app).
 * <p>
 * Section-per-entry form: a 6-byte header (kind u8, index u8, protobuf length u16 LE, 0 u16)
 * followed by a protobuf. Kind 0 (index 0) is one {@code WeatherForecastUI} without hourly or
 * daily entries (current conditions, provider, sent-at, place, refresh interval, expiry);
 * kind 1 is one daily {@code WeatherUI} per index (0..13); kind 2 one hourly {@code WeatherUI}
 * per index.
 * <p>
 * Units are the watch's: temperatures in tenths of a degree Celsius, humidity in tenths of a
 * percent, wind speed in tenths of km/h, condition codes from Apple's table (the watch's icon
 * set), pressure in pascals as a signed (zigzag) varint. The layout follows CorosLink (MIT,
 * electron/corosWatchWeather.ts and corosWeatherDecode.ts), recovered from the COROS app's
 * weatherStruct; verified on the NOMAD on 2026-12-14 (3214 B file, 0x78 ack in 294 ms).
 * <p>
 * The watch takes up to 8 KiB, but the file is kept inside one 4 KiB SendFile block so a failed
 * send never leaves a transfer half done. 96 hours with "feels like" plus 14 days is about
 * 4.1 KiB with positive temperatures and 5.9 KiB below zero (negative temperatures are 10-byte
 * varints), so the "feels like" range and then the furthest hours are dropped.
 */
final class CorosWeatherFile {
    /** SendFile id of the weather file. */
    static final int FILE_ID = 80;
    /** One SendFile block; the file is kept inside it where possible. */
    static final int BLOCK_BYTES = 4096;
    /** The largest weather file the watch takes. */
    static final int MAX_FILE_BYTES = 8192;
    static final int HOURS = 96;
    static final int DAYS = 14;
    /** Hours before the one under way, sent with pressure only (the barometer chart starts 6 h back). */
    static final int PAST_HOURS = 6;
    /** Set explicitly, as COROS does: how often the watch asks again and how long the forecast stays valid. */
    static final int BSP_QUERY_INTERVAL = 3600;
    static final int WEATHER_EXPIRE = 72 * 3600;
    /** ProviderEnum APPLE: the watch's icon table is Apple Weather codes. */
    static final int PROVIDER_APPLE = 3;
    /** weather_type COROS sends for the past hours. */
    static final int NO_WEATHER_TYPE = 255;
    /** The daily decoder takes an hour off obs_timestamp, so a day is sent as its midnight + 1 h. */
    static final int DAY_TIMESTAMP_OFFSET = 3600;
    /** The watch's city field, in UTF-8 bytes. */
    static final int MAX_CITY_BYTES = 40;

    private static final int SECTION_FORECAST = 0;
    private static final int SECTION_DAY = 1;
    private static final int SECTION_HOUR = 2;
    private static final Logger LOG = LoggerFactory.getLogger(CorosWeatherFile.class);

    private CorosWeatherFile() {
    }

    /** The HF file for the given weather, or null when it cannot fit the watch's limit. */
    static byte[] encode(final WeatherSpec spec) {
        return encode(spec, System.currentTimeMillis() / 1000L);
    }

    static byte[] encode(final WeatherSpec spec, final long nowSeconds) {
        if (spec == null) {
            return null;
        }
        final int past = pastHours(spec, nowSeconds).size();
        int hours = Math.min(countFutureHours(spec, nowSeconds), HOURS - past);
        int feelsLike = hours;
        byte[] file = hf(body(spec, hours, feelsLike, nowSeconds));
        // Shrink the "feels like" range first, then the furthest hours.
        for (final int candidate : new int[]{48, 24}) {
            if (file.length <= BLOCK_BYTES) {
                break;
            }
            feelsLike = candidate;
            file = hf(body(spec, hours, feelsLike, nowSeconds));
        }
        while (file.length > BLOCK_BYTES && hours > 24) {
            hours--;
            file = hf(body(spec, hours, feelsLike, nowSeconds));
        }
        if (file.length > MAX_FILE_BYTES) {
            return null;
        }
        LOG.info("COROS weather file: {} bytes, {} hours ({} past), feels like for {} hours",
            file.length, hours, past, feelsLike);
        return file;
    }

    /**
     * The HF container: "HF", not compressed, the file id, then the body with the body CRC and the
     * header CRC (both CRC-16/CCITT-FALSE, as every other file the watch takes).
     */
    static byte[] hf(final byte[] body) {
        final byte[] file = new byte[16 + body.length];
        file[0] = 'H';
        file[1] = 'F';
        file[2] = 0;
        file[3] = (byte) FILE_ID;
        writeUInt32(file, 4, 0);
        writeUInt32(file, 8, body.length);
        writeUInt16(file, 12, CorosProtocol.crc16CcitFalse(body));
        writeUInt16(file, 14, CorosProtocol.crc16CcitFalse(Arrays.copyOfRange(file, 0, 14)));
        System.arraycopy(body, 0, file, 16, body.length);
        return file;
    }

    /** The weatherStruct: the header section, the days, the past hours and the hours ahead. */
    static byte[] body(final WeatherSpec spec, final int hours, final int feelsLikeHours, final long nowSeconds) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final boolean airQuality = spec.getAirQuality() != null;
        // Air quality is passed through as Gadgetbridge received it: the COROS app's scale is
        // unknown, so this is a named provider plus our own value.
        final int aqi = airQuality ? (int) clamp(spec.getAirQuality().getAqi(), 0, 999) : 0;

        final ByteArrayOutputStream head = new ByteArrayOutputStream();
        delimited(head, 1, weatherUI(current(spec, nowSeconds), true, airQuality, aqi));
        field(head, 4, PROVIDER_APPLE);
        if (airQuality) {
            field(head, 5, PROVIDER_APPLE);
        }
        field(head, 6, nowSeconds);
        zigzag(head, 8, Math.round(spec.getLatitude() * 1e7));
        zigzag(head, 9, Math.round(spec.getLongitude() * 1e7));
        delimited(head, 10, city(spec.getLocation()));
        field(head, 11, BSP_QUERY_INTERVAL);
        field(head, 12, WEATHER_EXPIRE);
        append(out, section(SECTION_FORECAST, 0, head.toByteArray()));

        // Day 0 is today: todayMin/todayMax plus the current condition; the forecast list starts
        // with tomorrow.
        int day = 0;
        append(out, section(SECTION_DAY, day++, dayEntry(spec.todayAsDaily(), dayTimestamp(nowSeconds, 0))));
        for (final WeatherSpec.Daily forecast : spec.getForecasts()) {
            if (day >= DAYS) {
                break;
            }
            append(out, section(SECTION_DAY, day, dayEntry(forecast, dayTimestamp(nowSeconds, day))));
            day++;
        }

        int hour = 0;
        for (final WeatherSpec.Hourly past : pastHours(spec, nowSeconds)) {
            append(out, section(SECTION_HOUR, hour++, pastHourEntry(past)));
        }
        boolean first = true;
        for (final WeatherSpec.Hourly ahead : futureHours(spec, nowSeconds, hours)) {
            final Entry entry = entryOf(ahead);
            // The watch shows the entry of the hour under way as "now" until the next hour starts,
            // so that entry carries the current conditions, as the app's own file does. Gadgetbridge
            // has no per-hour "feels like", so only this entry has one.
            if (first && ahead.getTimestamp() <= nowSeconds + 3600) {
                overlay(entry, spec, nowSeconds);
            }
            first = false;
            append(out, section(SECTION_HOUR, hour++, weatherUI(entry, true, airQuality, aqi)));
        }
        return out.toByteArray();
    }

    /** One weatherStruct section: kind, index, protobuf length (LE), 0, then the protobuf. */
    static byte[] section(final int kind, final int index, final byte[] payload) {
        final byte[] section = new byte[6 + payload.length];
        section[0] = (byte) kind;
        section[1] = (byte) index;
        writeUInt16(section, 2, payload.length);
        System.arraycopy(payload, 0, section, 6, payload.length);
        return section;
    }

    /**
     * OpenWeatherMap condition code (what WeatherSpec carries) to the Apple Weather code the
     * watch's icons use. Only conditions that translate 1:1 are mapped; anything else stays 255.
     */
    static int appleWeatherCode(final int openWeatherMap) {
        switch (openWeatherMap) {
            case 800:
                return 0;   // clear
            case 801:
                return 5;   // mostly clear
            case 802:
                return 7;   // partly cloudy
            case 803:
            case 804:
                return 1;   // cloudy
            case 500:
            case 501:
                return 14;  // rain
            case 502:
            case 503:
            case 504:
                return 13;  // heavy rain
            case 520:
            case 521:
            case 531:
                return 15;  // showers
            case 522:
                return 13;  // heavy showers
            case 511:
                return 30;  // freezing rain
            case 600:
            case 601:
                return 25;  // snow
            case 602:
                return 17;  // heavy snow
            case 611:
            case 612:
            case 613:
                return 30;  // sleet
            case 615:
            case 616:
            case 620:
            case 621:
            case 622:
                return 26;  // rain and snow, snow showers
            case 701:
            case 711:
            case 721:
            case 731:
            case 741:
            case 751:
            case 761:
                return 3;   // mist, smoke, haze, dust, fog
            default:
                break;
        }
        if (openWeatherMap >= 200 && openWeatherMap <= 232) {
            return 37;      // thunderstorm
        }
        if (openWeatherMap >= 300 && openWeatherMap <= 321) {
            // shower drizzle gets the shower icon, the rest the drizzle one
            return (openWeatherMap == 313 || openWeatherMap == 314) ? 15 : 12;
        }
        return NO_WEATHER_TYPE;
    }

    /** Kelvin to tenths of a degree Celsius. */
    static long tenthsOfCelsius(final int kelvin) {
        return Math.round((kelvin - 273.15) * 10.0);
    }

    /** A day: condition, minimum, maximum, precipitation chance, timestamp. */
    private static byte[] dayEntry(final WeatherSpec.Daily day, final long timestamp) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, 2, appleWeatherCode(day.getConditionCode()));
        if (day.getMinTemp() > 0) {
            field(out, 9, tenthsOfCelsius(day.getMinTemp()));
        }
        if (day.getMaxTemp() > 0) {
            field(out, 10, tenthsOfCelsius(day.getMaxTemp()));
        }
        field(out, 11, clamp(day.getPrecipProbability(), 0, 100));
        field(out, 14, timestamp);
        return out.toByteArray();
    }

    /** An hour before the one under way: the barometer chart's bar, nothing else. */
    private static byte[] pastHourEntry(final WeatherSpec.Hourly hour) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, 2, NO_WEATHER_TYPE);
        field(out, 14, hour.getTimestamp());
        if (hour.getPressure() > 0) {
            zigzag(out, 16, Math.round(hour.getPressure() * 100f));
        }
        return out.toByteArray();
    }

    /** One WeatherUI in the units the watch reads. */
    private static byte[] weatherUI(final Entry entry, final boolean withFeelsLike,
                                    final boolean airQuality, final int aqi) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        field(out, 2, entry.weatherType);
        if (entry.temperature != null) {
            field(out, 3, tenthsOfCelsius(entry.temperature));
        }
        if (withFeelsLike && entry.feelsLike != null) {
            field(out, 4, tenthsOfCelsius(entry.feelsLike));
        }
        if (entry.humidity != null) {
            field(out, 5, clamp(Math.round(entry.humidity * 10f), 0, 1000));
        }
        if (entry.windDirection >= 0) {
            field(out, 6, windSector(entry.windDirection));
        }
        if (entry.windSpeed != null) {
            field(out, 8, Math.max(0, Math.round(entry.windSpeed * 10f)));
        }
        if (entry.minimum != null) {
            field(out, 9, tenthsOfCelsius(entry.minimum));
        }
        if (entry.maximum != null) {
            field(out, 10, tenthsOfCelsius(entry.maximum));
        }
        if (entry.precipitation != null) {
            field(out, 11, clamp(entry.precipitation, 0, 100));
        }
        if (entry.uvIndex != null) {
            field(out, 12, clamp(Math.round(entry.uvIndex), 0, 30));
        }
        if (airQuality) {
            // 0xffff is what the watch reads as "--" (it keeps the AQI in 16 bits)
            field(out, 13, aqi > 0 ? aqi : 0xFFFF);
        }
        field(out, 14, entry.timestamp);
        if (entry.pressure != null) {
            zigzag(out, 16, Math.round(entry.pressure * 100f));
        }
        return out.toByteArray();
    }

    private static Entry current(final WeatherSpec spec, final long nowSeconds) {
        final Entry entry = new Entry();
        entry.weatherType = appleWeatherCode(spec.getCurrentConditionCode());
        entry.temperature = spec.getCurrentTemp() > 0 ? spec.getCurrentTemp() : null;
        entry.feelsLike = spec.getFeelsLikeTemp() > 0 ? spec.getFeelsLikeTemp() : null;
        entry.humidity = spec.getCurrentHumidity() > 0 ? spec.getCurrentHumidity() : null;
        entry.windDirection = spec.getWindDirection();
        entry.windSpeed = spec.getWindSpeed() > 0 ? spec.getWindSpeed() : null;
        entry.precipitation = spec.getPrecipProbability();
        entry.uvIndex = spec.getUvIndex();
        entry.timestamp = nowSeconds;
        entry.pressure = spec.getPressure() > 0 ? spec.getPressure() : null;
        return entry;
    }

    private static Entry entryOf(final WeatherSpec.Hourly hour) {
        final Entry entry = new Entry();
        entry.weatherType = appleWeatherCode(hour.getConditionCode());
        entry.temperature = hour.getTemp() > 0 ? hour.getTemp() : null;
        entry.humidity = hour.getHumidity() > 0 ? hour.getHumidity() : null;
        entry.windDirection = hour.getWindDirection();
        entry.windSpeed = hour.getWindSpeed() > 0 ? hour.getWindSpeed() : null;
        entry.precipitation = hour.getPrecipProbability();
        entry.uvIndex = hour.getUvIndex();
        entry.timestamp = hour.getTimestamp();
        entry.pressure = hour.getPressure() > 0 ? hour.getPressure() : null;
        return entry;
    }

    /** Puts the current conditions on the entry of the hour under way, keeping that hour's timestamp. */
    private static void overlay(final Entry entry, final WeatherSpec spec, final long nowSeconds) {
        final Entry now = current(spec, nowSeconds);
        entry.weatherType = now.weatherType;
        entry.temperature = now.temperature;
        entry.feelsLike = now.feelsLike;
        entry.humidity = now.humidity;
        entry.windDirection = now.windDirection;
        entry.windSpeed = now.windSpeed;
        entry.precipitation = now.precipitation;
        entry.uvIndex = now.uvIndex;
        entry.pressure = now.pressure;
    }

    /** Compass sector 0..7 (north, north-east ... north-west), where the wind comes from. */
    static int windSector(final int degrees) {
        final int normalized = ((degrees % 360) + 360) % 360;
        return Math.round(normalized / 45f) % 8;
    }

    private static byte[] city(final String location) {
        if (location == null) {
            return new byte[0];
        }
        final byte[] all = location.trim().getBytes(StandardCharsets.UTF_8);
        if (all.length <= MAX_CITY_BYTES) {
            return all;
        }
        int end = MAX_CITY_BYTES;
        while (end > 0 && (all[end] & 0xC0) == 0x80) {
            end--;   // never split a character
        }
        return Arrays.copyOfRange(all, 0, end);
    }

    /** The watch's midnight of the day `daysFromToday` days ahead, plus the hour its decoder takes off. */
    private static long dayTimestamp(final long nowSeconds, final int daysFromToday) {
        final ZoneId zone = ZoneId.systemDefault();
        final LocalDate today = Instant.ofEpochSecond(nowSeconds).atZone(zone).toLocalDate();
        return today.plusDays(daysFromToday).atStartOfDay(zone).toEpochSecond() + DAY_TIMESTAMP_OFFSET;
    }

    /** The first hour the forecast starts at: the hour under way, or the next one. */
    private static long firstHour(final WeatherSpec spec, final long nowSeconds) {
        for (final WeatherSpec.Hourly hour : spec.getHourly()) {
            if (hour.getTimestamp() > nowSeconds - 3600) {
                return hour.getTimestamp();
            }
        }
        return Long.MAX_VALUE;
    }

    private static int countFutureHours(final WeatherSpec spec, final long nowSeconds) {
        final long first = firstHour(spec, nowSeconds);
        int count = 0;
        for (final WeatherSpec.Hourly hour : spec.getHourly()) {
            if (hour.getTimestamp() >= first) {
                count++;
            }
        }
        return count;
    }

    private static List<WeatherSpec.Hourly> futureHours(final WeatherSpec spec, final long nowSeconds, final int limit) {
        final long first = firstHour(spec, nowSeconds);
        final List<WeatherSpec.Hourly> kept = new ArrayList<>();
        for (final WeatherSpec.Hourly hour : spec.getHourly()) {
            if (hour.getTimestamp() < first) {
                continue;
            }
            if (kept.size() >= limit) {
                break;
            }
            kept.add(hour);
        }
        return kept;
    }

    /** Up to {@link #PAST_HOURS} hours before the hour under way that carry a pressure. */
    private static List<WeatherSpec.Hourly> pastHours(final WeatherSpec spec, final long nowSeconds) {
        final long first = firstHour(spec, nowSeconds);
        final List<WeatherSpec.Hourly> past = new ArrayList<>();
        for (final WeatherSpec.Hourly hour : spec.getHourly()) {
            if (hour.getTimestamp() >= first) {
                break;
            }
            if (hour.getPressure() <= 0) {
                continue;
            }
            past.add(hour);
        }
        while (past.size() > PAST_HOURS) {
            past.remove(0);
        }
        return past;
    }

    private static void append(final ByteArrayOutputStream out, final byte[] bytes) {
        out.write(bytes, 0, bytes.length);
    }

    private static void field(final ByteArrayOutputStream out, final int field, final long value) {
        if (value == 0) {
            return;     // proto3: the default value is not written
        }
        writeVarint(out, (long) field << 3);
        writeVarint(out, value);
    }

    private static void zigzag(final ByteArrayOutputStream out, final int field, final long value) {
        if (value == 0) {
            return;
        }
        writeVarint(out, (long) field << 3);
        writeVarint(out, (value << 1) ^ (value >> 63));
    }

    private static void delimited(final ByteArrayOutputStream out, final int field, final byte[] value) {
        writeVarint(out, ((long) field << 3) | 2);
        writeVarint(out, value.length);
        out.write(value, 0, value.length);
    }

    /** A protobuf varint; negative values are 64-bit two's complement, as proto3 writes them. */
    private static void writeVarint(final ByteArrayOutputStream out, long value) {
        while ((value & ~0x7FL) != 0) {
            out.write((int) ((value & 0x7F) | 0x80));
            value >>>= 7;
        }
        out.write((int) (value & 0x7F));
    }

    private static void writeUInt16(final byte[] target, final int offset, final int value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >> 8) & 0xFF);
    }

    private static void writeUInt32(final byte[] target, final int offset, final int value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >> 8) & 0xFF);
        target[offset + 2] = (byte) ((value >> 16) & 0xFF);
        target[offset + 3] = (byte) ((value >> 24) & 0xFF);
    }

    private static long clamp(final long value, final long low, final long high) {
        return Math.max(low, Math.min(high, value));
    }

    /** One WeatherUI before it is written: the same values for the current conditions and the hours. */
    private static final class Entry {
        int weatherType;
        Integer temperature;    // Kelvin, null when unknown
        Integer feelsLike;      // Kelvin
        Integer humidity;       // percent
        int windDirection = -1; // degrees
        Float windSpeed;        // km/h
        Integer minimum;        // Kelvin
        Integer maximum;        // Kelvin
        Integer precipitation;  // percent
        Float uvIndex;
        long timestamp;         // unix seconds
        Float pressure;         // hPa
    }
}
