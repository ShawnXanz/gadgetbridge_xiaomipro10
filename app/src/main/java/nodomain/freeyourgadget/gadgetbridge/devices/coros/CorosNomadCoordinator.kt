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
package nodomain.freeyourgadget.gadgetbridge.devices.coros

import android.content.Context
import android.net.Uri
import android.os.Bundle
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.DeviceSettingsSpec
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.ListEntry
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.deviceSettings
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractBLEDeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.ComputedHrvSummarySampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.GenericHrvValueSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.GenericTrainingLoadAcuteSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.GenericTrainingLoadChronicSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.InstallHandler
import nodomain.freeyourgadget.gadgetbridge.devices.WorkoutLoadSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.SampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.TimeSampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.CorosActivitySample
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession
import nodomain.freeyourgadget.gadgetbridge.entities.GenericTrainingLoadAcuteSample
import nodomain.freeyourgadget.gadgetbridge.entities.GenericTrainingLoadChronicSample
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrackProvider
import nodomain.freeyourgadget.gadgetbridge.model.HrvSummarySample
import nodomain.freeyourgadget.gadgetbridge.model.HrvValueSample
import nodomain.freeyourgadget.gadgetbridge.model.WorkoutLoadSample
import nodomain.freeyourgadget.gadgetbridge.service.DeviceSupport
import nodomain.freeyourgadget.gadgetbridge.service.devices.coros.CorosActivityTrackProvider
import nodomain.freeyourgadget.gadgetbridge.service.devices.coros.CorosGpxRouteInstallHandler
import nodomain.freeyourgadget.gadgetbridge.service.devices.coros.CorosSampleProvider
import nodomain.freeyourgadget.gadgetbridge.service.devices.coros.CorosSupport
import java.util.regex.Pattern

class CorosNomadCoordinator : AbstractBLEDeviceCoordinator() {
    override fun getSupportedDeviceName(): Pattern = Pattern.compile("^COROS NOMAD [0-9A-Z]{6}$")

    override fun getManufacturer(): String = "COROS"

    override fun getDeviceNameResource(): Int = R.string.devicetype_coros_nomad

    override fun getDefaultIconResource(): Int = R.drawable.ic_device_miwatch

    override fun getDeviceKind(device: GBDevice): DeviceCoordinator.DeviceKind =
        DeviceCoordinator.DeviceKind.WATCH

    override fun createDeviceSupport(device: GBDevice): DeviceSupport =
        CorosSupport()

    override fun getBondingStyle(): Int = BONDING_STYLE_NONE

    override fun suggestUnbindBeforePair(): Boolean = false

    override fun isExperimental(): Boolean = true

    override fun supportsNotificationVibrationPatterns(device: GBDevice): Boolean = false

    override fun supportsNotificationLedPatterns(device: GBDevice): Boolean = false

    override fun supportsNotificationVibrationRepetitionPatterns(device: GBDevice): Boolean = false

    override fun supportsAppNotifications(device: GBDevice): Boolean = true

    override fun supportsDataFetching(device: GBDevice): Boolean = true

    override fun getActivityTrackProvider(device: GBDevice, context: Context): ActivityTrackProvider =
        CorosActivityTrackProvider(device)

    override fun getDeviceSettings(device: GBDevice): DeviceSettingsSpec = deviceSettings {
        screen(
            key = "screen_do_not_disturb_no_auto",
            title = R.string.mi2_prefs_do_not_disturb,
            icon = R.drawable.ic_block
        ) {
            list(
                key = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_NOAUTO,
                title = R.string.mi2_prefs_do_not_disturb,
                defaultValue = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_OFF,
                entries = listOf(
                    ListEntry.Res(
                        DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_OFF,
                        R.string.off
                    ),
                    ListEntry.Res(
                        DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_SCHEDULED,
                        R.string.mi2_dnd_scheduled
                    ),
                ),
            )
            time(
                key = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_NOAUTO_START,
                title = R.string.mi2_prefs_do_not_disturb_start, defaultValue = "22:00"
            )
            time(
                key = DeviceSettingsPreferenceConst.PREF_DO_NOT_DISTURB_NOAUTO_END,
                title = R.string.mi2_prefs_do_not_disturb_end, defaultValue = "06:00"
            )
        }
    }

