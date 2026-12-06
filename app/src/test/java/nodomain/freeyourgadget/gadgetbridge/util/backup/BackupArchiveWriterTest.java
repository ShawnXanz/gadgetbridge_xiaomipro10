package nodomain.freeyourgadget.gadgetbridge.util.backup;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class BackupArchiveWriterTest {
    private static final byte[] RAW = {1, 3, 5, (byte) 255};

    private static boolean writeArchive(ZipOutputStream zip) throws IOException {
        zip.putNextEntry(new ZipEntry("files/rawFetchOperations/test.bin"));
        zip.write(RAW);
        zip.closeEntry();
        return true;
    }

    @Test
    public void readsBackOnlyAfterProviderCloses() throws IOException {
        AtomicBoolean closed = new AtomicBoolean();
        ByteArrayOutputStream output = new ByteArrayOutputStream() {
            @Override
            public void close() { closed.set(true); }
        };
        assertTrue(BackupArchiveWriter.write(output, () -> {
            assertTrue(closed.get());
            return new ByteArrayInputStream(output.toByteArray());
        }, BackupArchiveWriterTest::writeArchive, () -> false));
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            assertEquals("files/rawFetchOperations/test.bin", zip.getNextEntry().getName());
            assertArrayEquals(RAW, zip.readAllBytes());
        }
    }

    @Test
    public void closeFailurePortraysNoSuccessAndNeverReadsUncommittedProviderData() {
        OutputStream failure = new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException { throw new IOException("failed to commit"); }
        };
        assertThrows(IOException.class, () -> BackupArchiveWriter.write(failure, () -> {
            fail("Must not read before provider commit");
            return null;
        }, BackupArchiveWriterTest::writeArchive, () -> false));
    }

    @Test
    public void successfulCloseDoesNotAcceptTruncatedPersistedData() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertThrows(IOException.class, () -> BackupArchiveWriter.write(output,
                () -> new ByteArrayInputStream(Arrays.copyOf(output.toByteArray(), output.size() - 1)),
                BackupArchiveWriterTest::writeArchive, () -> false));
    }

    @Test
    public void cancellationDoesNotReportBackupSuccess() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertFalse(BackupArchiveWriter.write(output, () -> {
            fail("Must not read back a cancelled backup");
            return null;
        }, BackupArchiveWriterTest::writeArchive, () -> true));
    }
}
