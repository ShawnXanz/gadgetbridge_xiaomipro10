package nodomain.freeyourgadget.gadgetbridge.devices.sennheiser

import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.LabeledEntry

/**
 * What a touch gesture does, in the order the official app lists them. The app offers the volume
 * only on tap and hold, and play/pause and the tracks only on the taps. Transparency and noise
 * cancelling switch between that mode and off.
 */
enum class SennheiserGaiaTouchFunction(
    override val label: Int,
    val code: Int,
    val holdOnly: Boolean = false,
    val tapOnly: Boolean = false,
) : LabeledEntry {
    NONE(R.string.none, 0),
    PLAY_PAUSE(R.string.moondrop_touch_action_play_pause, 1, tapOnly = true),
    PREVIOUS_TRACK(R.string.pref_media_previous, 3, tapOnly = true),
    NEXT_TRACK(R.string.pref_media_next, 2, tapOnly = true),
    VOICE_ASSISTANT(R.string.pref_title_touch_voice_assistant, 7),
    NOISE_CANCELLING(R.string.sennheiser_gaia_touch_noise_cancelling, 9),
    TRANSPARENT_HEARING(R.string.sennheiser_gaia_touch_transparent_hearing, 6),
    DISABLE_CONTROLS(R.string.sennheiser_gaia_touch_disable_controls, 13),
    VOLUME_UP(R.string.pref_media_volumeup, 4, holdOnly = true),
    VOLUME_DOWN(R.string.pref_media_volumedown, 5, holdOnly = true);

    val preferenceValue: String get() = name.lowercase()

    companion object {
        fun fromCode(code: Int): SennheiserGaiaTouchFunction? = entries.firstOrNull { it.code == code }

        fun fromPreference(value: String?): SennheiserGaiaTouchFunction? =
            entries.firstOrNull { it.preferenceValue == value }
    }
}