    override fun supportsFindDevice(device: GBDevice): Boolean = true

    override fun supportsActivityTracking(device: GBDevice): Boolean = true

    override fun getSampleProvider(device: GBDevice, daoSession: DaoSession): SampleProvider<CorosActivitySample> {
        return CorosSampleProvider(device, daoSession)
    }

    override fun supportsRecordedActivities(device: GBDevice): Boolean = true

    override fun supportsTrainingLoad(device: GBDevice): Boolean = true

    // The watch reports its Load Impact (acute) and Base Fitness (chronic)
    // with each workout's training record.
    override fun supportsTrainingLoadChronic(device: GBDevice): Boolean = true

    override fun getTrainingAcuteLoadSampleProvider(
        device: GBDevice,
        session: DaoSession
    ): TimeSampleProvider<out GenericTrainingLoadAcuteSample>? =
        GenericTrainingLoadAcuteSampleProvider(device, session)

    override fun getTrainingChronicLoadSampleProvider(
        device: GBDevice,
        session: DaoSession
    ): TimeSampleProvider<out GenericTrainingLoadChronicSample>? =
        GenericTrainingLoadChronicSampleProvider(device, session)

    // The generic provider over the summaries' training_load values, as Garmin wires it.
    override fun getWorkoutLoadSampleProvider(
        device: GBDevice,
        session: DaoSession
    ): TimeSampleProvider<out WorkoutLoadSample>? =
        WorkoutLoadSampleProvider(device, session)

    override fun supportsMusicInfo(device: GBDevice): Boolean = true

    // The watch's daily "Calories" come with the activity slots.
    override fun supportsActiveCalories(device: GBDevice): Boolean = true

    override fun supportsVO2Max(device: GBDevice): Boolean = true

    // The watch's nightly HRV readings (RMSSD) come with the daily record.
    override fun supportsHrvMeasurement(device: GBDevice): Boolean = true

    override fun supportsWeather(device: GBDevice): Boolean = true

    override fun getHrvValueSampleProvider(
        device: GBDevice,
        session: DaoSession
    ): TimeSampleProvider<out HrvValueSample> =
        GenericHrvValueSampleProvider(device, session)

    // The daily summary the HRV widget renders, computed from the values.
    override fun getHrvSummarySampleProvider(
        device: GBDevice,
        session: DaoSession
    ): TimeSampleProvider<out HrvSummarySample?>? =
        ComputedHrvSummarySampleProvider(
            getHrvValueSampleProvider(device, session),
            device,
            session
        )

    // GPX routes go in as files (HTRK, 0x14) into the watch's route library.
    override fun supportsFlashing(device: GBDevice): Boolean = true

    override fun findInstallHandler(uri: Uri, options: Bundle, context: Context): InstallHandler? =
        CorosGpxRouteInstallHandler(uri, context).takeIf { it.isValid }

    override fun requiresAuthKey(): Boolean = true

    override fun validateAuthKey(authKey: String): Boolean {
        // base64 of JSON: {"userId":"<numeric>","key":"<PKCS#8 DER base64>","unit":0,"dcs":0}
        return try {
            val json = org.json.JSONObject(
                String(
                    android.util.Base64.decode(authKey.trim(), android.util.Base64.DEFAULT),
                    Charsets.UTF_8
                )
            )
            json.optString("userId").toLong() > 0 &&
                // a PKCS#8 RSA-2048 private key is ~1200 base64 characters
                json.optString("key").length > 500
        } catch (e: Exception) {
            false
        }
    }
}
