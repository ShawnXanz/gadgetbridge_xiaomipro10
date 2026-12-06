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
package nodomain.freeyourgadget.gadgetbridge.util.backup;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.greenrobot.greendao.Property;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHrvValueSampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiDailySummarySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepStageSampleDao;

/** An analysis-only export of Xiaomi data. It is not an app backup. */
public final class XiaomiTrendExport {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiTrendExport.class);

    private XiaomiTrendExport() {}

    public static void export(final Context context, final Uri uri) throws Exception {
        File staged = null;
        boolean complete = false;
        try {
            staged = File.createTempFile("xiaomi-trends-", ".zip", context.getCacheDir());
            try (DBHandler handler = GBApplication.acquireDbReadOnly();
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(staged)))) {
                writeArchive(handler.getDatabase(), zip);
            }

            try (OutputStream out = context.getContentResolver().openOutputStream(uri, "wt");
                 FileInputStream in = new FileInputStream(staged)) {
                if (out == null) throw new IOException("Could not open the trend export destination");
                final byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            }
            complete = true;
        } finally {
            if (staged != null && !staged.delete()) {
                LOG.warn("Could not remove the private trend export temporary file");
            }
            if (!complete) {
                try {
                    DocumentsContract.deleteDocument(context.getContentResolver(), uri);
                } catch (final Exception ignored) {
                    LOG.warn("Could not delete the incomplete trend export");
                }
            }
        }
    }

    static void writeArchive(final SQLiteDatabase db, final ZipOutputStream zip) throws IOException {
        final String xiaomiDevices = "SELECT " + col(XiaomiActivitySampleDao.Properties.DeviceId)
                + " FROM " + XiaomiActivitySampleDao.TABLENAME
                + " UNION SELECT " + col(XiaomiSleepTimeSampleDao.Properties.DeviceId)
                + " FROM " + XiaomiSleepTimeSampleDao.TABLENAME
                + " UNION SELECT " + col(XiaomiDailySummarySampleDao.Properties.DeviceId)
                + " FROM " + XiaomiDailySummarySampleDao.TABLENAME;
        zip.putNextEntry(new ZipEntry("README.txt"));
        zip.write(("format=xiaomi-trends-v1\n"
                + "These UTF-8 CSV files contain measured data only. Blank means missing; it never means zero.\n"
                + "Times are Unix milliseconds (UTC). Device IDs are numbers from this database, not Bluetooth addresses.\n"
                + "Resting heart rate is reported by the watch. Sleep start/end are recorded session bounds, not total time asleep.\n"
                + "Sleep stage codes: 2 deep, 3 light, 4 REM, 5 awake. Other codes are left unchanged.\n"
                + "The archive is not encrypted and contains personal data. It does not contain settings, pairing keys or GPS routes.\n"
                + "For restoring Gadgetbridge, keep the separate full ZIP backup.\n").getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
        writeHeartRate(zip, db);
        writeDaily(zip, db);
        writeSleep(zip, db);
        writeSleepStages(zip, db);
        writeHrv(zip, db, xiaomiDevices);
    }

    private static void writeHeartRate(final ZipOutputStream zip, final SQLiteDatabase db) throws IOException {
        final String time = col(XiaomiActivitySampleDao.Properties.Timestamp);
        final String device = col(XiaomiActivitySampleDao.Properties.DeviceId);
        final String hr = col(XiaomiActivitySampleDao.Properties.HeartRate);
        csv(zip, db, "heart_rate.csv", "time_utc_ms,device_id,heart_rate_bpm",
                "SELECT " + time + "*1000," + device + "," + bpm(hr)
                        + " FROM " + XiaomiActivitySampleDao.TABLENAME
                        + " WHERE " + time + ">0 AND " + hr + " BETWEEN 1 AND 254 ORDER BY " + time + "," + device);
    }

    private static void writeDaily(final ZipOutputStream zip, final SQLiteDatabase db) throws IOException {
        final String time = col(XiaomiDailySummarySampleDao.Properties.Timestamp);
        final String device = col(XiaomiDailySummarySampleDao.Properties.DeviceId);
        csv(zip, db, "daily_summary.csv", "time_utc_ms,device_id,steps,resting_heart_rate_bpm,average_heart_rate_bpm",
                select(time, device, col(XiaomiDailySummarySampleDao.Properties.Steps),
                        bpm(col(XiaomiDailySummarySampleDao.Properties.HrResting)),
                        bpm(col(XiaomiDailySummarySampleDao.Properties.HrAvg)))
                        + " FROM " + XiaomiDailySummarySampleDao.TABLENAME
                        + " WHERE " + time + ">0 ORDER BY " + time + "," + device);
    }

    private static void writeSleep(final ZipOutputStream zip, final SQLiteDatabase db) throws IOException {
        final String start = col(XiaomiSleepTimeSampleDao.Properties.Timestamp);
        final String end = col(XiaomiSleepTimeSampleDao.Properties.WakeupTime);
        final String device = col(XiaomiSleepTimeSampleDao.Properties.DeviceId);
        csv(zip, db, "sleep_sessions.csv", "start_utc_ms,end_utc_ms,device_id",
                select(start, end, device) + " FROM " + XiaomiSleepTimeSampleDao.TABLENAME
                        + " WHERE " + start + ">0 AND " + end + ">" + start + " ORDER BY " + start + "," + device);
    }

    private static void writeSleepStages(final ZipOutputStream zip, final SQLiteDatabase db) throws IOException {
        final String time = col(XiaomiSleepStageSampleDao.Properties.Timestamp);
        final String device = col(XiaomiSleepStageSampleDao.Properties.DeviceId);
        final String stage = col(XiaomiSleepStageSampleDao.Properties.Stage);
        csv(zip, db, "sleep_stages.csv", "time_utc_ms,device_id,stage_code",
                select(time, device, stage) + " FROM " + XiaomiSleepStageSampleDao.TABLENAME
                        + " WHERE " + time + ">0 AND " + stage + " IS NOT NULL ORDER BY " + time + "," + device);
    }

    private static void writeHrv(final ZipOutputStream zip, final SQLiteDatabase db, final String devices) throws IOException {
        final String time = col(GenericHrvValueSampleDao.Properties.Timestamp);
        final String device = col(GenericHrvValueSampleDao.Properties.DeviceId);
        final String value = col(GenericHrvValueSampleDao.Properties.Value);
        csv(zip, db, "hrv.csv", "time_utc_ms,device_id,hrv_ms",
                select(time, device, value) + " FROM " + GenericHrvValueSampleDao.TABLENAME
                        + " WHERE " + time + ">0 AND " + value + ">0 AND " + device + " IN (" + devices + ")"
                        + " ORDER BY " + time + "," + device);
    }

    private static String col(final Property property) {
        return property.columnName;
    }

    private static String select(final String... expressions) {
        return "SELECT " + android.text.TextUtils.join(",", expressions);
    }

    private static String bpm(final String column) {
        return "CASE WHEN " + column + " BETWEEN 1 AND 254 THEN " + column + " ELSE NULL END";
    }

    private static void csv(final ZipOutputStream zip, final SQLiteDatabase db, final String name,
                            final String header, final String query) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        // Do not close the writer: the next CSV entry shares this ZIP stream.
        final BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
        writer.write(header);
        writer.write('\n');
        try (Cursor cursor = db.rawQuery(query, null)) {
            final int columns = cursor.getColumnCount();
            while (cursor.moveToNext()) {
                for (int col = 0; col < columns; col++) {
                    if (col > 0) writer.write(',');
                    if (!cursor.isNull(col)) writer.write(Long.toString(cursor.getLong(col)));
                }
                writer.write('\n');
            }
        }
        writer.flush();
        zip.closeEntry();
    }
}
