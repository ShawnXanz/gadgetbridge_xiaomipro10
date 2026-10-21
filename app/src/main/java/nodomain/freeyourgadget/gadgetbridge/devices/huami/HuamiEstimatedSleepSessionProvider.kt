package nodomain.freeyourgadget.gadgetbridge.devices.huami

import nodomain.freeyourgadget.gadgetbridge.devices.SleepSessionProvider
import nodomain.freeyourgadget.gadgetbridge.devices.miband.MiBand2SampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession
import nodomain.freeyourgadget.gadgetbridge.entities.MiBandActivitySample
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinute
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinuteKind
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepSessionEstimator
import java.time.Instant

class HuamiEstimatedSleepSessionProvider(
    private val device: GBDevice,
    private val session: DaoSession,
) : SleepSessionProvider {
    override fun getSleepSessions(tsFrom: Int, tsTo: Int): List<SleepSession> =
        SleepSessionEstimator.estimate(tsFrom, tsTo, ActivityKind.SLEEP_ANY) { from, to ->
            // Realtime heart rate samples are stored between the minute samples, without intensity.
            // The estimator keeps one sample a minute, so they would hide the movement of the minute.
            MiBand2SampleProvider(device, session).getDeviceSamples(from, to)
                .filter { it.rawIntensity != ActivitySample.NOT_MEASURED }
                .map(::toMinute)
        }

    companion object {
        /**
         * Divisor to convert intensity to movement, matched against 3 nights from Amazfit Bip samples.
         */
        private const val INTENSITY_TO_MOVEMENT = 8f

        private fun toMinute(sample: MiBandActivitySample): SleepMinute {
            val time = Instant.ofEpochSecond(sample.timestamp.toLong())
            return when (sample.rawKind) {
                HuamiConst.TYPE_NONWEAR, HuamiConst.TYPE_CHARGING -> SleepMinute(time, SleepMinuteKind.UNMEASURABLE)
                else -> SleepMinute(
                    time,
                    SleepMinuteKind.RAW,
                    sample.rawIntensity / INTENSITY_TO_MOVEMENT,
                    sample.heartRate.takeIf { it in 1..254 }?.toFloat()
                )
            }
        }
    }
}
