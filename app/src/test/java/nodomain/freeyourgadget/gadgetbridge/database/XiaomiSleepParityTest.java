package nodomain.freeyourgadget.gadgetbridge.database;

import android.app.Application;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummarySimpleEntry;
import nodomain.freeyourgadget.gadgetbridge.database.schema.SchemaMigration;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoMaster;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class XiaomiSleepParityTest {
    private static final int NIGHT = 1_700_000_000;

    @Test
    public void upgradingLegacyDatabaseRetainsRowsAndDoesNotEraseAlreadyImportedReportFields() {
        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            db.execSQL("CREATE TABLE XIAOMI_SLEEP_TIME_SAMPLE(TIMESTAMP INTEGER, DEVICE_ID INTEGER, USER_ID INTEGER, WAKEUP_TIME INTEGER, LIGHT_SLEEP_DURATION INTEGER)");
            db.execSQL("INSERT INTO XIAOMI_SLEEP_TIME_SAMPLE VALUES (1000,1,1,2000,55)");
            db.execSQL("CREATE TABLE XIAOMI_ACTIVITY_FILE (RAW_DATA BLOB)");
            db.execSQL("INSERT INTO XIAOMI_ACTIVITY_FILE VALUES (x'0102')");
            final SchemaMigration migration = new SchemaMigration("GadgetbridgeUpdate_");
            migration.onUpgrade(db, 137, 138);
            try (Cursor c = db.rawQuery("SELECT LIGHT_SLEEP_DURATION,SLEEP_EFFICIENCY FROM XIAOMI_SLEEP_TIME_SAMPLE", null)) {
                assertTrue(c.moveToFirst());
                assertEquals(55, c.getInt(0));
                assertTrue(c.isNull(1));
            }
            db.execSQL("UPDATE XIAOMI_SLEEP_TIME_SAMPLE SET SLEEP_EFFICIENCY=88, HRV_AVERAGE=57");
            // The xiaomi.2 downgrade could change user_version while leaving 138's columns intact.
            migration.onUpgrade(db, 137, 138);
            try (Cursor c = db.rawQuery("SELECT SLEEP_EFFICIENCY,HRV_AVERAGE FROM XIAOMI_SLEEP_TIME_SAMPLE", null)) {
                assertTrue(c.moveToFirst());
                assertEquals(88, c.getInt(0));
                assertEquals(57, c.getInt(1));
            }
            try (Cursor c = db.rawQuery("SELECT RAW_DATA FROM XIAOMI_ACTIVITY_FILE", null)) {
                assertTrue(c.moveToFirst());
                assertArrayEquals(new byte[]{1, 2}, c.getBlob(0));
            }
            assertTrue(DBHelper.existsColumn("XIAOMI_SLEEP_SNORE_SAMPLE", "VALUE", db));
            assertTrue(db.isDatabaseIntegrityOk());
        }
    }

    @Test
    public void xiaomiBandChartShowsStoredReportForMainNightNotLaterNap() {
        try (SQLiteDatabase db = SQLiteDatabase.create(null)) {
            DaoMaster.createAllTables(db, false);
            final DaoSession session = new DaoMaster(db).newSession();
            final String address = "02:00:00:00:00:01";
            db.execSQL("INSERT INTO DEVICE (_id,NAME,MANUFACTURER,IDENTIFIER,TYPE,TYPE_NAME) VALUES (1,'fixture','Xiaomi',?,0,'MIBAND10PRO')",
                    new Object[]{address});
            final long start = NIGHT * 1000L;
            final long end = start + 7 * 3600_000L;
            final XiaomiSleepTimeSample night = new XiaomiSleepTimeSample();
            night.setDeviceId(1L);
            night.setUserId(1L);
            night.setTimestamp(start);
            night.setWakeupTime(end);
            night.setInBedDuration(7 * 3600L);
            night.setSleepEfficiency(88);
            night.setAsleepDuration(420L);
            night.setGoBedTime(start - 420000L);
            night.setLeaveBedTime(end);
            night.setHrvAverage(57);
            night.setHrvMedian(55);
            night.setHrvLowerPercentile(40);
            night.setHrvUpperPercentile(71);
            night.setHrvMin(29);
            night.setHrvMax(86);
            night.setHrvBaselineMin(41);
            night.setHrvBaselineMax(68);
            night.setHrvTimestamp(end - 180000L);
            session.getXiaomiSleepTimeSampleDao().insert(night);

            final XiaomiSleepTimeSample nap = new XiaomiSleepTimeSample();
            nap.setDeviceId(1L);
            nap.setUserId(1L);
            nap.setTimestamp(end + 3600_000L);
            nap.setWakeupTime(end + 5400_000L);
            nap.setInBedDuration(1800L);
            nap.setSleepEfficiency(99);
            session.getXiaomiSleepTimeSampleDao().insert(nap);

            final DBHandler handler = new DBHandler() {
                public SQLiteDatabase getDatabase() { return db; }
                public DaoSession getDaoSession() { return session; }
                public void close() { }
            };
            final Context context = RuntimeEnvironment.getApplication();
            final GBDevice band = new GBDevice(address, "Fixture band", null, null, DeviceType.MIBAND10PRO);
            final Map<String, ActivitySummarySimpleEntry> values = band.getDeviceCoordinator().getChartsProvider()
                    .getDailySleepStats(context, handler, band, NIGHT - 3600, NIGHT + 86400);
            assertEquals(12, values.size());
            assertEquals(88, values.get(context.getString(R.string.xiaomi_sleep_efficiency)).getValue());
            assertEquals(57, values.get(context.getString(R.string.xiaomi_sleep_hrv_average)).getValue());
            assertEquals(420L, values.get(context.getString(R.string.xiaomi_sleep_latency)).getValue());
        }
    }
}
