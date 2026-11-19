package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class CorosRouteInventoryTest {

    static byte[] of(final String hex) {
        if (hex.length() % 2 != 0) {
            throw new IllegalArgumentException("a hex string must hold whole bytes, got " + hex.length() + " nibbles");
        }
        final byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    @Test
    public void testRouteInventoryFromTheWatch() {
        // the NOMAD's reply to AA 00 00 00 on 2026-12-14, without the frame header and the SUM
        final CorosRouteInventory inventory = CorosRouteInventory.decode(of(
            "00640C0D00000033742974476B3780C760000001BEB16BC8AF20EF0363DF000002E54BE2721A7146"
                + "8A8AAA000003DD5BA8EFE61EAF73459C000004453E1D761B878738523A000005DDBFAB3063F0E8D4"
                + "C39A00000618CDFCFBE424E23441A20000075B9B86E3C70011380CB30000081A2E7033542022D865"
                + "430000097047217D33DE8D012BB600000A459E1C3D40616B11ED0E00000BD73AD8BB61EADAE36240"
                + "0000"));

        assertEquals(100, inventory.capacity);
        assertEquals(12, inventory.entries.size());
        assertEquals(0, inventory.entries.get(0).slot);
        assertEquals(0x80376B4774297433L, inventory.entries.get(0).trackId);
        assertEquals(0x60C7, inventory.entries.get(0).crc16);
        assertEquals(0, inventory.entries.get(0).revision);
        assertEquals(11, inventory.entries.get(11).slot);
        assertEquals(0xE3DAEA61BBD83AD7L, inventory.entries.get(11).trackId);
        assertEquals(0x4062, inventory.entries.get(11).crc16);

        // a route already on the watch keeps its slot, a new one takes the first free
        assertEquals(3, inventory.slotFor(0x73AF1EE6EFA85BDDL));
        assertEquals(12, inventory.slotFor(0x0123456789ABCDEFL));
    }

    @Test
    public void testRouteLibraryFull() {
        final byte[] payload = new byte[6 + 2 * 13];
        payload[1] = 2;      // capacity
        payload[2] = 2;      // two routes, so nothing is free
        payload[3] = 13;
        payload[6] = 0;      // slot 0
        payload[6 + 1] = 1;  // track id 1
        payload[6 + 13] = 1; // slot 1
        payload[6 + 14] = 2; // track id 2

        assertThrows(IllegalStateException.class,
            () -> CorosRouteInventory.decode(payload).slotFor(99));
    }
}
