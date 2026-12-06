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

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipOutputStream;

/** Writes the archive, closes the provider stream, then checks what the provider stored. */
final class BackupArchiveWriter {
    private BackupArchiveWriter() {}

    interface ReadBack {
        InputStream open() throws IOException;
    }

    interface WriteArchive {
        boolean write(ZipOutputStream output) throws IOException;
    }

    static boolean write(final OutputStream output,
                         final ReadBack readBack,
                         final WriteArchive archive,
                         final BooleanSupplier cancelled) throws IOException {
        if (output == null) {
            throw new IOException("Could not open backup output");
        }
        final MessageDigest digest = readBack != null ? newDigest() : null;
        final OutputStream measured = digest == null ? output : new DigestOutputStream(output, digest);
        try (final ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(measured, 1024 * 1024))) {
            if (!archive.write(zip)) return false;
        }

        if (cancelled.getAsBoolean()) return false;
        if (digest != null) {
            final byte[] expected = digest.digest();
            final byte[] buffer = new byte[64 * 1024];
            try (final InputStream input = readBack.open()) {
                if (input == null) {
                    throw new IOException("Could not read back the completed backup");
                }
                int count;
                while (!cancelled.getAsBoolean() && (count = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, count);
                }
            }
            if (cancelled.getAsBoolean()) return false;
            if (!MessageDigest.isEqual(expected, digest.digest())) {
                throw new IOException("The saved backup does not match the exported data");
            }
        }
        return !cancelled.getAsBoolean();
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
