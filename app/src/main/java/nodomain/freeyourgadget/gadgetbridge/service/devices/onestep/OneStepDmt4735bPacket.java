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

/** Parser for the observed One Step DMT-4735B FFF1 measurement notification. */
public final class OneStepDmt4735bPacket {
    // Observed FFF1 payloads have the fixed FA AA AA AF prefix.
    // The unsigned big-endian value at bytes 7-8 is centi-degrees Celsius.
    private static final byte[] HEADER = {
            (byte) 0xFA,
            (byte) 0xAA,
            (byte) 0xAA,
            (byte) 0xAF,
    };
    private static final int TEMPERATURE_OFFSET = 7;
    private static final int TEMPERATURE_LENGTH = 2;
    private static final float MIN_PLAUSIBLE_TEMPERATURE_C = 25.0f;
    private static final float MAX_PLAUSIBLE_TEMPERATURE_C = 45.0f;

    private OneStepDmt4735bPacket() {
    }

    /**
     * Decodes the observed unsigned big-endian centi-degree Celsius field at bytes 7-8.
     * Returns {@code null} for malformed packets or implausible temperatures.
     */
    public static Float parseTemperatureCelsius(final byte[] packet) {
        if (packet == null || packet.length < TEMPERATURE_OFFSET + TEMPERATURE_LENGTH) {
            return null;
        }

        for (int i = 0; i < HEADER.length; i++) {
            if (packet[i] != HEADER[i]) {
                return null;
            }
        }

        final int centiDegrees = ((packet[TEMPERATURE_OFFSET] & 0xFF) << 8)
                | (packet[TEMPERATURE_OFFSET + 1] & 0xFF);
        final float temperatureCelsius = centiDegrees / 100.0f;
        if (temperatureCelsius < MIN_PLAUSIBLE_TEMPERATURE_C
                || temperatureCelsius > MAX_PLAUSIBLE_TEMPERATURE_C) {
            return null;
        }

        return temperatureCelsius;
    }
}
