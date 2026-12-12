package nodomain.freeyourgadget.gadgetbridge.devices.sennheiser

import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.LabeledEntry

/**
 * The equalizer presets of the official app for the MOMENTUM True Wireless 4. The earbuds keep no
 * presets: the app sends a preset as the gains of the five bands, in tenths of a dB.
 */
enum class SennheiserGaiaEqualizerPreset(override val label: Int, val gains: IntArray?) : LabeledEntry {
    NEUTRAL(R.string.sennheiser_gaia_equalizer_neutral, intArrayOf(0, 0, 0, 0, 0)),
    ROCK(R.string.nothing_equalizer_rock, intArrayOf(-25, 5, 25, -5, -35)),
    POP(R.string.nothing_equalizer_pop, intArrayOf(0, -25, 0, 25, -10)),
    DANCE(R.string.soundcore_equalizer_preset_dance, intArrayOf(30, -10, -20, 0, 10)),
    HIP_HOP(R.string.soundcore_equalizer_preset_hip_hop, intArrayOf(25, 15, -15, -15, -15)),
    CLASSICAL(R.string.nothing_equalizer_classical, intArrayOf(-35, -15, 0, 15, 5)),
    MOVIE(R.string.sennheiser_momentum_3_equalizer_movie, intArrayOf(-30, -10, 0, 10, -40)),
    JAZZ(R.string.soundcore_equalizer_preset_jazz, intArrayOf(-40, 0, 10, 30, -10)),
    CUSTOM(R.string.custom, null);

    val preferenceValue: String get() = name.lowercase()

    companion object {
        const val BANDS = 5

        /** The range of a band in tenths of a dB, as the earbuds report it. */
        const val MIN_GAIN = -60
        const val MAX_GAIN = 60

        /** Null while nothing was chosen, so that only an explicit choice counts as Custom. */
        fun fromPreference(value: String?): SennheiserGaiaEqualizerPreset? =
            entries.firstOrNull { it.preferenceValue == value }

        fun matching(gains: IntArray): SennheiserGaiaEqualizerPreset =
            entries.firstOrNull { it.gains?.contentEquals(gains) == true } ?: CUSTOM
    }
}
