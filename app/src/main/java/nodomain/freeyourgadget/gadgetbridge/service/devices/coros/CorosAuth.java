/*  Copyright (C) 2026 Rafal Wisniewski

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * SystemBind (0xA5) helpers: key loading, challenge parsing, keyId, signing. Pure crypto, no
 * BLE and no state. The watch erases its stored key when a signature fails, so always compare
 * {@link #computeKeyId} against the challenge before signing.
 */
final class CorosAuth {
    /** The challenge's status when the watch accepted the bind request. */
    static final int STATUS_OK = 5;

    private static final byte[] AUTH_METADATA = {0x00, 0x01, 0x10, 0x01, 0x00, 0x11, 0x00, 0x0C};

    private CorosAuth() {
    }

    /** Loads the account key as stored in the device preferences (base64, PKCS#8 DER). */
    static PrivateKey loadPrivateKey(final String base64Der) throws GeneralSecurityException {
        final byte[] der = Base64.getDecoder().decode(base64Der);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    /**
     * The keyId the watch reports in its challenge: CRC-16/CCITT-FALSE over
     * u16LE(modulus length) + u16LE(exponent length) + modulus + exponent,
     * from the public half without the sign byte.
     */
    static int computeKeyId(final PrivateKey key) {
        if (!(key instanceof RSAPrivateCrtKey rsa)) {
            throw new IllegalArgumentException("Not an RSA CRT key");
        }
        byte[] modulus = rsa.getModulus().toByteArray(); // includes a sign byte
        final byte[] exponent = rsa.getPublicExponent().toByteArray();
        if (modulus.length == 257 && modulus[0] == 0) {
            modulus = Arrays.copyOfRange(modulus, 1, modulus.length);
        }
        if (modulus.length > 0x100 || exponent.length > 8) {
            throw new IllegalArgumentException("Not a COROS watch account key");
        }
        final byte[] blob = new byte[4 + modulus.length + exponent.length];
        ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
            .putShort((short) modulus.length)
            .putShort((short) exponent.length);
        System.arraycopy(modulus, 0, blob, 4, modulus.length);
        System.arraycopy(exponent, 0, blob, 4 + modulus.length, exponent.length);
        return CorosProtocol.crc16CcitFalse(blob);
    }

    /** One watch-side challenge reply, parsed from the 17-byte 0xA5 payload. */
    static final class Challenge {
        final int status;       // payload[0] & 7; STATUS_OK = accepted
        final boolean keyExists;   // payload[9] & 1
        final int authType;        // (payload[9] >> 1) & 1; 0 = RSA account key
        final boolean needRandom;  // payload[9] & 4
        final int keyId;           // u16 LE from payload[7:9]
        final int reason;          // payload[10]
        final byte[] nonce;        // payload[11:15]

        private Challenge(final int status, final boolean keyExists, final int authType,
                          final boolean needRandom, final int keyId, final int reason,
                          final byte[] nonce) {
            this.status = status;
            this.keyExists = keyExists;
            this.authType = authType;
            this.needRandom = needRandom;
            this.keyId = keyId;
            this.reason = reason;
            this.nonce = nonce;
        }
    }

    /** Parses the 17-byte bind-status payload the watch sends as its challenge. */
    static Challenge parseChallenge(final byte[] payload) {
        if (payload == null || payload.length != 17) {
            throw new IllegalArgumentException("Unexpected SystemBind challenge length");
        }
        final int flags = payload[9] & 0xff;
        return new Challenge(
            payload[0] & 7,
            (flags & 1) != 0,
            (flags >> 1) & 1,
            (flags & 4) != 0,
            ByteBuffer.wrap(payload, 7, 2).order(ByteOrder.LITTLE_ENDIAN).getShort() & 0xffff,
            payload[10] & 0xff,
            Arrays.copyOfRange(payload, 11, 15));
    }

    /**
     * Signs the challenge as the watch verifies it: RSA-2048 PKCS#1 v1.5 with SHA-256 over
     * nonce[4] || u64LE(userId). Returns the 256-byte signature.
     */
    static byte[] sign(final PrivateKey key, final byte[] nonce, final long userId)
        throws GeneralSecurityException {
        if (nonce == null || nonce.length != 4) {
            throw new IllegalArgumentException("Invalid SystemBind nonce");
        }
        final byte[] message = new byte[12];
        System.arraycopy(nonce, 0, message, 0, 4);
        ByteBuffer.wrap(message, 4, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(userId);

        final Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(message);
        return signature.sign();
    }

    /** The final SystemBind message: profile + metadata + signature + u64LE(userId) + nonce. */
    static byte[] bindMessage(final byte[] profile, final byte[] signature,
                              final long userId, final byte[] nonce) {
        if (profile.length != 17 || signature.length != 256 || nonce.length != 4) {
            throw new IllegalArgumentException("Invalid SystemBind message parts");
        }
        return ByteBuffer.allocate(17 + AUTH_METADATA.length + 256 + 8 + 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(profile)
            .put(AUTH_METADATA)
            .put(signature)
            .putLong(userId)
            .put(nonce)
            .array();
    }
}
