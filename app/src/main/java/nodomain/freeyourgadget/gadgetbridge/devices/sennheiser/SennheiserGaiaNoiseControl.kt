package nodomain.freeyourgadget.gadgetbridge.devices.sennheiser

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.LabeledEntry

/**
 * The noise control of the MOMENTUM True Wireless 4. The earbuds keep noise cancelling and transparent
 * hearing as two switches, and transparent hearing wins while both are on.
 */
enum class SennheiserGaiaNoiseControl(
    override val label: Int,
    @StringRes val shortLabel: Int,
    @DrawableRes val icon: Int,
) : LabeledEntry {
    OFF(R.string.off, R.string.off, R.drawable.ic_hearing_disabled),
    NOISE_CANCELLING(R.string.prefs_active_noise_cancelling, R.string.sony_ambient_sound_noise_cancelling_short, R.drawable.ic_noise_control_on),
    TRANSPARENT_HEARING(R.string.sennheiser_momentum_3_noise_control_transparent_hearing, R.string.sony_ambient_sound_ambient_sound_short, R.drawable.ic_hearing);

    val preferenceValue: String get() = name.lowercase()

    companion object {
        fun fromPreference(value: String?): SennheiserGaiaNoiseControl? =
            entries.firstOrNull { it.preferenceValue == value }

        fun of(noiseCancelling: Boolean, transparentHearing: Boolean): SennheiserGaiaNoiseControl = when {
            transparentHearing -> TRANSPARENT_HEARING
            noiseCancelling -> NOISE_CANCELLING
            else -> OFF
        }
    }
}
