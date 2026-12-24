/*  Copyright (C) 2023-2024 Frank Ertl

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.withingssteelhr.communication.datastructures;

public class WithingsStructureType {

    public static final short END_OF_TRANSMISSION = 256;
    public static final short PROBE_REPLY = 257;
    public static final short COMMAND_ERROR = 272;
    public static final short PROBE = 298;
    public static final short CHALLENGE = 290;
    public static final short CHALLENGE_RESPONSE = 291;
    public static final short PROBE_OS_VERSION = 2344;
    public static final short TIME = 1281;
    public static final short SCREEN_SETTINGS = 1302;
    public static final short WORKOUT_SCREEN_SETTINGS = 317;
    public static final short BATTERY_STATUS = 1284;
    public static final short USER = 1283;
    public static final short USER_SECRET = 1299;
    public static final short USER_UNIT = 281;
    public static final short ACTIVITY_TARGET = 1297;
    public static final short LOCALE = 289;
    public static final short LIVE_HR = 2369;
    public static final short HR = 2343;
    public static final short ACTIVITY_HR = 2345;
    public static final short ALARM = 1298;
    public static final short ALARM_STATUS = 2329;
    public static final short ALARM_NAME = 1300;
    public static final short STEPS = 2390;
    public static final short IMAGE_META_DATA = 2397;
    public static final short IMAGE_DATA = 2398;
    public static final short ANCS_STATUS = 2346;
    public static final short NOTIFICATION_APP_ID = 2404;
    public static final short GLYPH_ID = 2396;
    public static final short MOVE_HAND = 1292;

    public static final short GET_ACTIVITY_SAMPLES = 1286;
    public static final short ACTIVITY_SAMPLE_TIME = 1537;
    public static final short ACTIVITY_SAMPLE_DURATION = 1538;
    public static final short ACTIVITY_SAMPLE_MOVEMENT = 1539;
    public static final short ACTIVITY_SAMPLE_WALK = 1540;
    public static final short ACTIVITY_SAMPLE_RUN = 1541;
    public static final short ACTIVITY_SAMPLE_SWIM = 1549;
    public static final short ACTIVITY_SAMPLE_SLEEP = 1543;
    // There are two structure types containing information about calories:
    public static final short ACTIVITY_SAMPLE_CALORIES = 1544;
    public static final short ACTIVITY_SAMPLE_CALORIES_2 = 1546;
    // No idea what this is, however it is in the response to requesting activities:
    public static final short ACTIVITY_SAMPLE_UNKNOWN = 1547;
    public static final short STORED_MEASURE_META = 278;
    public static final short STORED_MEASURE_DATA = 279;
    public static final short STORED_MEASURE_DATA_EXTEND = 329;
    public static final short STORED_SIGNAL_META = 323;
    public static final short STORED_SIGNAL_DATA = 324;
    public static final short VASISTAS_TYPE = 1301;
    public static final short STORED_SIGNAL_META_EXTEND = 326;
    public static final short VASISTAS_SPO2 = (short) 0x0995;
    public static final short VASISTAS_AHI = (short) 0x09A0;
    public static final short VASISTAS_RESPIRATORY_RATE = (short) 0x09D9;
    public static final short WORKOUT_TYPE = 2409;
    public static final short LIVE_WORKOUT_START = 2418;
    public static final short LIVE_WORKOUT_END = 2419;
    public static final short LIVE_WORKOUT_PAUSE_STATE = 2439;
    public static final short WORKOUT_GPS_STATE = 321;
    public static final short WORKOUT_SCREEN_LIST = 316;
    public static final short WORKOUT_SCREEN_DATA = 317;

    /** Long-press crown shortcut action (type 0x09A1 = 2465). */
    public static final short SHORTCUT_ACTION = (short) 0x09A1;  // 2465

    /** One entry in the feature-tags-deprecated list (type 0x099C = 2460). */
    public static final short FEATURE_TAG_DEPRECATED = (short) 0x099C;  // 2460

    /** User-ID header preceding feature-tag lists in CMD_FEATURE_TAGS_SET_DEPRECATED_V2 (type 0x0145 = 325). */
    public static final short FEATURE_TAGS_USER_ID = 0x0145;  // 325

    /** Local (on-watch) notification slot configuration (type 0x09A8 = 2472). */
    public static final short LOCAL_NOTIFICATION = (short) 0x09A8;  // 2472

    /**
     * Heart-rate alert threshold entry (type 0x09A5 = 2469), 8-byte payload:
     * <pre>
     *   pad       (uint8)   - always 0x00
     *   direction (uint8)   - 0x01 = HIGH, 0x02 = LOW
     *   enabled   (uint8)   - 0x01 = enabled, 0x00 = disabled
     *   pad       (uint32)  - always 0x00000000
     *   threshold (uint8)   - BPM value
     * </pre>
     */
    public static final short HR_ALERT_THRESHOLD = (short) 0x09A5;  // 2469

    /** Quicklook / glance (raise-to-wake) status (type 0x097A = 2426). */
    public static final short GLANCE_STATUS = (short) 0x097A;  // 2426

    /** Screen luminosity mode + level (type 0x0937 = 2359), 2-byte payload: [mode][level]. */
    public static final short LUMINOSITY_LEVEL = (short) 0x0937;  // 2359

    /** Tracker move-hands status (type 0x09BB = 2491), 1-byte payload: 0=off, 1=on. */
    public static final short TRACKER_MOVE_HANDS = (short) 0x09BB;  // 2491

    /** Tracker wear position (type 0x012F = 303), 1-byte payload: 2=left wrist, 3=right wrist. */
    public static final short TRACKER_WEAR_POS = 303;  // 0x012F

    private WithingsStructureType() {}
}
