package nodomain.freeyourgadget.gadgetbridge.devices.casio.gb001;

import nodomain.freeyourgadget.gadgetbridge.devices.casio.gwb5600.CasioGWB5600DeviceCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public abstract class AbstractCasioGB001DeviceCoordinator extends CasioGWB5600DeviceCoordinator {
    @Override
    public int getClockCount() {
        return 2;
    }

    @Override
    public int getReminderSlotCount(final GBDevice device) {
        return 0;
    }
}
