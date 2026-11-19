package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.security.KeyPairGenerator;
import java.security.PrivateKey;

public class CorosAuthTest {

    @Test
    public void testParseChallenge() {
        // synthetic challenge: status 5, flags 0x05 (keyExists+needRandom), keyId 0xBEEF, nonce 11223344
        final byte[] payload = new byte[17];
        payload[0] = 5;
        payload[7] = (byte) 0xEF;   // u16 LE: EF BE -> 0xBEEF
        payload[8] = (byte) 0xBE;
        payload[9] = 0x05;
        payload[10] = 0x00;
        payload[11] = 0x11;
        payload[12] = 0x22;
        payload[13] = 0x33;
        payload[14] = 0x44;
        final CorosAuth.Challenge c = CorosAuth.parseChallenge(payload);
        assertEquals(5, c.status);
        assertTrue(c.keyExists);
        assertTrue(c.needRandom);
        assertEquals(0, c.authType);
        assertEquals(0xBEEF, c.keyId);
        assertArrayEquals(new byte[]{0x11, 0x22, 0x33, 0x44}, c.nonce);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testParseChallengeRejectsBadLength() {
        CorosAuth.parseChallenge(new byte[16]);
    }

    @Test
    public void testSignShape() throws Exception {
        // generate a throwaway RSA-2048 key to verify sizes and self-consistency
        final KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        final PrivateKey key = kpg.generateKeyPair().getPrivate();
        final byte[] sig = CorosAuth.sign(key, new byte[]{1, 2, 3, 4}, 42L);
        assertEquals(256, sig.length);
        // bindMessage: 17 + 8 + 256 + 8 + 4
        final byte[] msg = CorosAuth.bindMessage(new byte[17], sig, 42L, new byte[4]);
        assertEquals(293, msg.length);
    }
}
