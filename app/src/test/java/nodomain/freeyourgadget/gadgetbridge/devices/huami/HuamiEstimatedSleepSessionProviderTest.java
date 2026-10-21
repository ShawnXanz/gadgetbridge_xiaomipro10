package nodomain.freeyourgadget.gadgetbridge.devices.huami;

import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.MiBandActivitySample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HuamiEstimatedSleepSessionProviderTest extends TestBase {
    private static final int DAY = (int) Instant.parse("2023-11-15T00:00:00Z").getEpochSecond();
    private static final int AWAKE = 120;
    private GBDevice device;
    private long deviceId;
    private long userId;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = new GBDevice("00:00:00:00:20:21", "Test", null, null, DeviceType.AMAZFITBIP);
        deviceId = DBHelper.getDevice(device, daoSession).getId();
        userId = DBHelper.getUser(daoSession).getId();
    }

    private void minutes(int fromHour, int toHour, int intensity, int heartRate) {
        for (int ts = DAY + fromHour * 3600; ts < DAY + toHour * 3600; ts += 60) {
            daoSession.getMiBandActivitySampleDao().insert(new MiBandActivitySample(
                    ts, deviceId, userId, intensity, 0, HuamiConst.TYPE_ACTIVITY, heartRate));
        }
    }

    /** Stored like HuamiSupport stores realtime heart rate: between the minute samples, without intensity. */
    private void realtimeHeartRate(int fromHour, int toHour, int heartRate) {
        for (int ts = DAY + fromHour * 3600 + 30; ts < DAY + toHour * 3600; ts += 60) {
            daoSession.getMiBandActivitySampleDao().insert(new MiBandActivitySample(
                    ts, deviceId, userId, ActivitySample.NOT_MEASURED, 0, HuamiConst.TYPE_ACTIVITY, heartRate));
        }
    }

    private List<SleepSession> sessions() {
        return new HuamiEstimatedSleepSessionProvider(device, daoSession).getSleepSessions(DAY, DAY + 86400);
    }

    private static List<String> describe(List<SleepSession> sessions) {
        final List<String> result = new ArrayList<>();
        for (SleepSession session : sessions) {
            result.add(session.getStages().toString());
        }
        return result;
    }

    @Test
    public void realtimeHeartRateDuringAnActiveDay_isNoSleep() {
        minutes(8, 22, AWAKE, 80);
        realtimeHeartRate(8, 22, 82);

        assertEquals(0, sessions().size());
    }

    @Test
    public void realtimeHeartRateWithoutMinuteSamples_isNoSleep() {
        minutes(8, 12, AWAKE, 80);
        realtimeHeartRate(12, 17, 82);

        assertEquals(0, sessions().size());
    }

    @Test
    public void takenOffForAWhileAtNight_isSleepOfNoKnownStage() {
        minutes(1, 9, 0, 55);
        minutes(9, 14, AWAKE, 80);
        final int off = DAY + 4 * 3600;
        for (int ts = off; ts < off + 20 * 60; ts += 60) {
            daoSession.getMiBandActivitySampleDao().insertOrReplace(new MiBandActivitySample(
                    ts, deviceId, userId, 0, 0, HuamiConst.TYPE_NONWEAR, 255));
        }

        assertEquals(1, sessions().size());
        final List<SleepStage> stages = sessions().get(0).getStages();
        long unknown = 0;
        for (int i = 0; i < stages.size(); i++) {
            if (i > 0) {
                assertEquals(stages.get(i - 1).getEndTime(), stages.get(i).getStartTime());
            }
            if (stages.get(i).getKind() == ActivityKind.SLEEP_ANY) {
                unknown += stages.get(i).getEndTime() - stages.get(i).getStartTime();
            }
        }
        assertEquals(20 * 60_000L, unknown);
    }

    @Test
    public void realtimeHeartRate_doesNotChangeANight() {
        minutes(1, 5, 0, 55);
        minutes(5, 14, AWAKE, 80);
        final List<String> expected = describe(sessions());
        assertEquals(1, expected.size());

        realtimeHeartRate(1, 14, 60);

        assertEquals(expected, describe(sessions()));
        assertTrue(sessions().get(0).getEndTime() <= (DAY + 5 * 3600) * 1000L);
    }
}
