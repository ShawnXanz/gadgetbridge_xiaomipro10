package nodomain.freeyourgadget.gadgetbridge.devices.sennheiser

import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.LabeledEntry

/** How much of their own voice and surroundings the wearer hears during calls (sidetone). */
enum class SennheiserGaiaCallTransparency(override val label: Int, val code: Int) : LabeledEntry {
    OFF(R.string.off, 0),
    LOW(R.string.low, 1),
    MEDIUM(R.string.vibration_profile_medium, 2),
    HIGH(R.string.high, 3);

    val preferenceValue: String get() = name.lowercase()

    companion object {
        fun fromCode(code: Int): SennheiserGaiaCallTransparency? = entries.firstOrNull { it.code == code }

        fun fromPreference(value: String?): SennheiserGaiaCallTransparency? =
            entries.firstOrNull { it.preferenceValue == value }
    }
}
