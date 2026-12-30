/*  Copyright (C) 2026 Gadgetbridge contributors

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.onestep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class OneStepDmt4735bPacketTest {
    @Test
    public void parsesFirstObservedMeasurement() {
        final byte[] packet = {
                (byte) 0xFA, (byte) 0xAA, (byte) 0xAA, (byte) 0xAF,
                0x00, 0x0C, 0x04, 0x0D, (byte) 0xFD, 0x1A, (byte) 0xF5, 0x5F,
        };

        assertEquals(35.81f, OneStepDmt4735bPacket.parseTemperatureCelsius(packet), 0.001f);
    }

    @Test
    public void parsesSecondObservedMeasurement() {
        final byte[] packet = {
                (byte) 0xFA, (byte) 0xAA, (byte) 0xAA, (byte) 0xAF,
                0x00, 0x0C, 0x04, 0x0E, 0x20, 0x3E, (byte) 0xF5, 0x5F,
        };

        assertEquals(36.16f, OneStepDmt4735bPacket.parseTemperatureCelsius(packet), 0.001f);
    }

    @Test
    public void rejectsTruncatedPacket() {
        assertNull(OneStepDmt4735bPacket.parseTemperatureCelsius(new byte[]{
                (byte) 0xFA, (byte) 0xAA, (byte) 0xAA, (byte) 0xAF,
                0x00, 0x0C, 0x04, 0x0E,
        }));
    }

    @Test
    public void rejectsUnexpectedHeader() {
        assertNull(OneStepDmt4735bPacket.parseTemperatureCelsius(new byte[]{
                0x00, (byte) 0xAA, (byte) 0xAA, (byte) 0xAF,
                0x00, 0x0C, 0x04, 0x0E, 0x20,
        }));
    }

    @Test
    public void rejectsImplausibleTemperature() {
        assertNull(OneStepDmt4735bPacket.parseTemperatureCelsius(new byte[]{
                (byte) 0xFA, (byte) 0xAA, (byte) 0xAA, (byte) 0xAF,
                0x00, 0x0C, 0x04, 0x00, 0x01,
        }));
    }
}
