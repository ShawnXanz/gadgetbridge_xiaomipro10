package nodomain.freeyourgadget.gadgetbridge.devices.sennheiser

import androidx.annotation.StringRes
import nodomain.freeyourgadget.gadgetbridge.R

private const val RIGHT = 0
private const val LEFT = 1

/** A touch gesture on one earbud, as the earbuds number them: the right earbud is 0, the left 1. */
enum class SennheiserGaiaTouchGesture(
    val earbud: Int,
    val gesture: Int,
    @StringRes val title: Int,
    val defaultFunction: SennheiserGaiaTouchFunction,
) {
    LEFT_SINGLE_TAP(LEFT, 1, R.string.single_tap, SennheiserGaiaTouchFunction.TRANSPARENT_HEARING),
    LEFT_DOUBLE_TAP(LEFT, 2, R.string.double_tap, SennheiserGaiaTouchFunction.PREVIOUS_TRACK),
    LEFT_TRIPLE_TAP(LEFT, 3, R.string.triple_tap, SennheiserGaiaTouchFunction.NOISE_CANCELLING),
    LEFT_TAP_AND_HOLD(LEFT, 4, R.string.tap_and_hold, SennheiserGaiaTouchFunction.VOLUME_DOWN),
    RIGHT_SINGLE_TAP(RIGHT, 1, R.string.single_tap, SennheiserGaiaTouchFunction.PLAY_PAUSE),
    RIGHT_DOUBLE_TAP(RIGHT, 2, R.string.double_tap, SennheiserGaiaTouchFunction.NEXT_TRACK),
    RIGHT_TRIPLE_TAP(RIGHT, 3, R.string.triple_tap, SennheiserGaiaTouchFunction.NONE),
    RIGHT_TAP_AND_HOLD(RIGHT, 4, R.string.tap_and_hold, SennheiserGaiaTouchFunction.VOLUME_UP);

    val isHold: Boolean get() = gesture == 4

    val preferenceKey: String get() = PREFERENCE_PREFIX + name.lowercase()

    /** Whether the official app offers [function] on this gesture. */
    fun allows(function: SennheiserGaiaTouchFunction): Boolean =
        if (isHold) !function.tapOnly else !function.holdOnly

    companion object {
        const val EARBUD_RIGHT = RIGHT
        const val EARBUD_LEFT = LEFT

        private const val PREFERENCE_PREFIX = "pref_sennheiser_gaia_touch_"

        fun of(earbud: Int, gesture: Int): SennheiserGaiaTouchGesture? =
            entries.firstOrNull { it.earbud == earbud && it.gesture == gesture }

        fun fromPreferenceKey(key: String): SennheiserGaiaTouchGesture? =
            entries.firstOrNull { it.preferenceKey == key }
    }
}
