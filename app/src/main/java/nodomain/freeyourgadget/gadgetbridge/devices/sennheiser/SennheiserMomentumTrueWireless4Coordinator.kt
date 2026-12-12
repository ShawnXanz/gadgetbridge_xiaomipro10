package nodomain.freeyourgadget.gadgetbridge.devices.sennheiser

import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsScreen
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.DeviceSettingsSpec
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.components.enumList
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.components.equalizerPreset
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.deviceSettings
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractBLClassicDeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.devices.cards.QuickControl
import nodomain.freeyourgadget.gadgetbridge.devices.cards.QuickControlOption
import nodomain.freeyourgadget.gadgetbridge.devices.cards.QuickControlToggleGroup
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.BatteryConfig
import nodomain.freeyourgadget.gadgetbridge.service.DeviceSupport
import nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia.SennheiserGaiaSupport
import nodomain.freeyourgadget.gadgetbridge.util.Prefs
import java.util.regex.Pattern

/** Sennheiser MOMENTUM True Wireless 4, controlled with GAIA version 3 over its serial port service. */
class SennheiserMomentumTrueWireless4Coordinator : AbstractBLClassicDeviceCoordinator() {
    override fun getDeviceNameResource(): Int = R.string.devicetype_sennheiser_momentum_true_wireless_4

    override fun getDefaultIconResource(): Int = R.drawable.ic_device_galaxy_buds

    override fun getManufacturer(): String = "Sennheiser"

    override fun getSupportedDeviceName(): Pattern = Pattern.compile("MOMENTUM TW 4")

    override fun getDeviceKind(device: GBDevice): DeviceCoordinator.DeviceKind =
        DeviceCoordinator.DeviceKind.EARBUDS

    override fun getBatteryCount(device: GBDevice): Int = 3

    override fun getBatteryConfig(device: GBDevice): Array<BatteryConfig> = arrayOf(
        BatteryConfig(0, R.drawable.ic_tws_case, R.string.battery_case),
        BatteryConfig(1, R.drawable.ic_buds_pro_left, R.string.left_earbud),
        BatteryConfig(2, R.drawable.ic_buds_pro_right, R.string.right_earbud),
    )

    override fun supportsAppNotifications(device: GBDevice): Boolean = true

    override fun supportsPhoneCalls(device: GBDevice): Boolean = true

    override fun supportsCallControl(device: GBDevice): Boolean = true

    override fun createDeviceSupport(device: GBDevice): DeviceSupport = SennheiserGaiaSupport()

    override fun getQuickControls(device: GBDevice): List<QuickControl> = listOf(
        QuickControlToggleGroup.forPreference(
            key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_NOISE_CONTROL,
            title = R.string.prefs_noise_control,
            icon = R.drawable.ic_noise_control_on,
            defaultValue = SennheiserGaiaNoiseControl.NOISE_CANCELLING.preferenceValue,
            options = SennheiserGaiaNoiseControl.entries.map {
                QuickControlOption(it.preferenceValue, it.shortLabel, it.icon)
            },
        ),
    )

