package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CorosFileUploadTest {

    @Test
    public void testFileUploadAsksForTheBlockThenSendsIt() {
        final CorosFileUpload upload = new CorosFileUpload(CorosFileUpload.WEATHER_FILE, new byte[500], 0);

        final CorosFileUpload.Result begin = upload.begin();
        assertEquals(1, begin.controlFrames.size());
        assertTrue(begin.bulkFrames.isEmpty());

        // the watch accepts the header and proposes 240-byte frames in windows of 26
        final CorosFileUpload.Result sending = upload.accept(
            new byte[]{0x00, 0x01, (byte) 0xf0, 0x1a, 0x01, 0x00});
        assertTrue(sending.controlFrames.isEmpty());
        assertEquals(3, sending.bulkFrames.size());
        final byte[] first = sending.bulkFrames.get(0);
        assertEquals(0x78, first[0] & 0xff);
        assertEquals(0, first[1] & 0xff);
        assertEquals(80, first[2] & 0xff);
        assertEquals(240, first.length);

        final CorosFileUpload.Result done = upload.accept(new byte[]{0x01, 0x01, (byte) 80});
        assertTrue(done.done);
        assertNull(done.error);
        assertFalse(upload.isActive());
    }

    @Test
    public void testFileUploadReportsARefusal() {
        final CorosFileUpload upload = new CorosFileUpload(CorosFileUpload.WEATHER_FILE, new byte[10], 0);
        upload.begin();

        final CorosFileUpload.Result refusal = upload.accept(new byte[]{0x03});

        assertNotNull(refusal.error);
        assertFalse(upload.isActive());
    }

    @Test
    public void testFileUploadLeavesAnotherFilesExchangeAlone() {
        final CorosFileUpload upload = new CorosFileUpload(CorosFileUpload.WEATHER_FILE, new byte[10], 0);
        upload.begin();

        // the watch runs its own exchange with file id 0x57 every ~37 s
        final CorosFileUpload.Result other = upload.accept(new byte[]{0x01, 0x01, 0x57});

        assertTrue(other.ignored);
        assertNull(other.error);
        assertTrue(upload.isActive());
    }
}
