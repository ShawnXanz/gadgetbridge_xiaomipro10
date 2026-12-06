package nodomain.freeyourgadget.gadgetbridge.util.backup;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class, manifest = Config.NONE)
public class XiaomiTrendExportTest {
    @Test
    public void exportsStableHeadersMissingValuesAndCorrectTimeUnits() throws Exception {
        try (SQLiteDatabase database = SQLiteDatabase.create(null)) {
            database.execSQL("CREATE TABLE XIAOMI_ACTIVITY_SAMPLE (TIMESTAMP INTEGER, DEVICE_ID INTEGER, HEART_RATE INTEGER)");
            database.execSQL("CREATE TABLE XIAOMI_DAILY_SUMMARY_SAMPLE (TIMESTAMP INTEGER, DEVICE_ID INTEGER, STEPS INTEGER, HR_RESTING INTEGER, HR_AVG INTEGER)");
            database.execSQL("CREATE TABLE XIAOMI_SLEEP_TIME_SAMPLE (TIMESTAMP INTEGER, WAKEUP_TIME INTEGER, DEVICE_ID INTEGER)");
            database.execSQL("CREATE TABLE XIAOMI_SLEEP_STAGE_SAMPLE (TIMESTAMP INTEGER, DEVICE_ID INTEGER, STAGE INTEGER)");
            database.execSQL("CREATE TABLE GENERIC_HRV_VALUE_SAMPLE (TIMESTAMP INTEGER, DEVICE_ID INTEGER, VALUE INTEGER)");
            database.execSQL("INSERT INTO XIAOMI_ACTIVITY_SAMPLE VALUES (1700000000,7,66),(1700000001,7,255)");
            database.execSQL("INSERT INTO XIAOMI_DAILY_SUMMARY_SAMPLE VALUES (1700000000000,7,NULL,0,72)");
            database.execSQL("INSERT INTO XIAOMI_SLEEP_TIME_SAMPLE VALUES (1700000000000,1700021600000,7)");
            database.execSQL("INSERT INTO XIAOMI_SLEEP_STAGE_SAMPLE VALUES (1700000000000,7,3)");
            database.execSQL("INSERT INTO GENERIC_HRV_VALUE_SAMPLE VALUES (1700000060000,7,42),(1700000060000,9,23)");

            final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
                XiaomiTrendExport.writeArchive(database, zip);
            }
            final Map<String, String> files = new HashMap<>();
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
            assertEquals(6, files.size());
            assertTrue(files.get("README.txt").startsWith("format=xiaomi-trends-v1\n"));
            assertEquals("time_utc_ms,device_id,heart_rate_bpm\n1700000000000,7,66\n", files.get("heart_rate.csv"));
            assertEquals("time_utc_ms,device_id,steps,resting_heart_rate_bpm,average_heart_rate_bpm\n1700000000000,7,,,72\n", files.get("daily_summary.csv"));
            assertEquals("start_utc_ms,end_utc_ms,device_id\n1700000000000,1700021600000,7\n", files.get("sleep_sessions.csv"));
            assertEquals("time_utc_ms,device_id,stage_code\n1700000000000,7,3\n", files.get("sleep_stages.csv"));
            assertEquals("time_utc_ms,device_id,hrv_ms\n1700000060000,7,42\n", files.get("hrv.csv"));
        }
    }
}
