package nodomain.freeyourgadget.gadgetbridge.devices.xiaomi

import android.content.Context
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.charts.DefaultChartsProvider
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummarySimpleEntry
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper
import nodomain.freeyourgadget.gadgetbridge.devices.XiaomiSleepSnoreSampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSample
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSampleDao
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_EPOC_TIME
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_MILLISECONDS
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_NONE
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_PERCENTAGE
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_RAW_STRING
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.UNIT_SECONDS
import org.slf4j.LoggerFactory
import java.util.Locale

/** Adds Xiaomi-specific v6 report values to the existing daily sleep details grid. */
object XiaomiChartsProvider : DefaultChartsProvider() {
    private val LOG = LoggerFactory.getLogger(XiaomiChartsProvider::class.java)

    override fun getDailySleepStats(
        context: Context,
        db: DBHandler,
        device: GBDevice,
        tsStart: Int,
        tsEnd: Int
    ): Map<String, ActivitySummarySimpleEntry> {
        val dbDevice = DBHelper.findDevice(device, db.daoSession) ?: return emptyMap()
        val startMillis = tsStart * 1000L
        val endMillis = tsEnd * 1000L
        val reports = db.daoSession.xiaomiSleepTimeSampleDao.queryBuilder()
            .where(
                XiaomiSleepTimeSampleDao.Properties.DeviceId.eq(dbDevice.id),
                XiaomiSleepTimeSampleDao.Properties.WakeupTime.ge(startMillis),
                XiaomiSleepTimeSampleDao.Properties.WakeupTime.le(endMillis)
            )
            .list()
        // A day can contain a long sleep and one or more naps. The main daily sleep view should
        // use the longest report instead of whichever session happened to end last.
        val report = reports.maxByOrNull {
            it.inBedDuration ?: (((it.wakeupTime ?: it.timestamp) - it.timestamp) / 1000L)
        } ?: return emptyMap()

        return linkedMapOf<String, ActivitySummarySimpleEntry>().apply {
            putPositive(context, R.string.xiaomi_sleep_respiratory_quality, report.sleepRespiratoryQuality, UNIT_NONE)
            putPositive(context, R.string.xiaomi_sleep_efficiency, report.sleepEfficiency, UNIT_PERCENTAGE)
            putPositive(context, R.string.xiaomi_sleep_latency, report.asleepDuration, UNIT_SECONDS)
            putPositive(context, R.string.xiaomi_sleep_in_bed_duration, report.inBedDuration, UNIT_SECONDS)
            putEpoch(context, R.string.xiaomi_sleep_go_to_bed_time, report.goBedTime)
            putEpoch(context, R.string.xiaomi_sleep_leave_bed_time, report.leaveBedTime)

            putPositive(context, R.string.xiaomi_sleep_hrv_average, report.hrvAverage, UNIT_MILLISECONDS)
            putPositive(context, R.string.xiaomi_sleep_hrv_standard_deviation, report.hrvStandardDeviation, UNIT_MILLISECONDS)
            putPositive(context, R.string.xiaomi_sleep_hrv_median, report.hrvMedian, UNIT_MILLISECONDS)
            putRange(
                context,
                R.string.xiaomi_sleep_hrv_percentile_range,
                report.hrvLowerPercentile,
                report.hrvUpperPercentile
            )
            putPositive(context, R.string.xiaomi_sleep_hrv_middle_percentile, report.hrvMiddlePercentile, UNIT_MILLISECONDS)
            putPositive(context, R.string.xiaomi_sleep_hrv_minimum, report.hrvMin, UNIT_MILLISECONDS)
            putPositive(context, R.string.xiaomi_sleep_hrv_maximum, report.hrvMax, UNIT_MILLISECONDS)
            putRange(
                context,
                R.string.xiaomi_sleep_hrv_baseline,
                report.hrvBaselineMin,
                report.hrvBaselineMax
            )
            putEpoch(context, R.string.xiaomi_sleep_hrv_timestamp, report.hrvTimestamp)

            addSnoreStats(context, db, device, report)
        }
    }

    private fun MutableMap<String, ActivitySummarySimpleEntry>.putPositive(
        context: Context,
        label: Int,
        value: Number?,
        unit: String
    ) {
        if (value != null && value.toLong() > 0) {
            put(context.getString(label), ActivitySummarySimpleEntry(value, unit))
        }
    }

    private fun MutableMap<String, ActivitySummarySimpleEntry>.putEpoch(
        context: Context,
        label: Int,
        timestampMillis: Long?
    ) {
        if (timestampMillis != null && timestampMillis > 0) {
            put(
                context.getString(label),
                ActivitySummarySimpleEntry(timestampMillis / 1000L, UNIT_EPOC_TIME)
            )
        }
    }

    private fun MutableMap<String, ActivitySummarySimpleEntry>.putRange(
        context: Context,
        label: Int,
        minimum: Int?,
        maximum: Int?
    ) {
        if (minimum != null && minimum > 0 && maximum != null && maximum > 0) {
            put(
                context.getString(label),
                ActivitySummarySimpleEntry(
                    "$minimum–$maximum ${context.getString(R.string.milliseconds_ms)}",
                    UNIT_RAW_STRING
                )
            )
        }
    }

    private fun MutableMap<String, ActivitySummarySimpleEntry>.addSnoreStats(
        context: Context,
        db: DBHandler,
        device: GBDevice,
        report: XiaomiSleepTimeSample
    ) {
        val wakeupTime = report.wakeupTime ?: return
        val rawSamples = XiaomiSleepSnoreSampleProvider(device, db.daoSession)
            .getAllSamples(report.timestamp, wakeupTime)
        if (rawSamples.isEmpty()) return

        // The official schema calls these values decibels, but no real v6 snore fixture is
        // available yet. Keep every raw value in the database and expose only physiologically
        // plausible values until a real sample confirms the scale.
        val values = rawSamples.map { it.value }.filter { it in 1L..200L }
        if (values.size != rawSamples.size) {
            LOG.warn(
                "Hiding {} of {} implausible Xiaomi v6 snore values from the UI; raw values remain stored",
                rawSamples.size - values.size,
                rawSamples.size
            )
        }
        if (values.isEmpty()) return

        val average = values.average()
        val minimum = values.minOrNull() ?: return
        val maximum = values.maxOrNull() ?: return
        put(
            context.getString(R.string.xiaomi_sleep_snore_average),
            ActivitySummarySimpleEntry(
                String.format(Locale.getDefault(), "%.1f dB", average),
                UNIT_RAW_STRING
            )
        )
        put(
            context.getString(R.string.xiaomi_sleep_snore_range),
            ActivitySummarySimpleEntry("$minimum–$maximum dB", UNIT_RAW_STRING)
        )
        put(
            context.getString(R.string.xiaomi_sleep_snore_samples),
            ActivitySummarySimpleEntry(values.size, UNIT_NONE)
        )
    }
}
