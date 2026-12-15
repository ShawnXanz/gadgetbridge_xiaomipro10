package nodomain.freeyourgadget.gadgetbridge.service.devices.huami.zeppos;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;

public class ZeppOsActivityTypeTest {
    @Test
    public void testNoDuplicates() {
        // Ensure there are no duplicated activity types with the same code
        final Set<ZeppOsActivityType> duplicates = new HashSet<>();
        final Set<Byte> seen = new HashSet<>();

        for (final ZeppOsActivityType sport : ZeppOsActivityType.values()) {
            if (seen.contains(sport.getCode())) {
                duplicates.add(sport);
            }
            seen.add(sport.getCode());
        }

        assertTrue("Duplicated ZeppOsActivityType codes: " + duplicates, duplicates.isEmpty());
    }

    @Test
    public void testCrossCountrySkiing() {
        // Observed in a workout summary synced from a Zepp OS watch
        final ZeppOsActivityType type = ZeppOsActivityType.fromCode((byte) 0x2e);
        assertEquals(ZeppOsActivityType.CrossCountrySkiing, type);
        assertEquals(ActivityKind.CROSS_COUNTRY_SKIING, type.toActivityKind());
    }
}