    override fun getDeviceSettings(device: GBDevice): DeviceSettingsSpec = deviceSettings {
        screen(
            key = DeviceSpecificSettingsScreen.SOUND.key,
            title = R.string.pref_header_sound,
            icon = R.drawable.ic_volume_up,
        ) {
            enumList<SennheiserGaiaNoiseControl>(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_NOISE_CONTROL,
                title = R.string.prefs_noise_control,
                icon = R.drawable.ic_noise_control_on,
                defaultValue = SennheiserGaiaNoiseControl.NOISE_CANCELLING,
            )
            // Like the official app: anti-wind only applies to noise cancelling.
            switchSetting(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_ANTI_WIND,
                title = R.string.sennheiser_momentum_3_noise_control_anti_wind,
                summary = R.string.sennheiser_gaia_anti_wind_summary,
                icon = R.drawable.ic_air,
                defaultValue = true,
                visibleWhen = { prefs -> noiseControl(prefs) == SennheiserGaiaNoiseControl.NOISE_CANCELLING },
            )
            // The official app offers five steps.
            seekbar(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL,
                title = R.string.sennheiser_gaia_transparency_level_title,
                icon = R.drawable.ic_hearing,
                min = 0,
                max = SennheiserGaiaSupport.TRANSPARENCY_STEPS - 1,
                defaultValue = 2,
                scale = SennheiserGaiaSupport.TRANSPARENCY_STEP_PERCENT.toDouble(),
                valueFormat = R.string.sennheiser_gaia_percent_format,
                showValue = false,
                // Refreshes the formatted value when the earbuds report another.
                onSharedPreferenceChanged = { },
                visibleWhen = { prefs -> noiseControl(prefs) == SennheiserGaiaNoiseControl.TRANSPARENT_HEARING },
            )
            equalizerPreset(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER,
                defaultValue = SennheiserGaiaEqualizerPreset.NEUTRAL,
            )
            EQUALIZER_BANDS.forEachIndexed { band, (key, title) ->
                seekbar(
                    key = key,
                    title = title,
                    icon = R.drawable.ic_graphic_eq,
                    min = SennheiserGaiaEqualizerPreset.MIN_GAIN,
                    max = SennheiserGaiaEqualizerPreset.MAX_GAIN,
                    defaultValue = 0,
                    scale = 0.1,
                    valueFormat = R.string.sennheiser_gaia_db_format,
                    showValue = false,
                    onSharedPreferenceChanged = { },
                    visibleWhen = { prefs ->
                        SennheiserGaiaEqualizerPreset.fromPreference(
                            prefs.getString(DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER, "")
                        ) == SennheiserGaiaEqualizerPreset.CUSTOM
                    },
                )
            }
            switchSetting(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_BASS_BOOST,
                title = R.string.pref_title_equalizer_bass_boost,
                icon = R.drawable.ic_speaker,
                defaultValue = false,
            )
            switchSetting(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_SMART_PAUSE,
                title = R.string.sennheiser_gaia_smart_pause_title,
                summary = R.string.sennheiser_gaia_smart_pause_summary,
                icon = R.drawable.ic_pause,
                defaultValue = true,
            )
        }
        screen(
            key = DeviceSpecificSettingsScreen.TOUCH_OPTIONS.key,
            title = R.string.prefs_galaxy_touch_options,
            icon = R.drawable.ic_touch,
        ) {
            switchSetting(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_TOUCH_LOCK,
                title = R.string.soundpeats_touch_lock,
                summary = R.string.sennheiser_gaia_touch_lock_summary,
                icon = R.drawable.ic_touch,
                defaultValue = false,
            )
            for ((earbud, title) in listOf(
                SennheiserGaiaTouchGesture.EARBUD_LEFT to R.string.left_earbud,
                SennheiserGaiaTouchGesture.EARBUD_RIGHT to R.string.right_earbud,
            )) {
                category(key = "pref_sennheiser_gaia_touch_category_$earbud", title = title) {
                    for (gesture in SennheiserGaiaTouchGesture.entries.filter { it.earbud == earbud }) {
                        enumList<SennheiserGaiaTouchFunction>(
                            key = gesture.preferenceKey,
                            title = gesture.title,
                            defaultValue = gesture.defaultFunction,
                            filter = { gesture.allows(it) },
                        )
                    }
                }
            }
        }
        screen(
            key = DeviceSpecificSettingsScreen.CALLS_AND_NOTIFICATIONS.key,
            title = R.string.pref_header_calls_and_notifications,
            icon = R.drawable.ic_phone,
            xmlSubScreens = listOf(R.xml.devicesettings_headphones),
        ) {
            enumList<SennheiserGaiaCallTransparency>(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_CALL_TRANSPARENCY,
                title = R.string.sennheiser_gaia_call_transparency_title,
                icon = R.drawable.ic_hearing,
                defaultValue = SennheiserGaiaCallTransparency.LOW,
            )
            switchSetting(
                key = DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_AUTO_ANSWER,
                title = R.string.sennheiser_gaia_auto_answer_title,
                summary = R.string.sennheiser_gaia_auto_answer_summary,
                icon = R.drawable.ic_phone,
                defaultValue = false,
            )
        }
    }

    private companion object {
        val EQUALIZER_BANDS = listOf(
            DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1 to R.string.sennheiser_gaia_equalizer_band_1,
            DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_2 to R.string.sennheiser_gaia_equalizer_band_2,
            DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_3 to R.string.sennheiser_gaia_equalizer_band_3,
            DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_4 to R.string.sennheiser_gaia_equalizer_band_4,
            DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_5 to R.string.sennheiser_gaia_equalizer_band_5,
        )

        fun noiseControl(prefs: Prefs): SennheiserGaiaNoiseControl? = SennheiserGaiaNoiseControl.fromPreference(
            prefs.getString(
                DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_NOISE_CONTROL,
                SennheiserGaiaNoiseControl.NOISE_CANCELLING.preferenceValue,
            )
        )
    }
}
