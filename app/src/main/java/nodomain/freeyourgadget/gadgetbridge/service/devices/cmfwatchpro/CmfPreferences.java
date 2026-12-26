/*  Copyright (C) 2024 José Rebelo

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.cmfwatchpro;

import android.content.Context;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.SettingsActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventUpdatePreferences;
import nodomain.freeyourgadget.gadgetbridge.devices.huami.HuamiConst;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityUser;
import nodomain.freeyourgadget.gadgetbridge.model.DistanceUnit;
import nodomain.freeyourgadget.gadgetbridge.model.TemperatureUnit;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

public class CmfPreferences {
    private static final Logger LOG = LoggerFactory.getLogger(CmfPreferences.class);

    private final CmfWatchProSupport mSupport;

    protected CmfPreferences(final CmfWatchProSupport support) {
        this.mSupport = support;
    }

    protected void onSetHeartRateMeasurementInterval(final int seconds) {
        final boolean enabled = seconds == -1;
        LOG.debug("Set HR smart monitoring = {}", enabled);

        final byte[] cmd = new byte[]{0x01, (byte) (enabled ? 0x01 : 0x00)};
        mSupport.sendCommand("set hr monitoring", CmfCommand.HEART_MONITORING_ENABLED_SET, cmd);
    }

    protected void onSendConfiguration(final String config) {
        final TransactionBuilder builder = mSupport.createTransactionBuilder("set config " + config);

        switch (config) {
            case ActivityUser.PREF_USER_STEPS_GOAL:
            case ActivityUser.PREF_USER_DISTANCE_METERS:
            case ActivityUser.PREF_USER_CALORIES_BURNT:
                setGoals(builder);
                break;
            case ActivityUser.PREF_USER_SLEEP_DURATION_MINUTES:
                setSleepGoal(builder);
                break;
            case SettingsActivity.PREF_UNIT_DISTANCE:
            case SettingsActivity.PREF_UNIT_TEMPERATURE:
                setMeasurementSystem(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_LANGUAGE:
                setLanguage(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_TIMEFORMAT:
                setTimeFormat(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_LIFTWRIST_NOSHED:
                setDisplayOnLift(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_LOW_THRESHOLD:
            case DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_HIGH_THRESHOLD:
            case DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_ACTIVE_HIGH_THRESHOLD:
            case DeviceSettingsPreferenceConst.PREF_SPO2_LOW_ALERT_THRESHOLD:
                setHeartAlerts(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_SPO2_ALL_DAY_MONITORING:
                setSpo2MonitoringInterval(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_HEARTRATE_STRESS_MONITORING:
                setStressMonitoringInterval(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_ENABLE:
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_THRESHOLD:
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_START:
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_END:
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_DND:
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_DND_START:
            case DeviceSettingsPreferenceConst.PREF_INACTIVITY_DND_END:
                setStandingReminder(builder);
            case DeviceSettingsPreferenceConst.PREF_HYDRATION_SWITCH:
            case DeviceSettingsPreferenceConst.PREF_HYDRATION_PERIOD:
            case DeviceSettingsPreferenceConst.PREF_HYDRATION_DND:
            case DeviceSettingsPreferenceConst.PREF_HYDRATION_DND_START:
            case DeviceSettingsPreferenceConst.PREF_HYDRATION_DND_END:
                setHydrationReminder(builder);
                break;
            case HuamiConst.PREF_WORKOUT_ACTIVITY_TYPES_SORTABLE:
                setActivityTypes(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_BLUETOOTH_CALLS_ENABLED:
                setCallReminders(builder);
                break;
            case DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB:
            case DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_START:
            case DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_END:
                setDoNotDisturb(builder);
                break;
            default:
                LOG.warn("Unknown config changed: {}", config);
        }

        if (!builder.isEmpty()) {
            builder.queue();
        }
    }

    protected void setGoals(final TransactionBuilder builder) {
        final ActivityUser activityUser = new ActivityUser();

        if (activityUser.getStepsGoal() <= 0) {
            LOG.warn("Invalid steps goal {}", activityUser.getStepsGoal());
            return;
        }

        if (activityUser.getDistanceGoalMeters() <= 0) {
            LOG.warn("Invalid distance goal {}", activityUser.getDistanceGoalMeters());
            return;
        }

        if (activityUser.getCaloriesBurntGoal() <= 0) {
            LOG.warn("Invalid calories goal {}", activityUser.getCaloriesBurntGoal());
            return;
        }

        LOG.debug(
                "Setting goals, steps={}, distance={}, calories={}",
                activityUser.getStepsGoal(),
                activityUser.getDistanceGoalMeters(),
                activityUser.getCaloriesBurntGoal()
        );

        final ByteBuffer buf = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN);

        buf.put((byte) 0); // ?
        buf.put((byte) 0); // ?
        buf.putShort((short) activityUser.getStepsGoal());
        buf.put((byte) 0); // ?
        buf.put((byte) 0); // ?
        buf.putShort((short) activityUser.getDistanceGoalMeters());
        buf.putShort((short) activityUser.getCaloriesBurntGoal());

        mSupport.sendCommand(builder, CmfCommand.GOALS_SET, buf.array());
    }

    /**
     * Sleep goal (0xffff/0x9074): 0x01, followed by the goal in minutes (uint16 little endian).
     * The official app limits it to 770 minutes.
     */
    protected void setSleepGoal(final TransactionBuilder builder) {
        if (!mSupport.getCoordinator().supportsSleepGoal()) {
            return;
        }

        final int sleepGoalMinutes = Math.min(new ActivityUser().getSleepDurationGoal(), 770);
        LOG.debug("Setting sleep goal to {} minutes", sleepGoalMinutes);

        final ByteBuffer buf = ByteBuffer.allocate(3).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) 0x01);
        buf.putShort((short) sleepGoalMinutes);

        mSupport.sendCommand(builder, CmfCommand.SLEEP_GOAL_REQUEST, buf.array());
    }

    protected void setMeasurementSystem(final TransactionBuilder builder) {
        final DistanceUnit distanceUnit = GBApplication.getPrefs().getDistanceUnit();
        final TemperatureUnit temperatureUnit = GBApplication.getPrefs().getTemperatureUnit();

        LOG.debug("Setting measurement system - distance={}, temperature={}", distanceUnit, temperatureUnit);

        final byte distanceByte = (byte) (distanceUnit == DistanceUnit.METRIC ? 0x00 : 0x01);
        mSupport.sendCommand(builder, CmfCommand.UNIT_LENGTH, new byte[]{0x01, distanceByte});

        final byte temperatureByte = (byte) (temperatureUnit == TemperatureUnit.CELSIUS ? 0x00 : 0x01);
        mSupport.sendCommand(builder, CmfCommand.UNIT_TEMPERATURE, new byte[]{0x01, temperatureByte});
    }

    protected void setLanguage(final TransactionBuilder builder) {
        String localeString = mSupport.getDevicePrefs().getString(
                DeviceSettingsPreferenceConst.PREF_LANGUAGE, DeviceSettingsPreferenceConst.PREF_LANGUAGE_AUTO
        );
        if (DeviceSettingsPreferenceConst.PREF_LANGUAGE_AUTO.equals(localeString)) {
            String language = Locale.getDefault().getLanguage();
            String country = Locale.getDefault().getCountry();

            if (nodomain.freeyourgadget.gadgetbridge.util.StringUtils.isNullOrEmpty(country)) {
                // sometimes country is null, no idea why, guess it.
                country = language;
            }
            localeString = (language + "_" + country).toLowerCase(Locale.ROOT);
        }

        String languageCommand = null;
        if (LANGUAGES.containsKey(localeString)) {
            languageCommand = localeString;
        } else {
            // Break down the language code and attempt to find it
            final String[] languageParts = localeString.split("_");
            for (int i = 0; i < languageParts.length; i++) {
                if (LANGUAGES.containsKey(languageParts[0])) {
                    languageCommand = languageParts[0];
                    break;
                }
            }
        }

        if (languageCommand == null) {
            LOG.warn("Unknown language {}", localeString);
            return;
        }

        LOG.info("Set language: {} -> {}", localeString, languageCommand);

        // FIXME watch ignores language?
        mSupport.sendCommand(builder, CmfCommand.LANGUAGE_SET, languageCommand.getBytes());
    }

    protected void setTimeFormat(final TransactionBuilder builder) {
        final String timeFormat = mSupport.getDevicePrefs().getTimeFormat();

        LOG.info("Setting time format to {}", timeFormat);

        final byte timeFormatByte = (byte) (timeFormat.equals("24h") ? 0x00 : 0x01);

        mSupport.sendCommand(builder, CmfCommand.TIME_FORMAT, timeFormatByte);
    }

    protected void setDisplayOnLift(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();

        boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_LIFTWRIST_NOSHED, false);

        mSupport.sendCommand(builder, CmfCommand.WAKE_ON_WRIST_RAISE, (byte) (enabled ? 0x01 : 0x00));
    }

    protected void setHeartAlerts(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();

        final int hrAlertActiveHigh = prefs.getInt(DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_ACTIVE_HIGH_THRESHOLD, 0);
        final int hrAlertHigh = prefs.getInt(DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_HIGH_THRESHOLD, 0);
        final int hrAlertLow = prefs.getInt(DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_LOW_THRESHOLD, 0);
        final int spo2alert = prefs.getInt(DeviceSettingsPreferenceConst.PREF_SPO2_LOW_ALERT_THRESHOLD, 0);

        final ByteBuffer buf;
        if (hrAlertActiveHigh == 0 && hrAlertHigh == 0 && hrAlertLow == 0 && spo2alert == 0) {
            buf = ByteBuffer.allocate(1).order(ByteOrder.BIG_ENDIAN);
            buf.put((byte) 0x00);
        } else {
            buf = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN);
            buf.put((byte) 0x01);
            buf.put((byte) hrAlertLow);
            buf.put((byte) (hrAlertHigh != 0 ? hrAlertHigh : 255));
            buf.put((byte) (hrAlertActiveHigh != 0 ? hrAlertActiveHigh : 255));
            buf.put((byte) spo2alert);
            buf.put((byte) 0x00); // ?
            buf.put((byte) 0x00); // ?
            buf.put((byte) 0x00); // ?
            buf.put((byte) 0x00); // ?
        }

        mSupport.sendCommand(builder, CmfCommand.HEART_MONITORING_ALERTS, buf.array());
    }

    protected void setSpo2MonitoringInterval(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();
        final boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_SPO2_ALL_DAY_MONITORING, false);

        LOG.debug("Set SpO2 monitoring = {}", enabled);

        final byte[] cmd = new byte[]{0x02, (byte) (enabled ? 0x01 : 0x00)};
        mSupport.sendCommand(builder, CmfCommand.HEART_MONITORING_ENABLED_SET, cmd);
    }

    protected void setStressMonitoringInterval(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();
        final boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_HEARTRATE_STRESS_MONITORING, false);

        LOG.debug("Set stress monitoring = {}", enabled);

        final byte[] cmd = new byte[]{0x04, (byte) (enabled ? 0x01 : 0x00)};
        mSupport.sendCommand(builder, CmfCommand.HEART_MONITORING_ENABLED_SET, cmd);
    }

    protected void setStandingReminder(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();
        final boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_INACTIVITY_ENABLE, false);
        final int threshold = prefs.getInt(DeviceSettingsPreferenceConst.PREF_INACTIVITY_THRESHOLD, 60);
        final boolean dnd = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_INACTIVITY_DND, false);
        final Date dndStart = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_INACTIVITY_DND_START, "12:00");
        final Date dndEnd = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_INACTIVITY_DND_END, "14:00");

        final Calendar calendar = GregorianCalendar.getInstance();

        if (threshold < 0 || threshold > 180) {
            LOG.error("Invalid inactivity threshold: {}", threshold);
            return;
        }

        final ByteBuffer buf = ByteBuffer.allocate(11).order(ByteOrder.BIG_ENDIAN);
        buf.put((byte) (enabled ? 0x01 : 0x00));
        buf.putShort((short) threshold);

        if (enabled && dnd) {
            calendar.setTime(dndStart);
            buf.putInt((calendar.get(Calendar.HOUR_OF_DAY) * 3600 + calendar.get(Calendar.MINUTE) * 60));
            calendar.setTime(dndEnd);
            buf.putInt((calendar.get(Calendar.HOUR_OF_DAY) * 3600 + calendar.get(Calendar.MINUTE) * 60));
        } else {
            buf.putInt(0);
            buf.putInt(0);
        }

        mSupport.sendCommand(builder, CmfCommand.STANDING_REMINDER_SET, buf.array());
    }

    protected void setHydrationReminder(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();
        final boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_HYDRATION_SWITCH, false);
        final int threshold = prefs.getInt(DeviceSettingsPreferenceConst.PREF_HYDRATION_PERIOD, 60);
        final boolean dnd = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_HYDRATION_DND, false);
        final Date dndStart = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_HYDRATION_DND_START, "12:00");
        final Date dndEnd = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_HYDRATION_DND_END, "14:00");

        final Calendar calendar = GregorianCalendar.getInstance();

        if (threshold < 0 || threshold > 180) {
            LOG.error("Invalid hydration threshold: {}", threshold);
            return;
        }

        final ByteBuffer buf = ByteBuffer.allocate(11).order(ByteOrder.BIG_ENDIAN);
        buf.put((byte) (enabled ? 0x01 : 0x00));
        buf.putShort((short) threshold);

        if (enabled && dnd) {
            calendar.setTime(dndStart);
            buf.putInt((calendar.get(Calendar.HOUR_OF_DAY) * 3600 + calendar.get(Calendar.MINUTE) * 60));
            calendar.setTime(dndEnd);
            buf.putInt((calendar.get(Calendar.HOUR_OF_DAY) * 3600 + calendar.get(Calendar.MINUTE) * 60));
        } else {
            buf.putInt(0);
            buf.putInt(0);
        }

        mSupport.sendCommand(builder, CmfCommand.WATER_REMINDER_SET, buf.array());
    }

    protected void setCallReminders(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();
        final boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_BLUETOOTH_CALLS_ENABLED, false);

        mSupport.sendCommand(builder, CmfCommand.CALL_REMINDER_REQUEST, new byte[]{0x01, (byte) (enabled ? 0x01 : 0x00)});
    }

    protected void setActivityTypes(final TransactionBuilder builder) {
        final Prefs prefs = mSupport.getDevicePrefs();
        List<String> activityTypes = new ArrayList<>(prefs.getList(HuamiConst.PREF_WORKOUT_ACTIVITY_TYPES_SORTABLE, Collections.emptyList()));

        if (activityTypes.isEmpty()) {
            activityTypes.add(CmfActivityType.OUTDOOR_RUNNING.name().toLowerCase(Locale.ROOT));
            activityTypes.add(CmfActivityType.INDOOR_RUNNING.name().toLowerCase(Locale.ROOT));
        }

        if (activityTypes.size() > 36) {
            LOG.warn("Truncating activity types list to 36");
            activityTypes = activityTypes.subList(0, 36);
        }

        final ByteBuffer buf = ByteBuffer.allocate(activityTypes.size() + 1);
        buf.put((byte) activityTypes.size());

        for (final String activityType : activityTypes) {
            buf.put(CmfActivityType.valueOf(activityType.toUpperCase(Locale.ROOT)).getCode());
        }

        mSupport.sendCommand(builder, CmfCommand.SPORTS_SET, buf.array());
    }

    /**
     * Do not disturb, for watches with schedule support:
     * <ul>
     *     <li>0x0099/0x0001: master switch, 1 byte (0/1)</li>
     *     <li>0xffff/0x90a2: 0x01, alwaysOn, scheduled, startHour, startMinute, endHour, endMinute (the 4 times are uint32 little endian)</li>
     * </ul>
     */
    protected void setDoNotDisturb(final TransactionBuilder builder) {
        if (!mSupport.getCoordinator().supportsDndSchedule()) {
            return;
        }

        final Prefs prefs = mSupport.getDevicePrefs();
        final String mode = prefs.getString(DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB, DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_OFF);
        final Date start = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_START, "22:00");
        final Date end = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_END, "06:00");

        final boolean enabled = !DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_OFF.equals(mode);
        final boolean alwaysOn = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_ALWAYS.equals(mode);
        final boolean scheduled = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_SCHEDULED.equals(mode);

        LOG.debug("Setting do not disturb: mode={} start={} end={}", mode, start, end);

        final Calendar calendar = GregorianCalendar.getInstance();
        final ByteBuffer buf = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) 0x01);
        buf.put((byte) (alwaysOn ? 0x01 : 0x00));
        buf.put((byte) (scheduled ? 0x01 : 0x00));
        calendar.setTime(start);
        buf.putInt(calendar.get(Calendar.HOUR_OF_DAY));
        buf.putInt(calendar.get(Calendar.MINUTE));
        calendar.setTime(end);
        buf.putInt(calendar.get(Calendar.HOUR_OF_DAY));
        buf.putInt(calendar.get(Calendar.MINUTE));

        if (enabled) {
            // Configure the mode first, then enable
            mSupport.sendCommand(builder, CmfCommand.DO_NOT_DISTURB_SCHEDULE_REQUEST, buf.array());
            mSupport.sendCommand(builder, CmfCommand.DO_NOT_DISTURB, (byte) 0x01);
        } else {
            mSupport.sendCommand(builder, CmfCommand.DO_NOT_DISTURB, (byte) 0x00);
            mSupport.sendCommand(builder, CmfCommand.DO_NOT_DISTURB_SCHEDULE_REQUEST, buf.array());
        }
    }

    /**
     * Request the current state of settings that can be changed from the watch itself.
     */
    protected void requestWatchSettings(final TransactionBuilder builder) {
        mSupport.sendCommand(builder, CmfCommand.WAKE_ON_WRIST_RAISE_GET, (byte) 0x00);
        if (mSupport.getCoordinator().supportsDndSchedule()) {
            mSupport.sendCommand(builder, CmfCommand.DO_NOT_DISTURB_GET, (byte) 0x00);
            mSupport.sendCommand(builder, CmfCommand.DO_NOT_DISTURB_SCHEDULE_REQUEST, (byte) 0x00);
        }
    }

    // Last known do not disturb state reported by the watch
    private Boolean dndEnabled = null;
    private Boolean dndAlwaysOn = null;
    private Boolean dndScheduled = null;

    protected boolean onCommand(final CmfCommand cmd, final byte[] payload) {
        switch (cmd) {
            case SLEEP_GOAL_RESPONSE:
                LOG.debug("Got sleep goal response: {}", GB.hexdump(payload));
                return true;
            case WAKE_ON_WRIST_RAISE:
                if (payload.length < 1) {
                    LOG.warn("Unexpected wake on wrist raise payload length {}", payload.length);
                    return true;
                }
                final boolean liftWrist = payload[0] == 0x01;
                LOG.debug("Got wake on wrist raise from watch: {}", liftWrist);
                mSupport.evaluateGBDeviceEvent(new GBDeviceEventUpdatePreferences(
                        DeviceSettingsPreferenceConst.PREF_LIFTWRIST_NOSHED, liftWrist
                ));
                return true;
            case DO_NOT_DISTURB:
                if (payload.length < 1) {
                    LOG.warn("Unexpected do not disturb payload length {}", payload.length);
                    return true;
                }
                dndEnabled = payload[0] == 0x01;
                LOG.debug("Got do not disturb from watch: enabled={}", dndEnabled);
                updateDndPreference(null, null);
                return true;
            case DO_NOT_DISTURB_SCHEDULE_RESPONSE:
                if (payload.length < 19) {
                    // Most likely an ack for a set
                    LOG.debug("Got do not disturb schedule ack: {}", GB.hexdump(payload));
                    return true;
                }
                final ByteBuffer buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
                buf.get(); // ?
                dndAlwaysOn = buf.get() == 0x01;
                dndScheduled = buf.get() == 0x01;
                final int startHour = buf.getInt();
                final int startMinute = buf.getInt();
                final int endHour = buf.getInt();
                final int endMinute = buf.getInt();
                LOG.debug(
                        "Got do not disturb schedule from watch: alwaysOn={} scheduled={} start={}:{} end={}:{}",
                        dndAlwaysOn, dndScheduled, startHour, startMinute, endHour, endMinute
                );
                updateDndPreference(
                        String.format(Locale.ROOT, "%02d:%02d", startHour, startMinute),
                        String.format(Locale.ROOT, "%02d:%02d", endHour, endMinute)
                );
                return true;
        }

        return false;
    }

    private void updateDndPreference(final String start, final String end) {
        final GBDeviceEventUpdatePreferences event = new GBDeviceEventUpdatePreferences();

        if (dndEnabled != null) {
            final String mode;
            if (!dndEnabled) {
                mode = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_OFF;
            } else if (Boolean.TRUE.equals(dndScheduled) && !Boolean.TRUE.equals(dndAlwaysOn)) {
                mode = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_SCHEDULED;
            } else {
                mode = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_ALWAYS;
            }
            event.withPreference(DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB, mode);
        }

        if (start != null && end != null) {
            event.withPreference(DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_START, start);
            event.withPreference(DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_END, end);
        }

        if (!event.preferences.isEmpty()) {
            mSupport.evaluateGBDeviceEvent(event);
        }
    }

    private static final Map<String, String> LANGUAGES = new HashMap<>() {{
        put("ar", "ar_SA");
        put("de", "de_DE");
        put("en", "en_US");
        put("es", "es_ES");
        put("fr", "fr_FR");
        put("hi", "hi_IN");
        put("in", "id_ID");
        put("it", "it_IT");
        put("ja", "ja_JP");
        put("ko", "ko_KO");
        put("zh_cn", "zh_CN");
        put("zh_hk", "zh_HK");
    }};
}
